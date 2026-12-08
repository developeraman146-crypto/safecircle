package com.safecircle.circle

/**
 * Base64url, without Android's `android.util.Base64`.
 *
 * WHY: `android.util.Base64` is a platform stub in unit tests — every method throws
 * "not mocked" on a plain JVM, which made the QR payload code untestable exactly where its
 * tamper checks need to run. `java.util.Base64` is part of the Java standard library,
 * available on every Android version this app supports (API 26+), and behaves identically
 * on a device and on CI.
 *
 * URL-safe, no padding — a QR code should not contain characters that need escaping, and
 * padding adds three characters that carry no information.
 */
object B64 {

    private val encoder = java.util.Base64.getUrlEncoder().withoutPadding()
    private val decoder = java.util.Base64.getUrlDecoder()

    fun encode(text: String): String =
        encoder.encodeToString(text.toByteArray(Charsets.UTF_8))

    /** Returns null for anything that is not valid base64url, rather than throwing. */
    fun decode(text: String): String? = try {
        String(decoder.decode(text), Charsets.UTF_8)
    } catch (e: IllegalArgumentException) {
        null
    }
}
