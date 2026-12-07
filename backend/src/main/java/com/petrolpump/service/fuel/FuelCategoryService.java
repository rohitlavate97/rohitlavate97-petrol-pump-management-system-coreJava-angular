package com.petrolpump.service.fuel;

import com.petrolpump.dto.fuel.FuelCategoryRequests;
import com.petrolpump.dto.fuel.FuelCategoryResponse;
import com.petrolpump.dto.fuel.FuelPriceChangeResponse;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;

/** Fuel categories: the catalogue of fuels and their current prices. */
public interface FuelCategoryService {

    Page<FuelCategoryResponse> list(Boolean active, String term, PageRequest request);

    /** @throws com.petrolpump.exception.ResourceNotFoundException (404) */
    FuelCategoryResponse get(long id);

    /** Records the initial price in the history. @throws com.petrolpump.exception.DuplicateResourceException (409) */
    FuelCategoryResponse create(AuthenticatedUser actor, FuelCategoryRequests.Create request, RequestMetadata metadata);

    /** Code, name, description. @throws com.petrolpump.exception.DuplicateResourceException (409) */
    FuelCategoryResponse update(AuthenticatedUser actor, long id, FuelCategoryRequests.Update request, RequestMetadata metadata);

    FuelCategoryResponse changeStatus(AuthenticatedUser actor, long id, boolean active, RequestMetadata metadata);

    /** Atomically updates the price and appends history. @throws com.petrolpump.exception.ValidationException (422) if unchanged */
    FuelCategoryResponse changePrice(AuthenticatedUser actor, long id, FuelCategoryRequests.ChangePrice request,
                                     RequestMetadata metadata);

    Page<FuelPriceChangeResponse> priceHistory(long id, PageRequest request);

    /** Soft delete. @throws com.petrolpump.exception.BusinessRuleException (409 RESOURCE_IN_USE) while referenced */
    void delete(AuthenticatedUser actor, long id, RequestMetadata metadata);
}
