package nu.vandael.minnodo.data.api

import kotlinx.serialization.Serializable
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** Nextcloud's Login Flow v2 (docs/android.md#logging-in). */
class LoginFlow(
    private val http: OkHttpClient,
) {
    /** A login that has started: the page to open in the browser, and where to ask for the result. */
    @Serializable
    data class Start(
        val login: String,
        val poll: Poll,
    )

    @Serializable
    data class Poll(
        val token: String,
        val endpoint: String,
    ) {
        override fun toString() = "Poll(endpoint=$endpoint)"
    }

    @Serializable
    private data class Result(
        val server: String,
        val loginName: String,
        val appPassword: String,
    )

    /**
     * Starts a login. Throws [HttpException] or [BadResponseException] when the server is not a
     * Nextcloud, and OkHttp's exception when it cannot be reached.
     *
     * @param server the address, from [serverAddress]
     */
    suspend fun start(server: String): Start {
        val request =
            Request
                .Builder()
                .url("$server/index.php/login/v2")
                .post(FormBody.Builder().build())
                .build()
        return http.newCall(request).exchange { it.json() }.decode(Start.serializer())
    }

    /** The login, once the user has granted access in the browser; null while that has not happened. */
    suspend fun poll(start: Start): Login? {
        val request =
            Request
                .Builder()
                .url(start.poll.endpoint)
                .post(FormBody.Builder().add("token", start.poll.token).build())
                .build()
        val result =
            try {
                http.newCall(request).exchange { it.json() }.decode(Result.serializer())
            } catch (e: HttpException) {
                if (e.status == 404) return null
                throw e
            }
        return Login(result.server.trimEnd('/'), result.loginName, result.appPassword)
    }

    companion object {
        /** Seconds between two polls. */
        const val POLL_SECONDS = 2L

        /** Minutes a login can take before its token expires. */
        const val EXPIRES_MINUTES = 20L

        /**
         * The address the user typed as a URL to start from: with `https://` when it has no scheme,
         * without a slash at the end. Null when it is not an address.
         */
        fun serverAddress(input: String): String? {
            val text = input.trim()
            if (text.isEmpty() || text.any { it.isWhitespace() }) return null
            val withScheme = if (text.contains("://")) text else "https://$text"
            val url = withScheme.toHttpUrlOrNull() ?: return null
            return url.toString().trimEnd('/')
        }
    }
}
