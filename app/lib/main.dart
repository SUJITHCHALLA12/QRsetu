import 'dart:ui' as ui;

import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter/services.dart';
import 'package:image_picker/image_picker.dart';
import 'package:mobile_scanner/mobile_scanner.dart';
import 'package:qr_flutter/qr_flutter.dart';
import 'package:share_plus/share_plus.dart';
import 'package:url_launcher/url_launcher.dart';

import 'scanner_screen.dart';
import 'upi_parser.dart';

void main() {
  runApp(const QRsetuApp());
}

class QRsetuApp extends StatelessWidget {
  const QRsetuApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'QRsetu',
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(
          seedColor: Colors.teal,
          brightness: Brightness.dark,
        ),
        useMaterial3: true,
      ),
      home: const HomeScreen(),
    );
  }
}

/// A status message under the input buttons: a successful conversion, or an
/// honest explanation of why a QR can't be converted.
class _Status {
  const _Status(this.kind, this.message, {this.rawShown = ''});

  final PayloadKind kind;
  final String message;
  final String rawShown;

  Color get color => switch (kind) {
        PayloadKind.upi => Colors.green,
        PayloadKind.webLink => Colors.amber,
        PayloadKind.walletOrSigned => Colors.deepOrange,
        PayloadKind.unknown => Colors.redAccent,
      };

  IconData get icon => switch (kind) {
        PayloadKind.upi => Icons.check_circle,
        PayloadKind.webLink => Icons.link_off,
        PayloadKind.walletOrSigned => Icons.lock,
        PayloadKind.unknown => Icons.help_outline,
      };
}

class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key});

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  final _pa = TextEditingController();
  final _pn = TextEditingController();
  final _am = TextEditingController();
  final _tn = TextEditingController();
  final _cardKey = GlobalKey();

  _Status? _status;

  @override
  void dispose() {
    _pa.dispose();
    _pn.dispose();
    _am.dispose();
    _tn.dispose();
    super.dispose();
  }

  String get _link {
    if (!isValidPa(_pa.text)) return '';
    return buildUpiLink(
      pa: _pa.text,
      pn: _pn.text,
      am: _am.text,
      tn: _tn.text,
    );
  }

  void _snack(String msg) {
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(msg)));
  }

  // ---------- Input sources ----------

  Future<void> _scanWithCamera() async {
    final raw = await Navigator.of(context).push<String>(
      MaterialPageRoute(builder: (_) => const ScannerScreen()),
    );
    if (raw != null && raw.isNotEmpty) _handlePayload(raw);
  }

  Future<void> _pickFromGallery() async {
    final picked = await ImagePicker().pickImage(source: ImageSource.gallery);
    if (picked == null) return;
    final controller = MobileScannerController();
    try {
      final capture = await controller.analyzeImage(picked.path);
      String? raw;
      if (capture != null) {
        for (final barcode in capture.barcodes) {
          if (barcode.rawValue != null && barcode.rawValue!.isNotEmpty) {
            raw = barcode.rawValue;
            break;
          }
        }
      }
      if (raw == null) {
        setState(() {
          _status = const _Status(
            PayloadKind.unknown,
            'No QR code found in that image. Try a sharper, full-frame photo of the QR.',
          );
        });
        return;
      }
      _handlePayload(raw);
    } catch (_) {
      setState(() {
        _status = const _Status(
          PayloadKind.unknown,
          'That image could not be read. Try a clearer photo of the QR.',
        );
      });
    } finally {
      controller.dispose();
    }
  }

  Future<void> _pastePayload() async {
    final controller = TextEditingController();
    final raw = await showDialog<String>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('Paste a QR payload'),
        content: TextField(
          controller: controller,
          minLines: 3,
          maxLines: 6,
          decoration: const InputDecoration(
            hintText: 'e.g. upi://pay?pa=yourname@okhdfcbank&pn=Your%20Name&am=150&cu=INR',
            border: OutlineInputBorder(),
          ),
        ),
        actions: [
          TextButton(
            onPressed: () async {
              final data = await Clipboard.getData(Clipboard.kTextPlain);
              if (data?.text != null) controller.text = data!.text!;
            },
            child: const Text('Paste from clipboard'),
          ),
          TextButton(
            onPressed: () => Navigator.of(dialogContext).pop(),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.of(dialogContext).pop(controller.text),
            child: const Text('Convert'),
          ),
        ],
      ),
    );
    controller.dispose();
    if (raw != null) _handlePayload(raw);
  }

  // ---------- Conversion ----------

  void _handlePayload(String raw) {
    final parsed = parsePayload(raw);
    setState(() {
      if (parsed == null) {
        _status = const _Status(
          PayloadKind.unknown,
          'Nothing to decode — scan a QR, pick a QR image, or paste a UPI link first.',
        );
        return;
      }
      switch (parsed.kind) {
        case PayloadKind.upi:
          _pa.text = parsed.pa;
          _pn.text = parsed.pn;
          _am.text = parsed.am;
          _tn.text = parsed.tn;
          _status = _Status(
            PayloadKind.upi,
            'Converted. Found UPI ID ${parsed.pa}'
            '${parsed.pn.isNotEmpty ? ' for ${parsed.pn}' : ''}'
            '${parsed.am.isNotEmpty ? ' • ₹${parsed.am}' : ''}. '
            'Your standard UPI QR is ready below — check the details, then copy, open or share it.',
          );
        case PayloadKind.webLink:
          _status = _Status(
            PayloadKind.webLink,
            'This QR can\'t be converted directly. It only contains a website link, '
            'no UPI ID inside. Open the link once — if that page shows a UPI ID or a '
            'UPI QR, run that through QRsetu. If it never shows one, this payment has '
            'no PhonePe form.',
            rawShown: parsed.raw,
          );
        case PayloadKind.walletOrSigned:
          _status = _Status(
            PayloadKind.walletOrSigned,
            'This looks like a closed-wallet or signed/dynamic QR. Its payment '
            'details are locked inside one app or encrypted, so there is no UPI ID '
            'to extract — and QRsetu won\'t fake one. If the app that issued it '
            'shows a UPI ID or a standard UPI QR, run that through QRsetu instead.',
            rawShown: parsed.raw,
          );
        case PayloadKind.unknown:
          _status = _Status(
            PayloadKind.unknown,
            'Couldn\'t find a UPI ID in this QR. The decoded text is shown below. '
            'If you know the UPI ID (like name@okaxis), type it directly in the '
            'form and QRsetu will build the QR from it.',
            rawShown: parsed.raw,
          );
      }
    });
  }

  // ---------- Actions on the generated QR ----------

  Future<void> _copyLink() async {
    await Clipboard.setData(ClipboardData(text: _link));
    _snack('UPI link copied');
  }

  Future<void> _openInUpiApp() async {
    try {
      final ok = await launchUrl(
        Uri.parse(_link),
        mode: LaunchMode.externalApplication,
      );
      if (!ok) _snack('No UPI app found that can open this link.');
    } catch (_) {
      _snack('No UPI app found that can open this link.');
    }
  }

  Future<void> _shareCard() async {
    final boundary =
        _cardKey.currentContext?.findRenderObject() as RenderRepaintBoundary?;
    if (boundary == null) return;
    try {
      final image = await boundary.toImage(pixelRatio: 3);
      final byteData = await image.toByteData(format: ui.ImageByteFormat.png);
      if (byteData == null) return;
      final bytes = byteData.buffer.asUint8List();
      await SharePlus.instance.share(
        ShareParams(
          files: [
            XFile.fromData(bytes, name: 'qrsetu-qr.png', mimeType: 'image/png'),
          ],
          text: _link,
        ),
      );
    } catch (_) {
      _snack('Sharing failed on this device — you can screenshot the card instead.');
    }
  }

  // ---------- UI ----------

  @override
  Widget build(BuildContext context) {
    final link = _link;
    final paInvalid = _pa.text.trim().isNotEmpty && !isValidPa(_pa.text);
    return Scaffold(
      appBar: AppBar(title: const Text('QRsetu')),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          const Text(
            'Convert an "iPhone pay" QR into a normal QR that PhonePe — and '
            'every other UPI app — can scan.',
            style: TextStyle(fontSize: 16, fontWeight: FontWeight.w600),
          ),
          const SizedBox(height: 4),
          const Text(
            'Setu means bridge. Decoding happens on your phone — your QR '
            'images and payment details never leave the device.',
            style: TextStyle(color: Colors.white70),
          ),
          const SizedBox(height: 16),
          Wrap(
            spacing: 8,
            runSpacing: 8,
            children: [
              FilledButton.icon(
                onPressed: _scanWithCamera,
                icon: const Icon(Icons.qr_code_scanner),
                label: const Text('Scan with camera'),
              ),
              OutlinedButton.icon(
                onPressed: _pickFromGallery,
                icon: const Icon(Icons.photo_library),
                label: const Text('Pick from gallery'),
              ),
              OutlinedButton.icon(
                onPressed: _pastePayload,
                icon: const Icon(Icons.content_paste),
                label: const Text('Paste payload'),
              ),
            ],
          ),
          if (_status != null) ...[
            const SizedBox(height: 16),
            _StatusBanner(status: _status!),
          ],
          const SizedBox(height: 20),
          TextField(
            controller: _pa,
            onChanged: (_) => setState(() {}),
            decoration: InputDecoration(
              labelText: 'UPI ID',
              hintText: 'name@okhdfcbank',
              border: const OutlineInputBorder(),
              errorText: paInvalid
                  ? 'That doesn\'t look like a UPI ID — it should look like name@okhdfcbank'
                  : null,
            ),
          ),
          const SizedBox(height: 12),
          TextField(
            controller: _pn,
            onChanged: (_) => setState(() {}),
            decoration: const InputDecoration(
              labelText: 'Payee name (optional)',
              border: OutlineInputBorder(),
            ),
          ),
          const SizedBox(height: 12),
          TextField(
            controller: _am,
            onChanged: (_) => setState(() {}),
            keyboardType: const TextInputType.numberWithOptions(decimal: true),
            decoration: const InputDecoration(
              labelText: 'Amount ₹ (optional — clear it to let the payer choose)',
              border: OutlineInputBorder(),
            ),
          ),
          const SizedBox(height: 12),
          TextField(
            controller: _tn,
            onChanged: (_) => setState(() {}),
            decoration: const InputDecoration(
              labelText: 'Note (optional)',
              border: OutlineInputBorder(),
            ),
          ),
          const SizedBox(height: 20),
          if (link.isEmpty)
            const Text(
              'Enter a UPI ID to generate your QR — scan a QR above, or type '
              'a UPI ID like name@okhdfcbank.',
              style: TextStyle(color: Colors.white70),
            )
          else ...[
            Center(
              child: RepaintBoundary(
                key: _cardKey,
                child: _ShareCard(
                  link: link,
                  pa: _pa.text.trim(),
                  pn: _pn.text.trim(),
                  am: _am.text.trim(),
                ),
              ),
            ),
            const SizedBox(height: 12),
            SelectableText(
              link,
              style: const TextStyle(fontFamily: 'monospace', fontSize: 12),
            ),
            const SizedBox(height: 12),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                FilledButton.icon(
                  onPressed: _copyLink,
                  icon: const Icon(Icons.copy),
                  label: const Text('Copy UPI link'),
                ),
                OutlinedButton.icon(
                  onPressed: _openInUpiApp,
                  icon: const Icon(Icons.open_in_new),
                  label: const Text('Open in UPI app'),
                ),
                OutlinedButton.icon(
                  onPressed: _shareCard,
                  icon: const Icon(Icons.share),
                  label: const Text('Share QR card'),
                ),
              ],
            ),
          ],
          const SizedBox(height: 24),
          const Text(
            'Always verify the UPI ID and name on your payment app\'s '
            'confirmation screen before paying.',
            style: TextStyle(color: Colors.white54, fontSize: 12),
          ),
        ],
      ),
    );
  }
}

class _StatusBanner extends StatelessWidget {
  const _StatusBanner({required this.status});

  final _Status status;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        border: Border.all(color: status.color),
        borderRadius: BorderRadius.circular(8),
        color: status.color.withValues(alpha: 0.12),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Icon(status.icon, color: status.color, size: 20),
              const SizedBox(width: 8),
              Expanded(child: Text(status.message)),
            ],
          ),
          if (status.rawShown.isNotEmpty) ...[
            const SizedBox(height: 8),
            SelectableText(
              status.rawShown.length > 420
                  ? '${status.rawShown.substring(0, 420)}…'
                  : status.rawShown,
              style: const TextStyle(fontFamily: 'monospace', fontSize: 11),
            ),
          ],
        ],
      ),
    );
  }
}

/// The white QR card — also what gets shared as an image.
class _ShareCard extends StatelessWidget {
  const _ShareCard({
    required this.link,
    required this.pa,
    required this.pn,
    required this.am,
  });

  final String link;
  final String pa;
  final String pn;
  final String am;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(20),
      decoration: BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.circular(16),
      ),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          QrImageView(
            data: link,
            version: QrVersions.auto,
            size: 240,
            backgroundColor: Colors.white,
          ),
          const SizedBox(height: 8),
          if (pn.isNotEmpty)
            Text(
              'Pay $pn',
              style: const TextStyle(
                color: Colors.black,
                fontSize: 18,
                fontWeight: FontWeight.w700,
              ),
            ),
          Text(pa, style: const TextStyle(color: Colors.black87)),
          if (am.isNotEmpty)
            Text(
              '₹$am',
              style: const TextStyle(
                color: Colors.black,
                fontSize: 16,
                fontWeight: FontWeight.w600,
              ),
            ),
          const SizedBox(height: 4),
          const Text(
            'Scan with any UPI app • Made with QRsetu',
            style: TextStyle(color: Colors.black54, fontSize: 11),
          ),
        ],
      ),
    );
  }
}
