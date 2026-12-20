package nu.vandael.minnodo.data.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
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
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

/** What Login Flow v2 hands over: the server and an app password for it. */
class Login(
    /** The server's address, as the server gives it, without a slash at the end. */
    val server: String,
    val loginName: String,
    val appPassword: String,
) {
    override fun toString() = "Login(server=$server, loginName=$loginName)"
}

/** Minnodo's capabilities (docs/api.md#capabilities), with the user's colour in Nextcloud. */
@Serializable
data class Capabilities(
    val version: String = "",
    val apiVersion: Int = 1,
    /** Seconds between syncs while the app is visible. */
    val pollInterval: Int = 5,
    val maxAttachmentSize: Long = 0,
    /**
     * The user's colour in Nextcloud as ARGB: their own if they chose one, else the server's. Null
     * when the server has no theming app. It is not Minnodo's: [MinnodoApi.capabilities] takes it
     * from the theming app's capabilities.
     */
    @Transient val themeColor: Int? = null,
)

/** Someone who has a list: whom a task in it can be assigned to (docs/api.md#sharing). */
@Serializable
data class ListUser(
    val id: String,
    val displayName: String = "",
    /** `owner` or `member`. */
    val role: String = "member",
)

/** A user or group a list can be shared with (docs/api.md#sharing). */
@Serializable
data class Sharee(
    /** `user` or `group`. */
    val type: String,
    val id: String,
    val displayName: String = "",
)

/** What an invite link is for (docs/api.md#sharing). */
@Serializable
data class Invite(
    val listId: String,
    val name: String = "",
    val ownerId: String = "",
    val ownerName: String = "",
    /** How many members the list has besides its owner. */
    val memberCount: Int = 0,
    /** Whether the user has the list already. */
    val isMember: Boolean = false,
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
    suspend fun snapshot(listId: String): Snapshot = call(request(listUrl(listId, "snapshot")).get()).ocsData().decode(Snapshot.serializer())

    /** Everyone who has a list, the owner first: `GET /lists/{listId}/users`. */
    suspend fun listUsers(listId: String): List<ListUser> = call(request(listUrl(listId, "users")).get()).ocsData().decode(ListSerializer(ListUser.serializer()))

    /** Users and groups to share with, as Nextcloud's search for sharing finds them: `GET /sharees`. */
    suspend fun sharees(search: String): List<Sharee> {
        val url = api.newBuilder().addPathSegment("sharees").addQueryParameter("search", search).build()
        return call(request(url).get()).ocsData().decode(ListSerializer(Sharee.serializer()))
    }

    /** Adds a user or group to a list: `POST /lists/{listId}/members`. */
    suspend fun addMember(
        listId: String,
        type: String,
        principal: String,
    ) {
        val body =
            buildJsonObject {
                put("type", type)
                put("principal", principal)
            }
        call(request(listUrl(listId, "members")).post(body.toString().toJsonBody()))
    }

    /** Removes a member of a list: `DELETE /lists/{listId}/members/{memberId}`. */
    suspend fun removeMember(
        listId: String,
        memberId: String,
    ) {
        call(request(listUrl(listId, "members", memberId)).delete())
    }

    /** Leaves a list someone else owns: `POST /lists/{listId}/leave`. */
    suspend fun leave(listId: String) {
        call(request(listUrl(listId, "leave")).post(EMPTY_BODY.toJsonBody()))
    }

    /** Removes every member of a list and turns its link off: `POST /lists/{listId}/stop-sharing`. */
    suspend fun stopSharing(listId: String) {
        call(request(listUrl(listId, "stop-sharing")).post(EMPTY_BODY.toJsonBody()))
    }

    /** Turns a list's invite link on, or makes a new one: `POST /lists/{listId}/invite`. */
    suspend fun enableInvite(listId: String) {
        call(request(listUrl(listId, "invite")).post(EMPTY_BODY.toJsonBody()))
    }

    /** Turns a list's invite link off: `DELETE /lists/{listId}/invite`. */
    suspend fun disableInvite(listId: String) {
        call(request(listUrl(listId, "invite")).delete())
    }

    /** What an invite link is for: `GET /invites/{token}`. */
    suspend fun invite(token: String): Invite = call(request(inviteUrl(token)).get()).ocsData().decode(Invite.serializer())

    /** Joins the list of an invite link, and returns the list's ID: `POST /invites/{token}/join`. */
    suspend fun join(token: String): String {
        val data = call(request(inviteUrl(token, "join")).post(EMPTY_BODY.toJsonBody())).ocsData()
        return (data.member("listId") as? JsonPrimitive)?.contentOrNull ?: throw BadResponseException()
    }

    /**
     * Uploads a file to a task, which must be on the server (docs/api.md#attachments). Sending the
     * same ID again does no harm: the server keeps the file it has.
     */
    suspend fun upload(
        taskId: String,
        id: String,
        name: String,
        mimeType: String,
        file: File,
    ) {
        val body =
            MultipartBody
                .Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("id", id)
                .addFormDataPart("file", name, file.asRequestBody(mimeType.toMediaTypeOrNull()))
                .build()
        val url = api.newBuilder().addPathSegment("tasks").addPathSegment(taskId).addPathSegment("attachments").build()
        call(request(url).post(body))
    }

    /** Downloads the file of an attachment into [target]; not in the OCS envelope. */
    suspend fun download(
        attachmentId: String,
        target: File,
    ) {
        val url = api.newBuilder().addPathSegment("attachments").addPathSegment(attachmentId).addPathSegment("content").build()
        http.newCall(request(url).get().build()).exchange { response ->
            when {
                response.code == 401 -> throw UnauthorizedException()
                !response.isSuccessful -> throw HttpException(response.code)
            }
            target.outputStream().use { response.body.byteStream().copyTo(it) }
        }
    }

    /** Minnodo's capabilities, or null when Minnodo is not installed or not enabled for the user. */
    suspend fun capabilities(): Capabilities? {
        val url = ocs.newBuilder().addPathSegments("cloud/capabilities").build()
        val capabilities = call(request(url).get()).ocsData().member("capabilities")
        val minnodo = capabilities?.member("minnodo") ?: return null
        val color = (capabilities.member("theming")?.member("color") as? JsonPrimitive)?.contentOrNull
        return minnodo.decode(Capabilities.serializer()).copy(themeColor = color?.let(::argbOf))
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

    private fun listUrl(
        listId: String,
        vararg segments: String,
    ): HttpUrl = api.newBuilder().addPathSegment("lists").addPathSegment(listId).apply { segments.forEach(::addPathSegment) }.build()

    private fun inviteUrl(
        token: String,
        vararg segments: String,
    ): HttpUrl = api.newBuilder().addPathSegment("invites").addPathSegment(token).apply { segments.forEach(::addPathSegment) }.build()

    private fun request(url: HttpUrl): Request.Builder = Request
        .Builder()
        .url(url)
        .header("OCS-APIRequest", "true")
        .header("Accept", "application/json")
        .header("Authorization", okhttp3.Credentials.basic(login.loginName, login.appPassword))

    private suspend fun call(request: Request.Builder) = http.newCall(request.build()).exchange { it.json() }
}

private val JSON = "application/json; charset=utf-8".toMediaType()

/** The body of a POST that needs none. */
private const val EMPTY_BODY = "{}"

internal fun String.toJsonBody(): RequestBody = toRequestBody(JSON)

private val HEX_COLOR = Regex("#[0-9a-fA-F]{6}")

/** A colour as Nextcloud writes it, `#rrggbb`, as ARGB; null when it is not one. */
internal fun argbOf(color: String): Int? = if (HEX_COLOR.matches(color)) 0xFF000000.toInt() or color.substring(1).toInt(16) else null
