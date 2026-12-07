package com.petrolpump.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamWriteFeature;
import com.fasterxml.jackson.core.exc.StreamReadException;
import com.fasterxml.jackson.databind.DatabindException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import com.fasterxml.jackson.databind.exc.ValueInstantiationException;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * The application's single gateway to Jackson: every JSON read and write goes through here.
 *
 * <p>Named {@code JsonCodec}, not {@code JsonMapper}, to avoid clashing with
 * {@code com.fasterxml.jackson.databind.json.JsonMapper} used below.
 *
 * <h2>Configuration (see {@link #defaultMapper()})</h2>
 * <ul>
 *   <li><b>java.time as ISO-8601 strings</b> ({@code "2026-11-16"}, {@code "2026-11-16T10:00:00+05:30"})
 *       instead of numeric timestamps; offsets are preserved on input.</li>
 *   <li><b>Strict input</b>: unknown fields, {@code null} for primitives, trailing content after
 *       the JSON value and fractional numbers for integer fields are all errors. A typo such as
 *       {@code "pricePerLiter"} must fail loudly instead of being silently ignored.</li>
 *   <li><b>Exact decimals</b>: {@code BigDecimal} fields keep scale ({@code 105.50} stays
 *       {@code 105.50}); untyped decimals are read as {@code BigDecimal}, never {@code double};
 *       output is plain notation ({@code 1000}, not {@code 1E+3}).</li>
 * </ul>
 *
 * <p>{@code ObjectMapper} is thread-safe once configured and expensive to create, so one
 * instance is built at startup and shared by all request threads.
 */
public final class JsonCodec {

    private static final JsonCodec DEFAULT = new JsonCodec(defaultMapper());

    private final ObjectMapper mapper;

    JsonCodec(ObjectMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper, "mapper");
    }

    /** The shared, preconfigured instance. */
    public static JsonCodec defaultCodec() {
        return DEFAULT;
    }

    static ObjectMapper defaultMapper() {
        return JsonMapper.builder()
                .addModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .disable(DeserializationFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                .enable(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN)
                .build();
    }

    /**
     * Parses JSON into {@code type} (typically a request record).
     *
     * @return the value, or {@code null} if the document is the JSON literal {@code null}
     * @throws JsonCodecException with a client-safe message on malformed or mismatched JSON
     */
    public <T> T read(byte[] json, Class<T> type) {
        try {
            return mapper.readValue(json, type);
        } catch (UnrecognizedPropertyException e) {
            throw new JsonCodecException("Unknown field '" + pathOr(e, e.getPropertyName()) + "'", e);
        } catch (InvalidFormatException e) {
            throw new JsonCodecException(invalidValueMessage(e), e);
        } catch (MismatchedInputException e) {
            throw new JsonCodecException(e.getPath().isEmpty()
                    ? "JSON does not have the expected structure"
                    : invalidValueMessage(e), e);
        } catch (ValueInstantiationException e) {
            throw new JsonCodecException(invalidValueMessage(e), e);
        } catch (DatabindException e) {
            throw new JsonCodecException("JSON could not be mapped to the expected structure", e);
        } catch (StreamReadException e) {
            throw new JsonCodecException("Malformed JSON", e);
        } catch (IOException e) {
            throw new JsonCodecException("Unreadable JSON", e);
        }
    }

    public <T> T read(String json, Class<T> type) {
        return read(json.getBytes(StandardCharsets.UTF_8), type);
    }

    /**
     * Serializes a value to UTF-8 JSON bytes.
     *
     * @throws JsonCodecException if the value cannot be serialized (a programming error)
     */
    public byte[] writeBytes(Object value) {
        try {
            return mapper.writeValueAsBytes(value);
        } catch (JsonProcessingException e) {
            throw new JsonCodecException("Could not serialize " + (value == null ? "null" : value.getClass().getSimpleName()), e);
        }
    }

    public String writeString(Object value) {
        return new String(writeBytes(value), StandardCharsets.UTF_8);
    }

    private static String invalidValueMessage(JsonMappingException e) {
        String path = path(e);
        return path.isEmpty() ? "JSON contains an invalid value" : "Invalid value for field '" + path + "'";
    }

    private static String pathOr(JsonMappingException e, String fallback) {
        String path = path(e);
        return path.isEmpty() ? fallback : path;
    }

    /** Builds {@code items[0].quantity} from Jackson's reference chain. */
    static String path(JsonMappingException e) {
        StringBuilder path = new StringBuilder();
        for (JsonMappingException.Reference reference : e.getPath()) {
            if (reference.getFieldName() != null) {
                if (!path.isEmpty()) {
                    path.append('.');
                }
                path.append(reference.getFieldName());
            } else if (reference.getIndex() >= 0) {
                path.append('[').append(reference.getIndex()).append(']');
            }
        }
        return path.toString();
    }
}
