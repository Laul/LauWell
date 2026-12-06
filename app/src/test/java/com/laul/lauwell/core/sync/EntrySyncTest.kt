package com.laul.lauwell.core.sync

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.laul.lauwell.core.auth.Session
import com.laul.lauwell.core.data.CareFacilityEntity
import com.laul.lauwell.core.data.CareProviderEntity
import com.laul.lauwell.core.data.LauWellDatabase
import com.laul.lauwell.core.data.RecordEntity
import com.laul.lauwell.core.data.RecordLinkEntity
import com.laul.lauwell.core.data.RecordRows
import com.laul.lauwell.core.data.RecordValueEntity
import com.laul.lauwell.core.data.ResourceColumns
import com.laul.lauwell.core.data.ThingColumns
import com.laul.lauwell.core.data.ThingRow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

// EntrySync on Robolectric's SQLite (real Room tables) against a fake server that keeps what it is sent.
@RunWith(AndroidJUnit4::class)
class EntrySyncTest {

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LauWellDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val dao = db.recordDao()
    private val server = FakeServer()
    private val session = MutableStateFlow<Session?>(Session("alice"))
    private val now = 1_793_100_000_000L
    private val sync = EntrySync(dao, server, session, Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC))

    @After
    fun close() = db.close()

    private fun mood(value: Double = 7.0, links: List<String> = emptyList(), id: String = UUID.randomUUID().toString()) =
        RecordRows(
            record = RecordEntity(
                id = id, metricId = "mood", shape = "Measurement", timeUtc = T, zoneOffsetS = -18000,
                source = "manual", recordedAt = T + 60_000, schemaVersion = 1,
            ),
            values = listOf(RecordValueEntity(id, "value", value)),
            links = links.map { RecordLinkEntity(id, it, "recorded_during") },
        )

    private val things = db.resourceDao()

    private fun facility(name: String = "CHUM", id: String = UUID.randomUUID().toString(), edited: Long? = null) =
        CareFacilityEntity(id, ThingColumns(name = name, createdAt = T, editedAt = edited), ResourceColumns(type = "Hospital"))

    private fun provider(worksAt: String?, id: String = UUID.randomUUID().toString()) =
        CareProviderEntity(id, ThingColumns(name = "Dr Tremblay", createdAt = T), ResourceColumns(), worksAtId = worksAt)

    private fun localMoods() = runBlocking { dao.records("mood", 0, Long.MAX_VALUE).first() }

    @Test
    fun `saved entries are sent once, then the outbox is empty`() = runBlocking {
        val a = mood()
        val b = mood()
        dao.save(a)
        dao.save(b)
        dao.markDeleted(a.record.id, T + 120_000)

        assertEquals(EntrySync.Outcome.Synced(sent = 2, refused = 0, received = 2), sync.run())
        assertEquals(listOf(a.record.id, b.record.id), server.pushed.flatten())
        assertEquals(T + 120_000, server.records.getValue(a.record.id).record.deletedAt)
        assertTrue(dao.queued().isEmpty())

        assertEquals(EntrySync.Outcome.Synced(sent = 0, refused = 0, received = 0), sync.run())
    }

    @Test
    fun `an edit made while a push is in flight is sent by the next run`() = runBlocking {
        val entry = mood(value = 3.0)
        dao.save(entry)
        server.duringPush = { dao.save(mood(value = 4.0, id = entry.record.id)) }
        sync.run()
        server.duringPush = {}

        assertEquals(1, dao.queued().size)
        sync.run()
        assertEquals(4.0, server.records.getValue(entry.record.id).values.single().value, 0.0)
    }

    @Test
    fun `a refused entry is kept with its reason and not resent until edited`() = runBlocking {
        val bad = mood()
        dao.save(bad)
        server.refuse[bad.record.id] = "invalid"

        assertEquals(EntrySync.Outcome.Synced(sent = 0, refused = 1, received = 0), sync.run())
        sync.run()
        assertEquals(1, server.pushed.size)

        server.refuse.clear()
        dao.save(mood(value = 5.0, id = bad.record.id))
        sync.run()
        assertTrue(dao.queued().isEmpty())
        assertTrue(bad.record.id in server.records)
    }

    @Test
    fun `an id the server can't read is refused without being sent`() = runBlocking {
        dao.save(mood(id = "not-a-uuid"))
        assertEquals(EntrySync.Outcome.Synced(sent = 0, refused = 1, received = 0), sync.run())
        assertTrue(server.pushed.isEmpty())
    }

    @Test
    fun `a link refused for a missing record stays queued and passes later`() = runBlocking {
        val encounter = mood()
        val entry = mood(links = listOf(encounter.record.id))
        dao.save(encounter)
        dao.save(entry)
        server.missing += encounter.record.id
        sync.run()
        assertEquals(listOf(entry.record.id), dao.queued().map { it.recordId })

        server.missing.clear()
        sync.run()
        assertTrue(dao.queued().isEmpty())
    }

    @Test
    fun `changes made on another phone come down, links to later records included`() = runBlocking {
        val encounter = mood()
        val entry = mood(links = listOf(encounter.record.id))
        // The entry's change number comes before its encounter's, as when the encounter was edited later.
        server.receive(entry)
        server.receive(encounter)

        assertEquals(EntrySync.Outcome.Synced(sent = 0, refused = 0, received = 2), sync.run())
        assertEquals(setOf(entry.record.id, encounter.record.id), localMoods().map { it.record.id }.toSet())
        assertEquals(entry.links, localMoods().single { it.record.id == entry.record.id }.links)
        assertEquals(2L, dao.cursor()?.changeSeq)

        // The next run asks only for what is new.
        sync.run()
        assertEquals(listOf(0L, 2L), server.pulledFrom)
    }

    @Test
    fun `a pulled change doesn't overwrite a local edit still waiting to be sent`() = runBlocking {
        val entry = mood(value = 1.0)
        server.receive(entry)
        sync.run()

        dao.save(mood(value = 9.0, id = entry.record.id))
        server.receive(mood(value = 2.0, id = entry.record.id))
        // Still queued after this run's push, so the pull that follows must leave it alone.
        server.refuse[entry.record.id] = MissingLink
        assertEquals(EntrySync.Outcome.Synced(sent = 0, refused = 0, received = 1), sync.run())

        assertEquals(9.0, localMoods().single().values.single().value, 0.0)
        assertEquals(1, dao.queued().size)
    }

    @Test
    fun `nothing is sent or fetched for another account, nor when signed out`() = runBlocking {
        dao.save(mood())
        sync.run()
        dao.save(mood())

        session.value = Session("bob")
        assertEquals(EntrySync.Outcome.OtherAccount, sync.run())
        session.value = null
        assertEquals(EntrySync.Outcome.SignedOut, sync.run())
        assertEquals(1, server.pushed.size)
        assertEquals(1, dao.queued().size)
    }

    @Test
    fun `the status counts what waits or was refused, and when the last run ended`() = runBlocking {
        assertEquals(EntrySyncStatus(0, 0, null), sync.status().first())
        val bad = mood()
        dao.save(bad)
        dao.save(mood())
        assertEquals(EntrySyncStatus(waiting = 2, refused = 0, syncedAt = null), sync.status().first())

        server.refuse[bad.record.id] = "invalid"
        sync.run()
        assertEquals(EntrySyncStatus(waiting = 0, refused = 1, syncedAt = Instant.ofEpochMilli(now)), sync.status().first())
        assertEquals(1, sync.unsent())
    }

    @Test
    fun `signing out during a run writes nothing pulled`() = runBlocking {
        server.receive(mood())
        server.duringPush = { session.value = null }
        dao.save(mood())

        assertEquals(EntrySync.Outcome.SignedOut, sync.run())
        assertEquals(null, dao.cursor())
        assertEquals(1, localMoods().size)
    }

    @Test
    fun `forgetting the local entries empties every table, and the next sign-in pulls them back`() = runBlocking {
        val entry = mood()
        dao.save(entry)
        sync.run()

        sync.forgetLocalEntries()
        assertTrue(localMoods().isEmpty())
        assertEquals(null, dao.cursor())
        assertEquals(0, sync.unsent())

        session.value = Session("alice")
        sync.run()
        assertEquals(listOf(entry.record.id), localMoods().map { it.record.id })
    }

    @Test
    fun `things are sent before the records, then their outbox is empty`() = runBlocking {
        val chum = facility()
        dao.save(mood())
        things.save(chum)
        things.save(provider(worksAt = chum.id))

        assertEquals(EntrySync.Outcome.Synced(sent = 3, refused = 0, received = 3), sync.run())
        assertEquals(2, server.things.size)
        assertEquals(listOf(chum.id), server.pushed.first().take(1))
        assertTrue(dao.queuedThings().isEmpty())
        assertEquals(0, sync.unsent())
    }

    @Test
    fun `a provider refused for a missing facility stays queued, a refused thing is kept with its reason`() = runBlocking {
        val chum = facility()
        val doctor = provider(worksAt = chum.id)
        things.save(chum)
        things.save(doctor)
        server.missing += chum.id
        server.refuse[chum.id] = "invalid"

        assertEquals(EntrySync.Outcome.Synced(sent = 0, refused = 1, received = 0), sync.run())
        assertEquals(listOf(doctor.id), dao.queuedThings().map { it.thingId })
        assertEquals(EntrySyncStatus(waiting = 1, refused = 1, syncedAt = Instant.ofEpochMilli(now)), sync.status().first())
        assertEquals(2, sync.unsent())
    }

    @Test
    fun `things from another phone come down, a provider after the facility it works at`() = runBlocking {
        val chum = facility()
        val doctor = provider(worksAt = chum.id)
        // The provider's change number comes first, as when the facility was edited later.
        server.receive(ThingRow.Provider(doctor))
        server.receive(ThingRow.Facility(chum))

        assertEquals(EntrySync.Outcome.Synced(sent = 0, refused = 0, received = 2), sync.run())
        assertEquals(listOf(chum), things.facilities().first())
        assertEquals(listOf(doctor), things.providers().first())
        assertTrue(dao.queuedThings().isEmpty())
    }

    @Test
    fun `a pulled thing doesn't overwrite a local edit still waiting to be sent`() = runBlocking {
        val chum = facility(name = "CHUM")
        server.receive(ThingRow.Facility(chum))
        sync.run()

        things.save(chum.copy(thing = chum.thing.copy(name = "Mine", editedAt = T + 2)))
        server.receive(ThingRow.Facility(chum.copy(thing = chum.thing.copy(name = "Theirs", editedAt = T + 1))))
        server.refuse[chum.id] = MissingLink
        sync.run()

        assertEquals(listOf("Mine"), things.facilities().first().map { it.thing.name })
    }

    /** Keeps records and things like the API: numbers each change, refuses on demand, pages pulls. */
    private class FakeServer : SyncApi {
        val records = linkedMapOf<String, RecordRows>()
        val things = linkedMapOf<String, ThingRow>()
        private val seqs = mutableMapOf<String, Long>()
        private var seq = 0L
        val pushed = mutableListOf<List<String>>()
        val pulledFrom = mutableListOf<Long>()
        val refuse = mutableMapOf<String, String>()
        val missing = mutableSetOf<String>()
        var duringPush: suspend () -> Unit = {}

        fun receive(rows: RecordRows) {
            records[rows.record.id] = rows
            seqs[rows.record.id] = ++seq
        }

        fun receive(thing: ThingRow) {
            things[thing.id] = thing
            seqs[thing.id] = ++seq
        }

        override suspend fun push(changes: List<RecordRows>, things: List<ThingRow>): PushResult {
            pushed += things.map { it.id } + changes.map { it.record.id }
            duringPush()
            val refused = mutableListOf<Refusal>()
            val accepted = mutableListOf<String>()
            for (thing in things) {
                val worksAt = (thing as? ThingRow.Provider)?.entity?.worksAtId
                when {
                    thing.id in refuse -> refused += Refusal(thing.id, refuse.getValue(thing.id))
                    worksAt != null && worksAt in missing -> refused += Refusal(thing.id, MissingLink)
                    else -> { receive(thing); accepted += thing.id }
                }
            }
            for (change in changes) {
                val id = change.record.id
                when {
                    id in refuse -> refused += Refusal(id, refuse.getValue(id))
                    change.links.any { it.toId in missing } -> refused += Refusal(id, MissingLink)
                    else -> { receive(change); accepted += id }
                }
            }
            return PushResult(accepted, refused)
        }

        override suspend fun pull(after: Long, limit: Int): PullPage {
            pulledFrom += after
            val changed = seqs.entries.filter { it.value > after }.sortedBy { it.value }.take(limit)
            return PullPage(
                records = changed.mapNotNull { records[it.key] },
                next = changed.lastOrNull()?.value ?: after,
                more = changed.size == limit,
                things = changed.mapNotNull { things[it.key] },
            )
        }
    }

    private companion object {
        val T = 1_793_000_000_000L
    }
}
