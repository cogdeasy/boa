package com.bofa.corebanking.batch;

import com.bofa.common.util.BankDates;
import com.bofa.corebanking.dao.HoldDao;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;

import java.math.BigDecimal;
import java.util.Calendar;
import java.util.Date;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "bofa.seed.transactions-per-account=200")
public class EndOfDayJobBusinessDateTest {

    private static final String CHECKING = "104000123455";

    @Autowired
    private EndOfDayJob job;
    @Autowired
    private HoldDao holdDao;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    public void cutOffRunClosesTheDayThatIsEnding() {
        Date today = BankDates.parseDate("2026-12-21");
        Date tomorrow = BankDates.parseDate("2026-12-22");
        long dueToday = holdDao.insert(CHECKING, new BigDecimal("50.00"), "CHK-DEP-HOLD", "teller01", today);
        long dueTomorrow = holdDao.insert(CHECKING, new BigDecimal("75.00"), "CHK-DEP-HOLD", "teller01", tomorrow);

        job.run(at(2026, Calendar.DECEMBER, 21, 20, 0));

        assertEquals("RELEASED", status(dueToday));
        assertEquals("hold due tomorrow must survive tonight's run", "ACTIVE", status(dueTomorrow));
        int interestToday = jdbc.queryForObject(
                "SELECT COUNT(*) FROM txn WHERE channel = 'INTEREST' AND business_date = ?",
                Integer.class, new java.sql.Date(today.getTime()));
        int interestTomorrow = jdbc.queryForObject(
                "SELECT COUNT(*) FROM txn WHERE channel = 'INTEREST' AND business_date = ?",
                Integer.class, new java.sql.Date(tomorrow.getTime()));
        assertTrue("interest is dated the day being closed", interestToday > 0);
        assertEquals(0, interestTomorrow);

        job.run(at(2026, Calendar.DECEMBER, 22, 20, 0));
        assertEquals("RELEASED", status(dueTomorrow));
    }

    private String status(long holdId) {
        return jdbc.queryForObject("SELECT status FROM funds_hold WHERE hold_id = ?", String.class, holdId);
    }

    private static Date at(int year, int month, int day, int hour, int minute) {
        Calendar cal = Calendar.getInstance(BankDates.BANK_TZ);
        cal.clear();
        cal.set(year, month, day, hour, minute, 0);
        return cal.getTime();
    }
}
