package io.github.hirannor.hexadocs.domain.receipt;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.domain.product.NormalizedProduct;
import io.github.hirannor.hexadocs.infrastructure.aggregate.AggregateRoot;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.Currency;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * The structured data of a receipt, extracted from one uploaded {@code Document}. Every value is copied from the
 * printed receipt and is {@code null} (or an empty list) when it is not printed. No amount is calculated from the
 * others: totals and sums are SQL's job, and checking them is validation's.
 * <p>
 * A receipt has at least one line item or a printed total; anything less is not a usable receipt.
 * <p>
 * A new receipt is {@link ReceiptValidationStatus#PENDING} until {@link #validate(ReceiptValidator)} records the
 * outcome of the deterministic checks. Validating never changes a printed value, and findings never reject the
 * receipt: they mark it {@link ReceiptValidationStatus#NEEDS_REVIEW}.
 * <p>
 * A new receipt's duplicate status is {@link ReceiptDuplicateStatus#PENDING} until
 * {@link #checkDuplicates(ReceiptDuplicateDetector, Collection)} compares it with the earlier receipts of its
 * knowledge base. A duplicate keeps its data and refers to the receipt it repeats.
 * <p>
 * Line items are normalized all at once: either every line item has a normalized product and category
 * ({@link #normalizeProducts(Function)}) or none has, as for a new receipt or one stored before product
 * normalization existed.
 */
public class Receipt extends AggregateRoot {

    private final ReceiptId id;
    private final DocumentId documentId;
    private final KnowledgeBaseId knowledgeBaseId;
    private final ContentFingerprint contentFingerprint;
    private final String merchantName;
    private final LocalDate purchaseDate;
    private final LocalTime purchaseTime;
    private final Currency currency;
    private List<ReceiptLineItem> lineItems;
    private final List<ReceiptAdjustment> adjustments;
    private final List<ReceiptTax> taxes;
    private final BigDecimal total;
    private ReceiptValidationStatus validationStatus;
    private List<ReceiptValidationFinding> validationFindings;
    private ReceiptDuplicateStatus duplicateStatus;
    private ReceiptId duplicateOf;

    Receipt(final ReceiptId id, final DocumentId documentId, final KnowledgeBaseId knowledgeBaseId,
            final ContentFingerprint contentFingerprint, final String merchantName, final LocalDate purchaseDate,
            final LocalTime purchaseTime, final Currency currency, final List<ReceiptLineItem> lineItems,
            final List<ReceiptAdjustment> adjustments, final List<ReceiptTax> taxes, final BigDecimal total,
            final ReceiptValidationStatus validationStatus,
            final List<ReceiptValidationFinding> validationFindings,
            final ReceiptDuplicateStatus duplicateStatus, final ReceiptId duplicateOf) {
        this.id = Objects.requireNonNull(id);
        this.documentId = Objects.requireNonNull(documentId);
        this.knowledgeBaseId = Objects.requireNonNull(knowledgeBaseId);
        this.contentFingerprint = Objects.requireNonNull(contentFingerprint);
        this.merchantName = merchantName;
        this.purchaseDate = purchaseDate;
        this.purchaseTime = purchaseTime;
        this.currency = currency;
        this.lineItems = List.copyOf(Objects.requireNonNull(lineItems));
        this.adjustments = List.copyOf(Objects.requireNonNull(adjustments));
        this.taxes = List.copyOf(Objects.requireNonNull(taxes));
        this.total = total;
        this.validationStatus = Objects.requireNonNull(validationStatus);
        this.validationFindings = List.copyOf(Objects.requireNonNull(validationFindings));
        this.duplicateStatus = Objects.requireNonNull(duplicateStatus);
        this.duplicateOf = duplicateOf;

        if (this.lineItems.isEmpty() && total == null) {
            throw new IllegalArgumentException("Receipt has neither line items nor a total");
        }

        if (this.lineItems.stream().anyMatch(ReceiptLineItem::normalized)
                && !this.lineItems.stream().allMatch(ReceiptLineItem::normalized)) {
            throw new IllegalArgumentException("Either every line item of a receipt is normalized or none is");
        }

        if ((validationStatus == ReceiptValidationStatus.NEEDS_REVIEW) == this.validationFindings.isEmpty()) {
            throw new IllegalArgumentException(
                    "A receipt has validation findings exactly when it needs review: " + validationStatus);
        }

        requireConsistentDuplication(duplicateStatus, duplicateOf);
    }

    public static ReceiptBuilder empty() {
        return new ReceiptBuilder();
    }

    /**
     * Creates the receipt of a document from its extracted values. It is {@link ReceiptValidationStatus#PENDING}
     * until {@link #validate(ReceiptValidator)} is called, and {@link ReceiptDuplicateStatus#PENDING} until
     * {@link #checkDuplicates(ReceiptDuplicateDetector, Collection)} is called.
     *
     * @throws IllegalArgumentException if the receipt has neither line items nor a total
     */
    public static Receipt create(final CreateReceipt command) {
        return new ReceiptBuilder().id(ReceiptId.generate()).documentId(command.documentId())
                .knowledgeBaseId(command.knowledgeBaseId()).contentFingerprint(command.contentFingerprint())
                .merchantName(command.merchantName())
                .purchaseDate(command.purchaseDate()).purchaseTime(command.purchaseTime())
                .currency(command.currency()).lineItems(command.lineItems()).adjustments(command.adjustments())
                .taxes(command.taxes()).total(command.total()).create();
    }

    /**
     * Checks the printed values with the validator and records its status and findings, replacing any earlier
     * outcome, so it can be called again whenever the values may have changed. No printed value is changed.
     *
     * @param validator the rules and tolerance to check with
     */
    public void validate(final ReceiptValidator validator) {
        final ReceiptValidation outcome = Objects.requireNonNull(validator).validate(this);

        this.validationStatus = outcome.status();
        this.validationFindings = outcome.findings();
    }

    /**
     * Compares the receipt with earlier receipts and records whether it repeats one of them, replacing any earlier
     * outcome. No printed value is changed, and a duplicate is kept.
     *
     * @param detector   the duplicate rules
     * @param candidates the earlier receipts of the knowledge base, earliest stored first
     */
    public void checkDuplicates(final ReceiptDuplicateDetector detector, final Collection<Receipt> candidates) {
        final ReceiptDuplication outcome = Objects.requireNonNull(detector).detect(this, candidates);

        requireConsistentDuplication(outcome.status(), outcome.original());

        this.duplicateStatus = outcome.status();
        this.duplicateOf = outcome.original();
    }

    /**
     * Records the normalized product and category of every line item, replacing any earlier ones. The printed values
     * of the items, the validation outcome and the duplicate status stay as they are.
     *
     * @param productOf gives the normalized product of a line item; it must give one for every item
     * @throws IllegalArgumentException if it gives no product for a line item, in which case nothing is changed
     */
    public void normalizeProducts(final Function<ReceiptLineItem, NormalizedProduct> productOf) {
        Objects.requireNonNull(productOf);

        this.lineItems = lineItems.stream().map(item -> {
            final NormalizedProduct product = productOf.apply(item);

            if (product == null) {
                throw new IllegalArgumentException("No normalized product for receipt line item: "
                        + item.description());
            }

            return item.normalizedTo(product);
        }).toList();
    }

    private void requireConsistentDuplication(final ReceiptDuplicateStatus status, final ReceiptId original) {
        final boolean duplicate = status == ReceiptDuplicateStatus.SUSPECTED
                || status == ReceiptDuplicateStatus.CONFIRMED;

        if (duplicate != (original != null)) {
            throw new IllegalArgumentException(
                    "A receipt refers to an original exactly when it is a duplicate: " + status);
        }

        if (id.equals(original)) {
            throw new IllegalArgumentException("A receipt can't be a duplicate of itself: " + id.asText());
        }
    }

    public ReceiptId id() {
        return id;
    }

    public DocumentId documentId() {
        return documentId;
    }

    public KnowledgeBaseId knowledgeBaseId() {
        return knowledgeBaseId;
    }

    /**
     * The fingerprint of the file the receipt was extracted from.
     */
    public ContentFingerprint contentFingerprint() {
        return contentFingerprint;
    }

    public String merchantName() {
        return merchantName;
    }

    public LocalDate purchaseDate() {
        return purchaseDate;
    }

    public LocalTime purchaseTime() {
        return purchaseTime;
    }

    public Currency currency() {
        return currency;
    }

    public List<ReceiptLineItem> lineItems() {
        return lineItems;
    }

    public List<ReceiptAdjustment> adjustments() {
        return adjustments;
    }

    public List<ReceiptTax> taxes() {
        return taxes;
    }

    public BigDecimal total() {
        return total;
    }

    public ReceiptValidationStatus validationStatus() {
        return validationStatus;
    }

    /**
     * What validation found, in the order of the checks. Empty unless the receipt needs review.
     */
    public List<ReceiptValidationFinding> validationFindings() {
        return validationFindings;
    }

    public ReceiptDuplicateStatus duplicateStatus() {
        return duplicateStatus;
    }

    /**
     * The earlier receipt this one repeats, or {@code null} unless the receipt is a suspected or confirmed duplicate.
     */
    public ReceiptId duplicateOf() {
        return duplicateOf;
    }
}
