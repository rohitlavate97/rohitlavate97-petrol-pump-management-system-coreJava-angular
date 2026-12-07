package com.petrolpump.enums;

import com.petrolpump.util.EnumParser;

/** Kind of executor the HTTP server uses to run request handlers. */
public enum ExecutorType {

    /**
     * Bounded {@code ThreadPoolExecutor} of platform (OS) threads. Predictable resource use;
     * concurrency is capped at {@code server.thread-pool-size}.
     */
    PLATFORM,

    /**
     * One virtual thread per request (Java 21). Blocking I/O parks the virtual thread
     * instead of an OS thread, so thousands of concurrent blocking requests are cheap.
     */
    VIRTUAL;

    public static ExecutorType fromValue(String value) {
        return EnumParser.parse(ExecutorType.class, value);
    }
}
