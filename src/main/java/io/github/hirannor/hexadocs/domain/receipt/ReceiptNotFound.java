package io.github.hirannor.hexadocs.domain.receipt;

public class ReceiptNotFound extends RuntimeException {
    public ReceiptNotFound(final String message) {
        super(message);
    }
}
