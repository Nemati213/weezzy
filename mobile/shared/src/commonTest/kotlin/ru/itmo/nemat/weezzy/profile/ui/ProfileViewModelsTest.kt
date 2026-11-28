package ru.itmo.nemat.weezzy.profile.ui

import io.ktor.http.HttpMethod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.created
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.noContent
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.onboarding.OnboardingViewModel
import ru.itmo.nemat.weezzy.onboarding.WizardStep
import ru.itmo.nemat.weezzy.profile.PickedImage
import ru.itmo.nemat.weezzy.profile.ProfileRepository
import ru.itmo.nemat.weezzy.profile.SignalKind
import ru.itmo.nemat.weezzy.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelsTest {

    private val onboardingPath = "/api/onboarding/me"
    private val profilePath = "/api/profiles/me"
    private val photosPath = "/api/profiles/me/photos"

    @Test
    fun wizardStartsAtFirstMissingStepAndNavigates() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, onboardingPath, ok(onboarding("SKILLS", "GOALS", "ACTIVATION")))
        val viewModel = OnboardingViewModel(app.profileRepository)
        advanceUntilIdle()

        assertEquals(WizardStep.SKILLS, viewModel.state.value.step)
        assertTrue(viewModel.state.value.isDone(WizardStep.PHOTOS))
        assertFalse(viewModel.state.value.isDone(WizardStep.GOALS))

        viewModel.next()
        advanceUntilIdle()
        assertEquals(WizardStep.INTERESTS, viewModel.state.value.step)
        assertEquals(2, app.backend.calls(HttpMethod.Get, onboardingPath).size)

        assertTrue(viewModel.back())
        assertEquals(WizardStep.SKILLS, viewModel.state.value.step)
        viewModel.goTo(WizardStep.DETAILS)
        assertFalse(viewModel.back())
    }

    @Test
    fun wizardWithoutProfileStartsWithDetails() = runViewModelTest {
        val app = TestApp()
        app.backend.on(
            HttpMethod.Get,
            onboardingPath,
            ok("""{"progress":0,"activationAllowed":false,"missingSteps":["PROFILE_DETAILS","SKILLS"]}"""),
        )
        val viewModel = OnboardingViewModel(app.profileRepository)
        advanceUntilIdle()

        assertEquals(WizardStep.DETAILS, viewModel.state.value.step)
    }

    @Test
    fun rejectedActivationRefreshesChecklist() = runViewModelTest {
        val app = TestApp()
        var missing = arrayOf("ACTIVATION")
        app.backend.on(HttpMethod.Get, onboardingPath) { ok(onboarding(*missing)) }
        app.backend.on(HttpMethod.Patch, profilePath, fail(409, "Profile cannot be activated"))
        val viewModel = OnboardingViewModel(app.profileRepository)
        advanceUntilIdle()
        assertEquals(WizardStep.ACTIVATION, viewModel.state.value.step)

        missing = arrayOf("PHOTOS", "ACTIVATION")
        viewModel.activate()
        advanceUntilIdle()

        assertFalse(viewModel.state.value.activated)
        assertFalse(viewModel.state.value.isDone(WizardStep.PHOTOS))
        assertNotNull(viewModel.state.value.activationError)
        assertEquals(
            """{"status":"ACTIVE"}""",
            app.backend.calls(HttpMethod.Patch, profilePath).single().body,
        )
    }

    @Test
    fun successfulActivationFinishesWizard() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, onboardingPath, ok(onboarding("ACTIVATION", allowed = true)))
        app.backend.on(HttpMethod.Patch, profilePath, ok(PROFILE_JSON))
        val viewModel = OnboardingViewModel(app.profileRepository)
        advanceUntilIdle()

        viewModel.activate()
        viewModel.activate()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.activated)
        assertEquals(1, app.backend.calls(HttpMethod.Patch, profilePath).size)
    }

    @Test
    fun detailsCreateProfileWhenMissing() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, profilePath, fail(404, "Profile not found"))
        app.backend.on(HttpMethod.Post, "/api/profiles", created(PROFILE_JSON))
        val viewModel = DetailsViewModel(app.profileRepository)
        advanceUntilIdle()
        assertFalse(viewModel.state.value.profileExists)

        viewModel.save()
        advanceUntilIdle()
        val errors = viewModel.state.value.errors
        assertNotNull(errors.displayName)
        assertNotNull(errors.telegram)
        assertNotNull(errors.course)
        assertTrue(app.backend.calls(HttpMethod.Post, "/api/profiles").isEmpty())

        fillDetails(viewModel, telegram = "https://t.me/itmo_student")
        viewModel.save()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.saved)
        assertTrue(viewModel.state.value.profileExists)
        assertEquals(
            """{"displayName":"Студент","bio":"Пишу код","telegram":"itmo_student",""" +
                """"faculty":"ФИТиП","studyProgram":"ПИиКТ","course":2}""",
            app.backend.calls(HttpMethod.Post, "/api/profiles").single().body,
        )
        viewModel.onSavedHandled()
        assertFalse(viewModel.state.value.saved)
    }

    @Test
    fun detailsUpdateExistingProfile() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, profilePath, ok(PROFILE_JSON))
        app.backend.on(HttpMethod.Patch, profilePath, ok(PROFILE_JSON))
        val viewModel = DetailsViewModel(app.profileRepository)
        advanceUntilIdle()

        assertTrue(viewModel.state.value.profileExists)
        assertEquals("itmo_student", viewModel.state.value.telegram)
        assertEquals(3, viewModel.state.value.course)

        viewModel.onBio("  Новый текст  ")
        viewModel.save()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.saved)
        val body = app.backend.calls(HttpMethod.Patch, profilePath).single().body
        assertTrue(body.contains(""""bio":"Новый текст""""))
        assertFalse(body.contains("status"))
    }

    @Test
    fun signalsAreLoadedAndFiltered() = runViewModelTest {
        val app = TestApp()
        signalRoutes(app)
        val viewModel = SignalsViewModel(SignalKind.SKILLS, app.profileRepository)
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals(listOf("s2"), state.selected.keys.toList())
        assertEquals(listOf("s1", "s3"), state.visibleItems.map { it.id })
        viewModel.onQuery("KOT")
        assertEquals(listOf("s3"), viewModel.state.value.visibleItems.map { it.id })
    }

    @Test
    fun selectingSignalIsSavedImmediately() = runViewModelTest {
        val app = TestApp()
        signalRoutes(app)
        app.backend.on(HttpMethod.Post, "/api/profiles/me/skills/s1", created("{}"))
        val viewModel = SignalsViewModel(SignalKind.SKILLS, app.profileRepository)
        advanceUntilIdle()
        val java = viewModel.state.value.catalog.first { it.id == "s1" }

        viewModel.toggle(java)
        assertTrue("s1" in viewModel.state.value.selected)
        assertTrue("s1" in viewModel.state.value.pendingIds)
        viewModel.toggle(java)
        advanceUntilIdle()

        assertTrue("s1" in viewModel.state.value.selected)
        assertTrue(viewModel.state.value.pendingIds.isEmpty())
        assertTrue(viewModel.state.value.changed)
        assertEquals(1, app.backend.calls(HttpMethod.Post, "/api/profiles/me/skills/s1").size)
    }

    @Test
    fun failedSignalChangeIsRolledBack() = runViewModelTest {
        val app = TestApp()
        signalRoutes(app)
        app.backend.on(HttpMethod.Delete, "/api/profiles/me/skills/s2", fail(500))
        val viewModel = SignalsViewModel(SignalKind.SKILLS, app.profileRepository)
        advanceUntilIdle()
        val selected = viewModel.state.value.selected.getValue("s2")

        viewModel.toggle(selected)
        assertFalse("s2" in viewModel.state.value.selected)
        advanceUntilIdle()

        assertTrue("s2" in viewModel.state.value.selected)
        assertNotNull(viewModel.state.value.error)
        assertFalse(viewModel.state.value.changed)
    }

    @Test
    fun photoUploadReloadsGallery() = runViewModelTest {
        val app = TestApp()
        var photos = "[]"
        app.backend.on(HttpMethod.Get, photosPath) { ok(photos) }
        app.backend.on(
            HttpMethod.Post,
            "$photosPath/uploads",
            created("""{"photoId":"ph1","uploadUrl":"http://storage.test/bucket/key"}"""),
        )
        app.backend.on(HttpMethod.Put, "/bucket/key", ok())
        app.backend.on(HttpMethod.Post, "$photosPath/ph1/confirm") {
            photos = "[$PHOTO_JSON]"
            ok(PHOTO_JSON)
        }
        val viewModel = PhotosViewModel(app.profileRepository)
        advanceUntilIdle()
        assertTrue(viewModel.state.value.photos.isEmpty())

        viewModel.onPicked(Result.success(PickedImage(ByteArray(100), "image/jpeg")))
        assertTrue(viewModel.state.value.uploading)
        advanceUntilIdle()

        assertFalse(viewModel.state.value.uploading)
        assertEquals(listOf("ph1"), viewModel.state.value.photos.map { it.id })
        assertTrue(viewModel.state.value.changed)
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun tooLargeOrBrokenImageIsRejectedLocally() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, photosPath, ok("[]"))
        val viewModel = PhotosViewModel(app.profileRepository)
        advanceUntilIdle()

        val huge = ByteArray((ProfileRepository.MAX_PHOTO_BYTES + 1).toInt())
        viewModel.onPicked(Result.success(PickedImage(huge, "image/jpeg")))
        assertNotNull(viewModel.state.value.error)
        viewModel.onPicked(Result.failure(IllegalStateException("decode failed")))
        assertNotNull(viewModel.state.value.error)
        advanceUntilIdle()

        assertTrue(app.backend.calls(HttpMethod.Post, "$photosPath/uploads").isEmpty())
    }

    @Test
    fun photoLimitErrorIsExplained() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, photosPath, ok("[]"))
        app.backend.on(HttpMethod.Post, "$photosPath/uploads", fail(409, "Profile photo limit exceeded"))
        val viewModel = PhotosViewModel(app.profileRepository)
        advanceUntilIdle()

        viewModel.onPicked(Result.success(PickedImage(ByteArray(10), "image/jpeg")))
        advanceUntilIdle()

        assertEquals("Можно загрузить не больше 6 фото", viewModel.state.value.error)
        assertFalse(viewModel.state.value.uploading)
    }

    @Test
    fun deletingPhotoReloadsGallery() = runViewModelTest {
        val app = TestApp()
        var photos = "[$PHOTO_JSON]"
        app.backend.on(HttpMethod.Get, photosPath) { ok(photos) }
        app.backend.on(HttpMethod.Delete, "$photosPath/ph1") {
            photos = "[]"
            noContent()
        }
        val viewModel = PhotosViewModel(app.profileRepository)
        advanceUntilIdle()

        viewModel.delete("ph1")
        assertEquals("ph1", viewModel.state.value.busyPhotoId)
        advanceUntilIdle()

        assertTrue(viewModel.state.value.photos.isEmpty())
        assertNull(viewModel.state.value.busyPhotoId)
    }

    private fun fillDetails(viewModel: DetailsViewModel, telegram: String) {
        viewModel.onDisplayName(" Студент ")
        viewModel.onBio("Пишу код")
        viewModel.onTelegram(telegram)
        viewModel.onFaculty("ФИТиП")
        viewModel.onStudyProgram("ПИиКТ")
        viewModel.onCourse(2)
    }

    private fun signalRoutes(app: TestApp) {
        app.backend.on(
            HttpMethod.Get,
            "/api/skills",
            ok(
                """{"content":[{"id":"s1","name":"Java"},{"id":"s2","name":"Python"},""" +
                    """{"id":"s3","name":"Kotlin"}],"page":0,"size":100,"totalElements":3,""" +
                    """"totalPages":1,"hasNext":false,"hasPrevious":false}""",
            ),
        )
        app.backend.on(HttpMethod.Get, "/api/profiles/me/skills", ok("""[{"id":"s2","name":"Python"}]"""))
    }

    private companion object {
        const val PROFILE_JSON =
            """{"id":"p1","displayName":"Студент","bio":"Пишу код","telegram":"itmo_student",""" +
                """"faculty":"ФИТиП","studyProgram":"ПИиКТ","course":3,"status":"DRAFT",""" +
                """"deleted":false,"photos":[]}"""
        const val PHOTO_JSON =
            """{"id":"ph1","downloadUrl":"http://storage.test/bucket/key?get","contentType":"image/jpeg",""" +
                """"sizeBytes":100,"position":0,"avatar":true}"""

        fun onboarding(vararg missing: String, allowed: Boolean = false): String =
            """{"profileId":"p1","profileStatus":"DRAFT","progress":50,""" +
                """"activationAllowed":$allowed,"missingSteps":[""" +
                missing.joinToString(",") { "\"$it\"" } + "]}"
    }
}
