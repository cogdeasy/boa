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
public class HoldApiTest {

    private static final String ACCOUNT = "104000123455";

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    public void holdWithReleaseDateAYearInThePastIsRejected() {
        int before = holdCount();
        ResponseEntity<Map> response = placeHold("teller01", "Teller#2019", daysFromBusinessDate(-365));
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("INVALID_RELEASE_DATE", response.getBody().get("code"));
        assertEquals(before, holdCount());
    }

    @Test
    public void holdWithReleaseDateOneDayBeforeBusinessDateIsRejected() {
        ResponseEntity<Map> response = placeHold("teller01", "Teller#2019", daysFromBusinessDate(-1));
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("INVALID_RELEASE_DATE", response.getBody().get("code"));
    }

    @Test
    public void holdWithFutureReleaseDateIsPlaced() {
        int before = holdCount();
        ResponseEntity<Map> response = placeHold("teller01", "Teller#2019", daysFromBusinessDate(2));
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals("ACTIVE", response.getBody().get("status"));
        assertEquals(before + 1, holdCount());
    }

    @Test
    public void customerCannotPlaceHold() {
        ResponseEntity<Map> response = placeHold("dana.whitfield", "Welcome1!", daysFromBusinessDate(2));
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
    }

    private static String daysFromBusinessDate(int days) {
        return BankDates.formatDate(BankDates.addDays(BankDates.businessDate(new Date()), days));
    }

    private int holdCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM funds_hold WHERE account_number = ?", Integer.class, ACCOUNT);
    }

    private ResponseEntity<Map> placeHold(String user, String password, String releaseOn) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body = "{\"amount\":\"100.00\",\"reason\":\"CHK-DEP-HOLD\",\"releaseOn\":\"" + releaseOn + "\"}";
        return rest.withBasicAuth(user, password)
                .postForEntity("/api/v1/accounts/" + ACCOUNT + "/holds", new HttpEntity<String>(body, headers), Map.class);
    }
}
