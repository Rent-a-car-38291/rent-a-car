package com.avans.rentacar

import com.avans.rentacar.api.Api
import com.avans.rentacar.api.ApiError
import com.avans.rentacar.api.MemoryTokenStore
import com.avans.rentacar.organizations.ReportColumn
import com.avans.rentacar.organizations.ReportRow
import com.avans.rentacar.organizations.ReportSort
import com.avans.rentacar.organizations.euros
import com.avans.rentacar.organizations.kilometres
import com.avans.rentacar.organizations.reportError
import com.avans.rentacar.organizations.reportFileName
import com.avans.rentacar.organizations.scoreText
import com.avans.rentacar.organizations.sortedBy
import com.avans.rentacar.organizations.totalsOf
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class FleetReportTest {
    private val tesla = ReportRow(1, "Tesla Model 3", "AB-123-C", reservations = 4, trips = 3, totalKm = 420, averageScore = 90.0, tcoPerYear = 6200.5)
    private val clio = ReportRow(2, "Renault Clio", "XY-999-Z", reservations = 1, trips = 1, totalKm = 12_480, averageScore = 70.0, tcoPerYear = 3100.0)
    private val mirai = ReportRow(3, "Toyota Mirai", "HH-001-K", reservations = 0, trips = 0, totalKm = 0, averageScore = null, tcoPerYear = 8000.0)
    private val rows = listOf(tesla, clio, mirai)

    @Test
    fun `without a sort the rows keep the API's car order`() {
        assertEquals(rows, rows.sortedBy(ReportSort()))
    }

    @Test
    fun `a number column starts high to low, a text column A to Z, and a second tap flips it`() {
        val byKm = ReportSort().tap(ReportColumn.Km)
        assertEquals(listOf(clio, tesla, mirai), rows.sortedBy(byKm))
        assertEquals(listOf(mirai, tesla, clio), rows.sortedBy(byKm.tap(ReportColumn.Km)))

        val byBrand = ReportSort().tap(ReportColumn.Brand)
        assertEquals(listOf(clio, tesla, mirai), rows.sortedBy(byBrand))
        assertEquals(listOf(mirai, tesla, clio), rows.sortedBy(byBrand.tap(ReportColumn.Brand)))
    }

    @Test
    fun `cars without trips have no score and go last in both directions`() {
        val byScore = ReportSort().tap(ReportColumn.Score)
        assertEquals(listOf(tesla, clio, mirai), rows.sortedBy(byScore))
        assertEquals(listOf(clio, tesla, mirai), rows.sortedBy(byScore.tap(ReportColumn.Score)))
    }

    @Test
    fun `the totals add up and the average score counts every trip`() {
        val totals = totalsOf(rows)
        assertEquals("all cars", totals.brand)
        assertEquals("3 cars", totals.licensePlate)
        assertEquals(5, totals.reservations)
        assertEquals(4, totals.trips)
        assertEquals(12_900, totals.totalKm)
        assertEquals(17_300.5, totals.tcoPerYear)
        // (90 * 3 + 70 * 1) / 4 trips = 85.0, not the 80.0 of averaging the two cars
        assertEquals(85.0, totals.averageScore)
    }

    @Test
    fun `no trips at all means no average score`() {
        assertNull(totalsOf(listOf(mirai)).averageScore)
        assertNull(totalsOf(emptyList()).averageScore)
        assertEquals("–", scoreText(null))
    }

    @Test
    fun `money has a euro sign, thousands separators and two decimals`() {
        assertEquals("€6,200.50", euros(6200.5))
        assertEquals("€0.00", euros(0.0))
        assertEquals("€1,048,576.10", euros(1_048_576.1))
        assertEquals("€999.99", euros(999.994))
    }

    @Test
    fun `cells show the numbers as the page does`() {
        assertEquals("12,480 km", kilometres(12_480))
        assertEquals("renault clio", ReportColumn.Brand.text(clio))
        assertEquals("XY-999-Z", ReportColumn.Plate.text(clio))
        assertEquals("70.0", ReportColumn.Score.text(clio))
        assertEquals("–", ReportColumn.Score.text(mirai))
        assertEquals("fleet-report-organization-4.csv", reportFileName(4))
    }

    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    @Test
    fun `the report reads the API's rows, also with a missing score`() = runTest {
        val api = Api("http://api", MemoryTokenStore("abc"), MockEngine { request ->
            assertEquals("/organizations/4/report", request.url.encodedPath)
            respond(
                """[{"carId":3,"brand":"Toyota Mirai","licensePlate":"HH-001-K","reservations":0,"trips":0,"totalKm":0,"averageScore":null,"tcoPerYear":8000.0}]""",
                headers = json,
            )
        })
        assertEquals(listOf(mirai), api.report(4))
    }

    @Test
    fun `the CSV download asks the API for its CSV`() = runTest {
        var format: String? = null
        val api = Api("http://api", MemoryTokenStore("abc"), MockEngine { request ->
            format = request.url.parameters["format"]
            respond("carId,brand\r\n3,Toyota Mirai\r\n", headers = headersOf(HttpHeaders.ContentType, "text/csv"))
        })
        assertEquals("carId,brand\r\n3,Toyota Mirai\r\n", api.reportCsv(4))
        assertEquals("csv", format)
    }

    @Test
    fun `a non-member gets the server's message`() = runTest {
        val api = Api("http://api", MemoryTokenStore("abc"), MockEngine {
            respond("""{"error":"forbidden","message":"You are not allowed to do this"}""", HttpStatusCode.Forbidden, json)
        })
        val error = assertFailsWith<ApiError> { api.report(4) }
        assertEquals(403, error.status)
        assertEquals("Only members of this organization can see its fleet report.", reportError(error).message)
    }

    @Test
    fun `an unknown organization says so, other errors keep the server's message`() {
        assertEquals("This organization doesn't exist.", reportError(ApiError("Not found.", status = 404)).message)
        assertEquals("Something broke", reportError(ApiError("Something broke", status = 500)).message)
        assertEquals(true, reportError(ApiError("offline", unreachable = true)).unreachable)
    }
}
