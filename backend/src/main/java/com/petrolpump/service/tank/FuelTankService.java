package com.petrolpump.service.tank;

import com.petrolpump.dto.tank.FuelTankRequests;
import com.petrolpump.dto.tank.FuelTankResponse;
import com.petrolpump.enums.TankStatus;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;

/** Fuel tanks: registration with opening stock, configuration, status, retirement. */
public interface FuelTankService {

    Page<FuelTankResponse> list(TankStatus status, Long fuelCategoryId, String term, PageRequest request);

    /** @throws com.petrolpump.exception.ResourceNotFoundException (404) */
    FuelTankResponse get(long id);

    /** Records the opening stock in the ledger in the same transaction. */
    FuelTankResponse create(AuthenticatedUser actor, FuelTankRequests.Create request, RequestMetadata metadata);

    FuelTankResponse update(AuthenticatedUser actor, long id, FuelTankRequests.Update request, RequestMetadata metadata);

    FuelTankResponse changeStatus(AuthenticatedUser actor, long id, TankStatus status, RequestMetadata metadata);

    /** Soft delete of an empty, unused tank. */
    void delete(AuthenticatedUser actor, long id, RequestMetadata metadata);
}
