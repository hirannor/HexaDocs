package io.github.hirannor.hexadocs.domain.receipt;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.infrastructure.aggregate.Command;
import io.github.hirannor.hexadocs.infrastructure.aggregate.CommandId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Currency;
import java.util.List;

public record CreateReceipt(CommandId id, DocumentId documentId, KnowledgeBaseId knowledgeBaseId,
                            ContentFingerprint contentFingerprint, String merchantName, LocalDate purchaseDate,
                            LocalTime purchaseTime, Currency currency, List<ReceiptLineItem> lineItems,
                            List<ReceiptAdjustment> adjustments, List<ReceiptTax> taxes,
                            BigDecimal total) implements Command {

    public static CreateReceipt issue(final DocumentId documentId, final KnowledgeBaseId knowledgeBaseId,
                                      final ContentFingerprint contentFingerprint, final String merchantName,
                                      final LocalDate purchaseDate, final LocalTime purchaseTime,
                                      final Currency currency, final List<ReceiptLineItem> lineItems,
                                      final List<ReceiptAdjustment> adjustments, final List<ReceiptTax> taxes,
                                      final BigDecimal total) {
        return new CreateReceipt(CommandId.generate(), documentId, knowledgeBaseId, contentFingerprint,
                merchantName, purchaseDate, purchaseTime, currency, lineItems, adjustments, taxes, total);
    }
}
