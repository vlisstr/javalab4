package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(5)
class SimulatedReplicaTest {

    @ParameterizedTest
    @ValueSource(strings = {"TEMPERATURE", "HUMIDITY", "PRESSURE", "VOLTAGE"})
    void generatedValuesStayInMetricRange(String metric) throws InterruptedException {
        MetricType type = MetricType.valueOf(metric);
        SimulatedReplica replica = new SimulatedReplica("Replica-T", 0, 0);
        SensorQuery query = new SensorQuery("DEV-TEST1", metric);
        for (int i = 0; i < 2_000; i++) {
            SensorPing ping = replica.ping(query);
            assertTrue(ping.metricValue() >= type.min() && ping.metricValue() <= type.max(),
                    metric + " value out of range: " + ping.metricValue());
            assertEquals("Replica-T", ping.replicaNode());
            assertEquals("DEV-TEST1", ping.deviceId());
        }
    }

    @Test
    void metricRangesMatchSpecification() {
        assertEquals(-40.0, MetricType.TEMPERATURE.min());
        assertEquals(85.0, MetricType.TEMPERATURE.max());
        assertEquals(0.0, MetricType.HUMIDITY.min());
        assertEquals(100.0, MetricType.HUMIDITY.max());
        assertEquals(900.0, MetricType.PRESSURE.min());
        assertEquals(1100.0, MetricType.PRESSURE.max());
        assertEquals(3.0, MetricType.VOLTAGE.min());
        assertEquals(24.0, MetricType.VOLTAGE.max());
    }

    @Test
    void delayIsWithinConfiguredRange() throws InterruptedException {
        SimulatedReplica replica = new SimulatedReplica("Replica-T", 100, 150);
        long start = System.nanoTime();
        replica.ping(new SensorQuery("DEV-TEST1", "VOLTAGE"));
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        assertTrue(elapsedMs >= 100 && elapsedMs < 400, "elapsed " + elapsedMs);
    }

    @Test
    void defaultReplicasAreABC() {
        assertEquals(List.of("Replica-A", "Replica-B", "Replica-C"),
                SimulatedReplica.defaultReplicas().stream().map(SensorReplica::name).toList());
    }

    @Test
    void invalidConstructorArgumentsThrow() {
        assertThrows(IllegalArgumentException.class, () -> new SimulatedReplica(null));
        assertThrows(IllegalArgumentException.class, () -> new SimulatedReplica(" "));
        assertThrows(IllegalArgumentException.class, () -> new SimulatedReplica("R", -1, 10));
        assertThrows(IllegalArgumentException.class, () -> new SimulatedReplica("R", 10, 5));
    }

    @Test
    void percentileUsesNearestRank() {
        long[] sorted = new long[100];
        for (int i = 0; i < 100; i++) {
            sorted[i] = (i + 1) * 1_000_000L; // 1..100 мс
        }
        assertEquals(50.0, PerformanceBenchmarkMain.percentileMs(sorted, 50));
        assertEquals(95.0, PerformanceBenchmarkMain.percentileMs(sorted, 95));
        assertEquals(99.0, PerformanceBenchmarkMain.percentileMs(sorted, 99));
        assertEquals(7.0, PerformanceBenchmarkMain.percentileMs(new long[]{7_000_000L}, 99));
    }
}
