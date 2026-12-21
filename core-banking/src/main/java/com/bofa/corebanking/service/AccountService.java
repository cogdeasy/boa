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
        Date businessDate = BankDates.businessDate(new Date());
        if (releaseOn == null || releaseOn.before(businessDate)) {
            throw new BankingException("INVALID_RELEASE_DATE", 400,
                    "releaseOn must not be earlier than the business date " + BankDates.formatDate(businessDate));
        }
        long id = holdDao.insert(accountNumber, amount, reason.trim().toUpperCase(), teller, releaseOn);
        AuditLogger.record("AUD-HOLD-PLACED", teller, "account=" + accountNumber + " amount=" + amount + " reason=" + reason);
        return id;
    }
}
