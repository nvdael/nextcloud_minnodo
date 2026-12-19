package nu.vandael.minnodo.data.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import nu.vandael.minnodo.model.MinnodoJson
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** The server answered 401: the app password is wrong or was revoked. */
class UnauthorizedException : IOException("The server refused the app password")

/** The server answered with an error status other than 401. */
class HttpException(
    val status: Int,
) : IOException("The server answered $status")

/** The server answered, but not with what Minnodo expects. */
class BadResponseException(
    cause: Throwable? = null,
) : IOException("The server's answer is not what Minnodo expects", cause)

/**
 * The HTTP client for everything Minnodo sends.
 *
 * @param userAgent `<app name> (Android)`; Nextcloud shows it as the device name of the app password
 */
fun minnodoHttpClient(userAgent: String): OkHttpClient = OkHttpClient
    .Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", userAgent).build()) }
    .build()

/**
 * Runs the call and hands its response to [read], and closes the response, all on
 * [Dispatchers.IO]. Closing a response reads what is left of it from the network, which Android
 * forbids on the main thread: that also happens when the coroutine is cancelled just as the
 * response comes in. The call is cancelled when the coroutine is.
 */
internal suspend fun <T> Call.exchange(read: (Response) -> T): T = withContext(Dispatchers.IO) { await().use(read) }

/** Runs the call without blocking, and cancels it when the coroutine is cancelled. */
private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(
        object : Callback {
            override fun onFailure(
                call: Call,
                e: IOException,
            ) {
                continuation.resumeWithException(e)
            }

            override fun onResponse(
                call: Call,
                response: Response,
            ) {
                continuation.resume(response) { _, _, _ -> response.close() }
            }
        },
    )
}

/** The body of a successful response as JSON; an error status becomes an exception. For [exchange]. */
internal fun Response.json(): JsonElement {
    when {
        code == 401 -> throw UnauthorizedException()
        !isSuccessful -> throw HttpException(code)
    }
    return try {
        MinnodoJson.parseToJsonElement(body.string())
    } catch (e: SerializationException) {
        throw BadResponseException(e)
    }
}

/** The `data` of an OCS response. */
internal fun JsonElement.ocsData(): JsonElement = try {
    jsonObject.getValue("ocs").jsonObject.getValue("data")
} catch (e: IllegalArgumentException) {
    throw BadResponseException(e)
} catch (e: NoSuchElementException) {
    throw BadResponseException(e)
}

/** JSON read into a type; what does not fit becomes a [BadResponseException]. */
internal fun <T> JsonElement.decode(serializer: KSerializer<T>): T = try {
    MinnodoJson.decodeFromJsonElement(serializer, this)
} catch (e: SerializationException) {
    throw BadResponseException(e)
} catch (e: IllegalArgumentException) {
    throw BadResponseException(e)
}

/** A member of a JSON object, or null when it is missing or the JSON is not an object. */
internal fun JsonElement.member(name: String): JsonElement? = (this as? JsonObject)?.get(name)
