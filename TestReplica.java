package ua.kpi.comsys.vthreads;

import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Детермінована репліка для тестів: фіксована затримка, опціональна помилка,
 * фіксація того, що виклик було скасовано (перервано).
 */
final class TestReplica implements SensorReplica {

    private final String name;
    private final long delayMs;
    private final boolean fails;
    private final double value;
    final AtomicInteger calls = new AtomicInteger();
    final CountDownLatch interrupted = new CountDownLatch(1);

    private TestReplica(String name, long delayMs, boolean fails, double value) {
        this.name = name;
        this.delayMs = delayMs;
        this.fails = fails;
        this.value = value;
    }

    static TestReplica ok(String name, long delayMs, double value) {
        return new TestReplica(name, delayMs, false, value);
    }

    static TestReplica failing(String name, long delayMs) {
        return new TestReplica(name, delayMs, true, 0);
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public SensorPing ping(SensorQuery query) throws InterruptedException {
        calls.incrementAndGet();
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException e) {
            interrupted.countDown();
            throw e;
        }
        if (fails) {
            throw new IllegalStateException("Replica " + name + " is down");
        }
        return new SensorPing(query.deviceId(), name, value, Instant.now());
    }
}
