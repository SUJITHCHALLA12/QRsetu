package com.qrsetu.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ported from the Flutter app's upi_parser_test.dart (21 tests). */
class UpiParserTest {

    @Test fun fullUpiLinkExtractsAllFields() {
        val p = parsePayload(
            "upi://pay?pa=demo.store@okhdfcbank&pn=Demo%20Store&am=250&cu=INR&tn=Sample%20payment"
        )!!
        assertEquals(PayloadKind.UPI, p.kind)
        assertEquals("demo.store@okhdfcbank", p.pa)
        assertEquals("Demo Store", p.pn)
        assertEquals("250", p.am)
        assertEquals("Sample payment", p.tn)
        assertEquals("INR", p.cu)
    }

    @Test fun upiLinkWithoutAmountOrNameStillConverts() {
        val p = parsePayload("upi://pay?pa=shop@okaxis")!!
        assertEquals(PayloadKind.UPI, p.kind)
        assertEquals("shop@okaxis", p.pa)
        assertEquals("", p.pn)
        assertEquals("", p.am)
        assertEquals("INR", p.cu)
    }

    @Test fun uppercaseUpiSchemeStillYieldsVpaViaFallback() {
        val p = parsePayload("UPI://PAY?PA=User@OkIcici&PN=User")!!
        assertEquals(PayloadKind.UPI, p.kind)
        assertEquals("User@OkIcici", p.pa)
    }

    @Test fun parametersInDifferentOrderAreFound() {
        val p = parsePayload("upi://pay?am=99.5&pn=Tea%20Stall&pa=tea@okhdfc")!!
        assertEquals(PayloadKind.UPI, p.kind)
        assertEquals("tea@okhdfc", p.pa)
        assertEquals("Tea Stall", p.pn)
        assertEquals("99.5", p.am)
    }

    @Test fun tnFallsBackToTr() {
        val p = parsePayload("upi://pay?pa=a@okaxis&tr=Order42")!!
        assertEquals("Order42", p.tn)
    }

    @Test fun plainUpiIdConverts() {
        val p = parsePayload("name@okhdfcbank")!!
        assertEquals(PayloadKind.UPI, p.kind)
        assertEquals("name@okhdfcbank", p.pa)
    }

    @Test fun httpUrlCarryingUpiParamsConverts() {
        val p = parsePayload(
            "https://pay.example.com/qr?vpa=merchant@okicici&pn=Merchant&amount=499"
        )!!
        assertEquals(PayloadKind.UPI, p.kind)
        assertEquals("merchant@okicici", p.pa)
        assertEquals("Merchant", p.pn)
        assertEquals("499", p.am)
    }

    @Test fun bharatQrEmvcoTextWithVpaConverts() {
        val p = parsePayload(
            "00020101021226560010com.upi0213::test@okaxis::5204479953033565802IN5910Test Store6009Bengaluru6234010708TestNote6304ABCD"
        )!!
        assertEquals(PayloadKind.UPI, p.kind)
        assertEquals("test@okaxis", p.pa)
    }

    @Test fun emptyInputReturnsNull() {
        assertNull(parsePayload(""))
        assertNull(parsePayload("   "))
    }

    @Test fun webLinkOnlyQrIsWebLink() {
        val p = parsePayload("https://rzp.io/l/example-payment-page")!!
        assertEquals(PayloadKind.WEB_LINK, p.kind)
        assertEquals("", p.pa)
    }

    @Test fun closedWalletSchemeIsWalletOrSigned() {
        val p = parsePayload("paytmmp://pay?feature=wallet&ref=123456")!!
        assertEquals(PayloadKind.WALLET_OR_SIGNED, p.kind)
        assertEquals("", p.pa)
    }

    @Test fun emvcoWithNoReadableUpiTagIsWalletOrSigned() {
        val p = parsePayload(
            "00020101021138570010A000000727012700069704220011MOMOWALLET02080000000005405204497853037045802VN5405500005802VN5910Wallet User6009Ho Chi Minh62360107OnVxHa0708QRCODE016304ABCD"
        )!!
        assertEquals(PayloadKind.WALLET_OR_SIGNED, p.kind)
    }

    @Test fun longOpaqueBlobIsWalletOrSigned() {
        val p = parsePayload("A".repeat(40) + "B".repeat(40))!!
        assertEquals(PayloadKind.WALLET_OR_SIGNED, p.kind)
    }

    @Test fun randomTextIsUnknown() {
        val p = parsePayload("hello world, this is not a payment QR")!!
        assertEquals(PayloadKind.UNKNOWN, p.kind)
        assertEquals("", p.pa)
    }

    @Test fun upiLinkWithNoPaIsNotWalletOrSigned() {
        val p = parsePayload("upi://pay?pn=No%20Id%20Here")!!
        assertNotEquals(PayloadKind.WALLET_OR_SIGNED, p.kind)
        assertNotEquals(PayloadKind.UPI, p.kind)
    }

    @Test fun isValidPaAcceptsNormalVpas() {
        assertTrue(isValidPa("name@okhdfcbank"))
        assertTrue(isValidPa("demo.store@okaxis"))
        assertTrue(isValidPa("a.b-c_d@okicici"))
    }

    @Test fun isValidPaRejectsMalformedVpas() {
        assertFalse(isValidPa(""))
        assertFalse(isValidPa("no-at-sign"))
        assertFalse(isValidPa("x@okaxis"))
        assertFalse(isValidPa("name@x"))
    }

    @Test fun buildUpiLinkStandardOrder() {
        assertEquals(
            "upi://pay?pa=demo.store%40okhdfcbank&pn=Demo%20Store&am=250.00&cu=INR&tn=Sample%20payment",
            buildUpiLink("demo.store@okhdfcbank", "Demo Store", "250", "Sample payment"),
        )
    }

    @Test fun buildUpiLinkOmitsEmptyOptionals() {
        assertEquals(
            "upi://pay?pa=shop%40okaxis&cu=INR",
            buildUpiLink("shop@okaxis"),
        )
    }

    @Test fun buildUpiLinkDropsNonNumericAmount() {
        assertEquals(
            "upi://pay?pa=shop%40okaxis&cu=INR",
            buildUpiLink("shop@okaxis", am = "abc"),
        )
    }

    @Test fun buildUpiLinkEmptyPaBuildsNothing() {
        assertEquals("", buildUpiLink("  "))
    }
}
