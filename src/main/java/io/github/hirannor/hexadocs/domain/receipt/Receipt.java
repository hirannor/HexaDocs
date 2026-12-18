package io.github.hirannor.hexadocs.domain.receipt;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.domain.product.NormalizedProduct;
import io.github.hirannor.hexadocs.domain.product.ProductMappingKey;
import io.github.hirannor.hexadocs.infrastructure.aggregate.AggregateRoot;

import java.math.BigDecimal;
import java.time.Instant;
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
 * <p>
 * A person can review a receipt. {@link #correct(CorrectReceipt, ReceiptValidator, Instant)},
 * {@link #changeProduct(int, NormalizedProduct, Instant)}, {@link #confirmDuplicate(Instant)} and
 * {@link #dismissDuplicate(Instant)} each record the receipt as reviewed ({@link #reviewedAt()}). A review changes
 * only what it names: a correction re-validates but does not repeat the duplicate check.
 */
public class Receipt extends AggregateRoot {

    private final ReceiptId id;
    private final DocumentId documentId;
    private final KnowledgeBaseId knowledgeBaseId;
    private final ContentFingerprint contentFingerprint;
    private String merchantName;
    private LocalDate purchaseDate;
    private LocalTime purchaseTime;
    private Currency currency;
    private List<ReceiptLineItem> lineItems;
    private final List<ReceiptAdjustment> adjustments;
    private final List<ReceiptTax> taxes;
    private BigDecimal total;
    private ReceiptValidationStatus validationStatus;
    private List<ReceiptValidationFinding> validationFindings;
    private ReceiptDuplicateStatus duplicateStatus;
    private ReceiptId duplicateOf;
    private Instant reviewedAt;

    Receipt(final ReceiptId id, final DocumentId documentId, final KnowledgeBaseId knowledgeBaseId,
            final ContentFingerprint contentFingerprint, final String merchantName, final LocalDate purchaseDate,
            final LocalTime purchaseTime, final Currency currency, final List<ReceiptLineItem> lineItems,
            final List<ReceiptAdjustment> adjustments, final List<ReceiptTax> taxes, final BigDecimal total,
            final ReceiptValidationStatus validationStatus,
            final List<ReceiptValidationFinding> validationFindings,
            final ReceiptDuplicateStatus duplicateStatus, final ReceiptId duplicateOf, final Instant reviewedAt) {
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
        this.reviewedAt = reviewedAt;

        requireUsableContent(this.lineItems, total);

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

    /**
     * Replaces the printed header values and the line items with a person's corrected ones, validates the result
     * again with the validator, replacing the earlier outcome, and records the receipt as reviewed. The adjustments,
     * taxes, duplicate status and file fingerprint stay as they are.
     *
     * @param correction the corrected values; a receipt whose line items are normalized needs normalized ones
     * @param validator  the rules and tolerance to check with
     * @param reviewedAt when the review happened
     * @throws IllegalArgumentException if the corrected receipt has neither line items nor a total, or only some of
     *                                  its line items are normalized, or a normalized receipt gets line items that
     *                                  are not, in which case nothing is changed
     */
    public void correct(final CorrectReceipt correction, final ReceiptValidator validator, final Instant reviewedAt) {
        Objects.requireNonNull(correction);
        Objects.requireNonNull(validator);
        Objects.requireNonNull(reviewedAt);

        final List<ReceiptLineItem> corrected = List.copyOf(correction.lineItems());

        requireUsableContent(corrected, correction.total());

        if (!lineItems.isEmpty() && lineItems.stream().allMatch(ReceiptLineItem::normalized)
                && !corrected.stream().allMatch(ReceiptLineItem::normalized)) {
            throw new IllegalArgumentException("A normalized receipt needs normalized line items");
        }

        final Receipt corrections = Receipt.empty().id(id).documentId(documentId).knowledgeBaseId(knowledgeBaseId)
                .contentFingerprint(contentFingerprint).merchantName(correction.merchantName())
                .purchaseDate(correction.purchaseDate()).purchaseTime(correction.purchaseTime())
                .currency(correction.currency()).lineItems(corrected).adjustments(adjustments).taxes(taxes)
                .total(correction.total()).create();
        final ReceiptValidation outcome = validator.validate(corrections);

        this.merchantName = correction.merchantName();
        this.purchaseDate = correction.purchaseDate();
        this.purchaseTime = correction.purchaseTime();
        this.currency = correction.currency();
        this.total = correction.total();
        this.lineItems = corrected;
        this.validationStatus = outcome.status();
        this.validationFindings = outcome.findings();
        this.reviewedAt = reviewedAt;
    }

    /**
     * Files the line item, and every line item of the receipt with the same printed name (compared by its
     * {@link ProductMappingKey} at the receipt's merchant), under another product and category, and records the
     * receipt as reviewed. Printed values, validation and duplicate status stay as they are.
     *
     * @param lineNumber the 1-based number of the line item
     * @param product    the product and category to file it under
     * @param reviewedAt when the review happened
     * @throws IllegalArgumentException if the receipt has no such line item
     * @throws ReceiptReviewConflict    if the receipt's line items are not normalized
     */
    public void changeProduct(final int lineNumber, final NormalizedProduct product, final Instant reviewedAt) {
        Objects.requireNonNull(product);
        Objects.requireNonNull(reviewedAt);

        if (lineNumber < 1 || lineNumber > lineItems.size()) {
            throw new IllegalArgumentException("Receipt has no line " + lineNumber);
        }

        if (!lineItems.stream().allMatch(ReceiptLineItem::normalized)) {
            throw new ReceiptReviewConflict("The line items of receipt " + id.asText() + " are not normalized");
        }

        final ProductMappingKey key = keyOf(lineItems.get(lineNumber - 1));

        this.lineItems = lineItems.stream()
                .map(item -> keyOf(item).equals(key) ? item.normalizedTo(product) : item)
                .toList();
        this.reviewedAt = reviewedAt;
    }

    /**
     * Records that the suspected duplicate is one: the same purchase as the receipt it refers to. It stays
     * connected to that original, and analytics must not count it.
     *
     * @param reviewedAt when the review happened
     * @throws ReceiptReviewConflict if the receipt is not a suspected duplicate
     */
    public void confirmDuplicate(final Instant reviewedAt) {
        requireSuspectedDuplicate();
        Objects.requireNonNull(reviewedAt);

        this.duplicateStatus = ReceiptDuplicateStatus.CONFIRMED;
        this.reviewedAt = reviewedAt;
    }

    /**
     * Records that the suspected duplicate is a genuine purchase of its own: it is
     * {@link ReceiptDuplicateStatus#UNIQUE} and no longer refers to the receipt it was suspected of repeating.
     *
     * @param reviewedAt when the review happened
     * @throws ReceiptReviewConflict if the receipt is not a suspected duplicate
     */
    public void dismissDuplicate(final Instant reviewedAt) {
        requireSuspectedDuplicate();
        Objects.requireNonNull(reviewedAt);

        this.duplicateStatus = ReceiptDuplicateStatus.UNIQUE;
        this.duplicateOf = null;
        this.reviewedAt = reviewedAt;
    }

    private void requireSuspectedDuplicate() {
        if (duplicateStatus != ReceiptDuplicateStatus.SUSPECTED) {
            throw new ReceiptReviewConflict("Receipt " + id.asText() + " is not a suspected duplicate: "
                    + duplicateStatus);
        }
    }

    private ProductMappingKey keyOf(final ReceiptLineItem item) {
        return ProductMappingKey.of(item.description(), merchantName);
    }

    private static void requireUsableContent(final List<ReceiptLineItem> lineItems, final BigDecimal total) {
        if (lineItems.isEmpty() && total == null) {
            throw new IllegalArgumentException("Receipt has neither line items nor a total");
        }

        if (lineItems.stream().anyMatch(ReceiptLineItem::normalized)
                && !lineItems.stream().allMatch(ReceiptLineItem::normalized)) {
            throw new IllegalArgumentException("Either every line item of a receipt is normalized or none is");
        }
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

    /**
     * When a person last reviewed the receipt, or {@code null} if nobody has.
     */
    public Instant reviewedAt() {
        return reviewedAt;
    }

    public boolean reviewed() {
        return reviewedAt != null;
    }
}
