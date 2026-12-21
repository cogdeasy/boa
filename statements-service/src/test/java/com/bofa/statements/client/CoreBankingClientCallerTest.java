package com.bofa.statements.client;

import org.junit.Before;
import org.junit.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

public class CoreBankingClientCallerTest {

    private static final String ME = "http://core/api/v1/customers/me";
    /** Basic dana.whitfield:Welcome1! — the caller's credentials, not the service account. */
    private static final String DANA_BASIC = "Basic ZGFuYS53aGl0ZmllbGQ6V2VsY29tZTEh";

    private CoreBankingClient client;
    private MockRestServiceServer core;

    @Before
    public void setUp() {
        client = new CoreBankingClient();
        ReflectionTestUtils.setField(client, "baseUrl", "http://core/api/v1");
        core = MockRestServiceServer.createServer(client.restTemplate);
    }

    @Test
    public void customerResolvesToCifUsingCallersCredentials() {
        core.expect(requestTo(ME)).andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", DANA_BASIC))
                .andRespond(withSuccess("{\"cif\":\"100000001\"}", MediaType.APPLICATION_JSON));
        assertEquals("100000001", client.resolveCaller("dana.whitfield", "Welcome1!"));
        core.verify();
    }

    @Test
    public void staffUserResolvesToStaff() {
        core.expect(requestTo(ME)).andRespond(withStatus(HttpStatus.FORBIDDEN));
        assertEquals(CoreBankingClient.STAFF, client.resolveCaller("teller01", "Teller#2019"));
    }

    @Test
    public void rejectedCredentialsResolveToNull() {
        core.expect(requestTo(ME)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        assertNull(client.resolveCaller("dana.whitfield", "nope"));
    }
}
