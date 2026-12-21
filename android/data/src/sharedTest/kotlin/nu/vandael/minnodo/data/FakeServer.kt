package nu.vandael.minnodo.data

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import kotlinx.serialization.builtins.ListSerializer
import nu.vandael.minnodo.data.api.Invite
import nu.vandael.minnodo.data.api.ListUser
import nu.vandael.minnodo.data.api.Login
import nu.vandael.minnodo.data.api.Sharee
import nu.vandael.minnodo.model.Changes
import nu.vandael.minnodo.model.MinnodoJson
import nu.vandael.minnodo.model.Mutation
import nu.vandael.minnodo.model.Snapshot
import okhttp3.Headers
import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList

/**
 * A Nextcloud with Minnodo, as far as the app talks to it, for the tests. It answers each
 * `GET /sync` with the next page queued, or with nothing new.
 */
class FakeServer : Closeable {
    private val server = MockWebServer()

    /** The pages that `GET /sync` returns, in order. */
    val pages = ConcurrentLinkedQueue<Changes>()

    /**
     * Pages that join [pages] once the app has made its next change: a batch, or a call such as
     * sharing a list. They are what the server keeps of it. The app forgets what it sent once a
     * sync has brought back the server's rows (docs/sync.md#sending-changes), so without these a
     * change would go back to what it was.
     */
    val kept = ConcurrentLinkedQueue<Changes>()

    /**
     * What the server keeps of each batch, made from the batch, besides [kept]: for rows whose IDs
     * the app makes, such as a task it adds, which a test cannot write down beforehand. Null keeps
     * nothing.
     */
    @Volatile
    var keptOf: (List<Mutation>) -> Changes? = { null }

    /** The statuses that each `POST /sync` returns per mutation; `applied` when none are queued. */
    val results = ConcurrentLinkedQueue<List<String>>()

    /** The snapshots of lists; a list without one gets 404. */
    val snapshots = ConcurrentHashMap<String, Snapshot>()

    /** Who has each list, for `GET /lists/{listId}/users`; a list without them gets 404. */
    val listUsers = ConcurrentHashMap<String, List<ListUser>>()

    /** What `GET /sharees` finds, whatever is searched. */
    @Volatile
    var sharees: List<Sharee> = emptyList()

    /** The invite links by their token; another token gets 404. */
    val invites = ConcurrentHashMap<String, Invite>()

    /** The statuses that uploads get, in order; 200 when none are queued. */
    val uploadStatuses = ConcurrentLinkedQueue<Int>()

    /** The files that `GET /attachments/{id}/content` returns, by attachment ID; another gets 404. */
    val files = ConcurrentHashMap<String, ByteArray>()

    /** The batches the app sent. */
    val batches = CopyOnWriteArrayList<List<Mutation>>()

    /** The device IDs of the batches. */
    val deviceIds = CopyOnWriteArrayList<String>()

    /** The cursors of the `GET /sync` requests. */
    val cursors = CopyOnWriteArrayList<String>()

    /** Every request, as `METHOD /path`. */
    val requests = CopyOnWriteArrayList<String>()

    /** The body of every request, at the index of the request in [requests]; empty when it has none. */
    val bodies = CopyOnWriteArrayList<String>()

    /** The body of the first request [request], as in [requests]; null when there was none. */
    fun bodyOf(request: String): String? = synchronized(requests) { requests.indexOf(request).takeIf { it >= 0 }?.let(bodies::get) }

    /** The headers of every request. */
    val headers = CopyOnWriteArrayList<Headers>()

    /** When set, every request to the API gets this status. */
    @Volatile
    var status: Int? = null

    /** When set, `GET /sync` gets this status. */
    @Volatile
    var pullStatus: Int? = null

    /** Minnodo's capabilities; null as if Minnodo were not installed. */
    @Volatile
    var capabilities: JsonObject? =
        buildJsonObject {
            put("version", "1.0.0")
            put("apiVersion", 1)
            put("pollInterval", 5)
            put("maxAttachmentSize", 26214400)
        }

    /** The theming app's capabilities; null as if it were not there. */
    @Volatile
    var theming: JsonObject? = null

    @Volatile
    var userId = "anna"

    /** What Login Flow v2's poll returns; null while the user has not granted access. */
    @Volatile
    var login: Login? = null

    private var cursor = ""

    init {
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = answer(request)
            }
        server.start()
    }

    /** The server's address, without a slash at the end. */
    val address: String get() = server.url("/").toString().trimEnd('/')

    /** A login to this server for [userId]. */
    fun loginFor(appPassword: String = "secret") = Login(address, userId, appPassword)

    override fun close() = server.close()

    private fun answer(request: RecordedRequest): MockResponse {
        val path = request.url.encodedPath
        // Together, so that a request and its body have the same index.
        synchronized(requests) {
            requests += "${request.method} $path"
            bodies += request.body?.utf8().orEmpty()
        }
        headers += request.headers
        status?.let { return error(it) }
        return when {
            request.method == "POST" && path == "/index.php/login/v2" ->
                json(
                    buildJsonObject {
                        putJsonObject("poll") {
                            put("token", "token")
                            put("endpoint", "$address/login/v2/poll")
                        }
                        put("login", "$address/login/v2/flow/token")
                    },
                )
            request.method == "POST" && path == "/login/v2/poll" ->
                login?.let {
                    json(
                        buildJsonObject {
                            put("server", it.server)
                            put("loginName", it.loginName)
                            put("appPassword", it.appPassword)
                        },
                    )
                } ?: MockResponse(code = 404)
            path == "/ocs/v2.php/cloud/capabilities" ->
                ocs(
                    buildJsonObject {
                        putJsonObject("capabilities") {
                            capabilities?.let { put("minnodo", it) }
                            theming?.let { put("theming", it) }
                        }
                    },
                )
            path == "/ocs/v2.php/cloud/user" ->
                ocs(
                    buildJsonObject {
                        put("id", userId)
                        put("display-name", userId.replaceFirstChar { it.uppercase() })
                    },
                )
            path == "/ocs/v2.php/core/apppassword" -> ocs(JsonObject(emptyMap()))
            path == "/ocs/v2.php/apps/minnodo/api/v1/sync" && request.method == "GET" -> pull(request)
            path == "/ocs/v2.php/apps/minnodo/api/v1/sync" && request.method == "POST" -> push(request)
            path.startsWith("/ocs/v2.php/apps/minnodo/api/v1/lists/") && path.endsWith("/snapshot") -> {
                val snapshot = snapshots[path.split('/')[8]]
                if (snapshot == null) {
                    error(404)
                } else {
                    ocs(MinnodoJson.encodeToJsonElement(Snapshot.serializer(), snapshot))
                }
            }
            path.startsWith("/ocs/v2.php/apps/minnodo/api/v1/lists/") && path.endsWith("/users") -> {
                val users = listUsers[path.split('/')[8]]
                if (users == null) {
                    error(404)
                } else {
                    ocs(MinnodoJson.encodeToJsonElement(ListSerializer(ListUser.serializer()), users))
                }
            }
            path == "$API/sharees" -> ocs(MinnodoJson.encodeToJsonElement(ListSerializer(Sharee.serializer()), sharees))
            path.startsWith("$API/invites/") -> {
                val (token, join) = path.removePrefix("$API/invites/").split('/').let { it[0] to (it.size > 1) }
                val invite = invites[token]
                when {
                    invite == null -> error(404)
                    join -> {
                        keep()
                        ocs(buildJsonObject { put("listId", invite.listId) })
                    }
                    else -> ocs(MinnodoJson.encodeToJsonElement(Invite.serializer(), invite))
                }
            }
            request.method == "POST" && path.startsWith("$API/tasks/") && path.endsWith("/attachments") -> {
                val status = uploadStatuses.poll() ?: 200
                if (status == 200) ocs(JsonObject(emptyMap())) else error(status)
            }
            path.startsWith("$API/attachments/") && path.endsWith("/content") ->
                files[path.split('/')[8]]?.let { MockResponse.Builder().code(200).body(okio.Buffer().write(it)).build() } ?: error(404)
            // Adding and removing members, leaving, stopping sharing, and the invite link.
            path.startsWith("$API/lists/") -> {
                keep()
                ocs(JsonObject(emptyMap()))
            }
            else -> MockResponse(code = 404)
        }
    }

    private fun pull(request: RecordedRequest): MockResponse {
        cursors += request.url.queryParameter("cursor").orEmpty()
        pullStatus?.let { return error(it) }
        val page = pages.poll() ?: Changes(cursor = cursor, serverTime = SERVER_TIME)
        cursor = page.cursor
        return ocs(MinnodoJson.encodeToJsonElement(Changes.serializer(), page))
    }

    private fun push(request: RecordedRequest): MockResponse {
        val body = MinnodoJson.parseToJsonElement(request.body!!.utf8()).jsonObject
        deviceIds += body.getValue("deviceId").jsonPrimitive.content
        val mutations = body.getValue("mutations").jsonArray.map { MinnodoJson.decodeFromJsonElement(Mutation.serializer(), it) }
        batches += mutations
        keep()
        keptOf(mutations)?.let(pages::add)
        val statuses = results.poll() ?: mutations.map { "applied" }
        return ocs(
            buildJsonObject {
                put("serverTime", SERVER_TIME)
                put(
                    "results",
                    MinnodoJson.parseToJsonElement(statuses.joinToString(",", "[", "]") { """{"status":"$it"}""" }),
                )
            },
        )
    }

    /** Has the next `GET /sync` return what the server keeps of a change: see [kept]. */
    private fun keep() = generateSequence { kept.poll() }.forEach(pages::add)

    private fun json(body: JsonElement) = MockResponse(code = 200, headers = Headers.headersOf("Content-Type", "application/json"), body = body.toString())

    private fun ocs(data: JsonElement) = json(envelope(data))

    private fun error(status: Int) =
        MockResponse(code = status, headers = Headers.headersOf("Content-Type", "application/json"), body = envelope(JsonObject(emptyMap())).toString())

    private fun envelope(data: JsonElement) =
        buildJsonObject {
            putJsonObject("ocs") {
                putJsonObject("meta") {
                    put("status", "ok")
                    put("statuscode", 200)
                }
                put("data", data)
            }
        }

    companion object {
        const val SERVER_TIME = "2026-12-14T09:30:00.000Z"

        /** The path of Minnodo's OCS API. */
        const val API = "/ocs/v2.php/apps/minnodo/api/v1"
    }
}
