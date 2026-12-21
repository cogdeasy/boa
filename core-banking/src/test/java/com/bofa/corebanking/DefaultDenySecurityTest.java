package com.bofa.corebanking;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;
import org.springframework.web.client.ResponseExtractor;

import java.io.IOException;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "bofa.seed.transactions-per-account=200")
public class DefaultDenySecurityTest {

    private static final String[] MANAGEMENT_AND_CONSOLE_PATHS = {
            "/heapdump", "/env", "/trace", "/dump", "/loggers", "/beans", "/mappings", "/configprops",
            "/metrics", "/autoconfig", "/auditevents", "/info",
            "/env.json", "/env/", "/env/spring.datasource.password", "/metrics/mem", "/loggers/ROOT", "/heapdump/",
            "/h2-console", "/h2-console/", "/h2-console/login.jsp", "/h2-console/login.do",
            "/no-such-page"
    };

    private static final String[] HOLD_PATHS = {
            "/api/v1/accounts/104000123455/holds",
            "/api/v1/accounts/104000123455/holds/",
            "/api/v1/accounts/104000123455/holds.json"
    };

    private static final String HOLD_BODY =
            "{\"amount\":\"1.00\",\"reason\":\"CHK-DEP-HOLD\",\"releaseOn\":\"2030-01-02\"}";

    @Autowired
    private TestRestTemplate rest;

    @Test
    public void anonymousCallerIsRefusedOnManagementAndConsolePaths() {
        for (String path : MANAGEMENT_AND_CONSOLE_PATHS) {
            assertEquals(path, HttpStatus.UNAUTHORIZED, status(rest, HttpMethod.GET, path));
        }
    }

    @Test
    public void customerCannotChangeLogLevels() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> response = rest.withBasicAuth("dana.whitfield", "Welcome1!").postForEntity(
                "/loggers/com.bofa", new HttpEntity<String>("{\"configuredLevel\":\"OFF\"}", headers), String.class);
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
    }

    @Test
    public void customerAndTellerAreRefusedOnManagementAndConsolePaths() {
        TestRestTemplate customer = rest.withBasicAuth("dana.whitfield", "Welcome1!");
        TestRestTemplate teller = rest.withBasicAuth("teller01", "Teller#2019");
        for (String path : MANAGEMENT_AND_CONSOLE_PATHS) {
            assertRefused("customer " + path, status(customer, HttpMethod.GET, path));
            assertRefused("teller " + path, status(teller, HttpMethod.GET, path));
        }
    }

    @Test
    public void heapDumpAndDatabaseConsoleAreNotServedToAnyRole() {
        TestRestTemplate ops = rest.withBasicAuth("ops.batch", "Ops#Batch1");
        for (String path : new String[] {"/heapdump", "/h2-console", "/h2-console/login.jsp"}) {
            assertRefused("ops " + path, status(ops, HttpMethod.GET, path));
        }
    }

    @Test
    public void opsCanStillReadManagementEndpoints() {
        TestRestTemplate ops = rest.withBasicAuth("ops.batch", "Ops#Batch1");
        assertEquals(HttpStatus.OK, status(ops, HttpMethod.GET, "/metrics"));
        assertEquals(HttpStatus.OK, status(ops, HttpMethod.GET, "/env"));
    }

    @Test
    public void healthProbeStaysPublicWithoutDetails() {
        ResponseEntity<Map> response = rest.getForEntity("/health", Map.class);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("UP", response.getBody().get("status"));
        assertEquals("anonymous /health must not expose component details", 1, response.getBody().size());
    }

    @Test
    public void responsesForbidFraming() {
        ResponseEntity<Map> response = rest.getForEntity("/health", Map.class);
        assertNotNull(response.getHeaders().getFirst("X-Frame-Options"));
    }

    @Test
    public void customerCannotPlaceHoldOnAnyUrlShape() {
        TestRestTemplate customer = rest.withBasicAuth("dana.whitfield", "Welcome1!");
        for (String path : HOLD_PATHS) {
            assertEquals(path, HttpStatus.FORBIDDEN, placeHold(customer, path).getStatusCode());
        }
    }

    @Test
    public void opsCannotPlaceHoldOnAnyUrlShape() {
        TestRestTemplate ops = rest.withBasicAuth("ops.batch", "Ops#Batch1");
        for (String path : HOLD_PATHS) {
            assertEquals(path, HttpStatus.FORBIDDEN, placeHold(ops, path).getStatusCode());
        }
    }

    @Test
    public void tellerCanStillPlaceHold() {
        ResponseEntity<Map> response = placeHold(rest.withBasicAuth("teller01", "Teller#2019"), HOLD_PATHS[0]);
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals("ACTIVE", response.getBody().get("status"));
    }

    private static ResponseEntity<Map> placeHold(TestRestTemplate caller, String path) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return caller.postForEntity(path, new HttpEntity<String>(HOLD_BODY, headers), Map.class);
    }

    private static void assertRefused(String message, HttpStatus status) {
        assertTrue(message + " -> " + status, status == HttpStatus.FORBIDDEN || status == HttpStatus.NOT_FOUND);
        assertFalse(message, status.is2xxSuccessful());
    }

    /** Status only: an open /heapdump would otherwise stream the whole dump into the test. */
    private static HttpStatus status(TestRestTemplate caller, HttpMethod method, String path) {
        return caller.execute(path, method, null, new ResponseExtractor<HttpStatus>() {
            @Override
            public HttpStatus extractData(ClientHttpResponse response) throws IOException {
                return response.getStatusCode();
            }
        });
    }
}
