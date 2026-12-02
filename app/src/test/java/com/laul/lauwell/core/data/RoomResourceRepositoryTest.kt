package com.laul.lauwell.core.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.laul.lauwell.core.auth.Session
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.thing.CareFacility
import com.laul.lauwell.core.thing.Supplier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

// The Resources catalogues on Room: what the screens will see.
@RunWith(AndroidJUnit4::class)
class RoomResourceRepositoryTest {

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LauWellDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val session = MutableStateFlow<Session?>(Session("alice"))
    private val writes = SupervisorJob()
    private val now = Instant.parse("2026-12-01T20:00:00Z")
    private val repository = RoomResourceRepository(
        db.resourceDao(), db.recordDao(), session, CoroutineScope(writes + Dispatchers.Unconfined), Clock.fixed(now, ZoneOffset.UTC),
    )

    @After
    fun close() = db.close()

    private fun awaitWrites() = runBlocking { writes.children.toList().joinAll() }

    private fun facilities() = runBlocking { (repository.facilities().first() as AppResult.Success).data }

    private fun clinic(name: String) = CareFacility(repository.newId(), name, type = "Clinic", createdAt = now)

    @Test
    fun `a saved facility shows at once`() {
        val clinic = clinic("Clinique du Plateau")
        assertEquals(AppResult.Success(Unit), repository.save(clinic))
        awaitWrites()
        assertEquals(listOf(clinic), facilities())
    }

    @Test
    fun `not used anymore keeps the thing in its list, with the tag, and can be undone`() {
        val pharmacy = Supplier(repository.newId(), "Pharmaprix", createdAt = now)
        repository.save(pharmacy)
        val since = Instant.parse("2026-11-03T00:00:00Z")
        repository.setNotUsed(pharmacy, since)
        awaitWrites()
        val tagged = runBlocking { (repository.suppliers().first() as AppResult.Success).data.single() }
        assertEquals(since, tagged.notUsedSince)
        assertEquals(now, tagged.editedAt)
        repository.setNotUsed(tagged, null)
        awaitWrites()
        assertEquals(null, runBlocking { (repository.suppliers().first() as AppResult.Success).data.single().notUsedSince })
    }

    @Test
    fun `signed out, nothing is written and the lists are empty`() {
        repository.save(clinic("Before"))
        awaitWrites()
        session.value = null
        assertTrue(repository.save(clinic("After")) is AppResult.Error)
        assertEquals(emptyList<CareFacility>(), facilities())
    }

    @Test
    fun `another account never sees the catalogues on this phone`() = runBlocking {
        repository.save(clinic("Alice's clinic"))
        awaitWrites()
        db.recordDao().setCursor(SyncCursorEntity(RecordCursor, uid = "alice", changeSeq = 3))
        session.value = Session("bob")
        assertEquals(emptyList<CareFacility>(), facilities())
    }
}
