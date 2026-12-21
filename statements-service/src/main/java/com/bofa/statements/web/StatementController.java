package com.bofa.statements.web;

import com.bofa.common.util.BankDates;
import com.bofa.statements.client.CoreBankingClient;
import com.bofa.statements.render.StatementPdfRenderer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/v1/statements")
public class StatementController {

    private static final int STATEMENT_CYCLE_DAYS = 30;
    private static final Pattern MONTH = Pattern.compile("[0-9]{4}-(0[1-9]|1[0-2])");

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

    @ExceptionHandler(InvalidMonthException.class)
    public ResponseEntity<Map<String, Object>> invalidMonth(InvalidMonthException e) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("code", "BAD_REQUEST");
        body.put("message", e.getMessage());
        return ResponseEntity.badRequest().body(body);
    }

    static class InvalidMonthException extends IllegalArgumentException {
        InvalidMonthException() {
            super("month must be a calendar month in yyyy-MM format, e.g. 2026-10");
        }
    }

    private Map<String, Object> build(String accountNumber, String month) {
        if (!MONTH.matcher(month).matches()) {
            throw new InvalidMonthException();
        }
        Date from = BankDates.parseDate(month + "-01");
        Date to = BankDates.addDays(from, STATEMENT_CYCLE_DAYS - 1);

        Map<String, Object> account = coreBanking.getAccount(accountNumber);
        List<Map<String, Object>> lines = coreBanking.getTransactions(accountNumber, from, to);

        BigDecimal closing = new BigDecimal(String.valueOf(account.get("ledgerBalance")));
        BigDecimal movement = BigDecimal.ZERO;
        for (Map<String, Object> line : lines) {
            movement = movement.add(new BigDecimal(String.valueOf(line.get("amount"))));
        }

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
}
