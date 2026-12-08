package ua.kpi.comsys.vthreads;

/**
 * Підсумковий звіт: найшвидша відповідь серед реплік.
 *
 * @param traceId        ідентифікатор транзакції {@code TRACE-IOT-<UUID>}
 * @param query          вихідний запит
 * @param fastestPing    перша успішна відповідь
 * @param totalLatencyMs повний час очікування в мілісекундах
 */
public record TelemetryReport(String traceId, SensorQuery query, SensorPing fastestPing, long totalLatencyMs) {
}
