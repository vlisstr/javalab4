package ua.kpi.comsys.vthreads;

/**
 * Одна репліка сервера даних. Виклик {@link #ping} — блокуюче мережеве I/O.
 */
public interface SensorReplica {

    String name();

    /**
     * @throws InterruptedException якщо запит скасовано (потік перервано)
     */
    SensorPing ping(SensorQuery query) throws InterruptedException;
}
