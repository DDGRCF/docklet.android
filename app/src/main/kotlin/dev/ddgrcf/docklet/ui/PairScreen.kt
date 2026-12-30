package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import android.annotation.SuppressLint
import android.util.Size as AndroidSize
import android.view.MotionEvent
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.TimeUnit
import com.google.zxing.common.GlobalHistogramBinarizer
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import dev.ddgrcf.docklet.vm.PairViewModel
import java.util.concurrent.Executors
import kotlinx.coroutines.delay

@Composable
fun PairScreen(
    vm: PairViewModel,
    onBack: () -> Unit,
    onPaired: () -> Unit,
) {
    val status by vm.status.collectAsStateWithLifecycle()
    val isError by vm.isError.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val paired by vm.pairedSuccess.collectAsStateWithLifecycle()
    val login by vm.loginPrompt.collectAsStateWithLifecycle()
    login?.let { prompt ->
        val colors = MaterialTheme.colorScheme
        val extras = DockletThemeExtras.colors
        androidx.compose.material3.AlertDialog(
            containerColor = colors.surface,
            shape = RoundedCornerShape(18.dp),
            onDismissRequest = vm::cancelLogin,
            title = { Text(tr(if (prompt.firstLogin) R.string.pair_allow_title else R.string.pair_link_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = tr(if (prompt.firstLogin) R.string.pair_allow_detail else R.string.pair_link_detail),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surfaceContainerLow,
                        border = BorderStroke(0.75.dp, extras.hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = tr(R.string.pair_verification_code),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                            Text(
                                text = prompt.code,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 2.sp,
                                ),
                                color = colors.primary,
                            )
                            HairlineDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = prompt.name,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                )
                                Text(
                                    text = prompt.fingerprint,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = vm::confirmLogin,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(tr(if (prompt.firstLogin) R.string.pair_allow_action else R.string.pair_link_action))
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = vm::cancelLogin,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(tr(R.string.docklet_cancel))
                }
            },
        )
    }

    LaunchedEffect(paired) {
        if (paired) {
            vm.consumePairedSuccess()
            onPaired()
        }
    }

    PairContent(
        status = status,
        isError = isError,
        busy = busy || login != null,
        paired = paired,
        onBack = onBack,
        onPairQrJson = vm::pairWithQrJson,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairContent(
    status: String?,
    isError: Boolean,
    busy: Boolean,
    paired: Boolean,
    onBack: () -> Unit,
    onPairQrJson: (String) -> Unit,
    isDemo: Boolean = false,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    fun checkCamPerm(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    var hasCameraPerm by remember { mutableStateOf(checkCamPerm()) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPerm = granted
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) hasCameraPerm = checkCamPerm()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPerm) permLauncher.launch(Manifest.permission.CAMERA)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                expandedHeight = TopBarHeight,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(tr(R.string.docklet_add_computer))
                        if (isDemo) DemoTag()
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = tr(R.string.docklet_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (!status.isNullOrBlank()) {
                val msg = status
                val extras = DockletThemeExtras.colors
                if (isError) {
                    ErrorBanner(msg)
                } else {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = extras.successContainer,
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = extras.onSuccessContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }
            if (hasCameraPerm) {
                var scanPaused by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                        .clip(RoundedCornerShape(18.dp)),
                ) {
                    QrScannerView(
                        canScan = !busy && !paired && !scanPaused,
                        onDetected = { raw ->
                            if (!busy && !scanPaused) {
                                scanPaused = true
                                onPairQrJson(raw)
                            }
                        },
                        onCameraError = { err -> cameraError = err },
                    )
                    ScannerOverlay(
                        accentColor = MaterialTheme.colorScheme.primary,
                        scanning = !busy && !paired && !scanPaused,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (scanPaused && !busy && !paired) {
                        Button(
                            onClick = { scanPaused = false },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.align(Alignment.Center),
                        ) {
                            Text(tr(R.string.pair_scan_again))
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.62f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    ) {
                        Text(
                            text = tr(R.string.docklet_point_at_the_pairing_qr_code),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }

                if (!cameraError.isNullOrBlank()) {
                    ErrorBanner(cameraError!!)
                }

                val extras = DockletThemeExtras.colors
                val clipboard = LocalClipboardManager.current
                val view = LocalView.current
                var copiedCmd by remember { mutableStateOf(false) }
                LaunchedEffect(copiedCmd) {
                    if (copiedCmd) {
                        delay(1500)
                        copiedCmd = false
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.75.dp, extras.hairline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(tr(R.string.docklet_how_do_i_generate_a_qr), style = MaterialTheme.typography.titleSmall)
                        Text(
                            tr(R.string.docklet_run_docklet_bridge_enroll_in_the),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = extras.codeBg,
                            border = BorderStroke(0.5.dp, extras.codeBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "~/.local/bin/docklet setup",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = extras.codeText,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(vertical = 10.dp),
                                )
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString("~/.local/bin/docklet setup"))
                                        DockletHaptics.tick(view)
                                        copiedCmd = true
                                    },
                                ) {
                                    Icon(
                                        imageVector = if (copiedCmd) Icons.Rounded.Check else ActionIcons.Copy,
                                        contentDescription = tr(if (copiedCmd) R.string.docklet_copied else R.string.docklet_copy),
                                        modifier = Modifier.size(17.dp),
                                        tint = if (copiedCmd) extras.runningDot else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                val extras = DockletThemeExtras.colors
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Surface(
                        modifier = Modifier.size(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.75.dp, extras.hairline),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoCamera,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = tr(R.string.pair_camera_permission_title),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = tr(R.string.pair_camera_permission_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 280.dp),
                    )
                    Spacer(Modifier.height(22.dp))
                    Button(
                        onClick = { permLauncher.launch(Manifest.permission.CAMERA) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 280.dp)
                            .defaultMinSize(minHeight = 46.dp),
                    ) {
                        Text(tr(R.string.docklet_grant_camera_permission_to_scan))
                    }
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null),
                            )
                            runCatching { context.startActivity(intent) }
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                    ) {
                        Text(tr(R.string.docklet_enable_camera_permission_in_system_settings))
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannerOverlay(
    accentColor: Color,
    scanning: Boolean,
    modifier: Modifier = Modifier,
) {
    val scanProgress = if (scanning) {
        rememberInfiniteTransition(label = "qr_scan_line").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "qr_scan_progress",
        ).value
    } else 0.5f

    Canvas(
        modifier = modifier.graphicsLayer {
            compositingStrategy = CompositingStrategy.Offscreen
        },
    ) {
        drawRect(color = Color.Black.copy(alpha = 0.45f))

        val boxSize = size.minDimension * 0.64f
        val left = (size.width - boxSize) / 2f
        val top = (size.height - boxSize) / 2f
        val radius = 18.dp.toPx()

        drawRoundRect(
            color = Color.Transparent,
            topLeft = Offset(left, top),
            size = Size(boxSize, boxSize),
            cornerRadius = CornerRadius(radius, radius),
            blendMode = BlendMode.Clear,
        )

        val cornerLen = 24.dp.toPx()
        val stroke = 3.dp.toPx()
        val right = left + boxSize
        val bottom = top + boxSize

        if (scanning) {
            val padX = 12.dp.toPx()
            val padY = 14.dp.toPx()
            val lineY = top + padY + (boxSize - padY * 2f) * scanProgress
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, accentColor.copy(alpha = 0.9f), Color.Transparent),
                    startX = left + padX,
                    endX = right - padX,
                ),
                start = Offset(left + padX, lineY),
                end = Offset(right - padX, lineY),
                strokeWidth = 1.75.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        drawLine(accentColor, Offset(left, top + radius), Offset(left, top + radius + cornerLen), stroke, StrokeCap.Round)
        drawLine(accentColor, Offset(left + radius, top), Offset(left + radius + cornerLen, top), stroke, StrokeCap.Round)

        drawLine(accentColor, Offset(right, top + radius), Offset(right, top + radius + cornerLen), stroke, StrokeCap.Round)
        drawLine(accentColor, Offset(right - radius, top), Offset(right - radius - cornerLen, top), stroke, StrokeCap.Round)

        drawLine(accentColor, Offset(left, bottom - radius), Offset(left, bottom - radius - cornerLen), stroke, StrokeCap.Round)
        drawLine(accentColor, Offset(left + radius, bottom), Offset(left + radius + cornerLen, bottom), stroke, StrokeCap.Round)

        drawLine(accentColor, Offset(right, bottom - radius), Offset(right, bottom - radius - cornerLen), stroke, StrokeCap.Round)
        drawLine(accentColor, Offset(right - radius, bottom), Offset(right - radius - cornerLen, bottom), stroke, StrokeCap.Round)
    }
}

@SuppressLint("ClickableViewAccessibility")
@Composable
private fun QrScannerView(
    canScan: Boolean,
    onDetected: (String) -> Unit,
    onCameraError: (String?) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val zxingReader = remember {
        MultiFormatReader().apply {
            setHints(
                mapOf(
                    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                    DecodeHintType.TRY_HARDER to true,
                ),
            )
        }
    }
    val mlkitScanner = remember {
        runCatching {
            BarcodeScanning.getClient(
                BarcodeScannerOptions.Builder()
                    .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                    .build(),
            )
        }.getOrNull()
    }
    val currentCanScan by rememberUpdatedState(canScan)
    val currentOnDetected by rememberUpdatedState(onDetected)
    val currentOnCameraError by rememberUpdatedState(onCameraError)
    var lastScanMs by remember { mutableLongStateOf(0L) }
    var disposed = remember { false }
    var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            disposed = true
            runCatching { boundProvider?.unbindAll() }
            boundProvider = null
            executor.shutdown()
            runCatching { mlkitScanner?.close() }
        }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                // COMPATIBLE (TextureView) avoids blank/cutout SurfaceView compositing under rounded clips & overlays.
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener({
                if (disposed) return@addListener
                runCatching {
                    val provider = providerFuture.get()
                    if (disposed) {
                        provider.unbindAll()
                        return@runCatching
                    }
                    boundProvider = provider
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val resolutionSelector = ResolutionSelector.Builder()
                        .setResolutionStrategy(
                            ResolutionStrategy(
                                AndroidSize(1280, 960),
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                            ),
                        )
                        .build()
                    val analysis = ImageAnalysis.Builder()
                        .setResolutionSelector(resolutionSelector)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(executor) { imageProxy ->
                        try {
                            val now = System.currentTimeMillis()
                            if (currentCanScan && now - lastScanMs > 2000L) {
                                val decoded = decodeQrFromImageProxy(imageProxy, zxingReader, mlkitScanner)
                                val ts = System.currentTimeMillis()
                                if (!decoded.isNullOrBlank() && currentCanScan && ts - lastScanMs > 2000L) {
                                    lastScanMs = ts
                                    ContextCompat.getMainExecutor(ctx).execute {
                                        currentOnDetected(decoded)
                                    }
                                }
                            }
                        } finally {
                            imageProxy.close()
                        }
                    }
                    provider.unbindAll()
                    val camera = provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                    )
                    previewView.post {
                        if (previewView.width > 0 && previewView.height > 0) {
                            val center = previewView.meteringPointFactory.createPoint(
                                previewView.width / 2f,
                                previewView.height / 2f,
                            )
                            runCatching {
                                camera.cameraControl.startFocusAndMetering(
                                    FocusMeteringAction.Builder(center).build(),
                                )
                            }
                        }
                    }
                    previewView.setOnTouchListener { v, ev ->
                        if (ev.action == MotionEvent.ACTION_UP) {
                            val pt = previewView.meteringPointFactory.createPoint(ev.x, ev.y)
                            runCatching {
                                camera.cameraControl.startFocusAndMetering(
                                    FocusMeteringAction.Builder(pt).build(),
                                )
                            }
                            v.performClick()
                        }
                        true
                    }
                    currentOnCameraError(null)
                }.onFailure { e ->
                    currentOnCameraError(tr(R.string.docklet_camera_initialization_failed, e.message ?: tr(R.string.docklet_check_camera_permission_or_device_support)))
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        },
    )
}

private fun decodeQrFromImageProxy(
    imageProxy: ImageProxy,
    reader: MultiFormatReader,
    mlkitScanner: BarcodeScanner?,
): String? {
    val plane = imageProxy.planes.firstOrNull() ?: return null
    val w = imageProxy.width
    val h = imageProxy.height
    if (w <= 0 || h <= 0) return null

    val buf = plane.buffer
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    val yData = ByteArray(w * h)
    if (pixelStride == 1 && rowStride == w) {
        buf.rewind()
        buf.get(yData, 0, yData.size)
    } else {
        val rowBuf = ByteArray(rowStride)
        for (row in 0 until h) {
            buf.position(row * rowStride)
            val toRead = minOf(rowStride, buf.remaining())
            buf.get(rowBuf, 0, toRead)
            var outIdx = row * w
            var inIdx = 0
            for (col in 0 until w) {
                yData[outIdx++] = rowBuf[inIdx]
                inIdx += pixelStride
            }
        }
    }

    val fullSource = PlanarYUVLuminanceSource(yData, w, h, 0, 0, w, h, false)
    val cropW = (w * 3) / 4
    val cropH = (h * 3) / 4
    val cropLeft = (w - cropW) / 2
    val cropTop = (h - cropH) / 2
    val cropSource = PlanarYUVLuminanceSource(yData, w, h, cropLeft, cropTop, cropW, cropH, false)

    val sources = arrayOf(
        fullSource,
        fullSource.invert(),
        cropSource,
        cropSource.invert(),
    )
    for (src in sources) {
        for (bitmap in arrayOf(
            BinaryBitmap(HybridBinarizer(src)),
            BinaryBitmap(GlobalHistogramBinarizer(src)),
        )) {
            val text = runCatching { reader.decodeWithState(bitmap)?.text }.getOrNull()
            reader.reset()
            if (!text.isNullOrBlank()) return text
        }
    }

    if (mlkitScanner != null) {
        val rot = imageProxy.imageInfo.rotationDegrees
        val nv21 = ByteArray(w * h + (w * h) / 2)
        System.arraycopy(yData, 0, nv21, 0, w * h)
        java.util.Arrays.fill(nv21, w * h, nv21.size, 0x80.toByte())
        val mlText = runCatching {
            val input = InputImage.fromByteArray(nv21, w, h, rot, InputImage.IMAGE_FORMAT_NV21)
            val barcodes = Tasks.await(mlkitScanner.process(input), 250, TimeUnit.MILLISECONDS)
            barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
        }.getOrNull()
        if (!mlText.isNullOrBlank()) return mlText
    }
    return null
}
