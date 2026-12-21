package com.bofa.corebanking;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "bofa.seed.transactions-per-account=200")
public class AccountAccessApiTest {

    private static final String DANA_CHECKING = "104000123455";
    private static final String MARCUS_CHECKING = "211000048218";
    private static final String SUSPENSE_GL = "307000555010";

    @Autowired
    private TestRestTemplate rest;

    @Test
    public void customerCannotReadAnotherCustomersAccount() {
        ResponseEntity<String> response = asDana("/api/v1/accounts/" + MARCUS_CHECKING);
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertFalse(response.getBody().contains("ledgerBalance"));
    }

    @Test
    public void customerCannotReadAnotherCustomersTransactions() {
        ResponseEntity<String> response = asDana("/api/v1/accounts/" + MARCUS_CHECKING + "/transactions");
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertFalse(response.getBody().contains("content"));
    }

    @Test
    public void customerCannotReadGeneralLedgerAccount() {
        assertEquals(HttpStatus.FORBIDDEN, asDana("/api/v1/accounts/" + SUSPENSE_GL).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, asDana("/api/v1/accounts/" + SUSPENSE_GL + "/transactions").getStatusCode());
    }

    @Test
    public void customerCannotProbeForUnknownAccountNumbers() {
        assertEquals(HttpStatus.FORBIDDEN, asDana("/api/v1/accounts/999999999999").getStatusCode());
    }

    @Test
    public void customerReadsOwnAccountAndTransactions() {
        ResponseEntity<Map> account = rest.withBasicAuth("dana.whitfield", "Welcome1!")
                .getForEntity("/api/v1/accounts/" + DANA_CHECKING, Map.class);
        assertEquals(HttpStatus.OK, account.getStatusCode());
        assertEquals("100000001", account.getBody().get("cif"));
        assertEquals(HttpStatus.OK, asDana("/api/v1/accounts/" + DANA_CHECKING + "/transactions").getStatusCode());
    }

    @Test
    public void tellerReadsAnyAccountAndTransactions() {
        TestRestTemplate teller = rest.withBasicAuth("teller01", "Teller#2019");
        assertEquals(HttpStatus.OK, teller.getForEntity("/api/v1/accounts/" + MARCUS_CHECKING, String.class).getStatusCode());
        assertEquals(HttpStatus.OK,
                teller.getForEntity("/api/v1/accounts/" + MARCUS_CHECKING + "/transactions", String.class).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, teller.getForEntity("/api/v1/accounts/999999999999", String.class).getStatusCode());
    }

    private ResponseEntity<String> asDana(String path) {
        return rest.withBasicAuth("dana.whitfield", "Welcome1!").getForEntity(path, String.class);
    }
}
