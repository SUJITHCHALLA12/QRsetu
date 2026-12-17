package com.qrsetu.app

import java.math.BigDecimal

/**
 * Amount entry rules for QRsetu (#9).
 *
 * An amount must never produce an invalid UPI URI or a surprising value at
 * payment time, so entry is validated strictly instead of being parsed
 * leniently: only plain decimal amounts with at most two decimal places
 * (paise) are accepted. Empty means an open-amount QR, which is allowed.
 * Anything else — negatives, zero, commas, exponent notation, "NaN",
 * three decimal places that would silently round — is an inline error,
 * and no QR is generated from it (see [buildUpiLink]).
 */
private val amountPattern = Regex("""^\d+(\.\d{1,2})?$""")
private val maxAmount = BigDecimal("999999999.99")

/**
 * Returns a user-facing error for [raw], or null when the amount is valid
 * or empty (open amount).
 */
fun amountError(raw: String): String? {
    val value = raw.trim()
    if (value.isEmpty()) return null
    if (value.startsWith("-")) return "Amount can't be negative"
    if (value.contains(',')) return "Enter the amount without commas, like 1000.50"
    val dot = value.indexOf('.')
    if (dot > 0 &&
        value.substring(0, dot).all { it.isDigit() } &&
        value.substring(dot + 1).length > 2 &&
        value.substring(dot + 1).all { it.isDigit() }
    ) {
        return "Use at most 2 decimal places (paise)"
    }
    if (!amountPattern.matches(value)) return "Enter a valid amount, like 100 or 100.50"
    val parsed = BigDecimal(value)
    if (parsed.signum() == 0) return "Amount must be more than ₹0"
    if (parsed > maxAmount) return "Amount is too large"
    return null
}

/**
 * Canonical URI form of a valid amount: always two decimals, so
 * `100` -> `100.00` and `99.5` -> `99.50`. Null when empty or invalid.
 */
fun normalizedAmount(raw: String): String? {
    if (raw.isBlank() || amountError(raw) != null) return null
    return BigDecimal(raw.trim()).setScale(2).toPlainString()
}

/**
 * Grouped display form for the UI, using Indian digit grouping
 * (thousand / lakh / crore): `100000` -> `1,00,000`,
 * `1234567.89` -> `12,34,567.89`. Paise are shown only when non-zero.
 * Null when empty or invalid.
 */
fun formatAmountDisplay(raw: String): String? {
    val normalized = normalizedAmount(raw) ?: return null
    val parts = normalized.split(".")
    val grouped = indianGroup(parts[0])
    return if (parts[1] == "00") grouped else "$grouped.${parts[1]}"
}

private fun indianGroup(digits: String): String {
    val trimmed = digits.trimStart('0').ifEmpty { "0" }
    if (trimmed.length <= 3) return trimmed
    val lastThree = trimmed.takeLast(3)
    var rest = trimmed.dropLast(3)
    val groups = mutableListOf<String>()
    while (rest.length > 2) {
        groups.add(0, rest.takeLast(2))
        rest = rest.dropLast(2)
    }
    if (rest.isNotEmpty()) groups.add(0, rest)
    return (groups + lastThree).joinToString(",")
}
