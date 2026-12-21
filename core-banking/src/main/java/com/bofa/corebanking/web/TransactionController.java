package com.bofa.corebanking.web;

import com.bofa.common.util.AccountNumbers;
import com.bofa.corebanking.domain.BankingException;
import com.bofa.corebanking.domain.Transaction;
import com.bofa.corebanking.service.AccountService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/transactions")
public class TransactionController {

    private static final int MAX_QUERY_LENGTH = 100;

    private final AccountService accountService;

    @Autowired
    public TransactionController(AccountService accountService) {
        this.accountService = accountService;
    }

    @RequestMapping(value = "/search", method = RequestMethod.GET)
    public List<Transaction> search(@RequestParam("q") String q,
                                    @RequestParam(value = "accountNumber", required = false) String accountNumber) {
        if (q.length() > MAX_QUERY_LENGTH) {
            throw new BankingException("INVALID_QUERY", 400, "q must be at most " + MAX_QUERY_LENGTH + " characters");
        }
        if (accountNumber != null && !accountNumber.isEmpty() && !AccountNumbers.isValid(accountNumber)) {
            throw new BankingException("INVALID_ACCOUNT_NUMBER", 400, "accountNumber must be a valid 12-digit account number");
        }
        return accountService.searchTransactions(q, accountNumber);
    }
}
