package com.bofa.statements;

import org.junit.AfterClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.junit4.SpringRunner;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** core-banking accepts the connection and never answers: the request thread must be released. */
@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"bofa.core-banking.connect-timeout-ms=500", "bofa.core-banking.read-timeout-ms=500"})
public class CoreBankingTimeoutTest {

    private static final ServerSocket HUNG_CORE_BANKING;

    static {
        try {
            HUNG_CORE_BANKING = new ServerSocket(0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        System.setProperty("bofa.core-banking.base-url",
                "http://localhost:" + HUNG_CORE_BANKING.getLocalPort() + "/api/v1");
    }

    @Autowired
    private TestRestTemplate rest;

    @AfterClass
    public static void stop() throws IOException {
        System.clearProperty("bofa.core-banking.base-url");
        HUNG_CORE_BANKING.close();
    }

    @Test(timeout = 10000)
    public void statementReturns504WhenCoreBankingDoesNotAnswer() {
        long start = System.currentTimeMillis();
        ResponseEntity<Map> response = rest.getForEntity("/api/v1/statements/104000123455?month=2026-10", Map.class);
        long elapsed = System.currentTimeMillis() - start;

        assertEquals(504, response.getStatusCodeValue());
        assertEquals("UPSTREAM_TIMEOUT", response.getBody().get("code"));
        assertTrue("released after " + elapsed + " ms", elapsed < 5000);
    }

    @Test(timeout = 10000)
    public void pdfReturns504WhenCoreBankingDoesNotAnswer() {
        ResponseEntity<String> response = rest.getForEntity("/api/v1/statements/104000123455/pdf?month=2026-10", String.class);

        assertEquals(504, response.getStatusCodeValue());
    }
}
