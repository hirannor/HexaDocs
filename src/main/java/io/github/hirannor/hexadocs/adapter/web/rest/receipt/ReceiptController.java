package io.github.hirannor.hexadocs.adapter.web.rest.receipt;

import io.github.hirannor.hexadocs.application.receipt.usecase.ChangeLineItemCategory;
import io.github.hirannor.hexadocs.application.receipt.usecase.ReceiptCorrecting;
import io.github.hirannor.hexadocs.application.receipt.usecase.ReceiptDisplaying;
import io.github.hirannor.hexadocs.application.receipt.usecase.ReceiptDuplicateResolving;
import io.github.hirannor.hexadocs.application.receipt.usecase.ResolveReceiptDuplicate;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.domain.product.ProductCategoryCode;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptDuplicateStatus;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptFilter;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptId;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.function.Function;

/**
 * Review of extracted receipts: find the ones that need attention, correct their data and decide suspected
 * duplicates. A review changes only the stored receipt and the reusable product mappings.
 */
@RestController
@RequestMapping("/api/receipts")
class ReceiptController {

    private final ReceiptDisplaying displaying;
    private final ReceiptCorrecting correcting;
    private final ReceiptDuplicateResolving duplicateResolving;
    private final Function<Receipt, ReceiptSummaryResponse> mapToSummary;
    private final Function<Receipt, ReceiptResponse> mapToResponse;

    ReceiptController(final ReceiptDisplaying displaying, final ReceiptCorrecting correcting,
                      final ReceiptDuplicateResolving duplicateResolving) {
        this.displaying = displaying;
        this.correcting = correcting;
        this.duplicateResolving = duplicateResolving;
        this.mapToSummary = new ReceiptToSummaryResponseMapper();
        this.mapToResponse = new ReceiptToResponseMapper();
    }

    @GetMapping
    public ResponseEntity<List<ReceiptSummaryResponse>> displayAll(
            @RequestParam(required = false) final String knowledgeBaseId,
            @RequestParam(required = false) final ReceiptValidationStatus validationStatus,
            @RequestParam(required = false) final ReceiptDuplicateStatus duplicateStatus) {
        final ReceiptFilter filter = ReceiptFilter.of(
                knowledgeBaseId == null || knowledgeBaseId.isBlank() ? null : KnowledgeBaseId.from(knowledgeBaseId),
                validationStatus, duplicateStatus);

        return ResponseEntity.ok(displaying.displayAll(filter).stream().map(mapToSummary).toList());
    }

    @GetMapping("/categories")
    public ResponseEntity<List<ProductCategoryResponse>> displayCategories() {
        return ResponseEntity.ok(displaying.displayCategories().stream()
                .map(category -> new ProductCategoryResponse(category.code().value(), category.name())).toList());
    }

    @GetMapping("/{receiptId}")
    public ResponseEntity<ReceiptResponse> display(@PathVariable final String receiptId) {
        return ResponseEntity.ok(mapToResponse.apply(displaying.displayBy(ReceiptId.from(receiptId))));
    }

    @PutMapping("/{receiptId}")
    public ResponseEntity<ReceiptResponse> correct(@PathVariable final String receiptId,
                                                   @RequestBody final CorrectReceiptRequest request) {
        final Receipt corrected = correcting.correct(
                new CorrectReceiptRequestToCommandMapper(ReceiptId.from(receiptId)).apply(request));

        return ResponseEntity.ok(mapToResponse.apply(corrected));
    }

    @PutMapping("/{receiptId}/line-items/{lineNumber}/category")
    public ResponseEntity<ReceiptResponse> changeCategory(@PathVariable final String receiptId,
                                                          @PathVariable final int lineNumber,
                                                          @RequestBody final ChangeLineItemCategoryRequest request) {
        final Receipt changed = correcting.changeCategory(ChangeLineItemCategory.issue(ReceiptId.from(receiptId),
                lineNumber, ProductCategoryCode.of(request.getCategoryCode()), request.getProductName()));

        return ResponseEntity.ok(mapToResponse.apply(changed));
    }

    @PostMapping("/{receiptId}/duplicate/confirm")
    public ResponseEntity<ReceiptResponse> confirmDuplicate(@PathVariable final String receiptId) {
        return ResponseEntity.ok(mapToResponse.apply(
                duplicateResolving.confirmDuplicate(ResolveReceiptDuplicate.issue(ReceiptId.from(receiptId)))));
    }

    @PostMapping("/{receiptId}/duplicate/dismiss")
    public ResponseEntity<ReceiptResponse> dismissDuplicate(@PathVariable final String receiptId) {
        return ResponseEntity.ok(mapToResponse.apply(
                duplicateResolving.dismissDuplicate(ResolveReceiptDuplicate.issue(ReceiptId.from(receiptId)))));
    }
}
