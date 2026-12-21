package com.bofa.statements.web;

import com.bofa.common.util.BankDates;
import com.bofa.statements.client.CoreBankingClient;
import com.bofa.statements.render.StatementPdfRenderer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/statements")
public class StatementController {

    private final CoreBankingClient coreBanking;
    private final StatementPdfRenderer renderer;

    @Autowired
    public StatementController(CoreBankingClient coreBanking, StatementPdfRenderer renderer) {
        this.coreBanking = coreBanking;
        this.renderer = renderer;
    }

    @RequestMapping(value = "/{accountNumber}", method = RequestMethod.GET)
    public Map<String, Object> statement(@PathVariable String accountNumber,
                                         @RequestParam("month") String month) {
        return build(accountNumber, month);
    }

    @RequestMapping(value = "/{accountNumber}/pdf", method = RequestMethod.GET)
    public ResponseEntity<byte[]> pdf(@PathVariable String accountNumber, @RequestParam("month") String month) {
        byte[] pdf = renderer.render(build(accountNumber, month));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=statement-" + month + ".pdf")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    private Map<String, Object> build(String accountNumber, String month) {
        Date from = BankDates.parseDate(month + "-01");
        Calendar cal = Calendar.getInstance(BankDates.BANK_TZ);
        cal.setTime(from);
        cal.add(Calendar.MONTH, 1);
        Date to = BankDates.addDays(cal.getTime(), -1);

        Map<String, Object> account = coreBanking.getAccount(accountNumber);
        // The closing balance comes with the postings, not from the account read: a posting made in
        // between would otherwise be in one and not the other.
        CoreBankingClient.PostingSnapshot snapshot = coreBanking.getTransactions(accountNumber, from, to);
        List<Map<String, Object>> lines = snapshot.getPostings();

        // The snapshot balance is the balance now; take off what was posted after the period, read from
        // the same posting set, to get the balance at the end of the period.
        List<Map<String, Object>> postedSince = coreBanking
                .getTransactions(accountNumber, BankDates.addDays(to, 1), null, snapshot.getAsOfId()).getPostings();
        BigDecimal closing = new BigDecimal(snapshot.getLedgerBalance()).subtract(sum(postedSince));
        BigDecimal movement = sum(lines);

        Map<String, Object> statement = new LinkedHashMap<String, Object>();
        statement.put("accountNumber", accountNumber);
        statement.put("maskedNumber", account.get("maskedNumber"));
        statement.put("nickname", account.get("nickname"));
        statement.put("period", month);
        statement.put("openingBalance", closing.subtract(movement).toPlainString());
        statement.put("closingBalance", closing.toPlainString());
        statement.put("lines", lines);
        return statement;
    }

    private static BigDecimal sum(List<Map<String, Object>> postings) {
        BigDecimal total = BigDecimal.ZERO;
        for (Map<String, Object> posting : postings) {
            total = total.add(new BigDecimal(String.valueOf(posting.get("amount"))));
        }
        return total;
    }
}
