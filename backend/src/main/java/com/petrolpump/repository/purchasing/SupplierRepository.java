package com.petrolpump.repository.purchasing;

import com.petrolpump.entity.Supplier;
import com.petrolpump.enums.SupplierStatus;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.paging.SortFields;
import com.petrolpump.repository.CrudRepository;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/** Fuel suppliers; soft-deleted rows are invisible to live lookups unless explicitly requested for history. */
public interface SupplierRepository extends CrudRepository<Supplier, Long> {

    SortFields SORT_FIELDS = SortFields.builder()
            .allow("code", "code")
            .allow("name", "name")
            .allow("createdAt", "created_at")
            .allow("id", "id")
            .defaultSort(Sort.by(Sort.Order.asc("code"), Sort.Order.asc("id")))
            .build();

    /** Reads and row-locks the live supplier until the transaction ends. */
    Optional<Supplier> findByIdForUpdate(long id);

    /** Batch-loads suppliers including soft-deleted ones so historical orders keep supplier labels. */
    Map<Long, Supplier> findByIdsIncludingDeleted(Collection<Long> ids);

    /** Filters by status and code/name/GSTIN substring; both optional. */
    Page<Supplier> search(SupplierStatus status, String term, PageRequest request);

    boolean existsByCode(String code, Long excludingId);

    /** Always {@code false} when {@code gstin} is {@code null} or blank. */
    boolean existsByGstin(String gstin, Long excludingId);

    /** Whether open purchase orders still reference this supplier. */
    boolean isInUse(long id);
}
