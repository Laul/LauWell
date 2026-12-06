package com.laul.lauwell.core.data

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.laul.lauwell.core.thing.CareFacility
import com.laul.lauwell.core.thing.CareProvider
import com.laul.lauwell.core.thing.Supplier
import com.laul.lauwell.core.thing.Supply
import com.laul.lauwell.core.thing.ThingId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

// The Resources catalogues on Robolectric's SQLite: real tables, foreign keys and queries.
@RunWith(AndroidJUnit4::class)
class ResourceTablesTest {

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LauWellDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val dao = db.resourceDao()

    @After
    fun close() = db.close()

    private val created = Instant.parse("2026-12-01T14:00:00Z")

    private val chum = CareFacility(
        id = ThingId("f1"),
        name = "CHUM",
        type = "Hospital",
        department = "Gastroenterology",
        address = "1051 Sanguinet, Montréal",
        phone = "514 890-8000",
        website = "chumontreal.qc.ca",
        contactPerson = "Front desk",
        note = "Pavilion D",
        createdAt = created,
        editedAt = created.plusSeconds(60),
    )

    private val gastro = CareProvider(
        id = ThingId("p1"),
        name = "Dr Tremblay",
        type = "Specialist",
        specialty = "Gastroenterology",
        worksAt = chum.id,
        createdAt = created,
    )

    private val pharmacy = Supplier(
        id = ThingId("s1"),
        name = "Pharmaprix Mont-Royal",
        type = "Pharmacy",
        supplies = setOf(Supply.Ostomy, Supply.Medication),
        createdAt = created,
        notUsedSince = created.plusSeconds(3600),
    )

    @Test
    fun `each kind reads back whole`() = runBlocking {
        dao.save(chum.toEntity())
        dao.save(gastro.toEntity())
        dao.save(pharmacy.toEntity())
        assertEquals(listOf(chum), dao.facilities().first().map { it.toFacility() })
        assertEquals(listOf(gastro), dao.providers().first().map { it.toProvider() })
        assertEquals(listOf(pharmacy), dao.suppliers().first().map { it.toSupplier() })
    }

    @Test
    fun `supplies are stored by key, in a fixed order, and unknown keys are skipped`() {
        assertEquals("medication,ostomy", pharmacy.toEntity().supplies)
        assertEquals(emptySet<Supply>(), pharmacy.copy(supplies = emptySet()).toEntity().toSupplier().supplies)
        assertEquals(setOf(Supply.Device), pharmacy.toEntity().copy(supplies = "device,groceries").toSupplier().supplies)
    }

    @Test
    fun `lists run by name, ignoring case, and leave out what was deleted`() = runBlocking {
        dao.save(chum.toEntity())
        dao.save(chum.copy(id = ThingId("f2"), name = "clinique Sainte-Anne").toEntity())
        val mistake = chum.copy(id = ThingId("f3"), name = "Typo").toEntity()
        dao.save(mistake.copy(thing = mistake.thing.copy(deletedAt = created.toEpochMilli())))
        assertEquals(listOf("CHUM", "clinique Sainte-Anne"), dao.facilities().first().map { it.thing.name })
    }

    @Test
    fun `a provider cannot work at a facility that does not exist`() {
        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking { dao.save(gastro.copy(worksAt = ThingId("nowhere")).toEntity()) }
        }
    }

    @Test
    fun `every save queues the thing for the sync, once, its version counting the edits`() = runBlocking {
        dao.save(chum.toEntity())
        dao.save(gastro.toEntity())
        dao.save(chum.copy(name = "CHUM, pavilion D").toEntity())
        val queued = db.recordDao().queuedThings()
        assertEquals(listOf("f1" to "care_facility", "p1" to "care_provider"), queued.map { it.thingId to it.kind })
        assertEquals(listOf(2, 1), queued.map { it.version })
    }

    @Test
    fun `signing out empties the catalogues with the records`() = runBlocking {
        dao.save(chum.toEntity())
        dao.save(gastro.toEntity())
        dao.save(pharmacy.toEntity())
        db.recordDao().clearUserData()
        assertEquals(0, dao.facilities().first().size + dao.providers().first().size + dao.suppliers().first().size)
        assertEquals(0, db.recordDao().unsentCount())
    }
}
