package com.n30dyn4m1c.photosphere.result

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.n30dyn4m1c.photosphere.R
import com.n30dyn4m1c.photosphere.stitching.StitchStyle
import com.n30dyn4m1c.photosphere.stitching.sampleSizeFor
import com.n30dyn4m1c.photosphere.storage.MediaExporter
import com.n30dyn4m1c.photosphere.storage.SphereArchive
import com.n30dyn4m1c.photosphere.storage.SphereImageStore
import com.n30dyn4m1c.photosphere.storage.SphereImageStore.StitchedSphere
import com.n30dyn4m1c.photosphere.ui.theme.PhotoWell
import com.n30dyn4m1c.photosphere.util.Logging
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What has happened to the gallery export so far. */
private sealed interface ExportState {
    /** Not asked for yet. */
    data object Idle : ExportState

    /** Copying into the gallery. */
    data object Working : ExportState

    /** Published; [displayName] is the file name it landed under. */
    data class Done(val displayName: String) : ExportState
}

/** Captures are saved immediately. Imports and diagnostic renders stay opt-in. */
@Composable
fun PanoramaResultScreen(
    sphere: StitchedSphere,
    frameFiles: List<File>,
    onTakeAnother: () -> Unit,
    madeWith: StitchStyle = StitchStyle.Balanced,
    restitching: StitchStyle? = null,
    onRestitch: ((StitchStyle) -> Unit)? = null,
    restitchError: String? = null,
    onRestitchErrorShown: () -> Unit = {},
    // An optional extra action below the share row, for the debug extended
    // capture's 4K rerun. Null on every normal path, so the screen is exactly
    // what it always was unless a caller asks for it.
    onHighResRerun: (() -> Unit)? = null,
    highResRerunLabel: String = "",
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val autoSave = frameFiles.isNotEmpty() && !sphere.debugColors
    var exportState by remember(sphere.file) {
        mutableStateOf<ExportState>(if (autoSave) ExportState.Working else ExportState.Idle)
    }
    var writingZip by remember { mutableStateOf(false) }
    var showFullscreenSphere by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }

    suspend fun save() {
        MediaExporter.publishOnce(context, sphere.file, sphere.width, sphere.height)
            .onSuccess { exportState = ExportState.Done(it.displayName) }
            .onFailure {
                exportState = ExportState.Idle
                snackbarHostState.showSnackbar(context.getString(R.string.result_export_failed, it.message.orEmpty()))
            }
    }
    LaunchedEffect(sphere.file) {
        if (autoSave) withContext(NonCancellable) { save() }
    }
    val archive = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            writingZip = true
            scope.launch {
                val result = withContext(Dispatchers.IO + NonCancellable) {
                    runCatching {
                        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use {
                            SphereArchive.write(it, frameFiles)
                        }
                    }
                }
                writingZip = false
                snackbarHostState.showSnackbar(context.getString(
                    if (result.isSuccess) R.string.archive_saved else R.string.archive_failed
                ))
            }
        }
    }
    var isPreviewFailed by remember(sphere.file) { mutableStateOf(false) }
    var panoBitmap by remember(sphere.file) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(sphere.file) {
        val decoded = withContext(Dispatchers.IO) {
            decodePreview(sphere.file, PANO_TEXTURE_MAX_DIMENSION)
        }
        panoBitmap?.recycle()
        panoBitmap = decoded
        isPreviewFailed = decoded == null
        if (decoded == null) {
            Logging.w("Could not decode a preview of ${sphere.file.name}")
        }
    }

    // The bitmap is the screen's own scratch; hand it back when it goes.
    DisposableEffect(sphere.file) {
        onDispose {
            panoBitmap?.recycle()
        }
    }

    // Leaving discards the sphere, and the file is only in the cache — so if it
    // has not been exported, "back" is a delete. Both routes out ask first; see
    // [DiscardConfirmation].
    var isConfirmingDiscard by remember(sphere.file) { mutableStateOf(false) }
    val isSaved = exportState is ExportState.Done

    val isWorking = exportState == ExportState.Working || writingZip || restitching != null
    fun leave() {
        if (isWorking) {
            scope.launch {
                snackbarHostState.showSnackbar(
                    context.getString(R.string.result_export_in_progress)
                )
            }
            return
        }
        if (isSaved) onTakeAnother() else isConfirmingDiscard = true
    }

    // Back means "I'm done with this one" — the same thing the button does.
    // Without this, back would leave the activity with a sphere still cached.
    // A callable reference to a local function can retain a previous
    // composition's busy flags. Read the current state from a fresh lambda.
    BackHandler { leave() }

    LaunchedEffect(restitchError) {
        if (restitchError != null) {
            snackbarHostState.showSnackbar(restitchError)
            onRestitchErrorShown()
        }
    }

    if (isConfirmingDiscard) {
        DiscardConfirmation(
            onDismiss = { isConfirmingDiscard = false },
            onDiscard = {
                isConfirmingDiscard = false
                onTakeAnother()
            },
        )
    }
    val fullscreenBitmap = panoBitmap
    if (showFullscreenSphere && fullscreenBitmap != null) {
        Dialog(
            onDismissRequest = { showFullscreenSphere = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
            ) {
                PanoramaSphereView(
                    bitmap = fullscreenBitmap,
                    modifier = Modifier.fillMaxSize(),
                    contentDescription = stringResource(R.string.result_view_panorama_description),
                )
                TextButton(
                    onClick = { showFullscreenSphere = false },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp),
                ) {
                    Text(text = stringResource(R.string.result_close))
                }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { insets ->

        Column(
            modifier = Modifier.fillMaxSize().padding(insets).navigationBarsPadding()
                .verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("360°   ·   ${sphere.width} × ${sphere.height}", style = MaterialTheme.typography.titleMedium)
            if (sphere.debugColors) Text(stringResource(R.string.result_debug_colors))
            SpherePreview(panoBitmap, isPreviewFailed, Modifier.fillMaxWidth().aspectRatio(1.15f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (exportState == ExportState.Idle) {
                    Button(enabled = !isWorking, onClick = {
                        exportState = ExportState.Working
                        scope.launch { save() }
                    }) { Text(stringResource(R.string.result_export)) }
                } else if (exportState == ExportState.Working) Text(stringResource(R.string.result_exporting))
                TextButton(enabled = panoBitmap != null, onClick = { showFullscreenSphere = true }) {
                    Icon(Icons.Outlined.Fullscreen, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.result_fullscreen))
                }
            }
            if (isWorking) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(enabled = !isWorking, onClick = {
                    if (!context.shareSphere(sphere.file)) scope.launch {
                        snackbarHostState.showSnackbar(context.getString(R.string.result_share_failed))
                    }
                }) {
                    Icon(Icons.Outlined.Share, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.result_share))
                }
                Button(enabled = !isWorking, onClick = { leave() }) {
                    Icon(Icons.Outlined.AddAPhoto, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.result_take_another))
                }
            }
            if (frameFiles.isNotEmpty()) {
                OutlinedButton(enabled = !isWorking, onClick = {
                    archive.launch("OrbisCam_${sphere.file.nameWithoutExtension}.zip")
                }) {
                    Icon(Icons.Outlined.FolderZip, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.archive_frames, frameFiles.size))
                }
                Text(stringResource(R.string.archive_privacy), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            if (onRestitch != null || onHighResRerun != null) {
                TextButton(onClick = { more = !more }) {
                    Text(stringResource(if (more) R.string.result_close else R.string.archive_variants))
                }
                if (more && onRestitch != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (style in StitchStyle.entries) {
                            val label = when (style) {
                                StitchStyle.Balanced -> R.string.restitch_balanced
                                StitchStyle.Crisp -> R.string.restitch_crisp
                                StitchStyle.Careful -> R.string.restitch_careful
                            }
                            RestitchChip(
                                text = stringResource(label),
                                selected = madeWith == style,
                                enabled = !isWorking && madeWith != style,
                                onClick = { onRestitch(style) },
                            )
                        }
                    }
                }
                if (more && onHighResRerun != null) {
                    TextButton(onClick = onHighResRerun, enabled = !isWorking) { Text(highResRerunLabel) }
                }
            }
        }
    }
}

@Composable
private fun DiscardConfirmation(
    onDismiss: () -> Unit,
    onDiscard: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
            )
        },
        title = { Text(stringResource(R.string.result_discard_title)) },
        text = { Text(stringResource(R.string.result_discard_message)) },
        confirmButton = {
            TextButton(onClick = onDiscard) {
                Text(
                    text = stringResource(R.string.result_discard_confirm),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.result_discard_cancel))
            }
        },
    )
}

@Composable
private fun SpherePreview(
    panoBitmap: Bitmap?,
    isFailed: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            // Clipped as well as filled, so the image inside takes the rounded
            // corners rather than painting over them.
            .clip(MaterialTheme.shapes.medium)
            .background(PhotoWell)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                shape = MaterialTheme.shapes.medium,
            ),
        contentAlignment = Alignment.Center,
    ) {
        when {
            panoBitmap != null -> PanoramaSphereView(
                bitmap = panoBitmap,
                contentDescription = stringResource(R.string.result_view_panorama_description),
                modifier = Modifier.fillMaxSize(),
            )

            isFailed -> Text(
                text = stringResource(R.string.result_preview_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(24.dp),
            )

            else -> CircularProgressIndicator(color = Color.White)
        }
    }
}
/** One stitch style pill in the "Restitch as" row. */
@Composable
private fun RestitchChip(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        enabled = enabled,
        onClick = onClick,
        label = { Text(text = text) },
    )
}

/**
 * Hands the sphere to the system share sheet.
 *
 * The JPEG goes out as it is, GPano and all, so a receiving app that understands
 * 360 photos gets one. It travels as a [FileProvider] URI with a read grant
 * attached — the cache directory is private, and a `file://` URI would trip
 * `FileUriExposedException` on anything since API 24.
 *
 * Returns false if the device has nothing that can receive an image.
 */
private fun Context.shareSphere(file: File): Boolean {
    val uri = try {
        SphereImageStore.shareUri(this, file)
    } catch (e: IllegalArgumentException) {
        // Thrown when the file sits outside every path in file_paths.xml.
        Logging.e("No FileProvider path covers ${file.name}", e)
        return false
    }

    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/jpeg"
        putExtra(Intent.EXTRA_STREAM, uri)
        // Some targets read the grant off the ClipData rather than the extra.
        clipData = ClipData.newRawUri(null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    return try {
        startActivity(
            Intent.createChooser(send, getString(R.string.result_share))
                // Started from a Context that may not be an Activity.
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    } catch (e: ActivityNotFoundException) {
        Logging.w("Nothing on this device can receive an image", e)
        false
    }
}

private fun decodePreview(file: File, maxDimension: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val options = BitmapFactory.Options().apply {
        inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, maxDimension)
    }
    return BitmapFactory.decodeFile(file.path, options)
}
