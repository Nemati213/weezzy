package ru.itmo.nemat.weezzy.profile

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import ru.itmo.nemat.weezzy.InMemoryTokenStorage
import ru.itmo.nemat.weezzy.auth.AuthUserResponse
import ru.itmo.nemat.weezzy.auth.SessionManager
import ru.itmo.nemat.weezzy.auth.StoredSession
import ru.itmo.nemat.weezzy.di.createStorageClient
import ru.itmo.nemat.weezzy.network.ApiConfig
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.network.createHttpClient
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProfileRepositoryTest {

    private class Recorded(val request: HttpRequestData, val body: ByteArray)

    private class Fixture(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ) {
        val requests = mutableListOf<Recorded>()
        private val engine = MockEngine { request ->
            requests += Recorded(request, request.body.toByteArray())
            handler(request)
        }
        private val sessionManager = SessionManager(
            InMemoryTokenStorage(
                StoredSession("access", "refresh", AuthUserResponse("u1", "s@itmo.ru", "USER"))
            )
        )
        val repository = ProfileRepository(
            ProfileApi(createHttpClient(engine, ApiConfig("http://api.test"), sessionManager)),
            ObjectUploader(createStorageClient(engine)),
        )

        fun paths() = requests.map { "${it.request.method.value} ${it.request.url.encodedPath}" }
    }

    @Test
    fun photoIsUploadedToPresignedUrlWithoutAccessTokenAndConfirmed() = runTest {
        val bytes = ByteArray(1234) { it.toByte() }
        val fixture = Fixture { request ->
            when (request.url.encodedPath) {
                "/api/profiles/me/photos/uploads" -> json(
                    """{"photoId":"ph1","uploadUrl":"http://storage.test/bucket/key?X-Amz-Signature=abc","expiresAt":null}""",
                    HttpStatusCode.Created,
                )
                "/bucket/key" -> respond("", HttpStatusCode.OK)
                "/api/profiles/me/photos/ph1/confirm" -> json(PHOTO_JSON)
                else -> respond("", HttpStatusCode.NotFound)
            }
        }

        val photo = fixture.repository.uploadPhoto(PickedImage(bytes, "image/jpeg")).getOrThrow()

        assertEquals("ph1", photo.id)
        assertEquals(
            listOf(
                "POST /api/profiles/me/photos/uploads",
                "PUT /bucket/key",
                "POST /api/profiles/me/photos/ph1/confirm",
            ),
            fixture.paths(),
        )
        val create = fixture.requests[0]
        assertEquals(
            """{"contentType":"image/jpeg","sizeBytes":1234}""",
            create.body.decodeToString(),
        )
        assertEquals("Bearer access", create.request.headers[HttpHeaders.Authorization])
        val put = fixture.requests[1]
        assertEquals("storage.test", put.request.url.host)
        assertEquals("abc", put.request.url.parameters["X-Amz-Signature"])
        assertNull(put.request.headers[HttpHeaders.Authorization])
        assertEquals("image/jpeg", put.request.body.contentType?.toString())
        assertContentEquals(bytes, put.body)
    }

    @Test
    fun failedStorageUploadIsNotConfirmed() = runTest {
        val fixture = Fixture { request ->
            when (request.url.encodedPath) {
                "/api/profiles/me/photos/uploads" -> json(
                    """{"photoId":"ph1","uploadUrl":"http://storage.test/bucket/key"}""",
                    HttpStatusCode.Created,
                )
                else -> respond("<Error/>", HttpStatusCode.Forbidden)
            }
        }

        val error = fixture.repository.uploadPhoto(PickedImage(ByteArray(10), "image/jpeg"))
            .exceptionOrNull()

        assertEquals(403, assertIs<AppError.Http>(error).status)
        assertTrue(fixture.paths().none { it.endsWith("/confirm") })
    }

    @Test
    fun catalogLoadsAllPagesOnceAndIsCached() = runTest {
        val fixture = Fixture { request ->
            val page = request.url.parameters["page"]!!.toInt()
            json(
                """{"content":[{"id":"s$page","name":"Skill $page"}],"page":$page,"size":100,""" +
                    """"totalElements":2,"totalPages":2,"hasNext":${page == 0},"hasPrevious":${page > 0}}""",
            )
        }

        val first = fixture.repository.catalog(SignalKind.SKILLS).getOrThrow()
        val second = fixture.repository.catalog(SignalKind.SKILLS).getOrThrow()

        assertEquals(listOf("s0", "s1"), first.map { it.id })
        assertEquals(first, second)
        assertEquals(2, fixture.requests.size)
        assertEquals("100", fixture.requests[0].request.url.parameters["size"])
    }

    @Test
    fun addingExistingAndRemovingMissingSignalAreIdempotent() = runTest {
        val fixture = Fixture { request ->
            when (request.method) {
                HttpMethod.Post -> error(HttpStatusCode.Conflict)
                HttpMethod.Delete -> error(HttpStatusCode.NotFound)
                else -> error(HttpStatusCode.BadRequest)
            }
        }

        assertTrue(fixture.repository.addSignal(SignalKind.GOALS, "g1").isSuccess)
        assertTrue(fixture.repository.removeSignal(SignalKind.GOALS, "g1").isSuccess)
        assertEquals(
            listOf("POST /api/profiles/me/goals/g1", "DELETE /api/profiles/me/goals/g1"),
            fixture.paths(),
        )
    }

    @Test
    fun missingProfileIsReportedAsNull() = runTest {
        val fixture = Fixture { error(HttpStatusCode.NotFound) }

        assertNull(fixture.repository.myProfile().getOrThrow())
    }

    @Test
    fun activationSendsOnlyStatus() = runTest {
        val fixture = Fixture { request ->
            if (request.method == HttpMethod.Patch) json(PROFILE_JSON) else error(HttpStatusCode.NotFound)
        }

        fixture.repository.activate().getOrThrow()

        assertEquals("""{"status":"ACTIVE"}""", fixture.requests.single().body.decodeToString())
    }

    private companion object {
        const val PHOTO_JSON =
            """{"id":"ph1","downloadUrl":"http://storage.test/bucket/key?get","contentType":"image/jpeg",""" +
                """"sizeBytes":1234,"position":0,"avatar":true}"""
        const val PROFILE_JSON =
            """{"id":"p1","displayName":"Студент","status":"ACTIVE","deleted":false,"photos":[]}"""

        fun MockRequestHandleScope.json(content: String, status: HttpStatusCode = HttpStatusCode.OK) =
            respond(content, status, headersOf(HttpHeaders.ContentType, "application/json"))

        fun MockRequestHandleScope.error(status: HttpStatusCode) =
            json("""{"status":${status.value},"message":"error"}""", status)
    }
}
