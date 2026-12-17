package com.qrsetu.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private val Bg = Color(0xFF0F172A)
private val Panel = Color(0xFF1E293B)
private val Ink = Color(0xFFE2E8F0)
private val Muted = Color(0xFF94A3B8)
private val Blue = Color(0xFF60A5FA)
private val Green = Color(0xFF4ADE80)
private val Red = Color(0xFFF87171)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Green,
                    secondary = Blue,
                    background = Bg,
                    surface = Panel,
                    onBackground = Ink,
                    onSurface = Ink,
                    error = Red,
                    onError = Bg,
                ),
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Bg) {
                    QRsetuApp()
                }
            }
        }
    }
}

private data class Status(val text: String, val ok: Boolean)

@OptIn(ExperimentalGetImage::class)
@Composable
private fun QRsetuApp(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val historyStore = remember { HistoryStore(context) }

    var pa by remember { mutableStateOf("") }
    var pn by remember { mutableStateOf("") }
    var am by remember { mutableStateOf("") }
    var tn by remember { mutableStateOf("") }
    var paste by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<Status?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(historyStore.load()) }

    fun applyPayload(raw: String) {
        val parsed = parsePayload(raw)
        when {
            parsed == null ->
                status = Status("Nothing to convert — the payload was empty.", false)
            parsed.isUpi -> {
                pa = parsed.pa
                pn = parsed.pn
                am = parsed.am
                tn = parsed.tn
                status = Status(
                    "Converted. Check the details below, then copy, open or share your standard UPI QR.",
                    true,
                )
                history = historyStore.add(
                    HistoryEntry(parsed.pa, parsed.pn, parsed.am, parsed.tn, System.currentTimeMillis()),
                )
            }
            parsed.kind == PayloadKind.WEB_LINK ->
                status = Status(
                    "Can't convert this QR: it only holds a web payment link, no UPI ID inside.",
                    false,
                )
            parsed.kind == PayloadKind.WALLET_OR_SIGNED ->
                status = Status(
                    "Can't convert this QR: it's a closed-wallet or signed/dynamic payload with no readable UPI ID.",
                    false,
                )
            else ->
                status = Status("Can't convert this QR: no UPI ID could be found in it.", false)
        }
    }

    val cameraPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) scanning = true
        else status = Status("Camera permission denied — use gallery or paste instead.", false)
    }

    val galleryPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) decodeGalleryImage(context, uri) { raw ->
            if (raw != null) applyPayload(raw)
            else status = Status("No QR code found in that image.", false)
        }
    }

    if (scanning) {
        ScannerScreen(
            onResult = { raw ->
                scanning = false
                applyPayload(raw)
            },
            onClose = { scanning = false },
        )
        return
    }

    val link = buildUpiLink(pa, pn, am, tn)
    val paValid = isValidPa(pa)
    val amountErr = amountError(am)
    val amountDisplay = formatAmountDisplay(am)
    // No QR from bad input (#9): an invalid amount blocks generation and
    // the inline error under the field explains why.
    val qr = remember(link, paValid, amountErr) {
        if (paValid && amountErr == null) qrBitmap(link) else null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        Text(
            "QRsetu", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Ink,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            "Convert a payment QR into a standard UPI QR that PhonePe, GPay and Paytm can scan. Everything happens on your phone.",
            color = Muted, fontSize = 15.sp,
        )

        // Icons inside text-labelled buttons are decorative (contentDescription
        // = null) so TalkBack reads the button label once (#11).
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    if (ContextCompat.checkSelfPermission(
                            context, Manifest.permission.CAMERA,
                        ) == PackageManager.PERMISSION_GRANTED
                    ) scanning = true
                    else cameraPermission.launch(Manifest.permission.CAMERA)
                },
                colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Bg),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text("Scan QR")
            }
            OutlinedButton(
                onClick = { galleryPicker.launch("image/*") },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Icon(Icons.Filled.Image, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text("From gallery")
            }
        }

        OutlinedTextField(
            value = paste,
            onValueChange = { paste = it },
            label = { Text("Paste QR payload or UPI ID") },
            modifier = Modifier.fillMaxWidth(),
            colors = fieldColors(),
        )
        OutlinedButton(
            onClick = { applyPayload(paste) },
            enabled = paste.isNotBlank(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text("Convert pasted text") }

        status?.let { s ->
            Card(
                colors = CardDefaults.cardColors(containerColor = Panel),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            ) {
                Text(
                    s.text,
                    color = if (s.ok) Green else Red,
                    modifier = Modifier.padding(14.dp),
                    fontSize = 15.sp,
                )
            }
        }

        Text(
            "Payment details", fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
            color = Ink, modifier = Modifier.semantics { heading() },
        )
        OutlinedTextField(
            value = pa, onValueChange = { pa = it },
            label = { Text("UPI ID (pa)") },
            isError = pa.isNotBlank() && !paValid,
            supportingText = {
                if (pa.isNotBlank() && !paValid) Text("Doesn't look like name@bank")
            },
            modifier = Modifier.fillMaxWidth(), colors = fieldColors(), singleLine = true,
        )
        OutlinedTextField(
            value = pn, onValueChange = { pn = it },
            label = { Text("Payee name (pn, optional)") },
            modifier = Modifier.fillMaxWidth(), colors = fieldColors(), singleLine = true,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = am, onValueChange = { am = it },
                label = { Text("Amount ₹ (optional)") },
                isError = amountErr != null,
                supportingText = {
                    amountErr?.let { Text(it) }
                        ?: amountDisplay?.let { Text("₹$it") }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                colors = fieldColors(), singleLine = true,
            )
            OutlinedTextField(
                value = tn, onValueChange = { tn = it },
                label = { Text("Note (optional)") },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp), colors = fieldColors(), singleLine = true,
            )
        }

        if (qr != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Image(
                        bitmap = qr.asImageBitmap(),
                        contentDescription = buildString {
                            append("Generated UPI QR code")
                            if (pn.isNotBlank()) append(" for ${pn.trim()}")
                            append(", UPI ID ${pa.trim()}")
                            if (amountDisplay != null) append(", amount ₹$amountDisplay")
                        },
                        modifier = Modifier.size(260.dp),
                    )
                    if (pn.isNotBlank()) {
                        Text(pn, color = Bg, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                    Text(pa, color = Bg, fontSize = 15.sp)
                    if (amountDisplay != null) {
                        Text(
                            "₹$amountDisplay", color = Bg,
                            fontWeight = FontWeight.Bold, fontSize = 17.sp,
                        )
                    }
                }
            }
            SelectionContainer { Text(link, color = Muted, fontSize = 12.sp) }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("UPI link", link))
                        Toast.makeText(context, "UPI link copied", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null)
                    Spacer(Modifier.size(6.dp)); Text("Copy")
                }
                Button(
                    onClick = {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
                        } catch (_: Exception) {
                            Toast.makeText(context, "No UPI app found", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Bg),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Filled.OpenInNew, contentDescription = null)
                    Spacer(Modifier.size(6.dp)); Text("Open in UPI app")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { shareQrImage(context, shareCardBitmap(qr, pn, pa, am)) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Spacer(Modifier.size(6.dp)); Text("Share QR")
                }
                OutlinedButton(
                    onClick = {
                        val ok = saveQrToGallery(context, shareCardBitmap(qr, pn, pa, am))
                        Toast.makeText(
                            context,
                            if (ok) "Saved to Pictures/QRsetu" else "Couldn't save image",
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Filled.SaveAlt, contentDescription = null)
                    Spacer(Modifier.size(6.dp)); Text("Save image")
                }
            }
        }

        if (history.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.History, contentDescription = null, tint = Muted)
                Spacer(Modifier.size(8.dp))
                Text(
                    "History", fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                    color = Ink,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                IconButton(
                    onClick = {
                        historyStore.clear()
                        history = emptyList()
                    },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = "Clear history", tint = Muted)
                }
            }
            history.forEach { entry ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Panel),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClickLabel = "Load this conversion") {
                            pa = entry.pa; pn = entry.pn; am = entry.am; tn = entry.tn
                            status = Status("Loaded from history.", true)
                        },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                entry.pn.ifBlank { entry.pa },
                                color = Ink, fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                buildString {
                                    append(entry.pa)
                                    val shown = formatAmountDisplay(entry.am)
                                    if (shown != null) append("  ·  ₹$shown")
                                },
                                color = Muted, fontSize = 13.sp,
                            )
                        }
                        IconButton(
                            onClick = { history = historyStore.remove(entry) },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription =
                                    "Delete history entry for ${entry.pn.ifBlank { entry.pa }}",
                                tint = Muted,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Blue,
    unfocusedBorderColor = Muted,
    focusedLabelColor = Blue,
    unfocusedLabelColor = Muted,
    focusedTextColor = Ink,
    unfocusedTextColor = Ink,
    cursorColor = Green,
)

private fun decodeGalleryImage(context: Context, uri: Uri, onResult: (String?) -> Unit) {
    try {
        val image = InputImage.fromFilePath(context, uri)
        BarcodeScanning.getClient().process(image)
            .addOnSuccessListener { barcodes ->
                onResult(barcodes.firstOrNull { it.format == Barcode.FORMAT_QR_CODE }?.rawValue
                    ?: barcodes.firstOrNull()?.rawValue)
            }
            .addOnFailureListener { onResult(null) }
    } catch (_: Exception) {
        onResult(null)
    }
}

@ExperimentalGetImage
@OptIn(ExperimentalGetImage::class)
@Composable
private fun ScannerScreen(
    onResult: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember { BarcodeScanning.getClient() }
    val delivered = remember { AtomicBoolean(false) }
    val disposed = remember { AtomicBoolean(false) }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            disposed.set(true)
            cameraProvider?.unbindAll()
            executor.shutdown()
            scanner.close()
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize().semantics {
                contentDescription = "Camera preview. Point the camera at a payment QR code."
            },
            factory = { ctx ->
                val previewView = PreviewView(ctx)
                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                providerFuture.addListener({
                    if (disposed.get()) return@addListener
                    val provider = providerFuture.get()
                    cameraProvider = provider
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(executor) { proxy: ImageProxy ->
                        val media = proxy.image
                        if (media == null) {
                            proxy.close()
                        } else {
                            val image = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                            scanner.process(image)
                                .addOnSuccessListener { barcodes ->
                                    val raw = barcodes.firstOrNull {
                                        it.format == Barcode.FORMAT_QR_CODE
                                    }?.rawValue
                                    if (raw != null && delivered.compareAndSet(false, true)) {
                                        onResult(raw)
                                    }
                                }
                                .addOnCompleteListener { proxy.close() }
                        }
                    }
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis,
                    )
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            },
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Point the camera at a payment QR", color = Color.White, fontSize = 16.sp)
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onClose,
                colors = ButtonDefaults.buttonColors(containerColor = Panel, contentColor = Ink),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Filled.Close, contentDescription = null)
                Spacer(Modifier.size(6.dp)); Text("Cancel")
            }
        }
    }
}
