package com.bofa.corebanking;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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

@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "bofa.seed.transactions-per-account=200")
public class TransferApiTest {

    @Autowired
    private TestRestTemplate rest;

    @Value("${bofa.payments-hub.service-user}")
    private String paymentsUser;

    @Value("${bofa.payments-hub.service-password}")
    private String paymentsPassword;

    @Test
    public void customerCanMoveMoneyBetweenOwnAccounts() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body = "{\"fromAccount\":\"104000123455\",\"toAccount\":\"104000123463\",\"amount\":\"10.00\",\"memo\":\"test\"}";
        ResponseEntity<Map> response = rest.withBasicAuth("dana.whitfield", "Welcome1!")
                .postForEntity("/api/v1/transfers", new HttpEntity<String>(body, headers), Map.class);
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals("POSTED", response.getBody().get("status"));
    }

    @Test
    public void cardPaymentUnderPerTransferLimitPosts() {
        ResponseEntity<Map> response = transfer("104000123463", "440000528719", "250.00");
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals("POSTED", response.getBody().get("status"));
    }

    @Test
    public void cardPaymentOverPerTransferLimitIsRejected() {
        ResponseEntity<Map> response = transfer("104000123463", "440000528719", "15000.01");
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, response.getStatusCode());
        assertEquals("LIMIT_EXCEEDED", response.getBody().get("code"));
        assertEquals("Amount exceeds the per-transfer limit of 15000.00 for CC-VISA", response.getBody().get("message"));
    }

    private ResponseEntity<Map> transfer(String from, String to, String amount) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body = "{\"fromAccount\":\"" + from + "\",\"toAccount\":\"" + to + "\",\"amount\":\"" + amount + "\"}";
        return rest.withBasicAuth("dana.whitfield", "Welcome1!")
                .postForEntity("/api/v1/transfers", new HttpEntity<String>(body, headers), Map.class);
    }

    @Test
    public void customerCannotReadAnotherCustomersProfile() {
        ResponseEntity<String> response = rest.withBasicAuth("dana.whitfield", "Welcome1!")
                .getForEntity("/api/v1/customers/100000002", String.class);
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
    }

    @Test
    public void customerResolvesOwnProfile() {
        ResponseEntity<Map> response = rest.withBasicAuth("dana.whitfield", "Welcome1!")
                .getForEntity("/api/v1/customers/me", Map.class);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("100000001", response.getBody().get("cif"));
    }

    @Test
    public void tellerCannotUseCustomerSelfEndpoint() {
        ResponseEntity<String> response = rest.withBasicAuth("teller01", "Teller#2019")
                .getForEntity("/api/v1/customers/me", String.class);
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
    }

    private static final String SUSPENSE = "307000555010";
    private static final String DANA_CHECKING = "104000123455";
    private static final String MARCUS_CHECKING = "211000048218";
    private static final String MARCUS_SAVINGS = "211000048226";
    private static final String PRIYA_CHECKING = "104000198762";

    @Test
    public void tellerCannotDebitTheSuspenseLedger() {
        assertForbidden(transferAs("teller01", "Teller#2019", SUSPENSE, DANA_CHECKING, "5.00"));
    }

    @Test
    public void opsCannotDebitTheSuspenseLedger() {
        assertForbidden(transferAs("ops.batch", "Ops#Batch1", SUSPENSE, DANA_CHECKING, "5.00"));
    }

    @Test
    public void paymentsHubCannotDebitTheSuspenseLedger() {
        assertForbidden(transferAs(paymentsUser, paymentsPassword, SUSPENSE, DANA_CHECKING, "5.00"));
    }

    @Test
    public void customerCannotDebitTheSuspenseLedger() {
        assertForbidden(transferAs("dana.whitfield", "Welcome1!", SUSPENSE, DANA_CHECKING, "5.00"));
    }

    @Test
    public void customerCannotDebitAnotherCustomersAccount() {
        assertForbidden(transferAs("dana.whitfield", "Welcome1!", MARCUS_CHECKING, DANA_CHECKING, "5.00"));
    }

    @Test
    public void opsCannotMoveCustomerMoneyToAnotherCustomerAccount() {
        assertForbidden(transferAs("ops.batch", "Ops#Batch1", MARCUS_CHECKING, DANA_CHECKING, "5.00"));
    }

    @Test
    public void paymentsHubCannotMoveCustomerMoneyToAnotherCustomerAccount() {
        assertForbidden(transferAs(paymentsUser, paymentsPassword, MARCUS_CHECKING, DANA_CHECKING, "5.00"));
    }

    @Test
    public void opsBatchLoginCannotPostToSuspense() {
        assertForbidden(transferAs("ops.batch", "Ops#Batch1", MARCUS_CHECKING, SUSPENSE, "5.00"));
    }

    @Test
    public void paymentsHubPostsCustomerFundsToSuspense() {
        ResponseEntity<Map> response = transferAs(paymentsUser, paymentsPassword, MARCUS_CHECKING, SUSPENSE, "5.00");
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals("POSTED", response.getBody().get("status"));
    }

    @Test
    public void tellerCanMoveMoneyBetweenCustomerAccounts() {
        ResponseEntity<Map> response = transferAs("teller01", "Teller#2019", MARCUS_SAVINGS, MARCUS_CHECKING, "5.00");
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
    }

    @Test
    public void tellerTransfersAreSubjectToTheDailyLimit() {
        ResponseEntity<Map> response = transferAs("teller01", "Teller#2019", MARCUS_SAVINGS, MARCUS_CHECKING, "2500.01");
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, response.getStatusCode());
        assertEquals("LIMIT_EXCEEDED", response.getBody().get("code"));
    }

    @Test
    public void paymentsHubPostingsAreSubjectToTheDailyLimit() {
        ResponseEntity<Map> response = transferAs(paymentsUser, paymentsPassword, PRIYA_CHECKING, SUSPENSE, "25000.01");
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, response.getStatusCode());
        assertEquals("LIMIT_EXCEEDED", response.getBody().get("code"));
    }

    private static void assertForbidden(ResponseEntity<Map> response) {
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertEquals("FORBIDDEN", response.getBody().get("code"));
    }

    private ResponseEntity<Map> transferAs(String user, String password, String from, String to, String amount) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body = "{\"fromAccount\":\"" + from + "\",\"toAccount\":\"" + to + "\",\"amount\":\"" + amount + "\"}";
        return rest.withBasicAuth(user, password)
                .postForEntity("/api/v1/transfers", new HttpEntity<String>(body, headers), Map.class);
    }
}
