package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompletableFutureTelemetryAggregatorTest extends AbstractAggregatorTest {

    @Override
    protected NetworkTelemetryAggregator newAggregator(List<SensorReplica> replicas) {
        return new CompletableFutureTelemetryAggregator(replicas, 10);
    }

    @Test
    void nonPositivePoolSizeThrows() {
        List<SensorReplica> replicas = SimulatedReplica.defaultReplicas();
        assertThrows(IllegalArgumentException.class, () -> new CompletableFutureTelemetryAggregator(replicas, 0));
    }

    @Test
    void firstSuccessfulSkipsFailures() {
        CompletableFuture<String> failed = CompletableFuture.failedFuture(new IllegalStateException("x"));
        CompletableFuture<String> ok = CompletableFuture.completedFuture("ok");
        assertEquals("ok", CompletableFutureTelemetryAggregator.firstSuccessful(List.of(failed, ok)).join());
    }

    @Test
    void firstSuccessfulFailsOnlyWhenAllFail() {
        CompletableFuture<String> a = CompletableFuture.failedFuture(new IllegalStateException("a"));
        CompletableFuture<String> b = CompletableFuture.failedFuture(new IllegalStateException("b"));
        CompletableFuture<String> result = CompletableFutureTelemetryAggregator.firstSuccessful(List.of(a, b));
        assertTrue(result.isCompletedExceptionally());
    }
}
