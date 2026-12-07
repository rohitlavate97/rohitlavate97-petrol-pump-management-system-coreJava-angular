package com.petrolpump.middleware;

import com.petrolpump.server.ExceptionMapper;
import com.petrolpump.server.Middleware;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Outermost global middleware: request correlation and access logging.
 *
 * <ul>
 *   <li>Takes the client's {@code X-Request-Id} if it is well-formed, otherwise generates a
 *       UUID. Validation matters: a header containing CR/LF could forge extra log lines
 *       (log injection), and an unbounded value could bloat every log line.</li>
 *   <li>Stores the id as a request attribute (the exception mapper copies it into error
 *       bodies) and in the SLF4J MDC, so <em>every</em> log line written while handling the
 *       request carries it ({@code %X{requestId}} in logback.xml).</li>
 *   <li>Echoes it in the {@code X-Request-Id} response header.</li>
 *   <li>Writes one access-log line with method, path, status and duration.</li>
 * </ul>
 *
 * <p>The MDC is thread-local; {@code MDC.putCloseable} in try-with-resources guarantees it is
 * cleared before the pooled worker thread serves the next request. Work handed to other
 * threads does not inherit it automatically.
 */
public final class RequestContextMiddleware implements Middleware {

    public static final String HEADER = "X-Request-Id";
    public static final String MDC_KEY = "requestId";

    private static final Logger accessLog = LoggerFactory.getLogger("com.petrolpump.access");
    private static final Pattern VALID_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    private final Supplier<String> idGenerator;

    public RequestContextMiddleware() {
        this(() -> UUID.randomUUID().toString());
    }

    /** Visible for tests: inject a predictable id generator. */
    public RequestContextMiddleware(Supplier<String> idGenerator) {
        this.idGenerator = idGenerator;
    }

    @Override
    @SuppressWarnings("try") // the MDC entry is used for its scope only, never referenced
    public ServerResponse handle(ServerRequest request, Next next) throws Exception {
        long startNanos = System.nanoTime();
        String requestId = request.header(HEADER)
                .filter(id -> VALID_ID.matcher(id).matches())
                .orElseGet(idGenerator);
        request.setAttribute(ExceptionMapper.REQUEST_ID, requestId);

        try (MDC.MDCCloseable ignored = MDC.putCloseable(MDC_KEY, requestId)) {
            ServerResponse response = next.proceed(request).withHeader(HEADER, requestId);
            accessLog.info("{} {} -> {} ({} ms)", request.rawMethod(), request.rawPath(), response.status(),
                    (System.nanoTime() - startNanos) / 1_000_000);
            return response;
        }
    }
}
