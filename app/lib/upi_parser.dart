/// UPI payload parsing for QRsetu.
///
/// This is a Dart port of the parser in the QRsetu web app (index.html,
/// `parsePayload` / `buildLink` / `isValidPa`). Keep the two in sync: the
/// web app is the reference behaviour.
///
/// The parser never invents payment details. If a payload holds no readable
/// UPI ID it says so, classified by [PayloadKind], so the UI can explain
/// honestly why the QR can't be converted.
library;

/// What a decoded QR payload turned out to be.
enum PayloadKind {
  /// A UPI payment payload — [ParsedPayload.pa] holds the UPI ID.
  upi,

  /// An http(s) link with no UPI ID inside (payment-page QR).
  webLink,

  /// A closed-wallet scheme or a signed/dynamic/EMVCo payload whose payment
  /// details are not readable — nothing to extract.
  walletOrSigned,

  /// Something else entirely; no UPI ID could be found.
  unknown,
}

/// Result of parsing one decoded QR payload.
class ParsedPayload {
  const ParsedPayload({
    required this.raw,
    required this.kind,
    this.pa = '',
    this.pn = '',
    this.am = '',
    this.tn = '',
    this.cu = 'INR',
  });

  /// The payload text as decoded (trimmed).
  final String raw;

  /// Classification of the payload.
  final PayloadKind kind;

  /// UPI ID / VPA (`pa`) — only meaningful when [kind] is [PayloadKind.upi].
  final String pa;

  /// Payee name (`pn`).
  final String pn;

  /// Amount (`am`), as written in the payload; may be empty.
  final String am;

  /// Transaction note (`tn`, falling back to `tr` like the web app).
  final String tn;

  /// Currency (`cu`), defaults to INR.
  final String cu;

  bool get isUpi => kind == PayloadKind.upi;
}

final RegExp _upiLinkPattern = RegExp(
  r'upi://pay\?([^\s"<>]+)',
  caseSensitive: false,
);
final RegExp _paParamPattern = RegExp(
  r'[?&](pa=[^\s"<>]+)',
  caseSensitive: false,
);
final RegExp _vpaPattern = RegExp(r'[a-zA-Z0-9._\-]{2,}@[a-zA-Z]{2,}[a-zA-Z0-9]*');
final RegExp _plainVpaPattern = RegExp(
  r'^[a-zA-Z0-9._\-]{2,}@[a-zA-Z]{2,}[a-zA-Z0-9]*',
);
final RegExp _httpPattern = RegExp(r'^https?://', caseSensitive: false);
final RegExp _schemePattern = RegExp(r'^[a-zA-Z][a-zA-Z0-9+.\-]*://');
final RegExp _opaquePattern = RegExp(r'^[A-Za-z0-9+/=_-]+$');

Map<String, String> _queryParams(String qs) {
  try {
    return Uri.splitQueryString(qs);
  } catch (_) {
    return const {};
  }
}

/// Parses a decoded QR payload. Returns null for empty input, mirroring the
/// web app.
ParsedPayload? parsePayload(String raw) {
  if (raw.isEmpty) return null;
  final text = raw.trim();
  if (text.isEmpty) return null;

  ParsedPayload result(PayloadKind kind,
          {String pa = '', String pn = '', String am = '', String tn = '', String cu = 'INR'}) =>
      ParsedPayload(raw: text, kind: kind, pa: pa, pn: pn, am: am, tn: tn, cu: cu);

  // Direct UPI link (also handles intent:// and upi://pay? variants).
  final upiMatch = _upiLinkPattern.firstMatch(text) ?? _paParamPattern.firstMatch(text);
  if (text.toLowerCase().startsWith('upi://') || upiMatch != null) {
    var qs = '';
    if (text.toLowerCase().startsWith('upi://')) {
      final q = text.indexOf('?');
      qs = q >= 0 ? text.substring(q + 1) : '';
    } else if (upiMatch != null) {
      qs = upiMatch.group(0)!.replaceFirst(RegExp(r'^[?&]'), '');
      // If the text is a URL wrapping a UPI link, prefer the URL's query.
      if (text.contains('?') && !text.toLowerCase().contains('upi')) {
        qs = text.substring(text.indexOf('?') + 1);
      }
    }
    final params = _queryParams(qs);
    final pa = (params['pa'] ?? '').trim();
    if (pa.isNotEmpty) {
      return result(
        PayloadKind.upi,
        pa: pa,
        pn: (params['pn'] ?? '').trim(),
        am: (params['am'] ?? '').trim(),
        tn: (params['tn'] ?? params['tr'] ?? '').trim(),
        cu: (params['cu'] ?? 'INR').trim(),
      );
    }
  }

  // URL that itself contains pa= in its query (payment-page redirect etc.).
  if (_httpPattern.hasMatch(text)) {
    try {
      final u = Uri.parse(text);
      final qp = u.queryParameters;
      final pa2 = qp['pa'] ?? qp['vpa'] ?? qp['upi_id'] ?? '';
      if (pa2.contains('@') && pa2.indexOf('@') > 0) {
        return result(
          PayloadKind.upi,
          pa: pa2,
          pn: qp['pn'] ?? '',
          am: qp['am'] ?? qp['amount'] ?? '',
        );
      }
    } catch (_) {
      // Fall through to the web-link classification below.
    }
    return result(PayloadKind.webLink);
  }

  // Plain VPA like name@okhdfc.
  if (_plainVpaPattern.hasMatch(text) && !text.contains(' ') && text.length < 80) {
    return result(PayloadKind.upi, pa: text);
  }

  // Bharat QR EMVCo payload: look for a VPA anywhere, with 'upi' present.
  final vpaInText = _vpaPattern.firstMatch(text);
  if (text.toLowerCase().contains('upi') && vpaInText != null) {
    return result(PayloadKind.upi, pa: vpaInText.group(0)!);
  }

  // Closed-wallet schemes and signed/dynamic payloads: a non-http app scheme
  // (paytmmp://, phonepe://, intent://…), an EMVCo payload with no readable
  // UPI tag (starts with 000201), or a long opaque encoded blob. None of
  // these expose a UPI ID, so there is nothing to convert.
  if ((_schemePattern.hasMatch(text) && !text.toLowerCase().startsWith('upi://')) ||
      text.startsWith('000201') ||
      (text.length >= 60 && _opaquePattern.hasMatch(text))) {
    return result(PayloadKind.walletOrSigned);
  }

  return result(PayloadKind.unknown);
}

/// The web app's UPI ID validation: `name@bank` shape.
bool isValidPa(String v) {
  return RegExp(r'^[a-zA-Z0-9._\-]{2,}@[a-zA-Z]{2,}').hasMatch(v.trim());
}

/// Builds the standard UPI link from the (possibly edited) fields, exactly
/// like the web app's buildLink: pa first, pn when present, am formatted to
/// two decimals when numeric, cu=INR always, tn when present.
String buildUpiLink({
  required String pa,
  String pn = '',
  String am = '',
  String tn = '',
}) {
  final paT = pa.trim();
  if (paT.isEmpty) return '';
  final parts = <String>['pa=${Uri.encodeComponent(paT)}'];
  final pnT = pn.trim();
  if (pnT.isNotEmpty) parts.add('pn=${Uri.encodeComponent(pnT)}');
  final amT = am.trim();
  final amValue = double.tryParse(amT);
  if (amT.isNotEmpty && amValue != null) {
    parts.add('am=${Uri.encodeComponent(amValue.toStringAsFixed(2))}');
  }
  parts.add('cu=INR');
  final tnT = tn.trim();
  if (tnT.isNotEmpty) parts.add('tn=${Uri.encodeComponent(tnT)}');
  return 'upi://pay?${parts.join('&')}';
}
