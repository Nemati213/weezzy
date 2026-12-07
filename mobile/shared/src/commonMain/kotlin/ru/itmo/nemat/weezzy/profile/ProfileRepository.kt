package ru.itmo.nemat.weezzy.profile

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.network.apiCall
import ru.itmo.nemat.weezzy.network.toAppError

class PickedImage(val bytes: ByteArray, val contentType: String)

data class ProfileDetails(
    val displayName: String,
    val bio: String,
    val telegram: String,
    val faculty: String,
    val studyProgram: String,
    val course: Int,
)

class ProfileRepository(
    private val api: ProfileApi,
    private val uploader: ObjectUploader,
) {
    private val catalogMutex = Mutex()
    private val catalogs = mutableMapOf<SignalKind, List<CatalogItem>>()

    suspend fun onboarding(): Result<OnboardingResponse> = apiCall { api.onboarding() }

    suspend fun myProfile(): Result<ProfileResponse?> = try {
        Result.success(api.myProfile())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        val error = e.toAppError()
        if (error is AppError.Http && error.status == 404) {
            Result.success(null)
        } else {
            Result.failure(error)
        }
    }

    suspend fun profile(profileId: String): Result<ProfileResponse> =
        apiCall { api.profile(profileId) }

    suspend fun saveDetails(details: ProfileDetails, profileExists: Boolean): Result<ProfileResponse> =
        apiCall {
            if (profileExists) {
                api.update(
                    UpdateProfileRequest(
                        displayName = details.displayName,
                        bio = details.bio,
                        telegram = details.telegram,
                        faculty = details.faculty,
                        studyProgram = details.studyProgram,
                        course = details.course,
                    )
                )
            } else {
                api.create(
                    CreateProfileRequest(
                        displayName = details.displayName,
                        bio = details.bio,
                        telegram = details.telegram,
                        faculty = details.faculty,
                        studyProgram = details.studyProgram,
                        course = details.course,
                    )
                )
            }
        }

    suspend fun activate(): Result<ProfileResponse> =
        apiCall { api.update(UpdateProfileRequest(status = ProfileStatus.ACTIVE)) }

    suspend fun catalog(kind: SignalKind, refresh: Boolean = false): Result<List<CatalogItem>> =
        apiCall {
            catalogMutex.withLock {
                if (!refresh) catalogs[kind]?.let { return@withLock it }
                val items = mutableListOf<CatalogItem>()
                var page = 0
                do {
                    val response = api.catalogPage(kind, page, CATALOG_PAGE_SIZE)
                    items += response.content
                    page++
                } while (response.hasNext && page < CATALOG_MAX_PAGES)
                items.toList().also { catalogs[kind] = it }
            }
        }

    suspend fun mySignals(kind: SignalKind): Result<List<CatalogItem>> =
        apiCall { api.mySignals(kind) }

    suspend fun addSignal(kind: SignalKind, id: String): Result<Unit> =
        ignoringStatus(409) { api.addSignal(kind, id) }

    suspend fun removeSignal(kind: SignalKind, id: String): Result<Unit> =
        ignoringStatus(404) { api.removeSignal(kind, id) }

    suspend fun photos(): Result<List<ProfilePhotoResponse>> =
        apiCall { api.photos().sortedBy { it.position } }

    suspend fun uploadPhoto(image: PickedImage): Result<ProfilePhotoResponse> = apiCall {
        val upload = api.createUpload(
            CreatePhotoUploadRequest(image.contentType, image.bytes.size.toLong())
        )
        uploader.upload(upload.uploadUrl, image.bytes, image.contentType)
        api.confirmUpload(upload.photoId)
    }

    suspend fun setAvatar(photoId: String): Result<Unit> =
        apiCall { api.setAvatar(photoId) }.map { }

    suspend fun deletePhoto(photoId: String): Result<Unit> =
        ignoringStatus(404) { api.deletePhoto(photoId) }

    private suspend fun ignoringStatus(status: Int, block: suspend () -> Unit): Result<Unit> {
        val result = apiCall { block() }
        val error = result.exceptionOrNull()
        return if (error is AppError.Http && error.status == status) Result.success(Unit) else result
    }

    companion object {
        const val MAX_PHOTOS = 6
        const val MAX_PHOTO_BYTES = 10L * 1024 * 1024
        private const val CATALOG_PAGE_SIZE = 100
        private const val CATALOG_MAX_PAGES = 50
    }
}
