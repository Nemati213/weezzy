package ru.itmo.nemat.weezzy.profile

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType

class ProfileApi(private val client: HttpClient) {

    suspend fun onboarding(): OnboardingResponse = client.get("api/onboarding/me").body()

    suspend fun myProfile(): ProfileResponse = client.get("api/profiles/me").body()

    suspend fun profile(profileId: String): ProfileResponse =
        client.get("api/profiles/$profileId").body()

    suspend fun profileByUsername(username: String): ProfileResponse =
        client.get("api/profiles/by-username/$username").body()

    suspend fun usernameAvailability(username: String): UsernameAvailabilityResponse =
        client.get("api/profiles/username-availability") {
            parameter("username", username)
        }.body()

    suspend fun create(request: CreateProfileRequest): ProfileResponse =
        client.post("api/profiles") { setBody(request) }.body()

    suspend fun update(request: UpdateProfileRequest): ProfileResponse =
        client.patch("api/profiles/me") { setBody(request) }.body()

    suspend fun catalogPage(kind: SignalKind, page: Int, size: Int): PageResponse<CatalogItem> =
        client.get(kind.catalogPath) {
            parameter("page", page)
            parameter("size", size)
        }.body()

    suspend fun mySignals(kind: SignalKind): List<CatalogItem> =
        client.get(kind.profilePath).body()

    suspend fun addSignal(kind: SignalKind, id: String) {
        client.post("${kind.profilePath}/$id")
    }

    suspend fun removeSignal(kind: SignalKind, id: String) {
        client.delete("${kind.profilePath}/$id")
    }

    suspend fun photos(): List<ProfilePhotoResponse> =
        client.get(PHOTOS).body()

    suspend fun createUpload(request: CreatePhotoUploadRequest): PhotoUploadResponse =
        client.post("$PHOTOS/uploads") { setBody(request) }.body()

    suspend fun confirmUpload(photoId: String): ProfilePhotoResponse =
        client.post("$PHOTOS/$photoId/confirm").body()

    suspend fun setAvatar(photoId: String): ProfilePhotoResponse =
        client.put("$PHOTOS/$photoId/avatar").body()

    suspend fun deletePhoto(photoId: String) {
        client.delete("$PHOTOS/$photoId")
    }

    private companion object {
        const val PHOTOS = "api/profiles/me/photos"
    }
}

class ObjectUploader(private val client: HttpClient) {

    suspend fun upload(url: String, bytes: ByteArray, contentType: String) {
        client.put(url) {
            contentType(ContentType.parse(contentType))
            setBody(bytes)
        }
    }
}
