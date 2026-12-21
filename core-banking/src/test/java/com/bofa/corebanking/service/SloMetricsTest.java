package com.bofa.corebanking.service;

import org.junit.Test;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SloMetricsTest {

    private static final long MINUTE_MS = 60 * 1000L;

    @Test
    public void samplesOlderThanTheWindowAreDroppedWithoutPollingSnapshot() {
        SloMetrics metrics = new SloMetrics();
        long start = 1000000L;
        // one request per second for two hours, /ops/health/slo never polled
        for (int i = 0; i < 2 * 60 * 60; i++) {
            metrics.record("GET /api/v1/accounts/{accountNumber}", 12, 200, start + i * 1000L);
        }
        int retained = metrics.retainedSamples();
        assertTrue("retained " + retained + " samples, expected at most the 15-minute window (901)", retained <= 901);
    }

    @Test
    public void snapshotStillReportsTheLastFifteenMinutes() {
        SloMetrics metrics = new SloMetrics();
        long now = System.currentTimeMillis();
        metrics.record("GET /api/v1/customers/{cif}", 40, 200, now - 20 * MINUTE_MS);
        metrics.record("GET /api/v1/customers/{cif}", 10, 200, now - 2 * MINUTE_MS);
        metrics.record("GET /api/v1/customers/{cif}", 30, 500, now - MINUTE_MS);

        Map<String, Object> m = metrics.snapshot().get("GET /api/v1/customers/{cif}");
        assertEquals(2, m.get("requests"));
        assertEquals(30L, m.get("p95Ms"));
        assertEquals(0.5, (Double) m.get("errorRate"), 0.0001);
    }
}
