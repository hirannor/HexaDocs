package io.github.hirannor.hexadocs.application.receipt.usecase;

import io.github.hirannor.hexadocs.domain.receipt.ReceiptId;
import io.github.hirannor.hexadocs.infrastructure.aggregate.Command;
import io.github.hirannor.hexadocs.infrastructure.aggregate.CommandId;

import java.util.Objects;

public record ResolveReceiptDuplicate(CommandId id, ReceiptId receiptId) implements Command {

    public ResolveReceiptDuplicate {
        Objects.requireNonNull(receiptId);
    }

    public static ResolveReceiptDuplicate issue(final ReceiptId receiptId) {
        return new ResolveReceiptDuplicate(CommandId.generate(), receiptId);
    }
}
