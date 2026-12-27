@file:OptIn(androidx.camera.camera2.interop.ExperimentalCamera2Interop::class)

package com.n30dyn4m1c.photosphere.orbiscam

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.CaptureRequest
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.isActive
import com.n30dyn4m1c.photosphere.storage.MediaExporter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.FlashlightOff
import androidx.compose.material3.Slider
import kotlin.math.roundToInt
import androidx.compose.material.icons.outlined.Camera
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PanoramaPhotosphere
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.n30dyn4m1c.photosphere.result.panoramaTextureLimit
import com.n30dyn4m1c.photosphere.result.PanoramaSphereView
import com.n30dyn4m1c.photosphere.stitching.sampleSizeFor
import com.n30dyn4m1c.photosphere.ui.theme.ChromeScrim
import com.n30dyn4m1c.photosphere.ui.theme.GlassContent
import com.n30dyn4m1c.photosphere.ui.theme.GlassSurface
import com.n30dyn4m1c.photosphere.ui.theme.PillShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

// ---------------------------------------------------------------------------
// 1. Gallery & Interactive 360° Viewer Screen
// ---------------------------------------------------------------------------

@Composable
fun GalleryViewerScreen(
    onOpenImport: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var selectedLabel by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    var recentFiles by remember { mutableStateOf(emptyList<MediaExporter.ExportedPanorama>()) }
    var library by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    val readPermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
        else Manifest.permission.READ_EXTERNAL_STORAGE
    fun granted(name: String) = ContextCompat.checkSelfPermission(context, name) == PackageManager.PERMISSION_GRANTED
    fun canBrowse() = granted(readPermission) || (Build.VERSION.SDK_INT >= 34 &&
        granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
    val requestLibrary = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        library = canBrowse()
        if (!library) Toast.makeText(context, "Puoi sempre aprire un singolo file", Toast.LENGTH_SHORT).show()
        refresh++
    }
    androidx.lifecycle.compose.LifecycleResumeEffect(library, refresh) {
        val browse = library && canBrowse()
        if (!browse) library = false
        val job = scope.launch {
            scanning = true
            recentFiles = emptyList()
            val result = withContext(Dispatchers.IO) {
                runCatching { MediaExporter.savedPanoramas(context, browse) { isActive } }
            }
            scanning = false
            result.onSuccess { recentFiles = it }.onFailure {
                Toast.makeText(context, "Impossibile leggere le foto salvate", Toast.LENGTH_SHORT).show()
            }
        }
        onPauseOrDispose { job.cancel() }
    }

    fun loadUri(uri: Uri, label: String) {
        loading = true
        scope.launch {
            val bmp = withContext(Dispatchers.IO) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    val sample = sampleSizeFor(
                        bounds.outWidth.coerceAtLeast(1),
                        bounds.outHeight.coerceAtLeast(1),
                        panoramaTextureLimit(bounds.outWidth, bounds.outHeight),
                    )
                    context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                    }
                }.getOrNull()
            }
            loading = false
            if (bmp != null) {
                selectedBitmap = bmp
                selectedLabel = label
            } else {
                Toast.makeText(context, "Impossibile aprire l'immagine", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) loadUri(uri, "Foto 360° da galleria")
    }

    val activeBmp = selectedBitmap
    if (activeBmp != null) {
        BackHandler { selectedBitmap = null }
        Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
            PanoramaSphereView(bitmap = activeBmp, modifier = Modifier.fillMaxSize())
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .systemBarsPadding()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { selectedBitmap = null },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(GlassSurface),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Indietro", tint = GlassContent)
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = selectedLabel,
                    color = GlassContent,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier
                        .clip(PillShape)
                        .background(GlassSurface)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        return
    }

    fun leaveGallery() {
        if (library) library = false else onBack()
    }
    BackHandler { leaveGallery() }
    LazyColumn(
        modifier = modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { leaveGallery() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Indietro")
                }
                Text(
                    text = "Foto 360°",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }

            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    if (library) library = false
                    else if (canBrowse()) library = true
                    else requestLibrary.launch(if (Build.VERSION.SDK_INT >= 34)
                        arrayOf(readPermission, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                        else arrayOf(readPermission))
                },
                shape = PillShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
            ) {
                Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Text(if (library) "Solo album OrbisCam" else "Apri foto 360° dalla galleria", style = MaterialTheme.typography.titleSmall)
            }

            Spacer(Modifier.height(8.dp))
            if (!library) Text(
                "Solo panoramiche GPano. Per cercare in altri album consenti l’accesso alle foto.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { picker.launch("image/*") }) { Text("Apri un altro file") }
                if (library && Build.VERSION.SDK_INT >= 34 && !granted(readPermission)) {
                    TextButton(onClick = {
                        requestLibrary.launch(arrayOf(readPermission, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
                    }) { Text("Cambia selezione") }
                }
            }
            OutlinedButton(
                onClick = onOpenImport,
                shape = PillShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Icon(Icons.Outlined.Image, contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Text("Unisci scatti esistenti")
            }

            if (loading || scanning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

        }
        item {
            Text(
                if (library) "Galleria 360° (${recentFiles.size})" else "OrbisCam (${recentFiles.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            if (recentFiles.isEmpty() && !scanning) {
                Text("Nessuna foto GPano trovata tra le immagini accessibili.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        items(recentFiles, key = { it.uri.toString() }) { file ->
            var thumb by remember(file.uri) { mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(file.uri) {
                if (Build.VERSION.SDK_INT >= 29) {
                    thumb = withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.loadThumbnail(file.uri, android.util.Size(240, 120), null)
                        }.getOrNull()
                    }
                }
            }
            Card(
                onClick = { loadUri(file.uri, file.displayName) },
                enabled = !loading,
                shape = RoundedCornerShape(14.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val preview = thumb
                    if (preview == null) Icon(Icons.Outlined.PanoramaPhotosphere, null, Modifier.size(44.dp))
                    else Image(preview.asImageBitmap(), null,
                        Modifier.width(88.dp).height(44.dp).clip(RoundedCornerShape(8.dp)))
                    Spacer(Modifier.width(12.dp))
                    Text(file.displayName, style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 2. Full-Screen Photogrammetry Video + Audio + Sensors Screen
// ---------------------------------------------------------------------------

private fun cameraSelectorForLens(lens: CameraLensInfo?): CameraSelector {
    val targetId = when {
        lens == null -> null
        lens.isPhysicalSubCamera && !lens.parentLogicalId.isNullOrBlank() -> lens.parentLogicalId
        lens.id.contains("@zoom_") -> lens.parentLogicalId ?: lens.id.substringBefore("@zoom_")
        else -> lens.id
    }
    if (targetId.isNullOrBlank()) return CameraSelector.DEFAULT_BACK_CAMERA
    return CameraSelector.Builder()
        .apply { if (lens?.isPhysicalSubCamera == true) setPhysicalCameraId(lens.id) }
        .addCameraFilter { infos ->
            val match = infos.filter { info ->
                runCatching { Camera2CameraInfo.from(info).cameraId == targetId }.getOrDefault(false)
            }
            match
        }
        .build()
}

private val FIELD_CHECKLIST = listOf(
    "Lente e zoom scelti · C0 facoltativo",
    "Riferimento fisso visibile da più posizioni",
    "2 s fermo a inizio e fine",
    "Se uso fogli, sono rigidi e misurati",
)

@SuppressLint("MissingPermission", "UnsafeOptInUsageError")
@Composable
fun PhotogrammetryScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val inventory = remember { CameraLensInventory.scan(context) }
    val backLenses = remember(inventory) {
        inventory.backLenses.ifEmpty { inventory.lenses }
    }
    val recorder = remember { PhotogrammetrySessionRecorder(context) }

    var stats by remember { mutableStateOf(RecorderStats()) }
    var lensIdx by remember(backLenses) {
        mutableIntStateOf(backLenses.indexOfFirst { it.role == LensRole.MAIN_WIDE && it.parentLogicalId == null }.coerceAtLeast(0))
    }
    val selectedLens = backLenses.getOrNull(lensIdx % backLenses.size.coerceAtLeast(1))
    var disableEis by remember { mutableStateOf(OrbisCamPrefs.isDisableEis(context)) }
    var lockExposure by remember { mutableStateOf(false) }
    var infinityFocus by remember { mutableStateOf(false) }
    var recordAudio by remember { mutableStateOf(OrbisCamPrefs.isRecordAudio(context)) }
    var sessionLabel by remember { mutableStateOf("unical_pilot") }
    var route by remember { mutableStateOf(SurveyGuide.INDOOR) }
    var tagSide by remember { mutableStateOf("") }
    var tagPair by remember { mutableStateOf("") }
    var objectLength by remember { mutableStateOf("") }
    fun positive(raw: String) = raw.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
    val sideMm = positive(tagSide)
    val pairM = positive(tagPair)
    val validTags = (tagSide.isBlank() || (sideMm != null && sideMm < 10000)) &&
        (tagPair.isBlank() || (sideMm != null && pairM != null && pairM > sideMm/1000 && pairM < 10000))
    var markerTime by remember { mutableStateOf(0L) }
    var baseline by remember { mutableStateOf("") }
    var camera by remember(selectedLens?.id, disableEis, infinityFocus) { mutableStateOf<androidx.camera.core.Camera?>(null) }
    var torch by remember(camera) { mutableStateOf(false) }
    var ev by remember(camera) { mutableIntStateOf(camera?.cameraInfo?.exposureState?.exposureCompensationIndex ?: 0) }
    var markerNote by remember { mutableStateOf("") }

    var showChecklistDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showNoteDialog by remember { mutableStateOf(false) }
    val checked = remember { mutableStateListOf<Boolean>().apply { repeat(FIELD_CHECKLIST.size) { add(false) } } }

    var controls by remember { mutableStateOf<Camera2CameraControl?>(null) }
    var boundId by remember { mutableStateOf("") }
    var videoCapture by remember(selectedLens?.id, disableEis, infinityFocus) { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var audioTrack by remember { mutableStateOf(false) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }

    val previewView = remember {
        PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
    }

    var permissionsRequested by remember { mutableStateOf(false) }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionsRequested = true
        if (it[Manifest.permission.RECORD_AUDIO] == false) {
            recordAudio = false
            OrbisCamPrefs.setRecordAudio(context, false)
        }
        Toast.makeText(context, "Premi REC per registrare con i permessi concessi", Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(selectedLens?.id, disableEis, infinityFocus) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            runCatching {
                val provider = providerFuture.get()
                provider.unbindAll()

                val previewBuilder = Preview.Builder()
                if (disableEis) {
                    Camera2Interop.Extender(previewBuilder)
                        .setCaptureRequestOption(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF)
                        .setCaptureRequestOption(
                            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF,
                        )
                }
                if (android.os.Build.VERSION.SDK_INT >= 28 && !disableEis && selectedLens?.hasOis == true) {
                    val manager = context.getSystemService(android.content.Context.CAMERA_SERVICE) as CameraManager
                    val info = manager.getCameraCharacteristics(selectedLens.parentLogicalId ?: selectedLens.id)
                    val modes = info[CameraCharacteristics.STATISTICS_INFO_AVAILABLE_OIS_DATA_MODES]
                    if (modes?.contains(CaptureRequest.STATISTICS_OIS_DATA_MODE_ON) == true) {
                        Camera2Interop.Extender(previewBuilder).setCaptureRequestOption(
                            CaptureRequest.STATISTICS_OIS_DATA_MODE, CaptureRequest.STATISTICS_OIS_DATA_MODE_ON
                        )
                    }
                }
                if (infinityFocus && (selectedLens?.minFocusDistanceD ?: 0f) > 0f) {
                    Camera2Interop.Extender(previewBuilder)
                        .setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                        .setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, 0f)
                }
                Camera2Interop.Extender(previewBuilder).setSessionCaptureCallback(
                    object : CameraCaptureSession.CaptureCallback() {
                        override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
                            recorder.frame(result)
                        }
                    }
                )
                val preview = previewBuilder.build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val qualitySelector = QualitySelector.fromOrderedList(
                    listOf(Quality.UHD, Quality.FHD, Quality.HD)
                )
                val vc = VideoCapture.withOutput(
                    Recorder.Builder().setQualitySelector(qualitySelector).build()
                )
                val cam = provider.bindToLifecycle(
                    lifecycleOwner,
                    cameraSelectorForLens(selectedLens),
                    preview,
                    vc,
                )
                runCatching {
                    cam.cameraControl.setZoomRatio(selectedLens?.targetZoomRatio ?: 1f)
                }
                controls = Camera2CameraControl.from(cam.cameraControl)
                boundId = Camera2CameraInfo.from(cam.cameraInfo).cameraId
                camera = cam
                videoCapture = vc
            }.onFailure {
                Toast.makeText(context, "Camera video: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun setExposureLocked(locked: Boolean) {
        if (!lockExposure) return
        val options = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, locked)
            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, locked)
            .build()
        controls?.addCaptureRequestOptions(options)
    }

    val stopEverything: () -> Unit = {
        setExposureLocked(false)
        activeRecording?.stop()
        activeRecording = null
        if (recorder.currentStats().isRecording) {
            recorder.stopSession()
        }
    }

    DisposableEffect(recorder) {
        recorder.onStats = { stats = it }
        onDispose { stopEverything() }
    }

    BackHandler {
        stopEverything()
        onBack()
    }

    val isCalibrated = selectedLens?.let { OrbisCamPrefs.hasLensCalibration(context, it.id) } == true
    val shortLens = when (selectedLens?.role) {
        LensRole.ULTRAWIDE -> "UW"
        LensRole.TELEPHOTO -> "Tele"
        LensRole.MACRO -> "Macro"
        LensRole.FRONT -> "Front"
        else -> "Main"
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        // FULL-SCREEN live viewfinder
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        // Soft top & bottom gradient scrims for glass readability
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(120.dp)
                .background(Brush.verticalGradient(listOf(ChromeScrim, Color.Transparent))),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(180.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, ChromeScrim))),
        )

        // TOP GLASS BAR
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(
                onClick = {
                    stopEverything()
                    onBack()
                },
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(GlassSurface),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Indietro", tint = GlassContent)
            }

            // Status pill
            val pillBg = if (stats.isRecording) Color(0xFFD14343) else GlassSurface
            val statusText = if (stats.isRecording) {
                val m = stats.elapsedSec / 60
                val s = stats.elapsedSec % 60
                "● REC %02d:%02d".format(m, s)
            } else {
                "$shortLens · ${if (disableEis) "SfM" else "Auto"} · ${if (isCalibrated) "C0" else "Standard"}"
            }
            Text(
                text = statusText,
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(PillShape)
                    .background(pillBg)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(
                    enabled = !stats.isRecording,
                    onClick = { showChecklistDialog = true },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(GlassSurface),
                ) {
                    Icon(Icons.Outlined.Checklist, contentDescription = "Checklist", tint = GlassContent)
                }
                IconButton(
                    enabled = !stats.isRecording,
                    onClick = { showSettingsDialog = true },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(GlassSurface),
                ) {
                    Icon(Icons.Outlined.Tune, contentDescription = "Opzioni camera", tint = GlassContent)
                }
            }
        }

        DisposableEffect(camera, lifecycleOwner) {
            val info = camera?.cameraInfo
            val observer = androidx.lifecycle.Observer<Int> {
                val on = it == androidx.camera.core.TorchState.ON
                if (torch != on) recorder.control("torch", on)
                torch = on
            }
            info?.torchState?.observe(lifecycleOwner, observer)
            onDispose { info?.torchState?.removeObserver(observer) }
        }
        camera?.let { cam ->
            val exposure = cam.cameraInfo.exposureState
            val range = exposure.exposureCompensationRange
            Row(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp)
                .padding(horizontal = 12.dp).fillMaxWidth().background(GlassSurface, PillShape)
                .padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(enabled = cam.cameraInfo.hasFlashUnit(), onClick = {
                    val enable = !torch
                    val future = cam.cameraControl.enableTorch(enable)
                    future.addListener({
                        runCatching { future.get() }
                            .onFailure { Toast.makeText(context, "Torcia non disponibile", Toast.LENGTH_SHORT).show() }
                    }, ContextCompat.getMainExecutor(context))
                }) {
                    Icon(if (torch) Icons.Outlined.FlashlightOn else Icons.Outlined.FlashlightOff, "Torcia", tint = GlassContent)
                }
                IconButton(onClick = {
                    val enable = !recordAudio
                    val recording = activeRecording
                    if (recording != null && !audioTrack) {
                        Toast.makeText(context, "Per attivare il microfono, autorizzalo prima della prossima registrazione.", Toast.LENGTH_LONG).show()
                    } else if (recording != null && runCatching { recording.mute(!enable) }.isFailure) {
                        Toast.makeText(context, "Microfono non disponibile", Toast.LENGTH_SHORT).show()
                    } else {
                        recordAudio = enable
                        recorder.control("microphone", enable)
                        permissionsRequested = false
                        OrbisCamPrefs.setRecordAudio(context, enable)
                    }
                }) {
                    Icon(if (recordAudio) Icons.Outlined.Mic else Icons.Outlined.MicOff,
                        if (recordAudio) "Disattiva microfono" else "Attiva microfono", tint = GlassContent)
                }
                if (exposure.isExposureCompensationSupported && range.upper > range.lower) {
                    Slider(value = ev.toFloat(), onValueChange = { value ->
                        val index = value.roundToInt()
                        if (index != ev) {
                            ev = index
                            val future = cam.cameraControl.setExposureCompensationIndex(index)
                            future.addListener({
                                if (index == ev) runCatching { future.get() }.onFailure {
                                    ev = exposure.exposureCompensationIndex
                                    Toast.makeText(context, "Compensazione non disponibile", Toast.LENGTH_SHORT).show()
                                }
                            }, ContextCompat.getMainExecutor(context))
                        }
                    }, modifier = Modifier.weight(1f), enabled = !stats.isRecording || !lockExposure,
                        steps = range.upper - range.lower - 1, valueRange = range.lower.toFloat()..range.upper.toFloat())
                    Text("EV %+.2f".format(ev * exposure.exposureCompensationStep.toFloat()),
                        color = GlassContent, style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp))
                }
            }
        }

        // BOTTOM GLASS BAR
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!stats.isRecording) {
                TextButton(onClick = { showChecklistDialog = true },
                    modifier = Modifier.background(GlassSurface, PillShape)) {
                    val label = if (sideMm == null) "Misure" else "Tag $tagSide mm"
                    Text("Percorso · ${route.title}   ›   $label", color = GlassContent)
                }
            } else {
                Column(Modifier.fillMaxWidth().background(GlassSurface, MaterialTheme.shapes.medium)
                    .padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text("A ${stats.accelSamples} · G ${stats.gyroSamples} · GPS ${stats.gpsSamples} · Note ${stats.markersCount}",
                        color = GlassContent, style = MaterialTheme.typography.labelSmall)
                    stats.motionWarning?.let { Text(it, color = Color(0xFFFFCB65), style = MaterialTheme.typography.labelLarge) }
                    val prompt = route.prompts.getOrNull(stats.step)
                    if (prompt != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${stats.step+1}/${route.prompts.size} · $prompt", modifier = Modifier.weight(1f),
                                color = GlassContent, style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { recorder.completePass() }) {
                                Text(if (stats.step == route.prompts.lastIndex) "Fatto" else "Avanti", color = GlassContent)
                            }
                        }
                    } else if (route != SurveyGuide.FREE) Text("Passaggi confermati · ferma il video quando vuoi", color = GlassContent)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                // Quick measurement note
                IconButton(
                    onClick = {
                        markerTime = android.os.SystemClock.elapsedRealtimeNanos()
                        baseline = ""
                        markerNote = ""
                        objectLength = ""
                        showNoteDialog = true
                    },
                    enabled = stats.isRecording,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(if (stats.isRecording) GlassSurface else GlassSurface.copy(alpha = 0.25f)),
                ) {
                    Icon(
                        Icons.Outlined.EditNote,
                        contentDescription = "Aggiungi nota",
                        tint = if (stats.isRecording) GlassContent else GlassContent.copy(alpha = 0.4f),
                    )
                }

                // Big pro REC / STOP shutter
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(78.dp)
                        .clip(CircleShape)
                        .border(4.dp, Color.White, CircleShape)
                        .clickable {
                            if (!stats.isRecording) {
                                if (!validTags) { showChecklistDialog = true; return@clickable }
                                val vc = videoCapture ?: return@clickable
                                val missing = buildList {
                                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                                        add(Manifest.permission.ACCESS_COARSE_LOCATION)
                                        add(Manifest.permission.ACCESS_FINE_LOCATION)
                                    }
                                    if (recordAudio && ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                                        add(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                                if (missing.isNotEmpty() && (!permissionsRequested || Manifest.permission.RECORD_AUDIO in missing)) {
                                    permLauncher.launch(missing.toTypedArray())
                                    return@clickable
                                }
                                runCatching {
                                    audioTrack = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                    val dir = recorder.startSession(
                                        audioTrack = audioTrack,
                                        microphone = recordAudio && audioTrack,
                                        torch = torch,
                                        cameraId = boundId,
                                        infinityRequested = infinityFocus && (selectedLens?.minFocusDistanceD ?: 0f) > 0f,
                                        lockRequested = lockExposure,
                                        lensId = selectedLens?.id ?: "0",
                                        lensRole = selectedLens?.role?.label ?: "Main Wide",
                                        eisDisabledRequested = disableEis,
                                        dualCamRequested = false,
                                        label = sessionLabel,
                                        route = route,
                                        tagSideMm = sideMm,
                                        tagPairM = pairM,
                                    )
                                    setExposureLocked(true)
                                    val opts = FileOutputOptions.Builder(File(dir, "video.mp4")).build()
                                    var pending = vc.output.prepareRecording(context, opts)
                                    if (audioTrack) pending = pending.withAudioEnabled(!recordAudio)
                                    activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { ev ->
                                        if (ev is VideoRecordEvent.Start) recorder.videoStarted(dir)
                                        if (ev is VideoRecordEvent.Finalize) {
                                            if (recorder.currentStats().sessionDir == dir.absolutePath) {
                                                setExposureLocked(false)
                                                activeRecording = null
                                                recorder.stopSession()
                                            }
                                            if (!ev.hasError()) {
                                                kotlin.concurrent.thread(name = "OrbisCam-PTS") {
                                                    runCatching { writeVideoTimeline(dir) }.onFailure {
                                                        android.util.Log.w("OrbisCam", "Video timeline unavailable", it)
                                                    }
                                                }
                                            }
                                            val msg = if (ev.hasError()) "Errore video: ${ev.error}" else "Sessione salvata"
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }.onFailure {
                                    setExposureLocked(false)
                                    recorder.stopSession()
                                    Toast.makeText(context, "Errore video: ${it.message}", Toast.LENGTH_LONG).show()
                                }
                            } else {
                                stopEverything()
                            }
                        },
                ) {
                    if (stats.isRecording) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFFE53935)),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFE53935)),
                        )
                    }
                }

                // Quick lens cycle pill
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(GlassSurface)
                        .clickable(enabled = !stats.isRecording && backLenses.size > 1) {
                            lensIdx = (lensIdx + 1) % backLenses.size
                        },
                ) {
                    Text(
                        text = shortLens,
                        color = GlassContent,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }

    // --- Dialogs (keeps viewfinder 100% clean!) ---

    if (showChecklistDialog) {
        AlertDialog(
            onDismissRequest = { showChecklistDialog = false },
            icon = { Icon(Icons.Outlined.CheckCircle, contentDescription = null) },
            title = { Text("Percorso e misure") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SurveyGuide.entries.forEach { option ->
                            FilterChip(selected = option == route, onClick = { route = option }, label = { Text(option.title) })
                        }
                    }
                    Text("Conferma i passaggi a mano. Puoi terminare prima. I fogli sono facoltativi.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(tagSide, { tagSide = it }, singleLine = true,
                        label = { Text("Lato nero AprilTag (mm)") }, placeholder = { Text("Es. 160") })
                    OutlinedTextField(tagPair, { tagPair = it }, singleLine = true,
                        label = { Text("Centri M00–M01 (m)") })
                    if (!validTags) Text("Verifica il lato in mm e la distanza tra i centri in metri.", color = MaterialTheme.colorScheme.error)
                    Text("Usa solo tag fissi M00–M07 di uguale lato. Se non li usi lascia vuoto. Avvicinati e riprendili di lato da più punti.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = sessionLabel,
                        onValueChange = { sessionLabel = it },
                        label = { Text("Nome sessione") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FIELD_CHECKLIST.forEachIndexed { idx, item ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = checked[idx], onCheckedChange = { checked[idx] = it })
                            Text(item, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = validTags, onClick = { showChecklistDialog = false }) { Text("OK") }
            },
        )
    }

    if (showSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            icon = { Icon(Icons.Outlined.Tune, contentDescription = null) },
            title = { Text("Opzioni acquisizione") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Lente (${backLenses.size} rilevate)", style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        backLenses.forEachIndexed { idx, lens ->
                            FilterChip(
                                selected = idx == lensIdx % backLenses.size,
                                onClick = { lensIdx = idx },
                                label = { Text(lens.role.label) },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Disattiva EIS e OIS", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = disableEis, onCheckedChange = {
                            disableEis = it
                            OrbisCamPrefs.setDisableEis(context, it)
                        })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Audio / note vocali", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = recordAudio, onCheckedChange = {
                            recordAudio = it
                            OrbisCamPrefs.setRecordAudio(context, it)
                        })
                    }
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text("Fuoco a infinito · distanze lunghe", Modifier.weight(1f))
                        Switch(infinityFocus, { infinityFocus = it }, enabled = (selectedLens?.minFocusDistanceD ?: 0f) > 0f)
                    }
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text("Blocca esposizione e bianco al REC", Modifier.weight(1f))
                        Switch(lockExposure, { lockExposure = it })
                    }
                    Text(
                        text = if (isCalibrated) "Profilo C0 incluso come riferimento per le foto. Il video può avere un ritaglio diverso."
                        else "Puoi registrare subito con le impostazioni del telefono. Usa C0 solo per misurare la lente.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettingsDialog = false }) { Text("Chiudi") }
            },
        )
    }

    if (showNoteDialog && stats.isRecording) {
        val meters = baseline.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
        AlertDialog(
            onDismissRequest = { showNoteDialog = false },
            title = { Text("Nota / misura") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(value = objectLength, onValueChange = { objectLength = it },
                        label = { Text("Lunghezza oggetto (m)") }, singleLine = true)
                    if (objectLength.isNotBlank()) Text("Descrivi gli estremi nella nota. È una misura di controllo, separata dal movimento della lente.")
                    OutlinedTextField(value = markerNote, onValueChange = { markerNote = it },
                        label = { Text("Nota o riferimento visibile") }, singleLine = true)
                    if (stats.markersCount > 0) {
                        OutlinedTextField(value = baseline, onValueChange = { baseline = it },
                            label = { Text("Spostamento in metri") }, singleLine = true,
                            isError = baseline.isNotBlank() && meters == null)
                        Text("Facoltativo. Distanza in linea retta tra la lente al marker precedente e la lente qui. Usa una misura reale.")
                    } else Text("Per dare una scala al video, salva qui il primo punto. Al prossimo indica la distanza misurata tra le due posizioni della lente.")
                }
            },
            confirmButton = {
                TextButton(enabled = (baseline.isBlank() || meters != null) &&
                    (objectLength.isBlank() || (positive(objectLength) != null && markerNote.isNotBlank())), onClick = {
                    recorder.addMarker(markerNote, markerTime, meters, positive(objectLength))
                    markerNote = ""
                    showNoteDialog = false
                    Toast.makeText(context, "Marker salvato", Toast.LENGTH_SHORT).show()
                }) { Text("Salva") }
            },
            dismissButton = {
                TextButton(onClick = { showNoteDialog = false }) { Text("Annulla") }
            },
        )
    }
}

// ---------------------------------------------------------------------------
// 3. Full-Screen Visual ChArUco Calibration (Per-Step Reticles + Animated Phone/Frustum)
// ---------------------------------------------------------------------------

private data class CalibPose(
    val shortTitle: String,
    val offsetX: Float,   // normalized -1..1 on viewfinder
    val offsetY: Float,   // normalized -1..1 on viewfinder
    val scale: Float,     // target board width fraction
    val tiltXDeg: Float,  // pitch relative to board
    val tiltYDeg: Float,  // yaw relative to board
    val rollDeg: Float,   // in-plane rotation
    val phoneSideAngle: Float, // angle for cyclic side/top diagram animation
    val hint: String,
)

private val CALIB_POSES = listOf(
    CalibPose("Frontale · centro", 0f, 0f, 0.56f, 0f, 0f, 0f, 0f, "Prendi FOGLIO C0 · dritto davanti (~45 cm)"),
    CalibPose("Vicino · riempi", 0f, 0f, 0.78f, 0f, 0f, 0f, 0f, "Avvicinati a FOGLIO C0 (~25 cm)"),
    CalibPose("Alto a sinistra", -0.32f, -0.25f, 0.42f, 0f, 0f, 0f, -10f, "FOGLIO C0 in alto a sinistra"),
    CalibPose("Alto a destra", 0.32f, -0.25f, 0.42f, 0f, 0f, 0f, 10f, "FOGLIO C0 in alto a destra"),
    CalibPose("Basso a sinistra", -0.32f, 0.25f, 0.42f, 0f, 0f, 0f, -10f, "FOGLIO C0 in basso a sinistra"),
    CalibPose("Basso a destra", 0.32f, 0.25f, 0.42f, 0f, 0f, 0f, 10f, "FOGLIO C0 in basso a destra"),
    CalibPose("Inclina 25° SX", -0.06f, 0f, 0.58f, 0f, 28f, 0f, -26f, "Sposta il telefono di 25° a sinistra"),
    CalibPose("Inclina 25° DX", 0.06f, 0f, 0.58f, 0f, -28f, 0f, 26f, "Sposta il telefono di 25° a destra"),
    CalibPose("Inclina 25° ALTO", 0f, -0.06f, 0.58f, 28f, 0f, 0f, -24f, "Alza il telefono 25° guardando in basso"),
    CalibPose("Inclina 25° BASSO", 0f, 0.06f, 0.58f, -28f, 0f, 0f, 24f, "Abbassa il telefono 25° guardando in alto"),
    CalibPose("Ruota 90°", 0f, 0f, 0.48f, 0f, 0f, 90f, 0f, "Ruota il telefono in verticale (90°)"),
    CalibPose("Diagonale 40°", 0.04f, 0.03f, 0.52f, 16f, -18f, 38f, 20f, "Inclina FOGLIO C0 in diagonale"),
)

/**
 * Full-screen perspective reticle overlay drawn directly on top of the live camera.
 * Changes shape, size, position, and perspective skew for each of the 12 poses!
 */
@Composable
private fun CalibrationReticleOverlay(
    pose: CalibPose,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val cx = w * (0.5f + pose.offsetX * 0.52f)
        val cy = h * (0.5f + pose.offsetY * 0.48f)
        val boardW = minOf(w, h * 1.12f) * pose.scale * 0.88f
        val boardH = boardW * 0.70f

        val radX = Math.toRadians(pose.tiltXDeg.toDouble())
        val radY = Math.toRadians(pose.tiltYDeg.toDouble())
        val radZ = Math.toRadians(pose.rollDeg.toDouble())
        val cosZ = cos(radZ).toFloat()
        val sinZ = sin(radZ).toFloat()

        fun proj(u: Float, v: Float): Offset {
            val lx = u * boardW
            val ly = v * boardH
            val rx = lx * cosZ - ly * sinZ
            val ry = lx * sinZ + ly * cosZ
            val z = (rx * sin(radY) - ry * sin(radX)).toFloat() * 0.55f
            val persp = 1f / (1f + z / (w * 0.82f))
            return Offset(cx + rx * persp, cy + ry * persp)
        }

        val p0 = proj(-0.5f, -0.5f)
        val p1 = proj(0.5f, -0.5f)
        val p2 = proj(0.5f, 0.5f)
        val p3 = proj(-0.5f, 0.5f)

        // Subtle screen center crosshair
        drawLine(Color(0x28FFFFFF), Offset(w * 0.5f, h * 0.16f), Offset(w * 0.5f, h * 0.84f), strokeWidth = 1.5f)
        drawLine(Color(0x28FFFFFF), Offset(w * 0.08f, h * 0.5f), Offset(w * 0.92f, h * 0.5f), strokeWidth = 1.5f)

        // Translucent target board fill
        val quad = Path().apply {
            moveTo(p0.x, p0.y); lineTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); close()
        }
        drawPath(quad, color = Color(0x1838D39F))

        // Inner ChArUco guide grid (subtle)
        for (i in 1..4) {
            val t = -0.5f + i / 5f
            val v0 = proj(t, -0.5f); val v1 = proj(t, 0.5f)
            drawLine(Color(0x4538BDF8), v0, v1, strokeWidth = 1.5f)
        }
        for (j in 1..3) {
            val t = -0.5f + j / 4f
            val h0 = proj(-0.5f, t); val h1 = proj(0.5f, t)
            drawLine(Color(0x4538BDF8), h0, h1, strokeWidth = 1.5f)
        }

        // Crisp glowing outer perspective border
        drawPath(quad, color = Color(0xEE38D39F), style = Stroke(width = 4.5f))

        // Bold corner target dots
        listOf(p0, p1, p2, p3).forEach { pt ->
            drawCircle(color = Color(0xFF38D39F), radius = 8f, center = pt)
            drawCircle(color = Color(0xFF0B111A), radius = 3.5f, center = pt)
        }
    }
}

/**
 * Smooth cyclic animated mini-diagram (~3.4 s loop) showing:
 *   1. The printed ChArUco sheet lying flat/vertical as a reference bar,
 *   2. The smartphone icon smoothly swinging from neutral to the target pose,
 *   3. A translucent camera FOV frustum sweeping across the board!
 */
@Composable
private fun AnimatedPhoneFrustumGuide(
    pose: CalibPose,
    modifier: Modifier = Modifier,
) {
    val infinite = rememberInfiniteTransition(label = "frustum")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pose_t",
    )

    Canvas(
        modifier = modifier
            .size(width = 132.dp, height = 104.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xCC0B111A))
            .border(1.dp, Color(0x5538BDF8), RoundedCornerShape(14.dp)),
    ) {
        val w = size.width
        val h = size.height

        // ChArUco board reference at the bottom
        val boardLeft = w * 0.18f
        val boardRight = w * 0.82f
        val boardY = h * 0.80f
        val segs = 10
        val segW = (boardRight - boardLeft) / segs
        for (i in 0 until segs) {
            drawRect(
                color = if (i % 2 == 0) Color(0xFFE2E8F0) else Color(0xFF1E293B),
                topLeft = Offset(boardLeft + i * segW, boardY),
                size = Size(segW, 6.dp.toPx()),
            )
        }

        // Animated phone position along an arc above the sheet
        val targetAng = if (pose.tiltXDeg == 0f && pose.tiltYDeg == 0f) 0f else pose.phoneSideAngle * phase
        val rad = Math.toRadians(targetAng.toDouble())
        val baseDist = if (pose.scale > 0.7f) h * 0.34f else h * 0.50f
        val dist = h * 0.46f * (1f - phase) + baseDist * phase
        val px = w * (0.5f - pose.offsetX * phase * .42f) + (sin(rad) * dist * 0.92f).toFloat()
        val py = boardY - h * pose.offsetY * phase * .55f - (cos(rad) * dist).toFloat()

        // Translucent glowing FOV frustum cone from phone to board edges
        val frustum = Path().apply {
            moveTo(px, py)
            lineTo(boardLeft + 6f, boardY)
            lineTo(boardRight - 6f, boardY)
            close()
        }
        drawPath(frustum, color = Color(0x3338BDF8))
        drawLine(Color(0xAA38BDF8), Offset(px, py), Offset(boardLeft + 6f, boardY), strokeWidth = 1.6f)
        drawLine(Color(0xAA38BDF8), Offset(px, py), Offset(boardRight - 6f, boardY), strokeWidth = 1.6f)

        // Keep the lens legible on high-density screens.
        val rollVisual = if (pose.rollDeg != 0f) pose.rollDeg * phase else targetAng
        val unit = w / 132f
        rotate(degrees = rollVisual, pivot = Offset(px, py)) {
            drawRoundRect(
                color = Color(0xFFE2E8F0),
                topLeft = Offset(px - 17*unit, py - 6*unit),
                size = Size(34*unit, 12*unit),
                cornerRadius = CornerRadius(4*unit),
            )
            drawRoundRect(
                color = Color(0xFF0F172A),
                topLeft = Offset(px - 15*unit, py - 4*unit),
                size = Size(30*unit, 8*unit),
                cornerRadius = CornerRadius(3*unit),
            )
            drawCircle(Color(0xFF38D39F), radius = 3*unit, center = Offset(px, py + 4*unit))
        }
    }
}

@Composable
fun CalibrationAndLensesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val inventory = remember { CameraLensInventory.scan(context) }
    val backLenses = remember(inventory) { inventory.backLenses.ifEmpty { inventory.lenses } }
    var selectedLens by remember { mutableStateOf(backLenses.firstOrNull()) }
    var stepIndex by remember { mutableIntStateOf(0) }
    val progressByLens = remember {
        inventory.lenses.associate { lens ->
            lens.id to mutableStateListOf<Boolean>().apply { repeat(CALIB_POSES.size) { add(false) } }
        }
    }
    val doneSteps = progressByLens[selectedLens?.id] ?: remember {
        mutableStateListOf<Boolean>().apply { repeat(CALIB_POSES.size) { add(false) } }
    }
    var checking by remember { mutableStateOf(false) }
    var calibrating by remember { mutableStateOf(false) }
    var lastCheckMsg by remember(selectedLens?.id) { mutableStateOf<String?>(null) }
    var calibResultDialog by remember { mutableStateOf<CharucoCalibrationResult?>(null) }
    var showAnimGuide by remember { mutableStateOf(true) }
    var showLensesDialog by remember { mutableStateOf(false) }
    var imageCapture by remember(selectedLens?.id) { mutableStateOf<ImageCapture?>(null) }
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }

    val calibDir = remember(selectedLens?.id) {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        val roleSlug = (selectedLens?.role?.label ?: "main").lowercase().replace(" ", "_")
        File(base, "orbiscam_calib/lens_${selectedLens?.id ?: "0"}_$roleSlug").apply { mkdirs() }
    }

    LaunchedEffect(selectedLens?.id) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            runCatching {
                val provider = providerFuture.get()
                provider.unbindAll()
                val previewBuilder = Preview.Builder()
                Camera2Interop.Extender(previewBuilder)
                    .setCaptureRequestOption(
                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF,
                    )
                val preview = previewBuilder.build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val ic = ImageCapture.Builder()
                    .setTargetAspectRatio(androidx.camera.core.AspectRatio.RATIO_16_9)
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                val cam = provider.bindToLifecycle(
                    lifecycleOwner,
                    cameraSelectorForLens(selectedLens),
                    preview,
                    ic,
                )
                // Never label a 1× capture as ultrawide if the logical camera refuses zoom.
                val lens = selectedLens
                val zoom = cam.cameraControl.setZoomRatio(lens?.targetZoomRatio ?: 1f)
                zoom.addListener({
                    if (lens == selectedLens) {
                        runCatching { zoom.get() }
                            .onSuccess { imageCapture = ic }
                            .onFailure {
                                Toast.makeText(context, "Lente non disponibile. Scegline un’altra.", Toast.LENGTH_SHORT).show()
                            }
                    }
                }, ContextCompat.getMainExecutor(context))
            }.onFailure {
                Toast.makeText(context, "Errore lente ${selectedLens?.id}: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }, ContextCompat.getMainExecutor(context))
    }

    BackHandler { onBack() }
    val pose = CALIB_POSES[stepIndex]

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        // FULL-SCREEN live camera viewfinder
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        // Per-step perspective reticle overlay directly on top of the camera!
        CalibrationReticleOverlay(pose = pose, modifier = Modifier.fillMaxSize())

        // Soft top/bottom scrims
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(140.dp)
                .background(Brush.verticalGradient(listOf(ChromeScrim, Color.Transparent))),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(170.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, ChromeScrim))),
        )

        // TOP GLASS BAR
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(GlassSurface),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Indietro", tint = GlassContent)
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(GlassSurface)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "${stepIndex + 1}/${CALIB_POSES.size} · ${pose.shortTitle}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "${selectedLens?.role?.label.orEmpty()} · ID ${selectedLens?.id.orEmpty()}",
                    color = GlassContent, style = MaterialTheme.typography.labelSmall,
                )
                LinearProgressIndicator(
                    progress = { (doneSteps.count { it }).toFloat() / CALIB_POSES.size },
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .width(120.dp)
                        .height(3.dp),
                    color = Color(0xFF38D39F),
                    trackColor = Color(0x44FFFFFF),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(
                    onClick = { showAnimGuide = !showAnimGuide },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (showAnimGuide) Color(0x8838BDF8) else GlassSurface),
                ) {
                    Icon(Icons.Outlined.Animation, contentDescription = "Guida animata", tint = GlassContent)
                }
                IconButton(
                    onClick = { showLensesDialog = true },
                    enabled = !checking && !calibrating,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(GlassSurface),
                ) {
                    Icon(Icons.Outlined.Camera, contentDescription = "Lenti", tint = GlassContent)
                }
            }
        }

        // CYCLIC ANIMATED PHONE + FRUSTUM PiP (top-right, collapsible)
        if (showAnimGuide) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 68.dp, end = 12.dp)
                    .clickable { showAnimGuide = false },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AnimatedPhoneFrustumGuide(pose = pose)
                Text(
                    text = if (pose.tiltXDeg != 0f) "Vista laterale" else "Vista dall’alto",
                    color = Color(0xDDFFFFFF),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .clip(PillShape)
                        .background(GlassSurface)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }

        // BOTTOM GLASS CONTROLS
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val validCount = doneSteps.count { it }
            if (validCount >= 6 || calibrating) {
                Button(
                    onClick = {
                        if (calibrating) return@Button
                        val lens = selectedLens
                        val lid = lens?.id ?: "0"
                        val lrole = lens?.role?.label ?: "Main Wide"
                        val sessionFiles = doneSteps.indices.filter { doneSteps[it] }
                            .map { "calib_%02d.jpg".format(it + 1) }.toSet()
                        calibrating = true
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                CharucoCalibrator.calibrateDirectory(calibDir, lid, lrole, sessionFiles)
                            }
                            if (res.ok) {
                                OrbisCamPrefs.saveLensCalibrationJson(context, lid, res.json)
                            }
                            calibrating = false
                            calibResultDialog = res
                        }
                    },
                    enabled = !calibrating && !checking,
                    shape = PillShape,
                ) {
                    Text(if (calibrating) "Calibrazione OpenCV…" else "Calibra lente (OpenCV · $validCount scatti)")
                }
            }

            Text(
                text = lastCheckMsg ?: pose.hint,
                color = GlassContent,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .clip(PillShape)
                    .background(GlassSurface)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                IconButton(
                    onClick = {
                        lastCheckMsg = null
                        stepIndex = (stepIndex - 1 + CALIB_POSES.size) % CALIB_POSES.size
                    },
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(GlassSurface),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Precedente", tint = GlassContent)
                }

                // Big calibration shutter button
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .border(4.dp, Color.White, CircleShape)
                        .clickable(enabled = !checking && !calibrating && imageCapture != null) {
                            val ic = imageCapture ?: return@clickable
                            checking = true
                            val capturedLens = selectedLens
                            val capturedStep = stepIndex
                            val outFile = File(calibDir, "calib_%02d.jpg".format(capturedStep + 1))
                            val opts = ImageCapture.OutputFileOptions.Builder(outFile).build()
                            ic.takePicture(
                                opts,
                                ContextCompat.getMainExecutor(context),
                                object : ImageCapture.OnImageSavedCallback {
                                    override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                        scope.launch {
                                            val check = withContext(Dispatchers.IO) {
                                                CharucoCalibrator.detectInFile(outFile)
                                            }
                                            checking = false
                                            if (selectedLens != capturedLens) return@launch
                                            doneSteps[capturedStep] = check.ok
                                            lastCheckMsg = if (check.ok) "✓ ${check.message}" else "⚠ ${check.message}"
                                            val meta = JSONObject().apply {
                                                put("lens_id", selectedLens?.id ?: "0")
                                                put("lens_role", selectedLens?.role?.label ?: "Main")
                                                put("board", "charuco_10x7_25mm_4x4_50_19mm")
                                                put("shots_done", doneSteps.count { it })
                                                put("last_corners", check.cornersDetected)
                                            }
                                            runCatching { File(calibDir, "calib_meta.json").writeText(meta.toString(2)) }
                                            Toast.makeText(
                                                context,
                                                if (check.ok) "OK · ${check.message}" else "Ripeti: ${check.message}",
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                            if (check.ok && capturedStep < CALIB_POSES.size - 1) {
                                                stepIndex = capturedStep + 1
                                            }
                                        }
                                    }
                                    override fun onError(exc: ImageCaptureException) {
                                        checking = false
                                        Toast.makeText(context, "Errore: ${exc.message}", Toast.LENGTH_SHORT).show()
                                    }
                                },
                            )
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(if (doneSteps[stepIndex]) Color(0xFF38D39F) else Color.White),
                    )
                }

                IconButton(
                    onClick = {
                        lastCheckMsg = null
                        stepIndex = (stepIndex + 1) % CALIB_POSES.size
                    },
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(GlassSurface),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Successiva", tint = GlassContent)
                }
            }
        }
    }

    calibResultDialog?.let { res ->
        AlertDialog(
            onDismissRequest = { calibResultDialog = null },
            icon = { Icon(Icons.Outlined.CheckCircle, contentDescription = null) },
            title = { Text(if (res.ok) "Calibrazione salvata" else "Calibrazione non riuscita") },
            text = {
                Text(
                    text = res.message + if (res.ok) "\n\nIl profilo verrà allegato automaticamente al session_meta.json di ogni registrazione con questa lente." else "",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                TextButton(onClick = { calibResultDialog = null }) { Text("OK") }
            },
        )
    }

    if (showLensesDialog) {
        AlertDialog(
            onDismissRequest = { showLensesDialog = false },
            icon = { Icon(Icons.Outlined.Camera, contentDescription = null) },
            title = { Text("Scegli lente da calibrare") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Calibra una lente alla volta. Tieni ferma la tavola e varia angolo e distanza tra gli scatti. Per la seconda lente puoi ripartire da una posizione diversa.",
                        style = MaterialTheme.typography.bodySmall)
                    inventory.lenses.forEach { l ->
                        val cal = OrbisCamPrefs.hasLensCalibration(context, l.id)
                        val isSel = l.id == selectedLens?.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSel) Color(0x3338D39F) else Color.Transparent)
                                .clickable {
                                    selectedLens = l
                                    stepIndex = progressByLens[l.id]?.indexOf(false)?.coerceAtLeast(0) ?: 0
                                    lastCheckMsg = null
                                    showLensesDialog = false
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${if (isSel) "● " else "• "}ID ${l.id} (${l.facing}) ${l.role.label} · ${l.eq35mm?.let { "${it}mm" } ?: "?"} · ${if (cal) "CAL" else "standard"}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Ogni profilo è separato e viene allegato alle sessioni di fotogrammetria. Le foto 360° usano un ritaglio diverso e non richiedono questa calibrazione.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                }
            },
            confirmButton = {
                TextButton(onClick = { showLensesDialog = false }) { Text("Chiudi") }
            },
        )
    }
}
