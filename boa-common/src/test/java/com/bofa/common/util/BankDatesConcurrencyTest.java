package com.bofa.common.util;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.Assert.assertEquals;

public class BankDatesConcurrencyTest {

    private static final int THREADS = 8;
    private static final int ROUNDS = 20000;

    /**
     * A hold's release date is parsed while other requests format the business date (the
     * INVALID_RELEASE_DATE rejection message). Neither may change the other's result.
     */
    @Test
    public void parsingADateIsNotAffectedByConcurrentFormatting() throws Exception {
        final Date businessDate = BankDates.parseDate("2026-12-21");
        final CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            List<Future<Integer>> results = new ArrayList<Future<Integer>>();
            for (int t = 0; t < THREADS; t++) {
                final boolean parser = t % 2 == 0;
                final String releaseOn = "2026-12-" + (22 + t);
                results.add(pool.submit(new Callable<Integer>() {
                    @Override
                    public Integer call() throws Exception {
                        start.await();
                        int wrong = 0;
                        for (int i = 0; i < ROUNDS; i++) {
                            try {
                                if (parser) {
                                    if (!releaseOn.equals(BankDates.formatDate(BankDates.parseDate(releaseOn)))) {
                                        wrong++;
                                    }
                                } else if (!"2026-12-21".equals(BankDates.formatDate(businessDate))
                                        || !"2026-12-21T00:00:00".equals(BankDates.formatTimestamp(businessDate))) {
                                    wrong++;
                                }
                            } catch (RuntimeException e) {
                                wrong++;
                            }
                        }
                        return wrong;
                    }
                }));
            }
            start.countDown();
            int wrong = 0;
            for (Future<Integer> result : results) {
                wrong += result.get();
            }
            assertEquals("dates changed by a concurrent parse or format", 0, wrong);
        } finally {
            pool.shutdownNow();
        }
    }
}
