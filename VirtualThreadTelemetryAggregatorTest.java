package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VirtualThreadTelemetryAggregatorTest extends AbstractAggregatorTest {

    @Override
    protected NetworkTelemetryAggregator newAggregator(List<SensorReplica> replicas) {
        return new VirtualThreadTelemetryAggregator(replicas);
    }

    /**
     * 5 000 одночасних запитів із реальною затримкою реплік 100–600 мс:
     * завершується за секунди і не створює тисяч потоків ОС.
     */
    @Test
    @Timeout(10)
    void scalesToThousandsOfConcurrentRequestsWithoutOsThreads() throws Exception {
        NetworkTelemetryAggregator aggregator = new VirtualThreadTelemetryAggregator();
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        threads.resetPeakThreadCount();
        int before = threads.getThreadCount();

        List<Future<TelemetryReport>> futures = new ArrayList<>();
        try (ExecutorService clients = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 5_000; i++) {
                SensorQuery query = new SensorQuery(String.format("DEV-%05d", i), "HUMIDITY");
                futures.add(clients.submit(() -> aggregator.fetchFastestMetric(query)));
            }
        }
        for (Future<TelemetryReport> future : futures) {
            TelemetryReport report = future.get();
            assertTrue(report.totalLatencyMs() <= 700, "latency " + report.totalLatencyMs());
        }
        assertEquals(5_000, futures.size());
        // 15 000 віртуальних потоків реплік + 5 000 клієнтських — а потоків ОС лише кілька десятків
        assertTrue(threads.getPeakThreadCount() - before < 100,
                "peak OS threads grew by " + (threads.getPeakThreadCount() - before));
    }
}
