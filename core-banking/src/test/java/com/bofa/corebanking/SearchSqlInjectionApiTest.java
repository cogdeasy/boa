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
import static org.junit.Assert.assertTrue;

@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "bofa.seed.transactions-per-account=200")
public class SearchSqlInjectionApiTest {

    private static final String CUSTOMER_UNION = "x') UNION SELECT username, password_hash, role, NULL, NULL, NULL, NULL, NULL, "
            + "NULL FROM app_user --";
    private static final String TXN_UNION =
            "x' UNION SELECT 1,username,NULL,NULL,role,NULL,0,0,password_hash,NULL,NULL FROM app_user --";

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    public void surnameWithApostropheIsSearchedNormally() {
        jdbc.update("INSERT INTO customer (cif, first_name, last_name, email, phone, ssn_last4, segment, kyc_status, customer_since) "
                + "VALUES ('100000099', 'Siobhan', 'O''Brien', 'siobhan.obrien@example.com', '+12125550100', '0001', 'RETAIL', "
                + "'VERIFIED', '2020-01-01')");
        try {
            ResponseEntity<List> response = customers("O'Brien");
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals(1, response.getBody().size());
            assertEquals("100000099", ((Map) response.getBody().get(0)).get("cif"));
        } finally {
            jdbc.update("DELETE FROM customer WHERE cif = '100000099'");
        }
    }

    @Test
    public void surnamePrefixSearchIsUnchanged() {
        ResponseEntity<List> response = customers("oye");
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(1, response.getBody().size());
        assertEquals("100000002", ((Map) response.getBody().get(0)).get("cif"));
    }

    @Test
    public void unionSelectInLastNameIsRejected() {
        assertRejectedWithoutSqlDetail(rest.withBasicAuth("teller01", "Teller#2019")
                .getForEntity("/api/v1/customers?lastName={v}", String.class, CUSTOMER_UNION));
    }

    @Test
    public void quoteOnlyLastNameReturnsEmptyList() {
        ResponseEntity<List> response = customers("'");
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(response.getBody().isEmpty());
    }

    @Test
    public void wildcardInLastNameIsRejected() {
        assertRejectedWithoutSqlDetail(rest.withBasicAuth("teller01", "Teller#2019")
                .getForEntity("/api/v1/customers?lastName={v}", String.class, "%"));
    }

    @Test
    public void overlongLastNameIsRejected() {
        StringBuilder name = new StringBuilder();
        for (int i = 0; i < 65; i++) {
            name.append('a');
        }
        assertRejectedWithoutSqlDetail(rest.withBasicAuth("teller01", "Teller#2019")
                .getForEntity("/api/v1/customers?lastName={v}", String.class, name.toString()));
    }

    @Test
    public void transactionSearchStillFindsPostings() {
        String description = jdbc.queryForObject(
                "SELECT description FROM txn WHERE account_number = '104000123455' ORDER BY id LIMIT 1", String.class);
        ResponseEntity<List> response = rest.withBasicAuth("dana.whitfield", "Welcome1!")
                .getForEntity("/api/v1/transactions/search?q={q}&accountNumber={a}", List.class,
                        description.toUpperCase(), "104000123455");
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertFalse(response.getBody().isEmpty());
        for (Object row : response.getBody()) {
            assertEquals("104000123455", ((Map) row).get("accountNumber"));
        }
    }

    @Test
    public void unionSelectInQueryReturnsEmptyList() {
        ResponseEntity<String> response = rest.withBasicAuth("dana.whitfield", "Welcome1!")
                .getForEntity("/api/v1/transactions/search?q={q}", String.class, TXN_UNION);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("[]", response.getBody());
    }

    @Test
    public void wildcardsInQueryAreMatchedLiterally() {
        ResponseEntity<String> percent = rest.withBasicAuth("dana.whitfield", "Welcome1!")
                .getForEntity("/api/v1/transactions/search?q={q}", String.class, "%");
        assertEquals(HttpStatus.OK, percent.getStatusCode());
        assertEquals("[]", percent.getBody());
        ResponseEntity<String> underscore = rest.withBasicAuth("dana.whitfield", "Welcome1!")
                .getForEntity("/api/v1/transactions/search?q={q}", String.class, "_");
        assertEquals(HttpStatus.OK, underscore.getStatusCode());
        assertEquals("[]", underscore.getBody());
    }

    @Test
    public void overlongQueryIsRejected() {
        StringBuilder q = new StringBuilder();
        for (int i = 0; i < 101; i++) {
            q.append('a');
        }
        assertRejectedWithoutSqlDetail(rest.withBasicAuth("dana.whitfield", "Welcome1!")
                .getForEntity("/api/v1/transactions/search?q={q}", String.class, q.toString()));
    }

    @Test
    public void unionSelectInAccountNumberIsRejected() {
        assertRejectedWithoutSqlDetail(rest.withBasicAuth("dana.whitfield", "Welcome1!")
                .getForEntity("/api/v1/transactions/search?q={q}&accountNumber={a}", String.class, "a", TXN_UNION));
    }

    @Test
    public void accountNumberWithBadCheckDigitIsRejected() {
        assertRejectedWithoutSqlDetail(rest.withBasicAuth("dana.whitfield", "Welcome1!")
                .getForEntity("/api/v1/transactions/search?q={q}&accountNumber={a}", String.class, "a", "104000123456"));
    }

    private ResponseEntity<List> customers(String lastName) {
        return rest.withBasicAuth("teller01", "Teller#2019")
                .getForEntity("/api/v1/customers?lastName={v}", List.class, lastName);
    }

    private static void assertRejectedWithoutSqlDetail(ResponseEntity<String> response) {
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        String body = response.getBody();
        assertFalse(body, body.contains("SELECT"));
        assertFalse(body, body.contains("password_hash"));
        assertFalse(body, body.contains("Exception"));
    }
}
