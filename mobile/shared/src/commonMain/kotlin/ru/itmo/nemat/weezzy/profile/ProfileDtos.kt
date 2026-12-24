package ru.itmo.nemat.weezzy.profile

import kotlinx.serialization.Serializable
import ru.itmo.nemat.weezzy.connection.ProfileVoteAction

@Serializable
enum class ProfileStatus { DRAFT, ACTIVE, HIDDEN, DELETED }

@Serializable
enum class OnboardingStep { PROFILE_DETAILS, SKILLS, INTERESTS, GOALS, PHOTOS, ACTIVATION }

@Serializable
data class OnboardingResponse(
    val profileId: String? = null,
    val profileStatus: ProfileStatus? = null,
    val progress: Int = 0,
    val activationAllowed: Boolean = false,
    val missingSteps: List<OnboardingStep> = emptyList(),
)

@Serializable
data class ProfilePhotoResponse(
    val id: String,
    val downloadUrl: String,
    val downloadUrlExpiresAt: String? = null,
    val contentType: String,
    val sizeBytes: Long,
    val position: Int,
    val avatar: Boolean,
)

@Serializable
data class ProfileResponse(
    val id: String,
    val displayName: String,
    val username: String? = null,
    val bio: String? = null,
    val telegram: String? = null,
    val faculty: String? = null,
    val studyProgram: String? = null,
    val course: Int? = null,
    val status: ProfileStatus? = null,
    val userId: String? = null,
    val deleted: Boolean = false,
    val photos: List<ProfilePhotoResponse> = emptyList(),
    val myVote: ProfileVoteAction? = null,
)

@Serializable
data class CreateProfileRequest(
    val displayName: String,
    val username: String? = null,
    val bio: String,
    val telegram: String,
    val faculty: String,
    val studyProgram: String,
    val course: Int,
)

@Serializable
data class UpdateProfileRequest(
    val displayName: String? = null,
    val username: String? = null,
    val bio: String? = null,
    val telegram: String? = null,
    val faculty: String? = null,
    val studyProgram: String? = null,
    val course: Int? = null,
    val status: ProfileStatus? = null,
)

@Serializable
data class UsernameAvailabilityResponse(val username: String, val available: Boolean)

@Serializable
data class CatalogItem(
    val id: String,
    val name: String,
    val description: String? = null,
    val code: String? = null,
)

@Serializable
data class PageResponse<T>(
    val content: List<T>,
    val page: Int,
    val size: Int,
    val totalElements: Long,
    val totalPages: Int,
    val hasNext: Boolean,
    val hasPrevious: Boolean,
)

@Serializable
data class CreatePhotoUploadRequest(val contentType: String, val sizeBytes: Long)

@Serializable
data class PhotoUploadResponse(
    val photoId: String,
    val uploadUrl: String,
    val expiresAt: String? = null,
)

@Serializable
data class ReorderProfilePhotosRequest(val photoIds: List<String>)

enum class SignalKind(val catalogPath: String, val profilePath: String) {
    SKILLS("api/skills", "api/profiles/me/skills"),
    INTERESTS("api/interests", "api/profiles/me/interests"),
    GOALS("api/goals", "api/profiles/me/goals"),
}

fun ProfileResponse.orderedPhotos(): List<ProfilePhotoResponse> = photos.ordered()

fun List<ProfilePhotoResponse>.ordered(): List<ProfilePhotoResponse> = sortedWith(
    compareByDescending<ProfilePhotoResponse> { it.avatar }.thenBy { it.position }
)

fun ProfileResponse.studyLine(): String = listOfNotNull(
    course?.let { "$it курс" },
    faculty,
    studyProgram,
).joinToString(" · ")

fun ProfileResponse.headerSubtitle(): String? = listOfNotNull(
    username?.let { "@$it" },
    studyLine().ifBlank { null },
).joinToString("\n").ifBlank { null }
