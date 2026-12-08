package ua.kpi.comsys.vthreads;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Імітація репліки: блокуюча затримка {@code Thread.sleep} у діапазоні
 * [minDelayMs, maxDelayMs] та випадкове значення в допустимому для метрики діапазоні.
 */
public final class SimulatedReplica implements SensorReplica {

    public static final long DEFAULT_MIN_DELAY_MS = 100;
    public static final long DEFAULT_MAX_DELAY_MS = 600;

    private final String name;
    private final long minDelayMs;
    private final long maxDelayMs;

    public SimulatedReplica(String name) {
        this(name, DEFAULT_MIN_DELAY_MS, DEFAULT_MAX_DELAY_MS);
    }

    public SimulatedReplica(String name, long minDelayMs, long maxDelayMs) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Replica name cannot be null or blank");
        }
        if (minDelayMs < 0 || maxDelayMs < minDelayMs) {
            throw new IllegalArgumentException("Invalid delay range: [" + minDelayMs + ", " + maxDelayMs + "]");
        }
        this.name = name;
        this.minDelayMs = minDelayMs;
        this.maxDelayMs = maxDelayMs;
    }

    /** Три стандартні репліки Replica-A, Replica-B, Replica-C із затримкою 100–600 мс. */
    public static List<SensorReplica> defaultReplicas() {
        return List.of(
                new SimulatedReplica("Replica-A"),
                new SimulatedReplica("Replica-B"),
                new SimulatedReplica("Replica-C"));
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public SensorPing ping(SensorQuery query) throws InterruptedException {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Thread.sleep(random.nextLong(minDelayMs, maxDelayMs + 1));
        MetricType type = SensorQueryValidator.validate(query);
        double value = random.nextDouble(type.min(), Math.nextUp(type.max()));
        return new SensorPing(query.deviceId(), name, value, Instant.now());
    }
}
