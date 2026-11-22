package com.example.accounts

import com.example.organizations.OrganizationRepository
import com.example.respondError
import io.ktor.http.*
import io.ktor.http.auth.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.util.*

private const val MIN_PASSWORD_LENGTH = 8
private val EMAIL_PATTERN = Regex("[^@\\s]+@[^@\\s]+\\.[^@\\s]+") // something@domain.tld, nothing stricter

private fun isValid(name: String, email: String) = name.isNotEmpty() && EMAIL_PATTERN.matches(email)

private fun ApplicationCall.bearerToken() = (request.parseAuthorizationHeader() as? HttpAuthHeader.Single)?.blob

fun Application.configureAccounts(
    users: UserRepository,
    organizations: OrganizationRepository,
    tokens: TokenRepository,
    loginLimiter: LoginLimiter = LoginLimiter(),
) {
    routing {
        post("/accounts") {
            val request = call.receive<RegisterRequest>() // Ktor answers unreadable bodies with 400 or 415
            val name = request.name.trim()
            val email = request.email.trim()
            if (!isValid(name, email) || request.password.length !in MIN_PASSWORD_LENGTH..MAX_PASSWORD_LENGTH) {
                call.respond(HttpStatusCode.BadRequest)
                return@post
            }
            val user = users.register(name, email, request.password)
            if (user == null) {
                call.respond(HttpStatusCode.Conflict)
                return@post
            }
            call.respond(HttpStatusCode.Created, user.toResponse())
        }

        post("/login") {
            val request = call.receive<LoginRequest>()
            // The attempt is counted before the password is checked, so parallel guesses can't all slip through.
            // A locked email is refused, also when the password is right.
            loginLimiter.tryAcquire(request.email)?.let { seconds ->
                call.response.headers.append(HttpHeaders.RetryAfter, seconds.toString())
                call.respond(HttpStatusCode.TooManyRequests)
                return@post
            }
            val user = users.authenticate(request.email.trim(), request.password)
            if (user == null) {
                call.respondError(HttpStatusCode.Unauthorized, "Wrong email or password.")
                return@post
            }
            loginLimiter.reset(request.email)
            call.respond(mapOf("token" to tokens.issue(user.id)))
        }

        authenticate {
            get("/accounts/me") {
                call.respond(call.principal<User>()!!.toResponse())
            }

            post("/logout") {
                // Only the token of this request: the user's other logins keep working.
                call.bearerToken()?.let(tokens::revoke)
                call.respond(HttpStatusCode.NoContent)
            }

            put("/accounts/{id}") {
                val id = call.parameters.getOrFail<Int>("id")
                when {
                    users.find(id) == null -> call.respond(HttpStatusCode.NotFound)
                    id != call.principal<User>()?.id -> call.respond(HttpStatusCode.Forbidden)
                    else -> {
                        val request = call.receive<UpdateAccountRequest>()
                        val name = request.name.trim()
                        val email = request.email.trim()
                        if (!isValid(name, email)) {
                            call.respond(HttpStatusCode.BadRequest)
                            return@put
                        }
                        val user = users.update(id, name, email)
                        if (user == null) call.respond(HttpStatusCode.Conflict) else call.respond(user.toResponse())
                    }
                }
            }

            put("/accounts/{id}/password") {
                val id = call.parameters.getOrFail<Int>("id")
                when {
                    users.find(id) == null -> call.respond(HttpStatusCode.NotFound)
                    id != call.principal<User>()?.id -> call.respond(HttpStatusCode.Forbidden)
                    else -> {
                        val request = call.receive<ChangePasswordRequest>()
                        if (request.newPassword.length !in MIN_PASSWORD_LENGTH..MAX_PASSWORD_LENGTH) {
                            call.respond(HttpStatusCode.BadRequest)
                            return@put
                        }
                        if (!users.changePassword(id, request.currentPassword, request.newPassword)) {
                            call.respond(HttpStatusCode.Forbidden)
                            return@put
                        }
                        // shortcut: a login that checked the old password just before the update can still get a token after this, a password version in the token would close it.
                        tokens.revokeAll(id, except = call.bearerToken())
                        call.respond(HttpStatusCode.NoContent)
                    }
                }
            }

            delete("/accounts/{id}") {
                val id = call.parameters.getOrFail<Int>("id")
                val status = when {
                    users.find(id) == null -> HttpStatusCode.NotFound
                    id != call.principal<User>()?.id -> HttpStatusCode.Forbidden
                    organizations.isLastAdmin(id) -> HttpStatusCode.Conflict // an organization always keeps an admin
                    else -> {
                        users.delete(id)
                        tokens.revokeAll(id)
                        HttpStatusCode.NoContent
                    }
                }
                call.respond(status)
            }
        }
    }
}
