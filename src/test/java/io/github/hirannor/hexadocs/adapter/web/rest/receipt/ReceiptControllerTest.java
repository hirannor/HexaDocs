package io.github.hirannor.hexadocs.adapter.web.rest.receipt;

import io.github.hirannor.hexadocs.adapter.web.rest.RestExceptionHandlerAccess;
import io.github.hirannor.hexadocs.application.receipt.usecase.ChangeLineItemCategory;
import io.github.hirannor.hexadocs.application.receipt.usecase.ReceiptCorrecting;
import io.github.hirannor.hexadocs.application.receipt.usecase.ReceiptDisplaying;
import io.github.hirannor.hexadocs.application.receipt.usecase.ReceiptDuplicateResolving;
import io.github.hirannor.hexadocs.application.receipt.usecase.ResolveReceiptDuplicate;
import io.github.hirannor.hexadocs.application.receipt.usecase.SubmitReceiptCorrection;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.domain.product.NormalizedProduct;
import io.github.hirannor.hexadocs.domain.product.ProductCategory;
import io.github.hirannor.hexadocs.domain.product.ProductCategoryCode;
import io.github.hirannor.hexadocs.domain.receipt.ContentFingerprint;
import io.github.hirannor.hexadocs.domain.receipt.CreateReceipt;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptDuplicateStatus;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptFilter;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptId;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptLineItem;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptNotFound;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptReviewConflict;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Currency;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The receipt endpoints through Spring MVC's request handling (JSON binding, parameter conversion, error mapping) with
 * the use cases mocked.
 */
class ReceiptControllerTest {

    private static final ProductCategoryCode FOOD = ProductCategoryCode.of("FOOD");

    private ReceiptDisplaying displaying;
    private ReceiptCorrecting correcting;
    private ReceiptDuplicateResolving duplicates;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        displaying = mock(ReceiptDisplaying.class);
        correcting = mock(ReceiptCorrecting.class);
        duplicates = mock(ReceiptDuplicateResolving.class);
        mvc = MockMvcBuilders.standaloneSetup(new ReceiptController(displaying, correcting, duplicates))
                .setControllerAdvice(new RestExceptionHandlerAccess().handler())
                .build();
    }

    @Test
    void listsReceiptsFilteredByKnowledgeBaseAndStatuses() throws Exception {
        final Receipt receipt = receipt();
        when(displaying.displayAll(any())).thenReturn(List.of(receipt));

        mvc.perform(get("/api/receipts").param("knowledgeBaseId", receipt.knowledgeBaseId().asText())
                        .param("validationStatus", "NEEDS_REVIEW").param("duplicateStatus", "SUSPECTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(receipt.id().asText()))
                .andExpect(jsonPath("$[0].merchantName").value("SHOP LTD"))
                .andExpect(jsonPath("$[0].currency").value("EUR"))
                .andExpect(jsonPath("$[0].reviewed").value(false));

        final ArgumentCaptor<ReceiptFilter> filter = ArgumentCaptor.forClass(ReceiptFilter.class);
        verify(displaying).displayAll(filter.capture());
        assertThat(filter.getValue()).isEqualTo(ReceiptFilter.of(receipt.knowledgeBaseId(),
                ReceiptValidationStatus.NEEDS_REVIEW, ReceiptDuplicateStatus.SUSPECTED));
    }

    @Test
    void listsWithoutCriteriaAndRejectsAnUnknownStatus() throws Exception {
        when(displaying.displayAll(any())).thenReturn(List.of());

        mvc.perform(get("/api/receipts")).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        verify(displaying).displayAll(ReceiptFilter.of(null, null, null));

        mvc.perform(get("/api/receipts").param("validationStatus", "BOGUS")).andExpect(status().isBadRequest());
    }

    @Test
    void showsTheReceiptWithNumberedLineItemsAndTheirCategories() throws Exception {
        final Receipt receipt = receipt();
        when(displaying.displayBy(receipt.id())).thenReturn(receipt);

        mvc.perform(get("/api/receipts/{id}", receipt.id().asText()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lineItems[0].lineNumber").value(1))
                .andExpect(jsonPath("$.lineItems[0].description").value("MILK"))
                .andExpect(jsonPath("$.lineItems[0].productName").value("Milk"))
                .andExpect(jsonPath("$.lineItems[0].categoryCode").value("FOOD"))
                .andExpect(jsonPath("$.total").value(2.5))
                .andExpect(jsonPath("$.duplicateStatus").value("PENDING"));
    }

    @Test
    void unknownReceiptIs404AndAMalformedIdIs400() throws Exception {
        final ReceiptId unknown = ReceiptId.generate();
        when(displaying.displayBy(unknown)).thenThrow(new ReceiptNotFound("Receipt not found: " + unknown.asText()));

        mvc.perform(get("/api/receipts/{id}", unknown.asText())).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Receipt not found: " + unknown.asText()));
        mvc.perform(get("/api/receipts/{id}", "not-a-uuid")).andExpect(status().isBadRequest());
    }

    @Test
    void listsTheProductCategories() throws Exception {
        when(displaying.displayCategories()).thenReturn(List.of(ProductCategory.of(FOOD, "Food")));

        mvc.perform(get("/api/receipts/categories")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("FOOD")).andExpect(jsonPath("$[0].name").value("Food"));
    }

    @Test
    void correctsAReceiptFromTheRequestBody() throws Exception {
        final Receipt receipt = receipt();
        when(correcting.correct(any())).thenReturn(receipt);

        mvc.perform(put("/api/receipts/{id}", receipt.id().asText()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"merchantName":"CORNER SHOP","purchaseDate":"2026-12-16","purchaseTime":"09:30",
                                 "currency":"EUR","total":2.50,
                                 "lineItems":[{"description":"MILK","quantity":2,"unitPrice":1.25,"lineTotal":2.50}]}
                                """))
                .andExpect(status().isOk());

        final ArgumentCaptor<SubmitReceiptCorrection> command = ArgumentCaptor.forClass(SubmitReceiptCorrection.class);
        verify(correcting).correct(command.capture());
        assertThat(command.getValue().receiptId()).isEqualTo(receipt.id());
        assertThat(command.getValue().merchantName()).isEqualTo("CORNER SHOP");
        assertThat(command.getValue().purchaseDate()).isEqualTo(LocalDate.of(2026, 12, 16));
        assertThat(command.getValue().currency()).isEqualTo(Currency.getInstance("EUR"));
        assertThat(command.getValue().total()).isEqualByComparingTo("2.50");
        assertThat(command.getValue().lineItems()).singleElement().satisfies(line -> {
            assertThat(line.description()).isEqualTo("MILK");
            assertThat(line.quantity()).isEqualByComparingTo("2");
            assertThat(line.unitPrice()).isEqualByComparingTo("1.25");
            assertThat(line.discount()).isNull();
        });
    }

    @Test
    void aCorrectionWithAnInvalidCurrencyIs400() throws Exception {
        mvc.perform(put("/api/receipts/{id}", ReceiptId.generate().asText()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"EURO\",\"total\":1,\"lineItems\":[]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void changesALineItemsCategory() throws Exception {
        final Receipt receipt = receipt();
        when(correcting.changeCategory(any())).thenReturn(receipt);

        mvc.perform(put("/api/receipts/{id}/line-items/1/category", receipt.id().asText())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"categoryCode\":\"FOOD\"}"))
                .andExpect(status().isOk());

        final ArgumentCaptor<ChangeLineItemCategory> command = ArgumentCaptor.forClass(ChangeLineItemCategory.class);
        verify(correcting).changeCategory(command.capture());
        assertThat(command.getValue().receiptId()).isEqualTo(receipt.id());
        assertThat(command.getValue().lineNumber()).isEqualTo(1);
        assertThat(command.getValue().category()).isEqualTo(FOOD);
        assertThat(command.getValue().productName()).isNull();
    }

    @Test
    void aMalformedCategoryCodeIs400AndAConflictIs409() throws Exception {
        final ReceiptId id = ReceiptId.generate();

        mvc.perform(put("/api/receipts/{id}/line-items/1/category", id.asText())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"categoryCode\":\"food\"}"))
                .andExpect(status().isBadRequest());

        when(correcting.changeCategory(any())).thenThrow(new ReceiptReviewConflict("not normalized"));

        mvc.perform(put("/api/receipts/{id}/line-items/1/category", id.asText())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"categoryCode\":\"FOOD\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value("not normalized"));
    }

    @Test
    void confirmsAndDismissesASuspectedDuplicate() throws Exception {
        final Receipt receipt = receipt();
        when(duplicates.confirmDuplicate(any())).thenReturn(receipt);
        when(duplicates.dismissDuplicate(any())).thenReturn(receipt);

        mvc.perform(post("/api/receipts/{id}/duplicate/confirm", receipt.id().asText())).andExpect(status().isOk());
        mvc.perform(post("/api/receipts/{id}/duplicate/dismiss", receipt.id().asText())).andExpect(status().isOk());

        final ArgumentCaptor<ResolveReceiptDuplicate> confirmed = ArgumentCaptor.forClass(ResolveReceiptDuplicate.class);
        verify(duplicates).confirmDuplicate(confirmed.capture());
        assertThat(confirmed.getValue().receiptId()).isEqualTo(receipt.id());
        verify(duplicates).dismissDuplicate(any());
    }

    @Test
    void resolvingAReceiptThatIsNotASuspectedDuplicateIs409() throws Exception {
        when(duplicates.confirmDuplicate(any())).thenThrow(new ReceiptReviewConflict("not suspected"));

        mvc.perform(post("/api/receipts/{id}/duplicate/confirm", ReceiptId.generate().asText()))
                .andExpect(status().isConflict());
    }

    private static Receipt receipt() {
        final Receipt receipt = Receipt.create(CreateReceipt.issue(DocumentId.generate(), KnowledgeBaseId.generate(),
                ContentFingerprint.of(new byte[]{1}), "SHOP LTD", LocalDate.of(2026, 12, 17), null,
                Currency.getInstance("EUR"), List.of(ReceiptLineItem.of("MILK", new BigDecimal("2"),
                        new BigDecimal("1.25"), null, new BigDecimal("2.50"))), List.of(), List.of(),
                new BigDecimal("2.50")));
        receipt.normalizeProducts(item -> NormalizedProduct.of("Milk", FOOD));

        return receipt;
    }
}
