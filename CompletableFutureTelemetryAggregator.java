package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Підхід 2: асинхронна модель на {@link CompletableFuture}.
 *
 * <p>Три запити запускаються одночасно, результат будується ланцюжком
 * {@code firstSuccessful → whenComplete(cancel losers) → thenApply(report)}.
 *
 * <p>Важливо: {@code CompletableFuture.cancel(true)} сам по собі НЕ перериває потік,
 * що виконує {@code supplyAsync}. Тому кожен виклик запускається через
 * {@link ExecutorService#submit}, а скасування CompletableFuture передається
 * у справжній {@link Future}, який уже перериває сплячий потік.
 */
public class CompletableFutureTelemetryAggregator implements NetworkTelemetryAggregator, AutoCloseable {

    public static final int DEFAULT_POOL_SIZE = 10;

    private final List<SensorReplica> replicas;
    private final ThreadPoolExecutor executor;

    public CompletableFutureTelemetryAggregator() {
        this(SimulatedReplica.defaultReplicas(), DEFAULT_POOL_SIZE);
    }

    public CompletableFutureTelemetryAggregator(List<SensorReplica> replicas, int poolSize) {
        if (poolSize <= 0) {
            throw new IllegalArgumentException("poolSize must be greater than 0");
        }
        this.replicas = Reports.checkReplicas(replicas);
        this.executor = new ThreadPoolExecutor(poolSize, poolSize, 0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(), PlatformThreadPoolTelemetryAggregator.namedThreads("cf-replica-"));
    }

    @Override
    public TelemetryReport fetchFastestMetric(SensorQuery query) {
        SensorQueryValidator.validate(query);
        long start = System.nanoTime();

        List<CompletableFuture<SensorPing>> calls = replicas.stream()
                .map(replica -> callAsync(replica, query))
                .toList();

        CompletableFuture<TelemetryReport> report = firstSuccessful(calls)
                .whenComplete((ping, error) -> calls.forEach(call -> call.cancel(true)))
                .thenApply(fastest -> Reports.build(query, fastest, start));
        try {
            return report.join();
        } catch (CompletionException e) {
            throw e.getCause() instanceof TelemetryUnavailableException unavailable
                    ? unavailable
                    : new TelemetryUnavailableException("All replicas failed", e.getCause());
        }
    }

    /** Асинхронний виклик репліки, скасування якого перериває потік виконання. */
    private CompletableFuture<SensorPing> callAsync(SensorReplica replica, SensorQuery query) {
        CompletableFuture<SensorPing> result = new CompletableFuture<>();
        Future<?> task = executor.submit(() -> {
            try {
                result.complete(replica.ping(query));
            } catch (InterruptedException e) {
                result.cancel(false);
            } catch (Exception e) {
                result.completeExceptionally(e);
            }
        });
        result.whenComplete((ping, error) -> {
            if (result.isCancelled()) {
                task.cancel(true);
            }
        });
        return result;
    }

    /** Завершується першою успішною відповіддю; помилкою — лише якщо впали всі виклики. */
    static <T> CompletableFuture<T> firstSuccessful(List<CompletableFuture<T>> futures) {
        CompletableFuture<T> first = new CompletableFuture<>();
        AtomicInteger failures = new AtomicInteger();
        for (CompletableFuture<T> future : futures) {
            future.whenComplete((value, error) -> {
                if (error == null) {
                    first.complete(value);
                } else if (failures.incrementAndGet() == futures.size()) {
                    Throwable cause = error instanceof CompletionException ? error.getCause() : error;
                    first.completeExceptionally(new TelemetryUnavailableException("All replicas failed", cause));
                }
            });
        }
        return first;
    }

    @Override
    public void close() {
        executor.shutdownNow();
        try {
            executor.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
