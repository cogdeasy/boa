package com.bofa.statements.web;

import com.bofa.statements.client.CoreBankingClient;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.junit4.SpringRunner;

import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyString;
import static org.mockito.Matchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** CWE-306 regression: statements must not be served without the caller's own credentials. */
@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class StatementAuthApiTest {

    private static final String DANA_ACCOUNT = "104000123455";
    private static final String MARCUS_ACCOUNT = "211000048218";
    private static final String JSON = "/api/v1/statements/{account}?month=2026-11";
    private static final String PDF = "/api/v1/statements/{account}/pdf?month=2026-11";

    @Autowired
    private TestRestTemplate rest;

    @MockBean
    private CoreBankingClient coreBanking;

    @Before
    public void coreBankingStub() {
        given(coreBanking.resolveCaller("dana.whitfield", "Welcome1!")).willReturn("100000001");
        given(coreBanking.resolveCaller("teller01", "Teller#2019")).willReturn(CoreBankingClient.STAFF);
        given(coreBanking.getAccount(DANA_ACCOUNT)).willReturn(account("100000001"));
        given(coreBanking.getAccount(MARCUS_ACCOUNT)).willReturn(account("100000002"));
        given(coreBanking.getTransactions(anyString(), any(Date.class), any(Date.class)))
                .willReturn(Collections.<Map<String, Object>>emptyList());
    }

    @Test
    public void anonymousCallerIsRefused() {
        assertEquals(HttpStatus.UNAUTHORIZED, rest.getForEntity(JSON, String.class, MARCUS_ACCOUNT).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, rest.getForEntity(PDF, String.class, MARCUS_ACCOUNT).getStatusCode());
        verify(coreBanking, never()).getAccount(anyString());
    }

    @Test
    public void wrongPasswordIsRefused() {
        ResponseEntity<String> response = rest.withBasicAuth("dana.whitfield", "nope")
                .getForEntity(JSON, String.class, DANA_ACCOUNT);
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        verify(coreBanking, never()).getAccount(anyString());
    }

    @Test
    public void customerReadsOwnStatement() {
        ResponseEntity<Map> response = rest.withBasicAuth("dana.whitfield", "Welcome1!")
                .getForEntity(JSON, Map.class, DANA_ACCOUNT);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(DANA_ACCOUNT, response.getBody().get("accountNumber"));
        assertEquals("100.00", response.getBody().get("closingBalance"));
    }

    @Test
    public void customerCannotReadAnotherCustomersStatement() {
        ResponseEntity<Map> json = rest.withBasicAuth("dana.whitfield", "Welcome1!")
                .getForEntity(JSON, Map.class, MARCUS_ACCOUNT);
        assertEquals(HttpStatus.FORBIDDEN, json.getStatusCode());
        assertNull(json.getBody().get("lines"));
        assertNull(json.getBody().get("closingBalance"));
        assertEquals(HttpStatus.FORBIDDEN, rest.withBasicAuth("dana.whitfield", "Welcome1!")
                .getForEntity(PDF, String.class, MARCUS_ACCOUNT).getStatusCode());
        verify(coreBanking, never()).getTransactions(eq(MARCUS_ACCOUNT), any(Date.class), any(Date.class));
    }

    @Test
    public void tellerReadsAnyStatement() {
        ResponseEntity<Map> response = rest.withBasicAuth("teller01", "Teller#2019")
                .getForEntity(JSON, Map.class, MARCUS_ACCOUNT);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(MARCUS_ACCOUNT, response.getBody().get("accountNumber"));
    }

    private static Map<String, Object> account(String cif) {
        Map<String, Object> account = new HashMap<String, Object>();
        account.put("cif", cif);
        account.put("ledgerBalance", "100.00");
        account.put("maskedNumber", "********0000");
        account.put("nickname", "Test");
        return account;
    }
}
