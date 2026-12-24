package ru.itmo.nemat.weezzy

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.TestScope
import ru.itmo.nemat.weezzy.auth.AuthApi
import ru.itmo.nemat.weezzy.auth.AuthRepository
import ru.itmo.nemat.weezzy.auth.AuthUserResponse
import ru.itmo.nemat.weezzy.auth.SessionManager
import ru.itmo.nemat.weezzy.auth.StoredSession
import ru.itmo.nemat.weezzy.auth.TokenStorage
import ru.itmo.nemat.weezzy.connection.ConnectionApi
import ru.itmo.nemat.weezzy.connection.ConnectionRepository
import ru.itmo.nemat.weezzy.di.createStorageClient
import ru.itmo.nemat.weezzy.moderation.ReportApi
import ru.itmo.nemat.weezzy.moderation.ReportRepository
import ru.itmo.nemat.weezzy.network.ApiConfig
import ru.itmo.nemat.weezzy.network.createHttpClient
import ru.itmo.nemat.weezzy.notification.NotificationApi
import ru.itmo.nemat.weezzy.notification.NotificationRepository
import ru.itmo.nemat.weezzy.notification.push.PushDeviceApi
import ru.itmo.nemat.weezzy.notification.push.PushDeviceRepository
import ru.itmo.nemat.weezzy.notification.push.PushEvents
import ru.itmo.nemat.weezzy.notification.push.PushPlatform
import ru.itmo.nemat.weezzy.notification.push.PushRegistrar
import ru.itmo.nemat.weezzy.notification.push.PushTokenProvider
import ru.itmo.nemat.weezzy.profile.ObjectUploader
import ru.itmo.nemat.weezzy.profile.ProfileApi
import ru.itmo.nemat.weezzy.profile.ProfileRepository
import ru.itmo.nemat.weezzy.recommendation.RecommendationApi
import ru.itmo.nemat.weezzy.recommendation.RecommendationRepository
import ru.itmo.nemat.weezzy.team.TeamApi
import ru.itmo.nemat.weezzy.team.TeamRepository
import ru.itmo.nemat.weezzy.team.application.TeamApplicationApi
import ru.itmo.nemat.weezzy.team.application.TeamApplicationRepository
import ru.itmo.nemat.weezzy.team.recommendation.TeamRecommendationApi
import ru.itmo.nemat.weezzy.team.recommendation.TeamRecommendationRepository

class InMemoryTokenStorage(var stored: StoredSession? = null) : TokenStorage {
    override suspend fun read() = stored
    override suspend fun write(session: StoredSession) {
        stored = session
    }
    override suspend fun clear() {
        stored = null
    }
}

class FakePushTokenProvider(var token: String? = "fcm-1") : PushTokenProvider {
    override val platform = PushPlatform.ANDROID
    var failure: Exception? = null
    var hang = false
    var deletions = 0

    override suspend fun currentToken(): String? {
        if (hang) awaitCancellation()
        failure?.let { throw it }
        return token
    }

    override suspend fun deleteToken() {
        failure?.let { throw it }
        deletions++
    }
}

class RecordedRequest(val method: HttpMethod, val path: String, val body: String, val data: HttpRequestData)

class MockResponse(val status: HttpStatusCode, val body: String = "")

fun ok(body: String = "") = MockResponse(HttpStatusCode.OK, body)

fun created(body: String) = MockResponse(HttpStatusCode.Created, body)

fun noContent() = MockResponse(HttpStatusCode.NoContent)

fun fail(status: Int, message: String = "error") = MockResponse(
    HttpStatusCode.fromValue(status),
    """{"status":$status,"message":"$message"}""",
)

class MockBackend {
    val requests = mutableListOf<RecordedRequest>()
    private val routes = mutableMapOf<Pair<HttpMethod, String>, (RecordedRequest) -> MockResponse>()

    fun on(method: HttpMethod, path: String, response: (RecordedRequest) -> MockResponse) {
        routes[method to path] = response
    }

    fun on(method: HttpMethod, path: String, response: MockResponse) = on(method, path) { response }

    fun calls(method: HttpMethod, path: String) =
        requests.filter { it.method == method && it.path == path }

    val engine = MockEngine(
        MockEngineConfig().apply {
            dispatcher = Dispatchers.Main
            addHandler { request ->
                val recorded = RecordedRequest(
                    method = request.method,
                    path = request.url.encodedPath,
                    body = request.body.toByteArray().decodeToString(),
                    data = request,
                )
                requests += recorded
                val response = routes[request.method to recorded.path]?.invoke(recorded)
                    ?: fail(404, "No route for ${request.method.value} ${recorded.path}")
                respond(
                    content = response.body,
                    status = response.status,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        }
    )
}

val TEST_USER = AuthUserResponse(
    id = "7f1c2f8e-1111-2222-3333-444455556666",
    email = "student@itmo.ru",
    role = "USER",
)

const val TEST_USER_JSON =
    """{"id":"7f1c2f8e-1111-2222-3333-444455556666","email":"student@itmo.ru","role":"USER"}"""

fun tokensJson(access: String = "a1", refresh: String = "r1") =
    """{"accessToken":"$access","refreshToken":"$refresh","tokenType":"Bearer",""" +
        """"expiresIn":900,"user":$TEST_USER_JSON}"""

class TestApp(
    val backend: MockBackend = MockBackend(),
    loggedIn: Boolean = true,
    pushScope: CoroutineScope = CoroutineScope(Job()),
) {
    val storage = InMemoryTokenStorage(if (loggedIn) StoredSession("a1", "r1", TEST_USER) else null)
    val sessionManager = SessionManager(storage)
    private val client = createHttpClient(backend.engine, ApiConfig("http://api.test"), sessionManager)
    val pushTokenProvider = FakePushTokenProvider()
    val pushEvents = PushEvents()
    val pushDeviceRepository = PushDeviceRepository(PushDeviceApi(client))
    val pushRegistrar = PushRegistrar(sessionManager, pushDeviceRepository, pushTokenProvider, pushScope)
    val authRepository = AuthRepository(AuthApi(client), sessionManager, client, pushRegistrar)
    val profileRepository = ProfileRepository(
        ProfileApi(client),
        ObjectUploader(createStorageClient(backend.engine)),
    )
    val notificationRepository = NotificationRepository(NotificationApi(client))
    val recommendationRepository = RecommendationRepository(RecommendationApi(client))
    val connectionRepository = ConnectionRepository(ConnectionApi(client))
    val reportRepository = ReportRepository(ReportApi(client))
    val teamRecommendationRepository = TeamRecommendationRepository(TeamRecommendationApi(client))
    val teamApplicationRepository = TeamApplicationRepository(TeamApplicationApi(client))
    val teamRepository = TeamRepository(TeamApi(client))
}

@OptIn(ExperimentalCoroutinesApi::class)
fun runViewModelTest(block: suspend TestScope.() -> Unit): TestResult {
    Dispatchers.setMain(StandardTestDispatcher())
    return try {
        runTest { block() }
    } finally {
        Dispatchers.resetMain()
    }
}
