package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.LocalAppPalette
import com.example.ui.theme.TajawalFontFamily
import com.example.util.CryptoAndPdfUtils
import com.example.util.DocumentAspectPreset
import com.example.util.DocumentEnhancementFilter
import com.example.util.DocumentImageProcessor
import com.example.util.DocumentOcrHelper
import com.example.util.NormalizedCropRect
import com.example.util.ProcessedAttachment
import com.example.util.ScannedPdfPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.hypot

enum class DocumentScannerMode(val label: String, val aspectRatio: Float, val presetTitle: String) {
    CONTRACT("عقد / مستند", 0.72f, "عقد ممسوح ضوئيًا"),
    ID_CARD("بطاقة هوية", 1.586f, "صورة بطاقة هوية")
}

private enum class DragHandle {
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    MOVE
}

@Composable
fun DocumentScannerDialog(
    initialTitle: String = "",
    initialImageUri: Uri? = null,
    initialMode: DocumentScannerMode = DocumentScannerMode.CONTRACT,
    showTitleInput: Boolean = true,
    saveButtonLabel: String = "قص وتحسين وحفظ",
    onDismiss: () -> Unit,
    onBitmapScanned: ((Bitmap) -> Unit)? = null,
    onMultiPagePdfScanned: ((title: String, processedPdf: ProcessedAttachment, pdfFile: File) -> Unit)? = null,
    onDocumentScanned: (title: String, processed: ProcessedAttachment) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var captureMode by remember(initialMode) { mutableStateOf(initialMode) }
    var workingBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var cropRect by remember { mutableStateOf(NormalizedCropRect()) }
    var autoCroppedBadge by remember { mutableStateOf(false) }
    var selectedFilter by remember(initialMode) {
        mutableStateOf(
            if (initialMode == DocumentScannerMode.ID_CARD) {
                DocumentEnhancementFilter.VIVID_COLOR
            } else {
                DocumentEnhancementFilter.ENHANCED
            }
        )
    }
    var brightnessOffset by remember { mutableFloatStateOf(0f) }
    var documentTitle by remember { mutableStateOf(initialTitle) }
    var scannedPages by remember { mutableStateOf<List<ScannedPdfPage>>(emptyList()) }
    var accumulatedOcrParts by remember { mutableStateOf<List<String>>(emptyList()) }
    var isProcessing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(initialImageUri) {
        if (initialImageUri != null) {
            isProcessing = true
            val result = withContext(Dispatchers.IO) {
                val loaded = DocumentImageProcessor.loadUprightBitmapFromUri(context, initialImageUri)
                    ?: return@withContext null
                val detection = withContext(Dispatchers.Default) {
                    DocumentImageProcessor.detectDocumentBounds(loaded, null)
                }
                loaded to detection
            }
            isProcessing = false
            if (result != null) {
                workingBitmap = result.first
                cropRect = result.second.cropRect
                autoCroppedBadge = result.second.detectedByEdges
            } else {
                errorMessage = "تعذر فتح الصورة المختارة."
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            isProcessing = true
            errorMessage = null
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    val loaded = DocumentImageProcessor.loadUprightBitmapFromUri(context, uri)
                        ?: return@withContext null
                    val targetRatio = if (captureMode == DocumentScannerMode.ID_CARD) {
                        DocumentAspectPreset.ID_CARD.ratio
                    } else {
                        null
                    }
                    val detection = withContext(Dispatchers.Default) {
                        DocumentImageProcessor.detectDocumentBounds(loaded, targetRatio)
                    }
                    loaded to detection
                }
                isProcessing = false
                if (result != null) {
                    workingBitmap = result.first
                    cropRect = result.second.cropRect
                    autoCroppedBadge = result.second.detectedByEdges
                    if (documentTitle.isBlank()) {
                        documentTitle = captureMode.presetTitle
                    }
                } else {
                    errorMessage = "تعذر قراءة الصورة من المعرض."
                }
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isProcessing) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF0E1110)
        ) {
            AnimatedContent(
                targetState = workingBitmap != null,
                transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(200)) },
                label = "scanner_step_transition"
            ) { isEditingStep ->
                if (!isEditingStep) {
                    CameraXCaptureStep(
                        hasCameraPermission = hasCameraPermission,
                        captureMode = captureMode,
                        queuedPageCount = scannedPages.size,
                        isProcessing = isProcessing,
                        errorMessage = errorMessage,
                        onFinishQueuedAsPdf = if (onMultiPagePdfScanned != null && scannedPages.isNotEmpty()) {
                            {
                                isProcessing = true
                                scope.launch {
                                    val finalTitle = documentTitle.trim().ifBlank { captureMode.presetTitle }
                                    val result = withContext(Dispatchers.IO) {
                                        val pdfFile = CryptoAndPdfUtils.generateScannedImagesPdf(
                                            context = context,
                                            title = finalTitle,
                                            pages = scannedPages,
                                            subtitle = "${scannedPages.size} صفحات ممسوحة"
                                        )
                                        val combinedOcr = accumulatedOcrParts.joinToString("\n\n").trim().takeIf { it.isNotBlank() }
                                        val processedPdf = CryptoAndPdfUtils.processScannedPdfFile(
                                            context = context,
                                            pdfFile = pdfFile,
                                            title = finalTitle,
                                            extractedText = combinedOcr
                                        )
                                        pdfFile to processedPdf
                                    }
                                    isProcessing = false
                                    onMultiPagePdfScanned(finalTitle, result.second, result.first)
                                }
                            }
                        } else {
                            null
                        },
                        onRequestPermission = {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        },
                        onSelectMode = { mode ->
                            captureMode = mode
                            selectedFilter = if (mode == DocumentScannerMode.ID_CARD) {
                                DocumentEnhancementFilter.VIVID_COLOR
                            } else {
                                DocumentEnhancementFilter.ENHANCED
                            }
                        },
                        onPickFromGallery = {
                            galleryPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onImageCaptured = { file ->
                            isProcessing = true
                            errorMessage = null
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    val bmp = DocumentImageProcessor.loadUprightBitmapFromFile(file)
                                    file.delete()
                                    if (bmp == null) return@withContext null
                                    val detection = withContext(Dispatchers.Default) {
                                        DocumentImageProcessor.detectDocumentBounds(
                                            bmp,
                                            captureMode.aspectRatio
                                        )
                                    }
                                    bmp to detection
                                }
                                isProcessing = false
                                if (result != null) {
                                    workingBitmap = result.first
                                    cropRect = result.second.cropRect
                                    autoCroppedBadge = result.second.detectedByEdges
                                    if (documentTitle.isBlank()) {
                                        documentTitle = captureMode.presetTitle
                                    }
                                } else {
                                    errorMessage = "تعذر معالجة الصورة الملتقطة، حاول مرة أخرى."
                                }
                            }
                        },
                        onCaptureError = { msg -> errorMessage = msg },
                        onDismiss = onDismiss
                    )
                } else {
                    val activeBitmap = workingBitmap
                    if (activeBitmap != null) {
                        CropAndEnhanceStudioStep(
                            sourceBitmap = activeBitmap,
                            cropRect = cropRect,
                            autoCroppedBadge = autoCroppedBadge,
                            selectedFilter = selectedFilter,
                            brightnessOffset = brightnessOffset,
                            documentTitle = documentTitle,
                            showTitleInput = showTitleInput,
                            saveButtonLabel = if (scannedPages.isNotEmpty()) {
                                "دمج (${scannedPages.size + 1}) صفحات في PDF واحد"
                            } else {
                                saveButtonLabel
                            },
                            queuedPageCount = scannedPages.size,
                            supportsPdfExport = onMultiPagePdfScanned != null,
                            isProcessing = isProcessing,
                            onCropChange = {
                                cropRect = it
                                autoCroppedBadge = false
                            },
                            onAutoCrop = {
                                scope.launch {
                                    val detection = withContext(Dispatchers.Default) {
                                        DocumentImageProcessor.detectDocumentBounds(
                                            activeBitmap,
                                            captureMode.aspectRatio
                                        )
                                    }
                                    cropRect = detection.cropRect
                                    autoCroppedBadge = detection.detectedByEdges
                                }
                            },
                            onSelectPreset = { preset ->
                                cropRect = NormalizedCropRect.centeredForAspect(
                                    activeBitmap.width,
                                    activeBitmap.height,
                                    preset.ratio
                                )
                                autoCroppedBadge = false
                            },
                            onRotate90 = {
                                val rotated = DocumentImageProcessor.rotateBitmap90(activeBitmap)
                                workingBitmap = rotated
                                cropRect = NormalizedCropRect(
                                    left = 1f - cropRect.bottom,
                                    top = cropRect.left,
                                    right = 1f - cropRect.top,
                                    bottom = cropRect.right
                                ).clamped()
                            },
                            onSelectFilter = { selectedFilter = it },
                            onBrightnessChange = { brightnessOffset = it },
                            onTitleChange = { documentTitle = it },
                            onRetake = {
                                workingBitmap = null
                                brightnessOffset = 0f
                                autoCroppedBadge = false
                                errorMessage = null
                            },
                            onAddAnotherPage = if (onMultiPagePdfScanned != null) {
                                {
                                    isProcessing = true
                                    scope.launch {
                                        val enhanced = withContext(Dispatchers.Default) {
                                            val cropped = DocumentImageProcessor.cropBitmap(activeBitmap, cropRect)
                                            DocumentImageProcessor.applyDocumentEnhancement(
                                                cropped,
                                                selectedFilter,
                                                brightnessOffset
                                            )
                                        }
                                        val ocrText = DocumentOcrHelper.extractTextFromBitmapWithArabic(context, enhanced)
                                        val pageNum = scannedPages.size + 1
                                        scannedPages = scannedPages + ScannedPdfPage(
                                            label = "صفحة $pageNum",
                                            bitmap = enhanced
                                        )
                                        if (!ocrText.isNullOrBlank()) {
                                            accumulatedOcrParts = accumulatedOcrParts + ocrText
                                        }
                                        workingBitmap = null
                                        brightnessOffset = 0f
                                        autoCroppedBadge = false
                                        errorMessage = null
                                        isProcessing = false
                                    }
                                }
                            } else {
                                null
                            },
                            onSaveAsPdf = if (onMultiPagePdfScanned != null) {
                                {
                                    isProcessing = true
                                    scope.launch {
                                        val finalTitle = documentTitle.trim().ifBlank { captureMode.presetTitle }
                                        val enhanced = withContext(Dispatchers.Default) {
                                            val cropped = DocumentImageProcessor.cropBitmap(activeBitmap, cropRect)
                                            DocumentImageProcessor.applyDocumentEnhancement(
                                                cropped,
                                                selectedFilter,
                                                brightnessOffset
                                            )
                                        }
                                        val currentOcr = DocumentOcrHelper.extractTextFromBitmapWithArabic(context, enhanced)
                                        val allPages = scannedPages + ScannedPdfPage(
                                            label = "صفحة ${scannedPages.size + 1}",
                                            bitmap = enhanced
                                        )
                                        val allOcr = (accumulatedOcrParts + listOfNotNull(currentOcr))
                                            .joinToString("\n\n")
                                            .trim()
                                            .takeIf { it.isNotBlank() }
                                        val result = withContext(Dispatchers.IO) {
                                            val pdfFile = CryptoAndPdfUtils.generateScannedImagesPdf(
                                                context = context,
                                                title = finalTitle,
                                                pages = allPages,
                                                subtitle = "${allPages.size} صفحات ممسوحة"
                                            )
                                            val processedPdf = CryptoAndPdfUtils.processScannedPdfFile(
                                                context = context,
                                                pdfFile = pdfFile,
                                                title = finalTitle,
                                                extractedText = allOcr
                                            )
                                            pdfFile to processedPdf
                                        }
                                        isProcessing = false
                                        onMultiPagePdfScanned(finalTitle, result.second, result.first)
                                    }
                                }
                            } else {
                                null
                            },
                            onSave = {
                                isProcessing = true
                                scope.launch {
                                    val finalTitle = documentTitle.trim().ifBlank { captureMode.presetTitle }
                                    val enhanced = withContext(Dispatchers.Default) {
                                        val cropped = DocumentImageProcessor.cropBitmap(activeBitmap, cropRect)
                                        DocumentImageProcessor.applyDocumentEnhancement(
                                            cropped,
                                            selectedFilter,
                                            brightnessOffset
                                        )
                                    }
                                    if (onBitmapScanned != null) {
                                        isProcessing = false
                                        onBitmapScanned(enhanced)
                                    } else if (scannedPages.isNotEmpty() && onMultiPagePdfScanned != null) {
                                        val currentOcr = DocumentOcrHelper.extractTextFromBitmapWithArabic(context, enhanced)
                                        val allPages = scannedPages + ScannedPdfPage(
                                            label = "صفحة ${scannedPages.size + 1}",
                                            bitmap = enhanced
                                        )
                                        val allOcr = (accumulatedOcrParts + listOfNotNull(currentOcr))
                                            .joinToString("\n\n")
                                            .trim()
                                            .takeIf { it.isNotBlank() }
                                        val result = withContext(Dispatchers.IO) {
                                            val pdfFile = CryptoAndPdfUtils.generateScannedImagesPdf(
                                                context = context,
                                                title = finalTitle,
                                                pages = allPages,
                                                subtitle = "${allPages.size} صفحات ممسوحة"
                                            )
                                            val processedPdf = CryptoAndPdfUtils.processScannedPdfFile(
                                                context = context,
                                                pdfFile = pdfFile,
                                                title = finalTitle,
                                                extractedText = allOcr
                                            )
                                            pdfFile to processedPdf
                                        }
                                        isProcessing = false
                                        onMultiPagePdfScanned(finalTitle, result.second, result.first)
                                    } else {
                                        val processed = withContext(Dispatchers.IO) {
                                            val built = DocumentImageProcessor.buildProcessedAttachment(
                                                bitmap = enhanced,
                                                fileName = "scan_${System.currentTimeMillis()}.jpg"
                                            )
                                            val ocrText = DocumentOcrHelper.extractTextFromBitmapWithArabic(context, enhanced)
                                            built.copy(extractedText = ocrText)
                                        }
                                        isProcessing = false
                                        onDocumentScanned(finalTitle, processed)
                                    }
                                }
                            },
                            onDismiss = onDismiss
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraXCaptureStep(
    hasCameraPermission: Boolean,
    captureMode: DocumentScannerMode,
    queuedPageCount: Int,
    isProcessing: Boolean,
    errorMessage: String?,
    onFinishQueuedAsPdf: (() -> Unit)?,
    onRequestPermission: () -> Unit,
    onSelectMode: (DocumentScannerMode) -> Unit,
    onPickFromGallery: () -> Unit,
    onImageCaptured: (File) -> Unit,
    onCaptureError: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = LocalAppPalette.current

    var torchEnabled by remember { mutableStateOf(false) }
    var cameraUnavailable by remember { mutableStateOf(false) }
    var liveDocumentDetected by remember { mutableStateOf(false) }
    var cameraControlRef by remember { mutableStateOf<Camera?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val lastAnalysisMs = remember { AtomicLong(0L) }
    val previewView = remember(context) {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    val animatedAspect by animateFloatAsState(
        targetValue = captureMode.aspectRatio,
        animationSpec = tween(280),
        label = "guide_aspect"
    )
    val infiniteTransition = rememberInfiniteTransition(label = "scan_line")
    val sweepFraction by infiniteTransition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scan_sweep"
    )

    LaunchedEffect(hasCameraPermission) {
        if (!hasCameraPermission) return@LaunchedEffect
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            runCatching {
                val cameraProvider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .build()

                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { analysis ->
                        analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                            try {
                                val now = System.currentTimeMillis()
                                if (now - lastAnalysisMs.get() >= 320L && imageProxy.planes.isNotEmpty()) {
                                    lastAnalysisMs.set(now)
                                    val yPlane = imageProxy.planes[0]
                                    val buf = yPlane.buffer
                                    val bytes = ByteArray(buf.remaining())
                                    buf.get(bytes)
                                    val detected = DocumentImageProcessor.isDocumentFramedInLumaPlane(
                                        lumaBytes = bytes,
                                        width = imageProxy.width,
                                        height = imageProxy.height,
                                        rowStride = yPlane.rowStride
                                    )
                                    liveDocumentDetected = detected
                                }
                            } finally {
                                imageProxy.close()
                            }
                        }
                    }

                val selector = if (cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                    CameraSelector.DEFAULT_BACK_CAMERA
                } else {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                }
                cameraProvider.unbindAll()
                val cam = runCatching {
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        selector,
                        preview,
                        imageCapture,
                        imageAnalysis
                    )
                }.getOrElse {
                    // Fallback to 2 use cases on constrained devices that don't support Preview+Capture+Analysis concurrently
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        selector,
                        preview,
                        imageCapture
                    )
                }
                cameraControlRef = cam
                imageCaptureRef = imageCapture
                cameraUnavailable = false
            }.onFailure {
                cameraUnavailable = true
                onCaptureError("تعذر تشغيل كاميرا CameraX على هذا الجهاز. يمكنك اختيار صورة من المعرض لقصّها وتحسينها.")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            }
            analysisExecutor.shutdown()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E1110))
    ) {
        if (hasCameraPermission && !cameraUnavailable) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Viewfinder crop guide overlay
        if (hasCameraPermission && !cameraUnavailable) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val maxGuideW = size.width * 0.84f
                val maxGuideH = size.height * 0.56f
                val guideW: Float
                val guideH: Float
                if (maxGuideW / animatedAspect <= maxGuideH) {
                    guideW = maxGuideW
                    guideH = maxGuideW / animatedAspect
                } else {
                    guideH = maxGuideH
                    guideW = maxGuideH * animatedAspect
                }
                val left = (size.width - guideW) / 2f
                val top = (size.height - guideH) / 2f - 24.dp.toPx()

                // Scrim around document frame
                val scrim = Color.Black.copy(alpha = 0.45f)
                drawRect(scrim, Offset.Zero, Size(size.width, top))
                drawRect(scrim, Offset(0f, top + guideH), Size(size.width, size.height - top - guideH))
                drawRect(scrim, Offset(0f, top), Size(left, guideH))
                drawRect(scrim, Offset(left + guideW, top), Size(size.width - left - guideW, guideH))

                val frameColor = if (liveDocumentDetected) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.45f)
                drawRect(
                    color = frameColor,
                    topLeft = Offset(left, top),
                    size = Size(guideW, guideH),
                    style = Stroke(
                        width = if (liveDocumentDetected) 2.dp.toPx() else 1.5.dp.toPx(),
                        pathEffect = if (liveDocumentDetected) null else PathEffect.dashPathEffect(floatArrayOf(12f, 10f))
                    )
                )

                // Vibrant corner brackets
                val cornerLen = 26.dp.toPx()
                val strokeW = 3.5.dp.toPx()
                val accent = if (liveDocumentDetected) Color(0xFF4ADE80) else palette.primaryDot
                // Top-left
                drawLine(accent, Offset(left, top), Offset(left + cornerLen, top), strokeW)
                drawLine(accent, Offset(left, top), Offset(left, top + cornerLen), strokeW)
                // Top-right
                drawLine(accent, Offset(left + guideW - cornerLen, top), Offset(left + guideW, top), strokeW)
                drawLine(accent, Offset(left + guideW, top), Offset(left + guideW, top + cornerLen), strokeW)
                // Bottom-left
                drawLine(accent, Offset(left, top + guideH), Offset(left + cornerLen, top + guideH), strokeW)
                drawLine(accent, Offset(left, top + guideH - cornerLen), Offset(left, top + guideH), strokeW)
                // Bottom-right
                drawLine(accent, Offset(left + guideW - cornerLen, top + guideH), Offset(left + guideW, top + guideH), strokeW)
                drawLine(accent, Offset(left + guideW, top + guideH - cornerLen), Offset(left + guideW, top + guideH), strokeW)

                // Subtle animated scanning laser line
                val sweepY = top + guideH * sweepFraction
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            accent.copy(alpha = 0.85f),
                            palette.secondary.copy(alpha = 0.85f),
                            Color.Transparent
                        ),
                        startX = left,
                        endX = left + guideW
                    ),
                    start = Offset(left + 8.dp.toPx(), sweepY),
                    end = Offset(left + guideW - 8.dp.toPx(), sweepY),
                    strokeWidth = 2.5.dp.toPx()
                )
            }
        }

        // Top Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.48f))
                        .minimumInteractiveComponentSize()
                        .testTag("scanner_close_button")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = Color.White)
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DocumentScanner,
                            contentDescription = null,
                            tint = palette.primaryDot,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "ماسح المستندات والهويات (CameraX)",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = Color.White
                        )
                    }
                }

                val hasFlash = cameraControlRef?.cameraInfo?.hasFlashUnit() == true
                if (hasFlash) {
                    IconButton(
                        onClick = {
                            torchEnabled = !torchEnabled
                            cameraControlRef?.cameraControl?.enableTorch(torchEnabled)
                        },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.48f))
                            .minimumInteractiveComponentSize()
                            .testTag("scanner_torch_button")
                    ) {
                        Icon(
                            imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                            contentDescription = "الفلاش",
                            tint = if (torchEnabled) palette.secondary else Color.White
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(48.dp))
                }
            }

            if (hasCameraPermission && !cameraUnavailable) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (liveDocumentDetected) {
                        Color(0xFF14532D).copy(alpha = 0.85f)
                    } else {
                        Color.Black.copy(alpha = 0.55f)
                    }
                ) {
                    Text(
                        text = if (liveDocumentDetected) {
                            "✓ تم رصد المستند داخل الإطار — التقط الآن للقص التلقائي"
                        } else {
                            "ضع العقد أو الهوية داخل الإطار · سيتم القص والتحسين تلقائيًا"
                        },
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = if (liveDocumentDetected) Color(0xFFDCFCE7) else Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // Permission or Fallback State
        if (!hasCameraPermission || cameraUnavailable) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF1B1F1D),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CameraAlt,
                        contentDescription = null,
                        tint = palette.primaryDot,
                        modifier = Modifier.size(42.dp)
                    )
                    Text(
                        text = if (!hasCameraPermission) {
                            "يلزم السماح بالكاميرا لمسح العقود والبطاقات"
                        } else {
                            "الكاميرا غير متاحة حاليًا"
                        },
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = errorMessage ?: "بعد الالتقاط يتم قص الحواف تلقائيًا وإزالة الظلال وتحسين وضوح النص قبل الأرشفة.",
                        fontFamily = TajawalFontFamily,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center
                    )
                    if (!hasCameraPermission) {
                        Button(
                            onClick = onRequestPermission,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.primary,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("السماح بالكاميرا", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold)
                        }
                    }
                    OutlinedButton(
                        onClick = onPickFromGallery,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("اختيار صورة من المعرض", fontFamily = TajawalFontFamily, color = Color.White)
                    }
                }
            }
        }

        // Bottom Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                    )
                )
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!errorMessage.isNullOrBlank() && hasCameraPermission && !cameraUnavailable) {
                Text(
                    text = errorMessage,
                    fontFamily = TajawalFontFamily,
                    fontSize = 12.sp,
                    color = Color(0xFFFFB4A9),
                    textAlign = TextAlign.Center
                )
            }

            // Capture Frame Preset Pills
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DocumentScannerMode.entries.forEach { mode ->
                    val selected = captureMode == mode
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectMode(mode) },
                        label = {
                            Text(
                                text = mode.label,
                                fontFamily = TajawalFontFamily,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.sp
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.primary,
                            selectedLabelColor = Color.White,
                            containerColor = Color.White.copy(alpha = 0.14f),
                            labelColor = Color.White
                        ),
                        border = null
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onPickFromGallery,
                    enabled = !isProcessing,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("المعرض", fontFamily = TajawalFontFamily, fontSize = 12.sp, color = Color.White)
                }

                // Shutter button
                Box(
                    modifier = Modifier
                        .size(74.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.24f))
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(if (isProcessing) InkMuted else Color.White)
                        .clickable(enabled = hasCameraPermission && !cameraUnavailable && !isProcessing) {
                            val capture = imageCaptureRef ?: return@clickable
                            val dir = File(context.cacheDir, "camerax_scans").apply { mkdirs() }
                            val photoFile = File(dir, "raw_scan_${System.currentTimeMillis()}.jpg")
                            val options = ImageCapture.OutputFileOptions.Builder(photoFile).build()
                            capture.takePicture(
                                options,
                                ContextCompat.getMainExecutor(context),
                                object : ImageCapture.OnImageSavedCallback {
                                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                        onImageCaptured(photoFile)
                                    }

                                    override fun onError(exception: ImageCaptureException) {
                                        onCaptureError(exception.localizedMessage ?: "تعذر التقاط الصورة.")
                                    }
                                }
                            )
                        }
                        .testTag("camerax_capture_button"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isProcessing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            color = Color.White,
                            strokeWidth = 2.5.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.DocumentScanner,
                            contentDescription = "التقاط ومسح المستند",
                            tint = palette.primaryDark,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                if (onFinishQueuedAsPdf != null && queuedPageCount > 0) {
                    Button(
                        onClick = onFinishQueuedAsPdf,
                        enabled = !isProcessing,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("scanner_queue_finish_pdf_button")
                    ) {
                        Icon(Icons.Outlined.PictureAsPdf, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "حفظ PDF ($queuedPageCount)",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.width(86.dp))
                }
            }
        }
    }
}

@Composable
private fun CropAndEnhanceStudioStep(
    sourceBitmap: Bitmap,
    cropRect: NormalizedCropRect,
    autoCroppedBadge: Boolean,
    selectedFilter: DocumentEnhancementFilter,
    brightnessOffset: Float,
    documentTitle: String,
    showTitleInput: Boolean,
    saveButtonLabel: String,
    queuedPageCount: Int,
    supportsPdfExport: Boolean,
    isProcessing: Boolean,
    onCropChange: (NormalizedCropRect) -> Unit,
    onAutoCrop: () -> Unit,
    onSelectPreset: (DocumentAspectPreset) -> Unit,
    onRotate90: () -> Unit,
    onSelectFilter: (DocumentEnhancementFilter) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onTitleChange: (String) -> Unit,
    onRetake: () -> Unit,
    onAddAnotherPage: (() -> Unit)?,
    onSaveAsPdf: (() -> Unit)?,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAppPalette.current
    val density = LocalDensity.current

    // Keep a preview-sized bitmap for fast background filter preview
    val previewBaseBitmap = remember(sourceBitmap) {
        val maxPreview = 900
        val scale = minOf(
            maxPreview.toFloat() / sourceBitmap.width.coerceAtLeast(1),
            maxPreview.toFloat() / sourceBitmap.height.coerceAtLeast(1),
            1f
        )
        if (scale < 1f) {
            val m = Matrix().apply { postScale(scale, scale) }
            Bitmap.createBitmap(sourceBitmap, 0, 0, sourceBitmap.width, sourceBitmap.height, m, true)
        } else {
            sourceBitmap
        }
    }

    var enhancedPreview by remember(previewBaseBitmap) { mutableStateOf(previewBaseBitmap) }
    LaunchedEffect(previewBaseBitmap, selectedFilter, brightnessOffset) {
        enhancedPreview = withContext(Dispatchers.Default) {
            DocumentImageProcessor.applyDocumentEnhancement(
                source = previewBaseBitmap,
                filter = selectedFilter,
                brightnessOffset = brightnessOffset
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Studio Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onDismiss,
                enabled = !isProcessing,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = InkPrimary)
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.Crop, contentDescription = null, tint = palette.primary, modifier = Modifier.size(18.dp))
                    Text(
                        text = "قص وتحسين المستند",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                        color = InkPrimary
                    )
                }
                if (autoCroppedBadge) {
                    Text(
                        text = "تم تحديد الحواف تلقائيًا ✓",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = palette.primaryDark,
                        modifier = Modifier.testTag("scanner_auto_cropped_badge")
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(
                    onClick = onAutoCrop,
                    enabled = !isProcessing,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("scanner_auto_crop_button")
                ) {
                    Icon(Icons.Rounded.CropFree, contentDescription = "قص تلقائي", tint = palette.primary)
                }
                IconButton(
                    onClick = onRotate90,
                    enabled = !isProcessing,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("scanner_rotate_button")
                ) {
                    Icon(Icons.Rounded.RotateRight, contentDescription = "تدوير 90 درجة", tint = InkPrimary)
                }
                IconButton(
                    onClick = onRetake,
                    enabled = !isProcessing,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("scanner_retake_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "إعادة التصوير", tint = palette.primary)
                }
            }
        }

        // Interactive Image + Crop Handle Box
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 14.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF151817)),
            contentAlignment = Alignment.Center
        ) {
            val boxW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val boxH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
            val bmpW = enhancedPreview.width.toFloat().coerceAtLeast(1f)
            val bmpH = enhancedPreview.height.toFloat().coerceAtLeast(1f)
            val fitScale = minOf(boxW / bmpW, boxH / bmpH)
            val drawnW = bmpW * fitScale
            val drawnH = bmpH * fitScale
            val imgLeft = (boxW - drawnW) / 2f
            val imgTop = (boxH - drawnH) / 2f

            Image(
                bitmap = enhancedPreview.asImageBitmap(),
                contentDescription = "معاينة المستند قبل الحفظ",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )

            var activeDragHandle by remember { mutableStateOf<DragHandle?>(null) }
            val hitRadiusPx = with(density) { 30.dp.toPx() }

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(imgLeft, imgTop, drawnW, drawnH, cropRect) {
                        detectDragGestures(
                            onDragStart = { start ->
                                val lPx = imgLeft + cropRect.left * drawnW
                                val tPx = imgTop + cropRect.top * drawnH
                                val rPx = imgLeft + cropRect.right * drawnW
                                val bPx = imgTop + cropRect.bottom * drawnH

                                val corners = listOf(
                                    DragHandle.TOP_LEFT to Offset(lPx, tPx),
                                    DragHandle.TOP_RIGHT to Offset(rPx, tPx),
                                    DragHandle.BOTTOM_LEFT to Offset(lPx, bPx),
                                    DragHandle.BOTTOM_RIGHT to Offset(rPx, bPx)
                                )
                                val nearest = corners.minByOrNull { hypot(start.x - it.second.x, start.y - it.second.y) }
                                activeDragHandle = when {
                                    nearest != null && hypot(start.x - nearest.second.x, start.y - nearest.second.y) <= hitRadiusPx ->
                                        nearest.first
                                    start.x in lPx..rPx && start.y in tPx..bPx ->
                                        DragHandle.MOVE
                                    else -> null
                                }
                            },
                            onDragEnd = { activeDragHandle = null },
                            onDragCancel = { activeDragHandle = null },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val dx = dragAmount.x / drawnW.coerceAtLeast(1f)
                                val dy = dragAmount.y / drawnH.coerceAtLeast(1f)
                                val minSpan = 0.16f
                                val updated = when (activeDragHandle) {
                                    DragHandle.TOP_LEFT -> cropRect.copy(
                                        left = (cropRect.left + dx).coerceIn(0f, cropRect.right - minSpan),
                                        top = (cropRect.top + dy).coerceIn(0f, cropRect.bottom - minSpan)
                                    )
                                    DragHandle.TOP_RIGHT -> cropRect.copy(
                                        right = (cropRect.right + dx).coerceIn(cropRect.left + minSpan, 1f),
                                        top = (cropRect.top + dy).coerceIn(0f, cropRect.bottom - minSpan)
                                    )
                                    DragHandle.BOTTOM_LEFT -> cropRect.copy(
                                        left = (cropRect.left + dx).coerceIn(0f, cropRect.right - minSpan),
                                        bottom = (cropRect.bottom + dy).coerceIn(cropRect.top + minSpan, 1f)
                                    )
                                    DragHandle.BOTTOM_RIGHT -> cropRect.copy(
                                        right = (cropRect.right + dx).coerceIn(cropRect.left + minSpan, 1f),
                                        bottom = (cropRect.bottom + dy).coerceIn(cropRect.top + minSpan, 1f)
                                    )
                                    DragHandle.MOVE -> {
                                        val w = cropRect.right - cropRect.left
                                        val h = cropRect.bottom - cropRect.top
                                        val newL = (cropRect.left + dx).coerceIn(0f, 1f - w)
                                        val newT = (cropRect.top + dy).coerceIn(0f, 1f - h)
                                        NormalizedCropRect(newL, newT, newL + w, newT + h)
                                    }
                                    null -> cropRect
                                }
                                onCropChange(updated.clamped())
                            }
                        )
                    }
            ) {
                val lPx = imgLeft + cropRect.left * drawnW
                val tPx = imgTop + cropRect.top * drawnH
                val rPx = imgLeft + cropRect.right * drawnW
                val bPx = imgTop + cropRect.bottom * drawnH
                val cropW = (rPx - lPx).coerceAtLeast(1f)
                val cropH = (bPx - tPx).coerceAtLeast(1f)

                // Darken outside crop box
                val scrim = Color.Black.copy(alpha = 0.52f)
                drawRect(scrim, Offset.Zero, Size(size.width, tPx))
                drawRect(scrim, Offset(0f, bPx), Size(size.width, (size.height - bPx).coerceAtLeast(0f)))
                drawRect(scrim, Offset(0f, tPx), Size(lPx, cropH))
                drawRect(scrim, Offset(rPx, tPx), Size((size.width - rPx).coerceAtLeast(0f), cropH))

                // Rule of thirds subtle lines
                val gridColor = Color.White.copy(alpha = 0.28f)
                for (i in 1..2) {
                    val gx = lPx + cropW * (i / 3f)
                    val gy = tPx + cropH * (i / 3f)
                    drawLine(gridColor, Offset(gx, tPx), Offset(gx, bPx), 1.dp.toPx())
                    drawLine(gridColor, Offset(lPx, gy), Offset(rPx, gy), 1.dp.toPx())
                }

                // Crop rectangle border
                drawRect(
                    color = Color.White,
                    topLeft = Offset(lPx, tPx),
                    size = Size(cropW, cropH),
                    style = Stroke(width = 2.dp.toPx())
                )

                // 4 Corner Handles
                val handleRadius = 8.dp.toPx()
                listOf(
                    Offset(lPx, tPx),
                    Offset(rPx, tPx),
                    Offset(lPx, bPx),
                    Offset(rPx, bPx)
                ).forEach { center ->
                    drawCircle(Color.White, radius = handleRadius + 2.dp.toPx(), center = center)
                    drawCircle(palette.primary, radius = handleRadius, center = center)
                }
            }
        }

        // Studio Enhancement & Save Controls Panel
        Surface(
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.cardBorder),
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Auto-Crop + Aspect Presets
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = autoCroppedBadge,
                        onClick = onAutoCrop,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.CropFree,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        label = {
                            Text("قص تلقائي", fontFamily = TajawalFontFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.primaryTint,
                            selectedLabelColor = palette.primaryDark,
                            selectedLeadingIconColor = palette.primaryDark,
                            containerColor = palette.softSurface,
                            labelColor = InkPrimary,
                            iconColor = palette.primary
                        ),
                        modifier = Modifier.testTag("scanner_auto_crop_chip")
                    )

                    DocumentAspectPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = false,
                            onClick = { onSelectPreset(preset) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Crop,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            label = {
                                Text(preset.label, fontFamily = TajawalFontFamily, fontSize = 11.sp)
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = palette.softSurface,
                                labelColor = InkPrimary,
                                iconColor = palette.primary
                            )
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DocumentEnhancementFilter.entries.forEach { filter ->
                        val selected = filter == selectedFilter
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectFilter(filter) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.AutoFixHigh,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = filter.label,
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 12.sp
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.primaryTint,
                                selectedLabelColor = palette.primaryDark,
                                selectedLeadingIconColor = palette.primaryDark
                            ),
                            modifier = Modifier.testTag("scanner_filter_${filter.name.lowercase()}")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "السطوع",
                        fontFamily = TajawalFontFamily,
                        fontSize = 12.sp,
                        color = InkMuted
                    )
                    Slider(
                        value = brightnessOffset,
                        onValueChange = onBrightnessChange,
                        valueRange = -45f..45f,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.primary,
                            activeTrackColor = palette.primary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                if (showTitleInput) {
                    OutlinedTextField(
                        value = documentTitle,
                        onValueChange = onTitleChange,
                        label = {
                            Text("اسم المستند", fontFamily = TajawalFontFamily, fontSize = 12.sp)
                        },
                        placeholder = {
                            Text("مثال: صورة العقد الموقّع / بطاقة الهوية", fontFamily = TajawalFontFamily, fontSize = 12.sp)
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.primary,
                            unfocusedBorderColor = palette.cardBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scanner_title_input")
                    )
                }

                if (supportsPdfExport && (onAddAnotherPage != null || onSaveAsPdf != null)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (onAddAnotherPage != null) {
                            OutlinedButton(
                                onClick = onAddAnotherPage,
                                enabled = !isProcessing,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("scanner_add_page_button")
                            ) {
                                Icon(Icons.Rounded.Add, null, tint = palette.primaryDark, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (queuedPageCount > 0) "صفحة إضافية ($queuedPageCount)" else "+ صفحة لملف PDF",
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = palette.primaryDark
                                )
                            }
                        }

                        if (onSaveAsPdf != null && queuedPageCount == 0) {
                            OutlinedButton(
                                onClick = onSaveAsPdf,
                                enabled = !isProcessing,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, palette.cardBorder),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("scanner_save_as_pdf_button")
                            ) {
                                Icon(Icons.Outlined.PictureAsPdf, null, tint = InkPrimary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "تحويل وحفظ كـ PDF",
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = InkPrimary
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = onSave,
                    enabled = !isProcessing,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(vertical = 13.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("scanner_save_button")
                ) {
                    if (isProcessing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    } else {
                        Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = saveButtonLabel,
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}
