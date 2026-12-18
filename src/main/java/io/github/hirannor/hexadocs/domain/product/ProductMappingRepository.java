package io.github.hirannor.hexadocs.domain.product;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Stores and loads {@link ProductMapping}s, the global reusable classifications of printed product names. There is at
 * most one mapping per {@link ProductMappingKey}, also for keys that apply at any merchant.
 */
public interface ProductMappingRepository {

    /**
     * Stores a new mapping unless one with the same key already exists. Inside a transaction, a mapping with the same
     * key being stored by a concurrent transaction is waited for: if that transaction commits, nothing is stored.
     * Reads without other locks.
     *
     * @param mapping the mapping to store
     * @return {@code true} if the mapping was stored, {@code false} if a mapping with its key already exists, in which
     * case {@link #findByKey(ProductMappingKey)} returns the existing one
     */
    boolean saveIfAbsent(final ProductMapping mapping);

    /**
     * Stores the mapping, or, if a mapping with its key already exists, replaces that mapping's product and category
     * with the new ones (a person's correction wins). The stored mapping keeps its identity. A mapping with the same
     * key being stored by a concurrent transaction is waited for.
     *
     * @param mapping the mapping to store
     */
    void saveOrReplace(final ProductMapping mapping);

    /**
     * Finds the mapping with exactly this key. A key at a merchant does not find the mapping for any merchant.
     *
     * @param key the key to look up
     * @return the mapping, or empty if there is none for the key
     */
    Optional<ProductMapping> findByKey(final ProductMappingKey key);

    /**
     * Finds the mappings whose key equals one of the given keys. Reads without a lock.
     *
     * @param keys the keys to look up
     * @return the mappings found, in no particular order, empty if there are none
     */
    List<ProductMapping> findAllByKeys(final Collection<ProductMappingKey> keys);
}
