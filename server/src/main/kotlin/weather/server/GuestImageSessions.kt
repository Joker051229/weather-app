package weather.server

import java.security.MessageDigest
import java.util.UUID

/** Signed, expiring upload/read sessions. Renewal retains the idempotency owner. */
internal class GuestImageSessions(private val secret: String, private val clock: () -> Long) {
    fun issue(previous: String?): String {
        val id = previous?.let { subject(it, acceptExpired = true) } ?: UUID.randomUUID().toString()
        val expires = clock() + 86_400_000
        val body = "guest.$id.$expires"
        return "$body.${signature(secret, body)}"
    }

    fun subject(token: String, acceptExpired: Boolean = false): String? {
        if (token.length > 128) return null
        val parts = token.split('.')
        if (parts.size != 4 || parts[0] != "guest" || parts[1].length != 36) return null
        val expires = parts[2].toLongOrNull() ?: return null
        if (!acceptExpired && expires <= clock()) return null
        val body = parts.take(3).joinToString(".")
        val expected = signature(secret, body)
        return parts[1].takeIf {
            MessageDigest.isEqual(expected.toByteArray(), parts[3].toByteArray())
        }
    }
}
