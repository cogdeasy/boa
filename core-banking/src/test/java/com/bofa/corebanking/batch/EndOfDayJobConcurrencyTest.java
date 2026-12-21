package com.bofa.corebanking.batch;

import com.bofa.corebanking.dao.AccountDao;
import com.bofa.corebanking.domain.Account;
import com.bofa.corebanking.service.TransferService;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.doAnswer;

@RunWith(SpringRunner.class)
@SpringBootTest
@TestPropertySource(properties = {"spring.datasource.url=jdbc:h2:mem:corebank-eod;MODE=Oracle;DB_CLOSE_DELAY=-1",
        "bofa.seed.transactions-per-account=5", "bofa.eod.savings-apy=0.0425"})
public class EndOfDayJobConcurrencyTest {

    private static final String SAVINGS = "104000123463";
    private static final String CHECKING = "104000123455";
    private static final BigDecimal AMOUNT = new BigDecimal("1000.00");

    @SpyBean
    private AccountDao accountDao;
    @Autowired
    private EndOfDayJob job;
    @Autowired
    private TransferService transferService;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    public void transferCommittedDuringRunIsNotOverwrittenByInterestPosting() {
        BigDecimal savingsBefore = balance(SAVINGS);
        BigDecimal checkingBefore = balance(CHECKING);

        // Pause the job after it has read the account list and commit a transfer out of savings.
        doAnswer(new Answer<List<Account>>() {
            @Override
            @SuppressWarnings("unchecked")
            public List<Account> answer(InvocationOnMock invocation) throws Throwable {
                List<Account> accounts = (List<Account>) invocation.callRealMethod();
                ExecutorService other = Executors.newSingleThreadExecutor();
                try {
                    other.submit(new Runnable() {
                        @Override
                        public void run() {
                            transferService.transfer(SAVINGS, CHECKING, AMOUNT, null, null, "dana.whitfield", true);
                        }
                    }).get(30, TimeUnit.SECONDS);
                } finally {
                    other.shutdownNow();
                }
                return accounts;
            }
        }).when(accountDao).findOpenDeposits();

        job.run();

        BigDecimal afterTransfer = savingsBefore.subtract(AMOUNT);
        BigDecimal interest = afterTransfer.multiply(new BigDecimal("0.0425"))
                .divide(new BigDecimal("365"), 2, RoundingMode.HALF_EVEN);
        assertEquals(afterTransfer.add(interest), balance(SAVINGS));
        assertEquals(checkingBefore.add(AMOUNT), balance(CHECKING));

        assertEquals(interest, jdbc.queryForObject(
                "SELECT amount FROM txn WHERE account_number = ? AND channel = 'INTEREST' ORDER BY id DESC FETCH FIRST 1 ROWS ONLY",
                BigDecimal.class, SAVINGS));
        assertEquals(balance(SAVINGS), jdbc.queryForObject(
                "SELECT running_balance FROM txn WHERE account_number = ? ORDER BY id DESC FETCH FIRST 1 ROWS ONLY",
                BigDecimal.class, SAVINGS));
        assertEquals(new BigDecimal("-1000.00").add(interest), jdbc.queryForObject(
                "SELECT SUM(amount) FROM (SELECT amount FROM txn WHERE account_number = ? ORDER BY id DESC FETCH FIRST 2 ROWS ONLY)",
                BigDecimal.class, SAVINGS));
    }

    private BigDecimal balance(String accountNumber) {
        return jdbc.queryForObject("SELECT ledger_balance FROM account WHERE account_number = ?", BigDecimal.class, accountNumber);
    }
}
