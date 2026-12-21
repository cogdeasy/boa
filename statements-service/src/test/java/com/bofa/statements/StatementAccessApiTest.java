package com.bofa.statements;

import com.bofa.statements.client.CoreBankingClient;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.embedded.LocalServerPort;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.junit4.SpringRunner;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Who may read a statement. Runs the real service over HTTP against {@link CoreBankingStub}.
 * Dana (CIF 100000001) owns 104000123455; Marcus (CIF 100000002) owns 211000048218.
 */
@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class StatementAccessApiTest {

    private static final String DANA_ACCOUNT = "104000123455";
    private static final String MARCUS_ACCOUNT = "211000048218";
    private static final String SUSPENSE_GL = "307000555010";

    private static final CoreBankingStub CORE;

    static {
        try {
            CORE = new CoreBankingStub();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        System.setProperty("bofa.core-banking.base-url", CORE.baseUrl());
        System.setProperty("bofa.core-banking.username", CoreBankingStub.SERVICE_USER);
        System.setProperty("bofa.core-banking.password", CoreBankingStub.SERVICE_PASSWORD);
    }

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private CoreBankingClient coreBanking;

    @Before
    public void reset() {
        CORE.reset();
    }

    private TestRestTemplate dana() {
        return rest.withBasicAuth("dana.whitfield", CoreBankingStub.CUSTOMER_PASSWORD);
    }

    private static String json(String account) {
        return "/api/v1/statements/" + account + "?month=2026-10";
    }

    private static String pdf(String account) {
        return "/api/v1/statements/" + account + "/pdf?month=2026-10";
    }

    private void assertAccountNeverRead(String account) {
        for (String request : CORE.requests()) {
            assertFalse("core-banking was asked for the account: " + request,
                    request.contains("/accounts/" + account));
        }
    }

    @Test
    public void noCredentialsIsRefusedWith401() {
        ResponseEntity<String> json = rest.getForEntity(json(DANA_ACCOUNT), String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, json.getStatusCode());
        assertFalse(String.valueOf(json.getBody()).contains("closingBalance"));

        assertEquals(HttpStatus.UNAUTHORIZED, rest.getForEntity(pdf(DANA_ACCOUNT), byte[].class).getStatusCode());
        assertTrue("no upstream call for an anonymous caller", CORE.requests().isEmpty());
    }

    @Test
    public void wrongPasswordIsRefusedWith401() {
        ResponseEntity<String> response = rest.withBasicAuth("dana.whitfield", "not-her-password")
                .getForEntity(json(DANA_ACCOUNT), String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        assertAccountNeverRead(DANA_ACCOUNT);
    }

    @Test
    public void customerIsRefusedAnotherCustomersAccountWith403() {
        ResponseEntity<String> json = dana().getForEntity(json(MARCUS_ACCOUNT), String.class);
        assertEquals(HttpStatus.FORBIDDEN, json.getStatusCode());
        assertFalse(String.valueOf(json.getBody()).contains("closingBalance"));

        assertEquals(HttpStatus.FORBIDDEN, dana().getForEntity(pdf(MARCUS_ACCOUNT), byte[].class).getStatusCode());
        assertAccountNeverRead(MARCUS_ACCOUNT);
    }

    @Test
    public void customerIsRefusedTheSuspenseLedgerWith403() {
        assertEquals(HttpStatus.FORBIDDEN, dana().getForEntity(json(SUSPENSE_GL), String.class).getStatusCode());
        assertAccountNeverRead(SUSPENSE_GL);
    }

    @Test
    public void customerIsRefusedAnUnknownAccountWith403LikeAnyAccountNotTheirs() {
        // valid check digit, not an account: must not be distinguishable from someone else's account
        assertEquals(HttpStatus.FORBIDDEN, dana().getForEntity(json("104000999995"), String.class).getStatusCode());
    }

    @Test
    public void customerReadsOwnStatementAsJsonAndPdf() {
        ResponseEntity<Map> json = dana().getForEntity(json(DANA_ACCOUNT), Map.class);
        assertEquals(HttpStatus.OK, json.getStatusCode());
        assertEquals(DANA_ACCOUNT, json.getBody().get("accountNumber"));
        assertEquals("1000.00", json.getBody().get("closingBalance"));
        assertEquals(1, ((List<?>) json.getBody().get("lines")).size());

        ResponseEntity<byte[]> pdf = dana().getForEntity(pdf(DANA_ACCOUNT), byte[].class);
        assertEquals(HttpStatus.OK, pdf.getStatusCode());
        assertEquals(MediaType.APPLICATION_PDF, pdf.getHeaders().getContentType());
    }

    @Test
    public void tellerReadsAnyAccount() {
        TestRestTemplate teller = rest.withBasicAuth("teller01", CoreBankingStub.TELLER_PASSWORD);
        assertEquals(HttpStatus.OK, teller.getForEntity(json(MARCUS_ACCOUNT), Map.class).getStatusCode());
        assertEquals(HttpStatus.OK, teller.getForEntity(json(SUSPENSE_GL), Map.class).getStatusCode());
    }

    @Test
    public void malformedAccountNumberIsRejectedWith400BeforeAnyAccountRead() {
        TestRestTemplate teller = rest.withBasicAuth("teller01", CoreBankingStub.TELLER_PASSWORD);
        for (String bad : new String[] {"104000123456", "1040001234", "10400012345a", "104000123455%3Fsize=1"}) {
            ResponseEntity<String> response = teller.getForEntity(
                    URI.create("http://localhost:" + port + "/api/v1/statements/" + bad + "?month=2026-10"),
                    String.class);
            assertEquals(bad, HttpStatus.BAD_REQUEST, response.getStatusCode());
        }
        for (String request : CORE.requests()) {
            assertTrue("only the credential check may reach core-banking: " + request,
                    request.endsWith("/customers/me"));
        }
    }

    @Test
    public void clientSendsAccountNumberAsOneEncodedPathSegment() {
        try {
            coreBanking.getAccount("104000123455/../../customers?lastName=");
        } catch (RuntimeException expected) {
            // 404 from the stub
        }
        List<String> requests = CORE.requests();
        assertEquals(1, requests.size());
        assertEquals("svc.payments GET /api/v1/accounts/104000123455%2F..%2F..%2Fcustomers%3FlastName%3D",
                requests.get(0));
    }

    @Test
    public void healthStaysOpenAndOtherManagementEndpointsAreClosed() {
        assertEquals(HttpStatus.OK, rest.getForEntity("/health", String.class).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, rest.getForEntity("/env", String.class).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, rest.getForEntity("/v2/api-docs", String.class).getStatusCode());
    }
}
