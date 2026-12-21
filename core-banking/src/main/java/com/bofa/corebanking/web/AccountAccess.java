package com.bofa.corebanking.web;

import com.bofa.corebanking.dao.AccountDao;
import com.bofa.corebanking.domain.Account;
import com.bofa.corebanking.domain.BankingException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Per-object ownership rule: a CUSTOMER reaches only accounts held by their own CIF; TELLER and OPS
 * reach any account.
 */
@Component
public class AccountAccess {

    private final AccountDao accountDao;
    private final CurrentUser currentUser;

    @Autowired
    public AccountAccess(AccountDao accountDao, CurrentUser currentUser) {
        this.accountDao = accountDao;
        this.currentUser = currentUser;
    }

    /** False for unknown accounts and for accounts with no CIF (GL), so customers cannot probe account numbers. */
    public boolean canRead(String accountNumber) {
        if (!currentUser.isCustomer()) {
            return true;
        }
        String cif = currentUser.cif();
        if (cif == null || accountNumber == null) {
            return false;
        }
        Account account = accountDao.findByNumber(accountNumber);
        return account != null && cif.equals(account.getCif());
    }

    public void requireRead(String accountNumber) {
        if (!canRead(accountNumber)) {
            throw new BankingException("FORBIDDEN", 403, "Not your account");
        }
    }
}
