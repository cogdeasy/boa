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
    public void readsEveryPageOfAHeavyAccountAgainstOnePostingSet() {
        core.expect(requestTo(PERIOD + "&page=0&size=500")).andRespond(withSuccess(page(1, 500, 520, 9000), MediaType.APPLICATION_JSON));
        core.expect(requestTo(PERIOD + "&page=1&size=500&asOfId=9000"))
                .andRespond(withSuccess(page(501, 20, 520, 9000), MediaType.APPLICATION_JSON));

        CoreBankingClient.PostingSnapshot snapshot = client.getTransactions("104000123455",
                BankDates.parseDate("2026-12-01"), BankDates.parseDate("2026-12-31"));

        assertEquals(520, snapshot.getPostings().size());
        assertEquals("4812.33", snapshot.getLedgerBalance());
        core.verify();
    }

    @Test
    public void refusesAShortPageRatherThanBuildingAnIncompleteStatement() {
        core.expect(requestTo(PERIOD + "&page=0&size=500")).andRespond(withSuccess(page(1, 100, 270, 9000), MediaType.APPLICATION_JSON));
        assertRefused();
    }

    /** What offset paging did before: a posting made between pages pushes row 500 onto page 2. */
    @Test
    public void refusesAPostingReturnedTwice() {
        core.expect(requestTo(PERIOD + "&page=0&size=500")).andRespond(withSuccess(page(1, 500, 520, 9000), MediaType.APPLICATION_JSON));
        core.expect(requestTo(PERIOD + "&page=1&size=500&asOfId=9000"))
                .andRespond(withSuccess(page(500, 21, 521, 9000), MediaType.APPLICATION_JSON));
        assertRefused();
    }

    @Test
    public void refusesAPageFromADifferentPostingSet() {
        core.expect(requestTo(PERIOD + "&page=0&size=500")).andRespond(withSuccess(page(1, 500, 520, 9000), MediaType.APPLICATION_JSON));
        core.expect(requestTo(PERIOD + "&page=1&size=500&asOfId=9000"))
                .andRespond(withSuccess(page(501, 20, 520, 9001), MediaType.APPLICATION_JSON));
        assertRefused();
    }

    private void assertRefused() {
        try {
            client.getTransactions("104000123455", BankDates.parseDate("2026-12-01"), BankDates.parseDate("2026-12-31"));
            fail("expected IllegalStateException");
        } catch (IllegalStateException expected) {
            // statement must not be produced from a wrong posting list
        }
    }

    @Test
    public void readsPostingsSinceADateAgainstAFixedPostingSet() {
        core.expect(requestTo(BASE + "/accounts/104000123455/transactions?from=2026-12-01&page=0&size=500&asOfId=9000"))
                .andRespond(withSuccess(page(1, 3, 3, 9000), MediaType.APPLICATION_JSON));

        assertEquals(3, client.getTransactions("104000123455", BankDates.parseDate("2026-12-01"), null, 9000L)
                .getPostings().size());
        core.verify();
    }

    private static String page(int firstId, int rows, int total, long asOfId) {
        StringBuilder json = new StringBuilder("{\"content\":[");
        for (int i = 0; i < rows; i++) {
            json.append(i == 0 ? "" : ",").append("{\"id\":").append(firstId + i).append(",\"amount\":\"-1.00\"}");
        }
        return json.append("],\"total\":").append(total).append(",\"asOfId\":").append(asOfId)
                .append(",\"ledgerBalanceAsOf\":\"4812.33\"}").toString();
    }
}
