package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;

class PlatformThreadPoolTelemetryAggregatorTest extends AbstractAggregatorTest {

    @Override
    protected NetworkTelemetryAggregator newAggregator(List<SensorReplica> replicas) {
        return new PlatformThreadPoolTelemetryAggregator(replicas, 10);
    }

    @Test
    void nonPositivePoolSizeThrows() {
        List<SensorReplica> replicas = SimulatedReplica.defaultReplicas();
        assertThrows(IllegalArgumentException.class, () -> new PlatformThreadPoolTelemetryAggregator(replicas, 0));
        assertThrows(IllegalArgumentException.class, () -> new PlatformThreadPoolTelemetryAggregator(replicas, -1));
    }
}
