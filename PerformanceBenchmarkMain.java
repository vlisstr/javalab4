package ua.kpi.comsys.vthreads;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Навантажувальний бенчмарк трьох підходів.
 *
 * <p>Для кожного підходу: розігрів (1 000 запитів), далі фаза виконання (10 000 одночасних
 * запитів). Клієнтське навантаження для всіх підходів однакове: кожен запит надсилає окремий
 * віртуальний потік, тож різниця в результатах походить лише від моделі всередині агрегатора.
 *
 * <p>Параметри (необов'язкові): {@code --requests=10000 --warmup=1000 --pool=100}.
 */
public final class PerformanceBenchmarkMain {

    private static final String[] METRICS = {"TEMPERATURE", "HUMIDITY", "PRESSURE", "VOLTAGE"};
    private static final long MB = 1024L * 1024L;

    private PerformanceBenchmarkMain() {
    }

    /** Метрики однієї фази виконання. */
    record PhaseResult(String approach, int requests, int failures, long totalMs, double throughput,
                       double p50, double p95, double p99, int baselineThreads, int peakThreads,
                       long heapAfterMb, long heapPeakMb) {
    }

    public static void main(String[] args) {
        int requests = intArg(args, "requests", 10_000);
        int warmup = intArg(args, "warmup", 1_000);
        int poolSize = intArg(args, "pool", 100);

        System.out.printf("Java %s, CPU cores: %d, max heap: %d MB%n",
                Runtime.version(), Runtime.getRuntime().availableProcessors(), Runtime.getRuntime().maxMemory() / MB);
        System.out.printf("Requests: %,d, warm-up: %,d, platform pool size: %d, replica delay: %d-%d ms%n%n",
                requests, warmup, poolSize, SimulatedReplica.DEFAULT_MIN_DELAY_MS, SimulatedReplica.DEFAULT_MAX_DELAY_MS);

        List<PhaseResult> results = new ArrayList<>();
        results.add(benchmark("ThreadPool (" + poolSize + " platform)",
                () -> new PlatformThreadPoolTelemetryAggregator(SimulatedReplica.defaultReplicas(), poolSize),
                warmup, requests));
        results.add(benchmark("CompletableFuture (" + poolSize + " platform)",
                () -> new CompletableFutureTelemetryAggregator(SimulatedReplica.defaultReplicas(), poolSize),
                warmup, requests));
        results.add(benchmark("Virtual Threads",
                VirtualThreadTelemetryAggregator::new,
                warmup, requests));

        printTable(results);
    }

    private static PhaseResult benchmark(String name, Supplier<NetworkTelemetryAggregator> factory,
                                         int warmup, int requests) {
        NetworkTelemetryAggregator aggregator = factory.get();
        try {
            System.out.printf("[%s] warm-up: %,d requests...%n", name, warmup);
            runPhase(name, aggregator, warmup);
            System.out.printf("[%s] execution: %,d requests...%n", name, requests);
            PhaseResult result = runPhase(name, aggregator, requests);
            System.out.printf("[%s] done in %,d ms%n%n", name, result.totalMs());
            return result;
        } finally {
            if (aggregator instanceof AutoCloseable closeable) {
                try {
                    closeable.close();
                } catch (Exception e) {
                    System.err.println("Failed to close " + name + ": " + e);
                }
            }
        }
    }

    private static PhaseResult runPhase(String name, NetworkTelemetryAggregator aggregator, int requests) {
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        Runtime runtime = Runtime.getRuntime();

        System.gc();
        threads.resetPeakThreadCount();
        int baselineThreads = threads.getThreadCount();

        AtomicLong heapPeak = new AtomicLong(usedHeapMb(runtime));
        Thread heapSampler = Thread.ofPlatform().daemon().name("heap-sampler").start(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                heapPeak.accumulateAndGet(usedHeapMb(runtime), Math::max);
                try {
                    Thread.sleep(20);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });

        long[] latenciesNanos = new long[requests];
        AtomicInteger failures = new AtomicInteger();
        long start = System.nanoTime();
        try (ExecutorService clients = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < requests; i++) {
                int index = i;
                SensorQuery query = new SensorQuery(String.format("DEV-%06d", i), METRICS[i % METRICS.length]);
                clients.submit(() -> {
                    long requestStart = System.nanoTime();
                    try {
                        aggregator.fetchFastestMetric(query);
                    } catch (RuntimeException e) {
                        failures.incrementAndGet();
                    }
                    latenciesNanos[index] = System.nanoTime() - requestStart;
                });
            }
        }
        long totalNanos = System.nanoTime() - start;

        heapSampler.interrupt();
        long heapAfter = usedHeapMb(runtime);
        heapPeak.accumulateAndGet(heapAfter, Math::max);

        Arrays.sort(latenciesNanos);
        long totalMs = TimeUnit.NANOSECONDS.toMillis(totalNanos);
        double throughput = requests / (totalNanos / 1_000_000_000.0);
        return new PhaseResult(name, requests, failures.get(), totalMs, throughput,
                percentileMs(latenciesNanos, 50), percentileMs(latenciesNanos, 95), percentileMs(latenciesNanos, 99),
                baselineThreads, threads.getPeakThreadCount(), heapAfter, heapPeak.get());
    }

    /** Формула з умови: (totalMemory - freeMemory) / (1024 * 1024). */
    private static long usedHeapMb(Runtime runtime) {
        return (runtime.totalMemory() - runtime.freeMemory()) / MB;
    }

    /** Перцентиль методом nearest-rank по відсортованому масиву. */
    static double percentileMs(long[] sortedNanos, double percentile) {
        int rank = (int) Math.ceil(percentile / 100.0 * sortedNanos.length);
        int index = Math.clamp(rank - 1, 0, sortedNanos.length - 1);
        return sortedNanos[index] / 1_000_000.0;
    }

    private static void printTable(List<PhaseResult> results) {
        String format = "%-32s | %10s | %12s | %8s | %8s | %8s | %16s | %9s | %9s | %6s%n";
        System.out.println("=".repeat(150));
        System.out.printf(format, "Approach", "Total, ms", "ops/sec", "p50, ms", "p95, ms", "p99, ms",
                "OS threads b/pk", "Heap, MB", "Heap pk", "Errors");
        System.out.println("-".repeat(150));
        for (PhaseResult r : results) {
            System.out.printf(Locale.ROOT, format, r.approach(),
                    String.format(Locale.ROOT, "%,d", r.totalMs()),
                    String.format(Locale.ROOT, "%,.1f", r.throughput()),
                    String.format(Locale.ROOT, "%.1f", r.p50()),
                    String.format(Locale.ROOT, "%.1f", r.p95()),
                    String.format(Locale.ROOT, "%.1f", r.p99()),
                    r.baselineThreads() + " / " + r.peakThreads(),
                    r.heapAfterMb(), r.heapPeakMb(), r.failures());
        }
        System.out.println("=".repeat(150));
        System.out.println("OS threads b/pk: platform threads before the phase / peak during the phase "
                + "(ThreadMXBean.getPeakThreadCount, virtual threads are not counted).");
    }

    private static int intArg(String[] args, String name, int defaultValue) {
        String prefix = "--" + name + "=";
        return Arrays.stream(args)
                .filter(arg -> arg.startsWith(prefix))
                .map(arg -> arg.substring(prefix.length()))
                .findFirst()
                .map(value -> {
                    int parsed = Integer.parseInt(value);
                    if (parsed <= 0) {
                        throw new IllegalArgumentException("--" + name + " must be greater than 0");
                    }
                    return parsed;
                })
                .orElse(defaultValue);
    }
}
