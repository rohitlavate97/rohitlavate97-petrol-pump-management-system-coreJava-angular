package com.petrolpump.service;

/**
 * Who/where a request came from, passed from controllers to services for auditing and session
 * records - so services stay free of HTTP types.
 *
 * @param requestId the X-Request-Id correlating logs, audit rows and the client's error report
 * @param ipAddress client address (behind Nginx: from X-Forwarded-For, Phase 27)
 * @param userAgent the client's User-Agent, to show users which devices hold sessions
 */
public record RequestMetadata(String requestId, String ipAddress, String userAgent) {

    public RequestMetadata(String requestId, String ipAddress) {
        this(requestId, ipAddress, null);
    }

    public static RequestMetadata none() {
        return new RequestMetadata(null, null, null);
    }
}
