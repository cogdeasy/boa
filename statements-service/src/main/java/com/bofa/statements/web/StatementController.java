package com.bofa.statements.web;

import com.bofa.common.util.AccountNumbers;
import com.bofa.common.util.BankDates;
import com.bofa.statements.client.CoreBankingClient;
import com.bofa.statements.render.StatementPdfRenderer;
import com.bofa.statements.security.StatementCaller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/statements")
public class StatementController {

    private static final Logger log = LoggerFactory.getLogger(StatementController.class);

    private static final int STATEMENT_CYCLE_DAYS = 30;

    private final CoreBankingClient coreBanking;
    private final StatementPdfRenderer renderer;

    @Autowired
    public StatementController(CoreBankingClient coreBanking, StatementPdfRenderer renderer) {
        this.coreBanking = coreBanking;
        this.renderer = renderer;
    }

    @RequestMapping(value = "/{accountNumber}", method = RequestMethod.GET)
    public Map<String, Object> statement(@PathVariable String accountNumber,
                                         @RequestParam("month") String month,
                                         @AuthenticationPrincipal StatementCaller caller) {
        return build(accountNumber, month, caller);
    }

    @RequestMapping(value = "/{accountNumber}/pdf", method = RequestMethod.GET)
    public ResponseEntity<byte[]> pdf(@PathVariable String accountNumber, @RequestParam("month") String month,
                                      @AuthenticationPrincipal StatementCaller caller) {
        byte[] pdf = renderer.render(build(accountNumber, month, caller));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=statement-" + month + ".pdf")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    /**
     * Runs before any core-banking read of the account: the upstream calls use the OPS service account, so
     * this is the only place the caller's right to the account is checked.
     */
    private void requireAccess(String accountNumber, StatementCaller caller) {
        if (!AccountNumbers.isValid(accountNumber)) {
            throw new InvalidAccountNumberException();
        }
        if (caller == null) {
            throw new AccessDeniedException("Not signed in");
        }
        if (caller.isCustomer() && !coreBanking.isAccountOfCustomer(caller.getCif(), accountNumber)) {
            log.warn("Statement refused: user={} account={}", caller.getUsername(),
                    AccountNumbers.mask(accountNumber));
            throw new AccessDeniedException("Not your account");
        }
    }

    @ResponseStatus(value = HttpStatus.BAD_REQUEST, reason = "Invalid account number")
    static class InvalidAccountNumberException extends RuntimeException {
    }

    private Map<String, Object> build(String accountNumber, String month, StatementCaller caller) {
        requireAccess(accountNumber, caller);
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
