package com.petrolpump.server;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A compiled route path such as {@code /api/v1/fuel-tanks/{id}/stock-movements}.
 *
 * <p>Segments are either literals ({@code fuel-tanks}) or variables ({@code {id}}). A
 * variable matches exactly one non-empty segment. Templates are validated when compiled,
 * so a typo fails at startup rather than silently never matching.
 *
 * <p><b>Specificity</b> ({@link #compareTo}): templates are compared segment by segment;
 * at the first difference a literal beats a variable. So {@code /fuel-tanks/low-stock}
 * is tried before {@code /fuel-tanks/{id}}, whichever was registered first.
 */
public final class PathTemplate implements Comparable<PathTemplate> {

    /** A template segment: the sealed hierarchy lets switches be checked for exhaustiveness. */
    private sealed interface Segment permits Literal, Variable {
    }

    private record Literal(String value) implements Segment {
    }

    private record Variable(String name) implements Segment {
    }

    private static final Pattern VARIABLE = Pattern.compile("\\{([a-zA-Z][a-zA-Z0-9]*)}");
    /** RFC 3986 "unreserved" characters only - no encoding needed in templates. */
    private static final Pattern LITERAL = Pattern.compile("[a-zA-Z0-9._~-]+");

    private final String template;
    private final List<Segment> segments;

    private PathTemplate(String template, List<Segment> segments) {
        this.template = template;
        this.segments = segments;
    }

    /**
     * Compiles a template.
     *
     * @throws IllegalArgumentException if the template is malformed (a programming error)
     */
    public static PathTemplate of(String template) {
        Objects.requireNonNull(template, "template");
        if (!template.startsWith("/")) {
            throw new IllegalArgumentException("Route template must start with '/': " + template);
        }
        if (template.length() > 1 && template.endsWith("/")) {
            throw new IllegalArgumentException("Route template must not end with '/': " + template);
        }
        List<Segment> segments = new ArrayList<>();
        Set<String> variableNames = new HashSet<>();
        if (!template.equals("/")) {
            for (String part : template.substring(1).split("/", -1)) {
                segments.add(parseSegment(template, part, variableNames));
            }
        }
        return new PathTemplate(template, List.copyOf(segments));
    }

    private static Segment parseSegment(String template, String part, Set<String> variableNames) {
        var variable = VARIABLE.matcher(part);
        if (variable.matches()) {
            String name = variable.group(1);
            if (!variableNames.add(name)) {
                throw new IllegalArgumentException("Duplicate path variable '" + name + "' in " + template);
            }
            return new Variable(name);
        }
        if (!LITERAL.matcher(part).matches()) {
            throw new IllegalArgumentException("Invalid segment '" + part + "' in route template " + template);
        }
        return new Literal(part);
    }

    /**
     * Matches decoded request segments against this template.
     *
     * @return path variables by name, or empty if the path does not match
     */
    public Optional<Map<String, String>> match(List<String> requestSegments) {
        if (requestSegments.size() != segments.size()) {
            return Optional.empty();
        }
        Map<String, String> variables = new HashMap<>();
        for (int i = 0; i < segments.size(); i++) {
            String actual = requestSegments.get(i);
            // Pattern matching for switch with record deconstruction (Java 21). The switch is
            // exhaustive because Segment is sealed: adding a new segment kind without
            // handling it here becomes a compile error.
            switch (segments.get(i)) {
                case Literal(String value) -> {
                    if (!value.equals(actual)) {
                        return Optional.empty();
                    }
                }
                case Variable(String name) -> {
                    if (actual.isEmpty()) {
                        return Optional.empty();
                    }
                    variables.put(name, actual);
                }
            }
        }
        return Optional.of(Map.copyOf(variables));
    }

    public int segmentCount() {
        return segments.size();
    }

    /**
     * Template with variable names erased, e.g. {@code /fuel-tanks/{}}. Two templates with the
     * same shape match exactly the same paths, so registering both for one method is a conflict.
     */
    public String shape() {
        StringBuilder shape = new StringBuilder();
        for (Segment segment : segments) {
            shape.append('/').append(switch (segment) {
                case Literal(String value) -> value;
                case Variable(String name) -> "{}";
            });
        }
        return shape.isEmpty() ? "/" : shape.toString();
    }

    /**
     * Ordering by specificity; see the class comment. Returns 0 exactly when both templates
     * have the same {@link #shape()}. Note: this is <em>not</em> consistent with
     * {@link #equals} ({@code /a/{id}} and {@code /a/{name}} compare as 0 but are not equal),
     * so don't use PathTemplate as a key in a {@code TreeSet}/{@code TreeMap}.
     */
    @Override
    public int compareTo(PathTemplate other) {
        int common = Math.min(segments.size(), other.segments.size());
        for (int i = 0; i < common; i++) {
            int result = compareSegments(segments.get(i), other.segments.get(i));
            if (result != 0) {
                return result;
            }
        }
        return Integer.compare(segments.size(), other.segments.size());
    }

    private static int compareSegments(Segment a, Segment b) {
        if (a instanceof Literal(String left) && b instanceof Literal(String right)) {
            return left.compareTo(right);
        }
        if (a instanceof Literal) {
            return b instanceof Literal ? 0 : -1;   // literal before variable
        }
        return b instanceof Literal ? 1 : 0;        // two variables: equally specific
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof PathTemplate other && template.equals(other.template);
    }

    @Override
    public int hashCode() {
        return template.hashCode();
    }

    @Override
    public String toString() {
        return template;
    }
}
