package com.n30dyn4m1c.photosphere.settings

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VideocamOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.n30dyn4m1c.photosphere.BuildConfig
import com.n30dyn4m1c.photosphere.R
import com.n30dyn4m1c.photosphere.camera.DebugTargetPlans
import com.n30dyn4m1c.photosphere.diagnostics.LagTracker
import com.n30dyn4m1c.photosphere.diagnostics.Report
import com.n30dyn4m1c.photosphere.orbiscam.OrbisCamPrefs
import com.n30dyn4m1c.photosphere.stitching.StitcherBackend
import com.n30dyn4m1c.photosphere.ui.theme.MaterialYou
import com.n30dyn4m1c.photosphere.ui.theme.PillShape
import com.n30dyn4m1c.photosphere.util.Logging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class SettingInfo(val title: String, val body: String)

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onLittlePlanetClick: () -> Unit,
    onGpanoClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var infoDialog by remember { mutableStateOf<SettingInfo?>(null) }
    var materialYou by remember { mutableStateOf(MaterialYou.isEnabled) }
    var stripExif by remember { mutableStateOf(OrbisCamPrefs.isStripPersonalExif(context)) }
    var disableEis by remember { mutableStateOf(OrbisCamPrefs.isDisableEis(context)) }
    var recordAudio by remember { mutableStateOf(OrbisCamPrefs.isRecordAudio(context)) }
    var showAdvanced by remember { mutableStateOf(OrbisCamPrefs.isShowDevOptions(context)) }

    var selectedPlan by remember { mutableStateOf(DebugTargetPlans.getSavedType(context)) }
    var crispPixel by remember { mutableStateOf(StitcherBackend.isCrispPixelPick(context)) }
    var useCppStitcher by remember {
        mutableStateOf(
            context.getSharedPreferences("debug_prefs", Context.MODE_PRIVATE)
                .getBoolean("use_cpp_stitcher", false)
        )
    }
    var busyReport by remember { mutableStateOf(false) }
    var pendingReport by remember { mutableStateOf<File?>(null) }
    var lagSummary by remember { mutableStateOf(LagTracker.summary()) }

    LaunchedEffect(materialYou) { lagSummary = LagTracker.summary() }

    val saveReport = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        val file = pendingReport
        pendingReport = null
        if (uri == null || file == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        file.inputStream().use { it.copyTo(out) }
                    } ?: error("no stream")
                }
                Toast.makeText(context, "Report salvato", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "Salvataggio fallito", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val saveLag = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val txt = "Frame timing\n${LagTracker.report()}\n"
                    context.contentResolver.openOutputStream(uri)?.use { it.write(txt.toByteArray()) }
                }
                Toast.makeText(context, "Log timing salvato", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun prepareReport(then: (File) -> Unit) {
        if (busyReport) return
        busyReport = true
        scope.launch {
            runCatching { Report.build(context, BuildConfig.VERSION_NAME) }
                .onSuccess(then)
                .onFailure { Logging.w("Report failed", it) }
            busyReport = false
        }
    }

    BackHandler { onBack() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Indietro")
            }
            Text(
                text = "Impostazioni",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = {
                OrbisCamPrefs.resetAllDefaults(context)
                materialYou = false
                stripExif = OrbisCamPrefs.DEFAULT_STRIP_EXIF
                disableEis = OrbisCamPrefs.DEFAULT_DISABLE_EIS
                recordAudio = OrbisCamPrefs.DEFAULT_RECORD_AUDIO
                showAdvanced = OrbisCamPrefs.DEFAULT_DEV_OPTIONS
                selectedPlan = DebugTargetPlans.Type.FULL_SPHERE
                crispPixel = false
                useCppStitcher = false
                Toast.makeText(context, "Predefiniti ripristinati", Toast.LENGTH_SHORT).show()
            }) {
                Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Reset")
            }
        }

        // Core toggles (no subtitles — clean icon + label + info button + switch)
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                if (MaterialYou.isSupported) {
                    SettingToggleRow(
                        icon = Icons.Outlined.Palette,
                        label = "Material You",
                        checked = materialYou,
                        onCheckedChange = {
                            materialYou = it
                            MaterialYou.setEnabled(context, it)
                        },
                        onInfo = {
                            infoDialog = SettingInfo(
                                "Material You",
                                "Usa i colori dello sfondo Android per pulsanti e accenti.\n\n• OFF (consigliato): tema scuro neutro che non altera la percezione della foto.\n• ON: adatta automaticamente la palette al wallpaper."
                            )
                        },
                    )
                    HorizontalDivider()
                }
                SettingToggleRow(
                    icon = Icons.Outlined.Security,
                    label = "Rimuovi metadati personali",
                    checked = stripExif,
                    onCheckedChange = {
                        stripExif = it
                        OrbisCamPrefs.setStripPersonalExif(context, it)
                    },
                    onInfo = {
                        infoDialog = SettingInfo(
                            "Rimozione metadati personali (EXIF)",
                            "Elimina automaticamente modello telefono, seriali, nome autore e commenti dalle copie esportate per Google Maps.\n\n• ON (consigliato): conserva solo tag GPano 360° e coordinate GPS.\n• OFF: mantiene anche i tag hardware del dispositivo."
                        )
                    },
                )
                HorizontalDivider()
                SettingToggleRow(
                    icon = Icons.Outlined.VideocamOff,
                    label = "Disattiva EIS nei video 3D",
                    checked = disableEis,
                    onCheckedChange = {
                        disableEis = it
                        OrbisCamPrefs.setDisableEis(context, it)
                    },
                    onInfo = {
                        infoDialog = SettingInfo(
                            "Disattiva stabilizzazione digitale (EIS)",
                            "Per la fotogrammetria (COLMAP/OpenMVS) la stabilizzazione elettronica deforma il quadro e cambia la focale effettiva ad ogni fotogramma.\n\n• ON (consigliato col gimbal): geometria stabile e ricostruzione metrica precisa.\n• OFF: video più fluido a mano libera ma meno preciso per il 3D."
                        )
                    },
                )
                HorizontalDivider()
                SettingToggleRow(
                    icon = Icons.Outlined.GraphicEq,
                    label = "Audio / note vocali",
                    checked = recordAudio,
                    onCheckedChange = {
                        recordAudio = it
                        OrbisCamPrefs.setRecordAudio(context, it)
                    },
                    onInfo = {
                        infoDialog = SettingInfo(
                            "Registrazione audio nei video 3D",
                            "Salva la traccia audio insieme al video così puoi dettare a voce misure reali (es. altezza porta, distanza tra marker AprilTag).\n\n• ON (consigliato): puoi trascrivere le misure in locale sul PC.\n• OFF: registra solo video e sensori IMU/GPS."
                        )
                    },
                )
            }
        }

        // Panorama tools
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Strumenti 360°", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                SettingActionRow(
                    icon = Icons.Outlined.Public,
                    label = "Converti in Little Planet",
                    onClick = onLittlePlanetClick,
                    onInfo = {
                        infoDialog = SettingInfo(
                            "Little Planet",
                            "Trasforma una foto equirettangolare 360° in una proiezione stereografica a piccolo pianeta."
                        )
                    },
                )
                SettingActionRow(
                    icon = Icons.Outlined.Layers,
                    label = "Modifica metadati GPano 360°",
                    onClick = onGpanoClick,
                    onInfo = {
                        infoDialog = SettingInfo(
                            "Metadati GPano 360°",
                            "Aggiunge o corregge i tag XMP GPano richiesti da Google Maps e dai viewer sferici senza ricomprimere l'immagine."
                        )
                    },
                )
            }
        }

        // Collapsible advanced / debug section (hidden by default for clean UX)
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Opzioni avanzate / debug",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = {
                        showAdvanced = !showAdvanced
                        OrbisCamPrefs.setShowDevOptions(context, showAdvanced)
                    }) {
                        Icon(
                            if (showAdvanced) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = "Espandi",
                        )
                    }
                }

                if (showAdvanced) {
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Frame timing", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { saveLag.launch("lag-log.txt") }) { Text("Salva log") }
                    }
                    Text(
                        text = lagSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.Layers, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Schema cattura 360°", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            infoDialog = SettingInfo(
                                "Schema cattura 360°",
                                "Seleziona quali anelli/pallini mostrare durante la cattura guidata.\n\n• Full Sphere (predefinito): sfera completa per Google Maps.\n• Horizon Ring: solo giro orizzontale (veloce ma senza cielo/pavimento).\n• Altri profili: test avanzati."
                            )
                        }) { Icon(Icons.Outlined.Info, contentDescription = "Info", modifier = Modifier.size(20.dp)) }
                    }
                    DebugTargetPlans.Type.entries.forEach { type ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(type.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            RadioButton(
                                selected = selectedPlan == type,
                                onClick = {
                                    selectedPlan = type
                                    DebugTargetPlans.setSavedType(context, type)
                                },
                            )
                        }
                    }

                    HorizontalDivider()
                    SettingToggleRow(
                        icon = Icons.Outlined.Memory,
                        label = "Stitcher C++ OpenCV",
                        checked = useCppStitcher,
                        onCheckedChange = {
                            useCppStitcher = it
                            context.getSharedPreferences("debug_prefs", Context.MODE_PRIVATE)
                                .edit().putBoolean("use_cpp_stitcher", it).apply()
                        },
                        onInfo = {
                            infoDialog = SettingInfo(
                                "Stitcher C++ OpenCV",
                                "• OFF (predefinito): usa lo stitcher Kotlin + OpenCV Java, affidabile su tutti i telefoni.\n• ON: prova la pipeline nativa C++ (richiede libreria nativa compilata)."
                            )
                        },
                    )
                    SettingToggleRow(
                        icon = Icons.Outlined.BugReport,
                        label = "Crisp Pixel Pick",
                        checked = crispPixel,
                        onCheckedChange = {
                            crispPixel = it
                            StitcherBackend.setCrispPixelPick(context, it)
                        },
                        onInfo = {
                            infoDialog = SettingInfo(
                                "Crisp Pixel Pick",
                                "Modalità di debug: assegna ogni pixel a un solo fotogramma senza blending.\n\n• OFF (predefinito): fusione morbida multibanda per risultati naturali.\n• ON: utile solo per diagnosticare disallineamenti tra scatti."
                            )
                        },
                    )

                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                prepareReport { f ->
                                    pendingReport = f
                                    saveReport.launch(f.name)
                                }
                            },
                            enabled = !busyReport,
                            shape = PillShape,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Salva log")
                        }
                        OutlinedButton(
                            onClick = {
                                prepareReport { f ->
                                    runCatching { Report.share(context, f) }
                                }
                            },
                            enabled = !busyReport,
                            shape = PillShape,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Condividi")
                        }
                    }
                }
            }
        }

        // Full-width explicit Reset Defaults button
        OutlinedButton(
            onClick = {
                OrbisCamPrefs.resetAllDefaults(context)
                materialYou = false
                stripExif = OrbisCamPrefs.DEFAULT_STRIP_EXIF
                disableEis = OrbisCamPrefs.DEFAULT_DISABLE_EIS
                recordAudio = OrbisCamPrefs.DEFAULT_RECORD_AUDIO
                showAdvanced = OrbisCamPrefs.DEFAULT_DEV_OPTIONS
                selectedPlan = DebugTargetPlans.Type.FULL_SPHERE
                crispPixel = false
                useCppStitcher = false
                Toast.makeText(context, "Tutti i predefiniti ripristinati", Toast.LENGTH_SHORT).show()
            },
            shape = PillShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Ripristina predefiniti")
        }

        Spacer(Modifier.height(12.dp))
    }

    infoDialog?.let { info ->
        AlertDialog(
            onDismissRequest = { infoDialog = null },
            icon = { Icon(Icons.Outlined.Info, contentDescription = null) },
            title = { Text(info.title) },
            text = { Text(info.body) },
            confirmButton = {
                TextButton(onClick = { infoDialog = null }) {
                    Text("Ho capito")
                }
            },
        )
    }
}

@Composable
private fun SettingToggleRow(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onInfo: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        IconButton(onClick = onInfo, modifier = Modifier.size(36.dp)) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = "Info $label",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(4.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    onInfo: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Button(
            onClick = onClick,
            shape = PillShape,
            modifier = Modifier
                .weight(1f)
                .height(44.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
        IconButton(onClick = onInfo) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = "Info $label",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
