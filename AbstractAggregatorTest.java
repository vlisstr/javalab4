package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Спільний набір тестів для всіх трьох реалізацій. Кожна реалізація має власний підклас.
 */
@Timeout(5)
abstract class AbstractAggregatorTest {

    private static final SensorQuery QUERY = new SensorQuery("DEV-IOT01", "TEMPERATURE");

    private final List<NetworkTelemetryAggregator> created = new ArrayList<>();

    protected abstract NetworkTelemetryAggregator newAggregator(List<SensorReplica> replicas);

    private NetworkTelemetryAggregator aggregator(SensorReplica... replicas) {
        NetworkTelemetryAggregator aggregator = newAggregator(List.of(replicas));
        created.add(aggregator);
        return aggregator;
    }

    @AfterEach
    void closeAggregators() throws Exception {
        for (NetworkTelemetryAggregator aggregator : created) {
            if (aggregator instanceof AutoCloseable closeable) {
                closeable.close();
            }
        }
    }

    // ---------- Кроки 2–5: найшвидша відповідь та звіт ----------

    @Test
    void returnsFastestReplica() {
        TelemetryReport report = aggregator(
                TestReplica.ok("Replica-A", 300, 1.0),
                TestReplica.ok("Replica-B", 30, 2.0),
                TestReplica.ok("Replica-C", 200, 3.0)).fetchFastestMetric(QUERY);

        assertEquals("Replica-B", report.fastestPing().replicaNode());
        assertEquals(2.0, report.fastestPing().metricValue());
        assertEquals("DEV-IOT01", report.fastestPing().deviceId());
    }

    @Test
    void reportContainsTraceIdQueryAndLatency() {
        TelemetryReport report = aggregator(
                TestReplica.ok("Replica-A", 50, 1.0),
                TestReplica.ok("Replica-B", 400, 2.0),
                TestReplica.ok("Replica-C", 400, 3.0)).fetchFastestMetric(QUERY);

        assertTrue(report.traceId().matches(
                "TRACE-IOT-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"), report.traceId());
        assertEquals(QUERY, report.query());
        assertTrue(report.totalLatencyMs() >= 50, "latency " + report.totalLatencyMs());
        assertTrue(report.totalLatencyMs() < 400, "latency " + report.totalLatencyMs());
    }

    @Test
    void eachReportHasUniqueTraceId() {
        NetworkTelemetryAggregator aggregator = aggregator(TestReplica.ok("Replica-A", 1, 1.0));
        assertNotEquals(aggregator.fetchFastestMetric(QUERY).traceId(),
                aggregator.fetchFastestMetric(QUERY).traceId());
    }

    // ---------- Крок 4: скасування повільних запитів ----------

    @Test
    void slowerReplicasAreCancelled() throws InterruptedException {
        TestReplica fast = TestReplica.ok("Replica-A", 20, 1.0);
        TestReplica slowB = TestReplica.ok("Replica-B", 10_000, 2.0);
        TestReplica slowC = TestReplica.ok("Replica-C", 10_000, 3.0);

        long start = System.nanoTime();
        TelemetryReport report = aggregator(fast, slowB, slowC).fetchFastestMetric(QUERY);
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

        assertEquals("Replica-A", report.fastestPing().replicaNode());
        assertTrue(elapsedMs < 2_000, "did not wait for slow replicas: " + elapsedMs + " ms");
        // якщо повільна репліка встигла стартувати — її потік має бути перервано
        for (TestReplica slow : List.of(slowB, slowC)) {
            if (slow.calls.get() > 0) {
                assertTrue(slow.interrupted.await(2, TimeUnit.SECONDS), slow.name() + " was not cancelled");
            }
        }
    }

    // ---------- Обробка збоїв I/O ----------

    @Test
    void failedReplicaIsIgnored() {
        TelemetryReport report = aggregator(
                TestReplica.failing("Replica-A", 5),
                TestReplica.ok("Replica-B", 80, 2.0),
                TestReplica.failing("Replica-C", 10)).fetchFastestMetric(QUERY);
        assertEquals("Replica-B", report.fastestPing().replicaNode());
    }

    @Test
    void allReplicasFailingThrowsTelemetryUnavailable() {
        NetworkTelemetryAggregator aggregator = aggregator(
                TestReplica.failing("Replica-A", 5),
                TestReplica.failing("Replica-B", 10),
                TestReplica.failing("Replica-C", 15));
        TelemetryUnavailableException ex = assertThrows(TelemetryUnavailableException.class,
                () -> aggregator.fetchFastestMetric(QUERY));
        assertTrue(ex.getCause() instanceof IllegalStateException, String.valueOf(ex.getCause()));
    }

    // ---------- Крок 1: валідація ----------

    @Test
    void nullQueryThrows() {
        NetworkTelemetryAggregator aggregator = aggregator(TestReplica.ok("Replica-A", 1, 1.0));
        assertThrows(IllegalArgumentException.class, () -> aggregator.fetchFastestMetric(null));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"DEV-ABC", "DEV-ABCDEFGHI", "dev-IOT01", "DEV-iot01", "DEV_IOT01",
            "XDEV-IOT01", "DEV-IOT01 ", "DEV-IOT-1", "IOT01"})
    void invalidDeviceIdThrowsAndReplicasAreNotCalled(String deviceId) {
        TestReplica replica = TestReplica.ok("Replica-A", 1, 1.0);
        NetworkTelemetryAggregator aggregator = aggregator(replica);
        assertThrows(IllegalArgumentException.class,
                () -> aggregator.fetchFastestMetric(new SensorQuery(deviceId, "TEMPERATURE")));
        assertEquals(0, replica.calls.get());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"temperature", "Temperature", "CURRENT", " VOLTAGE", "TEMP"})
    void invalidMetricTypeThrows(String metricType) {
        NetworkTelemetryAggregator aggregator = aggregator(TestReplica.ok("Replica-A", 1, 1.0));
        assertThrows(IllegalArgumentException.class,
                () -> aggregator.fetchFastestMetric(new SensorQuery("DEV-IOT01", metricType)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"DEV-1234", "DEV-SENSOR99", "DEV-ABCDEFGH", "DEV-IOT01"})
    void validDeviceIdsAreAccepted(String deviceId) {
        NetworkTelemetryAggregator aggregator = aggregator(TestReplica.ok("Replica-A", 1, 1.0));
        assertEquals(deviceId,
                aggregator.fetchFastestMetric(new SensorQuery(deviceId, "VOLTAGE")).query().deviceId());
    }

    @Test
    void invalidReplicaListThrows() {
        assertThrows(IllegalArgumentException.class, () -> newAggregator(null));
        assertThrows(IllegalArgumentException.class, () -> newAggregator(List.of()));
        List<SensorReplica> withNull = new ArrayList<>();
        withNull.add(null);
        assertThrows(IllegalArgumentException.class, () -> newAggregator(withNull));
    }

    // ---------- Конкурентність ----------

    @Test
    void handlesManyConcurrentRequests() throws Exception {
        NetworkTelemetryAggregator aggregator = aggregator(
                TestReplica.ok("Replica-A", 20, 1.0),
                TestReplica.ok("Replica-B", 30, 2.0),
                TestReplica.ok("Replica-C", 40, 3.0));
        List<Future<TelemetryReport>> futures = new ArrayList<>();
        try (ExecutorService clients = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 200; i++) {
                futures.add(clients.submit(() -> aggregator.fetchFastestMetric(QUERY)));
            }
        }
        for (Future<TelemetryReport> future : futures) {
            assertEquals(QUERY, future.get().query());
        }
    }
}
