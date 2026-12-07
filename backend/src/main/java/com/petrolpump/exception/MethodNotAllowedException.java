package com.petrolpump.exception;

import java.io.Serial;
import java.util.Objects;

/** 405: the path exists, but not for this method. The response carries an {@code Allow} header. */
public class MethodNotAllowedException extends ApiException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String allowHeader;

    /**
     * @param allowHeader value for the {@code Allow} header, e.g. {@code "GET, HEAD, POST"}
     */
    public MethodNotAllowedException(String method, String path, String allowHeader) {
        super(405, "METHOD_NOT_ALLOWED", "Method " + method + " is not allowed for " + path);
        this.allowHeader = Objects.requireNonNull(allowHeader, "allowHeader");
    }

    public String allowHeader() {
        return allowHeader;
    }
}
