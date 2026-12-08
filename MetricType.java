package ua.kpi.comsys.vthreads;

import java.util.Arrays;
import java.util.Optional;

/**
 * Допустимі типи метрик та діапазони їхніх значень.
 */
public enum MetricType {
    TEMPERATURE(-40.0, 85.0),
    HUMIDITY(0.0, 100.0),
    PRESSURE(900.0, 1100.0),
    VOLTAGE(3.0, 24.0);

    private final double min;
    private final double max;

    MetricType(double min, double max) {
        this.min = min;
        this.max = max;
    }

    public double min() {
        return min;
    }

    public double max() {
        return max;
    }

    /** Точна відповідність назві (з урахуванням регістру), без винятків. */
    public static Optional<MetricType> fromName(String name) {
        return Arrays.stream(values())
                .filter(type -> type.name().equals(name))
                .findFirst();
    }
}
