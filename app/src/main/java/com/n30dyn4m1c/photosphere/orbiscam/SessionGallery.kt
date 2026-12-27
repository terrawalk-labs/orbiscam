package com.n30dyn4m1c.photosphere.orbiscam

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.Alignment
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

internal const val SESSION_KIND = "orbiscam.photogrammetry"

private data class Clip(val file: File, val lens: String)

private fun clips(root: File): List<Clip> = root.listFiles().orEmpty().mapNotNull { dir ->
    runCatching {
        val meta = JSONObject(File(dir, "session_meta.json").readText())
        val movie = File(dir, "video.mp4")
        val legacy = !meta.has("kind") && meta.optString("schema_version").startsWith("1.") &&
            meta.has("eis_disabled_requested") && File(dir, "accel.csv").isFile && File(dir, "gyro.csv").isFile
        if (meta.optString("app") == "OrbisCam" && movie.length() > 0 &&
            (legacy || meta.optString("kind") == SESSION_KIND && File(dir, "video_pts.csv").isFile)
        ) Clip(movie, meta.optString("lens_role")) else null
    }.getOrNull()
}.sortedByDescending { it.file.lastModified() }

@Composable
internal fun SessionGallery(back: () -> Unit) {
    val context = LocalContext.current
    var playing by remember { mutableStateOf<Clip?>(null) }
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val dir = playing?.file?.parentFile
        if (uri != null && dir != null) scope.launch {
            exporting = true
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    ZipOutputStream(checkNotNull(context.contentResolver.openOutputStream(uri)).buffered()).use { zip ->
                        zip.setLevel(0)
                        for (file in checkNotNull(dir.listFiles())) {
                            if (!file.isFile || file.extension !in listOf("mp4", "csv", "gpx", "json")) continue
                            zip.putNextEntry(ZipEntry(file.name))
                            file.inputStream().use { it.copyTo(zip, 65536) }
                            zip.closeEntry()
                        }
                    }
                }
            }
            exporting = false
            Toast.makeText(context, if (result.isSuccess) "Sessione esportata" else "Esportazione fallita", Toast.LENGTH_LONG).show()
        }
    }
    val sessions by produceState<List<Clip>?>(null) {
        value = withContext(Dispatchers.IO) {
            clips(File(context.getExternalFilesDir(null) ?: context.filesDir, "orbiscam_sessions"))
        }
    }
    fun close() {
        if (exporting) return
        if (playing == null) back() else playing = null
    }
    BackHandler { close() }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp)) {
        TextButton(onClick = ::close) { Text("‹  Indietro") }
        Text("Fotogrammetria", style = MaterialTheme.typography.headlineSmall)
        val current = playing
        if (current != null) {
            Player(current.file, Modifier.weight(1f).fillMaxWidth())
            Text("Lo ZIP include il video, eventuale audio, posizione, sensori e note.",
                style = MaterialTheme.typography.bodySmall)
            if (exporting) LinearProgressIndicator()
            else Button(onClick = { export.launch("OrbisCam_${current.file.parentFile!!.name}.zip") }) {
                Text("Esporta sessione ZIP")
            }
        } else if (sessions == null) CircularProgressIndicator()
        else if (sessions.isNullOrEmpty()) Text("Nessuna registrazione di fotogrammetria.")
        else LazyColumn {
            items(sessions.orEmpty()) { clip ->
                TextButton(onClick = { playing = clip }) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(android.text.format.DateFormat.format("dd/MM/yyyy · HH:mm:ss", clip.file.lastModified()).toString())
                        Text(clip.file.parentFile!!.name.replace(Regex("^\\d{8}_\\d{6}_([0-9]{3}_)?"), ""))
                        Text("${clip.lens} · ${clip.file.length() / 1048576} MB")
                    }
                }
            }
        }
    }
}

@Composable
private fun Player(file: File, modifier: Modifier) {
    var surface by remember { mutableStateOf<Surface?>(null) }
    var ready by remember { mutableStateOf<MediaPlayer?>(null) }
    var ratio by remember { mutableFloatStateOf(1f) }
    var failed by remember { mutableStateOf(false) }
    var position by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(false) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(surface) {
        val output = surface
        val player = MediaPlayer()
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) {
                ready?.pause()
                running = false
            }
        }
        lifecycle.addObserver(observer)
        if (output != null) runCatching {
            player.setSurface(output)
            player.setDataSource(file.absolutePath)
            player.setOnErrorListener { _, _, _ -> failed = true; ready = null; true }
            player.setOnPreparedListener {
                ratio = it.videoWidth.toFloat() / it.videoHeight.coerceAtLeast(1)
                ready = it
                if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                    it.start()
                    running = true
                }
            }
            player.setOnCompletionListener { running = false; position = it.duration }
            player.prepareAsync()
        }.onFailure { failed = true }
        onDispose {
            lifecycle.removeObserver(observer)
            ready = null
            player.release()
            output?.release()
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        AndroidView(factory = { ctx ->
            TextureView(ctx).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                        surface = Surface(texture)
                    }
                    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                        surface = null
                        return true
                    }
                    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit
                }
            }
        }, modifier = Modifier.aspectRatio(ratio.coerceAtLeast(.1f)))
        if (failed) Text("Impossibile riprodurre questo video.")
        else if (ready == null) CircularProgressIndicator()
    }
    ready?.let { player ->
        LaunchedEffect(player, running) {
            while (running && ready === player) {
                position = player.currentPosition
                delay(250)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = {
                if (running) player.pause() else player.start()
                running = !running
            }) { Text(if (running) "Pausa" else "Riproduci") }
            Slider(value = position.toFloat(), valueRange = 0f..player.duration.coerceAtLeast(1).toFloat(),
                onValueChange = { position = it.toInt(); player.seekTo(position) }, modifier = Modifier.weight(1f))
            Text("${position / 1000} / ${player.duration / 1000} s")
        }
    }
}
