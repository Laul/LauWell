package com.laul.lauwell.core.sync

import com.laul.lauwell.core.auth.Session
import com.laul.lauwell.core.data.RecordCursor
import com.laul.lauwell.core.data.RecordDao
import com.laul.lauwell.core.data.RecordRows
import com.laul.lauwell.core.data.SyncCursorEntity
import com.laul.lauwell.core.data.ThingRow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import java.time.Clock
import java.time.Instant

/**
 * Keeps what you log in step with Postgres (decision "Sync: our own"): the records and the catalogues of things.
 * Sends the outboxes (things first, as acts may point at them), then pulls what changed on the server since the
 * last pull. The server settles conflicts (latest edit wins).
 *
 * The local tables belong to the account that first synced them ([SyncCursorEntity.uid]); while another
 * account is signed in, nothing is sent or fetched, so one person's entries never reach another's account.
 */
class EntrySync(
    private val dao: RecordDao,
    private val api: SyncApi,
    private val session: StateFlow<Session?>,
    private val clock: Clock,
) {

    /** What one run did, or why it didn't run. */
    sealed interface Outcome {
        data class Synced(val sent: Int, val refused: Int, val received: Int) : Outcome
        data object SignedOut : Outcome
        data object OtherAccount : Outcome
    }

    /** One run. Throws an [java.io.IOException] when the network or the server fails, for the worker to retry. */
    suspend fun run(): Outcome {
        val uid = session.value?.uid ?: return Outcome.SignedOut
        val cursor = dao.cursor() ?: SyncCursorEntity(RecordCursor, uid, changeSeq = 0)
        if (cursor.uid != uid) return Outcome.OtherAccount
        val (sent, refused) = push()
        val received = pull(cursor) ?: return Outcome.SignedOut
        return Outcome.Synced(sent, refused, received)
    }

    /** Where the local entries stand, for Settings: waiting, refused, and when the last run ended. */
    fun status(): Flow<EntrySyncStatus> =
        combine(dao.waitingCount(), dao.refusedCount(), dao.cursorUpdates()) { waiting, refused, cursor ->
            EntrySyncStatus(waiting, refused, cursor?.syncedAt?.let(Instant::ofEpochMilli))
        }

    /** Changes not on the server yet: what clearing the local entries now would lose. */
    suspend fun unsent(): Int = dao.unsentCount()

    /** Empties the local entries and the sync's state (on sign-out); they stay on the server. */
    suspend fun forgetLocalEntries() = dao.clearUserData()

    /** Sends both outboxes in batches, things first. Returns how many were taken and how many refused for good. */
    private suspend fun push(): Pair<Int, Int> {
        val (thingsSent, thingsRefused) = pushThings()
        var sent = thingsSent
        var refused = thingsRefused
        for (batch in dao.queued().chunked(MaxBatch)) {
            val versions = batch.associate { it.recordId to it.version }
            // The server only takes UUIDs; an id it couldn't read would come back without one.
            val (sendable, unreadable) = versions.keys.partition(::isUuid)
            unreadable.forEach { dao.refused(it, versions.getValue(it), Invalid) }
            refused += unreadable.size
            if (sendable.isEmpty()) continue

            // In the order queued, so a record usually reaches the server before the ones that link to it.
            val order = sendable.withIndex().associate { (i, id) -> id to i }
            val result = api.push(dao.rows(sendable).sortedBy { order.getValue(it.record.id) })
            result.accepted.forEach { id -> versions[id]?.let { dao.sent(id, it) } }
            sent += result.accepted.size
            for (refusal in result.refused) {
                // A missing link stays queued, to pass once the record it points to is sent.
                if (refusal.reason == MissingLink) continue
                val id = refusal.id ?: continue
                versions[id]?.let { dao.refused(id, it, refusal.reason) }
                refused++
            }
        }
        return sent to refused
    }

    /** The things' outbox, as the records' one: unreadable ids refused unsent, a missing link left queued. */
    private suspend fun pushThings(): Pair<Int, Int> {
        var sent = 0
        var refused = 0
        for (batch in dao.queuedThings().chunked(MaxBatch)) {
            val versions = batch.associate { it.thingId to it.version }
            val (sendable, unreadable) = versions.keys.partition(::isUuid)
            unreadable.forEach { dao.thingRefused(it, versions.getValue(it), Invalid) }
            refused += unreadable.size
            if (sendable.isEmpty()) continue

            // In the order queued: a facility usually before the provider who works there.
            val order = sendable.withIndex().associate { (i, id) -> id to i }
            val result = api.push(emptyList(), dao.thingRows(sendable).sortedBy { order.getValue(it.id) })
            result.accepted.forEach { id -> versions[id]?.let { dao.thingSent(id, it) } }
            sent += result.accepted.size
            for (refusal in result.refused) {
                if (refusal.reason == MissingLink) continue
                val id = refusal.id ?: continue
                versions[id]?.let { dao.thingRefused(id, it, refusal.reason) }
                refused++
            }
        }
        return sent to refused
    }

    /**
     * Fetches every page, then writes them in one transaction with the new cursor and the time. Returns how
     * many came, or null when the account changed meanwhile (signed out mid-run): nothing is written then.
     */
    private suspend fun pull(cursor: SyncCursorEntity): Int? {
        val pulled = mutableListOf<RecordRows>()
        val things = mutableListOf<ThingRow>()
        var after = cursor.changeSeq
        do {
            val page = api.pull(after, MaxBatch)
            pulled += page.records
            things += page.things
            after = page.next
        } while (page.more)
        if (session.value?.uid != cursor.uid) return null
        dao.applyPulled(pulled, things, cursor.copy(changeSeq = after, syncedAt = clock.millis()))
        return pulled.size + things.size
    }

    private companion object {
        /** The server's limit per push and per pull page (backend/api/sync.js). */
        const val MaxBatch = 500
        const val Invalid = "invalid"
        val Uuid = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

        fun isUuid(id: String) = Uuid.matches(id)
    }
}

/** Changes [waiting] to be sent, [refused] by the server, and the end of the last full run ([syncedAt]). */
data class EntrySyncStatus(val waiting: Int, val refused: Int, val syncedAt: Instant?)
