package com.bofa.corebanking;

import com.bofa.common.util.BankDates;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;

import java.util.Date;
import java.util.Map;

import static org.junit.Assert.assertEquals;

@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "bofa.seed.transactions-per-account=200")
public class HoldBalanceApiTest {

    /** Everyday Checking, ledger 1045.12, no seeded holds. */
    private static final String ACCOUNT = "211000048218";

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    public void holdLargerThanAvailableBalanceIsRejected() {
        int before = holdCount();
        ResponseEntity<Map> response = placeHold("5000.00");
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, response.getStatusCode());
        assertEquals("HOLD_EXCEEDS_AVAILABLE", response.getBody().get("code"));
        assertEquals(before, holdCount());
        assertEquals("1045.12", availableBalance());
    }

    @Test
    public void holdsCannotStackBeyondAvailableBalance() {
        jdbc.update("DELETE FROM funds_hold WHERE account_number = ?", ACCOUNT);
        assertEquals(HttpStatus.CREATED, placeHold("1000.00").getStatusCode());
        assertEquals("45.12", availableBalance());

        ResponseEntity<Map> oneCentOver = placeHold("45.13");
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, oneCentOver.getStatusCode());
        assertEquals("HOLD_EXCEEDS_AVAILABLE", oneCentOver.getBody().get("code"));

        assertEquals(HttpStatus.CREATED, placeHold("45.12").getStatusCode());
        assertEquals("0.00", availableBalance());
        jdbc.update("DELETE FROM funds_hold WHERE account_number = ?", ACCOUNT);
    }

    private int holdCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM funds_hold WHERE account_number = ?", Integer.class, ACCOUNT);
    }

    private String availableBalance() {
        Map account = rest.withBasicAuth("teller01", "Teller#2019")
                .getForObject("/api/v1/accounts/" + ACCOUNT, Map.class);
        return (String) account.get("availableBalance");
    }

    private ResponseEntity<Map> placeHold(String amount) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String releaseOn = BankDates.formatDate(BankDates.addDays(BankDates.businessDate(new Date()), 2));
        String body = "{\"amount\":\"" + amount + "\",\"reason\":\"CHK-DEP-HOLD\",\"releaseOn\":\"" + releaseOn + "\"}";
        return rest.withBasicAuth("teller01", "Teller#2019")
                .postForEntity("/api/v1/accounts/" + ACCOUNT + "/holds", new HttpEntity<String>(body, headers), Map.class);
    }
}
