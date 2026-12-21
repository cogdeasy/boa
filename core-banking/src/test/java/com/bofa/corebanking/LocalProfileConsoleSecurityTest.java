package com.bofa.corebanking;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;

import static org.junit.Assert.assertEquals;

@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
@TestPropertySource(properties = {
        "bofa.seed.transactions-per-account=200",
        "spring.datasource.url=jdbc:h2:mem:corebank-local;MODE=Oracle;DB_CLOSE_DELAY=-1"
})
public class LocalProfileConsoleSecurityTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    public void consoleNeedsLoginEvenInLocalProfile() {
        assertEquals(HttpStatus.UNAUTHORIZED, rest.getForEntity("/h2-console/", String.class).getStatusCode());
    }

    @Test
    public void consoleIsRefusedForCustomerAndTeller() {
        assertEquals(HttpStatus.FORBIDDEN, rest.withBasicAuth("dana.whitfield", "Welcome1!")
                .getForEntity("/h2-console/", String.class).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, rest.withBasicAuth("teller01", "Teller#2019")
                .getForEntity("/h2-console/", String.class).getStatusCode());
    }

    @Test
    public void opsReachesConsoleFramedBySameOriginOnly() {
        ResponseEntity<String> response = rest.withBasicAuth("ops.batch", "Ops#Batch1")
                .getForEntity("/h2-console/", String.class);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("SAMEORIGIN", response.getHeaders().getFirst("X-Frame-Options"));
    }
}
