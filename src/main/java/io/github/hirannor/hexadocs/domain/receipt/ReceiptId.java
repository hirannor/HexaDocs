package io.github.hirannor.hexadocs.domain.receipt;

import java.util.UUID;

public record ReceiptId(UUID uniqueComponent) {
    public ReceiptId {
        if (uniqueComponent == null) throw new IllegalArgumentException("ReceiptId can't be null");
    }

    public static ReceiptId from(final String source) {
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("ReceiptId can't be null or empty");
        }

        return new ReceiptId(UUID.fromString(source));
    }

    public static ReceiptId generate() {
        return new ReceiptId(UUID.randomUUID());
    }

    public String asText() {
        return this.uniqueComponent.toString();
    }
}
