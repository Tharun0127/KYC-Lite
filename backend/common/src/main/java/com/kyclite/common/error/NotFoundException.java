package com.kyclite.common.error;

import java.io.Serial;
import java.util.Map;

/** Raised when a resource addressed by id does not exist. */
public class NotFoundException extends KycException {

    @Serial
    private static final long serialVersionUID = 1L;

    public NotFoundException(ErrorCode errorCode, Object id) {
        super(errorCode, errorCode.defaultDetail() + ": " + id, Map.of("resourceId", String.valueOf(id)));
    }
}
