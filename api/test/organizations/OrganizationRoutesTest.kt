package com.example.organizations

import com.example.accounts.UserRepository
import com.example.database.TestDatabase
import com.example.database.useTestDatabase
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.amper.ktor.module
import kotlin.test.*

class OrganizationRoutesTest {
    @BeforeTest
    fun reset() {
        OrganizationRepository(TestDatabase.dataSource).clear()
        UserRepository(TestDatabase.dataSource).clear()
    }

    private suspend fun HttpClient.postJson(path: String, body: String, token: String? = null) =
        post(path) {
            token?.let { bearerAuth(it) }
            contentType(ContentType.Application.Json)
            setBody(body)
        }

    private suspend fun HttpResponse.json() = Json.parseToJsonElement(bodyAsText()).jsonObject

    // Registers and logs in a user, returning its id and token.
    private suspend fun HttpClient.signUp(email: String = "jan@example.com", name: String = "Jan"): Pair<Int, String> {
        val id = postJson("/accounts", """{"name":"$name","email":"$email","password":"supersecret"}""").json()["id"]!!.jsonPrimitive.int
        val token = postJson("/login", """{"email":"$email","password":"supersecret"}""").json()["token"]!!.jsonPrimitive.content
        return id to token
    }

    @Test
    fun CreateReturnsCreatedAndMakesTheCreatorAdmin() = testApplication {
        useTestDatabase()
        application { module() }
        val (userId, token) = client.signUp()

        val response = client.postJson("/organizations", """{"name":"  Rent Co  "}""", token)

        assertEquals(HttpStatusCode.Created, response.status)
        val body = response.json()
        assertEquals("Rent Co", body["name"]!!.jsonPrimitive.content)
        val membership = OrganizationRepository(TestDatabase.dataSource).findMembership(body["id"]!!.jsonPrimitive.int, userId)
        assertEquals(Role.ADMIN, membership?.role)
    }

    @Test
    fun CreateWithEmptyNameReturnsBadRequest() = testApplication {
        useTestDatabase()
        application { module() }
        val (_, token) = client.signUp()

        assertEquals(HttpStatusCode.BadRequest, client.postJson("/organizations", """{"name":"   "}""", token).status)
    }

    @Test
    fun CreateWithoutValidTokenReturnsUnauthorized() = testApplication {
        useTestDatabase()
        application { module() }

        assertEquals(HttpStatusCode.Unauthorized, client.postJson("/organizations", """{"name":"Rent Co"}""").status)
        assertEquals(HttpStatusCode.Unauthorized, client.postJson("/organizations", """{"name":"Rent Co"}""", "unknown").status)
    }

    private suspend fun HttpClient.createOrganization(token: String) =
        postJson("/organizations", """{"name":"Rent Co"}""", token).json()["id"]!!.jsonPrimitive.int

    private suspend fun HttpClient.invite(organizationId: Int, token: String) =
        postJson("/organizations/$organizationId/invites", "", token)

    private suspend fun HttpClient.accept(code: String, token: String? = null) =
        post("/invites/$code/accept") { token?.let { bearerAuth(it) } }

    private suspend fun HttpClient.inviteCode(organizationId: Int, token: String) =
        invite(organizationId, token).json()["code"]!!.jsonPrimitive.content

    @Test
    fun InviteReturnsCreatedWithACodeThatLetsAUserJoinOnce() = testApplication {
        useTestDatabase()
        application { module() }
        val (_, admin) = client.signUp()
        val (userId, token) = client.signUp("piet@example.com")
        val (_, other) = client.signUp("kees@example.com")
        val organizationId = client.createOrganization(admin)

        val response = client.invite(organizationId, admin)
        assertEquals(HttpStatusCode.Created, response.status)
        val code = response.json()["code"]!!.jsonPrimitive.content

        assertEquals(HttpStatusCode.NoContent, client.accept(code, token).status)
        assertEquals(Role.MEMBER, OrganizationRepository(TestDatabase.dataSource).findMembership(organizationId, userId)?.role)
        assertEquals(HttpStatusCode.NotFound, client.accept(code, other).status)
    }

    @Test
    fun InviteExpiresAfterSevenDays() = testApplication {
        useTestDatabase()
        application { module() }
        val (_, admin) = client.signUp()
        client.inviteCode(client.createOrganization(admin), admin)

        val validDays = TestDatabase.dataSource.connection.use { it.createStatement().use { s ->
            s.executeQuery("SELECT extract(epoch FROM expires_at - now()) / 86400 FROM invites").use { rows -> rows.next(); rows.getDouble(1) }
        } }
        assertEquals(7.0, validDays, 0.01)
    }

    @Test
    fun InviteCodesDiffer() = testApplication {
        useTestDatabase()
        application { module() }
        val (_, admin) = client.signUp()
        val organizationId = client.createOrganization(admin)

        assertNotEquals(client.inviteCode(organizationId, admin), client.inviteCode(organizationId, admin))
    }

    @Test
    fun InviteWithoutValidTokenReturnsUnauthorized() = testApplication {
        useTestDatabase()
        application { module() }

        assertEquals(HttpStatusCode.Unauthorized, client.postJson("/organizations/1/invites", "").status)
    }

    @Test
    fun InviteByAMemberReturnsForbidden() = testApplication {
        useTestDatabase()
        application { module() }
        val (_, admin) = client.signUp()
        val (_, member) = client.signUp("piet@example.com")
        val (_, outsider) = client.signUp("kees@example.com")
        val organizationId = client.createOrganization(admin)
        client.accept(client.inviteCode(organizationId, admin), member)

        assertEquals(HttpStatusCode.Forbidden, client.invite(organizationId, member).status)
        assertEquals(HttpStatusCode.Forbidden, client.invite(organizationId, outsider).status)
    }

    @Test
    fun InviteForUnknownOrganizationReturnsNotFound() = testApplication {
        useTestDatabase()
        application { module() }
        val (_, token) = client.signUp()

        assertEquals(HttpStatusCode.NotFound, client.invite(999, token).status)
    }

    @Test
    fun AcceptWithoutValidTokenReturnsUnauthorized() = testApplication {
        useTestDatabase()
        application { module() }

        assertEquals(HttpStatusCode.Unauthorized, client.accept("code").status)
    }

    @Test
    fun AcceptUnknownCodeReturnsNotFound() = testApplication {
        useTestDatabase()
        application { module() }
        val (_, token) = client.signUp()

        assertEquals(HttpStatusCode.NotFound, client.accept("unknown", token).status)
    }

    @Test
    fun AcceptExpiredCodeReturnsNotFound() = testApplication {
        useTestDatabase()
        application { module() }
        val (_, admin) = client.signUp()
        val (_, token) = client.signUp("piet@example.com")
        val code = client.inviteCode(client.createOrganization(admin), admin)
        TestDatabase.dataSource.connection.use { it.createStatement().use { s -> s.execute("UPDATE invites SET expires_at = now() - interval '1 second'") } }

        assertEquals(HttpStatusCode.NotFound, client.accept(code, token).status)
    }

    @Test
    fun AcceptByAMemberReturnsConflictAndKeepsTheCodeValid() = testApplication {
        useTestDatabase()
        application { module() }
        val (_, admin) = client.signUp()
        val (_, token) = client.signUp("piet@example.com")
        val code = client.inviteCode(client.createOrganization(admin), admin)

        assertEquals(HttpStatusCode.Conflict, client.accept(code, admin).status)
        assertEquals(HttpStatusCode.NoContent, client.accept(code, token).status)
    }

    private suspend fun HttpClient.setRole(organizationId: Int, userId: Int, role: String, token: String? = null) =
        put("/organizations/$organizationId/members/$userId") {
            token?.let { bearerAuth(it) }
            contentType(ContentType.Application.Json)
            setBody("""{"role":"$role"}""")
        }

    private suspend fun HttpClient.removeMember(organizationId: Int, userId: Int, token: String? = null) =
        delete("/organizations/$organizationId/members/$userId") { token?.let { bearerAuth(it) } }

    private data class Team(val organizationId: Int, val adminId: Int, val admin: String, val memberId: Int, val member: String, val outsiderId: Int, val outsider: String)

    // An organization with an admin and a member, plus a user outside it.
    private suspend fun HttpClient.team(): Team {
        val (adminId, admin) = signUp()
        val (memberId, member) = signUp("piet@example.com")
        val (outsiderId, outsider) = signUp("kees@example.com")
        val organizationId = createOrganization(admin)
        accept(inviteCode(organizationId, admin), member)
        return Team(organizationId, adminId, admin, memberId, member, outsiderId, outsider)
    }

    private fun role(organizationId: Int, userId: Int) =
        OrganizationRepository(TestDatabase.dataSource).findMembership(organizationId, userId)?.role

    @Test
    fun AdminPromotesAMemberAndTheyCanThenInvite() = testApplication {
        useTestDatabase()
        application { module() }
        val t = client.team()

        val response = client.setRole(t.organizationId, t.memberId, "ADMIN", t.admin)

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("ADMIN", response.json()["role"]!!.jsonPrimitive.content)
        assertEquals(HttpStatusCode.Created, client.invite(t.organizationId, t.member).status)
    }

    @Test
    fun AdminDemotesAnotherAdmin() = testApplication {
        useTestDatabase()
        application { module() }
        val t = client.team()
        client.setRole(t.organizationId, t.memberId, "ADMIN", t.admin)

        assertEquals(HttpStatusCode.OK, client.setRole(t.organizationId, t.adminId, "MEMBER", t.member).status)
        assertEquals(Role.MEMBER, role(t.organizationId, t.adminId))
    }

    @Test
    fun SetRoleByAMemberOrOutsiderReturnsForbidden() = testApplication {
        useTestDatabase()
        application { module() }
        val t = client.team()

        assertEquals(HttpStatusCode.Forbidden, client.setRole(t.organizationId, t.memberId, "ADMIN", t.member).status)
        assertEquals(HttpStatusCode.Forbidden, client.setRole(t.organizationId, t.memberId, "ADMIN", t.outsider).status)
        assertEquals(Role.MEMBER, role(t.organizationId, t.memberId))
    }

    @Test
    fun SetRoleWithoutValidTokenReturnsUnauthorized() = testApplication {
        useTestDatabase()
        application { module() }

        assertEquals(HttpStatusCode.Unauthorized, client.setRole(1, 1, "ADMIN").status)
    }

    @Test
    fun SetRoleOfUnknownOrganizationOrMemberReturnsNotFound() = testApplication {
        useTestDatabase()
        application { module() }
        val t = client.team()

        assertEquals(HttpStatusCode.NotFound, client.setRole(999, t.memberId, "ADMIN", t.admin).status)
        assertEquals(HttpStatusCode.NotFound, client.setRole(t.organizationId, t.outsiderId, "ADMIN", t.admin).status)
    }

    @Test
    fun SetRoleWithInvalidRoleReturnsBadRequest() = testApplication {
        useTestDatabase()
        application { module() }
        val t = client.team()

        assertEquals(HttpStatusCode.BadRequest, client.setRole(t.organizationId, t.memberId, "OWNER", t.admin).status)
    }

    @Test
    fun DemotingTheLastAdminReturnsConflict() = testApplication {
        useTestDatabase()
        application { module() }
        val t = client.team()

        assertEquals(HttpStatusCode.Conflict, client.setRole(t.organizationId, t.adminId, "MEMBER", t.admin).status)
        assertEquals(Role.ADMIN, role(t.organizationId, t.adminId))
    }

    @Test
    fun AdminRemovesAMember() = testApplication {
        useTestDatabase()
        application { module() }
        val t = client.team()

        assertEquals(HttpStatusCode.NoContent, client.removeMember(t.organizationId, t.memberId, t.admin).status)
        assertNull(role(t.organizationId, t.memberId))
    }

    @Test
    fun MemberLeaves() = testApplication {
        useTestDatabase()
        application { module() }
        val t = client.team()

        assertEquals(HttpStatusCode.NoContent, client.removeMember(t.organizationId, t.memberId, t.member).status)
        assertNull(role(t.organizationId, t.memberId))
    }

    @Test
    fun MemberRemovingSomeoneElseReturnsForbidden() = testApplication {
        useTestDatabase()
        application { module() }
        val t = client.team()

        assertEquals(HttpStatusCode.Forbidden, client.removeMember(t.organizationId, t.adminId, t.member).status)
        assertEquals(HttpStatusCode.Forbidden, client.removeMember(t.organizationId, t.memberId, t.outsider).status)
        assertEquals(Role.ADMIN, role(t.organizationId, t.adminId))
    }

    @Test
    fun RemoveWithoutValidTokenReturnsUnauthorized() = testApplication {
        useTestDatabase()
        application { module() }

        assertEquals(HttpStatusCode.Unauthorized, client.removeMember(1, 1).status)
    }

    @Test
    fun RemoveUnknownOrganizationOrMemberReturnsNotFound() = testApplication {
        useTestDatabase()
        application { module() }
        val t = client.team()

        assertEquals(HttpStatusCode.NotFound, client.removeMember(999, t.memberId, t.admin).status)
        assertEquals(HttpStatusCode.NotFound, client.removeMember(t.organizationId, t.outsiderId, t.admin).status)
        assertEquals(HttpStatusCode.NotFound, client.removeMember(t.organizationId, t.outsiderId, t.outsider).status)
    }

    @Test
    fun TheLastAdminCantLeaveOrBeRemoved() = testApplication {
        useTestDatabase()
        application { module() }
        val t = client.team()

        assertEquals(HttpStatusCode.Conflict, client.removeMember(t.organizationId, t.adminId, t.admin).status)
        assertEquals(Role.ADMIN, role(t.organizationId, t.adminId))
    }

    @Test
    fun AnAdminCanLeaveWhenAnotherAdminRemains() = testApplication {
        useTestDatabase()
        application { module() }
        val t = client.team()
        client.setRole(t.organizationId, t.memberId, "ADMIN", t.admin)

        assertEquals(HttpStatusCode.NoContent, client.removeMember(t.organizationId, t.adminId, t.admin).status)
    }

    @Test
    fun TheLastAdminCantDeleteTheirAccountUntilAnotherAdminExists() = testApplication {
        useTestDatabase()
        application { module() }
        val t = client.team()

        assertEquals(HttpStatusCode.Conflict, client.delete("/accounts/${t.adminId}") { bearerAuth(t.admin) }.status)

        client.setRole(t.organizationId, t.memberId, "ADMIN", t.admin)
        assertEquals(HttpStatusCode.NoContent, client.delete("/accounts/${t.adminId}") { bearerAuth(t.admin) }.status)
        assertNull(role(t.organizationId, t.adminId))
    }

    private suspend fun HttpClient.myOrganizations(token: String, query: String = "") =
        get("/accounts/me/organizations$query") { bearerAuth(token) }

    private suspend fun HttpResponse.organizations() = Json.decodeFromString<List<OrganizationWithRole>>(bodyAsText())

    private suspend fun HttpClient.createOrganization(name: String, token: String) =
        postJson("/organizations", """{"name":"$name"}""", token).json()["id"]!!.jsonPrimitive.int

    @Test
    fun ListShowsMyOrganizationsWithMyRoleSortedByNameIgnoringCase() = testApplication {
        useTestDatabase()
        application { module() }
        val t = client.team() // "Rent Co", piet is a member
        val zebra = client.createOrganization("Zebra Cars", t.member)
        val avans = client.createOrganization("Avans Rentals", t.admin)
        val bolt = client.createOrganization("bolt cars", t.member) // lowercase: sorts between A and R, not after Z
        client.accept(client.inviteCode(avans, t.admin), t.member)

        val response = client.myOrganizations(t.member)

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(
            listOf(
                OrganizationWithRole(avans, "Avans Rentals", Role.MEMBER),
                OrganizationWithRole(bolt, "bolt cars", Role.ADMIN),
                OrganizationWithRole(t.organizationId, "Rent Co", Role.MEMBER),
                OrganizationWithRole(zebra, "Zebra Cars", Role.ADMIN),
            ),
            response.organizations(),
        )
        assertEquals(
            listOf(OrganizationWithRole(avans, "Avans Rentals", Role.ADMIN), OrganizationWithRole(t.organizationId, "Rent Co", Role.ADMIN)),
            client.myOrganizations(t.admin).organizations(),
        )
    }

    @Test
    fun ListIsEmptyOutsideAnyOrganizationAndAfterLeaving() = testApplication {
        useTestDatabase()
        application { module() }
        val t = client.team()

        assertEquals(emptyList(), client.myOrganizations(t.outsider).organizations())

        assertEquals(HttpStatusCode.NoContent, client.removeMember(t.organizationId, t.memberId, t.member).status)
        assertEquals(emptyList(), client.myOrganizations(t.member).organizations())
    }

    @Test
    fun ListIsPagedWithTheTotalInAHeader() = testApplication {
        useTestDatabase()
        application { module() }
        val (_, token) = client.signUp()
        val ids = listOf("A", "B", "C").map { client.createOrganization(it, token) }

        val response = client.myOrganizations(token, "?limit=1&offset=1")

        assertEquals("3", response.headers["X-Total-Count"])
        assertEquals(listOf(OrganizationWithRole(ids[1], "B", Role.ADMIN)), response.organizations())
        assertEquals(HttpStatusCode.BadRequest, client.myOrganizations(token, "?limit=0").status)
        assertEquals(HttpStatusCode.BadRequest, client.myOrganizations(token, "?offset=-1").status)
        assertEquals(HttpStatusCode.BadRequest, client.myOrganizations(token, "?limit=x").status)
    }

    @Test
    fun ListWithoutValidTokenReturnsUnauthorized() = testApplication {
        useTestDatabase()
        application { module() }

        assertEquals(HttpStatusCode.Unauthorized, client.get("/accounts/me/organizations").status)
        assertEquals(HttpStatusCode.Unauthorized, client.myOrganizations("unknown").status)
    }

    private suspend fun HttpClient.members(organizationId: Int, token: String?, query: String = "") =
        get("/organizations/$organizationId/members$query") { token?.let { bearerAuth(it) } }

    // [userId, name, role] per member, in the order of the response.
    private suspend fun HttpResponse.memberRows() = Json.parseToJsonElement(bodyAsText()).jsonArray.map { member ->
        val m = member.jsonObject
        Triple(m["userId"]!!.jsonPrimitive.int, m["name"]!!.jsonPrimitive.content, m["role"]!!.jsonPrimitive.content)
    }

    @Test
    fun MembersListsEveryMemberWithNameAndRoleAdminsFirstThenByName() = testApplication {
        useTestDatabase()
        application { module() }
        val (zoeId, zoe) = client.signUp("zoe@example.com", "Zoe")
        val (annaId, anna) = client.signUp("anna@example.com", "anna")
        val (bramId, bram) = client.signUp("bram@example.com", "Bram")
        val organizationId = client.createOrganization(zoe)
        client.accept(client.inviteCode(organizationId, zoe), bram)
        client.accept(client.inviteCode(organizationId, zoe), anna)

        // A member may read it too, not only an admin.
        val response = client.members(organizationId, anna)

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("3", response.headers["X-Total-Count"])
        assertEquals(listOf(Triple(zoeId, "Zoe", "ADMIN"), Triple(annaId, "anna", "MEMBER"), Triple(bramId, "Bram", "MEMBER")), response.memberRows())
        assertFalse(response.bodyAsText().contains("@example.com"), "members don't see each other's email")
    }

    @Test
    fun MembersIsPaged() = testApplication {
        useTestDatabase()
        application { module() }
        val t = client.team()

        val response = client.members(t.organizationId, t.admin, "?limit=1&offset=1")

        assertEquals("2", response.headers["X-Total-Count"])
        assertEquals(listOf(t.memberId), response.memberRows().map { it.first })
        assertEquals(HttpStatusCode.BadRequest, client.members(t.organizationId, t.admin, "?limit=0").status)
        assertEquals(HttpStatusCode.BadRequest, client.members(t.organizationId, t.admin, "?offset=-1").status)
    }

    @Test
    fun MembersOfAnotherOrganizationAreForbidden() = testApplication {
        useTestDatabase()
        application { module() }
        val t = client.team()

        assertEquals(HttpStatusCode.Forbidden, client.members(t.organizationId, t.outsider).status)
    }

    @Test
    fun MembersOfAnUnknownOrganizationIsNotFoundAndANonNumericIdABadRequest() = testApplication {
        useTestDatabase()
        application { module() }
        val (_, token) = client.signUp()

        assertEquals(HttpStatusCode.NotFound, client.members(999, token).status)
        assertEquals(HttpStatusCode.BadRequest, client.get("/organizations/abc/members") { bearerAuth(token) }.status)
    }

    @Test
    fun MembersWithoutValidTokenReturnsUnauthorized() = testApplication {
        useTestDatabase()
        application { module() }

        assertEquals(HttpStatusCode.Unauthorized, client.members(1, null).status)
        assertEquals(HttpStatusCode.Unauthorized, client.members(1, "unknown").status)
    }
}
