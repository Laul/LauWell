package com.laul.lauwell.core.sync

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.laul.lauwell.core.data.CareFacilityEntity
import com.laul.lauwell.core.data.CareProviderEntity
import com.laul.lauwell.core.data.RecordEntity
import com.laul.lauwell.core.data.RecordLinkEntity
import com.laul.lauwell.core.data.RecordRows
import com.laul.lauwell.core.data.RecordValueEntity
import com.laul.lauwell.core.data.DoseTakenEntity
import com.laul.lauwell.core.data.MedicationCourseEntity
import com.laul.lauwell.core.data.MedicationEntity
import com.laul.lauwell.core.data.ProductColumns
import com.laul.lauwell.core.data.ResourceColumns
import com.laul.lauwell.core.data.SupplierEntity
import com.laul.lauwell.core.data.ThingColumns
import com.laul.lauwell.core.data.ThingRow
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

// HttpSyncApi against a minimal local HTTP responder, answering like backend/api. Robolectric for org.json.
@RunWith(AndroidJUnit4::class)
class HttpSyncApiTest {

    private val server = ServerSocket(0, 0, InetAddress.getByName("127.0.0.1"))
    private val requests = mutableListOf<Triple<String, String?, JSONObject>>()

    /** Answers each call with the next (status, body); records path, Authorization and body. One call per connection. */
    private fun answer(vararg replies: Pair<Int, String>) {
        thread(isDaemon = true) {
            for ((status, reply) in replies) {
                val socket = runCatching { server.accept() }.getOrNull() ?: return@thread
                socket.use {
                    val input = it.getInputStream().bufferedReader()
                    val path = input.readLine().split(" ")[1]
                    val headers = generateSequence { input.readLine() }.takeWhile { line -> line.isNotEmpty() }
                        .associate { line -> line.substringBefore(":").lowercase() to line.substringAfter(":").trim() }
                    val body = CharArray(headers.getValue("content-length").toInt()).also { chars -> input.read(chars) }
                    requests += Triple(path, headers["authorization"], JSONObject(String(body)))
                    val bytes = reply.toByteArray()
                    it.getOutputStream().write(
                        ("HTTP/1.1 $status X\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\n" +
                            "Connection: close\r\n\r\n").toByteArray() + bytes,
                    )
                }
            }
        }
    }

    @After
    fun stop() = server.close()

    private var refreshed = false
    private val api by lazy {
        HttpSyncApi("http://127.0.0.1:${server.localPort}/api") { force ->
            if (force) refreshed = true
            if (force) "fresh-token" else "cached-token"
        }
    }

    private val entry = RecordRows(
        record = RecordEntity(
            id = "0b9d6a3e-5d64-4a7e-9a39-1c1f6d3c2b11", metricId = "mood", shape = "Measurement",
            timeUtc = 1_793_000_000_123, zoneOffsetS = -18000, source = "manual", recordedAt = 1_793_000_060_000,
            note = "after the walk", schemaVersion = 1,
        ),
        values = listOf(RecordValueEntity("0b9d6a3e-5d64-4a7e-9a39-1c1f6d3c2b11", "value", 7.5)),
        links = listOf(RecordLinkEntity("0b9d6a3e-5d64-4a7e-9a39-1c1f6d3c2b11", "6f1e2d3c-4b5a-4968-8776-655443322110", "recorded_during")),
    )

    @Test
    fun `push sends the records with the token and reads what was taken or refused`() = runBlocking {
        answer(200 to """{"accepted":["${entry.record.id}"],"rejected":[{"id":null,"reason":"invalid"}]}""")

        val result = api.push(listOf(entry))

        assertEquals(PushResult(listOf(entry.record.id), listOf(Refusal(null, "invalid"))), result)
        val (path, auth, body) = requests.single()
        assertEquals("/api/push", path)
        assertEquals("Bearer cached-token", auth)
        assertEquals(entry, recordRowsFromWire(body.getJSONArray("changes").getJSONObject(0)))
        assertEquals(JSONObject.NULL, body.getJSONArray("changes").getJSONObject(0).get("edited_at"))
    }

    @Test
    fun `time_set travels both ways, and a record without it counts as timed`() {
        val untimed = entry.copy(record = entry.record.copy(timeSet = false))
        assertEquals(false, untimed.toWire().getBoolean("time_set"))
        assertEquals(untimed, recordRowsFromWire(untimed.toWire()))
        val older = entry.toWire().apply { remove("time_set") }
        assertEquals(true, recordRowsFromWire(older).record.timeSet)
    }

    @Test
    fun `a record's detail row travels with it, and a record without one or of an unknown kind has none`() {
        val courseId = "7c1d2e3f-4a5b-4c6d-8e7f-9a0b1c2d3e4f"
        val course = RecordRows(
            record = entry.record.copy(id = courseId, metricId = "medication_course", shape = "Interval", timeSet = false),
            values = emptyList(), links = emptyList(),
            course = MedicationCourseEntity(
                recordId = courseId, medicationId = medication.id, repeat = "days", daysOfWeek = "1,3,5",
                doses = """[{"time":"08:00","amount":1},{"time":"20:00"}]""", doseUnit = "tablet", takeWith = "before_food",
                indication = "Reflux", reorderLeadDays = 7, endReason = "dose_changed",
            ),
        )
        val dose = RecordRows(
            record = entry.record.copy(metricId = "medication_dose_taken", shape = "Event"),
            values = emptyList(), links = emptyList(),
            dose = DoseTakenEntity(
                recordId = entry.record.id, courseId = courseId, medicationId = medication.id, takenOrSkipped = "taken",
                scheduledFor = "2026-12-06T08:00", amount = 0.5, unit = "tablet",
            ),
        )
        for (rows in listOf(course, dose)) assertEquals(rows, recordRowsFromWire(rows.toWire()))

        val detail = course.toWire().getJSONObject("detail")
        assertEquals("medication_course", detail.getString("kind"))
        assertEquals("08:00", detail.getJSONArray("doses").getJSONObject(0).getString("time"))
        assertEquals(false, detail.has("record_id"))
        assertEquals(JSONObject.NULL, detail.get("max_per_day"))
        assertEquals(JSONObject.NULL, entry.toWire().get("detail"))
        assertEquals(entry, recordRowsFromWire(entry.toWire().apply { remove("detail") }))
        val unknown = dose.toWire().apply { getJSONObject("detail").put("kind", "stock_count") }
        assertEquals(dose.copy(dose = null), recordRowsFromWire(unknown))
    }

    @Test
    fun `pull reads the records back as rows`() = runBlocking {
        val wire = entry.toWire().put("change_seq", 42)
        answer(200 to """{"records":[$wire],"next":42,"more":true}""")

        assertEquals(PullPage(listOf(entry), next = 42, more = true), api.pull(after = 7, limit = 500))
        assertEquals(7L, requests.single().third.getLong("after"))
    }

    private val facility = ThingRow.Facility(
        CareFacilityEntity(
            "1c0e9f6e-2a43-4d1e-9a65-0c2d5b1f7e01",
            ThingColumns(name = "CHUM", note = "Pavilion D", createdAt = 1_793_000_000_000, editedAt = 1_793_000_060_000),
            ResourceColumns(type = "Hospital", phone = "514 890-8000"),
            department = "Gastroenterology",
        ),
    )
    private val provider = ThingRow.Provider(
        CareProviderEntity(
            "5a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d",
            ThingColumns(name = "Dr Tremblay", createdAt = 1_793_000_000_000),
            ResourceColumns(),
            specialty = "Gastroenterology",
            worksAtId = facility.id,
        ),
    )
    private val supplier = ThingRow.Supply(
        SupplierEntity(
            "9f8e7d6c-5b4a-4392-8170-6f5e4d3c2b1a",
            ThingColumns(name = "Pharmaprix", createdAt = 1_793_000_000_000, notUsedSince = 1_793_000_900_000),
            ResourceColumns(type = "Pharmacy"),
            supplies = "medication,ostomy",
        ),
    )

    private val medication = ThingRow.Medicine(
        MedicationEntity(
            "3a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d",
            ThingColumns(name = "Pantoprazole", createdAt = 1_793_000_000_000),
            ProductColumns(brand = "Tecta", referenceCode = "02267233", form = "Tablet, delayed release"),
            strength = "40 mg",
            route = "Oral",
            activeIngredient = "Pantoprazole magnesium",
            atcCode = "A02BC02",
            pillShape = "oval",
            pillColor = "yellow",
            source = "lookup",
            lookedUpAt = 1_793_000_000_500,
        ),
    )

    @Test
    fun `things travel with their kind, and come back as the same rows`() {
        for (thing in listOf(facility, provider, supplier, medication)) assertEquals(thing, thingRowFromWire(thing.toWire()))
        assertEquals("02267233", medication.toWire().getString("reference_code"))
        assertEquals(false, medication.toWire().has("address"))
        assertEquals("care_provider", provider.toWire().getString("kind"))
        assertEquals(listOf("medication", "ostomy"), supplier.toWire().getJSONArray("supplies").let { a -> (0 until a.length()).map(a::getString) })
        val none = ThingRow.Supply(supplier.entity.copy(supplies = ""))
        assertEquals(0, none.toWire().getJSONArray("supplies").length())
        assertEquals(none, thingRowFromWire(none.toWire()))
        assertEquals(null, thingRowFromWire(facility.toWire().put("kind", "ostomy_product")))
    }

    @Test
    fun `push sends things beside the records, only when there are some`() = runBlocking {
        answer(200 to """{"accepted":[],"rejected":[]}""", 200 to """{"accepted":[],"rejected":[]}""")
        api.push(emptyList(), listOf(facility))
        api.push(listOf(entry))
        assertEquals(facility, thingRowFromWire(requests[0].third.getJSONArray("things").getJSONObject(0)))
        assertEquals(false, requests[1].third.has("things"))
    }

    @Test
    fun `pull reads things too, and a server without them sends none`() = runBlocking {
        val wire = supplier.toWire().put("change_seq", 43)
        answer(200 to """{"records":[],"things":[$wire],"next":43,"more":false}""")
        assertEquals(PullPage(emptyList(), next = 43, more = false, things = listOf(supplier)), api.pull(after = 0, limit = 500))
    }

    @Test
    fun `an expired token is refreshed once`() = runBlocking {
        answer(401 to """{"error":"sign in again"}""", 200 to """{"records":[],"next":0,"more":false}""")

        api.pull(after = 0, limit = 500)

        assertEquals(listOf("Bearer cached-token", "Bearer fresh-token"), requests.map { it.second })
        assertEquals(true, refreshed)
    }

    @Test
    fun `an error status is reported with its code`() {
        answer(503 to """{"error":"server error"}""")
        val error = assertThrows(SyncHttpException::class.java) { runBlocking { api.pull(after = 0, limit = 500) } }
        assertEquals(503, error.status)
    }

    @Test
    fun `nothing is sent when signed out`() {
        answer()
        val signedOut = HttpSyncApi("http://127.0.0.1:${server.localPort}/api") { null }
        assertThrows(NotSignedInException::class.java) { runBlocking { signedOut.pull(after = 0, limit = 500) } }
        assertEquals(0, requests.size)
    }
}
