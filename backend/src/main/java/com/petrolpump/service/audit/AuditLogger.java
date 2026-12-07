package com.petrolpump.service.audit;

/**
 * Records audit events. Defined in the service layer, implemented in the repository layer
 * (dependency inversion): services depend on this interface, never on JDBC.
 *
 * <p>Call it inside the business transaction, so the audit row commits or rolls back together
 * with the change it describes.
 */
@FunctionalInterface
public interface AuditLogger {

    void record(AuditEvent event);
}
