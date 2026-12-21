package com.bofa.corebanking.batch;

import com.bofa.common.util.BankDates;
import com.bofa.corebanking.dao.AccountDao;
import com.bofa.corebanking.dao.HoldDao;
import com.bofa.corebanking.dao.TransactionDao;
import com.bofa.corebanking.domain.Account;
import com.bofa.corebanking.domain.Transaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

/**
 * EOD batch: releases expired holds and accrues daily interest on savings (DDA-SAV) at the posted APY.
 * Runs at the 20:00 ET cut-off.
 */
@Component
public class EndOfDayJob {

    private static final Logger log = LoggerFactory.getLogger(EndOfDayJob.class);
    private static final BigDecimal DAYS_IN_YEAR = new BigDecimal("365");

    private final AccountDao accountDao;
    private final HoldDao holdDao;
    private final TransactionDao transactionDao;

    @Value("${bofa.eod.savings-apy:0.0425}")
    private BigDecimal savingsApy;

    @Autowired
    public EndOfDayJob(AccountDao accountDao, HoldDao holdDao, TransactionDao transactionDao) {
        this.accountDao = accountDao;
        this.holdDao = holdDao;
        this.transactionDao = transactionDao;
    }

    @Scheduled(cron = "${bofa.eod.cron:0 0 20 * * MON-FRI}", zone = "America/New_York")
    @Transactional
    public void run() {
        Date businessDate = BankDates.businessDate(new Date());
        log.info("EOD start businessDate={}", BankDates.formatDate(businessDate));
        int released = holdDao.releaseExpired(businessDate);
        int accrued = 0;
        List<Account> deposits = new ArrayList<Account>(accountDao.findOpenDeposits());
        // account-number order, the same order transfers lock in
        Collections.sort(deposits, new Comparator<Account>() {
            @Override
            public int compare(Account left, Account right) {
                return left.getAccountNumber().compareTo(right.getAccountNumber());
            }
        });
        for (Account candidate : deposits) {
            if (!"DDA-SAV".equals(candidate.getProductCode())) {
                continue;
            }
            // interest is computed from the balance read after the row is locked, not from the list above
            accountDao.lockForBalanceUpdate(candidate.getAccountNumber());
            Account a = accountDao.findByNumber(candidate.getAccountNumber());
            if (a == null || !a.isOpen() || a.getLedgerBalance().signum() <= 0) {
                continue;
            }
            BigDecimal interest = a.getLedgerBalance().multiply(savingsApy).divide(DAYS_IN_YEAR, 2, RoundingMode.HALF_EVEN);
            if (interest.signum() == 0) {
                continue;
            }
            BigDecimal newBalance = a.getLedgerBalance().add(interest);
            accountDao.updateLedgerBalance(a.getAccountNumber(), newBalance);
            Transaction tx = new Transaction();
            tx.setAccountNumber(a.getAccountNumber());
            tx.setPostedAt(new Date());
            tx.setBusinessDate(businessDate);
            tx.setType("CREDIT");
            tx.setChannel("INTEREST");
            tx.setAmount(interest);
            tx.setRunningBalance(newBalance);
            tx.setDescription("INTEREST PAYMENT");
            tx.setStatus("POSTED");
            transactionDao.insert(tx);
            accrued++;
        }
        log.info("EOD complete holdsReleased={} interestPostings={}", released, accrued);
    }
}
