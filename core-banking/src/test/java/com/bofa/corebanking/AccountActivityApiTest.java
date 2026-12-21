package com.bofa.corebanking;

import com.bofa.common.util.BankDates;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;

import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "bofa.seed.transactions-per-account=200")
public class AccountActivityApiTest {

    @Autowired
    private TestRestTemplate rest;

    /** statements-service reads a period in pages of 500; a shorter page silently drops postings. */
    @Test
    public void pageHoldsTheRequestedNumberOfPostings() {
        Date today = BankDates.businessDate(new Date());
        String range = "from=" + BankDates.formatDate(BankDates.addDays(today, -150)) + "&to=" + BankDates.formatDate(today);
        Map body = rest.withBasicAuth("svc.payments", "Svc#Payments2020")
                .getForObject("/api/v1/accounts/104000123455/transactions?" + range + "&size=500", Map.class);

        int total = ((Number) body.get("total")).intValue();
        assertTrue("seed should give more than 100 postings in range, got " + total, total > 100 && total <= 500);
        assertEquals(total, ((List) body.get("content")).size());
    }
}
