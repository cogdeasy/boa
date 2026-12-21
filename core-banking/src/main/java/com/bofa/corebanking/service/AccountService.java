package com.bofa.corebanking.service;

import com.bofa.common.util.BankDates;
import com.bofa.corebanking.dao.AccountDao;
import com.bofa.corebanking.dao.CustomerDao;
import com.bofa.corebanking.dao.HoldDao;
import com.bofa.corebanking.dao.TransactionDao;
import com.bofa.corebanking.domain.Account;
import com.bofa.corebanking.domain.BankingException;
import com.bofa.corebanking.domain.Customer;
import com.bofa.corebanking.domain.Transaction;
import com.bofa.common.util.AuditLogger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class AccountService {

    /** Largest page a client may request from the activity endpoint; statements-service reads at this size. */
    static final int MAX_PAGE_SIZE = 500;

    private final AccountDao accountDao;
    private final CustomerDao customerDao;
    private final TransactionDao transactionDao;
    private final HoldDao holdDao;

    @Autowired
    public AccountService(AccountDao accountDao, CustomerDao customerDao, TransactionDao transactionDao, HoldDao holdDao) {
        this.accountDao = accountDao;
        this.customerDao = customerDao;
        this.transactionDao = transactionDao;
        this.holdDao = holdDao;
    }

    public Customer getCustomer(String cif) {
        Customer c = customerDao.findByCif(cif);
        if (c == null) {
            throw new BankingException("CUSTOMER_NOT_FOUND", 404, "Customer " + cif + " not found");
        }
        return c;
    }

    public List<Customer> findCustomersByLastName(String lastName) {
        return customerDao.searchByLastName(lastName);
    }

    public List<Account> getAccountsForCustomer(String cif) {
        getCustomer(cif);
        return accountDao.findByCif(cif);
    }

    public Account getAccount(String accountNumber) {
        Account a = accountDao.findByNumber(accountNumber);
        if (a == null) {
            throw BankingException.notFound("Account " + accountNumber);
        }
        return a;
    }

    /**
     * One page of account activity. Every page is read against a fixed posting set: postings up to
     * {@code asOfId} (the account's newest posting when the caller sends none). A caller that reads
     * several pages passes the {@code asOfId} of the first response back, so postings made in between
     * cannot shift rows across pages; {@code ledgerBalanceAsOf} is the balance for that same set.
     */
    public Map<String, Object> getTransactions(String accountNumber, Date from, Date to, Long asOfId, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BankingException("INVALID_PAGE", 400, "page must be 0 or more and size between 1 and " + MAX_PAGE_SIZE);
        }
        if (asOfId != null && asOfId < 0) {
            throw new BankingException("INVALID_PAGE", 400, "asOfId must be 0 or more");
        }
        getAccount(accountNumber);
        if (to == null) {
            to = BankDates.businessDate(new Date());
        }
        if (from == null) {
            from = BankDates.addDays(to, -90);
        }
        long snapshot = asOfId != null ? asOfId : transactionDao.latestId(accountNumber);
        List<Transaction> content = transactionDao.findByAccount(accountNumber, from, to, snapshot, page, size);
        Map<String, Object> result = new HashMap<String, Object>();
        result.put("content", content);
        result.put("page", page);
        result.put("size", size);
        result.put("total", transactionDao.countByAccount(accountNumber, from, to, snapshot));
        result.put("asOfId", snapshot);
        result.put("ledgerBalanceAsOf", transactionDao.ledgerBalanceAsOf(accountNumber, snapshot).toPlainString());
        return result;
    }

    public List<Transaction> searchTransactions(String query, String accountNumber) {
        return transactionDao.search(query, accountNumber);
    }

    public long placeHold(String accountNumber, BigDecimal amount, String reason, Date releaseOn, String teller) {
        Account account = getAccount(accountNumber);
        if (!account.isOpen()) {
            throw new BankingException("ACCOUNT_NOT_OPEN", 422, "Account is " + account.getStatus());
        }
        if (amount.signum() <= 0) {
            throw new BankingException("INVALID_AMOUNT", 400, "Hold amount must be positive");
        }
        long id = holdDao.insert(accountNumber, amount, reason.trim().toUpperCase(), teller, releaseOn);
        AuditLogger.record("AUD-HOLD-PLACED", teller, "account=" + accountNumber + " amount=" + amount + " reason=" + reason);
        return id;
    }
}
