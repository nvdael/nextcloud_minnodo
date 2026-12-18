package nu.vandael.minnodo.data.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import nu.vandael.minnodo.model.Changes
import nu.vandael.minnodo.model.MinnodoJson
import nu.vandael.minnodo.model.Mutation
import nu.vandael.minnodo.model.MutationResults
import nu.vandael.minnodo.model.Snapshot
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody

/** What Login Flow v2 hands over: the server and an app password for it. */
class Login(
    /** The server's address, as the server gives it, without a slash at the end. */
    val server: String,
    val loginName: String,
    val appPassword: String,
) {
    override fun toString() = "Login(server=$server, loginName=$loginName)"
}

/** Minnodo's capabilities (docs/api.md#capabilities). */
@Serializable
data class Capabilities(
    val version: String = "",
    val apiVersion: Int = 1,
    /** Seconds between syncs while the app is visible. */
    val pollInterval: Int = 5,
    val maxAttachmentSize: Long = 0,
)

/** Someone who has a list: whom a task in it can be assigned to (docs/api.md#sharing). */
@Serializable
data class ListUser(
    val id: String,
    val displayName: String = "",
    /** `owner` or `member`. */
    val role: String = "member",
)

/** The user an app password belongs to. */
data class User(
    val id: String,
    val displayName: String,
)

/**
 * The calls to the server for one account; see docs/api.md. Every call throws an
 * [java.io.IOException] when it fails: [UnauthorizedException] for 401, [HttpException] for
 * another error status, [BadResponseException] for an answer it cannot read, and the plain
 * exception of OkHttp when the server cannot be reached.
 */
class MinnodoApi(
    private val http: OkHttpClient,
    private val login: Login,
) {
    private val ocs: HttpUrl = "${login.server.trimEnd('/')}/ocs/v2.php".toHttpUrl()
    private val api: HttpUrl = ocs.newBuilder().addPathSegments("apps/minnodo/api/v1").build()

    /** Everything that changed since the cursor: `GET /sync`. */
    suspend fun changes(cursor: String): Changes {
        val url = api.newBuilder().addPathSegment("sync").addQueryParameter("cursor", cursor).build()
        return call(request(url).get()).ocsData().decode(Changes.serializer())
    }

    /** Sends a batch of at most 500 mutations: `POST /sync`. The results come in the same order. */
    suspend fun send(
        deviceId: String,
        mutations: List<Mutation>,
    ): MutationResults {
        val body =
            buildJsonObject {
                put("deviceId", deviceId)
                putJsonArray("mutations") {
                    for (mutation in mutations) add(MinnodoJson.encodeToJsonElement(Mutation.serializer(), mutation))
                }
            }
        val url = api.newBuilder().addPathSegment("sync").build()
        return call(request(url).post(body.toString().toJsonBody())).ocsData().decode(MutationResults.serializer())
    }

    /** Everything of a list the user was just given: `GET /lists/{listId}/snapshot`. */
    suspend fun snapshot(listId: String): Snapshot {
        val url = api.newBuilder().addPathSegment("lists").addPathSegment(listId).addPathSegment("snapshot").build()
        return call(request(url).get()).ocsData().decode(Snapshot.serializer())
    }

    /** Everyone who has a list, the owner first: `GET /lists/{listId}/users`. */
    suspend fun listUsers(listId: String): List<ListUser> {
        val url = api.newBuilder().addPathSegment("lists").addPathSegment(listId).addPathSegment("users").build()
        return call(request(url).get()).ocsData().decode(ListSerializer(ListUser.serializer()))
    }

    /** Minnodo's capabilities, or null when Minnodo is not installed or not enabled for the user. */
    suspend fun capabilities(): Capabilities? {
        val url = ocs.newBuilder().addPathSegments("cloud/capabilities").build()
        val minnodo = call(request(url).get()).ocsData().member("capabilities")?.member("minnodo") ?: return null
        return minnodo.decode(Capabilities.serializer())
    }

    /** The user the app password belongs to. */
    suspend fun user(): User {
        val url = ocs.newBuilder().addPathSegments("cloud/user").build()
        val data = call(request(url).get()).ocsData()
        val id = (data.member("id") as? JsonPrimitive)?.contentOrNull ?: throw BadResponseException()
        val displayName = (data.member("display-name") as? JsonPrimitive)?.contentOrNull ?: id
        return User(id, displayName.ifBlank { id })
    }

    /** Deletes the app password on the server, when logging out. */
    suspend fun deleteAppPassword() {
        val url = ocs.newBuilder().addPathSegments("core/apppassword").build()
        call(request(url).delete())
    }

    private fun request(url: HttpUrl): Request.Builder = Request
        .Builder()
        .url(url)
        .header("OCS-APIRequest", "true")
        .header("Accept", "application/json")
        .header("Authorization", okhttp3.Credentials.basic(login.loginName, login.appPassword))

    private suspend fun call(request: Request.Builder) = http.newCall(request.build()).await().json()
}

private val JSON = "application/json; charset=utf-8".toMediaType()

internal fun String.toJsonBody(): RequestBody = toRequestBody(JSON)
