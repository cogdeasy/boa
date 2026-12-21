package com.bofa.corebanking;

import com.bofa.corebanking.batch.EndOfDayJob;
import com.bofa.corebanking.domain.BankingException;
import com.bofa.corebanking.service.TransferService;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;

/**
 * Overlapping balance writers: transfers racing each other, a retried idempotency key, and the interest
 * batch racing transfers. Each test seeds its own accounts.
 */
@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "bofa.seed.transactions-per-account=200")
public class ConcurrentTransferTest {

    private static final int PARALLEL = 20;

    @Autowired
    private TransferService transferService;
    @Autowired
    private EndOfDayJob endOfDayJob;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    public void parallelFullBalanceTransfersSpendTheBalanceOnce() throws Exception {
        final String source = "900000010000";
        seed(source, "DDA-CHK", "1000.00", null);
        List<Callable<String>> calls = new ArrayList<Callable<String>>();
        for (int i = 0; i < PARALLEL; i++) {
            final String destination = "9000000101" + String.format("%02d", i);
            seed(destination, "DDA-CHK", "0.00", null);
            calls.add(transfer(source, destination, "1000.00", null));
        }

        List<String> outcomes = runTogether(calls);

        assertEquals(outcomes.toString(), 1, count(outcomes, "POSTED"));
        assertEquals(outcomes.toString(), PARALLEL - 1, count(outcomes, "NSF"));
        assertEquals(new BigDecimal("0.00"), balance(source));
        assertEquals(new BigDecimal("1000.00"), sumOfBalances("9000000100%", "9000000101%"));
    }

    @Test
    public void parallelTransfersCannotExceedTheDailyLimit() throws Exception {
        final String source = "900000020000";
        seed(source, "DDA-CHK", "5000.00", "500.00");
        List<Callable<String>> calls = new ArrayList<Callable<String>>();
        for (int i = 0; i < PARALLEL; i++) {
            final String destination = "9000000201" + String.format("%02d", i);
            seed(destination, "DDA-CHK", "0.00", null);
            calls.add(transfer(source, destination, "300.00", null));
        }

        List<String> outcomes = runTogether(calls);

        assertEquals(outcomes.toString(), 1, count(outcomes, "POSTED"));
        assertEquals(outcomes.toString(), PARALLEL - 1, count(outcomes, "LIMIT_EXCEEDED"));
        assertEquals(new BigDecimal("4700.00"), balance(source));
    }

    @Test
    public void parallelRequestsWithOneIdempotencyKeyPostOnce() throws Exception {
        List<Callable<String>> calls = new ArrayList<Callable<String>>();
        for (int i = 0; i < PARALLEL; i++) {
            // distinct account pairs, so only the key ties the requests together
            final String source = "9000000300" + String.format("%02d", i);
            final String destination = "9000000301" + String.format("%02d", i);
            seed(source, "DDA-CHK", "100.00", null);
            seed(destination, "DDA-CHK", "0.00", null);
            calls.add(transfer(source, destination, "10.00", "concurrent-retry-key"));
        }

        List<String> outcomes = runTogether(calls);

        assertEquals(outcomes.toString(), 1, count(outcomes, "POSTED"));
        assertEquals(outcomes.toString(), PARALLEL - 1, count(outcomes, "DUPLICATE"));
        assertEquals(Integer.valueOf(1), jdbc.queryForObject(
                "SELECT COUNT(*) FROM book_transfer WHERE idempotency_key = ?", Integer.class, "concurrent-retry-key"));
        assertEquals(new BigDecimal("10.00"), sumOfBalances("9000000301%", "9000000301%"));
    }

    @Test(expected = DuplicateKeyException.class)
    public void databaseRefusesASecondTransferWithTheSameIdempotencyKey() {
        String insert = "INSERT INTO book_transfer (transfer_id, from_account, to_account, amount, idempotency_key, status, "
                + "initiated_by, posted_at, business_date) VALUES (?, '900000050000', '900000050001', 1.00, 'schema-key', "
                + "'POSTED', 'teller01', CURRENT_TIMESTAMP, CURRENT_DATE)";
        jdbc.update(insert, "TRF-TEST-000001");
        jdbc.update(insert, "TRF-TEST-000002");
    }

    @Test
    public void interestBatchDoesNotOverwriteConcurrentTransfers() throws Exception {
        final String checking = "900000040000";
        final String savings = "900000040001";
        seed(checking, "DDA-CHK", "5000.00", null);
        seed(savings, "DDA-SAV", "5000.00", null);
        List<Callable<String>> calls = new ArrayList<Callable<String>>();
        for (int i = 0; i < PARALLEL; i++) {
            calls.add(i % 2 == 0 ? transfer(checking, savings, "7.00", null) : transfer(savings, checking, "3.00", null));
        }
        calls.add(new Callable<String>() {
            @Override
            public String call() {
                endOfDayJob.run();
                return "EOD";
            }
        });

        List<String> outcomes = runTogether(calls);

        assertEquals(outcomes.toString(), PARALLEL, count(outcomes, "POSTED"));
        assertEquals(outcomes.toString(), 1, count(outcomes, "EOD"));
        assertEquals(new BigDecimal("5000.00").add(postedTo(checking)), balance(checking));
        assertEquals(new BigDecimal("5000.00").add(postedTo(savings)), balance(savings));
    }

    private Callable<String> transfer(final String from, final String to, final String amount, final String key) {
        return new Callable<String>() {
            @Override
            public String call() {
                try {
                    return transferService.transfer(from, to, new BigDecimal(amount), null, key, "teller01", true).getStatus();
                } catch (BankingException e) {
                    return e.getCode();
                } catch (RuntimeException e) {
                    return e.getClass().getSimpleName();
                }
            }
        };
    }

    private List<String> runTogether(List<Callable<String>> calls) throws Exception {
        final CyclicBarrier start = new CyclicBarrier(calls.size());
        ExecutorService pool = Executors.newFixedThreadPool(calls.size());
        try {
            List<Future<String>> futures = new ArrayList<Future<String>>();
            for (final Callable<String> call : calls) {
                futures.add(pool.submit(new Callable<String>() {
                    @Override
                    public String call() throws Exception {
                        start.await(30, TimeUnit.SECONDS);
                        return call.call();
                    }
                }));
            }
            List<String> outcomes = new ArrayList<String>();
            for (Future<String> future : futures) {
                outcomes.add(future.get(120, TimeUnit.SECONDS));
            }
            return outcomes;
        } finally {
            pool.shutdownNow();
        }
    }

    private void seed(String accountNumber, String productCode, String balance, String dailyLimit) {
        jdbc.update("INSERT INTO account (account_number, cif, product_code, nickname, status, ledger_balance, "
                        + "daily_transfer_limit, opened_on) VALUES (?, NULL, ?, 'Concurrency test', 'OPEN', ?, ?, CURRENT_DATE)",
                accountNumber, productCode, new BigDecimal(balance), dailyLimit == null ? null : new BigDecimal(dailyLimit));
    }

    private BigDecimal balance(String accountNumber) {
        return jdbc.queryForObject("SELECT ledger_balance FROM account WHERE account_number = ?", BigDecimal.class, accountNumber);
    }

    private BigDecimal sumOfBalances(String firstPattern, String secondPattern) {
        return jdbc.queryForObject("SELECT SUM(ledger_balance) FROM account WHERE account_number LIKE ? OR account_number LIKE ?",
                BigDecimal.class, firstPattern, secondPattern);
    }

    private BigDecimal postedTo(String accountNumber) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM txn WHERE account_number = ?", BigDecimal.class, accountNumber);
    }

    private static int count(List<String> outcomes, String outcome) {
        int n = 0;
        for (String o : outcomes) {
            if (o.equals(outcome)) {
                n++;
            }
        }
        return n;
    }
}
