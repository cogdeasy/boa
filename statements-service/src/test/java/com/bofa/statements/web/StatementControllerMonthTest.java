package com.bofa.statements.web;

import com.bofa.statements.client.CoreBankingClient;
import com.bofa.statements.render.StatementPdfRenderer;
import org.junit.Before;
import org.junit.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyZeroInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class StatementControllerMonthTest {

    private static final String ACCOUNT = "104000123455";

    private CoreBankingClient coreBanking;
    private MockMvc mvc;

    @Before
    public void setUp() {
        coreBanking = mock(CoreBankingClient.class);
        Map<String, Object> account = new HashMap<String, Object>();
        account.put("ledgerBalance", "4812.33");
        when(coreBanking.getAccount(anyString())).thenReturn(account);
        List<Map<String, Object>> none = Collections.emptyList();
        when(coreBanking.getTransactions(anyString(), any(Date.class), any(Date.class))).thenReturn(none);
        mvc = MockMvcBuilders.standaloneSetup(new StatementController(coreBanking, new StatementPdfRenderer())).build();
    }

    @Test
    public void validMonthReturnsStatement() throws Exception {
        mvc.perform(get("/api/v1/statements/" + ACCOUNT).param("month", "2026-10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period").value("2026-10"));
    }

    @Test
    public void nonDateMonthIsRejectedWith400() throws Exception {
        assertRejected("/api/v1/statements/" + ACCOUNT, "latest");
    }

    @Test
    public void outOfRangeMonthIsRejectedWith400() throws Exception {
        assertRejected("/api/v1/statements/" + ACCOUNT, "2026-13");
        assertRejected("/api/v1/statements/" + ACCOUNT, "2026-00");
    }

    @Test
    public void malformedMonthIsRejectedWith400() throws Exception {
        assertRejected("/api/v1/statements/" + ACCOUNT, "2026-1");
        assertRejected("/api/v1/statements/" + ACCOUNT, "2026-10-15");
        assertRejected("/api/v1/statements/" + ACCOUNT, "");
    }

    @Test
    public void pdfRejectsInvalidMonthWith400() throws Exception {
        assertRejected("/api/v1/statements/" + ACCOUNT + "/pdf", "2026-13");
    }

    private void assertRejected(String path, String month) throws Exception {
        mvc.perform(get(path).param("month", month))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
        verifyZeroInteractions(coreBanking);
    }
}
