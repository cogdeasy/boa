package com.bofa.corebanking;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

/** A CUSTOMER reads only accounts, postings and transfers of their own CIF; TELLER and OPS read any. */
@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
// same properties as TransferApiTest so both share one application context and one in-memory database
@TestPropertySource(properties = "bofa.seed.transactions-per-account=200")
public class ObjectOwnershipApiTest {

    private static final String DANA_CHECKING = "104000123455";
    private static final String DANA_SAVINGS = "104000123463";
    private static final String MARCUS_CHECKING = "211000048218";
    private static final String SUSPENSE_GL = "307000555010";
    private static final String UNKNOWN_ACCOUNT = "999000000001";

    @Autowired
    private TestRestTemplate rest;

    @Test
    public void customerCannotReadAnotherCustomersAccount() {
        assertForbidden(asDana("/api/v1/accounts/" + MARCUS_CHECKING));
    }

    @Test
    public void customerCannotReadAnotherCustomersTransactions() {
        assertForbidden(asDana("/api/v1/accounts/" + MARCUS_CHECKING + "/transactions"));
    }

    @Test
    public void customerCannotProbeUnknownOrInternalAccounts() {
        assertForbidden(asDana("/api/v1/accounts/" + UNKNOWN_ACCOUNT));
        assertForbidden(asDana("/api/v1/accounts/" + SUSPENSE_GL));
        assertForbidden(asDana("/api/v1/accounts/" + UNKNOWN_ACCOUNT + "/transactions"));
    }

    @Test
    public void customerReadsOwnAccountAndTransactions() {
        assertEquals(HttpStatus.OK, asDana("/api/v1/accounts/" + DANA_CHECKING).getStatusCode());
        assertEquals(HttpStatus.OK, asDana("/api/v1/accounts/" + DANA_CHECKING + "/transactions").getStatusCode());
    }

    @Test
    public void staffReadAnyAccountAndTransactions() {
        assertEquals(HttpStatus.OK, asTeller("/api/v1/accounts/" + MARCUS_CHECKING).getStatusCode());
        assertEquals(HttpStatus.OK, asTeller("/api/v1/accounts/" + MARCUS_CHECKING + "/transactions").getStatusCode());
        assertEquals(HttpStatus.OK, get("ops.batch", "Ops#Batch1", "/api/v1/accounts/" + MARCUS_CHECKING).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, asTeller("/api/v1/accounts/" + UNKNOWN_ACCOUNT).getStatusCode());
    }

    @Test
    public void customerCannotSearchAnotherCustomersTransactions() {
        assertForbidden(asDana("/api/v1/transactions/search?q=e&accountNumber=" + MARCUS_CHECKING));
    }

    @Test
    public void customerSearchWithoutAccountNumberIsRejected() {
        ResponseEntity<String> response = asDana("/api/v1/transactions/search?q=e");
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertFalse(response.getBody().contains(MARCUS_CHECKING));
        assertEquals(HttpStatus.BAD_REQUEST, asDana("/api/v1/transactions/search?q=e&accountNumber=").getStatusCode());
    }

    @Test
    public void customerSearchesOwnAccount() {
        assertEquals(HttpStatus.OK,
                asDana("/api/v1/transactions/search?q=e&accountNumber=" + DANA_CHECKING).getStatusCode());
    }

    @Test
    public void staffSearchAnyOrAllAccounts() {
        assertEquals(HttpStatus.OK, asTeller("/api/v1/transactions/search?q=e").getStatusCode());
        assertEquals(HttpStatus.OK,
                asTeller("/api/v1/transactions/search?q=e&accountNumber=" + MARCUS_CHECKING).getStatusCode());
    }

    @Test
    public void customerCannotReadATransferTheyAreNotPartyTo() {
        String transferId = danaTransfers(DANA_CHECKING, DANA_SAVINGS);
        ResponseEntity<String> response = asMarcus("/api/v1/transfers/" + transferId);
        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertFalse(response.getBody().contains(DANA_CHECKING));
        assertFalse(response.getBody().contains(DANA_SAVINGS));
        // same answer as a transfer that does not exist, so IDs cannot be enumerated
        assertEquals(response.getBody().replace(transferId, "ID"),
                asMarcus("/api/v1/transfers/TRF-19990101-000001").getBody().replace("TRF-19990101-000001", "ID"));
    }

    @Test
    public void bothPartiesAndStaffReadATransfer() {
        String transferId = danaTransfers(DANA_CHECKING, MARCUS_CHECKING);
        assertEquals(HttpStatus.OK, asDana("/api/v1/transfers/" + transferId).getStatusCode());
        assertEquals(HttpStatus.OK, asMarcus("/api/v1/transfers/" + transferId).getStatusCode());
        assertEquals(HttpStatus.OK, asTeller("/api/v1/transfers/" + transferId).getStatusCode());
    }

    private String danaTransfers(String from, String to) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body = "{\"fromAccount\":\"" + from + "\",\"toAccount\":\"" + to + "\",\"amount\":\"1.00\"}";
        ResponseEntity<Map> response = rest.withBasicAuth("dana.whitfield", "Welcome1!")
                .postForEntity("/api/v1/transfers", new HttpEntity<String>(body, headers), Map.class);
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        return (String) response.getBody().get("transferId");
    }

    private void assertForbidden(ResponseEntity<String> response) {
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertEquals("{\"code\":\"FORBIDDEN\",\"message\":\"Not your account\"}", response.getBody());
    }

    private ResponseEntity<String> asDana(String path) {
        return get("dana.whitfield", "Welcome1!", path);
    }

    private ResponseEntity<String> asMarcus(String path) {
        return get("marcus.oyelaran", "Welcome1!", path);
    }

    private ResponseEntity<String> asTeller(String path) {
        return get("teller01", "Teller#2019", path);
    }

    private ResponseEntity<String> get(String user, String password, String path) {
        return rest.withBasicAuth(user, password).getForEntity(path, String.class);
    }
}
