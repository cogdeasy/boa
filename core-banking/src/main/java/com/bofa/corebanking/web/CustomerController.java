package com.bofa.corebanking.web;

import com.bofa.corebanking.domain.Account;
import com.bofa.corebanking.domain.BankingException;
import com.bofa.corebanking.domain.Customer;
import com.bofa.corebanking.service.AccountService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/v1/customers")
public class CustomerController {

    /** Surnames: letters, spaces, hyphens and apostrophes, at most 64 characters. */
    private static final Pattern LAST_NAME = Pattern.compile("[\\p{L} '\u2019-]{0,64}");

    private final AccountService accountService;
    private final CurrentUser currentUser;

    @Autowired
    public CustomerController(AccountService accountService, CurrentUser currentUser) {
        this.accountService = accountService;
        this.currentUser = currentUser;
    }

    @RequestMapping(method = RequestMethod.GET)
    @PreAuthorize("hasAnyRole('TELLER','OPS')")
    public List<Customer> search(@RequestParam("lastName") String lastName) {
        if (!LAST_NAME.matcher(lastName).matches()) {
            throw new BankingException("INVALID_LAST_NAME", 400,
                    "lastName may contain only letters, spaces, hyphens and apostrophes, up to 64 characters");
        }
        return accountService.findCustomersByLastName(lastName);
    }

    @RequestMapping(value = "/me", method = RequestMethod.GET)
    @PreAuthorize("hasRole('CUSTOMER')")
    public Customer me() {
        return accountService.getCustomer(currentUser.cif());
    }

    @RequestMapping(value = "/{cif}", method = RequestMethod.GET)
    public Customer get(@PathVariable String cif) {
        requireOwnCif(cif);
        return accountService.getCustomer(cif);
    }

    @RequestMapping(value = "/{cif}/accounts", method = RequestMethod.GET)
    public List<Account> accounts(@PathVariable String cif) {
        requireOwnCif(cif);
        return accountService.getAccountsForCustomer(cif);
    }

    private void requireOwnCif(String cif) {
        if (currentUser.isCustomer() && !cif.equals(currentUser.cif())) {
            throw new BankingException("FORBIDDEN", 403, "Not your customer record");
        }
    }
}
