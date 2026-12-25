package com.n30dyn4m1c.photosphere.orbiscam

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.n30dyn4m1c.photosphere.ui.theme.PillShape

private val CALIBRATION_STEPS = listOf(
    "Frontale · centro (distanza 40–60 cm)",
    "Frontale · vicino (riempi 60–70% del quadro)",
    "Frontale · angolo in alto a sinistra",
    "Frontale · angolo in alto a destra",
    "Frontale · angolo in basso a sinistra",
    "Frontale · angolo in basso a destra",
    "Inclinata +25° verso sinistra",
    "Inclinata +25° verso destra",
    "Inclinata +25° verso l'alto",
    "Inclinata +25° verso il basso",
    "Ruotata di 90° (verticale) · centro",
    "Diagonale 45° · distanza media",
)

@Composable
fun PhotogrammetryScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val inventory = remember { CameraLensInventory.scan(context) }
    val recorder = remember { PhotogrammetrySessionRecorder(context) }
    var stats by remember { mutableStateOf(RecorderStats()) }
    var selectedLens by remember { mutableStateOf(inventory.backLenses.firstOrNull() ?: inventory.lenses.firstOrNull()) }
    var disableEis by remember { mutableStateOf(true) }
    var useDualCam by remember { mutableStateOf(false) }
    var sessionLabel by remember { mutableStateOf("unical_pilot") }
    var markerNote by remember { mutableStateOf("") }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    DisposableEffect(recorder) {
        recorder.onStats = { stats = it }
        onDispose {
            if (recorder.currentStats().isRecording) {
                recorder.stopSession()
            }
        }
    }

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
                text = "Photogrammetry · Sensori & GPS",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Lente rilevata (${inventory.lenses.size} fotocamere)", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    inventory.backLenses.take(4).forEach { lens ->
                        FilterChip(
                            selected = selectedLens?.id == lens.id,
                            onClick = { selectedLens = lens },
                            label = { Text("${lens.role.label} #${lens.id}") },
                        )
                    }
                }
                selectedLens?.let { l ->
                    Text(
                        text = "${l.sensorSizeMm} · ${l.eq35mm?.let { "${it}mm eq" } ?: "focale n/a"} · OIS=${if (l.hasOis) "sì" else "no"} · EIS=${if (l.hasEis) "sì" else "no"} · ${l.hardwareLevel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Disattiva EIS (consigliato)", style = MaterialTheme.typography.bodyMedium)
                        Text("Mantiene stabili le intrinseche della lente.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = disableEis, onCheckedChange = { disableEis = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (inventory.supportsDualCam) "Dual-Cam simultanea (sperimentale)" else "Dual-Cam non supportata",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = if (inventory.supportsDualCam) "${inventory.concurrentPairs.size} combinazioni hardware trovate." else "Questo dispositivo non espone stream concorrenti.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = useDualCam && inventory.supportsDualCam,
                        onCheckedChange = { useDualCam = it },
                        enabled = inventory.supportsDualCam,
                    )
                }
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            val hasLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                            if (!hasLoc) {
                                permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                            }
                            recorder.startSession(
                                lensId = selectedLens?.id ?: "0",
                                lensRole = selectedLens?.role?.label ?: "Main Wide",
                                eisDisabledRequested = disableEis,
                                dualCamRequested = useDualCam,
                                label = sessionLabel,
                            )
                        } else {
                            recorder.stopSession()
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
                    Icon(
                        if (stats.isRecording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                        contentDescription = null,
                    )
                    Spacer(Modifier.padding(horizontal = 4.dp))
                    Text(
                        if (stats.isRecording) "STOP & SALVA (${stats.elapsedSec}s)" else "AVVIA LOG SENSORI + GPS",
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = "Accel: ${stats.accelSamples} · Gyro: ${stats.gyroSamples} · Mag: ${stats.magSamples} · Rot: ${stats.rotSamples} · GPS: ${stats.gpsSamples} · Note: ${stats.markersCount}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
                if (stats.sessionDir.isNotEmpty()) {
                    Text(
                        text = "Output: ${stats.sessionDir}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (stats.isRecording) {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Segna misura / nota rapida (timestampata)", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = markerNote,
                        onValueChange = { markerNote = it },
                        label = { Text("Es. Porta DeMaCS alta 2.40 m") },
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
                        Text("+ Aggiungi marker su clock sensori")
                    }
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
    val inventory = remember { CameraLensInventory.scan(context) }
    val checked = remember { mutableStateListOf<Boolean>().apply { repeat(CALIBRATION_STEPS.size) { add(false) } } }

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
                text = "Calibrazione & Lenti (${inventory.lenses.size})",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Fotocamere rilevate sul dispositivo", style = MaterialTheme.typography.titleSmall)
                inventory.lenses.forEach { l ->
                    Text(
                        text = "• ID ${l.id} (${l.facing}) — ${l.role.label} · ${l.eq35mm?.let { "${it}mm" } ?: "?"} · ${l.sensorSizeMm} · ${l.hardwareLevel}",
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

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Scacchiera una tantum (12 viste guidate)", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Riprendi la scacchiera 9×6 stampata al 100% una sola volta per lente, con fuoco bloccato ed EIS disattivo. Poi calibra su PC con pipeline/03_calibrate_camera.py.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CALIBRATION_STEPS.forEachIndexed { idx, label ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = checked[idx], onCheckedChange = { checked[idx] = it })
                        Text(label, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Controllo remoto ADB / LLM", style = MaterialTheme.typography.titleSmall)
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
