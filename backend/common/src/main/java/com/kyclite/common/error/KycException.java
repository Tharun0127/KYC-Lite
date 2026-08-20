package com.kyclite.common.error;

import java.io.Serial;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Base type for every failure the domain raises deliberately.
 *
 * <p>Carrying the {@link ErrorCode} on the exception keeps the HTTP status and the
 * machine-readable code in one place, so the controller advice never has to map
 * exception classes onto statuses by hand.
 */
public class KycException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final transient ErrorCode errorCode;
    private final transient Map<String, Object> properties;

    public KycException(ErrorCode errorCode) {
        this(errorCode, errorCode.defaultDetail(), Map.of());
    }

    public KycException(ErrorCode errorCode, String detail) {
        this(errorCode, detail, Map.of());
    }

    public KycException(ErrorCode errorCode, String detail, Map<String, Object> properties) {
        super(detail);
        this.errorCode = errorCode;
        this.properties = new LinkedHashMap<>(properties);
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    /** Extra fields merged into the problem body, e.g. the offending hit id. */
    public Map<String, Object> getProperties() {
        return Collections.unmodifiableMap(properties);
    }
}
