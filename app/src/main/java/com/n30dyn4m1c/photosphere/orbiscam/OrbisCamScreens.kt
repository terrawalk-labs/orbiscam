@file:OptIn(androidx.camera.camera2.interop.ExperimentalCamera2Interop::class)

package com.n30dyn4m1c.photosphere.orbiscam

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.camera2.CaptureRequest
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.Camera2CameraControl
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PanoramaPhotosphere
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.n30dyn4m1c.photosphere.result.PANO_TEXTURE_MAX_DIMENSION
import com.n30dyn4m1c.photosphere.result.PanoramaSphereView
import com.n30dyn4m1c.photosphere.stitching.sampleSizeFor
import com.n30dyn4m1c.photosphere.ui.theme.GlassContent
import com.n30dyn4m1c.photosphere.ui.theme.GlassSurface
import com.n30dyn4m1c.photosphere.ui.theme.PillShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

    val recentFiles = remember {
        val dirs = listOfNotNull(
            context.cacheDir,
            context.getExternalFilesDir(null),
        )
        dirs.flatMap { root ->
            root.walkTopDown()
                .maxDepth(3)
                .filter { it.isFile && (it.extension.lowercase() in setOf("jpg", "jpeg", "png")) && it.name.contains("sphere", ignoreCase = true) || it.name.contains("pano", ignoreCase = true) }
                .toList()
        }.distinctBy { it.absolutePath }
            .sortedByDescending { it.lastModified() }
            .take(20)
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
                        PANO_TEXTURE_MAX_DIMENSION,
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

    BackHandler { onBack() }
    Column(
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Indietro")
            }
            Text(
                text = "Visualizza Foto 360°",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }

        Button(
            onClick = { picker.launch("image/*") },
            shape = PillShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
        ) {
            Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text("Apri foto 360° dalla galleria", style = MaterialTheme.typography.titleSmall)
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
            Text("Unisci fotogrammi esistenti (Importa)")
        }

        if (loading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Recenti in OrbisCam (${recentFiles.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (recentFiles.isEmpty()) {
                    Text(
                        text = "Nessuna foto 360° salvata localmente ancora. Scatta la prima dalla Home oppure aprine una dalla galleria.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    recentFiles.forEach { file ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { loadUri(Uri.fromFile(file), file.name) }
                                .padding(vertical = 8.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.PanoramaPhotosphere, contentDescription = null, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "${file.length() / 1024} KB",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 2. Photogrammetry Video + Audio + Sensors + Field Checklist Screen
// ---------------------------------------------------------------------------

private val FIELD_CHECKLIST = listOf(
    "Scacchiera calibrata (una sola volta per lente)",
    "Marker AprilTag A4 fissati in piano e misurati",
    "Gimbal livellato · 2 s fermo a inizio e fine clip",
    "Inquadra i marker e dì a voce distanze/quote",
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
    val recorder = remember { PhotogrammetrySessionRecorder(context) }

    var stats by remember { mutableStateOf(RecorderStats()) }
    var selectedLens by remember { mutableStateOf(inventory.backLenses.firstOrNull() ?: inventory.lenses.firstOrNull()) }
    var disableEis by remember { mutableStateOf(OrbisCamPrefs.isDisableEis(context)) }
    var recordAudio by remember { mutableStateOf(OrbisCamPrefs.isRecordAudio(context)) }
    var sessionLabel by remember { mutableStateOf("unical_pilot") }
    var markerNote by remember { mutableStateOf("") }
    var showChecklist by remember { mutableStateOf(true) }
    val checked = remember { mutableStateListOf<Boolean>().apply { repeat(FIELD_CHECKLIST.size) { add(false) } } }

    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var cameraStatus by remember { mutableStateOf("") }

    val previewView = remember {
        PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    // Bind live CameraX Preview + VideoCapture whenever lens or EIS changes
    LaunchedEffect(selectedLens?.id, disableEis) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            runCatching {
                val provider = providerFuture.get()
                provider.unbindAll()

                val previewBuilder = Preview.Builder()
                if (disableEis) {
                    Camera2Interop.Extender(previewBuilder)
                        .setCaptureRequestOption(
                            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF,
                        )
                }
                val preview = previewBuilder.build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

                val qualitySelector = QualitySelector.fromOrderedList(
                    listOf(Quality.UHD, Quality.FHD, Quality.HD)
                )
                val vc = VideoCapture.withOutput(
                    Recorder.Builder().setQualitySelector(qualitySelector).build()
                )
                val selector = CameraSelector.Builder()
                    .requireLensFacing(CameraSelector.LENS_FACING_BACK)
                    .build()
                val cam = provider.bindToLifecycle(lifecycleOwner, selector, preview, vc)
                if (disableEis) {
                    runCatching {
                        Camera2CameraControl.from(cam.cameraControl).setCaptureRequestOptions(
                            CaptureRequestOptions.Builder()
                                .setCaptureRequestOption(
                                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF,
                                )
                                .build()
                        )
                    }
                }
                videoCapture = vc
                cameraStatus = "Camera pronta (${selectedLens?.role?.label ?: "Main"}) · EIS ${if (disableEis) "OFF" else "ON"}"
            }.onFailure {
                cameraStatus = "Preview video non disponibile: ${it.message}"
            }
        }, ContextCompat.getMainExecutor(context))
    }

    DisposableEffect(recorder) {
        recorder.onStats = { stats = it }
        onDispose {
            activeRecording?.stop()
            activeRecording = null
            if (recorder.currentStats().isRecording) {
                recorder.stopSession()
            }
        }
    }

    BackHandler {
        activeRecording?.stop()
        activeRecording = null
        if (recorder.currentStats().isRecording) recorder.stopSession()
        onBack()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                activeRecording?.stop()
                if (recorder.currentStats().isRecording) recorder.stopSession()
                onBack()
            }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Indietro")
            }
            Text(
                text = "Video + Sensori + GPS",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }

        // Live viewfinder
        Card(shape = RoundedCornerShape(16.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color.Black),
            ) {
                AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
                if (stats.isRecording) {
                    Text(
                        text = "● REC ${stats.elapsedSec}s",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .clip(PillShape)
                            .background(Color(0xFFD14343))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }

        if (cameraStatus.isNotEmpty()) {
            Text(
                text = cameraStatus,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Lens & recording switches
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    inventory.backLenses.take(4).forEach { lens ->
                        FilterChip(
                            selected = selectedLens?.id == lens.id,
                            onClick = { selectedLens = lens },
                            label = { Text(lens.role.label) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Disattiva EIS (geometria stabile)", style = MaterialTheme.typography.bodyMedium)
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
                    Text("Registra audio (note vocali)", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = recordAudio, onCheckedChange = {
                        recordAudio = it
                        OrbisCamPrefs.setRecordAudio(context, it)
                    })
                }
            }
        }

        // Collapsible field checklist
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Checklist sul campo", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = { showChecklist = !showChecklist }, modifier = Modifier.size(32.dp)) {
                        Icon(if (showChecklist) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null)
                    }
                }
                if (showChecklist) {
                    FIELD_CHECKLIST.forEachIndexed { idx, item ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = checked[idx], onCheckedChange = { checked[idx] = it })
                            Text(item, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        // Controls
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = sessionLabel,
                    onValueChange = { sessionLabel = it },
                    label = { Text("Nome sessione (es. demacs_pilot)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        if (!stats.isRecording) {
                            val missing = buildList {
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                                    add(Manifest.permission.ACCESS_FINE_LOCATION)
                                }
                                if (recordAudio && ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                                    add(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                            if (missing.isNotEmpty()) {
                                permLauncher.launch(missing.toTypedArray())
                            }
                            val dir = recorder.startSession(
                                lensId = selectedLens?.id ?: "0",
                                lensRole = selectedLens?.role?.label ?: "Main Wide",
                                eisDisabledRequested = disableEis,
                                dualCamRequested = false,
                                label = sessionLabel,
                            )
                            val vc = videoCapture
                            if (vc != null) {
                                val videoFile = File(dir, "video.mp4")
                                val opts = FileOutputOptions.Builder(videoFile).build()
                                val audioOk = recordAudio && ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                var pending = vc.output.prepareRecording(context, opts)
                                if (audioOk) pending = pending.withAudioEnabled()
                                activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { ev ->
                                    if (ev is VideoRecordEvent.Finalize && ev.hasError()) {
                                        Toast.makeText(context, "Errore video: ${ev.error}", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        } else {
                            activeRecording?.stop()
                            activeRecording = null
                            recorder.stopSession()
                            Toast.makeText(context, "Sessione salvata!", Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = PillShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (stats.isRecording) Color(0xFFD14343) else Color(0xFFC7513D),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                ) {
                    Icon(if (stats.isRecording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (stats.isRecording) "STOP & SALVA (${stats.elapsedSec}s)" else "AVVIA VIDEO + SENSORI + GPS",
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = "A:${stats.accelSamples} · G:${stats.gyroSamples} · M:${stats.magSamples} · R:${stats.rotSamples} · GPS:${stats.gpsSamples} · Note:${stats.markersCount}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
                if (stats.sessionDir.isNotEmpty()) {
                    Text(
                        text = stats.sessionDir,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (stats.isRecording) {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = markerNote,
                        onValueChange = { markerNote = it },
                        label = { Text("Nota / misura (es. Porta 2.40 m)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        onClick = {
                            recorder.addMarker(markerNote)
                            markerNote = ""
                        },
                        shape = PillShape,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("+ Segna timestamp su sensori")
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 3. Visual Checkerboard Calibration & Multi-Lens Inventory Screen
// ---------------------------------------------------------------------------

private data class CalibPose(
    val title: String,
    val offsetX: Float, // -1..1
    val offsetY: Float, // -1..1
    val scale: Float,   // 0.3..0.85
    val tiltXDeg: Float,
    val tiltYDeg: Float,
    val rollDeg: Float,
)

private val CALIB_POSES = listOf(
    CalibPose("Frontale · centro (40–60 cm)", 0f, 0f, 0.56f, 0f, 0f, 0f),
    CalibPose("Frontale · vicino (riempi il quadro)", 0f, 0f, 0.78f, 0f, 0f, 0f),
    CalibPose("Angolo in alto a sinistra", -0.34f, -0.26f, 0.44f, 0f, 0f, 0f),
    CalibPose("Angolo in alto a destra", 0.34f, -0.26f, 0.44f, 0f, 0f, 0f),
    CalibPose("Angolo in basso a sinistra", -0.34f, 0.26f, 0.44f, 0f, 0f, 0f),
    CalibPose("Angolo in basso a destra", 0.34f, 0.26f, 0.44f, 0f, 0f, 0f),
    CalibPose("Inclinata +25° a sinistra", -0.08f, 0f, 0.56f, 0f, 25f, 0f),
    CalibPose("Inclinata +25° a destra", 0.08f, 0f, 0.56f, 0f, -25f, 0f),
    CalibPose("Inclinata +25° verso l'alto", 0f, -0.08f, 0.56f, 25f, 0f, 0f),
    CalibPose("Inclinata +25° verso il basso", 0f, 0.08f, 0.56f, -25f, 0f, 0f),
    CalibPose("Ruotata 90° (verticale)", 0f, 0f, 0.50f, 0f, 0f, 90f),
    CalibPose("Diagonale 40° · distanza media", 0.05f, 0.04f, 0.50f, 14f, -14f, 38f),
)

@Composable
private fun CheckerboardPosePreview(
    pose: CalibPose,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0E1520)),
    ) {
        val w = size.width
        val h = size.height
        val cx = w * (0.5f + pose.offsetX * 0.45f)
        val cy = h * (0.5f + pose.offsetY * 0.45f)
        val boardW = w * pose.scale * 0.72f
        val boardH = boardW * 0.70f

        val radX = Math.toRadians(pose.tiltXDeg.toDouble())
        val radY = Math.toRadians(pose.tiltYDeg.toDouble())
        val radZ = Math.toRadians(pose.rollDeg.toDouble())
        val cosZ = cos(radZ).toFloat()
        val sinZ = sin(radZ).toFloat()

        // Project a normalized board point (-0.5..0.5, -0.5..0.5) with fake perspective
        fun proj(u: Float, v: Float): Offset {
            val lx = u * boardW
            val ly = v * boardH
            val rx = lx * cosZ - ly * sinZ
            val ry = lx * sinZ + ly * cosZ
            val z = (rx * sin(radY) - ry * sin(radX)).toFloat() * 0.42f
            val persp = 1f / (1f + z / (w * 0.85f))
            return Offset(cx + rx * persp, cy + ry * persp)
        }

        // Subtle camera crosshair guide
        drawLine(Color(0x33FFFFFF), Offset(w * 0.5f, 0f), Offset(w * 0.5f, h), strokeWidth = 1.5f)
        drawLine(Color(0x33FFFFFF), Offset(0f, h * 0.5f), Offset(w, h * 0.5f), strokeWidth = 1.5f)

        // White backing quad
        val bg = Path().apply {
            val p0 = proj(-0.56f, -0.58f)
            val p1 = proj(0.56f, -0.58f)
            val p2 = proj(0.56f, 0.58f)
            val p3 = proj(-0.56f, 0.58f)
            moveTo(p0.x, p0.y); lineTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); close()
        }
        drawPath(bg, color = Color(0xFFF1F5F9))
        drawPath(bg, color = Color(0xFF38D39F), style = Stroke(width = 3f))

        // 6x4 simplified squares representing the printed checkerboard
        val cols = 6
        val rows = 4
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if ((r + c) % 2 == 0) {
                    val u0 = -0.5f + c.toFloat() / cols
                    val u1 = -0.5f + (c + 1).toFloat() / cols
                    val v0 = -0.5f + r.toFloat() / rows
                    val v1 = -0.5f + (r + 1).toFloat() / rows
                    val cell = Path().apply {
                        val a = proj(u0, v0); val b = proj(u1, v0); val d = proj(u1, v1); val e = proj(u0, v1)
                        moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(d.x, d.y); lineTo(e.x, e.y); close()
                    }
                    drawPath(cell, color = Color(0xFF0B111A))
                }
            }
        }
    }
}

@Composable
fun CalibrationAndLensesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val inventory = remember { CameraLensInventory.scan(context) }
    var selectedLens by remember { mutableStateOf(inventory.backLenses.firstOrNull() ?: inventory.lenses.firstOrNull()) }
    var stepIndex by remember { mutableIntStateOf(0) }
    val doneSteps = remember { mutableStateListOf<Boolean>().apply { repeat(CALIB_POSES.size) { add(false) } } }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    var savedCount by remember { mutableIntStateOf(0) }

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
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val ic = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
                provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, ic)
                imageCapture = ic
            }
        }, ContextCompat.getMainExecutor(context))
    }

    BackHandler { onBack() }
    val pose = CALIB_POSES[stepIndex]

    Column(
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Indietro")
            }
            Text(
                text = "Calibrazione & Lenti",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }

        // Visual guided pose preview
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Vista ${stepIndex + 1} / ${CALIB_POSES.size}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${doneSteps.count { it }} scattate",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LinearProgressIndicator(
                    progress = { (doneSteps.count { it }).toFloat() / CALIB_POSES.size },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(pose.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                CheckerboardPosePreview(pose = pose)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    OutlinedButton(
                        onClick = { stepIndex = (stepIndex - 1 + CALIB_POSES.size) % CALIB_POSES.size },
                        shape = PillShape,
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Prec.")
                    }
                    OutlinedButton(
                        onClick = { stepIndex = (stepIndex + 1) % CALIB_POSES.size },
                        shape = PillShape,
                    ) {
                        Text("Succ.")
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Live preview + shutter
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black),
                ) {
                    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
                }
                Button(
                    onClick = {
                        val ic = imageCapture ?: return@Button
                        val outFile = File(calibDir, "calib_%02d.jpg".format(stepIndex + 1))
                        val opts = ImageCapture.OutputFileOptions.Builder(outFile).build()
                        ic.takePicture(
                            opts,
                            ContextCompat.getMainExecutor(context),
                            object : ImageCapture.OnImageSavedCallback {
                                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                    doneSteps[stepIndex] = true
                                    savedCount = doneSteps.count { it }
                                    Toast.makeText(context, "Salvata ${outFile.name}", Toast.LENGTH_SHORT).show()
                                    if (stepIndex < CALIB_POSES.size - 1) stepIndex++
                                }
                                override fun onError(exc: ImageCaptureException) {
                                    Toast.makeText(context, "Errore scatto: ${exc.message}", Toast.LENGTH_SHORT).show()
                                }
                            },
                        )
                    },
                    shape = PillShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                ) {
                    Icon(Icons.Outlined.AddAPhoto, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Scatta vista ${stepIndex + 1}/${CALIB_POSES.size}")
                }
                Text(
                    text = "Cartella: ${calibDir.absolutePath}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Detected hardware lens inventory
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("Lenti rilevate (${inventory.lenses.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                inventory.lenses.forEach { l ->
                    Text(
                        text = "• ID ${l.id} (${l.facing}) ${l.role.label} · ${l.eq35mm?.let { "${it}mm" } ?: "?"} · OIS=${if (l.hasOis) "sì" else "no"} · EIS=${if (l.hasEis) "sì" else "no"}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Text(
                    text = "Dual-Cam simultanea: ${if (inventory.supportsDualCam) "SÌ (${inventory.concurrentPairs.size} coppie)" else "NO"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Controllo remoto ADB / LLM", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = "adb shell am broadcast -a ${AdbControlReceiver.ACTION_CMD} --es cmd list_lenses\n" +
                        "adb shell am broadcast -a ${AdbControlReceiver.ACTION_CMD} --es cmd open_photogrammetry\n" +
                        "adb shell am broadcast -a ${AdbControlReceiver.ACTION_CMD} --es cmd open_calibration",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}
