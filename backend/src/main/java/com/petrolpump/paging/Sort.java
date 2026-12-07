package com.petrolpump.paging;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Ordered list of sort orders, e.g. {@code saleTime desc, id asc}.
 *
 * @param orders applied in sequence: later orders break ties of earlier ones
 */
public record Sort(List<Order> orders) {

    private static final Sort UNSORTED = new Sort(List.of());

    public enum Direction {
        ASC,
        DESC;

        /** Case-insensitive: {@code asc}, {@code ASC}, {@code Desc}. */
        public static Direction parse(String value) {
            return switch (value.strip().toLowerCase(Locale.ROOT)) {
                case "asc" -> ASC;
                case "desc" -> DESC;
                default -> throw new IllegalArgumentException("Sort direction must be 'asc' or 'desc' but was '" + value + "'");
            };
        }
    }

    /** One property and its direction. */
    public record Order(String property, Direction direction) {
        public Order {
            Objects.requireNonNull(property, "property");
            Objects.requireNonNull(direction, "direction");
            if (property.isBlank()) {
                throw new IllegalArgumentException("Sort property must not be blank");
            }
        }

        public static Order asc(String property) {
            return new Order(property, Direction.ASC);
        }

        public static Order desc(String property) {
            return new Order(property, Direction.DESC);
        }

        /** API form, e.g. {@code saleTime,desc}. */
        @Override
        public String toString() {
            return property + "," + direction.name().toLowerCase(Locale.ROOT);
        }
    }

    public Sort {
        orders = List.copyOf(orders);
        Set<String> seen = new HashSet<>();
        for (Order order : orders) {
            if (!seen.add(order.property())) {
                throw new IllegalArgumentException("Property '" + order.property() + "' appears more than once in sort");
            }
        }
    }

    public static Sort unsorted() {
        return UNSORTED;
    }

    public static Sort by(Order... orders) {
        return new Sort(List.of(orders));
    }

    public boolean isUnsorted() {
        return orders.isEmpty();
    }

    /** API form for echoing back to clients, e.g. {@code ["saleTime,desc", "id,asc"]}. */
    public List<String> toStrings() {
        return orders.stream().map(Order::toString).collect(Collectors.toUnmodifiableList());
    }
}
