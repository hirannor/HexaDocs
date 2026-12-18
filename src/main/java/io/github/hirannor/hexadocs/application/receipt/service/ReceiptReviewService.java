package io.github.hirannor.hexadocs.application.receipt.service;

import io.github.hirannor.hexadocs.application.receipt.usecase.ChangeLineItemCategory;
import io.github.hirannor.hexadocs.application.receipt.usecase.ReceiptCorrecting;
import io.github.hirannor.hexadocs.application.receipt.usecase.ReceiptDisplaying;
import io.github.hirannor.hexadocs.application.receipt.usecase.ReceiptDuplicateResolving;
import io.github.hirannor.hexadocs.application.receipt.usecase.ResolveReceiptDuplicate;
import io.github.hirannor.hexadocs.application.receipt.usecase.SubmitReceiptCorrection;
import io.github.hirannor.hexadocs.application.receipt.usecase.SubmitReceiptCorrection.CorrectedLineItem;
import io.github.hirannor.hexadocs.domain.product.CreateProductMapping;
import io.github.hirannor.hexadocs.domain.product.NormalizedProduct;
import io.github.hirannor.hexadocs.domain.product.ProductCategory;
import io.github.hirannor.hexadocs.domain.product.ProductCategoryCode;
import io.github.hirannor.hexadocs.domain.product.ProductCategoryRepository;
import io.github.hirannor.hexadocs.domain.product.ProductMapping;
import io.github.hirannor.hexadocs.domain.product.ProductMappingKey;
import io.github.hirannor.hexadocs.domain.product.ProductMappingRepository;
import io.github.hirannor.hexadocs.domain.receipt.CorrectReceipt;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptFilter;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptId;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptLineItem;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptNotFound;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptRepository;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptReviewConflict;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;


/**
 * The manual review of stored receipts: looking at them, correcting their data, changing the category of a line item
 * and deciding suspected duplicates. Every change loads the receipt with its row lock and stores it in one short
 * transaction ({@code REQUIRES_NEW}), and records the receipt as reviewed. No model is called and no event is published:
 * a review changes the stored receipt only, not the ingestion pipeline, the document or the chat index.
 * <p>
 * A correction re-validates the receipt with the domain's {@link ReceiptValidator}. It doesn't repeat the duplicate
 * check, so a correction can't turn a receipt into a duplicate or clear one; a person decides that through
 * {@link #confirmDuplicate(ResolveReceiptDuplicate)} and {@link #dismissDuplicate(ResolveReceiptDuplicate)}.
 * <p>
 * A category change is also stored as the reusable mapping of the line's printed name, at the receipt's merchant or,
 * without a merchant, for any merchant, so {@link ReceiptProductResolver} gives the same product to the next matching
 * line item, and the mapping and the receipt commit or roll back together.
 */
@Service
@Transactional(propagation = Propagation.REQUIRES_NEW)
class ReceiptReviewService implements ReceiptDisplaying, ReceiptCorrecting, ReceiptDuplicateResolving {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReceiptReviewService.class);

    private final ReceiptRepository receipts;
    private final ProductMappingRepository mappings;
    private final ProductCategoryRepository categories;
    private final ReceiptProductResolver productResolver;
    private final ReceiptValidator validator;

    ReceiptReviewService(final ReceiptRepository receipts, final ProductMappingRepository mappings,
                         final ProductCategoryRepository categories, final ReceiptProductResolver productResolver,
                         final ReceiptValidator validator) {
        this.receipts = receipts;
        this.mappings = mappings;
        this.categories = categories;
        this.productResolver = productResolver;
        this.validator = validator;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Receipt> displayAll(final ReceiptFilter filter) {
        return receipts.findAll(filter);
    }

    @Override
    @Transactional(readOnly = true)
    public Receipt displayBy(final ReceiptId receiptId) {
        return receipts.findById(receiptId).orElseThrow(() -> notFound(receiptId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductCategory> displayCategories() {
        return categories.findAll();
    }

    @Override
    public Receipt correct(final SubmitReceiptCorrection command) {
        final Receipt receipt = receipts.findByIdForUpdate(command.receiptId())
                .orElseThrow(() -> notFound(command.receiptId()));

        receipt.correct(CorrectReceipt.issue(command.merchantName(), command.purchaseDate(), command.purchaseTime(),
                command.currency(), correctedLineItems(receipt, command), command.total()), validator, Instant.now());

        receipts.update(receipt);

        LOGGER.info("Receipt corrected | receiptId={} | lineItems={} | validationStatus={} | findings={}",
                receipt.id().asText(), receipt.lineItems().size(), receipt.validationStatus(),
                receipt.validationFindings().size());

        return receipt;
    }

    @Override
    public Receipt changeCategory(final ChangeLineItemCategory command) {
        final Receipt receipt = receipts.findByIdForUpdate(command.receiptId())
                .orElseThrow(() -> notFound(command.receiptId()));

        requireKnownCategory(command.category());

        if (command.lineNumber() < 1 || command.lineNumber() > receipt.lineItems().size()) {
            throw new IllegalArgumentException("Receipt has no line " + command.lineNumber());
        }

        final ReceiptLineItem item = receipt.lineItems().get(command.lineNumber() - 1);

        if (!item.normalized()) {
            throw new ReceiptReviewConflict("The line items of receipt " + receipt.id().asText()
                    + " are not normalized");
        }

        final NormalizedProduct product = NormalizedProduct.of(
                command.productName() == null || command.productName().isBlank()
                        ? item.product().name() : command.productName(),
                command.category());

        receipt.changeProduct(command.lineNumber(), product, Instant.now());

        mappings.saveOrReplace(ProductMapping.create(CreateProductMapping.issue(
                ProductMappingKey.of(item.description(), receipt.merchantName()), product)));
        receipts.update(receipt);

        LOGGER.info("Receipt line category changed | receiptId={} | lineNumber={} | product={} | category={}",
                receipt.id().asText(), command.lineNumber(), product.name(), product.category().value());

        return receipt;
    }

    @Override
    public Receipt confirmDuplicate(final ResolveReceiptDuplicate command) {
        final Receipt receipt = receipts.findByIdForUpdate(command.receiptId())
                .orElseThrow(() -> notFound(command.receiptId()));

        receipt.confirmDuplicate(Instant.now());
        receipts.update(receipt);

        LOGGER.info("Receipt duplicate confirmed | receiptId={} | duplicateOf={}", receipt.id().asText(),
                receipt.duplicateOf().asText());

        return receipt;
    }

    @Override
    public Receipt dismissDuplicate(final ResolveReceiptDuplicate command) {
        final Receipt receipt = receipts.findByIdForUpdate(command.receiptId())
                .orElseThrow(() -> notFound(command.receiptId()));

        receipt.dismissDuplicate(Instant.now());
        receipts.update(receipt);

        LOGGER.info("Receipt duplicate dismissed | receiptId={}", receipt.id().asText());

        return receipt;
    }

    /**
     * The corrected line items with their products. A receipt whose line items are not normalized (stored before
     * product normalization existed) keeps them that way. Otherwise a line takes the product of the earlier line with
     * the same printed description, else the stored mapping's product, else its description under {@code OTHER}.
     */
    private List<ReceiptLineItem> correctedLineItems(final Receipt receipt, final SubmitReceiptCorrection command) {
        final List<ReceiptLineItem> printed = command.lineItems().stream()
                .map(line -> ReceiptLineItem.of(line.description(), line.quantity(), line.unitPrice(),
                        line.discount(), line.lineTotal()))
                .toList();

        final boolean normalized = receipt.lineItems().isEmpty()
                || receipt.lineItems().stream().allMatch(ReceiptLineItem::normalized);

        if (!normalized) {
            return printed;
        }

        final Map<String, NormalizedProduct> known = new HashMap<>();
        receipt.lineItems().forEach(item -> known.putIfAbsent(item.description(), item.product()));

        final List<String> unknownNames = command.lineItems().stream().map(CorrectedLineItem::description)
                .filter(description -> !known.containsKey(description)).distinct().toList();

        final Map<String, NormalizedProduct> stored = productResolver.findStored(command.merchantName(), unknownNames);

        return printed.stream().map(item -> item.normalizedTo(
                known.containsKey(item.description()) ? known.get(item.description())
                        : stored.getOrDefault(item.description(),
                        NormalizedProduct.of(item.description(), ProductCategoryCode.OTHER)))).toList();
    }

    private void requireKnownCategory(final ProductCategoryCode category) {
        if (categories.findAll().stream().noneMatch(known -> known.code().equals(category))) {
            throw new IllegalArgumentException("Unknown product category: " + category.value());
        }
    }

    private static ReceiptNotFound notFound(final ReceiptId receiptId) {
        return new ReceiptNotFound("Receipt not found: " + Objects.requireNonNull(receiptId).asText());
    }
}
