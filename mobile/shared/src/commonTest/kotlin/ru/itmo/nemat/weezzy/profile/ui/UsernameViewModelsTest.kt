package ru.itmo.nemat.weezzy.profile.ui

import io.ktor.http.HttpMethod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import ru.itmo.nemat.weezzy.TEST_USER
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.created
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.ok
import ru.itmo.nemat.weezzy.profile.ProfileErrors
import ru.itmo.nemat.weezzy.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class UsernameViewModelsTest {

    private val profilePath = "/api/profiles/me"
    private val availabilityPath = "/api/profiles/username-availability"

    @Test
    fun typedUsernameIsCheckedOnceAfterPause() = runViewModelTest {
        val app = TestApp()
        val viewModel = editor(app)
        availability(app, available = true)

        viewModel.onUsername("@nem")
        advanceTimeBy(200)
        viewModel.onUsername("@nemat")
        assertEquals("nemat", viewModel.state.value.username)
        assertEquals(UsernameCheck.CHECKING, viewModel.state.value.usernameCheck)
        advanceUntilIdle()

        val call = app.backend.calls(HttpMethod.Get, availabilityPath).single()
        assertEquals("nemat", call.data.url.parameters["username"])
        assertEquals(UsernameCheck.FREE, viewModel.state.value.usernameCheck)
        assertNull(viewModel.state.value.errors.username)
    }

    @Test
    fun invalidOrOwnUsernameIsNotChecked() = runViewModelTest {
        val app = TestApp()
        val viewModel = editor(app)

        viewModel.onUsername("ab")
        assertNull(viewModel.state.value.errors.username)
        viewModel.onUsername("немат")
        assertNotNull(viewModel.state.value.errors.username)
        viewModel.onUsername("x".repeat(21))
        assertNotNull(viewModel.state.value.errors.username)
        viewModel.onUsername("Old_nick")
        assertNull(viewModel.state.value.errors.username)
        advanceUntilIdle()

        assertEquals(UsernameCheck.NONE, viewModel.state.value.usernameCheck)
        assertTrue(app.backend.calls(HttpMethod.Get, availabilityPath).isEmpty())
    }

    @Test
    fun takenUsernameBlocksSavingUntilChanged() = runViewModelTest {
        val app = TestApp()
        val viewModel = editor(app)
        availability(app, available = false)

        viewModel.onUsername("nemat")
        advanceUntilIdle()
        assertEquals(ProfileErrors.USERNAME_TAKEN, viewModel.state.value.errors.username)
        viewModel.save()
        advanceUntilIdle()
        assertEquals(ProfileErrors.USERNAME_TAKEN, viewModel.state.value.errors.username)
        assertTrue(app.backend.calls(HttpMethod.Patch, profilePath).isEmpty())

        app.backend.on(HttpMethod.Patch, profilePath, ok(profileJson()))
        viewModel.onUsername("Old_nick")
        viewModel.save()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.saved)
    }

    @Test
    fun failedCheckDoesNotBlockSaving() = runViewModelTest {
        val app = TestApp()
        val viewModel = editor(app)
        app.backend.on(HttpMethod.Get, availabilityPath, fail(500))
        app.backend.on(HttpMethod.Patch, profilePath, ok(profileJson(username = "nemat")))

        viewModel.onUsername("nemat")
        advanceUntilIdle()
        assertEquals(UsernameCheck.NONE, viewModel.state.value.usernameCheck)
        assertNull(viewModel.state.value.errors.username)

        viewModel.save()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.saved)
        assertEquals("nemat", viewModel.state.value.currentUsername)
        assertTrue(patchBody(app).contains(""""username":"nemat""""))
    }

    @Test
    fun savingDuringCheckIgnoresLateAnswer() = runViewModelTest {
        val app = TestApp()
        val viewModel = editor(app)
        availability(app, available = false)
        app.backend.on(HttpMethod.Patch, profilePath, ok(profileJson(username = "nemat")))

        viewModel.onUsername("nemat")
        advanceTimeBy(100)
        viewModel.save()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.saved)
        assertNull(viewModel.state.value.errors.username)
        assertTrue(app.backend.calls(HttpMethod.Get, availabilityPath).isEmpty())
    }

    @Test
    fun unchangedUsernameIsNotSentAndCannotBeErased() = runViewModelTest {
        val app = TestApp()
        val viewModel = editor(app)
        app.backend.on(HttpMethod.Patch, profilePath, ok(profileJson()))

        viewModel.onUsername("")
        viewModel.save()
        assertNotNull(viewModel.state.value.errors.username)
        assertTrue(app.backend.calls(HttpMethod.Patch, profilePath).isEmpty())

        viewModel.onUsername("Old_nick")
        viewModel.save()
        advanceUntilIdle()
        assertFalse(patchBody(app).contains("username"))
    }

    @Test
    fun saveConflictsAreExplainedInUsernameField() = runViewModelTest {
        val app = TestApp()
        val viewModel = editor(app)
        availability(app, available = true)

        app.backend.on(
            HttpMethod.Patch,
            profilePath,
            fail(409, "Username can be changed again at: 2027-01-22T18:30:05.123"),
        )
        viewModel.onUsername("nemat")
        viewModel.save()
        advanceUntilIdle()
        assertEquals(
            "Сменить ник можно будет 22.01.2027. Пока оставьте @Old_nick",
            viewModel.state.value.errors.username,
        )
        assertNotNull(viewModel.state.value.saveError)
        assertFalse(viewModel.state.value.saved)

        app.backend.on(HttpMethod.Patch, profilePath, fail(409, "Username is not available: nemat"))
        viewModel.save()
        advanceUntilIdle()
        assertEquals(ProfileErrors.USERNAME_TAKEN, viewModel.state.value.errors.username)

        viewModel.onUsername("nemat2")
        assertNull(viewModel.state.value.errors.username)
        assertNull(viewModel.state.value.saveError)
    }

    @Test
    fun newProfileMaySkipUsernameAndShowsGeneratedOne() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Get, profilePath, fail(404, "Profile not found"))
        app.backend.on(
            HttpMethod.Post,
            "/api/profiles",
            created(profileJson(username = "user_0123456789ab")),
        )
        val viewModel = DetailsViewModel(app.profileRepository)
        advanceUntilIdle()
        viewModel.onDisplayName("Студент")
        viewModel.onBio("Пишу код")
        viewModel.onTelegram("itmo_student")
        viewModel.onFaculty("ФИТиП")
        viewModel.onStudyProgram("ПИиКТ")
        viewModel.onCourse(2)

        viewModel.save()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.saved)
        assertEquals("user_0123456789ab", viewModel.state.value.username)
        val body = app.backend.calls(HttpMethod.Post, "/api/profiles").single().body
        assertFalse(body.contains("username"))
    }

    @Test
    fun searchFindsPersonByNormalizedUsername() = runViewModelTest {
        val app = TestApp()
        val viewModel = searchModel(app)
        app.backend.on(HttpMethod.Get, "/api/profiles/by-username/Sasha", ok(profileJson("Sasha")))

        viewModel.search()
        assertNotNull(viewModel.state.value.inputError)
        viewModel.onUsername(" @Sasha ")
        assertNull(viewModel.state.value.inputError)
        viewModel.search()
        viewModel.search()
        advanceUntilIdle()

        val found = assertIs<UserSearchResult.Found>(viewModel.state.value.result)
        assertEquals("Sasha", found.profile.username)
        assertEquals(1, app.backend.requests.size)

        viewModel.onUsername("Sash")
        assertNull(viewModel.state.value.result)
    }

    @Test
    fun searchExplainsMissingPersonOwnUsernameAndErrors() = runViewModelTest {
        val app = TestApp()
        val viewModel = searchModel(app)
        val path = "/api/profiles/by-username/nemat"

        app.backend.on(HttpMethod.Get, path, fail(404, "Profile not found: @nemat"))
        viewModel.onUsername("nemat")
        viewModel.search()
        advanceUntilIdle()
        assertEquals(UserSearchResult.NotFound, viewModel.state.value.result)

        app.backend.on(HttpMethod.Get, path, ok(profileJson("nemat", userId = TEST_USER.id)))
        viewModel.search()
        advanceUntilIdle()
        assertEquals(UserSearchResult.Self, viewModel.state.value.result)

        app.backend.on(HttpMethod.Get, path, fail(500))
        viewModel.onUsername("nema")
        viewModel.onUsername("nemat")
        viewModel.search()
        advanceUntilIdle()
        assertNull(viewModel.state.value.result)
        assertNotNull(viewModel.state.value.error)
        assertFalse(viewModel.state.value.searching)
    }

    @Test
    fun editingQueryCancelsRunningSearch() = runViewModelTest {
        val app = TestApp()
        val viewModel = searchModel(app)
        app.backend.on(HttpMethod.Get, "/api/profiles/by-username/Sasha", ok(profileJson("Sasha")))

        viewModel.onUsername("Sasha")
        viewModel.search()
        viewModel.onUsername("Sasha2")
        advanceUntilIdle()

        assertFalse(viewModel.state.value.searching)
        assertNull(viewModel.state.value.result)
    }

    @Test
    fun returningToSearchDropsPersonWhoBecameUnavailable() = runViewModelTest {
        val app = TestApp()
        val viewModel = searchModel(app)
        val path = "/api/profiles/by-username/Sasha"
        app.backend.on(HttpMethod.Get, path, ok(profileJson("Sasha")))

        viewModel.refresh()
        advanceUntilIdle()
        assertTrue(app.backend.requests.isEmpty())
        viewModel.onUsername("Sasha")
        viewModel.search()
        advanceUntilIdle()

        app.backend.on(HttpMethod.Get, path, fail(404))
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(UserSearchResult.NotFound, viewModel.state.value.result)
    }

    private fun TestScope.editor(app: TestApp): DetailsViewModel {
        app.backend.on(HttpMethod.Get, profilePath, ok(profileJson()))
        val viewModel = DetailsViewModel(app.profileRepository)
        advanceUntilIdle()
        assertEquals("Old_nick", viewModel.state.value.username)
        return viewModel
    }

    private suspend fun TestScope.searchModel(app: TestApp): UserSearchViewModel {
        app.sessionManager.restore()
        runCurrent()
        return UserSearchViewModel(app.profileRepository, app.sessionManager)
    }

    private fun availability(app: TestApp, available: Boolean) = app.backend.on(
        HttpMethod.Get,
        availabilityPath,
        ok("""{"username":"nemat","available":$available}"""),
    )

    private fun patchBody(app: TestApp) =
        app.backend.calls(HttpMethod.Patch, profilePath).single().body

    private fun profileJson(username: String = "Old_nick", userId: String = "u2") =
        """{"id":"p1","displayName":"Студент","username":"$username","bio":"Пишу код",""" +
            """"telegram":"itmo_student","faculty":"ФИТиП","studyProgram":"ПИиКТ","course":3,""" +
            """"status":"DRAFT","userId":"$userId","deleted":false,"photos":[]}"""
}
