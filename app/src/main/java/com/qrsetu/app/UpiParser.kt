package com.qrsetu.app

import java.net.URLDecoder
import java.util.Locale
import java.nio.charset.StandardCharsets

/**
 * UPI payload parsing for QRsetu.
 *
 * Kotlin port of the original parser (web app `parsePayload` / `buildLink`
 * and the Flutter `upi_parser.dart`), behaviour preserved including its
 * quirks — the unit tests are ported from the Flutter test suite.
 *
 * The parser never invents payment details. If a payload holds no readable
 * UPI ID it says so, classified by [PayloadKind], so the UI can explain
 * honestly why the QR can't be converted.
 */
enum class PayloadKind {
    /** A UPI payment payload — [ParsedPayload.pa] holds the UPI ID. */
    UPI,

    /** An http(s) link with no UPI ID inside (payment-page QR). */
    WEB_LINK,

    /** Closed-wallet scheme or signed/dynamic/EMVCo payload, unreadable. */
    WALLET_OR_SIGNED,

    /** Something else entirely; no UPI ID could be found. */
    UNKNOWN,
}

data class ParsedPayload(
    val raw: String,
    val kind: PayloadKind,
    val pa: String = "",
    val pn: String = "",
    val am: String = "",
    val tn: String = "",
    val cu: String = "INR",
) {
    val isUpi: Boolean get() = kind == PayloadKind.UPI
}

private val upiLinkPattern = Regex("""upi://pay\?([^\s"<>]+)""", RegexOption.IGNORE_CASE)
private val paParamPattern = Regex("""[?&](pa=[^\s"<>]+)""", RegexOption.IGNORE_CASE)
private val vpaPattern = Regex("""[a-zA-Z0-9._\-]{2,}@[a-zA-Z]{2,}[a-zA-Z0-9]*""")
private val plainVpaPattern = Regex("""^[a-zA-Z0-9._\-]{2,}@[a-zA-Z]{2,}[a-zA-Z0-9]*""")
private val httpPattern = Regex("""^https?://""", RegexOption.IGNORE_CASE)
private val schemePattern = Regex("""^[a-zA-Z][a-zA-Z0-9+.\-]*://""")
private val opaquePattern = Regex("""^[A-Za-z0-9+/=_-]+$""")

private fun queryParams(qs: String): Map<String, String> {
    if (qs.isEmpty()) return emptyMap()
    val out = mutableMapOf<String, String>()
    for (pair in qs.split("&")) {
        if (pair.isEmpty()) continue
        val eq = pair.indexOf('=')
        val key = if (eq >= 0) pair.substring(0, eq) else pair
        val value = if (eq >= 0) pair.substring(eq + 1) else ""
        try {
            out[URLDecoder.decode(key, StandardCharsets.UTF_8.name())] =
                URLDecoder.decode(value, StandardCharsets.UTF_8.name())
        } catch (_: Exception) {
            return emptyMap()
        }
    }
    return out
}

/** Parses a decoded QR payload. Returns null for empty input. */
fun parsePayload(raw: String): ParsedPayload? {
    val text = raw.trim()
    if (text.isEmpty()) return null

    fun result(
        kind: PayloadKind,
        pa: String = "",
        pn: String = "",
        am: String = "",
        tn: String = "",
        cu: String = "INR",
    ) = ParsedPayload(text, kind, pa, pn, am, tn, cu)

    // Direct UPI link (also handles intent:// and upi://pay? variants).
    val upiMatch = upiLinkPattern.find(text) ?: paParamPattern.find(text)
    if (text.lowercase().startsWith("upi://") || upiMatch != null) {
        var qs = ""
        if (text.lowercase().startsWith("upi://")) {
            val q = text.indexOf('?')
            qs = if (q >= 0) text.substring(q + 1) else ""
        } else if (upiMatch != null) {
            qs = upiMatch.value.replaceFirst(Regex("""^[?&]"""), "")
            // If the text is a URL wrapping a UPI link, prefer the URL's query.
            if (text.contains('?') && !text.lowercase().contains("upi")) {
                qs = text.substring(text.indexOf('?') + 1)
            }
        }
        val params = queryParams(qs)
        val pa = (params["pa"] ?: "").trim()
        if (pa.isNotEmpty()) {
            return result(
                PayloadKind.UPI,
                pa = pa,
                pn = (params["pn"] ?: "").trim(),
                am = (params["am"] ?: "").trim(),
                tn = (params["tn"] ?: params["tr"] ?: "").trim(),
                cu = (params["cu"] ?: "INR").trim(),
            )
        }
    }

    // URL that itself contains pa=/vpa=/upi_id= in its query.
    if (httpPattern.containsMatchIn(text)) {
        val q = text.indexOf('?')
        if (q >= 0) {
            val qp = queryParams(text.substring(q + 1).substringBefore('#'))
            val pa2 = qp["pa"] ?: qp["vpa"] ?: qp["upi_id"] ?: ""
            if (pa2.contains('@') && pa2.indexOf('@') > 0) {
                return result(
                    PayloadKind.UPI,
                    pa = pa2,
                    pn = qp["pn"] ?: "",
                    am = qp["am"] ?: qp["amount"] ?: "",
                )
            }
        }
        return result(PayloadKind.WEB_LINK)
    }

    // Plain VPA like name@okhdfc.
    if (plainVpaPattern.containsMatchIn(text) && !text.contains(' ') && text.length < 80) {
        return result(PayloadKind.UPI, pa = text)
    }

    // Bharat QR EMVCo payload: look for a VPA anywhere, with 'upi' present.
    val vpaInText = vpaPattern.find(text)
    if (text.lowercase().contains("upi") && vpaInText != null) {
        return result(PayloadKind.UPI, pa = vpaInText.value)
    }

    // Closed-wallet schemes and signed/dynamic payloads expose no UPI ID.
    if ((schemePattern.containsMatchIn(text) && !text.lowercase().startsWith("upi://")) ||
        text.startsWith("000201") ||
        (text.length >= 60 && opaquePattern.matches(text))
    ) {
        return result(PayloadKind.WALLET_OR_SIGNED)
    }

    return result(PayloadKind.UNKNOWN)
}

/** UPI ID validation: `name@bank` shape. */
fun isValidPa(v: String): Boolean =
    Regex("""^[a-zA-Z0-9._\-]{2,}@[a-zA-Z]{2,}""").containsMatchIn(v.trim())

/** JS encodeURIComponent equivalent, matching the original buildLink. */
private fun encodeComponent(s: String): String {
    val unreserved = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.!~*'()"
    val sb = StringBuilder()
    for (b in s.toByteArray(StandardCharsets.UTF_8)) {
        val c = b.toInt().toChar()
        if (c in unreserved) sb.append(c)
        else sb.append(String.format(Locale.ROOT, "%%%02X", b.toInt() and 0xFF))
    }
    return sb.toString()
}

/**
 * Builds the standard UPI link from the (possibly edited) fields, exactly
 * like the original buildLink: pa first, pn when present, am formatted to
 * two decimals, cu=INR always, tn when present.
 *
 * A non-empty amount that fails [amountError] builds nothing (returns ""),
 * so no caller can generate a QR from bad input (#9); the UI shows the
 * inline error instead. Empty amount stays an open-amount link.
 */
fun buildUpiLink(pa: String, pn: String = "", am: String = "", tn: String = ""): String {
    val paT = pa.trim()
    if (paT.isEmpty()) return ""
    val parts = mutableListOf("pa=${encodeComponent(paT)}")
    val pnT = pn.trim()
    if (pnT.isNotEmpty()) parts.add("pn=${encodeComponent(pnT)}")
    val amT = am.trim()
    if (amT.isNotEmpty()) {
        val normalized = normalizedAmount(amT) ?: return ""
        parts.add("am=${encodeComponent(normalized)}")
    }
    parts.add("cu=INR")
    val tnT = tn.trim()
    if (tnT.isNotEmpty()) parts.add("tn=${encodeComponent(tnT)}")
    return "upi://pay?${parts.joinToString("&")}"
}
