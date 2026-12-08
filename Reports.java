package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

/**
 * Спільні допоміжні методи для всіх трьох реалізацій.
 */
final class Reports {

    static final String TRACE_PREFIX = "TRACE-IOT-";

    private Reports() {
    }

    static List<Callable<SensorPing>> pingTasks(List<SensorReplica> replicas, SensorQuery query) {
        return replicas.stream()
                .<Callable<SensorPing>>map(replica -> () -> replica.ping(query))
                .toList();
    }

    /** Крок 5: формування звіту. */
    static TelemetryReport build(SensorQuery query, SensorPing fastest, long startNanos) {
        long latencyMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
        return new TelemetryReport(TRACE_PREFIX + UUID.randomUUID(), query, fastest, latencyMs);
    }

    static List<SensorReplica> checkReplicas(List<SensorReplica> replicas) {
        if (replicas == null || replicas.isEmpty() || replicas.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Replicas list cannot be null, empty or contain null");
        }
        return List.copyOf(replicas);
    }
}
