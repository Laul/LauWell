package com.laul.lauwell.core.data

import com.laul.lauwell.core.auth.Session
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.thing.CareFacility
import com.laul.lauwell.core.thing.CareProvider
import com.laul.lauwell.core.thing.Resource
import com.laul.lauwell.core.thing.ResourceRepository
import com.laul.lauwell.core.thing.Supplier
import com.laul.lauwell.core.thing.ThingId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Instant
import java.util.UUID

/**
 * [ResourceRepository] on the app's Room database. Like the records ([RoomRecordRepository]): writes return at
 * once and run on [scope], lists show only to the account the local tables belong to. Not synced to Postgres
 * yet (Planning: "Sync the catalogues of things"); sign-out clears them with the records. Never logs contents.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RoomResourceRepository(
    private val dao: ResourceDao,
    private val records: RecordDao,
    private val session: StateFlow<Session?>,
    private val scope: CoroutineScope,
    private val clock: Clock,
) : ResourceRepository {

    override fun newId(): ThingId = ThingId(UUID.randomUUID().toString())

    override fun facilities() = owned(dao.facilities(), "care facilities") { it.toFacility() }

    override fun providers() = owned(dao.providers(), "care providers") { it.toProvider() }

    override fun suppliers() = owned(dao.suppliers(), "suppliers") { it.toSupplier() }

    override fun save(facility: CareFacility) = write { dao.save(facility.toEntity()) }

    override fun save(provider: CareProvider) = write { dao.save(provider.toEntity()) }

    override fun save(supplier: Supplier) = write { dao.save(supplier.toEntity()) }

    override fun setNotUsed(resource: Resource, since: Instant?): AppResult<Unit> {
        val now = clock.instant()
        return when (resource) {
            is CareFacility -> save(resource.copy(notUsedSince = since, editedAt = now))
            is CareProvider -> save(resource.copy(notUsedSince = since, editedAt = now))
            is Supplier -> save(resource.copy(notUsedSince = since, editedAt = now))
            else -> AppResult.Error(IllegalArgumentException("Unknown resource"), "Couldn't change it")
        }
    }

    private fun <E, T> owned(rows: Flow<List<E>>, what: String, convert: (E) -> T): Flow<AppResult<List<T>>> =
        localOwner(session, records).flatMapLatest { owner ->
            if (owner == null) flowOf(AppResult.Success(emptyList()))
            else rows
                .map<List<E>, AppResult<List<T>>> { list -> AppResult.Success(list.map(convert)) }
                .catch { emit(AppResult.Error(it, "Couldn't read your $what")) }
        }

    private fun write(change: suspend () -> Unit): AppResult<Unit> {
        if (session.value == null) return AppResult.Error(IllegalStateException("Signed out"), "You're signed out")
        scope.launch { change() }
        return AppResult.Success(Unit)
    }
}
