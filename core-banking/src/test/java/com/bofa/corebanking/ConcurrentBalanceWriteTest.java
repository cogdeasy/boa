package com.bofa.corebanking;

import com.bofa.corebanking.batch.EndOfDayJob;
import com.bofa.corebanking.service.TransferService;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.Assert.assertEquals;

/**
 * Overlapping balance writers (transfers in both directions and the interest batch) must not
 * overwrite each other: every account balance moves by exactly the postings made to it.
 */
@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "bofa.seed.transactions-per-account=200")
public class ConcurrentBalanceWriteTest {

    private static final String CHECKING = "104000123455";
    private static final String SAVINGS = "104000123463";
    private static final int THREADS = 8;
    private static final int ROUNDS = 25;

    @Autowired
    private TransferService transferService;
    @Autowired
    private EndOfDayJob endOfDayJob;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    public void overlappingTransfersAndInterestKeepBalancesEqualToPostings() throws Exception {
        final long lastId = jdbc.queryForObject("SELECT COALESCE(MAX(id), 0) FROM txn", Long.class);
        BigDecimal checkingBefore = balance(CHECKING);
        BigDecimal savingsBefore = balance(SAVINGS);

        ExecutorService pool = Executors.newFixedThreadPool(THREADS + 1);
        final CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<Future<Integer>>();
        for (int t = 0; t < THREADS; t++) {
            final boolean toSavings = t % 2 == 0;
            results.add(pool.submit(new Callable<Integer>() {
                @Override
                public Integer call() throws Exception {
                    start.await();
                    for (int i = 0; i < ROUNDS; i++) {
                        transferService.transfer(toSavings ? CHECKING : SAVINGS, toSavings ? SAVINGS : CHECKING,
                                new BigDecimal("1.00"), null, null, "teller01", false);
                    }
                    return ROUNDS;
                }
            }));
        }
        results.add(pool.submit(new Callable<Integer>() {
            @Override
            public Integer call() throws Exception {
                start.await();
                for (int i = 0; i < 5; i++) {
                    endOfDayJob.run();
                }
                return 0;
            }
        }));
        start.countDown();
        int posted = 0;
        for (Future<Integer> result : results) {
            posted += result.get();
        }
        pool.shutdown();

        assertEquals(THREADS * ROUNDS, posted);
        assertEquals(checkingBefore.add(postedSince(CHECKING, lastId)), balance(CHECKING));
        assertEquals(savingsBefore.add(postedSince(SAVINGS, lastId)), balance(SAVINGS));
    }

    private BigDecimal balance(String accountNumber) {
        return jdbc.queryForObject("SELECT ledger_balance FROM account WHERE account_number = ?", BigDecimal.class, accountNumber);
    }

    private BigDecimal postedSince(String accountNumber, long lastId) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM txn WHERE account_number = ? AND id > ?",
                BigDecimal.class, accountNumber, lastId);
    }
}
