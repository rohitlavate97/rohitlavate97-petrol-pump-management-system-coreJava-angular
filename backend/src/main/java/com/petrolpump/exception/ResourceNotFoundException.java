package com.petrolpump.exception;

import java.io.Serial;

/** 404: an entity with the given identifier does not exist (or is soft-deleted). */
public class ResourceNotFoundException extends ApiException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * @param resource human-readable resource name, e.g. "Fuel category"
     * @param id       identifier that was looked up
     */
    public ResourceNotFoundException(String resource, Object id) {
        super(404, "RESOURCE_NOT_FOUND", resource + " with id " + id + " was not found");
    }
}
