package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Підхід 3: віртуальні потоки ({@link Executors#newVirtualThreadPerTaskExecutor()}).
 *
 * <p>Для кожного запиту створюється власний executor у try-with-resources: віртуальні потоки
 * дешеві, тому пул не потрібен. {@code invokeAny} повертає першу успішну відповідь і перериває
 * решту задач, а {@code close()} чекає, доки вони справді завершаться, — ніяких «осиротілих»
 * потоків після повернення з методу (без витоків ресурсів).
 *
 * <p>Блокуючий {@code Thread.sleep} у віртуальному потоці не тримає потік ОС: віртуальний
 * потік від'єднується від потоку-носія, і той обслуговує інші задачі.
 */
public class VirtualThreadTelemetryAggregator implements NetworkTelemetryAggregator {

    private final List<SensorReplica> replicas;

    public VirtualThreadTelemetryAggregator() {
        this(SimulatedReplica.defaultReplicas());
    }

    public VirtualThreadTelemetryAggregator(List<SensorReplica> replicas) {
        this.replicas = Reports.checkReplicas(replicas);
    }

    @Override
    public TelemetryReport fetchFastestMetric(SensorQuery query) {
        SensorQueryValidator.validate(query);
        long start = System.nanoTime();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            SensorPing fastest = executor.invokeAny(Reports.pingTasks(replicas, query));
            return Reports.build(query, fastest, start);
        } catch (ExecutionException e) {
            throw new TelemetryUnavailableException("All replicas failed", e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TelemetryUnavailableException("Interrupted while waiting for replicas", e);
        }
    }
}
