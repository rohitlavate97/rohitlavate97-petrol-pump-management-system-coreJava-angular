package com.petrolpump.repository.purchasing;

import com.petrolpump.entity.Supplier;
import com.petrolpump.enums.SupplierStatus;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.PageRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SupplierRepositoryTest {

    private static final PageRequest DEFAULT = new PageRequest(0, 20, SupplierRepository.SORT_FIELDS.defaultSort());
    private final InMemorySupplierRepository repo = new InMemorySupplierRepository(Clock.systemUTC());

    @Test
    @DisplayName("enforces unique code and non-null GSTIN among live suppliers; soft delete frees both")
    void uniquenessAndSoftDelete() {
        Supplier iocl = repo.save(new Supplier("iocl", "Indian Oil", "27aapfu0939f1zv", null, null, null, null));
        repo.save(new Supplier("bpcl", "Bharat Petroleum", null, null, null, null, null));
        repo.save(new Supplier("hpcl", "Hindustan Petroleum", null, null, null, null, null)); // multiple nulls allowed

        assertEquals("suppliers_code_key", assertThrows(DataIntegrityViolationException.class,
                () -> repo.save(new Supplier("IOCL", "Other", null, null, null, null, null))).constraint());
        assertEquals("suppliers_gstin_key", assertThrows(DataIntegrityViolationException.class,
                () -> repo.save(new Supplier("SHELL", "Shell", "27AAPFU0939F1ZV", null, null, null, null))).constraint());

        assertTrue(repo.deleteById(iocl.id()));
        assertFalse(repo.existsByCode("IOCL", null));
        assertFalse(repo.existsByGstin("27AAPFU0939F1ZV", null));
        assertTrue(repo.findByIdsIncludingDeleted(List.of(iocl.id())).containsKey(iocl.id()));

        repo.save(new Supplier("IOCL", "Indian Oil New", "27AAPFU0939F1ZV", null, null, null, null));
    }

    @Test
    @DisplayName("search filters by status and term across code, name and GSTIN")
    void search() {
        Supplier a = repo.save(new Supplier("IOCL", "Indian Oil Corp", "27AAPFU0939F1ZV", null, null, null, null));
        Supplier b = new Supplier("BPCL", "Bharat Petroleum", null, null, null, null, null);
        b.changeStatus(SupplierStatus.INACTIVE);
        repo.save(b);

        assertEquals(List.of(a.id()), repo.search(SupplierStatus.ACTIVE, "27aapf", DEFAULT).content().stream()
                .map(Supplier::id).toList());
        assertEquals(List.of(b.id()), repo.search(SupplierStatus.INACTIVE, "bharat", DEFAULT).content().stream()
                .map(Supplier::id).toList());
    }
}
