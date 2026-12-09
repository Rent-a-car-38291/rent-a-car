package com.avans.rentacar

import com.avans.rentacar.api.Api
import com.avans.rentacar.api.MemoryTokenStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class MyCarsTest {
    @Test
    fun `my cars asks for the page of the own cars and reads the total and the plate and status`() = runTest {
        var path = ""
        val api = Api("http://api", MemoryTokenStore("abc"), MockEngine { request ->
            path = request.url.encodedPath + "?" + request.url.encodedQuery
            respond(
                """[{"id":1,"type":"BEV","brand":"Tesla","rate":40.0,"bodyStyle":"Sedan","transmission":"Automatic","licensePlate":"AB-123-C","status":"Maintenance"}]""",
                headers = headersOf(HttpHeaders.ContentType to listOf("application/json"), "X-Total-Count" to listOf("3")),
            )
        })

        val page = api.myCars(offset = 20, limit = 20)

        assertEquals("/accounts/me/cars?offset=20&limit=20", path)
        assertEquals(3, page.total)
        assertEquals("AB-123-C", page.items.single().licensePlate)
        assertEquals("Maintenance", page.items.single().status)
    }
}
