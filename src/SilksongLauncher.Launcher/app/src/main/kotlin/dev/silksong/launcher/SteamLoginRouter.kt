package dev.silksong.launcher

import `in`.dragonbra.javasteam.networking.steam3.ProtocolTypes
import `in`.dragonbra.javasteam.steam.steamclient.configuration.SteamConfiguration
import java.io.IOException
import java.util.EnumSet

/**
 * The hidden network-route ladder used for Steam sign-in.
 *
 * A failed attempt is not necessarily the user's network being down: it can be
 * one CM endpoint, one datacenter, or the WebSocket connection being reset.
 * Each route builds a fresh client with a different Steam cell (the CM list
 * is selected per cell) and, where useful, a different transport. The login
 * UI never shows this list; the user only sees the normal "signing in" state,
 * and the next route starts automatically after a failure.
 *
 * Cell 0 is Steam's automatic/nearest selection. The other cells request the
 * CM lists for Asia, US East, and Europe so a blocked datacenter or bad
 * first-choice endpoint does not end the attempt.
 */
object SteamLoginRouter {

    /** Keep rotating routes silently for this long before surfacing an error. */
    const val RETRY_WINDOW_MS: Long = 3 * 60 * 1000L

    data class Route(
        val label: String,
        val cellId: Int,
        val protocols: EnumSet<ProtocolTypes>,
    )

    val routes: List<Route> = listOf(
        // Keep Steam's default first (TCP + WebSocket; the Directory currently
        // returns WebSocket records, so this is the normal starting route).
        Route("auto", 0, EnumSet.of(ProtocolTypes.TCP, ProtocolTypes.WEB_SOCKET)),
        Route("asia", 19, EnumSet.of(ProtocolTypes.WEB_SOCKET)),
        Route("us-east", 1, EnumSet.of(ProtocolTypes.WEB_SOCKET)),
        Route("europe", 4, EnumSet.of(ProtocolTypes.WEB_SOCKET)),
        Route("europe-2", 5, EnumSet.of(ProtocolTypes.WEB_SOCKET)),
    )

    fun configuration(route: Route): SteamConfiguration =
        SteamConfiguration.create { builder ->
            builder.withCellID(route.cellId)
                .withProtocolTypes(route.protocols)
                .withConnectionTimeout(8_000L)
        }

    /** Only transport-level failures are retried on the next route. */
    fun isRetryable(t: Throwable): Boolean = isNetworkFailure(t)

    fun isNetworkFailure(t: Throwable): Boolean {
        var current: Throwable? = t
        while (current != null) {
            if (current is IOException) return true
            val message = current.message?.lowercase().orEmpty()
            if (message.contains("disconnected before connect") ||
                message.contains("timeout waiting for connectedcallback") ||
                message.contains("connection reset") ||
                message.contains("connection refused") ||
                message.contains("failed to connect") ||
                message.contains("unable to resolve host") ||
                message.contains("broken pipe") ||
                message.contains("handshake") ||
                message.contains("socket") ||
                message.contains("ssl") ||
                message.contains("network") ||
                message.contains("timeout")
            ) return true
            current = current.cause
        }
        return false
    }

    /** Steam deliberately reports a bad username and a bad password the same way. */
    fun isInvalidCredentials(t: Throwable): Boolean {
        var current: Throwable? = t
        while (current != null) {
            val message = current.message?.lowercase().orEmpty()
            if (message.contains("invalidpassword") ||
                message.contains("invalid password") ||
                message.contains("accountnotfound") ||
                message.contains("account not found") ||
                message.contains("invalid username")
            ) return true
            current = current.cause
        }
        return false
    }

    fun isRateLimited(t: Throwable): Boolean {
        var current: Throwable? = t
        while (current != null) {
            val message = current.message?.lowercase().orEmpty()
            if (message.contains("ratelimit") ||
                message.contains("rate limit") ||
                message.contains("too many")
            ) return true
            current = current.cause
        }
        return false
    }
}
