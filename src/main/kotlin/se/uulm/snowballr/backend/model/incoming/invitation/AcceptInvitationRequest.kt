package se.uulm.snowballr.backend.model.incoming.invitation

/**
 * The invitation token is a bearer credential, so it goes in the body and never in the URL, which ends up in access
 * logs.
 */
data class AcceptInvitationRequest(
    val token: String,
)
