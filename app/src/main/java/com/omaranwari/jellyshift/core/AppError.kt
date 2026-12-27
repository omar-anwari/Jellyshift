package com.omaranwari.jellyshift.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.exception.InvalidContentException
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.exception.SecureConnectionException
import org.jellyfin.sdk.api.client.exception.TimeoutException
import java.io.IOException
import javax.net.ssl.SSLException
import kotlin.coroutines.cancellation.CancellationException

/** Failures we can tell the user about, messages never have URLs, tokens or server responses in them */
sealed class AppError(val userMessage: String, cause: Throwable? = null) : Exception(userMessage, cause) {
    class Unreachable(cause: Throwable? = null) :
        AppError("Can't reach the server. Check the address and your connection.", cause)

    class Tls(cause: Throwable? = null) :
        AppError("The server's security certificate isn't trusted, so the connection was refused.", cause)

    class InvalidCredentials : AppError("That username or password is incorrect.")

    class SessionExpired : AppError("Your session has expired. Sign in again on your phone.")

    class NotJellyfin(cause: Throwable? = null) :
        AppError("That address answered, but it isn't a Jellyfin server. Check the path.", cause)

    class Server(val status: Int) : AppError("The server returned an error ($status). Try again.")

    class NoCompatibleStream :
        AppError("The server has no compatible version of this video, and it can't be converted.")

    class Playback(cause: Throwable? = null) : AppError("This video couldn't be played.", cause)
}

/** Runs [block] and turns transport and SDK failures into [AppError] */
suspend fun <T> mappingErrors(onUnauthorized: () -> AppError = { AppError.SessionExpired() }, block: suspend () -> T): T =
    try {
        // The SDK reads response bodies on the calling thread
        withContext(Dispatchers.IO) { block() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: AppError) {
        throw e
    } catch (e: SecureConnectionException) {
        throw AppError.Tls(e)
    } catch (e: TimeoutException) {
        throw if (e.isTlsFailure) AppError.Tls(e) else AppError.Unreachable(e)
    } catch (e: InvalidStatusException) {
        throw if (e.status == 401) onUnauthorized() else AppError.Server(e.status)
    } catch (e: InvalidContentException) {
        throw AppError.NotJellyfin(e)
    } catch (e: ApiClientException) {
        throw if (e.isTlsFailure) AppError.Tls(e) else AppError.Unreachable(e)
    } catch (e: IOException) {
        throw if (e.isTlsFailure) AppError.Tls(e) else AppError.Unreachable(e)
    }

/**
 * True if there's a certificate problem anywhere behind this failure. When a host has more than one address
 * OkHttp reports the last one's error and only attaches the others
 */
val Throwable.isTlsFailure: Boolean
    get() = generateSequence(this) { it.cause }.take(MAX_CAUSES)
        .any { cause -> cause is SSLException || cause.suppressed.any { it is SSLException } }

private const val MAX_CAUSES = 10

/** Like [runCatching] but only for [AppError], so cancellation always goes through */
inline fun <T> catching(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: AppError) {
        Result.failure(e)
    }

val Throwable.asAppError: AppError get() = this as? AppError ?: AppError.Playback(this)
