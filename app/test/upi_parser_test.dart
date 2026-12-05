import 'package:flutter_test/flutter_test.dart';
import 'package:qrsetu/upi_parser.dart';

void main() {
  group('parsePayload — UPI payloads', () {
    test('full UPI link extracts pa, pn, am, tn, cu', () {
      final p = parsePayload(
        'upi://pay?pa=demo.store@okhdfcbank&pn=Demo%20Store&am=250&cu=INR&tn=Sample%20payment',
      )!;
      expect(p.kind, PayloadKind.upi);
      expect(p.pa, 'demo.store@okhdfcbank');
      expect(p.pn, 'Demo Store');
      expect(p.am, '250');
      expect(p.tn, 'Sample payment');
      expect(p.cu, 'INR');
    });

    test('UPI link without amount or name still converts', () {
      final p = parsePayload('upi://pay?pa=shop@okaxis')!;
      expect(p.kind, PayloadKind.upi);
      expect(p.pa, 'shop@okaxis');
      expect(p.pn, '');
      expect(p.am, '');
      expect(p.cu, 'INR');
    });

    test('uppercase UPI scheme still yields the VPA via the fallback', () {
      // URLSearchParams in the web app is case-sensitive about keys, so PA=
      // yields no pa there; both implementations then find the VPA through
      // the "contains upi + VPA pattern" fallback. Parity with the web app.
      final p = parsePayload('UPI://PAY?PA=User@OkIcici&PN=User')!;
      expect(p.kind, PayloadKind.upi);
      expect(p.pa, 'User@OkIcici');
    });

    test('parameters in a different order are found', () {
      final p = parsePayload('upi://pay?am=99.5&pn=Tea%20Stall&pa=tea@okhdfc')!;
      expect(p.kind, PayloadKind.upi);
      expect(p.pa, 'tea@okhdfc');
      expect(p.pn, 'Tea Stall');
      expect(p.am, '99.5');
    });

    test('tn falls back to tr like the web app', () {
      final p = parsePayload('upi://pay?pa=a@okaxis&tr=Order42')!;
      expect(p.tn, 'Order42');
    });

    test('plain UPI ID typed or pasted converts', () {
      final p = parsePayload('name@okhdfcbank')!;
      expect(p.kind, PayloadKind.upi);
      expect(p.pa, 'name@okhdfcbank');
    });

    test('http URL carrying UPI params in its query converts', () {
      // Uses vpa= so the URL-query branch (not the ?pa= branch) is exercised,
      // including its amount -> am fallback — same order as the web app.
      final p = parsePayload(
        'https://pay.example.com/qr?vpa=merchant@okicici&pn=Merchant&amount=499',
      )!;
      expect(p.kind, PayloadKind.upi);
      expect(p.pa, 'merchant@okicici');
      expect(p.pn, 'Merchant');
      expect(p.am, '499');
    });

    test('Bharat QR EMVCo text containing a UPI VPA converts', () {
      final p = parsePayload(
        '00020101021226560010com.upi0213::test@okaxis::5204479953033565802IN5910Test Store6009Bengaluru6234010708TestNote6304ABCD',
      )!;
      expect(p.kind, PayloadKind.upi);
      expect(p.pa, 'test@okaxis');
    });
  });

  group('parsePayload — honest failures', () {
    test('empty input returns null', () {
      expect(parsePayload(''), isNull);
      expect(parsePayload('   '), isNull);
    });

    test('web-link-only QR is a webLink, never a fake UPI result', () {
      final p = parsePayload('https://rzp.io/l/example-payment-page')!;
      expect(p.kind, PayloadKind.webLink);
      expect(p.pa, '');
    });

    test('closed-wallet scheme payload is walletOrSigned', () {
      final p = parsePayload('paytmmp://pay?feature=wallet&ref=123456')!;
      expect(p.kind, PayloadKind.walletOrSigned);
      expect(p.pa, '');
    });

    test('EMVCo payload with no readable UPI tag is walletOrSigned', () {
      final p = parsePayload(
        '00020101021138570010A000000727012700069704220011MOMOWALLET02080000000005405204497853037045802VN5405500005802VN5910Wallet User6009Ho Chi Minh62360107OnVxHa0708QRCODE016304ABCD',
      )!;
      expect(p.kind, PayloadKind.walletOrSigned);
    });

    test('long opaque encoded blob is walletOrSigned', () {
      final blob = 'A' * 40 + 'B' * 40;
      final p = parsePayload(blob)!;
      expect(p.kind, PayloadKind.walletOrSigned);
    });

    test('random text is unknown', () {
      final p = parsePayload('hello world, this is not a payment QR')!;
      expect(p.kind, PayloadKind.unknown);
      expect(p.pa, '');
    });

    test('UPI link with no pa is not walletOrSigned', () {
      final p = parsePayload('upi://pay?pn=No%20Id%20Here')!;
      expect(p.kind, isNot(PayloadKind.walletOrSigned));
      expect(p.kind, isNot(PayloadKind.upi));
    });
  });

  group('isValidPa', () {
    test('accepts normal VPAs', () {
      expect(isValidPa('name@okhdfcbank'), isTrue);
      expect(isValidPa('demo.store@okaxis'), isTrue);
      expect(isValidPa('a.b-c_d@okicici'), isTrue);
    });

    test('rejects malformed VPAs', () {
      expect(isValidPa(''), isFalse);
      expect(isValidPa('no-at-sign'), isFalse);
      expect(isValidPa('x@okaxis'), isFalse);
      expect(isValidPa('name@x'), isFalse);
    });
  });

  group('buildUpiLink', () {
    test('builds the standard link in web order', () {
      final link = buildUpiLink(
        pa: 'demo.store@okhdfcbank',
        pn: 'Demo Store',
        am: '250',
        tn: 'Sample payment',
      );
      expect(
        link,
        'upi://pay?pa=demo.store%40okhdfcbank&pn=Demo%20Store&am=250.00&cu=INR&tn=Sample%20payment',
      );
    });

    test('omits empty optional fields but always carries cu=INR', () {
      expect(
        buildUpiLink(pa: 'shop@okaxis'),
        'upi://pay?pa=shop%40okaxis&cu=INR',
      );
    });

    test('non-numeric amount is dropped, like the web app', () {
      expect(
        buildUpiLink(pa: 'shop@okaxis', am: 'abc'),
        'upi://pay?pa=shop%40okaxis&cu=INR',
      );
    });

    test('empty pa builds nothing', () {
      expect(buildUpiLink(pa: '  '), '');
    });
  });
}
