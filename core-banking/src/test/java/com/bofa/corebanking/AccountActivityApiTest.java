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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "bofa.seed.transactions-per-account=200")
public class AccountActivityApiTest {

    private static final String SAVINGS = "104000123463";

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    /** statements-service reads a period in pages of 500; a shorter page silently drops postings. */
    @Test
    public void pageHoldsTheRequestedNumberOfPostings() {
        Date today = BankDates.businessDate(new Date());
        String range = "from=" + BankDates.formatDate(BankDates.addDays(today, -150)) + "&to=" + BankDates.formatDate(today);
        Map body = rest.withBasicAuth("svc.payments", "Svc#Payments2020")
                .getForObject("/api/v1/accounts/104000123455/transactions?" + range + "&size=500", Map.class);

        int total = ((Number) body.get("total")).intValue();
        assertTrue("seed should give more than 100 postings in range, got " + total, total > 100 && total <= 500);
        assertEquals(total, ((List) body.get("content")).size());
    }

    /** A posting made between two page reads must not shift rows across pages or move the balance. */
    @Test
    public void laterPagesAreReadAgainstThePostingSetOfTheFirstPage() {
        Date today = BankDates.businessDate(new Date());
        String url = "/api/v1/accounts/" + SAVINGS + "/transactions?from=" + BankDates.formatDate(BankDates.addDays(today, -150))
                + "&to=" + BankDates.formatDate(today) + "&size=5";
        TestRestTemplate svc = rest.withBasicAuth("svc.payments", "Svc#Payments2020");

        Map first = svc.getForObject(url + "&page=0", Map.class);
        int total = ((Number) first.get("total")).intValue();
        assertTrue("need at least two pages, got " + total, total > 5);
        long asOfId = ((Number) first.get("asOfId")).longValue();
        String balance = String.valueOf(first.get("ledgerBalanceAsOf"));
        List<Long> expected = jdbc.queryForList("SELECT id FROM txn WHERE account_number = ? AND business_date BETWEEN ? AND ? "
                        + "ORDER BY posted_at DESC, id DESC", Long.class, SAVINGS,
                new java.sql.Date(BankDates.addDays(today, -150).getTime()), new java.sql.Date(today.getTime()));

        // a new posting lands at the front, as TransferService would post it
        BigDecimal after = new BigDecimal(balance).add(new BigDecimal("25.00"));
        jdbc.update("UPDATE account SET ledger_balance = ? WHERE account_number = ?", after, SAVINGS);
        jdbc.update("INSERT INTO txn (account_number, posted_at, business_date, txn_type, channel, amount, running_balance, "
                        + "description, status) VALUES (?, ?, ?, 'CREDIT', 'TRANSFER', 25.00, ?, 'ONLINE TRANSFER', 'POSTED')",
                SAVINGS, new java.sql.Timestamp(System.currentTimeMillis()), new java.sql.Date(today.getTime()), after);
        // a later balance change that is not the snapshot's business must not leak into it
        jdbc.update("UPDATE account SET ledger_balance = ledger_balance + 1000.00 WHERE account_number = ?", SAVINGS);

        List<Long> read = new ArrayList<Long>();
        for (Object row : (List) first.get("content")) {
            read.add(((Number) ((Map) row).get("id")).longValue());
        }
        for (int page = 1; read.size() < total; page++) {
            Map next = svc.getForObject(url + "&page=" + page + "&asOfId=" + asOfId, Map.class);
            assertEquals(total, ((Number) next.get("total")).intValue());
            assertEquals(balance, String.valueOf(next.get("ledgerBalanceAsOf")));
            for (Object row : (List) next.get("content")) {
                read.add(((Number) ((Map) row).get("id")).longValue());
            }
        }
        assertEquals(expected, read);

        Map fresh = svc.getForObject(url + "&page=0", Map.class);
        assertEquals(total + 1, ((Number) fresh.get("total")).intValue());
        assertEquals(after, new BigDecimal(String.valueOf(fresh.get("ledgerBalanceAsOf"))));
        assertEquals(new BigDecimal(String.valueOf(svc.getForObject("/api/v1/accounts/" + SAVINGS, Map.class).get("ledgerBalance")))
                .subtract(new BigDecimal("1000.00")), after);
    }

    @Test
    public void pageSizeIsBounded() {
        TestRestTemplate svc = rest.withBasicAuth("svc.payments", "Svc#Payments2020");
        String url = "/api/v1/accounts/104000123455/transactions?";
        for (String query : new String[]{"size=501", "size=100000000", "size=0", "size=-1", "page=-1", "asOfId=-1"}) {
            ResponseEntity<Map> response = svc.getForEntity(url + query, Map.class);
            assertEquals(query, HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertEquals(query, "INVALID_PAGE", response.getBody().get("code"));
        }
        assertEquals(HttpStatus.OK, svc.getForEntity(url + "size=500&page=4000000", Map.class).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, rest.getForEntity(url + "size=5", Map.class).getStatusCode());
    }
}
