package ua.kpi.comsys.vthreads;

/**
 * Опитувач реплік: паралельно звертається до всіх реплік, повертає найшвидшу
 * успішну відповідь і скасовує решту запитів.
 */
public interface NetworkTelemetryAggregator {

    /**
     * @throws IllegalArgumentException      якщо запит некоректний
     * @throws TelemetryUnavailableException якщо жодна репліка не відповіла успішно
     */
    TelemetryReport fetchFastestMetric(SensorQuery query);
}
