package ua.kpi.comsys.vthreads;

import java.util.regex.Pattern;

/**
 * Крок 1: сувора перевірка вхідного запиту.
 */
public final class SensorQueryValidator {

    private static final Pattern DEVICE_ID = Pattern.compile("DEV-[A-Z0-9]{4,8}");

    private SensorQueryValidator() {
    }

    /**
     * @return тип метрики запиту
     * @throws IllegalArgumentException якщо запит, deviceId або metricType некоректні
     */
    public static MetricType validate(SensorQuery query) {
        if (query == null) {
            throw new IllegalArgumentException("Query cannot be null");
        }
        String deviceId = query.deviceId();
        if (deviceId == null || !DEVICE_ID.matcher(deviceId).matches()) {
            throw new IllegalArgumentException(
                    "Invalid deviceId: '" + deviceId + "', expected pattern DEV-[A-Z0-9]{4,8}");
        }
        return MetricType.fromName(query.metricType())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Invalid metricType: '" + query.metricType()
                                + "', expected TEMPERATURE, HUMIDITY, PRESSURE or VOLTAGE"));
    }
}
