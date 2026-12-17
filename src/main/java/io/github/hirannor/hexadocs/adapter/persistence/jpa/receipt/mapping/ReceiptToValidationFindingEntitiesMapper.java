package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptValidationCodeEntity;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptValidationFindingEntity;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationCode;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationFinding;

import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;

/**
 * Maps a receipt's validation findings to rows numbered from 1 in the order of the checks.
 */
public class ReceiptToValidationFindingEntitiesMapper
        implements Function<Receipt, List<ReceiptValidationFindingEntity>> {

    private final Function<ReceiptValidationCode, ReceiptValidationCodeEntity> mapCode;

    public ReceiptToValidationFindingEntitiesMapper() {
        this.mapCode = new ReceiptValidationCodeToEntityMapper();
    }

    @Override
    public List<ReceiptValidationFindingEntity> apply(final Receipt receipt) {
        if (receipt == null) return List.of();

        final List<ReceiptValidationFinding> findings = receipt.validationFindings();

        return IntStream.range(0, findings.size()).mapToObj(index -> {
            final ReceiptValidationFinding finding = findings.get(index);
            final ReceiptValidationFindingEntity entity = new ReceiptValidationFindingEntity();

            entity.setReceiptId(receipt.id().asText());
            entity.setFindingNumber(index + 1);
            entity.setCode(mapCode.apply(finding.code()));
            entity.setLineNumber(finding.lineNumber());
            entity.setMessage(finding.message());

            return entity;
        }).toList();
    }
}
