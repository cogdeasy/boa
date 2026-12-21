package com.bofa.statements.client;

import com.bofa.common.util.BankDates;
import org.junit.Before;
import org.junit.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

public class CoreBankingClientTest {

    private static final String BASE = "http://core/api/v1";
    private static final String PERIOD = BASE + "/accounts/104000123455/transactions?from=2026-12-01&to=2026-12-31";

    private CoreBankingClient client;
    private MockRestServiceServer core;

    @Before
    public void setUp() {
        client = new CoreBankingClient();
        ReflectionTestUtils.setField(client, "baseUrl", BASE);
        ReflectionTestUtils.setField(client, "username", "svc.payments");
        ReflectionTestUtils.setField(client, "password", "x");
        client.init();
        core = MockRestServiceServer.createServer((RestTemplate) ReflectionTestUtils.getField(client, "restTemplate"));
    }

    @Test
    public void readsEveryPageOfAHeavyAccount() {
        core.expect(requestTo(PERIOD + "&page=0&size=500")).andRespond(withSuccess(page(500, 520), MediaType.APPLICATION_JSON));
        core.expect(requestTo(PERIOD + "&page=1&size=500")).andRespond(withSuccess(page(20, 520), MediaType.APPLICATION_JSON));

        List<Map<String, Object>> postings = client.getTransactions("104000123455",
                BankDates.parseDate("2026-12-01"), BankDates.parseDate("2026-12-31"));

        assertEquals(520, postings.size());
        core.verify();
    }

    @Test
    public void refusesAShortPageRatherThanBuildingAnIncompleteStatement() {
        core.expect(requestTo(PERIOD + "&page=0&size=500")).andRespond(withSuccess(page(100, 270), MediaType.APPLICATION_JSON));
        try {
            client.getTransactions("104000123455", BankDates.parseDate("2026-12-01"), BankDates.parseDate("2026-12-31"));
            fail("expected IllegalStateException");
        } catch (IllegalStateException expected) {
            // statement must not be produced from a truncated posting list
        }
    }

    private static String page(int rows, int total) {
        StringBuilder json = new StringBuilder("{\"content\":[");
        for (int i = 0; i < rows; i++) {
            json.append(i == 0 ? "" : ",").append("{\"amount\":\"-1.00\"}");
        }
        return json.append("],\"total\":").append(total).append("}").toString();
    }
}
