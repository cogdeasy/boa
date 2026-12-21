package com.bofa.corebanking;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "bofa.seed.transactions-per-account=200")
public class ApiDocsSecurityTest {

    private static final String[] DOC_PATHS = {
            "/v2/api-docs", "/swagger-ui.html", "/swagger-resources", "/webjars/springfox-swagger-ui/springfox.js"
    };

    @Autowired
    private TestRestTemplate rest;

    @Test
    public void anonymousCallerIsRefused() {
        for (String path : DOC_PATHS) {
            assertEquals(path, HttpStatus.UNAUTHORIZED, rest.getForEntity(path, String.class).getStatusCode());
        }
    }

    @Test
    public void customerIsForbidden() {
        for (String path : DOC_PATHS) {
            assertEquals(path, HttpStatus.FORBIDDEN,
                    rest.withBasicAuth("dana.whitfield", "Welcome1!").getForEntity(path, String.class).getStatusCode());
        }
    }

    @Test
    public void tellerAndOpsCanReadTheSpec() {
        ResponseEntity<String> teller = rest.withBasicAuth("teller01", "Teller#2019").getForEntity("/v2/api-docs", String.class);
        assertEquals(HttpStatus.OK, teller.getStatusCode());
        assertTrue(teller.getBody().contains("/api/v1/ops/eod/run"));
        assertEquals(HttpStatus.OK,
                rest.withBasicAuth("ops.batch", "Ops#Batch1").getForEntity("/swagger-ui.html", String.class).getStatusCode());
    }
}
