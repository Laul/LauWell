package com.laul.lauwell.core.thing

import com.laul.lauwell.core.common.AppResult
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/**
 * The Resources catalogues you build up: care facilities, care providers, suppliers. Entered once, picked
 * by the acts that point at them (appointments, pharmacy pickups…). Never deleted once used: tagged "Not
 * used anymore" instead ([setNotUsed]). Implementation: `RoomResourceRepository` (core.data).
 */
interface ResourceRepository {

    /** A fresh id for a thing about to be saved. */
    fun newId(): ThingId

    /** Every facility, by name, live; those not used anymore included. Empty while signed out. */
    fun facilities(): Flow<AppResult<List<CareFacility>>>

    fun providers(): Flow<AppResult<List<CareProvider>>>

    fun suppliers(): Flow<AppResult<List<Supplier>>>

    /** Creates or replaces it. Returns at once: the write lands on the phone. */
    fun save(facility: CareFacility): AppResult<Unit>

    fun save(provider: CareProvider): AppResult<Unit>

    fun save(supplier: Supplier): AppResult<Unit>

    /**
     * Tags [resource] "Not used anymore" since [since], or back in use when null; an edit like any other.
     * [resource] must be one of the three kinds above.
     */
    fun setNotUsed(resource: Resource, since: Instant?): AppResult<Unit>
}
