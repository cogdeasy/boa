package com.bofa.corebanking;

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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "bofa.seed.transactions-per-account=200")
public class HoldApiTest {

    private static final String HOLDS = "/api/v1/accounts/104000123455/holds";

    @Autowired
    private TestRestTemplate rest;

    @Test
    public void holdWithoutReleaseOnIsRejectedWithValidationError() {
        ResponseEntity<Map> response = placeHold("teller01", "Teller#2019", "{\"amount\":\"250.00\",\"reason\":\"LEGAL\"}");
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("VALIDATION", response.getBody().get("code"));
        assertEquals("releaseOn is required (yyyy-MM-dd)", response.getBody().get("message"));
        assertFalse(response.getBody().containsKey("detail"));
    }

    @Test
    public void holdWithBlankReleaseOnIsRejectedWithValidationError() {
        ResponseEntity<Map> response = placeHold("teller01", "Teller#2019",
                "{\"amount\":\"250.00\",\"reason\":\"LEGAL\",\"releaseOn\":\"  \"}");
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("VALIDATION", response.getBody().get("code"));
    }

    @Test
    public void holdWithReleaseOnIsPlaced() {
        ResponseEntity<Map> response = placeHold("teller01", "Teller#2019",
                "{\"amount\":\"250.00\",\"reason\":\"LEGAL\",\"releaseOn\":\"2027-01-15\"}");
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertNotNull(response.getBody().get("holdId"));
        assertEquals("ACTIVE", response.getBody().get("status"));
        assertEquals("2027-01-15", response.getBody().get("releaseOn"));
    }

    @Test
    public void customerCannotPlaceHold() {
        ResponseEntity<Map> response = placeHold("dana.whitfield", "Welcome1!",
                "{\"amount\":\"250.00\",\"reason\":\"LEGAL\",\"releaseOn\":\"2027-01-15\"}");
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
    }

    private ResponseEntity<Map> placeHold(String user, String password, String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return rest.withBasicAuth(user, password).postForEntity(HOLDS, new HttpEntity<String>(body, headers), Map.class);
    }
}
