package nu.vandael.minnodo.data.api

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import nu.vandael.minnodo.data.FakeServer
import okhttp3.Credentials
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The API client and Login Flow v2 against a fake server (docs/api.md). */
class ApiTest {
    private val server = FakeServer()
    private val http = minnodoHttpClient("Minnodo Test (Android)")
    private val api = MinnodoApi(http, server.loginFor("secret"))

    @After
    fun closeServer() = server.close()

    @Test
    fun `sends the OCS headers, the app password and the user agent`() = runBlocking {
        api.changes("")
        val headers = server.headers.single()
        assertEquals("true", headers["OCS-APIRequest"])
        assertEquals("application/json", headers["Accept"])
        assertEquals(Credentials.basic("anna", "secret"), headers["Authorization"])
        assertEquals("Minnodo Test (Android)", headers["User-Agent"])
    }

    @Test
    fun `reads the capabilities, and none without Minnodo`() = runBlocking {
        assertEquals(5, api.capabilities()?.pollInterval)
        server.capabilities = null
        assertNull(api.capabilities())
    }

    @Test
    fun `reads the user`() = runBlocking {
        assertEquals(User("anna", "Anna"), api.user())
    }

    @Test
    fun `reads who has a list`() = runBlocking {
        server.listUsers["l1"] = listOf(ListUser("anna", "Anna", "owner"), ListUser("bram", "Bram"))
        assertEquals(listOf(ListUser("anna", "Anna", "owner"), ListUser("bram", "Bram", "member")), api.listUsers("l1"))
        assertEquals(404, assertThrows<HttpException> { api.listUsers("l2") }.status)
    }

    @Test
    fun `turns error statuses into exceptions`() = runBlocking {
        server.status = 401
        assertThrows<UnauthorizedException> { api.changes("") }
        server.status = 500
        assertEquals(500, assertThrows<HttpException> { api.changes("") }.status)
    }

    @Test
    fun `refuses an answer it cannot read`() = runBlocking {
        MockWebServer().use { other ->
            other.start()
            other.enqueue(MockResponse(code = 200, body = "<html>Not Nextcloud</html>"))
            val login = Login(other.url("/").toString().trimEnd('/'), "anna", "secret")
            assertThrows<BadResponseException> { MinnodoApi(http, login).changes("") }
        }
        Unit
    }

    @Test
    fun `logs in with Login Flow v2`() = runBlocking {
        val flow = LoginFlow(http)
        val start = flow.start(server.address)
        assertEquals("${server.address}/login/v2/flow/token", start.login)
        assertNull(flow.poll(start))
        server.login = server.loginFor("app-password")
        val login = flow.poll(start)
        assertEquals(server.address, login?.server)
        assertEquals("anna", login?.loginName)
        assertEquals("app-password", login?.appPassword)
    }

    @Test
    fun `makes an address of what the user typed`() {
        assertEquals("https://cloud.example.com", LoginFlow.serverAddress(" cloud.example.com "))
        assertEquals("https://example.com/nextcloud", LoginFlow.serverAddress("https://example.com/nextcloud/"))
        assertEquals("http://10.0.2.2:8081", LoginFlow.serverAddress("http://10.0.2.2:8081"))
        assertNull(LoginFlow.serverAddress(""))
        assertNull(LoginFlow.serverAddress("not an address"))
        assertNull(LoginFlow.serverAddress("ftp://example.com"))
    }

    private suspend inline fun <reified T : Throwable> assertThrows(block: suspend () -> Unit): T {
        try {
            block()
        } catch (e: Throwable) {
            assertTrue("Expected ${T::class.simpleName}, got $e", e is T)
            return e as T
        }
        fail("Expected ${T::class.simpleName}")
        throw AssertionError()
    }
}
