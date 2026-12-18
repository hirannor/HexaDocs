package io.github.hirannor.hexadocs.application.receipt.service;

import io.github.hirannor.hexadocs.application.receipt.port.normalization.NormalizedProductName;
import io.github.hirannor.hexadocs.application.receipt.port.normalization.ProductNormalizer;
import io.github.hirannor.hexadocs.domain.product.CreateProductMapping;
import io.github.hirannor.hexadocs.domain.product.NormalizedProduct;
import io.github.hirannor.hexadocs.domain.product.ProductCategory;
import io.github.hirannor.hexadocs.domain.product.ProductCategoryCode;
import io.github.hirannor.hexadocs.domain.product.ProductCategoryRepository;
import io.github.hirannor.hexadocs.domain.product.ProductMapping;
import io.github.hirannor.hexadocs.domain.product.ProductMappingKey;
import io.github.hirannor.hexadocs.domain.product.ProductMappingRepository;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptLineItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Resolves the normalized product and category of a receipt's line items, used by {@link ReceiptExtractionService}.
 * An internal component of the receipt context, not a use case.
 * <ol>
 *     <li>{@link #resolve(String, List)}, outside any transaction: every distinct printed name (compared by its
 *     {@link ProductMappingKey}) is looked up in the stored mappings, the merchant's mapping first, then the one for
 *     any merchant. Only the names without a mapping go to the {@link ProductNormalizer}, in one call; when all are
 *     known, there is no call. A normalized name in one of the reference categories becomes a new mapping, under the
 *     receipt's merchant when one is printed and for any merchant otherwise. A name whose category is outside the
 *     set is filed under {@link ProductCategoryCode#OTHER} and gets no mapping, so the invalid answer is not
 *     reused.</li>
 *     <li>{@link #store(ProductResolution)}, inside the caller's result transaction: the new mappings are stored in
 *     key order. A mapping whose key was stored by another receipt meanwhile is not stored; the stored mapping wins
 *     and the receipt's items with that name take its product, so the receipt agrees with the mapping.</li>
 * </ol>
 */
@Component
class ReceiptProductResolver {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReceiptProductResolver.class);

    private static final Comparator<ProductMappingKey> KEY_ORDER = Comparator
            .comparing(ProductMappingKey::printedName)
            .thenComparing(ProductMappingKey::merchant, Comparator.nullsFirst(Comparator.naturalOrder()));

    private final ProductMappingRepository mappings;
    private final ProductCategoryRepository categories;
    private final ProductNormalizer normalizer;

    ReceiptProductResolver(final ProductMappingRepository mappings, final ProductCategoryRepository categories,
                           final ProductNormalizer normalizer) {
        this.mappings = mappings;
        this.categories = categories;
        this.normalizer = normalizer;
    }

    /**
     * Finds the products that stored mappings give to printed names, the merchant's mapping before the one for any
     * merchant, without calling the normalizer. Runs without a transaction of its own.
     *
     * @param merchantName the merchant name as printed, or {@code null}
     * @param printedNames the product names as printed; blank ones are ignored
     * @return the stored product of each printed name that has one
     */
    Map<String, NormalizedProduct> findStored(final String merchantName, final Collection<String> printedNames) {
        final Map<String, ProductMappingKey> keysByPrintedName = new LinkedHashMap<>();

        printedNames.stream().filter(name -> name != null && !name.isBlank())
                .forEach(name -> keysByPrintedName.put(name, ProductMappingKey.of(name, merchantName)));

        final Map<ProductMappingKey, NormalizedProduct> stored = storedProducts(keysByPrintedName.values());
        final Map<String, NormalizedProduct> found = new LinkedHashMap<>();

        keysByPrintedName.forEach((name, key) -> {
            if (stored.containsKey(key)) {
                found.put(name, stored.get(key));
            }
        });

        return found;
    }

    /**
     * Looks the keys up in the stored mappings: the product of each key that has a mapping at its merchant or, failing
     * that, one for any merchant.
     */
    private Map<ProductMappingKey, NormalizedProduct> storedProducts(final Collection<ProductMappingKey> keys) {
        final Set<ProductMappingKey> lookupKeys = new LinkedHashSet<>();
        keys.forEach(key -> {
            lookupKeys.add(key);
            lookupKeys.add(key.withoutMerchant());
        });

        if (lookupKeys.isEmpty()) {
            return Map.of();
        }

        final Map<ProductMappingKey, NormalizedProduct> stored = mappings.findAllByKeys(lookupKeys).stream()
                .collect(Collectors.toMap(ProductMapping::key, ProductMapping::product, (first, second) -> first));
        final Map<ProductMappingKey, NormalizedProduct> products = new HashMap<>();

        keys.forEach(key -> {
            final NormalizedProduct known = stored.getOrDefault(key, stored.get(key.withoutMerchant()));

            if (known != null) {
                products.put(key, known);
            }
        });

        return products;
    }

    /**
     * Resolves the products of the line items from the stored mappings and, for unknown names, the normalizer. Runs
     * outside any transaction. Stores nothing.
     *
     * @param merchantName the merchant name as printed, or {@code null}
     * @param lineItems    the receipt's line items
     * @return the product of every distinct printed name and the mappings to store
     * @throws RuntimeException if the normalizer fails, or the reference data has no {@code OTHER} category when it
     *                          is needed
     */
    ProductResolution resolve(final String merchantName, final List<ReceiptLineItem> lineItems) {
        final Map<String, ProductMappingKey> keysByPrintedName = new LinkedHashMap<>();
        final Map<ProductMappingKey, String> firstPrintedName = new LinkedHashMap<>();

        for (final ReceiptLineItem item : lineItems) {
            final ProductMappingKey key = ProductMappingKey.of(item.description(), merchantName);

            keysByPrintedName.put(item.description(), key);
            firstPrintedName.putIfAbsent(key, item.description());
        }

        final Map<ProductMappingKey, NormalizedProduct> products = new HashMap<>(
                storedProducts(firstPrintedName.keySet()));
        final List<ProductMappingKey> unknown = firstPrintedName.keySet().stream()
                .filter(key -> !products.containsKey(key))
                .toList();

        final List<ProductMapping> newMappings = unknown.isEmpty() ? List.of()
                : normalizeUnknown(merchantName, unknown, firstPrintedName, products);

        LOGGER.info("Receipt products resolved | distinctNames={} | fromMappings={} | normalized={} | "
                        + "newMappings={}", firstPrintedName.size(), firstPrintedName.size() - unknown.size(),
                unknown.size(), newMappings.size());

        return new ProductResolution(keysByPrintedName, products, newMappings);
    }

    /**
     * Stores the resolution's new mappings in key order and returns the product of every printed name. Must run inside
     * the caller's transaction. Where a mapping with the same key already exists (stored by another receipt after
     * {@link #resolve(String, List)} looked), the stored mapping's product replaces the normalizer's.
     *
     * @param resolution the result of {@link #resolve(String, List)}
     * @return the product of each line item's printed description
     */
    Function<ReceiptLineItem, NormalizedProduct> store(final ProductResolution resolution) {
        final Map<ProductMappingKey, NormalizedProduct> products = new HashMap<>(resolution.products());

        resolution.newMappings().stream()
                .sorted(Comparator.comparing(ProductMapping::key, KEY_ORDER))
                .forEach(mapping -> {
                    if (mappings.saveIfAbsent(mapping)) {
                        return;
                    }

                    final ProductMapping winner = mappings.findByKey(mapping.key())
                            .orElseThrow(() -> new IllegalStateException("Product mapping not stored and not found: "
                                    + mapping.key()));

                    LOGGER.info("Product mapping already stored, using it | printedName={} | merchant={} | "
                                    + "product={} | category={}", mapping.key().printedName(), mapping.key().merchant(),
                            winner.product().name(), winner.product().category().value());

                    products.put(mapping.key(), winner.product());
                });

        return item -> products.get(resolution.keysByPrintedName().get(item.description()));
    }

    private List<ProductMapping> normalizeUnknown(final String merchantName, final List<ProductMappingKey> unknown,
                                                  final Map<ProductMappingKey, String> firstPrintedName,
                                                  final Map<ProductMappingKey, NormalizedProduct> products) {
        final List<ProductCategory> referenceCategories = categories.findAll();
        final Set<ProductCategoryCode> codes = referenceCategories.stream().map(ProductCategory::code)
                .collect(Collectors.toSet());
        final List<String> printedNames = unknown.stream().map(firstPrintedName::get).toList();

        final Map<String, NormalizedProductName> results = normalizer.normalize(merchantName, printedNames,
                        referenceCategories).stream()
                .collect(Collectors.toMap(NormalizedProductName::printedName, Function.identity()));

        final List<ProductMapping> newMappings = new ArrayList<>();

        unknown.forEach(key -> {
            final String printedName = firstPrintedName.get(key);
            final NormalizedProductName result = results.get(printedName);

            if (result == null) {
                throw new IllegalStateException("Product normalizer returned no result for: " + printedName);
            }

            if (result.category() != null && codes.contains(result.category())) {
                final NormalizedProduct product = NormalizedProduct.of(result.productName(), result.category());

                products.put(key, product);
                newMappings.add(ProductMapping.create(CreateProductMapping.issue(key, product)));
                return;
            }

            if (!codes.contains(ProductCategoryCode.OTHER)) {
                throw new IllegalStateException("Product category OTHER is missing from the reference data");
            }

            LOGGER.warn("Product category outside the reference set, filed under OTHER without a mapping | "
                    + "printedName={}", printedName);

            products.put(key, NormalizedProduct.of(result.productName(), ProductCategoryCode.OTHER));
        });

        return newMappings;
    }

    /**
     * The products of a receipt's printed names and the mappings to store for them.
     *
     * @param keysByPrintedName the mapping key of each printed description
     * @param products          the product of each key
     * @param newMappings       the mappings created from the normalizer's results
     */
    record ProductResolution(Map<String, ProductMappingKey> keysByPrintedName,
                             Map<ProductMappingKey, NormalizedProduct> products, List<ProductMapping> newMappings) {

        ProductResolution {
            keysByPrintedName = Map.copyOf(Objects.requireNonNull(keysByPrintedName));
            products = Map.copyOf(Objects.requireNonNull(products));
            newMappings = List.copyOf(Objects.requireNonNull(newMappings));
        }
    }
}
