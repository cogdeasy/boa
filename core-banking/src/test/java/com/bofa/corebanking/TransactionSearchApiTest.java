package com.bofa.corebanking;

import com.bofa.common.util.BankDates;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;

import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * BOF-28 / INC-4471: transaction search must stay bounded on the full seeded history
 * (60k postings per checking account), whatever the caller sends.
 */
@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:corebank-search;MODE=Oracle;DB_CLOSE_DELAY=-1")
public class TransactionSearchApiTest {

    private static final String CHECKING = "104000123455";
    private static final int WINDOW_DAYS = 90;
    private static final int MAX_ROWS = 200;
    private static final long SLO_P95_MS = 800;

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    public void searchNeverReturnsPostingsOlderThanTheWindow() {
        long history = jdbc.queryForObject("SELECT COUNT(*) FROM txn WHERE account_number = ?", Long.class, CHECKING);
        assertTrue("expected the full seeded history, got " + history, history >= 60000);

        String oldest = BankDates.formatDate(BankDates.addDays(BankDates.businessDate(new Date()), -WINDOW_DAYS));
        List<Map<String, Object>> hits = search("refund", CHECKING);
        assertFalse(hits.isEmpty());
        for (Map<String, Object> hit : hits) {
            assertEquals(CHECKING, hit.get("accountNumber"));
            assertTrue(String.valueOf(hit.get("description")).toLowerCase().contains("refund"));
            String businessDate = String.valueOf(hit.get("businessDate"));
            assertTrue("full-history scan is back: posting dated " + businessDate + " is older than " + oldest,
                    businessDate.compareTo(oldest) >= 0);
        }
    }

    @Test
    public void searchIsCappedAtMaxRows() {
        assertTrue(search("a", CHECKING, HttpStatus.BAD_REQUEST).isEmpty());
        assertTrue(search("co", CHECKING).size() <= MAX_ROWS);
        assertTrue(search("refund", null).size() <= MAX_ROWS);
    }

    @Test
    public void searchStaysUnderTheP95Slo() {
        String[] terms = {"refund", "zelle", "coffee", "irs", "venmo"};
        for (int i = 0; i < 5; i++) {
            search(terms[i], CHECKING);
        }
        long[] durations = new long[40];
        for (int i = 0; i < durations.length; i++) {
            long start = System.nanoTime();
            search(terms[i % terms.length], CHECKING);
            durations[i] = (System.nanoTime() - start) / 1000000;
        }
        Arrays.sort(durations);
        long p95 = durations[(int) Math.ceil(durations.length * 0.95) - 1];
        assertTrue("search p95 " + p95 + " ms breaches the " + SLO_P95_MS + " ms SLO", p95 < SLO_P95_MS);
    }

    @Test
    public void accountNumberAndQueryAreBoundNotConcatenated() {
        assertTrue(search("refund", "x' OR '1'='1").isEmpty());
        assertTrue(search("zz' OR '1'='1", CHECKING).isEmpty());
        assertTrue(search("%%", CHECKING).isEmpty());
    }

    private List<Map<String, Object>> search(String q, String accountNumber) {
        return search(q, accountNumber, HttpStatus.OK);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> search(String q, String accountNumber, HttpStatus expected) {
        String url = "/api/v1/transactions/search?q={q}" + (accountNumber == null ? "" : "&accountNumber={a}");
        TestRestTemplate teller = rest.withBasicAuth("teller01", "Teller#2019");
        if (expected != HttpStatus.OK) {
            assertEquals(expected, teller.getForEntity(url, Map.class, q, accountNumber).getStatusCode());
            return java.util.Collections.emptyList();
        }
        ResponseEntity<List> response = teller.getForEntity(url, List.class, q, accountNumber);
        assertEquals(expected, response.getStatusCode());
        return (List<Map<String, Object>>) response.getBody();
    }
}
