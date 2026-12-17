package com.example.organizations

import kotlinx.serialization.Serializable

enum class Role { ADMIN, MEMBER }

@Serializable
data class Organization(val id: Int, val name: String)

@Serializable
data class OrganizationWithRole(val id: Int, val name: String, val role: Role)

@Serializable
data class Membership(val userId: Int, val organizationId: Int, val role: Role)

/** A member as GET /organizations/{id}/members lists them: the name, not the email, so members don't see each other's address. */
@Serializable
data class Member(val userId: Int, val name: String, val role: Role)

@Serializable
data class CreateOrganizationRequest(val name: String)

@Serializable
data class UpdateRoleRequest(val role: Role)

@Serializable
data class InviteResponse(val code: String)

enum class AcceptResult { JOINED, UNKNOWN_CODE, ALREADY_MEMBER }

enum class ChangeResult { DONE, NOT_A_MEMBER, LAST_ADMIN }
