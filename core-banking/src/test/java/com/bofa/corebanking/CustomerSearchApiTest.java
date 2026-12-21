package com.bofa.corebanking;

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

import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "bofa.seed.transactions-per-account=200")
public class CustomerSearchApiTest {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    public void surnameWithApostropheIsFound() {
        jdbc.update("DELETE FROM customer WHERE cif = ?", "100000099");
        jdbc.update("INSERT INTO customer (cif, first_name, last_name, email, phone, ssn_last4, segment, kyc_status, customer_since)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, DATE '2020-01-15')",
                "100000099", "Siobhan", "O'Brien", "siobhan.obrien@example.com", "+12125550100", "1234", "RETAIL", "VERIFIED");
        try {
            ResponseEntity<List> response = search("O'Brien", List.class);
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals(1, response.getBody().size());
            assertEquals("100000099", ((Map) response.getBody().get(0)).get("cif"));
        } finally {
            jdbc.update("DELETE FROM customer WHERE cif = ?", "100000099");
        }
    }

    @Test
    public void surnameWithApostropheAndNoMatchReturnsEmptyList() {
        ResponseEntity<String> response = search("D'Angelo", String.class);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("[]", response.getBody());
    }

    @Test
    public void injectionPayloadMatchesNothingAndLeaksNoSql() {
        ResponseEntity<String> response = search("' OR '1'='1", String.class);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("[]", response.getBody());
        assertFalse(response.getBody().contains("SELECT"));
    }

    @Test
    public void commentInjectionPayloadDoesNotReturnEveryCustomer() {
        ResponseEntity<String> response = search("x') OR 1=1 --", String.class);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("[]", response.getBody());
    }

    @Test
    public void prefixSearchIsStillCaseInsensitive() {
        ResponseEntity<List> response = search("oye", List.class);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(1, response.getBody().size());
        assertEquals("Oyelaran", ((Map) response.getBody().get(0)).get("lastName"));
    }

    private <T> ResponseEntity<T> search(String lastName, Class<T> type) {
        return rest.withBasicAuth("teller01", "Teller#2019")
                .getForEntity("/api/v1/customers?lastName={lastName}", type, lastName);
    }
}
