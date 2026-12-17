package com.qrsetu.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Amount validation and formatting (#9). */
class AmountTest {

    @Test fun emptyAmountIsOpenAmountAndValid() {
        assertNull(amountError(""))
        assertNull(amountError("   "))
        assertNull(normalizedAmount(""))
        assertNull(formatAmountDisplay(""))
    }

    @Test fun plainDecimalAmountsAreValid() {
        for (valid in listOf("100", "100.5", "100.50", "0.01", "1", "00100", " 250 ")) {
            assertNull("expected valid: $valid", amountError(valid))
        }
    }

    @Test fun negativeAndZeroAmountsAreRejected() {
        assertNotNull(amountError("-5"))
        assertNotNull(amountError("-0.50"))
        assertNotNull(amountError("0"))
        assertNotNull(amountError("0.00"))
    }

    @Test fun moreThanTwoDecimalPlacesIsRejectedNotRounded() {
        assertNotNull(amountError("10.999"))
        assertNotNull(amountError("0.001"))
    }

    @Test fun nonPlainDecimalFormsAreRejected() {
        for (invalid in listOf(
            "abc", "1,000", "1 000", "1e3", "NaN", "Infinity", "+5", ".5", "5.",
            "₹100", "100rs", "10.5.2", "--5",
        )) {
            assertNotNull("expected invalid: $invalid", amountError(invalid))
            assertNull(normalizedAmount(invalid))
        }
    }

    @Test fun absurdlyLargeAmountIsRejected() {
        assertNotNull(amountError("1000000000"))
        assertNull(amountError("999999999.99"))
    }

    @Test fun normalizedAmountAlwaysHasTwoDecimals() {
        assertEquals("100.00", normalizedAmount("100"))
        assertEquals("99.50", normalizedAmount("99.5"))
        assertEquals("0.10", normalizedAmount("0.1"))
        assertEquals("100.00", normalizedAmount("00100"))
        assertEquals("250.00", normalizedAmount(" 250 "))
    }

    @Test fun displayUsesIndianGrouping() {
        assertEquals("100", formatAmountDisplay("100"))
        assertEquals("1,000", formatAmountDisplay("1000"))
        assertEquals("1,00,000", formatAmountDisplay("100000"))
        assertEquals("1,00,00,000", formatAmountDisplay("10000000"))
        assertEquals("12,34,567.89", formatAmountDisplay("1234567.89"))
    }

    @Test fun displayShowsPaiseOnlyWhenNonZero() {
        assertEquals("100.50", formatAmountDisplay("100.5"))
        assertEquals("0.50", formatAmountDisplay("0.50"))
        assertEquals("100", formatAmountDisplay("100.00"))
        assertNull(formatAmountDisplay("10.999"))
    }
}
