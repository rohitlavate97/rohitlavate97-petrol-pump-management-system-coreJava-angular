package com.petrolpump.service.audit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Test fake: keeps events in memory for assertions. */
public final class RecordingAuditLogger implements AuditLogger {

    private final List<AuditEvent> events = Collections.synchronizedList(new ArrayList<>());

    @Override
    public void record(AuditEvent event) {
        events.add(event);
    }

    public List<AuditEvent> events() {
        return List.copyOf(events);
    }
}
