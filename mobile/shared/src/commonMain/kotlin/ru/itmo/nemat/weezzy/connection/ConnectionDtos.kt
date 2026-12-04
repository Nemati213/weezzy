package ru.itmo.nemat.weezzy.connection

import kotlinx.serialization.Serializable

@Serializable
enum class ProfileVoteAction { LIKE, PASS }

@Serializable
data class CreateVoteRequest(val action: ProfileVoteAction)

@Serializable
data class VoteResponse(
    val sourceProfileId: String,
    val targetProfileId: String,
    val action: ProfileVoteAction,
    val targetDeleted: Boolean = false,
    val matched: Boolean = false,
)
