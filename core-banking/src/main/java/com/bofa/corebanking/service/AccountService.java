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

    static final int SEARCH_WINDOW_DAYS = 90;
    static final int SEARCH_MAX_ROWS = 200;
    static final int SEARCH_MIN_QUERY_LENGTH = 2;
    static final int SEARCH_MAX_QUERY_LENGTH = 60;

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

    public Map<String, Object> getTransactions(String accountNumber, Date from, Date to, int page, int size) {
        getAccount(accountNumber);
        if (to == null) {
            to = BankDates.businessDate(new Date());
        }
        if (from == null) {
            from = BankDates.addDays(to, -90);
        }
        List<Transaction> content = transactionDao.findByAccount(accountNumber, from, to, page, size);
        Map<String, Object> result = new HashMap<String, Object>();
        result.put("content", content);
        result.put("page", page);
        result.put("size", size);
        result.put("total", transactionDao.countByAccount(accountNumber, from, to));
        return result;
    }

    /**
     * Search is always bounded to the last {@value #SEARCH_WINDOW_DAYS} days and {@value #SEARCH_MAX_ROWS}
     * rows. The bounds are deliberately not configurable: widening the scope to the full posting
     * history exhausted the connection pool in INC-4471 (BOF-28).
     */
    public List<Transaction> searchTransactions(String query, String accountNumber) {
        if (query == null || query.trim().isEmpty() || query.length() < SEARCH_MIN_QUERY_LENGTH
                || query.length() > SEARCH_MAX_QUERY_LENGTH) {
            throw new BankingException("INVALID_QUERY", 400, "Search text must be between " + SEARCH_MIN_QUERY_LENGTH
                    + " and " + SEARCH_MAX_QUERY_LENGTH + " characters");
        }
        Date to = BankDates.businessDate(new Date());
        // The date range is inclusive at both ends, so today is day 1 of the window.
        Date from = BankDates.addDays(to, -(SEARCH_WINDOW_DAYS - 1));
        return transactionDao.search(query, accountNumber, from, to, SEARCH_MAX_ROWS);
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
