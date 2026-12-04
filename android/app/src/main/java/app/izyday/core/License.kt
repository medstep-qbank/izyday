package app.izyday.core

import com.google.crypto.tink.subtle.Ed25519Verify
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.util.Base64

/** Содержимое токена — тот же формат, что подписывает сервер (server/src/license.ts). */
@Serializable
data class TokenPayload(
    val type: String,          // "license" | "trial"
    val deviceIdHash: String,
    val codeId: Int? = null,
    val issuedAt: Long,        // серверное время выдачи, мс
    val expiresAt: Long,
)

sealed interface LicenseStatus {
    data class Active(val payload: TokenPayload) : LicenseStatus {
        val isTrial get() = payload.type == "trial"
    }
    data class Expired(val payload: TokenPayload) : LicenseStatus
    data object Missing : LicenseStatus        // токена ещё нет — нужен интернет
    data object Invalid : LicenseStatus        // подпись не сошлась или чужое устройство
    data object ClockRollback : LicenseStatus  // часы переведены назад — нужна проверка по сети
}

object License {
    private val json = Json { ignoreUnknownKeys = true }
    const val ROLLBACK_TOLERANCE_MS = 3600_000L

    /** Хэш ANDROID_ID с солью: на сервер уходит только он. */
    fun deviceIdHash(androidId: String): String =
        MessageDigest.getInstance("SHA-256").digest("izyday:$androidId".toByteArray())
            .joinToString("") { "%02x".format(it) }

    /** Проверка офлайн: подпись Ed25519 публичным ключом и совпадение устройства. Срок не проверяется. */
    fun verify(token: String, publicKeyB64: String, deviceIdHash: String): TokenPayload? = try {
        val (body, sig) = token.split(".").also { require(it.size == 2) }
        val dec = Base64.getUrlDecoder()
        val bodyBytes = dec.decode(body)
        Ed25519Verify(Base64.getDecoder().decode(publicKeyB64)).verify(dec.decode(sig), bodyBytes)
        json.decodeFromString<TokenPayload>(bodyBytes.decodeToString()).takeIf { it.deviceIdHash == deviceIdHash }
    } catch (_: Exception) {
        null // GeneralSecurityException при неверной подписи, мусор в токене и т. п.
    }

    /**
     * @param now время с поправкой на сервер (часы телефона + clockOffset)
     * @param maxSeen максимальное время, которое приложение уже видело
     */
    fun evaluate(token: String?, publicKeyB64: String, deviceIdHash: String, now: Long, maxSeen: Long): LicenseStatus {
        if (now < maxSeen - ROLLBACK_TOLERANCE_MS) return LicenseStatus.ClockRollback
        if (token == null) return LicenseStatus.Missing
        val p = verify(token, publicKeyB64, deviceIdHash) ?: return LicenseStatus.Invalid
        return if (now < p.expiresAt) LicenseStatus.Active(p) else LicenseStatus.Expired(p)
    }

    fun daysLeft(p: TokenPayload, now: Long): Int = ((p.expiresAt - now + 86_399_999) / 86_400_000).toInt()
}
