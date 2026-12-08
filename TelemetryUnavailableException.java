package ua.kpi.comsys.vthreads;

/**
 * Жодна репліка не повернула успішну відповідь (або очікування перервано).
 */
public class TelemetryUnavailableException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public TelemetryUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
