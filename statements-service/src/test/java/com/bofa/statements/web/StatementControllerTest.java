package com.bofa.statements.web;

import com.bofa.common.util.BankDates;
import com.bofa.statements.client.CoreBankingClient;
import com.bofa.statements.render.StatementPdfRenderer;
import org.junit.Test;

import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.mockito.Matchers.any;
import static org.mockito.Matchers.eq;
import static org.mockito.Matchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class StatementControllerTest {

    private static final String ACCOUNT = "104000123455";

    @Test
    public void periodCoversTheWholeCalendarMonth() {
        assertPeriodEnd("2026-12", "2026-12-31");
        assertPeriodEnd("2026-11", "2026-11-30");
        assertPeriodEnd("2026-02", "2026-02-28");
        assertPeriodEnd("2028-02", "2028-02-29");
    }

    @Test
    public void openingBalanceIsClosingLessPeriodMovement() {
        CoreBankingClient core = coreWith(Collections.<Map<String, Object>>singletonList(line("-42.18")));
        Map<String, Object> statement = new StatementController(core, mock(StatementPdfRenderer.class))
                .statement(ACCOUNT, "2026-12");
        assertEquals("4854.51", statement.get("openingBalance"));
        assertEquals("4812.33", statement.get("closingBalance"));
    }

    @Test
    public void pastMonthBalancesExcludePostingsMadeAfterThePeriod() {
        CoreBankingClient core = mock(CoreBankingClient.class);
        when(core.getAccount(ACCOUNT)).thenReturn(new HashMap<String, Object>());
        when(core.getTransactions(ACCOUNT, BankDates.parseDate("2026-11-01"), BankDates.parseDate("2026-11-30")))
                .thenReturn(new CoreBankingClient.PostingSnapshot(
                        Collections.<Map<String, Object>>singletonList(line("-100.00")), "4812.33", 9000L));
        when(core.getTransactions(ACCOUNT, BankDates.parseDate("2026-12-01"), null, 9000L))
                .thenReturn(new CoreBankingClient.PostingSnapshot(
                        Collections.<Map<String, Object>>singletonList(line("2115.32")), "4812.33", 9000L));

        Map<String, Object> statement = new StatementController(core, mock(StatementPdfRenderer.class))
                .statement(ACCOUNT, "2026-11");

        assertEquals("2697.01", statement.get("closingBalance"));
        assertEquals("2797.01", statement.get("openingBalance"));
    }

    private static void assertPeriodEnd(String month, String lastDay) {
        CoreBankingClient core = coreWith(Collections.<Map<String, Object>>emptyList());
        new StatementController(core, mock(StatementPdfRenderer.class)).statement(ACCOUNT, month);
        verify(core).getTransactions(ACCOUNT, BankDates.parseDate(month + "-01"), BankDates.parseDate(lastDay));
    }

    private static CoreBankingClient coreWith(List<Map<String, Object>> lines) {
        CoreBankingClient core = mock(CoreBankingClient.class);
        Map<String, Object> account = new HashMap<String, Object>();
        account.put("ledgerBalance", "9999.99"); // moved on since the posting set was fixed; must not be used
        when(core.getAccount(ACCOUNT)).thenReturn(account);
        when(core.getTransactions(eq(ACCOUNT), any(Date.class), any(Date.class)))
                .thenReturn(new CoreBankingClient.PostingSnapshot(lines, "4812.33", 9000L));
        when(core.getTransactions(eq(ACCOUNT), any(Date.class), isNull(Date.class), eq(9000L)))
                .thenReturn(new CoreBankingClient.PostingSnapshot(Collections.<Map<String, Object>>emptyList(), "4812.33", 9000L));
        return core;
    }

    private static Map<String, Object> line(String amount) {
        Map<String, Object> line = new HashMap<String, Object>();
        line.put("amount", amount);
        return line;
    }
}
