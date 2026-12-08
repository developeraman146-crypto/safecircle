package com.safecircle.circle

import android.util.Base64
import com.safecircle.core.CircleSettingsPayload
import com.safecircle.core.Ids
import com.safecircle.core.PairingPayload
import com.safecircle.data.PayloadCheck
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pairing — how two friends' phones join one circle, and how a circle's *settings* move
 * to a replacement phone.
 *
 * PRIVACY-CRITICAL DESIGN DECISIONS, stated here so they can be audited:
 *
 *  1. **PINs never travel in QR codes.** What crosses the boundary is the *salted hash*
 *     (see [PairingPayload] and [CircleSettingsPayload.pinHash]). A salted PBKDF2 hash is
 *     useless to an attacker without the PIN, and the hash is exactly what the buddy phone
 *     needs to keep enforcing the same lock. The PIN itself stays in the buddy's head.
 *
 *  2. **A pairing QR contains no private data.** Circle name, member display names, a
 *     random member id, and a 4-byte check value. No streak, no feelings, no rules.
 *
 *  3. **Settings export is a separate, explicit action.** It carries the blocklist and the
 *     PIN *hash*, is shown full-screen, and is meant to be scanned by the replacement
 *     phone only — the settings screen says so in plain language.
 *
 *  4. QR codes are small strings, so everything is compact JSON + base64url. Versioned via
 *     "v" so a future format change can be refused gracefully instead of mis-parsed.
 */
object Pairing {

    const val SCHEME = "safecircle"

    // ---------- Pairing ----------

    fun encodePairing(p: PairingPayload): String {
        val json = JSONObject().apply {
            put("v", p.v)
            put("t", "pair")
            put("c", p.circleId)
            put("cn", p.circleName)
            put("m", p.memberId)
            put("n", p.displayName)
            put("k", p.check)
        }
        return "$SCHEME://pair/" + base64(json.toString())
    }

    fun decodePairing(raw: String): PairingPayload? = runCatching {
        val body = payloadBody(raw, "pair") ?: return null
        val json = JSONObject(String(Base64.decode(body, Base64.URL_SAFE or Base64.NO_WRAP)))
        if (json.optInt("v") != 1 || json.optString("t") != "pair") return null
        val circleId = json.getString("c")
        val memberId = json.getString("m")
        val name = json.getString("n")
        val check = json.getString("k")
        if (!PayloadCheck.matches(check, circleId, memberId, name)) return null
        PairingPayload(
            v = 1,
            circleId = circleId,
            circleName = json.getString("cn"),
            memberId = memberId,
            displayName = name,
            check = check,
        )
    }.getOrNull()

    /** New pairing payload for this device's fresh circle. */
    fun newPairing(circleName: String, displayName: String): PairingPayload {
        val circleId = Ids.newId(8)
        val memberId = Ids.newId(8)
        return PairingPayload(
            circleId = circleId,
            circleName = circleName,
            memberId = memberId,
            displayName = displayName,
            check = PayloadCheck.of(circleId, memberId, displayName),
        )
    }

    // ---------- Circle settings export / import ----------

    fun encodeSettings(p: CircleSettingsPayload): String {
        val json = JSONObject().apply {
            put("v", p.v)
            put("t", "settings")
            put("cn", p.circleName)
            put("d", JSONArray(p.blockedDomains))
            put("apps", p.blockedAppsEnabled)
            put("reels", p.reelsBlockerEnabled)
            put("vpn", p.vpnBlockerEnabled)
            put("qs", p.quietStart)
            put("qe", p.quietEnd)
            if (p.includesPinHash) {
                put("ph", p.pinHash)
                put("ps", p.pinSalt)
                put("pi", p.pinIterations)
            }
        }
        return "$SCHEME://settings/" + base64(json.toString())
    }

    fun decodeSettings(raw: String): CircleSettingsPayload? = runCatching {
        val body = payloadBody(raw, "settings") ?: return null
        val json = JSONObject(String(Base64.decode(body, Base64.URL_SAFE or Base64.NO_WRAP)))
        if (json.optInt("v") != 1 || json.optString("t") != "settings") return null
        val domains = json.optJSONArray("d") ?: JSONArray()
        val list = buildList { for (i in 0 until domains.length()) add(domains.getString(i)) }
        val hasPin = json.has("ph")
        CircleSettingsPayload(
            v = 1,
            circleName = json.getString("cn"),
            blockedDomains = list,
            blockedAppsEnabled = json.optBoolean("apps", true),
            reelsBlockerEnabled = json.optBoolean("reels", true),
            vpnBlockerEnabled = json.optBoolean("vpn", true),
            quietStart = json.optString("qs", "23:00"),
            quietEnd = json.optString("qe", "06:00"),
            includesPinHash = hasPin,
            pinHash = if (hasPin) json.getString("ph") else null,
            pinSalt = if (hasPin) json.getString("ps") else null,
            pinIterations = json.optInt("pi", 0),
        )
    }.getOrNull()

    private fun base64(s: String): String =
        Base64.encodeToString(s.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun payloadBody(raw: String, kind: String): String? {
        val trimmed = raw.trim()
        val prefix = "$SCHEME://$kind/"
        if (!trimmed.startsWith(prefix)) return null
        return trimmed.removePrefix(prefix).takeIf { it.isNotBlank() }
    }
}
