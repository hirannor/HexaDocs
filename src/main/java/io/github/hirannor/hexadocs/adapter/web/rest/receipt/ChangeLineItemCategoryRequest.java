package io.github.hirannor.hexadocs.adapter.web.rest.receipt;

/**
 * The category to file a line item under. Without a product name the line keeps its current normalized product name.
 */
public class ChangeLineItemCategoryRequest {
    private String categoryCode;
    private String productName;

    public String getCategoryCode() {
        return categoryCode;
    }

    public void setCategoryCode(final String categoryCode) {
        this.categoryCode = categoryCode;
    }

    public String getProductName() {
        return productName;
    }

    public void setProductName(final String productName) {
        this.productName = productName;
    }
}
