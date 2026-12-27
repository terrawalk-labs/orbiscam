package com.n30dyn4m1c.photosphere.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred

internal class SeamReview(
    val regions: List<Pair<SphereTarget, Bitmap>>,
    val choice: CompletableDeferred<List<SphereTarget>> = CompletableDeferred(),
)

/** Use independent thumbnails: the stitch bitmap is recycled immediately on exit. */
internal fun seamPreview(photo: Bitmap, centerYaw: Float, target: SphereTarget): Bitmap {
    val cx = ((target.yawDegrees - centerYaw + 540f) % 360f) / 360f * photo.width
    val cy = (target.pitchDegrees / 180f + .5f) * photo.height
    val preview = Bitmap.createBitmap(480, 240, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(preview)
    val scale = preview.width * 360f / (photo.width * 48f)
    canvas.scale(scale, scale)
    val top = (cy - preview.height / (2 * scale)).coerceIn(0f, photo.height - preview.height / scale)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    for (wrap in -1..1) {
        canvas.drawBitmap(photo, preview.width / (2 * scale) - cx + wrap * photo.width, -top, paint)
    }
    return preview
}

@Composable
internal fun SeamReviewDialog(review: SeamReview) {
    val selected = remember(review) { mutableStateListOf<SphereTarget>().apply {
        addAll(review.regions.map { it.first })
    } }
    AlertDialog(
        onDismissRequest = { review.choice.complete(emptyList()) },
        title = { Text("Controlla le giunzioni") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Qui i bordi potrebbero non coincidere. Scegli dove aggiungere uno scatto. Gli originali restano disponibili.")
                review.regions.forEachIndexed { index, (target, preview) ->
                    val checked = target in selected
                    Row(
                        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) {
                            if (it) selected.add(target) else selected.remove(target)
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked, onCheckedChange = null)
                        Spacer(Modifier.width(10.dp))
                        Image(preview.asImageBitmap(), "Zona ${index + 1}", Modifier.weight(1f).aspectRatio(2f))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected.isNotEmpty(),
                onClick = { review.choice.complete(selected.toList()) },
            ) { Text("Guidami (${selected.size})") }
        },
        dismissButton = {
            TextButton(onClick = { review.choice.complete(emptyList()) }) { Text("Tieni la foto") }
        },
    )
}
