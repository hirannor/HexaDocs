package io.github.hirannor.hexadocs.adapter.ai.receipt;

import java.util.List;

/**
 * The JSON structure the chat model returns for product normalization. Its JSON schema is generated from this record
 * and sent with the prompt. Every value stays text or a plain number here and is checked strictly by
 * {@link SpringAiProductNormalizer}.
 */
record ProductNormalizationOutput(List<Product> products) {

    /**
     * @param index       the 1-based number of the printed name in the prompt
     * @param printedName the printed name, copied from the prompt
     * @param productName the normalized product name
     * @param category    the chosen category code
     */
    record Product(Integer index, String printedName, String productName, String category) {
    }
}
