package com.bofa.corebanking.web;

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

    private final AccountService accountService;
    private final CurrentUser currentUser;
    private final AccountAccess accountAccess;

    @Autowired
    public TransactionController(AccountService accountService, CurrentUser currentUser, AccountAccess accountAccess) {
        this.accountService = accountService;
        this.currentUser = currentUser;
        this.accountAccess = accountAccess;
    }

    @RequestMapping(value = "/search", method = RequestMethod.GET)
    public List<Transaction> search(@RequestParam("q") String q,
                                    @RequestParam(value = "accountNumber", required = false) String accountNumber) {
        if (currentUser.isCustomer()) {
            if (accountNumber == null || accountNumber.isEmpty()) {
                throw new BankingException("VALIDATION", 400, "accountNumber is required");
            }
            accountAccess.requireRead(accountNumber);
        }
        return accountService.searchTransactions(q, accountNumber);
    }
}
