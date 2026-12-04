package app.izyday

import app.izyday.core.License
import app.izyday.core.LicenseStatus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64

/** Токены подписаны настоящим кодом сервера (server/src/license.ts) — проверяем совместимость форматов. */
class LicenseTest {
    private val fx = Json.parseToJsonElement(javaClass.getResource("/server-tokens.json")!!.readText()).jsonObject
    private fun s(k: String) = fx[k]!!.jsonPrimitive.content
    private val pub = s("publicKey")
    private val dev = s("deviceIdHash")
    private val now = fx["now"]!!.jsonPrimitive.long
    private val day = 86_400_000L

    @Test fun `хэш устройства совпадает с серверным`() = assertEquals(dev, License.deviceIdHash(s("androidId")))

    @Test fun `лицензия от сервера принимается`() {
        val st = License.evaluate(s("license"), pub, dev, now + 1000, maxSeen = now)
        assertTrue(st is LicenseStatus.Active)
        st as LicenseStatus.Active
        assertFalse(st.isTrial)
        assertEquals(7, st.payload.codeId)
        assertEquals(365, License.daysLeft(st.payload, now))
    }

    @Test fun `пробный период истекает через 3 дня`() {
        assertTrue(License.evaluate(s("trial"), pub, dev, now + 2 * day, now) is LicenseStatus.Active)
        assertTrue(License.evaluate(s("trial"), pub, dev, now + 3 * day, now) is LicenseStatus.Expired)
    }

    @Test fun `подделка срока не проходит`() {
        val (body, sig) = s("trial").split(".")
        val forged = String(Base64.getUrlDecoder().decode(body)).replace(Regex("\"expiresAt\":\\d+"), "\"expiresAt\":${now + 999 * day}")
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(forged.toByteArray()) + "." + sig
        assertEquals(LicenseStatus.Invalid, License.evaluate(token, pub, dev, now, now))
    }

    @Test fun `чужое устройство и чужой ключ`() {
        assertEquals(LicenseStatus.Invalid, License.evaluate(s("license"), pub, License.deviceIdHash("other"), now, now))
        val otherKey = Base64.getEncoder().encodeToString(ByteArray(32) { 1 })
        assertEquals(LicenseStatus.Invalid, License.evaluate(s("license"), otherKey, dev, now, now))
        assertEquals(LicenseStatus.Invalid, License.evaluate("мусор", pub, dev, now, now))
        assertEquals(LicenseStatus.Missing, License.evaluate(null, pub, dev, now, now))
    }

    @Test fun `перевод часов назад больше чем на час`() {
        assertTrue(License.evaluate(s("license"), pub, dev, now - 59 * 60_000, maxSeen = now) is LicenseStatus.Active)
        assertEquals(LicenseStatus.ClockRollback, License.evaluate(s("trial"), pub, dev, now - 2 * 3600_000, maxSeen = now))
    }
}
