package com.bofa.corebanking;

import com.bofa.corebanking.domain.Customer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;

import java.util.TimeZone;

import static org.junit.Assert.assertEquals;

@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "bofa.seed.transactions-per-account=200")
public class SqlDateJsonTest {

    @Autowired
    private ObjectMapper mapper;

    @Test
    public void sqlDateIsWrittenAsStoredWhateverTheJvmZone() throws Exception {
        TimeZone original = TimeZone.getDefault();
        try {
            for (String zone : new String[]{"UTC", "America/New_York", "Asia/Tokyo"}) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone));
                Customer customer = new Customer();
                customer.setCustomerSince(java.sql.Date.valueOf("2014-03-11"));
                assertEquals(zone, "2014-03-11", mapper.readTree(mapper.writeValueAsString(customer)).get("customerSince").asText());
            }
        } finally {
            TimeZone.setDefault(original);
        }
    }
}
