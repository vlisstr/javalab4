package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Підхід 1: класична модель — фіксований пул платформних потоків ОС ({@link ThreadPoolExecutor}).
 *
 * <p>{@link ExecutorService#invokeAny} повертає першу успішну відповідь і перериває
 * (скасовує) решту задач. Кожен блокуючий {@code Thread.sleep} займає справжній потік ОС,
 * тому пропускна здатність обмежена розміром пулу.
 */
public class PlatformThreadPoolTelemetryAggregator implements NetworkTelemetryAggregator, AutoCloseable {

    public static final int DEFAULT_POOL_SIZE = 10;

    private final List<SensorReplica> replicas;
    private final ThreadPoolExecutor pool;

    public PlatformThreadPoolTelemetryAggregator() {
        this(SimulatedReplica.defaultReplicas(), DEFAULT_POOL_SIZE);
    }

    public PlatformThreadPoolTelemetryAggregator(List<SensorReplica> replicas, int poolSize) {
        if (poolSize <= 0) {
            throw new IllegalArgumentException("poolSize must be greater than 0");
        }
        this.replicas = Reports.checkReplicas(replicas);
        this.pool = new ThreadPoolExecutor(poolSize, poolSize, 0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(), namedThreads("platform-replica-"));
    }

    @Override
    public TelemetryReport fetchFastestMetric(SensorQuery query) {
        SensorQueryValidator.validate(query);
        long start = System.nanoTime();
        try {
            SensorPing fastest = pool.invokeAny(Reports.pingTasks(replicas, query));
            return Reports.build(query, fastest, start);
        } catch (ExecutionException e) {
            throw new TelemetryUnavailableException("All replicas failed", e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TelemetryUnavailableException("Interrupted while waiting for replicas", e);
        }
    }

    @Override
    public void close() {
        pool.shutdownNow();
        try {
            pool.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    static ThreadFactory namedThreads(String prefix) {
        AtomicInteger counter = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }
}
