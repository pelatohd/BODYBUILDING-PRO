package it.bodybuildingpro

import androidx.activity.compose.rememberLauncherForActivityResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.view.WindowManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import android.content.ContentValues
import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// BODYBUILDING PRO 2.3 — Smart Nutrition, modifica e cancellazione dei pasti; archivio, allenamento e diario offline.
// Workout data are migrated on-device from previous versions; no personal sample data are embedded.
private val Black = Color(0xFF0D0F10)
private val Panel = Color(0xFF191C1F)
private val PanelLight = Color(0xFF22262A)
private val Line = Color(0xFF34383B)
private val Gold = Color(0xFFE2B954)
private val GoldDark = Color(0xFFBD9133)
private val Muted = Color(0xFFA9ADB2)
private val White = Color(0xFFF7F6F3)
private val Red = Color(0xFFFF9B92)
private val Shape = RoundedCornerShape(18.dp)

private val muscleGroups = listOf("Tutti", "Petto", "Schiena", "Spalle", "Gambe", "Bicipiti", "Tricipiti", "Braccia", "Addominali", "Altro")
private const val DEFAULT_ROUTINE = "Panca piana|Petto|🏋️|4|8-10;Croci manubri|Petto|💪|3|12;Lat machine|Schiena|🦾|4|10;Rematore|Schiena|🏋️|3|10;Squat|Gambe|🦵|4|8-10;Leg press|Gambe|🦵|3|12;Shoulder press|Spalle|🏋️|3|10;Curl bilanciere|Bicipiti|💪|3|10;Push down|Tricipiti|💪|3|12;Crunch|Addominali|🔥|3|15"

data class Exercise(val name: String, val muscle: String, val icon: String, val sets: Int = 3, val reps: String = "10-12")
data class LogEntry(val exercise: String, val kg: String, val reps: String, val date: String, val group: String = "")

private fun decodeExercises(raw: String): List<Exercise> =
    raw.split(";").filter { it.isNotBlank() }.mapNotNull {
        val p = it.split("|")
        if (p.size >= 5) Exercise(p[0], p[1], p[2], p[3].toIntOrNull() ?: 3, p[4])
        else null
    }

private fun encodeExercises(items: List<Exercise>): String =
    items.joinToString(";") { "${it.name}|${it.muscle}|${it.icon}|${it.sets}|${it.reps}" }

private fun decodeLogs(raw: String): List<LogEntry> = raw.lineSequence()
    .filter { it.isNotBlank() }
    .map { line ->
        val p = line.split("|")
        if (p.size >= 4) LogEntry(p[0], p[1], p[2], p[3])
        else LogEntry(line, "", "", "")
    }.toList()

class MainActivity : ComponentActivity() {
    private var timerOpenRequest by mutableIntStateOf(0)
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        // The countdown also works if notification permission is denied.
        RestTimerService.start(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // HTML5 video must be drawn in a hardware-accelerated Activity window.
        window.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        if (intent.getBooleanExtra(RestTimerService.EXTRA_OPEN_TIMER, false)) {
            timerOpenRequest++
        }
        setContent {
            val running = RestTimerState.snapshot.running
            DisposableEffect(running) {
                if (running) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }
            BodybuildingPro(timerOpenRequest, ::startWithNotificationPermission)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(RestTimerService.EXTRA_OPEN_TIMER, false)) {
            timerOpenRequest++
        }
    }

    private fun startWithNotificationPermission() {
        val preferences = getSharedPreferences("bbpro", Context.MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !preferences.getBoolean("timer_notification_requested", false)) {
            preferences.edit().putBoolean("timer_notification_requested", true).apply()
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            RestTimerService.start(this)
        }
    }
}

@Composable
fun BodybuildingPro(timerOpenRequest: Int = 0, onStartTimer: () -> Unit = {}) {
    val ctx = LocalContext.current
    val store = remember(ctx) { WorkoutStore(ctx.applicationContext) }
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(if (timerOpenRequest > 0) 4 else 0) }
    LaunchedEffect(timerOpenRequest) { if (timerOpenRequest > 0) tab = 4 }
    LaunchedEffect(store) { store.checkpoint() }
    var selectedMuscle by remember { mutableStateOf("Tutti") }
    var showAnalytics by remember { mutableStateOf(false) }
    var lastAutoRestAt by remember { mutableLongStateOf(-10000L) }
    var preview by remember { mutableStateOf<ImportPreview?>(null) }
    var restoreRequested by remember { mutableStateOf<WorkoutData?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                try {
                    preview = withContext(Dispatchers.IO) { readWorkoutFile(ctx, uri) }
                } catch (e: Exception) {
                    message = "Importazione non riuscita. Controlla che il file sia un JSON valido di Gym Tracker o BODYBUILDING PRO. Nessun dato esistente è stato modificato."
                } finally { busy = false }
            }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val snapshot = store.exportText()
            busy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val stream = ctx.contentResolver.openOutputStream(uri, "wt") ?: error("File non accessibile")
                        stream.use { it.write(snapshot.toByteArray(Charsets.UTF_8)); it.flush() }
                    }
                    message = "Backup JSON salvato. Conservalo anche fuori dal telefono (per esempio sul computer o nel tuo cloud)."
                } catch (_: Exception) { message = "Salvataggio non riuscito. Prova a scegliere un’altra cartella." }
                finally { busy = false }
            }
        }
    }

    val state = store.data
    val activePlan = store.active
    val catalog = remember(state.catalog) { state.catalog.map { it.basic() } }
    val exercises = remember(activePlan.exercises) { activePlan.exercises.map { it.basic() } }
    val allExercises = remember(state.plans, state.catalog) {
        (state.plans.flatMap { it.exercises } + state.catalog).uniqueNames().map { it.basic() }
    }
    val history = state.history
    val timerSnapshot = RestTimerState.snapshot
    val restSeconds = timerSnapshot.durationSeconds
    val remaining = timerSnapshot.remainingSeconds
    val timerRunning = timerSnapshot.running
    val timerPaused = timerSnapshot.paused

    fun setDuration(seconds: Int) = RestTimerService.reset(ctx, seconds)
    fun toggleTimer() {
        if (timerRunning) RestTimerService.pause(ctx) else onStartTimer()
    }
    fun beginRest(seconds: Int) {
        if (RestTimerState.snapshot.running) { tab = 4; return }
        RestTimerService.reset(ctx, seconds)
        onStartTimer()
    }
    fun beginAutoRest(seconds: Int) {
        // Never interrupt a current countdown or overwrite a paused recovery.
        val snapshot = RestTimerState.snapshot
        val now = SystemClock.elapsedRealtime()
        if (snapshot.running || snapshot.paused || now - lastAutoRestAt < 1500L) return
        lastAutoRestAt = now
        RestTimerService.reset(ctx, seconds)
        onStartTimer()
    }
    fun clearPersonalData() {
        try {
            store.clearAll()
            runCatching {
                smartCameraDir(ctx).listFiles()?.forEach { if (it.isFile) it.delete() }
                java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(SMART_KEY_ALIAS) }
            }
            RestTimerService.reset(ctx, 90)
            runCatching {
                android.webkit.CookieManager.getInstance().removeAllCookies(null)
                android.webkit.CookieManager.getInstance().flush()
                android.webkit.WebStorage.getInstance().deleteAllData()
                android.webkit.WebView(ctx).apply { clearCache(true); clearHistory(); destroy() }
            }
            selectedMuscle = "Tutti"
            tab = 1
            message = "Dati personali eliminati. L’app è pronta per un nuovo allenamento."
        } catch (_: Exception) { message = "Impossibile completare il ripristino. Verifica lo spazio disponibile." }
    }
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Gold, onPrimary = Black, primaryContainer = Gold.copy(alpha = 0.15f),
        onPrimaryContainer = Gold, secondary = GoldDark, background = Black, onBackground = White,
        surface = Panel, onSurface = White, surfaceVariant = PanelLight,
        onSurfaceVariant = Muted, outline = Line, error = Red
    )) {
        Scaffold(containerColor = Black, topBar = { BrandHeader() },
            bottomBar = { MainNavigation(tab, { tab = it; if (it == 3) showAnalytics = false }, timerRunning) }) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                when (tab) {
                    0 -> HomeScreen(activePlan.name, activePlan.day, history, timerRunning, remaining, { tab = it; if (it == 3) showAnalytics = false },
                        state.workoutClock, store.bootCount)
                    1 -> WorkoutPlansScreen(store, timerSnapshot,
                        onBrowse = { tab = 2 },
                        onPdf = { exportPdf(ctx, activePlan.name, exercises) },
                        onImport = { importLauncher.launch(arrayOf("*/*")) },
                        onBackup = { exportLauncher.launch("BODYBUILDING_PRO_backup_" + SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.ITALY).format(Date()) + ".json") },
                        onStartRest = { beginRest(it) },
                        onAutoRest = { beginAutoRest(it) },
                        onViewCalendar = { showAnalytics = true; tab = 3 },
                        onOpenTimer = { tab = 4 },
                        onErase = { clearPersonalData() })
                    2 -> ExerciseScreen(catalog, exercises, selectedMuscle, { selectedMuscle = it }) { ex ->
                        if (store.addExercise(ex)) {
                            selectedMuscle = ex.muscle
                            Toast.makeText(ctx, "Esercizio aggiunto alla scheda", Toast.LENGTH_SHORT).show()
                        } else Toast.makeText(ctx, "Esercizio già presente nella scheda", Toast.LENGTH_SHORT).show()
                    }
                    3 -> if (showAnalytics) {
                        androidx.activity.compose.BackHandler { showAnalytics = false }
                        TrainingAnalyticsScreen(allExercises, history, state.completedWorkouts) { showAnalytics = false }
                    } else ProgressScreen(allExercises, history, { showAnalytics = true }) { ex, kg, reps ->
                        store.log(ex, kg, reps)
                        Toast.makeText(ctx, "Risultato salvato", Toast.LENGTH_SHORT).show()
                    }
                    4 -> TimerScreen(restSeconds, remaining, timerRunning, timerPaused,
                        { setDuration(it) }, { toggleTimer() }, { setDuration(restSeconds) })
                    5 -> NutritionScreen(store) { tab = 0 }
                }
            }
        }
        if (busy) AlertDialog(onDismissRequest = {}, title = { Text("Attendi…") },
            text = { Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 3.dp)
                Spacer(Modifier.width(12.dp)); Text("Elaborazione del file")
            } }, confirmButton = {})
        val loaded = preview
        if (loaded != null) {
            val count = loaded.plans.sumOf { it.exercises.size }
            val sets = loaded.plans.sumOf { p -> p.exercises.sumOf { it.sets.size } }
            val done = loaded.plans.sumOf { p -> p.exercises.sumOf { e -> e.sets.count { it.done } } }
            val vids = loaded.plans.sumOf { p -> p.exercises.count { it.video.isNotBlank() } }
            AlertDialog(onDismissRequest = { preview = null }, title = { Text(if (loaded.backup != null) "Backup BODYBUILDING PRO" else "Importa allenamenti") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text("${loaded.plans.size} schede · $count esercizi")
                        Text("$sets serie ($done completate) · $vids video")
                        Text("${loaded.history.size} risultati storici")
                        Text("Verranno conservati carichi, ripetizioni e stato delle serie.", color = Muted, fontSize = 13.sp)
                        if (loaded.nutrition.foods.isNotEmpty() || loaded.nutrition.diary.isNotEmpty() || loaded.nutrition.plans.isNotEmpty()) {
                            Text("${loaded.nutrition.foods.size} alimenti · ${loaded.nutrition.diary.size} porzioni nel diario · ${loaded.nutrition.plans.size} piani alimentari", color = Gold, fontSize = 12.sp)
                            if (loaded.backup == null) Text("Il piano Gym Tracker viene importato come testo di riferimento, senza attribuire quantità o valori nutrizionali non disponibili.", color = Muted, fontSize = 12.sp)
                        }
                        if (loaded.nutritionImportWarning) Text("I dati alimentari della vecchia app non sono leggibili; le schede possono comunque essere importate.", color = Muted, fontSize = 12.sp)
                        if (loaded.backup != null) {
                            Text("${loaded.backup.completedWorkouts.size} sessioni cronometrate nel backup", color = Gold, fontSize = 13.sp)
                            Text("Ripristina backup sostituisce i dati attuali. Aggiungi schede li mantiene, crea copie e unisce le sessioni salvate.", color = Muted, fontSize = 13.sp)
                            GoldButton("Ripristina backup", Icons.Default.Refresh, { restoreRequested = loaded.backup; preview = null }, Modifier.fillMaxWidth())
                        }
                    }
                }, confirmButton = { TextButton(onClick = {
                    try {
                        store.import(loaded); preview = null; tab = 1
                        message = "Schede importate con carichi, serie e storico. I dati precedenti sono stati mantenuti."
                    } catch (_: Exception) {
                        preview = null
                        message = "Importazione non completata: verifica lo spazio e il numero di schede salvate."
                    }
                }) { Text("Aggiungi schede") } },
                dismissButton = { TextButton(onClick = { preview = null }) { Text("Annulla") } })
        }
        val backup = restoreRequested
        if (backup != null) AlertDialog(onDismissRequest = { restoreRequested = null }, title = { Text("Sostituire i dati attuali?") },
            text = { Text("Il backup sostituirà schede, archivi, serie, storico, sessioni, diario alimentare, piani e impostazioni attualmente salvati. Il cronometro eventualmente incluso sarà ripristinato in pausa. Se vuoi conservarli, annulla ed esporta prima un backup.") },
            confirmButton = { TextButton(onClick = {
                restoreRequested = null
                try {
                    store.restore(backup); tab = 1; selectedMuscle = "Tutti"
                    message = "Backup ripristinato correttamente."
                } catch (_: Exception) { message = "Ripristino non riuscito." }
            }) { Text("Conferma ripristino", color = Gold) } },
            dismissButton = { TextButton(onClick = { restoreRequested = null }) { Text("Annulla") } })
        message?.let { text ->
            AlertDialog(onDismissRequest = { message = null }, title = { Text("BODYBUILDING PRO") },
                text = { Text(text) }, confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } })
        }
    }
}

@Composable
private fun BrandHeader() {
    Column(Modifier.fillMaxWidth().background(Black).statusBarsPadding().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(listOf(Gold, GoldDark))),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.FitnessCenter, null, tint = Black, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(11.dp))
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text("BODYBUILDING", color = White, fontSize = 13.sp,
                    fontWeight = FontWeight.Black, letterSpacing = 1.sp, maxLines = 1)
                Spacer(Modifier.width(5.dp))
                Text("PRO", color = Gold, fontSize = 13.sp,
                    fontWeight = FontWeight.Black, letterSpacing = 1.sp)
            }
        }
        Separator()
    }
}

@Composable
private fun MainNavigation(selected: Int, onSelect: (Int) -> Unit, timerRunning: Boolean) {
    val labels = listOf("Home", "Scheda", "Esercizi", "Progressi", "Timer", "Cibo")
    val icons = listOf(Icons.Default.Home, Icons.Default.List, Icons.Default.FitnessCenter, Icons.Default.ShowChart, Icons.Default.Timer, Icons.Default.RestaurantMenu)
    Column {
        Separator()
        NavigationBar(containerColor = Black, contentColor = White, tonalElevation = 0.dp, windowInsets = WindowInsets.navigationBars.union(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            labels.forEachIndexed { index, label ->
                NavigationBarItem(
                    selected = selected == index,
                    onClick = { onSelect(index) },
                    icon = {
                        Box {
                            Icon(icons[index], contentDescription = null, modifier = Modifier.size(24.dp))
                            if (index == 4 && timerRunning) {
                                Box(Modifier.align(Alignment.TopEnd).size(8.dp).background(Gold, CircleShape))
                            }
                        }
                    },
                    label = { Text(label, fontSize = 10.sp, maxLines = 1, softWrap = false) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Gold, selectedTextColor = Gold,
                        indicatorColor = Gold.copy(alpha = 0.13f),
                        unselectedIconColor = Muted, unselectedTextColor = Muted
                    )
                )
            }
        }
    }
}

@Composable
private fun Separator() {
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(Line))
}

@Composable
private fun PageHeading(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = White, fontSize = 29.sp, fontWeight = FontWeight.Black, lineHeight = 33.sp)
        Text(subtitle, color = Muted, fontSize = 14.sp, lineHeight = 19.sp)
    }
}

@Composable
private fun SectionHeading(title: String, detail: String? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = White, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
        if (detail != null) Text(detail, color = Gold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ProCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(modifier = modifier, shape = Shape, color = Panel, border = BorderStroke(1.dp, Line)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun GoldButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick, modifier = modifier.heightIn(min = 52.dp), enabled = enabled,
        shape = RoundedCornerShape(13.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Black,
            disabledContainerColor = Line, disabledContentColor = Muted),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Icon(icon, null, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun IconTile(icon: ImageVector, modifier: Modifier = Modifier) {
    Box(modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Gold.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Gold, modifier = Modifier.size(23.dp))
    }
}

@Composable
private fun HomeScreen(
    routineName: String,
    routineDay: String,
    history: List<LogEntry>,
    timerRunning: Boolean,
    remaining: Int,
    navigate: (Int) -> Unit,
    workoutClock: WorkoutClock?,
    bootCount: Int
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            // One prominent, direct entry into the already selected plan.
            Surface(onClick = { navigate(1) }, modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp), color = Panel, border = BorderStroke(1.dp, Gold.copy(alpha = .45f))) {
                Column(Modifier.background(Brush.linearGradient(listOf(Color(0xFF332A19), Color(0xFF1D1D1A), Panel))).padding(17.dp),
                    verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(Icons.Default.FitnessCenter)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("SCHEDA ATTIVA", color = Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            Text(routineName.ifBlank { "La tua scheda" }, color = White, fontSize = 21.sp,
                                fontWeight = FontWeight.Bold, lineHeight = 25.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                            if (routineDay.isNotBlank()) Text(routineDay, color = Muted, fontSize = 13.sp)
                        }
                    }
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Gold).padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("Apri scheda attiva", color = Black, fontWeight = FontWeight.Black, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Icon(Icons.Default.ArrowForward, null, tint = Black, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        if (workoutClock != null) item {
            val elapsed = workoutElapsed(workoutClock, bootCount)
            Surface(onClick = { navigate(1) }, modifier = Modifier.fillMaxWidth(),
                shape = Shape, color = Panel, border = BorderStroke(1.dp, Gold.copy(alpha = .5f))) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Default.Timer)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (workoutClock.running) "Allenamento in corso" else "Allenamento in pausa",
                            color = White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(workoutClock.planName, color = Muted, fontSize = 11.sp, maxLines = 2)
                    }
                    Text(workoutTime(elapsed), color = Gold, fontWeight = FontWeight.Black, fontSize = 19.sp)
                }
            }
        }
        item { SectionHeading("Accesso rapido") }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickAction("Archivio", "Trova esercizi", Icons.Default.FitnessCenter, { navigate(2) }, Modifier.weight(1f))
                QuickAction("Progressi", "Visualizza andamento", Icons.Default.ShowChart, { navigate(3) }, Modifier.weight(1f))
            }
        }
        item {
            Surface(onClick = { navigate(4) }, modifier = Modifier.fillMaxWidth(), shape = Shape, color = Panel,
                border = BorderStroke(1.dp, if (timerRunning) Gold.copy(alpha = .65f) else Line)) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Default.Timer)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(if (timerRunning) "Recupero in corso" else "Timer", color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(if (timerRunning) formatTime(remaining) else "Recupero serie", color = if (timerRunning) Gold else Muted,
                            fontSize = if (timerRunning) 23.sp else 13.sp, fontWeight = if (timerRunning) FontWeight.Black else FontWeight.Normal)
                    }
                    Icon(Icons.Default.ChevronRight, "Apri timer", tint = if (timerRunning) Gold else Muted)
                }
            }
        }
        item {
            Surface(onClick = { navigate(5) }, modifier = Modifier.fillMaxWidth(), shape = Shape, color = Panel,
                border = BorderStroke(1.dp, Gold.copy(alpha = .45f))) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Default.RestaurantMenu)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Alimentazione", color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("Diario, alimenti e piani", color = Muted, fontSize = 12.sp)
                    }
                    Icon(Icons.Default.ChevronRight, null, tint = Gold)
                }
            }
        }
        if (history.isNotEmpty()) {
            item { SectionHeading("Ultimo risultato") }
            item { LogCard(history.last()) }
        }
    }
}

@Composable
private fun QuickAction(title: String, subtitle: String, icon: ImageVector, click: () -> Unit, modifier: Modifier) {
    Surface(
        onClick = click, modifier = modifier.heightIn(min = 132.dp), shape = Shape, color = Panel,
        border = BorderStroke(1.dp, Line)
    ) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                IconTile(icon)
                Spacer(Modifier.weight(1f))
                Icon(Icons.Default.ChevronRight, null, tint = Muted, modifier = Modifier.size(18.dp))
            }
            Column {
                Text(title, color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(PanelLight).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(value, color = Gold, fontWeight = FontWeight.Black, fontSize = 24.sp)
        Text(label, color = Muted, fontSize = 12.sp)
    }
}

// Tiles in the bundled 4 x 3 exercise illustration atlas. Unknown custom
// exercises use a generic anatomical thumbnail, not an invented exercise pose.
private var cachedAtlas: androidx.compose.ui.graphics.ImageBitmap? = null
private var cachedRow: androidx.compose.ui.graphics.ImageBitmap? = null
private val exerciseTiles = mapOf(
    "panca piana" to 0, "croci manubri" to 1, "lat machine" to 2,
    "rematore" to 3, "squat" to 4, "leg press" to 5,
    "shoulder press" to 6, "curl bilanciere" to 7, "push down" to 8,
    "crunch" to 9, "alzate laterali" to 10
)

@Composable
private fun ExerciseThumbnail(exercise: Exercise, modifier: Modifier = Modifier.size(60.dp)) {
    val context = LocalContext.current
    val foundTile = exerciseTiles[exercise.name.trim().lowercase(Locale.ITALY)]
    if (foundTile == null) {
        val catalogTile = catalogCandidates.firstOrNull {
            normalizedName(it.name) == normalizedName(exercise.name) && it.group == exercise.muscle
        }?.tile
        MusclePicture(catalogTile ?: inferMuscle(exercise.name, exercise.muscle).tile, modifier)
        return
    }
    val index = foundTile
    val atlas = remember(context) {
        val id = context.resources.getIdentifier("exercise_atlas", "drawable", context.packageName)
        cachedAtlas ?: (if (id == 0) null else BitmapFactory.decodeResource(context.resources, id)?.asImageBitmap()).also {
            cachedAtlas = it
        }
    }
    val row = remember(context, index) {
        if (index != 3) null else {
            val id = context.resources.getIdentifier("exercise_row", "drawable", context.packageName)
            cachedRow ?: (if (id == 0) null else BitmapFactory.decodeResource(context.resources, id)?.asImageBitmap()).also {
                cachedRow = it
            }
        }
    }
    Box(modifier.clip(RoundedCornerShape(11.dp)).background(PanelLight),
        contentAlignment = Alignment.Center) {
        if (row != null) {
            Image(bitmap = row, contentDescription = null, modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit)
        } else if (atlas != null) {
            val tileWidth = atlas.width / 4
            val tileHeight = atlas.height / 3
            val painter = remember(atlas, index) {
                BitmapPainter(atlas,
                    srcOffset = IntOffset(index % 4 * tileWidth, index / 4 * tileHeight),
                    srcSize = IntSize(tileWidth, tileHeight))
            }
            Image(painter, contentDescription = null, modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit)
        } else {
            Icon(Icons.Default.FitnessCenter, null, tint = Gold, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
private fun ExerciseRow(
    ex: Exercise,
    number: Int? = null,
    inRoutine: Boolean = false,
    onAdd: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    var showIllustration by remember(ex.name) { mutableStateOf(false) }
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp), color = Panel,
        border = BorderStroke(1.dp, Line)) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clickable { showIllustration = true }) { ExerciseThumbnail(ex) }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(ex.name, color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(ex.muscle, color = Muted, fontSize = 12.sp)
                if (number != null) {
                    Text("${ex.sets} serie  ·  ${ex.reps} rip.", color = Gold, fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold)
                }
            }
            when {
                onDelete != null -> IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, "Rimuovi ${ex.name}", tint = Muted)
                }
                inRoutine -> Icon(Icons.Default.Check, "Già nella scheda", tint = Gold,
                    modifier = Modifier.padding(12.dp).size(21.dp))
                onAdd != null -> IconButton(onClick = onAdd) {
                    Icon(Icons.Default.Add, "Aggiungi ${ex.name} alla scheda", tint = Gold)
                }
            }
        }
    }
    if (showIllustration) {
        AlertDialog(
            onDismissRequest = { showIllustration = false },
            title = { Text(ex.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ExerciseThumbnail(ex, Modifier.fillMaxWidth().aspectRatio(1f))
                    Text(ex.muscle, color = Gold, fontWeight = FontWeight.Bold)
                    Text(if (exerciseTiles.containsKey(ex.name.trim().lowercase(Locale.ITALY)))
                        "Illustrazione indicativa del movimento."
                        else "Illustrazione indicativa del gruppo muscolare principale.",
                        color = Muted, fontSize = 12.sp)
                }
            },
            confirmButton = { TextButton(onClick = { showIllustration = false }) { Text("Chiudi") } }
        )
    }
}

@Composable
private fun ExerciseScreen(exercises: List<Exercise>, routine: List<Exercise>, selectedMuscle: String, onMuscleChange: (String) -> Unit, onAdd: (Exercise) -> Unit) {
    var search by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    val filtered = exercises.filter {
        (selectedMuscle == "Tutti" || it.muscle == selectedMuscle) &&
            (it.name.contains(search.trim(), ignoreCase = true) || it.muscle.contains(search.trim(), ignoreCase = true))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { PageHeading("Archivio esercizi", "Trova gli esercizi per gruppo muscolare.") }
        item {
            OutlinedTextField(
                search, { search = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Cerca esercizio") },
                leadingIcon = { Icon(Icons.Default.Search, null, tint = Gold) },
                trailingIcon = {
                    if (search.isNotEmpty()) IconButton(onClick = { search = "" }) { Icon(Icons.Default.Close, "Azzera ricerca") }
                }, shape = RoundedCornerShape(13.dp)
            )
        }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                muscleGroups.forEach { muscle ->
                    val count = if (muscle == "Tutti") exercises.size else exercises.count { it.muscle == muscle }
                    ProChip("$muscle ($count)", selectedMuscle == muscle) { onMuscleChange(muscle) }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("${filtered.size} esercizi", color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { showAdd = true }) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                    Text("Nuovo")
                }
            }
        }
        if (filtered.isEmpty()) item { EmptyCard(Icons.Default.Search, "Nessun risultato", "Prova un altro gruppo o modifica la ricerca.") }
        items(filtered) { exercise ->
            val inRoutine = routine.any { it.name.equals(exercise.name, ignoreCase = true) }
            ExerciseRow(exercise, inRoutine = inRoutine, onAdd = { onAdd(exercise) })
        }
    }
    if (showAdd) AddExerciseDialog(selectedMuscle, { showAdd = false }) {
        onAdd(it)
        search = ""
        showAdd = false
    }
}

@Composable
private fun ProChip(label: String, selected: Boolean, click: () -> Unit) {
    FilterChip(
        selected = selected, onClick = click, label = { Text(label, fontSize = 13.sp) },
        shape = RoundedCornerShape(12.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Panel, labelColor = Muted, selectedContainerColor = Gold, selectedLabelColor = Black
        )
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddExerciseDialog(initialMuscle: String, dismiss: () -> Unit, add: (Exercise) -> Unit) {
    var name by remember { mutableStateOf("") }
    var muscle by remember { mutableStateOf(if (initialMuscle in muscleGroups.drop(1)) initialMuscle else "Petto") }
    var expanded by remember { mutableStateOf(false) }
    val validName = name.isNotBlank() && name.none { it == '|' || it == ';' || it == '\n' || it == '\r' }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Nuovo esercizio") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nome esercizio") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                    OutlinedTextField(
                        muscle, {}, readOnly = true, label = { Text("Gruppo muscolare") },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) }
                    )
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        muscleGroups.drop(1).forEach { group ->
                            DropdownMenuItem(text = { Text(group) }, onClick = { muscle = group; expanded = false })
                        }
                    }
                }
                Text("Verrà inserito anche nella scheda attiva (3 serie da 10–12 ripetizioni).", color = Muted, fontSize = 13.sp)
            }
        },
        confirmButton = { TextButton(onClick = { add(Exercise(name.trim(), muscle, "🏋️")) }, enabled = validName) { Text("Aggiungi") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Annulla") } }
    )
}

// --- Progress: one selected exercise, measured weights, no global log list ---
private data class DailyWeight(val day: java.time.LocalDate, val kg: Double)

private fun progressWeight(raw: String): Double? {
    // A single recorded numeric weight, optionally suffixed with "kg".
    // Entries such as "—", "10+12" or "20/30" are deliberately not guessed.
    val value = raw.trim().replace(Regex("""\s*kg\s*$""", RegexOption.IGNORE_CASE), "")
        .replace(',', '.').trim().toDoubleOrNull()
    return value?.takeIf { it.isFinite() && it >= 0.0 }
}

private fun progressDay(raw: String): java.time.LocalDate? {
    val value = raw.trim()
    return runCatching { java.time.Instant.parse(value).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }.getOrNull()
        ?: runCatching { java.time.OffsetDateTime.parse(value).atZoneSameInstant(java.time.ZoneId.systemDefault()).toLocalDate() }.getOrNull()
        ?: runCatching { java.time.LocalDate.parse(value) }.getOrNull()
        ?: runCatching {
            java.time.LocalDate.parse(value.substringBefore(' '),
                java.time.format.DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ITALY))
        }.getOrNull()
}

private fun dailyWeightPoints(entries: List<LogEntry>): List<DailyWeight> =
    entries.mapNotNull { entry ->
        val kg = progressWeight(entry.kg) ?: return@mapNotNull null
        val day = progressDay(entry.date) ?: return@mapNotNull null
        DailyWeight(day, kg)
    }.groupBy { it.day }.map { (day, sameDay) -> DailyWeight(day, sameDay.maxOf { it.kg }) }
        .sortedBy { it.day }

private fun weightLabel(kg: Double): String {
    if (kg >= 10000.0) return String.format(Locale.ITALY, "%.1e", kg)
    return java.text.NumberFormat.getNumberInstance(Locale.ITALY).apply {
        maximumFractionDigits = 2
        minimumFractionDigits = 0
        isGroupingUsed = false
    }.format(kg)
}

private fun progressAxisMax(peak: Double): Double {
    if (peak <= 0.0) return 4.0
    val target = peak / 4.0
    if (target == 0.0) return 1.0
    val scale = Math.pow(10.0, Math.floor(Math.log10(target)))
    if (scale <= 0.0 || !scale.isFinite()) return peak.coerceAtLeast(1.0)
    val multiplier = listOf(1.0, 2.0, 2.5, 5.0, 10.0).firstOrNull { it * scale >= target } ?: 10.0
    val top = 4.0 * multiplier * scale
    return if (top.isFinite() && top >= peak) top else peak
}

@Composable
private fun DailyWeightChart(points: List<DailyWeight>) {
    val peak = points.maxOfOrNull { it.kg } ?: 0.0
    val axisMax = progressAxisMax(peak)
    val format = remember(points) {
        val spansYears = points.firstOrNull()?.day?.year != points.lastOrNull()?.day?.year
        java.time.format.DateTimeFormatter.ofPattern(if (spansYears) "dd/MM/yy" else "dd/MM", Locale.ITALY)
    }
    val description = if (points.isEmpty()) {
        "Nessun carico da visualizzare"
    } else if (points.size == 1) {
        "Un giorno registrato, massimo ${weightLabel(peak)} kg"
    } else {
        "${points.size} giorni registrati, massimo iniziale ${weightLabel(points.first().kg)} kg, ultimo ${weightLabel(points.last().kg)} kg"
    }
    Canvas(
        Modifier.fillMaxWidth().height(220.dp)
            .semantics { contentDescription = description }
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(169, 173, 178)
            textSize = 11.sp.toPx()
            typeface = android.graphics.Typeface.DEFAULT
        }
        val labelValues = (0..4).map { weightLabel(axisMax * (it / 4.0)) }
        val marginLeft = (labelValues.maxOfOrNull { paint.measureText(it) } ?: 0f) + 11.dp.toPx()
        val marginRight = 9.dp.toPx()
        val plotTop = 12.dp.toPx()
        val plotBottom = (size.height - 30.dp.toPx()).coerceAtLeast(plotTop + 1f)
        val plotLeft = marginLeft.coerceAtMost(size.width * .45f)
        val plotRight = (size.width - marginRight).coerceAtLeast(plotLeft + 1f)
        val plotHeight = plotBottom - plotTop
        val plotWidth = plotRight - plotLeft
        val gridColor = Line
        val native = drawContext.canvas.nativeCanvas
        paint.textAlign = Paint.Align.RIGHT
        for (i in 0..4) {
            val y = plotBottom - plotHeight * i / 4f
            drawLine(gridColor, androidx.compose.ui.geometry.Offset(plotLeft, y),
                androidx.compose.ui.geometry.Offset(plotRight, y), strokeWidth = 1.dp.toPx())
            native.drawText(labelValues[i], plotLeft - 6.dp.toPx(), y - (paint.ascent() + paint.descent()) / 2f, paint)
        }
        if (points.isEmpty()) return@Canvas
        val firstDay = points.first().day.toEpochDay()
        val lastDay = points.last().day.toEpochDay()
        val daySpan = (lastDay - firstDay).toDouble()
        fun x(p: DailyWeight): Float = if (daySpan <= 0.0) plotLeft + plotWidth / 2f
            else plotLeft + plotWidth * ((p.day.toEpochDay() - firstDay) / daySpan).toFloat()
        fun y(p: DailyWeight): Float = plotBottom - ((p.kg / axisMax).coerceIn(0.0, 1.0)).toFloat() * plotHeight
        val mapped = points.map { androidx.compose.ui.geometry.Offset(x(it), y(it)) }
        if (mapped.size > 1) {
            val fill = androidx.compose.ui.graphics.Path().apply {
                moveTo(mapped.first().x, plotBottom)
                mapped.forEach { lineTo(it.x, it.y) }
                lineTo(mapped.last().x, plotBottom)
                close()
            }
            drawPath(fill, brush = Brush.verticalGradient(
                colors = listOf(Gold.copy(alpha = .23f), Gold.copy(alpha = .015f)),
                startY = plotTop, endY = plotBottom
            ))
            val line = androidx.compose.ui.graphics.Path().apply {
                moveTo(mapped.first().x, mapped.first().y)
                mapped.drop(1).forEach { lineTo(it.x, it.y) }
            }
            drawPath(line, color = Gold, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
        }
        // For long histories avoid cluttering the chart with overlapping dots.
        val dotRadius = if (mapped.size <= 50) 3.5.dp.toPx() else 2.dp.toPx()
        mapped.forEachIndexed { i, point ->
            if (mapped.size <= 100 || i == 0 || i == mapped.lastIndex) {
                drawCircle(Panel, radius = dotRadius + 1.5.dp.toPx(), center = point)
                drawCircle(Gold, radius = dotRadius, center = point)
            }
        }
        paint.textSize = 11.sp.toPx()
        val labelY = plotBottom + 20.dp.toPx()
        if (points.size == 1) {
            paint.textAlign = Paint.Align.CENTER
            native.drawText(points.first().day.format(format), mapped.first().x, labelY, paint)
        } else {
            paint.textAlign = Paint.Align.LEFT
            native.drawText(points.first().day.format(format), plotLeft, labelY, paint)
            paint.textAlign = Paint.Align.RIGHT
            native.drawText(points.last().day.format(format), plotRight, labelY, paint)
            if (points.size > 2 && plotWidth > 185.dp.toPx()) {
                val middle = points[points.size / 2]
                val mx = x(middle)
                val label = middle.day.format(format)
                val halfWidth = paint.measureText(label) / 2
                val firstWidth = paint.measureText(points.first().day.format(format))
                val lastWidth = paint.measureText(points.last().day.format(format))
                if (mx - halfWidth > plotLeft + firstWidth + 8.dp.toPx() &&
                    mx + halfWidth < plotRight - lastWidth - 8.dp.toPx()) {
                    paint.textAlign = Paint.Align.CENTER
                    native.drawText(label, mx, labelY, paint)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProgressScreen(exercises: List<Exercise>, history: List<LogEntry>, onAnalytics: () -> Unit, save: (String, String, String) -> Unit) {
    // Include any exercise with historical entries, even if it has been
    // removed from a workout or is no longer present in the exercise archive.
    val names = remember(exercises, history) {
        (exercises.map { it.name } + history.map { it.exercise })
            .filter { it.isNotBlank() }.distinctBy(::normalizedName)
            .sortedBy(::normalizedName)
    }
    var selectedName by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }
    val chosen = names.firstOrNull { normalizedName(it) == normalizedName(selectedName) }
        ?: history.asReversed().firstNotNullOfOrNull { entry ->
            names.firstOrNull { normalizedName(it) == normalizedName(entry.exercise) }
        } ?: names.firstOrNull().orEmpty()
    val entries = remember(history, chosen) { history.filter { normalizedName(it.exercise) == normalizedName(chosen) } }
    val points = remember(entries) { dailyWeightPoints(entries) }
    val best = points.maxOfOrNull { it.kg }
    val skipped = entries.count { progressWeight(it.kg) == null || progressDay(it.date) == null }

    LazyColumn(modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { PageHeading("Progressi", "Seleziona un esercizio per seguirne l’andamento.") }
        item {
            Surface(onClick = onAnalytics, modifier = Modifier.fillMaxWidth(), shape = Shape,
                color = Panel, border = BorderStroke(1.dp, Gold.copy(alpha = .5f))) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Default.DateRange)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Calendario e volume", color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("Allenamenti, durata e gruppi muscolari", color = Muted, fontSize = 12.sp)
                    }
                    Icon(Icons.Default.ChevronRight, null, tint = Gold)
                }
            }
        }
        item {
            ProCard(Modifier.fillMaxWidth()) {
                SectionHeading("Esercizio")
                if (names.isEmpty()) Text("Aggiungi un esercizio alla scheda per iniziare.", color = Muted)
                else {
                    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                        OutlinedTextField(chosen, {}, readOnly = true,
                            modifier = Modifier.menuAnchor().fillMaxWidth(),
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                            shape = RoundedCornerShape(12.dp), maxLines = 3)
                        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            names.forEach { name ->
                                DropdownMenuItem(text = { Text(name) }, onClick = { selectedName = name; expanded = false })
                            }
                        }
                    }
                }
            }
        }
        if (chosen.isNotBlank()) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Metric("Record", best?.let { "${weightLabel(it)} kg" } ?: "—", Modifier.weight(1f))
                    Metric("Ultimo giorno", points.lastOrNull()?.let { "${weightLabel(it.kg)} kg" } ?: "—", Modifier.weight(1f))
                }
            }
            item {
                ProCard(Modifier.fillMaxWidth()) {
                    SectionHeading("Andamento del carico")
                    Text("Massimo giornaliero (kg)", color = Muted, fontSize = 12.sp)
                    if (points.isEmpty()) {
                        EmptyCard(Icons.Default.ShowChart, "Nessun carico rappresentabile",
                            "Registra un peso numerico per visualizzare il grafico.")
                    } else {
                        DailyWeightChart(points)
                        Text("${points.size} ${if (points.size == 1) "giorno registrato" else "giorni registrati"} · ${entries.size} risultati di questo esercizio",
                            color = Muted, fontSize = 12.sp)
                        if (points.size == 1) Text("Il grafico mostrerà l’andamento appena registri altre giornate.", color = Muted, fontSize = 12.sp)
                    }
                    if (skipped > 0) Text("$skipped risultati senza peso numerico singolo o data valida: non rappresentati nel grafico.", color = Muted, fontSize = 11.sp)
                }
            }
            item {
                OutlinedButton(onClick = { selectedName = chosen; manual = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp)); Text("Registra risultato manuale")
                }
            }
        }
        // Raw results are kept in the workout history and JSON backup, but
        // the progress page intentionally contains no global log list.
    }
    if (manual) {
        var kg by remember { mutableStateOf("") }
        var reps by remember { mutableStateOf("10") }
        val weight = progressWeight(kg)
        val valid = weight != null && (reps.trim().toIntOrNull() ?: 0) > 0
        AlertDialog(onDismissRequest = { manual = false }, title = { Text("Registra risultato") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(chosen, color = Gold, fontWeight = FontWeight.Bold)
                    OutlinedTextField(kg, { kg = it.take(30) }, label = { Text("Carico (kg)") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(reps, { reps = it.take(8) }, label = { Text("Ripetizioni") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
            }, confirmButton = { TextButton(enabled = valid, onClick = {
                // The store already appends the kg suffix; save only a number.
                save(chosen, kg.trim().replace(Regex("""\s*kg\s*$""", RegexOption.IGNORE_CASE), "").trim(), reps.trim()); manual = false
            }) { Text("Salva") } }, dismissButton = { TextButton(onClick = { manual = false }) { Text("Annulla") } })
    }
}

@Composable
private fun LogCard(entry: LogEntry) {
    ProCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Default.ShowChart)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(entry.exercise, color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                if (entry.date.isNotBlank()) Text(displayLogDate(entry.date), color = Muted, fontSize = 12.sp)
            }
        }
        if (entry.kg.isNotBlank()) {
            Separator()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(entry.kg, color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Black)
                Text(entry.reps.replace("reps", "rip."), color = White, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun EmptyCard(icon: ImageVector, title: String, subtitle: String) {
    ProCard(Modifier.fillMaxWidth()) {
        IconTile(icon)
        Text(title, color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = Muted, fontSize = 13.sp)
    }
}

private fun formatTime(seconds: Int): String = String.format(Locale.ITALY, "%02d:%02d", seconds / 60, seconds % 60)

@Composable
private fun TimerScreen(
    restSeconds: Int, remaining: Int, running: Boolean, paused: Boolean,
    selectDuration: (Int) -> Unit, toggle: () -> Unit, reset: () -> Unit
) {
    val state = when {
        running -> "RECUPERO IN CORSO"
        paused -> "IN PAUSA"
        remaining == 0 -> "RECUPERO TERMINATO"
        else -> "PRONTO"
    }
    val fraction = if (restSeconds > 0) (remaining.toFloat() / restSeconds).coerceIn(0f, 1f) else 0f
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { PageHeading("Timer recupero", "Continua anche quando passi a un’altra app.") }
        item {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Panel).border(1.dp, Line, RoundedCornerShape(22.dp)).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(232.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
                            val stroke = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                            drawArc(color = Line, startAngle = -90f, sweepAngle = 360f, useCenter = false, style = stroke)
                            if (fraction > 0f) drawArc(color = Gold, startAngle = -90f, sweepAngle = 360f * fraction, useCenter = false, style = stroke)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Timer, null, tint = Gold, modifier = Modifier.size(25.dp))
                            Text(formatTime(remaining), color = if (running && remaining <= 3) Red else White, fontSize = 49.sp, fontWeight = FontWeight.Black, lineHeight = 54.sp)
                            Text(state, color = if (running) Gold else Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
                        }
                    }
                }
                GoldButton(
                    if (running) "Pausa" else if (paused) "Riprendi" else "Avvia recupero",
                    if (running) Icons.Default.Pause else Icons.Default.PlayArrow,
                    toggle, Modifier.fillMaxWidth()
                )
                OutlinedButton(onClick = reset, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(13.dp), border = BorderStroke(1.dp, Line)) {
                    Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Reimposta", color = White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        item {
            ProCard(Modifier.fillMaxWidth()) {
                SectionHeading("Durata recupero")
                Text("Tre segnali brevi negli ultimi 3 secondi e uno lungo alla fine. Lo schermo resta acceso mentre usi l’app.", color = Muted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    (listOf(30, 60, 75, 90, 105, 120, 150, 180) + restSeconds).distinct().sorted().forEach { seconds ->
                        ProChip(formatTime(seconds), restSeconds == seconds) { selectDuration(seconds) }
                    }
                }
            }
        }
    }
}
fun exportPdf(ctx:Context,title:String,exercises:List<Exercise>) {
    val doc=PdfDocument(); val page=doc.startPage(PdfDocument.PageInfo.Builder(595,842,1).create())
    val p=Paint().apply { color=android.graphics.Color.BLACK; textSize=22f; isFakeBoldText=true }
    page.canvas.drawText("BODYBUILDING PRO",40f,55f,p)
    p.textSize=16f; page.canvas.drawText(title,40f,90f,p)
    p.textSize=12f; p.isFakeBoldText=false
    var y=130f
    page.canvas.drawText("ESERCIZIO                         GRUPPO             SERIE       RIPETIZIONI",40f,y,p); y+=28f
    exercises.forEach { e -> if(y>790f) return@forEach; page.canvas.drawText("${e.name.take(28).padEnd(30)} ${e.muscle.take(12).padEnd(14)} ${e.sets}              ${e.reps}",40f,y,p); y+=24f }
    page.canvas.drawText("Creato con BODYBUILDING PRO",40f,815f,p)
    doc.finishPage(page)
    val values=ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME,"Scheda_Bodybuilding_Pro.pdf"); put(MediaStore.Downloads.MIME_TYPE,"application/pdf"); put(MediaStore.Downloads.IS_PENDING,1) }
    try {
        val uri=ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values)
        if(uri!=null) { ctx.contentResolver.openOutputStream(uri)?.use { doc.writeTo(it) }; values.clear(); values.put(MediaStore.Downloads.IS_PENDING,0); ctx.contentResolver.update(uri,values,null,null); Toast.makeText(ctx,"PDF salvato in Download",Toast.LENGTH_LONG).show() }
    } catch(e:Exception) { Toast.makeText(ctx,"Errore esportazione PDF: ${e.message}",Toast.LENGTH_LONG).show() }
    finally { doc.close() }
}

// --- Foreground recovery timer ---
internal data class RestSnapshot(
    val durationSeconds: Int = 90,
    val remainingSeconds: Int = 90,
    val running: Boolean = false,
    val paused: Boolean = false
)

// Shared in the app's default process. The Activity observes it; the Service
// owns the clock. Activity recreation or switching tabs does not stop the clock.
internal object RestTimerState {
    var snapshot by mutableStateOf(RestSnapshot())
        private set
    var pausedMillis: Long = 0L
        private set

    fun start(milliseconds: Long) {
        pausedMillis = 0L
        snapshot = snapshot.copy(remainingSeconds = ceilSeconds(milliseconds), running = true, paused = false)
    }

    fun tick(milliseconds: Long) {
        snapshot = snapshot.copy(remainingSeconds = ceilSeconds(milliseconds))
    }

    fun pause(milliseconds: Long) {
        pausedMillis = milliseconds.coerceAtLeast(0L)
        snapshot = snapshot.copy(remainingSeconds = ceilSeconds(milliseconds), running = false, paused = milliseconds > 0L)
    }

    fun finish() {
        pausedMillis = 0L
        snapshot = snapshot.copy(remainingSeconds = 0, running = false, paused = false)
    }

    fun reset(seconds: Int) {
        pausedMillis = 0L
        snapshot = RestSnapshot(seconds, seconds)
    }

    private fun ceilSeconds(ms: Long): Int = ((ms.coerceAtLeast(0L) + 999L) / 1000L).toInt()
}

class RestTimerService : Service() {
    companion object {
        const val EXTRA_OPEN_TIMER = "it.bodybuildingpro.OPEN_TIMER"
        private const val ACTION_START = "it.bodybuildingpro.START_REST"
        private const val ACTION_PAUSE = "it.bodybuildingpro.PAUSE_REST"
        private const val ACTION_RESET = "it.bodybuildingpro.RESET_REST"
        private const val EXTRA_DURATION = "duration_seconds"
        private const val CHANNEL_ACTIVE = "bbpro_rest_active_v2"
        private const val CHANNEL_FINISHED = "bbpro_rest_finished_v2"
        private const val ACTIVE_ID = 4501
        private const val FINISHED_ID = 4502

        fun start(context: Context) {
            if (RestTimerState.snapshot.running) return
            val intent = Intent(context, RestTimerService::class.java).setAction(ACTION_START)
            try {
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
                else context.startService(intent)
            } catch (e: Exception) {
                Toast.makeText(context, "Impossibile avviare il timer: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }

        fun pause(context: Context) {
            if (RestTimerState.snapshot.running) {
                context.startService(Intent(context, RestTimerService::class.java).setAction(ACTION_PAUSE))
            }
        }

        fun reset(context: Context, seconds: Int) {
            val duration = seconds.coerceIn(1, 3600)
            if (RestTimerState.snapshot.running) {
                context.startService(Intent(context, RestTimerService::class.java)
                    .setAction(ACTION_RESET).putExtra(EXTRA_DURATION, duration))
            } else {
                context.stopService(Intent(context, RestTimerService::class.java))
                RestTimerState.reset(duration)
                (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(FINISHED_ID)
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val manager by lazy { getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager }
    private var wakeLock: PowerManager.WakeLock? = null
    private var tone: ToneGenerator? = null
    private var endElapsed = 0L
    private var lastBeep = -1
    private var foreground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                if (!RestTimerState.snapshot.running) startCountdown()
            }
            ACTION_PAUSE -> {
                if (RestTimerState.snapshot.running) {
                    val left = (endElapsed - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                    if (left == 0L) complete() else {
                        RestTimerState.pause(left)
                        stopCountdown()
                    }
                } else stopCountdown()
            }
            ACTION_RESET -> {
                RestTimerState.reset(intent.getIntExtra(EXTRA_DURATION, RestTimerState.snapshot.durationSeconds))
                stopCountdown()
                manager.cancel(FINISHED_ID)
            }
            else -> stopCountdown()
        }
        // No silent restart after the user force-stops the app/process.
        return START_NOT_STICKY
    }

    private fun startCountdown() {
        handler.removeCallbacksAndMessages(null)
        releaseResources()
        manager.cancel(FINISHED_ID)
        val old = RestTimerState.snapshot
        val durationMs = if (old.paused && RestTimerState.pausedMillis > 0L)
            RestTimerState.pausedMillis else old.durationSeconds * 1000L
        endElapsed = SystemClock.elapsedRealtime() + durationMs
        lastBeep = -1
        try {
            // The type is declared in AndroidManifest.xml (specialUse on API 34+).
            startForeground(ACTIVE_ID, activeNotification(durationMs))
            foreground = true
        } catch (e: Exception) {
            RestTimerState.pause(durationMs)
            Toast.makeText(this, "Timer non avviato: ${e.message}", Toast.LENGTH_LONG).show()
            stopCountdown()
            return
        }
        RestTimerState.start(durationMs)
        // Screen-off/background recovery needs CPU time, not a screen wake lock.
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bodybuildingpro:rest")
                .apply { setReferenceCounted(false); acquire(durationMs + 2500L) }
        }
        // Alarm stream: uses the phone's alarm volume and respects system settings.
        tone = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, 70) }.getOrNull()
        tick.run()
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!RestTimerState.snapshot.running) return
            // elapsedRealtime is monotonic, so callback delays or clock changes
            // cannot accumulate countdown drift.
            val left = endElapsed - SystemClock.elapsedRealtime()
            if (left <= 0L) {
                complete()
                return
            }
            RestTimerState.tick(left)
            val seconds = RestTimerState.snapshot.remainingSeconds
            if (seconds in 1..3 && seconds != lastBeep) {
                lastBeep = seconds
                beep(ToneGenerator.TONE_DTMF_2, 140)
            }
            // Wake exactly at the next displayed second, not one second after
            // the last callback. A delayed callback does not replay old beeps.
            val next = left - (seconds - 1L) * 1000L
            handler.postDelayed(this, next.coerceAtLeast(1L))
        }
    }

    private fun beep(type: Int, lengthMs: Int) {
        runCatching { tone?.startTone(type, lengthMs) }
    }

    private fun complete() {
        handler.removeCallbacksAndMessages(null)
        RestTimerState.finish()
        beep(ToneGenerator.TONE_DTMF_0, 850)
        // Keep the foreground service and wake lock until the full final tone
        // has played, even with the Activity closed.
        handler.postDelayed({
            // The notification itself is silent; the dedicated tone is the alert.
            runCatching { manager.notify(FINISHED_ID, finishedNotification()) }
            stopCountdown()
        }, 1000L)
    }

    private fun removeForeground() {
        if (foreground) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            foreground = false
        }
    }

    private fun stopCountdown() {
        handler.removeCallbacksAndMessages(null)
        releaseResources()
        removeForeground()
        stopSelf()
    }

    private fun releaseResources() {
        runCatching { tone?.stopTone() }
        runCatching { tone?.release() }
        tone = null
        runCatching { wakeLock?.let { if (it.isHeld) it.release() } }
        wakeLock = null
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (RestTimerState.snapshot.running) {
            RestTimerState.pause((endElapsed - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
        }
        releaseResources()
        removeForeground()
        super.onDestroy()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(
                CHANNEL_ACTIVE, "Timer recupero", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Conto alla rovescia durante l’allenamento"; setSound(null, null); enableVibration(false) })
            manager.createNotificationChannel(NotificationChannel(
                CHANNEL_FINISHED, "Recupero terminato", NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "Avviso di fine recupero"; setSound(null, null); enableVibration(false) })
        }
    }

    private fun builder(channel: String): Notification.Builder =
        if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, channel)
        else Notification.Builder(this)

    private fun openTimer(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
            .putExtra(EXTRA_OPEN_TIMER, true)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(this, 40, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun pauseIntent(): PendingIntent = PendingIntent.getService(this, 41,
        Intent(this, RestTimerService::class.java).setAction(ACTION_PAUSE),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun activeNotification(durationMs: Long): Notification {
        val notification = builder(CHANNEL_ACTIVE)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("BODYBUILDING PRO · Recupero")
            .setContentText("Tocca per aprire il timer")
            .setContentIntent(openTimer())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_STOPWATCH)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setWhen(System.currentTimeMillis() + durationMs)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .addAction(Notification.Action.Builder(android.R.drawable.ic_media_pause, "Pausa", pauseIntent()).build())
        if (Build.VERSION.SDK_INT >= 31) {
            notification.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        if (Build.VERSION.SDK_INT >= 36) {
            // Public platform extra (API 36), kept as its documented string so
            // existing compileSdk 34/35 projects can compile unchanged.
            notification.addExtras(Bundle().apply {
                putBoolean("android.requestPromotedOngoing", true)
            })
        }
        return notification.build()
    }

    private fun finishedNotification(): Notification = builder(CHANNEL_FINISHED)
        .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
        .setContentTitle("Recupero terminato!")
        .setContentText("Pronto per la prossima serie")
        .setContentIntent(openTimer())
        .setCategory(Notification.CATEGORY_STATUS)
        .setAutoCancel(true)
        .setShowWhen(true)
        .setOnlyAlertOnce(true)
        .build()
}

// --- Local workout library, Gym Tracker import/export and migration ---
private data class MuscleFocus(val group: String, val label: String, val tile: Int)

private fun inferMuscle(name: String, hint: String = ""): MuscleFocus {
    val n = name.lowercase(Locale.ITALY)
    return when {
        "superset" in n && ("curl" in n || "braccia" in n) -> MuscleFocus("Braccia", "Bicipiti e tricipiti", 11)
        "reverse pec" in n || "alzate a 90" in n || "deltoidi posterior" in n -> MuscleFocus("Spalle", "Deltoidi posteriori", 3)
        "leg curl" in n || "stacchi rumeni" in n || "rdl" in n || "femorali" in n -> MuscleFocus("Gambe", "Femorali", 7)
        "calf" in n || "polpacci" in n -> MuscleFocus("Gambe", "Polpacci", 8)
        "glute" in n || "hip thrust" in n -> MuscleFocus("Gambe", "Glutei", 10)
        "crunch" in n || "plank" in n || "addominal" in n -> MuscleFocus("Addominali", "Addominali", 9)
        "pushdown" in n || "push down" in n || "french press" in n || "estensioni sopra" in n || "tricipiti" in n -> MuscleFocus("Tricipiti", "Tricipiti", 5)
        "curl" in n || "bicipiti" in n -> MuscleFocus("Bicipiti", "Bicipiti", 4)
        "alzate laterali" in n || "shoulder press" in n || "lento avanti" in n || "tirate al mento" in n || "military press" in n -> MuscleFocus("Spalle", "Deltoidi", 2)
        "lat machine" in n || "rematore" in n || "pulley" in n || "trazioni" in n || "t-bar" in n -> MuscleFocus("Schiena", "Dorso", 1)
        "leg press" in n || "squat" in n || "leg extension" in n || "quadricipiti" in n || "affondi" in n -> MuscleFocus("Gambe", "Quadricipiti", 6)
        "chest press" in n || "panca" in n || "croci" in n || "pec deck" in n -> MuscleFocus("Petto", "Pettorali", 0)
        else -> when (hint) {
            "Petto" -> MuscleFocus(hint, "Pettorali", 0)
            "Schiena" -> MuscleFocus(hint, "Dorso", 1)
            "Spalle" -> MuscleFocus(hint, "Deltoidi", 2)
            "Bicipiti" -> MuscleFocus(hint, hint, 4)
            "Tricipiti" -> MuscleFocus(hint, hint, 5)
            "Gambe" -> MuscleFocus(hint, "Quadricipiti", 6)
            "Addominali" -> MuscleFocus(hint, hint, 9)
            "Braccia" -> MuscleFocus(hint, "Bicipiti e tricipiti", 11)
            else -> MuscleFocus("Altro", "Gruppo non specificato", -1)
        }
    }
}

private fun parseRest(note: String): Int {
    val seconds = Regex("""\((\d+)\s*s\)""", RegexOption.IGNORE_CASE)
        .find(note)?.groupValues?.get(1)?.toIntOrNull()
    if (seconds != null) return seconds.coerceIn(1, 3600)
    val time = Regex("""\brec\s*:\s*(\d+)\s*['’′](?:\s*(\d+)\s*["”″]?)?""", RegexOption.IGNORE_CASE).find(note)
    if (time != null) {
        val minutes = time.groupValues[1].toLongOrNull() ?: 0L
        val secs = time.groupValues[2].toLongOrNull() ?: 0L
        return (minutes.coerceAtMost(60L) * 60L + secs.coerceAtMost(3600L)).coerceIn(1L, 3600L).toInt()
    }
    return 90
}

private fun parseTarget(note: String): String {
    val first = note.substringBefore('|').trim()
    val match = Regex("""^\d+\s*(?:serie|giri)\s*x\s*(.+)$""", RegexOption.IGNORE_CASE).find(first)
    return (match?.groupValues?.get(1)?.replace(Regex("""\s*rip\b""", RegexOption.IGNORE_CASE), "")?.trim()
        ?: "10-12").take(100)
}

private fun newId(): String = java.util.UUID.randomUUID().toString()
private data class WorkoutSet(val reps: String = "", val weight: String = "", val done: Boolean = false, val logged: Boolean = false)
private data class WorkoutExercise(
    val id: String = newId(),
    val name: String,
    val group: String,
    val focus: String,
    val tile: Int,
    val target: String = "10-12",
    val note: String = "",
    val video: String = "",
    val rest: Int = 90,
    val sets: List<WorkoutSet> = List(3) { WorkoutSet() }
) {
    fun basic() = Exercise(name, group, "🏋️", sets.size, target)
    fun template() = copy(id = newId(), sets = List(sets.size.coerceAtLeast(1)) { WorkoutSet() })
    fun newSession() = copy(sets = sets.map { it.copy(done = false, logged = false) })
}
private data class WorkoutPlan(val id: String = newId(), val name: String, val day: String = "", val exercises: List<WorkoutExercise> = emptyList())
private const val MAX_WORKOUT_MILLIS = 366L * 24L * 60L * 60L * 1000L

// A completed session has a captured local calendar day and an actual elapsed
// duration. Older result logs never acquire fabricated session durations.
private data class CompletedWorkout(
    val id: String,
    val planName: String,
    val day: String,
    val startedAt: Long,
    val endedAt: Long,
    val elapsedMillis: Long
)

private data class WorkoutClock(
    val id: String,
    val planId: String,
    val planName: String,
    val day: String,
    val startedAt: Long,
    val elapsedMillis: Long = 0L,
    val runningSinceWall: Long = 0L,
    val runningSinceElapsed: Long = 0L,
    val runningBootCount: Int = -1
) {
    val running: Boolean get() = runningSinceWall > 0L

    fun elapsedAt(wall: Long, monotonic: Long, boot: Int): Long {
        val base = elapsedMillis.coerceIn(0L, MAX_WORKOUT_MILLIS)
        if (!running) return base
        // Use the monotonic clock within the same boot (also counts sleep).
        // Fall back to the persisted wall time after a reboot/unknown boot.
        val delta = if (boot >= 0 && boot == runningBootCount && monotonic >= runningSinceElapsed) {
            monotonic - runningSinceElapsed
        } else (wall - runningSinceWall).coerceAtLeast(0L)
        return base + delta.coerceIn(0L, MAX_WORKOUT_MILLIS - base)
    }

    fun pausedAt(wall: Long, monotonic: Long, boot: Int): WorkoutClock =
        copy(elapsedMillis = elapsedAt(wall, monotonic, boot),
            runningSinceWall = 0L, runningSinceElapsed = 0L, runningBootCount = -1)
}

private data class WorkoutData(
    val plans: List<WorkoutPlan>,
    val active: String,
    val catalog: List<WorkoutExercise>,
    val history: List<LogEntry>,
    val completedWorkouts: List<CompletedWorkout> = emptyList(),
    val workoutClock: WorkoutClock? = null,
    val autoRest: Boolean = false,
    val nutrition: NutritionData = NutritionData()
)
private data class ImportPreview(val plans: List<WorkoutPlan>, val history: List<LogEntry>, val extraCatalog: List<WorkoutExercise>,
    val backup: WorkoutData? = null, val nutrition: NutritionData = NutritionData(),
    val nutritionImportWarning: Boolean = false)

// --- Version 2.0: offline nutrition data ---
// Values are entered from labels or other known sources, not guessed by the app.
// Diary and template portions contain a food snapshot to preserve old totals.
private val mealNames = listOf("Colazione", "Spuntino mattina", "Pranzo", "Spuntino pomeriggio", "Cena", "Altro")
private data class NutritionValues(val kcal: Double = 0.0, val protein: Double = 0.0,
    val carbs: Double = 0.0, val fat: Double = 0.0) {
    operator fun plus(other: NutritionValues) = NutritionValues(kcal + other.kcal, protein + other.protein,
        carbs + other.carbs, fat + other.fat)
    fun scaled(amount: Double) = NutritionValues(kcal * amount / 100.0, protein * amount / 100.0,
        carbs * amount / 100.0, fat * amount / 100.0)
}
private data class NutritionFood(
    val id: String = newId(),
    val name: String,
    val unit: String = "g",
    val per100: NutritionValues
)
private data class NutritionPortion(
    val id: String = newId(),
    val meal: String,
    val food: NutritionFood,
    val amount: Double
) {
    fun values() = food.per100.scaled(amount)
}
private data class NutritionDiaryEntry(val day: String, val portion: NutritionPortion)
private data class NutritionPlan(
    val id: String = newId(),
    val name: String,
    val notes: String = "",
    val portions: List<NutritionPortion> = emptyList()
)
private data class NutritionScanRecord(
    val id: String = newId(), val day: String, val meal: String, val title: String, val source: String,
    val portionIds: List<String>, val thumbnail: String = ""
)
private data class NutritionData(
    val foods: List<NutritionFood> = emptyList(),
    val diary: List<NutritionDiaryEntry> = emptyList(),
    val plans: List<NutritionPlan> = emptyList(),
    val scans: List<NutritionScanRecord> = emptyList()
)

// Keep scan cards linked only to still-present diary portions. Limit thumbnail
// bytes, not meal records; old photos can be dropped, never nutritional entries.
private fun compactScans(records: List<NutritionScanRecord>, diary: List<NutritionDiaryEntry>): List<NutritionScanRecord> {
    val byId = diary.associateBy { it.portion.id }
    var remaining = 100
    return records.distinctBy { it.id }.asReversed().mapNotNull { record ->
        val ids = record.portionIds.distinct().filter { id -> byId[id]?.day == record.day }
        if (ids.isEmpty()) null else {
            val keepPhoto = record.thumbnail.isNotBlank() && record.thumbnail.length <= 24000 && remaining > 0
            if (keepPhoto) remaining--
            record.copy(portionIds = ids, thumbnail = if (keepPhoto) record.thumbnail else "")
        }
    }.asReversed()
}

private fun List<NutritionPortion>.nutritionTotal(): NutritionValues =
    fold(NutritionValues()) { total, portion -> total + portion.values() }

// Scan cards are metadata over diary portions, never a second set of calories.
// Resolve the original IDs against the current day. Preserve unrelated entries
// and snapshots of previously saved plans, even when imported scan groups overlap.
private fun NutritionData.scanPortions(record: NutritionScanRecord): List<NutritionPortion> {
    val byId = diary.filter { it.day == record.day }.associateBy { it.portion.id }
    return record.portionIds.distinct().mapNotNull { byId[it]?.portion }
}

private fun NutritionData.exclusiveScanIds(record: NutritionScanRecord): Set<String> {
    val shared = scans.filter { it.id != record.id && it.day == record.day }
        .flatMap { it.portionIds }.toSet()
    return record.portionIds.toSet() - shared
}

private fun NutritionData.deleteScan(record: NutritionScanRecord): NutritionData {
    val original = scans.first { it.id == record.id && it.day == record.day }
    val owned = exclusiveScanIds(original)
    return copy(diary = diary.filterNot { it.day == original.day && it.portion.id in owned },
        scans = scans.filterNot { it.id == original.id })
}

private fun NutritionData.replaceScan(record: NutritionScanRecord, title: String, meal: String,
    portions: List<NutritionPortion>): NutritionData {
    require(title.isNotBlank() && meal in mealNames && portions.size in 1..20)
    val original = scans.first { it.id == record.id && it.day == record.day }
    val owned = exclusiveScanIds(original)
    val retained = diary.filterNot { it.day == original.day && it.portion.id in owned }
    val occupied = retained.map { it.portion.id }.toMutableSet()
    val updated = portions.map { portion ->
        var id = portion.id
        while (!occupied.add(id)) id = newId()
        portion.copy(id = id, meal = meal)
    }
    val nextRecord = original.copy(title = title.trim(), meal = meal, portionIds = updated.map { it.id })
    return copy(diary = retained + updated.map { NutritionDiaryEntry(original.day, it) },
        scans = scans.map { if (it.id == original.id) nextRecord else it })
}

// Approximate energy consistency check, not a nutritional correction.
// Use a tolerance of 20 kcal or 15%, whichever is larger; fibre, alcohol,
// polyols and label rounding can legitimately cause differences.
private fun nutritionMacroEnergy(values: NutritionValues): Double =
    4.0 * values.protein + 4.0 * values.carbs + 9.0 * values.fat

private fun nutritionEnergyMismatch(values: NutritionValues): Boolean {
    val estimated = nutritionMacroEnergy(values)
    val tolerance = maxOf(20.0, 0.15 * maxOf(values.kcal, estimated))
    return kotlin.math.abs(values.kcal - estimated) > tolerance
}

private fun NutritionValues.json() = JSONObject().put("kcal", kcal).put("protein", protein)
    .put("carbs", carbs).put("fat", fat)
private fun NutritionFood.json() = JSONObject().put("id", id).put("name", name)
    .put("unit", unit).put("per100", per100.json())
private fun NutritionPortion.json() = JSONObject().put("id", id).put("meal", meal)
    .put("food", food.json()).put("amount", amount)
private fun NutritionDiaryEntry.json() = JSONObject().put("day", day).put("portion", portion.json())
private fun NutritionPlan.json() = JSONObject().put("id", id).put("name", name).put("notes", notes)
    .put("portions", WorkbookJsonArray(portions.map { it.json() }))
private fun NutritionScanRecord.json() = JSONObject().put("id", id).put("day", day).put("meal", meal)
    .put("title", title).put("source", source).put("thumbnail", thumbnail)
    .put("portionIds", JSONArray().also { a -> portionIds.forEach { a.put(it) } })
private fun NutritionData.json() = JSONObject()
    .put("foods", WorkbookJsonArray(foods.map { it.json() }))
    .put("diary", WorkbookJsonArray(diary.map { it.json() }))
    .put("plans", WorkbookJsonArray(plans.map { it.json() }))
    .put("scans", WorkbookJsonArray(scans.map { it.json() }))

private fun nutritionNumber(raw: String, maximum: Double = 10000.0): Double? =
    raw.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..maximum }

private fun readNutritionNumber(o: JSONObject, key: String, minimum: Double = 0.0, maximum: Double = 10000.0): Double {
    val value = o.optDouble(key, Double.NaN)
    require(value.isFinite() && value in minimum..maximum) { "Valore nutrizionale non valido" }
    return value
}
private fun readNutritionFood(o: JSONObject): NutritionFood {
    val id = o.limited("id", 120)
    val name = o.limited("name", 180).trim()
    val unit = o.limited("unit", 2, "g")
    require(id.isNotBlank() && name.isNotBlank() && unit in listOf("g", "ml")) { "Alimento non valido" }
    val values = o.getJSONObject("per100")
    return NutritionFood(id, name, unit, NutritionValues(readNutritionNumber(values, "kcal"),
        readNutritionNumber(values, "protein"), readNutritionNumber(values, "carbs"), readNutritionNumber(values, "fat")))
}
private fun readNutritionPortion(o: JSONObject): NutritionPortion {
    val id = o.limited("id", 120)
    val meal = o.limited("meal", 80)
    require(id.isNotBlank() && meal in mealNames) { "Porzione non valida" }
    return NutritionPortion(id, meal, readNutritionFood(o.getJSONObject("food")),
        readNutritionNumber(o, "amount", 0.001, 10000.0))
}
private fun readNutrition(root: JSONObject): NutritionData {
    val o = root.optJSONObject("nutrition") ?: return NutritionData()
    val foods = (o.optJSONArray("foods") ?: JSONArray()).objects(3000).map(::readNutritionFood)
        .distinctBy { it.id }
    val diary = (o.optJSONArray("diary") ?: JSONArray()).objects(15000).map {
        val day = it.limited("day", 10)
        require(runCatching { java.time.LocalDate.parse(day) }.isSuccess) { "Data diario non valida" }
        NutritionDiaryEntry(day, readNutritionPortion(it.getJSONObject("portion")))
    }.distinctBy { it.portion.id }
    val plans = (o.optJSONArray("plans") ?: JSONArray()).objects(250).map {
        val id = it.limited("id", 120)
        val name = it.limited("name", 180).trim()
        require(id.isNotBlank() && name.isNotBlank()) { "Piano alimentare non valido" }
        NutritionPlan(id, name, it.limited("notes", 20000),
            (it.optJSONArray("portions") ?: JSONArray()).objects(200).map(::readNutritionPortion).distinctBy { row -> row.id })
    }.distinctBy { it.id }
    val scans = (o.optJSONArray("scans") ?: JSONArray()).objects(15000).mapNotNull { scan ->
        runCatching {
            val id = scan.limited("id", 120)
            val day = scan.limited("day", 10)
            val meal = scan.limited("meal", 80)
            val title = scan.limited("title", 180)
            val source = scan.stringValue("source").takeIf { it in listOf("ai", "label", "off", "manual") } ?: "manual"
            require(id.isNotBlank() && title.isNotBlank() && meal in mealNames && runCatching { java.time.LocalDate.parse(day) }.isSuccess)
            val ids = scan.getJSONArray("portionIds")
            require(ids.length() in 1..20)
            val portionIds = (0 until ids.length()).map { ids.getString(it).take(120) }
            val thumbnail = scan.optString("thumbnail").takeIf { it.length <= 24000 && it.startsWith("/9j/") } ?: ""
            NutritionScanRecord(id, day, meal, title, source, portionIds, thumbnail)
        }.getOrNull()
    }
    return NutritionData(foods, diary, plans, compactScans(scans, diary))
}

// Older Gym Tracker diet exports have free-text ON/OFF meal descriptions,
// not structured food/portion data. Retain as editable references, never
// invent ingredient weights or add the text to consumed daily nutrition.
private fun importLegacyNutrition(root: JSONObject): NutritionData {
    val meals = root.optJSONObject("diet")?.optJSONArray("meals") ?: return NutritionData()
    val rows = meals.objects(100)
    val plans = listOf("ON", "OFF").mapNotNull { mode ->
        val note = buildString {
            rows.forEach { meal ->
                appendLine(meal.limited("title", 180, "Pasto"))
                meal.limited("macros$mode", 2000).takeIf { it.isNotBlank() }?.let { appendLine(it) }
                (meal.optJSONArray("items") ?: JSONArray()).objects(200).forEach { item ->
                    item.limited("text$mode", 1000).takeIf { it.isNotBlank() }?.let { appendLine("• $it") }
                }
                appendLine()
            }
        }.trim().take(20000)
        if (note.isBlank()) null else NutritionPlan(name = "Gym Tracker · $mode", notes = note)
    }
    return NutritionData(plans = plans)
}

private fun mergeNutrition(current: NutritionData, incoming: NutritionData): NutritionData {
    val foods = (current.foods + incoming.foods).distinctBy { it.id }
    val diary = (current.diary + incoming.diary).distinctBy { it.portion.id }
    val plans = (current.plans + incoming.plans.filterNot { incomingPlan ->
        current.plans.any { saved -> saved.id == incomingPlan.id ||
            (saved.portions.isEmpty() && incomingPlan.portions.isEmpty() &&
                saved.name == incomingPlan.name && saved.notes == incomingPlan.notes) }
    }).distinctBy { it.id }
    require(foods.size <= 3000 && diary.size <= 15000 && plans.size <= 250) { "Archivio alimentare troppo grande" }
    return NutritionData(foods, diary, plans, compactScans(current.scans + incoming.scans, diary))
}

private fun fromBasic(ex: Exercise): WorkoutExercise {
    val focus = inferMuscle(ex.name, ex.muscle)
    return WorkoutExercise(name = ex.name, group = focus.group, focus = focus.label, tile = focus.tile,
        target = ex.reps, sets = List(ex.sets.coerceIn(1, 100)) { WorkoutSet() })
}
private fun originalBaseCatalog(): List<WorkoutExercise> =
    (decodeExercises(DEFAULT_ROUTINE) + Exercise("Alzate laterali", "Spalle", "🏋️", 3, "12")).map(::fromBasic)
private fun normalizedName(value: String) = value.trim().lowercase(Locale.ITALY)
private fun List<WorkoutExercise>.uniqueNames() = distinctBy { normalizedName(it.name) }

// Version 2.1 — additive catalog expansion. No existing exercise, ID, video,
// weight, set, plan or history record is rewritten by the expansion.
private const val CATALOG_TARGET_PER_GROUP = 6
private val catalogTrainingGroups = listOf("Petto", "Schiena", "Spalle", "Gambe", "Bicipiti", "Tricipiti", "Addominali")

private data class CatalogCandidate(
    val name: String, val group: String, val focus: String, val tile: Int,
    val equipment: String, val aliases: List<String> = emptyList()
) {
    fun exercise() = WorkoutExercise(
        name = name, group = group, focus = focus, tile = tile,
        note = "Attrezzatura: $equipment.", video = ""
    )
}

// Match known variants of names without altering the app-wide history keys.
// Punctuation, accents, case and leading numbers do not distinguish a movement.
private fun catalogNameKey(value: String): String =
    java.text.Normalizer.normalize(value.lowercase(Locale.ITALY), java.text.Normalizer.Form.NFD)
        .replace(Regex("""\p{M}+"""), "")
        .replace(Regex("""^\s*\d+\s*[.)\-:]\s*"""), "")
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .trim()

private fun CatalogCandidate.matches(existing: WorkoutExercise): Boolean {
    val key = catalogNameKey(existing.name)
    if (key == catalogNameKey(name)) return true
    if (existing.group != group) return false
    val padded = " $key "
    return (listOf(name) + aliases).any { alias ->
        val term = catalogNameKey(alias)
        term.isNotBlank() && padded.contains(" $term ")
    }
}

private val catalogCandidates = listOf(
    CatalogCandidate("Panca inclinata con manubri", "Petto", "Pettorali (fasci clavicolari)", 0, "panca inclinabile e manubri",
        listOf("spinte panca inclinata", "panca inclinata", "incline dumbbell press")),
    CatalogCandidate("Chest press alla macchina", "Petto", "Pettorali", 0, "chest press",
        listOf("chest press", "machine chest press")),
    CatalogCandidate("Croci ai cavi", "Petto", "Pettorali", 0, "cavi incrociati",
        listOf("croci ai cavi", "cable fly", "cable crossover")),
    CatalogCandidate("Piegamenti sulle braccia", "Petto", "Pettorali", 0, "corpo libero",
        listOf("push up", "pushup", "piegamenti sulle braccia", "flessioni")),
    CatalogCandidate("Pec deck", "Petto", "Pettorali", 0, "macchina pec deck",
        listOf("pec deck", "butterfly", "contractor")),
    CatalogCandidate("Distensioni su panca piana con manubri", "Petto", "Pettorali", 0, "panca piana e manubri",
        listOf("panca piana manubri", "spinte panca piana", "flat dumbbell press")),
    CatalogCandidate("Panca declinata", "Petto", "Pettorali (fasci sternocostali)", 0, "panca declinata e bilanciere",
        listOf("panca declinata", "decline bench press")),
    CatalogCandidate("Pulley basso", "Schiena", "Dorso", 1, "cavo basso e maniglia",
        listOf("pulley", "seated cable row")),
    CatalogCandidate("Trazioni alla sbarra", "Schiena", "Dorso", 1, "sbarra per trazioni",
        listOf("trazioni", "pull up", "pullup", "chin up")),
    CatalogCandidate("Rematore con manubrio a un braccio", "Schiena", "Dorso", 1, "manubrio e panca",
        listOf("rematore con manubrio", "rematore manubrio", "one arm dumbbell row")),
    CatalogCandidate("Pulldown a braccia tese", "Schiena", "Gran dorsale", 1, "cavo alto e barra",
        listOf("pulldown a braccia tese", "straight arm pulldown", "pullover ai cavi", "pullover al cavo")),
    CatalogCandidate("Rematore con supporto al petto", "Schiena", "Dorso", 1, "macchina con supporto toracico",
        listOf("supporto al petto", "chest supported", "chest-supported row")),
    CatalogCandidate("Rematore T-bar", "Schiena", "Dorso", 1, "attrezzo T-bar",
        listOf("t bar", "t-bar", "landmine row")),
    CatalogCandidate("Lat machine presa neutra", "Schiena", "Gran dorsale", 1, "lat machine e presa neutra",
        listOf("lat machine presa neutra", "neutra stretta", "neutral grip pulldown")),
    CatalogCandidate("Alzate frontali con manubri", "Spalle", "Deltoidi anteriori", 2, "manubri",
        listOf("alzate frontali", "front raise")),
    CatalogCandidate("Reverse pec deck", "Spalle", "Deltoidi posteriori", 3, "macchina pec deck inversa",
        listOf("reverse pec", "alzate a 90", "reverse fly", "rear delt fly")),
    CatalogCandidate("Face pull ai cavi", "Spalle", "Deltoidi posteriori", 3, "cavo e corda",
        listOf("face pull", "facepull")),
    CatalogCandidate("Arnold press", "Spalle", "Deltoidi", 2, "manubri",
        listOf("arnold press")),
    CatalogCandidate("Tirate al mento ai cavi", "Spalle", "Deltoidi e trapezio", 2, "cavo basso e barra",
        listOf("tirate al mento", "upright row")),
    CatalogCandidate("Alzate laterali alla macchina", "Spalle", "Deltoidi laterali", 2, "macchina per alzate laterali",
        listOf("alzate laterali alla macchina", "alzate laterali ai cavi o alla macchina", "machine lateral raise")),
    CatalogCandidate("Leg extension", "Gambe", "Quadricipiti", 6, "macchina leg extension",
        listOf("leg extension")),
    CatalogCandidate("Leg curl", "Gambe", "Femorali", 7, "macchina leg curl",
        listOf("leg curl", "hamstring curl")),
    CatalogCandidate("Stacchi rumeni", "Gambe", "Femorali", 7, "manubri o bilanciere",
        listOf("stacchi rumeni", "romanian deadlift", "rdl")),
    CatalogCandidate("Calf raise", "Gambe", "Polpacci", 8, "macchina per polpacci",
        listOf("calf raise", "calf", "polpacci")),
    CatalogCandidate("Hip thrust", "Gambe", "Glutei", 10, "panca e bilanciere o macchina",
        listOf("hip thrust", "hipthrust")),
    CatalogCandidate("Affondi bulgari", "Gambe", "Quadricipiti e glutei", 6, "panca e manubri",
        listOf("affondi bulgari", "bulgarian split squat")),
    CatalogCandidate("Abduzioni alla macchina", "Gambe", "Glutei (abduttori)", 10, "macchina abduttori",
        listOf("abduzioni", "hip abduction", "abductor")),
    CatalogCandidate("Curl manubri alternati", "Bicipiti", "Bicipiti", 4, "manubri",
        listOf("curl manubri alternati", "alternating dumbbell curl")),
    CatalogCandidate("Hammer curl", "Bicipiti", "Bicipiti e brachiale", 4, "manubri",
        listOf("hammer curl", "presa a martello", "curl a martello")),
    CatalogCandidate("Curl su panca inclinata", "Bicipiti", "Bicipiti", 4, "panca inclinabile e manubri",
        listOf("curl manubri su panca inclinata", "curl su panca inclinata", "incline curl", "incline dumbbell curl")),
    CatalogCandidate("Curl alla panca Scott", "Bicipiti", "Bicipiti", 4, "panca Scott e bilanciere EZ",
        listOf("panca scott", "preacher curl")),
    CatalogCandidate("Curl ai cavi in piedi", "Bicipiti", "Bicipiti", 4, "cavo basso e barra",
        listOf("curl ai cavi", "curl al cavo", "curl cavi", "cavo basso con barra", "cable curl")),
    CatalogCandidate("Curl concentrato", "Bicipiti", "Bicipiti", 4, "manubrio",
        listOf("curl concentrato", "concentration curl")),
    CatalogCandidate("Spider curl", "Bicipiti", "Bicipiti", 4, "panca inclinabile e manubri",
        listOf("spider curl")),
    CatalogCandidate("Curl Zottman", "Bicipiti", "Bicipiti e avambracci", 4, "manubri",
        listOf("zottman curl", "curl zottman")),
    CatalogCandidate("French press con bilanciere EZ", "Tricipiti", "Tricipiti", 5, "panca e bilanciere EZ",
        listOf("french press", "skull crusher")),
    CatalogCandidate("Estensioni sopra testa ai cavi", "Tricipiti", "Tricipiti", 5, "cavo e corda",
        listOf("estensioni sopra testa", "estensioni sopra la testa", "overhead triceps extension")),
    CatalogCandidate("Dip alle parallele (tricipiti)", "Tricipiti", "Tricipiti", 5, "parallele",
        listOf("dip alle parallele", "triceps dips", "dips")),
    CatalogCandidate("Panca presa stretta (tricipiti)", "Tricipiti", "Tricipiti", 5, "panca piana e bilanciere",
        listOf("panca presa stretta", "close grip bench press")),
    CatalogCandidate("Kickback tricipiti con manubri", "Tricipiti", "Tricipiti", 5, "manubri",
        listOf("kickback", "triceps kickback")),
    CatalogCandidate("Estensioni tricipiti unilaterali al cavo", "Tricipiti", "Tricipiti", 5, "cavo e maniglia",
        listOf("estensioni tricipiti unilaterali", "single arm triceps extension")),
    CatalogCandidate("Pushdown tricipiti presa inversa", "Tricipiti", "Tricipiti", 5, "cavo alto e barra",
        listOf("pushdown tricipiti presa inversa", "pushdown presa inversa", "reverse grip pushdown")),
    CatalogCandidate("Crunch inverso", "Addominali", "Addominali", 9, "tappetino",
        listOf("crunch inverso", "reverse crunch")),
    CatalogCandidate("Sollevamento ginocchia alla sbarra", "Addominali", "Addominali", 9, "sbarra o stazione addominali",
        listOf("sollevamento ginocchia", "hanging knee raise", "knee raise")),
    CatalogCandidate("Dead bug", "Addominali", "Addominali (stabilità del tronco)", 9, "tappetino",
        listOf("dead bug", "deadbug")),
    CatalogCandidate("Russian twist", "Addominali", "Addominali obliqui", 9, "tappetino",
        listOf("russian twist", "torsioni russe")),
    CatalogCandidate("Crunch alla macchina", "Addominali", "Addominali", 9, "macchina per crunch",
        listOf("crunch machine", "crunch alla macchina", "abdominal crunch machine")),
    CatalogCandidate("Crunch ai cavi", "Addominali", "Addominali", 9, "cavo alto e corda",
        listOf("crunch ai cavi", "cable crunch")),
    CatalogCandidate("Ab wheel rollout", "Addominali", "Addominali (stabilità del tronco)", 9, "ruota addominale",
        listOf("ab wheel", "ruota addominale", "ab rollout"))
)

// Fill only gaps in each of the seven training groups. Existing lists that
// already contain six or more entries remain unchanged; Braccia/Altro remain
// available for supersets and custom exercises. Keep the original objects and
// ordering, and append only empty templates (never to an active workout).
private fun completeCatalog(existing: List<WorkoutExercise>): List<WorkoutExercise> {
    val result = existing.toMutableList()
    for (group in catalogTrainingGroups) {
        var count = result.filter { it.group == group }
            .distinctBy { catalogNameKey(it.name) }.size
        for (candidate in catalogCandidates) {
            if (count >= CATALOG_TARGET_PER_GROUP || result.size >= 4000) break
            if (candidate.group != group || result.any { candidate.matches(it) }) continue
            result.add(candidate.exercise())
            count++
        }
    }
    return result
}

private fun baseCatalog(): List<WorkoutExercise> = completeCatalog(originalBaseCatalog())

private fun WorkbookJsonArray(items: Iterable<JSONObject>): JSONArray = JSONArray().also { a -> items.forEach { a.put(it) } }
private fun WorkoutSet.json() = JSONObject().put("reps", reps).put("weight", weight).put("done", done).put("logged", logged)
private fun WorkoutExercise.json() = JSONObject().put("id", id).put("name", name).put("group", group)
    .put("focus", focus).put("tile", tile).put("target", target).put("note", note).put("video", video)
    .put("rest", rest).put("sets", WorkbookJsonArray(sets.map { it.json() }))
private fun WorkoutPlan.json() = JSONObject().put("id", id).put("name", name).put("date", day)
    .put("exercises", WorkbookJsonArray(exercises.map { it.json() }))
private fun LogEntry.json() = JSONObject().put("exercise", exercise).put("kg", kg).put("reps", reps).put("date", date).put("group", group)
private fun CompletedWorkout.json() = JSONObject()
    .put("id", id).put("planName", planName).put("day", day)
    .put("startedAt", startedAt).put("endedAt", endedAt).put("elapsedMillis", elapsedMillis)
private fun WorkoutClock.json() = JSONObject()
    .put("id", id).put("planId", planId).put("planName", planName).put("day", day)
    .put("startedAt", startedAt).put("elapsedMillis", elapsedMillis)
    .put("runningSinceWall", runningSinceWall).put("runningSinceElapsed", runningSinceElapsed)
    .put("runningBootCount", runningBootCount)
private fun WorkoutData.json() = JSONObject().put("version", 13).put("active", active)
    .put("workouts", WorkbookJsonArray(plans.map { it.json() }))
    .put("catalog", WorkbookJsonArray(catalog.map { it.json() }))
    .put("historyEntries", WorkbookJsonArray(history.map { it.json() }))
    .put("completedWorkouts", WorkbookJsonArray(completedWorkouts.map { it.json() }))
    .put("workoutClock", workoutClock?.json() ?: JSONObject.NULL)
    .put("autoRest", autoRest)
    .put("nutrition", nutrition.json())

private fun JSONArray.objects(max: Int): List<JSONObject> {
    require(length() <= max) { "File troppo grande o con troppi elementi" }
    return (0 until length()).map { getJSONObject(it) }
}
private fun JSONObject.stringValue(key: String, fallback: String = ""): String =
    if (!has(key) || isNull(key)) fallback else optString(key, fallback)
private fun JSONObject.limited(key: String, max: Int = 1000, fallback: String = ""): String {
    val value = stringValue(key, fallback)
    require(value.length <= max) { "Campo troppo lungo: $key" }
    return value
}
private fun safeHttps(value: String): String? {
    if (value.isBlank()) return null
    val u = runCatching { android.net.Uri.parse(value.trim()) }.getOrNull() ?: return null
    return if (u.scheme.equals("https", true) && !u.host.isNullOrBlank() && u.userInfo == null) value.trim() else null
}
private fun youtubeId(value: String): String? {
    val safe = safeHttps(value) ?: return null
    val u = android.net.Uri.parse(safe)
    val host = u.host?.lowercase(Locale.US) ?: return null
    val id = when {
        host == "youtu.be" -> u.pathSegments.firstOrNull()
        host in setOf("youtube.com", "www.youtube.com", "m.youtube.com", "youtube-nocookie.com", "www.youtube-nocookie.com") -> {
            when (u.pathSegments.firstOrNull()) {
                "shorts", "embed", "live", "v" -> u.pathSegments.getOrNull(1)
                "watch" -> u.getQueryParameter("v")
                else -> null
            }
        }
        else -> null
    }
    return id?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
}

private fun decodeWorkoutExercise(o: JSONObject, preserveId: Boolean): WorkoutExercise {
    val name = o.limited("name", 250).trim()
    require(name.isNotBlank()) { "Un esercizio non ha un nome" }
    val note = o.limited("note", 2500)
    val inferred = inferMuscle(name, o.stringValue("group"))
    val specifiedTile = o.optInt("tile", inferred.tile)
    val setsArray = o.optJSONArray("sets") ?: JSONArray()
    val sets = setsArray.objects(100).map { row ->
        val done = row.optBoolean("done", false)
        WorkoutSet(row.limited("reps", 50), row.limited("weight", 50), done,
            row.optBoolean("logged", done) || done)
    }
    return WorkoutExercise(
        id = if (preserveId) o.stringValue("id", newId()) else newId(),
        name = name, group = o.stringValue("group", inferred.group).take(50).ifBlank { inferred.group },
        focus = o.stringValue("focus", inferred.label).take(80).ifBlank { inferred.label },
        tile = specifiedTile.takeIf { it in -1..11 } ?: inferred.tile,
        target = o.limited("target", 100, parseTarget(note)),
        note = note, video = safeHttps(o.limited("video", 2000)) ?: "",
        rest = o.optInt("rest", parseRest(note)).coerceIn(1, 3600),
        sets = sets.ifEmpty { List(3) { WorkoutSet() } }
    )
}
private fun decodeWorkoutPlan(o: JSONObject, preserveId: Boolean): WorkoutPlan {
    val name = o.limited("name", 250).trim()
    require(name.isNotBlank()) { "Una scheda non ha un nome" }
    return WorkoutPlan(
        id = if (preserveId) o.stringValue("id", newId()) else newId(),
        name = name, day = o.limited("date", 100),
        exercises = o.getJSONArray("exercises").objects(150).map { decodeWorkoutExercise(it, preserveId) }
    )
}
private fun decodeHistoryEntries(a: JSONArray): List<LogEntry> = a.objects(20000).map {
    LogEntry(it.limited("exercise", 250), it.limited("kg", 100), it.limited("reps", 100), it.limited("date", 100),
        it.limited("group", 50))
}

private fun sessionDay(o: JSONObject): String {
    val day = o.limited("day", 10)
    require(runCatching { java.time.LocalDate.parse(day) }.isSuccess) { "Data sessione non valida" }
    return day
}
private fun decodeCompletedWorkouts(root: JSONObject): List<CompletedWorkout> =
    (root.optJSONArray("completedWorkouts") ?: JSONArray()).objects(20000).map { o ->
        val id = o.limited("id", 120)
        val name = o.limited("planName", 250)
        val start = o.optLong("startedAt", 0L)
        val end = o.optLong("endedAt", 0L)
        val elapsed = o.optLong("elapsedMillis", -1L)
        require(id.isNotBlank() && name.isNotBlank() && start > 0L && end > 0L &&
            elapsed in 0L..MAX_WORKOUT_MILLIS) { "Sessione non valida" }
        CompletedWorkout(id, name, sessionDay(o), start, end, elapsed)
    }.distinctBy { it.id }

private fun decodeWorkoutClock(root: JSONObject, portable: Boolean): WorkoutClock? {
    val o = root.optJSONObject("workoutClock") ?: return null
    val id = o.limited("id", 120)
    val planId = o.limited("planId", 250)
    val name = o.limited("planName", 250)
    val startedAt = o.optLong("startedAt", 0L)
    val elapsed = o.optLong("elapsedMillis", -1L)
    require(id.isNotBlank() && name.isNotBlank() && startedAt > 0L &&
        elapsed in 0L..MAX_WORKOUT_MILLIS) { "Cronometro non valido" }
    val clock = WorkoutClock(id, planId, name, sessionDay(o), startedAt, elapsed,
        o.optLong("runningSinceWall", 0L).coerceAtLeast(0L),
        o.optLong("runningSinceElapsed", 0L).coerceAtLeast(0L),
        o.optInt("runningBootCount", -1))
    // Backups are portable snapshots. Never restart someone else's live timer
    // or compare their monotonic clock against the current phone's boot.
    return if (portable) clock.copy(runningSinceWall = 0L, runningSinceElapsed = 0L, runningBootCount = -1)
        else clock
}

private fun parseWorkoutImport(raw: String): ImportPreview {
    val root = JSONObject(raw.removePrefix("\uFEFF"))
    if (root.optInt("version") == 13 && root.optJSONArray("historyEntries") != null) {
        val restoredPlans = root.getJSONArray("workouts").objects(500).map { decodeWorkoutPlan(it, true) }
        require(restoredPlans.isNotEmpty()) { "Il backup non contiene schede" }
        require(restoredPlans.map { it.id }.distinct().size == restoredPlans.size) { "Identificativi scheda duplicati" }
        restoredPlans.forEach { plan ->
            require(plan.exercises.map { it.id }.distinct().size == plan.exercises.size) { "Identificativi esercizio duplicati" }
        }
        val archived = root.getJSONArray("catalog").objects(4000).map { decodeWorkoutExercise(it, true) }
        val history = decodeHistoryEntries(root.getJSONArray("historyEntries"))
        val restored = WorkoutData(restoredPlans, root.stringValue("active", restoredPlans.first().id), archived, history,
            decodeCompletedWorkouts(root), decodeWorkoutClock(root, portable = true), root.optBoolean("autoRest", false), readNutrition(root))
        return ImportPreview(restoredPlans, history, archived, restored, restored.nutrition)
    }
    val plans = root.getJSONArray("workouts").objects(100).map { decodeWorkoutPlan(it, false) }
    require(plans.isNotEmpty()) { "Il JSON non contiene schede" }
    require(plans.sumOf { p -> p.exercises.sumOf { it.sets.size } } <= 10000) { "Troppe serie nel file" }
    val byName = plans.flatMap { it.exercises }.associateBy { normalizedName(it.name) }
    // A Gym Tracker export uses a history object keyed by lower-case exercise name.
    // A BODYBUILDING PRO export instead has an exact list of dated records.
    val storedHistory = root.optJSONArray("historyEntries")
    val importedHistory = if (storedHistory != null) decodeHistoryEntries(storedHistory) else buildList {
        val history = root.optJSONObject("history")
        if (history != null) {
            val keys = history.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val name = byName[normalizedName(key)]?.name ?: key.take(250)
                history.getJSONArray(key).objects(20000).forEach { row ->
                    val weight = row.limited("weight", 50)
                    val reps = row.limited("reps", 50)
                    add(LogEntry(name, if (weight.isBlank()) "—" else "$weight kg",
                        if (reps.isBlank()) "" else "$reps reps", row.limited("date", 100),
                        byName[normalizedName(name)]?.group.orEmpty()))
                }
                require(size <= 20000) { "Storico troppo grande" }
            }
        }
    }
    val extra = root.optJSONArray("catalog")?.objects(4000)?.map { decodeWorkoutExercise(it, false).template() } ?: emptyList()
    val legacyNutrition = runCatching { importLegacyNutrition(root) }
    return ImportPreview(plans, importedHistory, extra, nutrition = legacyNutrition.getOrDefault(NutritionData()),
        nutritionImportWarning = legacyNutrition.isFailure)
}

private fun readWorkoutFile(ctx: Context, uri: android.net.Uri): ImportPreview {
    val stream = ctx.contentResolver.openInputStream(uri) ?: error("Impossibile aprire il file")
    val bytes = stream.use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (n == 0) continue
            require(out.size() + n <= 10_000_000) { "Il file supera 10 MB" }
            out.write(buffer, 0, n)
        }
        out.toByteArray()
    }
    return parseWorkoutImport(bytes.toString(Charsets.UTF_8))
}

private class WorkoutStore(context: Context) {
    private val prefs = context.getSharedPreferences("bbpro", Context.MODE_PRIVATE)
    // Keep the existing preference key and compatible JSON version.
    private val key = "workout_data_v13"
    val bootCount: Int = runCatching {
        android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, -1)
    }.getOrDefault(-1)
    var data by mutableStateOf(load())
        private set
    val active: WorkoutPlan get() = data.plans.firstOrNull { it.id == data.active } ?: data.plans.first()
    private fun load(): WorkoutData {
        val saved = prefs.getString(key, null)
        if (!saved.isNullOrBlank()) {
            try {
                val root = JSONObject(saved)
                val plans = root.getJSONArray("workouts").objects(500).map { decodeWorkoutPlan(it, true) }
                require(plans.isNotEmpty())
                val catalog = root.getJSONArray("catalog").objects(4000).map { decodeWorkoutExercise(it, true) }
                return WorkoutData(plans, root.stringValue("active", plans.first().id), completeCatalog(catalog),
                    decodeHistoryEntries(root.getJSONArray("historyEntries")),
                    decodeCompletedWorkouts(root), decodeWorkoutClock(root, portable = false), root.optBoolean("autoRest", false), readNutrition(root))
            } catch (_: Exception) {
                // Keep a copy of a damaged state rather than silently deleting it.
                prefs.edit().putString("workout_data_v13_recovery", saved).apply()
            }
        }
        val legacyRoutine = decodeExercises(prefs.getString("routines", DEFAULT_ROUTINE) ?: DEFAULT_ROUTINE).map(::fromBasic)
        val plan = WorkoutPlan(name = prefs.getString("routine_name", "Scheda A - Upper Body") ?: "Scheda A - Upper Body",
            exercises = legacyRoutine)
        val legacyCatalog = decodeExercises(prefs.getString("exercise_catalog", "") ?: "").map(::fromBasic)
        return WorkoutData(listOf(plan), plan.id, completeCatalog((legacyCatalog + legacyRoutine.map { it.template() } + originalBaseCatalog()).uniqueNames()),
            decodeLogs(prefs.getString("logs", "") ?: ""))
    }
    private fun save(next: WorkoutData) {
        data = next
        prefs.edit().putString(key, next.json().toString()).apply()
    }
    fun checkpoint() { save(data) }
    fun select(id: String) {
        if (data.plans.any { it.id == id }) save(data.copy(active = id))
    }
    fun replacePlan(plan: WorkoutPlan) {
        if (data.plans.any { it.id == plan.id }) save(data.copy(plans = data.plans.map { if (it.id == plan.id) plan else it }))
    }
    fun editExercise(id: String, transform: (WorkoutExercise) -> WorkoutExercise) {
        val p = active
        replacePlan(p.copy(exercises = p.exercises.map { if (it.id == id) transform(it) else it }))
    }
    fun create(name: String, day: String) {
        val p = WorkoutPlan(name = name.trim().take(250), day = day.trim().take(100))
        save(data.copy(plans = data.plans + p, active = p.id))
    }
    fun duplicate() {
        val copy = active.copy(id = newId(), name = (active.name + " (copia)").take(250),
            exercises = active.exercises.map { it.newSession().copy(id = newId()) })
        save(data.copy(plans = data.plans + copy, active = copy.id))
    }
    fun deletePlan() {
        val remaining = data.plans.filterNot { it.id == active.id }.ifEmpty { listOf(WorkoutPlan(name = "Nuova scheda")) }
        save(data.copy(plans = remaining, active = remaining.first().id))
    }
    fun newSession() {
        if (data.workoutClock != null) return
        replacePlan(active.copy(exercises = active.exercises.map { it.newSession() }))
    }
    fun addExercise(exercise: Exercise): Boolean {
        val p = active
        if (p.exercises.any { normalizedName(it.name) == normalizedName(exercise.name) }) return false
        val template = data.catalog.firstOrNull { normalizedName(it.name) == normalizedName(exercise.name) } ?: fromBasic(exercise)
        val new = template.template()
        save(data.copy(plans = data.plans.map { if (it.id == p.id) p.copy(exercises = p.exercises + new) else it },
            catalog = (data.catalog + template.template()).uniqueNames()))
        return true
    }
    fun editVideo(id: String, video: String) {
        val url = safeHttps(video) ?: ""
        val p = active
        val e = p.exercises.firstOrNull { it.id == id } ?: return
        val changed = e.copy(video = url)
        save(data.copy(plans = data.plans.map { if (it.id == p.id) p.copy(exercises = p.exercises.map { x -> if (x.id == id) changed else x }) else it },
            catalog = (listOf(changed.template()) + data.catalog).uniqueNames()))
    }
    fun removeExercise(id: String) { replacePlan(active.copy(exercises = active.exercises.filterNot { it.id == id })) }
    fun moveExercise(id: String, delta: Int) {
        val p = active
        val index = p.exercises.indexOfFirst { it.id == id }
        val to = index + delta
        if (index < 0 || to !in p.exercises.indices) return
        val changed = p.exercises.toMutableList()
        val e = changed.removeAt(index)
        changed.add(to, e)
        replacePlan(p.copy(exercises = changed))
    }
    fun updateSet(id: String, index: Int, change: (WorkoutSet) -> WorkoutSet) {
        editExercise(id) { e -> e.copy(sets = e.sets.mapIndexed { i, row -> if (i == index) change(row) else row }) }
    }
    // True only on first confirmed registration, not on re-checks or imports.
    fun finishSet(id: String, index: Int, checked: Boolean): Boolean {
        val p = active
        val e = p.exercises.firstOrNull { it.id == id } ?: return false
        val old = e.sets.getOrNull(index) ?: return false
        if (checked == old.done || (checked && old.reps.isBlank())) return false
        val shouldLog = checked && !old.logged
        val row = old.copy(done = checked, logged = old.logged || checked)
        val nextPlan = p.copy(exercises = p.exercises.map { if (it.id == id) it.copy(sets = it.sets.mapIndexed { i, r -> if (i == index) row else r }) else it })
        val updatedHistory = if (shouldLog) data.history + makeLog(e.name, old.weight, old.reps, e.group) else data.history
        save(data.copy(plans = data.plans.map { if (it.id == p.id) nextPlan else it }, history = updatedHistory))
        return shouldLog
    }
    private fun makeLog(name: String, weight: String, reps: String, group: String): LogEntry {
        val date = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).format(Date())
        return LogEntry(name, if (weight.isBlank()) "—" else "${weight.trim()} kg", "${reps.trim()} reps", date, group)
    }
    fun log(name: String, weight: String, reps: String) {
        val group = (data.plans.flatMap { it.exercises } + data.catalog)
            .firstOrNull { normalizedName(it.name) == normalizedName(name) }?.group
            ?: inferMuscle(name).group
        save(data.copy(history = data.history + makeLog(name, weight, reps, group)))
    }
    fun setAutoRest(enabled: Boolean) {
        if (enabled != data.autoRest) save(data.copy(autoRest = enabled))
    }

    fun startWorkout() {
        if (data.workoutClock != null) return
        val now = System.currentTimeMillis()
        val plan = active
        val clock = WorkoutClock(newId(), plan.id, plan.name, java.time.LocalDate.now().toString(), now,
            runningSinceWall = now, runningSinceElapsed = SystemClock.elapsedRealtime(), runningBootCount = bootCount)
        save(data.copy(workoutClock = clock))
    }

    fun pauseWorkout() {
        val clock = data.workoutClock ?: return
        if (!clock.running) return
        save(data.copy(workoutClock = clock.pausedAt(System.currentTimeMillis(), SystemClock.elapsedRealtime(), bootCount)))
    }

    fun resumeWorkout() {
        val clock = data.workoutClock ?: return
        if (clock.running) return
        save(data.copy(workoutClock = clock.copy(runningSinceWall = System.currentTimeMillis(),
            runningSinceElapsed = SystemClock.elapsedRealtime(), runningBootCount = bootCount)))
    }

    fun finishWorkout() {
        val clock = data.workoutClock ?: return
        val now = System.currentTimeMillis()
        val record = CompletedWorkout(clock.id, clock.planName, clock.day, clock.startedAt, now,
            clock.elapsedAt(now, SystemClock.elapsedRealtime(), bootCount))
        val completed = (data.completedWorkouts + record).distinctBy { it.id }
        require(completed.size <= 20000) { "Troppe sessioni salvate" }
        save(data.copy(completedWorkouts = completed, workoutClock = null))
    }
    fun import(preview: ImportPreview) {
        // Each confirmed import adds independently editable copies. The old
        // routine, edits and history are never replaced by an import.
        require(data.plans.size + preview.plans.size <= 500) { "Troppe schede" }
        val added = preview.plans.map { p -> p.copy(id = newId(), exercises = p.exercises.map { it.copy(id = newId()) }) }
        val templates = (preview.extraCatalog + added.flatMap { it.exercises }.map { it.template() })
        val history = (data.history + preview.history).distinctBy {
            listOf(normalizedName(it.exercise), it.kg, it.reps, it.date)
        }.sortedBy { logDateMillis(it.date) }
        require(history.size <= 20000) { "Storico troppo grande" }
        val completed = (data.completedWorkouts + preview.backup?.completedWorkouts.orEmpty()).distinctBy { it.id }
        require(completed.size <= 20000) { "Troppe sessioni salvate" }
        // Adding a backup keeps the current running/paused session and settings.
        save(data.copy(plans = data.plans + added, active = added.first().id,
            catalog = completeCatalog((templates + data.catalog).uniqueNames()), history = history, completedWorkouts = completed,
            nutrition = mergeNutrition(data.nutrition, preview.nutrition)))
    }
    fun editNutrition(next: NutritionData) {
        require(next.foods.size <= 3000 && next.diary.size <= 15000 && next.plans.size <= 250 &&
            next.plans.all { it.portions.size <= 200 }) { "Archivio alimentare troppo grande" }
        save(data.copy(nutrition = next.copy(scans = compactScans(next.scans, next.diary))))
    }
    fun exportText(): String {
        val clock = data.workoutClock?.pausedAt(System.currentTimeMillis(), SystemClock.elapsedRealtime(), bootCount)
        return data.copy(workoutClock = clock).json().toString(2)
    }
    fun restore(backup: WorkoutData) {
        val activeId = backup.active.takeIf { id -> backup.plans.any { it.id == id } } ?: backup.plans.first().id
        val next = backup.copy(active = activeId, catalog = completeCatalog(backup.catalog), workoutClock = backup.workoutClock?.copy(
            runningSinceWall = 0L, runningSinceElapsed = 0L, runningBootCount = -1))
        val ok = prefs.edit().remove("routines").remove("routine_name").remove("logs")
            .remove("exercise_catalog").remove("workout_data_v13_recovery").putString(key, next.json().toString()).commit()
        check(ok) { "Impossibile salvare il backup nel telefono" }
        data = next
    }
    fun clearAll() {
        val clean = WorkoutPlan(name = "Nuova scheda")
        val next = WorkoutData(listOf(clean), clean.id, baseCatalog(), emptyList())
        // Clear old 1.1/1.2 preferences too, preventing a migration from
        // resurrecting erased loads and routines on the next launch.
        val ok = prefs.edit().clear().putString(key, next.json().toString()).commit()
        check(ok) { "Impossibile completare il ripristino" }
        data = next
    }
}
private fun logDateMillis(value: String): Long {
    return runCatching { java.time.Instant.parse(value).toEpochMilli() }.getOrElse {
        runCatching { SimpleDateFormat("dd/MM/yyyy", Locale.ITALY).parse(value)?.time ?: 0L }.getOrDefault(0L)
    }
}
private fun displayLogDate(value: String): String {
    return runCatching {
        val source = java.time.Instant.parse(value)
        java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.ITALY)
            .withZone(java.time.ZoneId.systemDefault()).format(source)
    }.getOrDefault(value)
}

// --- Detailed workout screens ---
private var muscleBitmap: androidx.compose.ui.graphics.ImageBitmap? = null

@Composable
private fun MusclePicture(tile: Int, modifier: Modifier = Modifier.size(64.dp)) {
    val ctx = LocalContext.current
    val atlas = remember(ctx) {
        val id = ctx.resources.getIdentifier("muscle_atlas", "drawable", ctx.packageName)
        muscleBitmap ?: (if (id != 0) BitmapFactory.decodeResource(ctx.resources, id)?.asImageBitmap() else null).also { muscleBitmap = it }
    }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(PanelLight), contentAlignment = Alignment.Center) {
        if (atlas != null && tile in 0..11) {
            val w = atlas.width / 4
            val h = atlas.height / 3
            val painter = remember(atlas, tile) {
                BitmapPainter(atlas, srcOffset = IntOffset(tile % 4 * w, tile / 4 * h), srcSize = IntSize(w, h))
            }
            Image(painter, contentDescription = "Illustrazione del gruppo muscolare", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        } else Icon(Icons.Default.FitnessCenter, null, tint = Gold, modifier = Modifier.size(28.dp))
    }
}

@Composable
private fun PlanNameDialog(initialName: String, initialDay: String, isNew: Boolean, dismiss: () -> Unit, save: (String, String) -> Unit) {
    var name by remember { mutableStateOf(initialName) }
    var day by remember { mutableStateOf(initialDay) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(if (isNew) "Nuova scheda" else "Modifica scheda") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it.take(250) }, label = { Text("Nome scheda") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(day, { day = it.take(100) }, label = { Text("Giorno (facoltativo)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            }
        }, confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { save(name.trim(), day.trim()); dismiss() }) { Text("Salva") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Annulla") } })
}

@Composable
private fun WorkoutPlansScreen(
    store: WorkoutStore, timer: RestSnapshot, onBrowse: () -> Unit,
    onPdf: () -> Unit, onImport: () -> Unit, onBackup: () -> Unit,
    onStartRest: (Int) -> Unit, onAutoRest: (Int) -> Unit, onViewCalendar: () -> Unit,
    onOpenTimer: () -> Unit, onErase: () -> Unit
) {
    val state = store.data
    val plan = store.active
    var selectPlan by remember { mutableStateOf(false) }
    var create by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    var resetSession by remember { mutableStateOf(false) }
    var deletePlan by remember { mutableStateOf(false) }
    var erase by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    val total = plan.exercises.sumOf { it.sets.size }
    val completed = plan.exercises.sumOf { e -> e.sets.count { it.done } }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Allenamenti", color = White, fontSize = 29.sp, fontWeight = FontWeight.Black)
                    Text("${state.plans.size} schede salvate sul telefono", color = Muted, fontSize = 13.sp)
                }
                OutlinedButton(onClick = { settings = true }) {
                    Icon(Icons.Default.Settings, "Gestisci backup e dati personali", tint = Gold, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp)); Text("Dati")
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GoldButton("Importa JSON", Icons.Default.List, onImport, Modifier.weight(1f))
                OutlinedButton(onClick = { create = true }, modifier = Modifier.weight(1f).heightIn(min = 52.dp), shape = RoundedCornerShape(13.dp)) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(5.dp)); Text("Nuova scheda")
                }
            }
        }
        item {
            ProCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().clickable { selectPlan = true }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(plan.day.ifBlank { "SCHEDA ATTIVA" }, color = Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(plan.name, color = White, fontSize = 19.sp, fontWeight = FontWeight.Bold, lineHeight = 24.sp)
                    }
                    Icon(Icons.Default.ExpandMore, "Scegli scheda", tint = Gold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Metric("Esercizi", plan.exercises.size.toString(), Modifier.weight(1f))
                    Metric("Serie completate", "$completed/$total", Modifier.weight(1f))
                }
                if (total > 0) {
                    LinearProgressIndicator(progress = completed.toFloat() / total, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        color = Gold, trackColor = Line)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { edit = true }) { Text("Modifica") }
                    TextButton(onClick = { store.duplicate() }) { Text("Duplica") }
                    IconButton(onClick = { deletePlan = true }) { Icon(Icons.Default.Delete, "Elimina scheda", tint = Muted) }
                }
                if (total > 0) {
                    OutlinedButton(onClick = { resetSession = true }, enabled = state.workoutClock == null,
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Nuova sessione")
                    }
                    if (state.workoutClock != null) Text("Termina l’allenamento cronometrato prima di azzerare le serie.", color = Muted, fontSize = 11.sp)
                    TextButton(onClick = onPdf, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.PictureAsPdf, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Esporta scheda in PDF")
                    }
                }
            }
        }
        item { WorkoutClockCard(store, onViewCalendar) }
        item { AutoRestCard(state.autoRest, store::setAutoRest) }
        if (timer.running || timer.paused) item {
            Surface(onClick = onOpenTimer, color = Gold.copy(alpha = .12f), shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Timer, null, tint = Gold); Spacer(Modifier.width(9.dp))
                    Text(if (timer.running) "Recupero in corso" else "Recupero in pausa", color = White, modifier = Modifier.weight(1f))
                    Text(formatTime(timer.remainingSeconds), color = Gold, fontSize = 23.sp, fontWeight = FontWeight.Black)
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Esercizi", modifier = Modifier.weight(1f), color = White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = onBrowse) { Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp)); Text("Aggiungi esercizio") }
            }
        }
        if (plan.exercises.isEmpty()) item {
            EmptyCard(Icons.Default.FitnessCenter, "Scheda vuota", "Importa il tuo JSON o aggiungi gli esercizi dall’archivio.")
        }
        items(plan.exercises, key = { it.id }) { ex ->
            DetailedExerciseCard(ex, timer.running, { onStartRest(ex.rest) },
                onSetEdit = { i, change -> store.updateSet(ex.id, i, change) },
                onMark = { i, done ->
                    val newlyRecorded = store.finishSet(ex.id, i, done)
                    if (newlyRecorded && store.data.autoRest) onAutoRest(ex.rest)
                },
                onAddSet = { store.editExercise(ex.id) { e -> if (e.sets.size >= 100) e else e.copy(sets = e.sets + WorkoutSet()) } },
                onRemoveSet = { i -> store.editExercise(ex.id) { e -> if (e.sets.size <= 1) e else e.copy(sets = e.sets.filterIndexed { k, _ -> k != i }) } },
                onMove = { d -> store.moveExercise(ex.id, d) },
                onDelete = { store.removeExercise(ex.id) },
                onChangeVideo = { url -> store.editVideo(ex.id, url) },
                onDetails = { target, note, rest -> store.editExercise(ex.id) { it.copy(target = target, note = note, rest = rest) } })
        }
    }
    if (selectPlan) AlertDialog(onDismissRequest = { selectPlan = false }, title = { Text("Scegli allenamento") },
        text = {
            LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                items(state.plans, key = { it.id }) { p ->
                    Surface(onClick = { store.select(p.id); selectPlan = false }, shape = RoundedCornerShape(12.dp),
                        color = if (p.id == plan.id) Gold.copy(alpha = .12f) else PanelLight, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(p.day.ifBlank { "Scheda" }, color = Gold, fontSize = 11.sp)
                            Text(p.name, color = White, fontWeight = FontWeight.Bold)
                            Text("${p.exercises.size} esercizi", color = Muted, fontSize = 12.sp)
                        }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { selectPlan = false }) { Text("Chiudi") } })
    if (create) PlanNameDialog("", "", true, { create = false }, store::create)
    if (edit) PlanNameDialog(plan.name, plan.day, false, { edit = false }) { name, day -> store.replacePlan(plan.copy(name = name, day = day)) }
    if (resetSession) AlertDialog(onDismissRequest = { resetSession = false }, title = { Text("Iniziare una nuova sessione?") },
        text = { Text("Le spunte vengono azzerate. I carichi e le ripetizioni restano come riferimento e lo storico non viene cancellato.") },
        confirmButton = { TextButton(onClick = { store.newSession(); resetSession = false }) { Text("Nuova sessione") } },
        dismissButton = { TextButton(onClick = { resetSession = false }) { Text("Annulla") } })
    if (deletePlan) AlertDialog(onDismissRequest = { deletePlan = false }, title = { Text("Eliminare questa scheda?") },
        text = { Text("La scheda e le serie correnti vengono rimosse. Gli esercizi nell’archivio e i risultati già registrati restano disponibili.") },
        confirmButton = { TextButton(onClick = { store.deletePlan(); deletePlan = false }) { Text("Elimina", color = Red) } },
        dismissButton = { TextButton(onClick = { deletePlan = false }) { Text("Annulla") } })
    if (settings) AlertDialog(onDismissRequest = { settings = false }, title = { Text("Impostazioni e dati") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Recupero automatico", color = White, fontWeight = FontWeight.Bold)
                        Text("Avvia alla registrazione della serie", color = Muted, fontSize = 12.sp)
                    }
                    Switch(checked = state.autoRest, onCheckedChange = store::setAutoRest)
                }
                Separator()
                Text("Conserva il backup in una cartella o un servizio esterno al telefono. Include anche sessioni, impostazioni, archivio alimenti, diario e piani alimentari.")
                GoldButton("Esporta backup JSON", Icons.Default.Check, { settings = false; onBackup() }, Modifier.fillMaxWidth())
                OutlinedButton(onClick = { settings = false; onImport() }, modifier = Modifier.fillMaxWidth()) { Text("Importa / ripristina JSON") }
                Separator()
                TextButton(onClick = { settings = false; erase = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Delete, null, tint = Red); Spacer(Modifier.width(8.dp))
                    Text("Cancella tutti i dati personali", color = Red)
                }
            }
        }, confirmButton = { TextButton(onClick = { settings = false }) { Text("Chiudi") } })
    if (erase) {
        var accept by remember { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { erase = false }, title = { Text("Ripristinare l’app?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Cancella definitivamente tutte le schede, gli esercizi personalizzati, i carichi, le serie, lo storico, le sessioni, il diario alimentare, le foto dei pasti, gli alimenti, i piani e la configurazione del servizio IA salvati nell’app. Il recupero automatico torna disattivato. Rimarranno l’archivio di base, le immagini e il timer. I file JSON/PDF già esportati non verranno eliminati.")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = accept, onCheckedChange = { accept = it })
                        Text("Ho un backup o accetto di perdere i dati.", modifier = Modifier.weight(1f))
                    }
                }
            }, confirmButton = { TextButton(enabled = accept, onClick = { erase = false; onErase() }) { Text("Cancella definitivamente", color = Red) } },
            dismissButton = { TextButton(onClick = { erase = false }) { Text("Annulla") } })
    }
}

@Composable
private fun DetailedExerciseCard(
    ex: WorkoutExercise, timerRunning: Boolean, onStart: () -> Unit,
    onSetEdit: (Int, (WorkoutSet) -> WorkoutSet) -> Unit, onMark: (Int, Boolean) -> Unit,
    onAddSet: () -> Unit, onRemoveSet: (Int) -> Unit, onMove: (Int) -> Unit,
    onDelete: () -> Unit, onChangeVideo: (String) -> Unit,
    onDetails: (String, String, Int) -> Unit
) {
    var expanded by remember(ex.id) { mutableStateOf(false) }
    var showImage by remember { mutableStateOf(false) }
    var showVideo by remember { mutableStateOf(false) }
    var editVideo by remember { mutableStateOf(false) }
    var editDetails by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf(false) }
    var removeSet by remember { mutableStateOf<Int?>(null) }
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = Panel, border = BorderStroke(1.dp, Line)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clickable { showImage = true }) { MusclePicture(ex.tile) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f).clickable { expanded = !expanded }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(ex.name, color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold, lineHeight = 20.sp)
                    Text(ex.focus, color = Gold, fontSize = 12.sp)
                    Text("${ex.sets.count { it.done }}/${ex.sets.size} serie · rec. ${formatTime(ex.rest)}", color = Muted, fontSize = 12.sp)
                }
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, if (expanded) "Comprimi" else "Apri serie", tint = Gold)
                }
            }
            if (expanded) {
                Separator()
                if (ex.note.isNotBlank()) Text(ex.note, color = Muted, fontSize = 13.sp, lineHeight = 18.sp)
                else Text("Obiettivo: ${ex.target} rip.", color = Muted, fontSize = 13.sp)
                if (ex.video.isNotBlank()) {
                    OutlinedButton(onClick = { showVideo = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Default.PlayArrow, null, tint = Gold, modifier = Modifier.size(23.dp)); Spacer(Modifier.width(8.dp))
                        Text("Video dimostrativo", color = Gold)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Serie", fontSize = 11.sp, color = Muted, modifier = Modifier.width(27.dp))
                    Text("Carico (kg)", fontSize = 11.sp, color = Muted, modifier = Modifier.weight(1f))
                    Text("Rip. / durata", fontSize = 11.sp, color = Muted, modifier = Modifier.weight(1f))
                    Text("Fatto", fontSize = 11.sp, color = Gold, modifier = Modifier.width(47.dp))
                }
                ex.sets.forEachIndexed { index, set ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (set.done) Gold.copy(alpha = .075f) else PanelLight).padding(horizontal = 4.dp, vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text((index + 1).toString(), color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
                        OutlinedTextField(set.weight, { v -> onSetEdit(index) { it.copy(weight = v.take(50)) } },
                            modifier = Modifier.weight(1f), singleLine = true,
                            placeholder = { Text("—", fontSize = 12.sp) }, enabled = !set.done,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text), textStyle = LocalTextStyle.current.copy(fontSize = 14.sp))
                        OutlinedTextField(set.reps, { v -> onSetEdit(index) { it.copy(reps = v.take(50)) } },
                            modifier = Modifier.weight(1f), singleLine = true,
                            placeholder = { Text("—", fontSize = 12.sp) }, enabled = !set.done,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text), textStyle = LocalTextStyle.current.copy(fontSize = 14.sp))
                        Checkbox(checked = set.done, enabled = set.done || set.reps.isNotBlank(), onCheckedChange = { onMark(index, it) },
                            modifier = Modifier.size(38.dp))
                    }
                }
                Text("Spunta per registrare la serie. Correzioni successive non modificano i risultati già registrati.", fontSize = 11.sp, color = Muted)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onAddSet, enabled = ex.sets.size < 100) { Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(3.dp)); Text("Aggiungi serie") }
                    TextButton(onClick = { removeSet = ex.sets.lastIndex }, enabled = ex.sets.size > 1) { Text("Rimuovi ultima") }
                }
                GoldButton(if (timerRunning) "Apri recupero" else "Avvia recupero ${formatTime(ex.rest)}",
                    Icons.Default.Timer, onStart, Modifier.fillMaxWidth())
                Separator()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    IconButton(onClick = { onMove(-1) }) { Icon(Icons.Default.KeyboardArrowUp, "Sposta sopra", tint = Muted) }
                    IconButton(onClick = { onMove(1) }) { Icon(Icons.Default.KeyboardArrowDown, "Sposta sotto", tint = Muted) }
                    IconButton(onClick = { editDetails = true }) { Icon(Icons.Default.Edit, "Modifica note e recupero", tint = Gold) }
                    IconButton(onClick = { editVideo = true }) { Icon(Icons.Default.Edit, "Modifica link video", tint = Gold) }
                    IconButton(onClick = { remove = true }) { Icon(Icons.Default.Delete, "Rimuovi esercizio", tint = Red) }
                }
            }
        }
    }
    if (showImage) AlertDialog(onDismissRequest = { showImage = false }, title = { Text(ex.focus) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MusclePicture(ex.tile, Modifier.fillMaxWidth().aspectRatio(1f))
            Text(ex.name, color = White)
            Text("Illustrazione indicativa del gruppo muscolare principale.", fontSize = 12.sp, color = Muted)
        } }, confirmButton = { TextButton(onClick = { showImage = false }) { Text("Chiudi") } })
    if (showVideo) WorkoutVideoDialog(ex.name, ex.video) { showVideo = false }
    if (editVideo) {
        var url by remember { mutableStateOf(ex.video) }
        AlertDialog(onDismissRequest = { editVideo = false }, title = { Text("Link video") },
            text = { OutlinedTextField(url, { url = it.take(2000) }, label = { Text("URL HTTPS") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(enabled = url.isBlank() || safeHttps(url) != null, onClick = { onChangeVideo(url); editVideo = false }) { Text("Salva") } },
            dismissButton = { TextButton(onClick = { editVideo = false }) { Text("Annulla") } })
    }
    if (editDetails) {
        var target by remember { mutableStateOf(ex.target) }
        var note by remember { mutableStateOf(ex.note) }
        var rest by remember { mutableStateOf(ex.rest.toString()) }
        AlertDialog(onDismissRequest = { editDetails = false }, title = { Text("Modifica esercizio") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                OutlinedTextField(target, { target = it.take(100) }, label = { Text("Ripetizioni obiettivo") })
                OutlinedTextField(note, { note = it.take(2500) }, label = { Text("Note") }, maxLines = 5)
                OutlinedTextField(rest, { rest = it.take(4) }, label = { Text("Recupero (secondi)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            } }, confirmButton = { TextButton(enabled = (rest.toIntOrNull() ?: 0) in 1..3600,
                onClick = { onDetails(target, note, rest.toInt()); editDetails = false }) { Text("Salva") } },
            dismissButton = { TextButton(onClick = { editDetails = false }) { Text("Annulla") } })
    }
    if (remove) AlertDialog(onDismissRequest = { remove = false }, title = { Text("Rimuovere l’esercizio?") },
        text = { Text("Viene rimosso dalla scheda, non dall’archivio. I risultati registrati restano nello storico.") },
        confirmButton = { TextButton(onClick = { remove = false; onDelete() }) { Text("Rimuovi", color = Red) } },
        dismissButton = { TextButton(onClick = { remove = false }) { Text("Annulla") } })
    if (removeSet != null) AlertDialog(onDismissRequest = { removeSet = null }, title = { Text("Rimuovere l’ultima serie?") },
        text = { Text("Il risultato già registrato resta nello storico.") },
        confirmButton = { TextButton(onClick = { removeSet?.let(onRemoveSet); removeSet = null }) { Text("Rimuovi", color = Red) } },
        dismissButton = { TextButton(onClick = { removeSet = null }) { Text("Annulla") } })
}

// --- Version 1.5: workout duration and training analytics ---
private fun workoutTime(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0L) / 1000L
    return String.format(Locale.ITALY, "%02d:%02d:%02d", seconds / 3600L, (seconds / 60L) % 60L, seconds % 60L)
}

@Composable
private fun workoutElapsed(clock: WorkoutClock?, bootCount: Int): Long {
    var elapsed by remember(clock, bootCount) {
        mutableLongStateOf(clock?.elapsedAt(System.currentTimeMillis(), SystemClock.elapsedRealtime(), bootCount) ?: 0L)
    }
    LaunchedEffect(clock, bootCount) {
        if (clock != null && clock.running) {
            while (true) {
                elapsed = clock.elapsedAt(System.currentTimeMillis(), SystemClock.elapsedRealtime(), bootCount)
                kotlinx.coroutines.delay(500L)
            }
        }
    }
    return elapsed
}

@Composable
private fun WorkoutClockCard(store: WorkoutStore, onFinish: () -> Unit) {
    val clock = store.data.workoutClock
    val elapsed = workoutElapsed(clock, store.bootCount)
    val ctx = LocalContext.current
    var confirmEnd by remember(clock?.id) { mutableStateOf(false) }
    ProCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Default.Timer)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Durata allenamento", color = White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(when {
                    clock == null -> "Cronometro non avviato"
                    clock.running -> "In corso · ${clock.planName}"
                    else -> "In pausa · ${clock.planName}"
                }, color = if (clock?.running == true) Gold else Muted, fontSize = 12.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(workoutTime(elapsed), color = Gold, fontWeight = FontWeight.Black, fontSize = 38.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally))
        if (clock == null) {
            GoldButton("Avvia allenamento", Icons.Default.PlayArrow, store::startWorkout, Modifier.fillMaxWidth())
            Text("Avvia il cronometro senza azzerare le serie. Per una scheda nuova usa prima Nuova sessione.",
                color = Muted, fontSize = 11.sp)
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GoldButton(if (clock.running) "Pausa" else "Riprendi",
                    if (clock.running) Icons.Default.Pause else Icons.Default.PlayArrow,
                    { if (clock.running) store.pauseWorkout() else store.resumeWorkout() },
                    Modifier.weight(1f))
                OutlinedButton(onClick = { confirmEnd = true },
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp), shape = RoundedCornerShape(13.dp)) {
                    Icon(Icons.Default.Check, null, tint = Gold, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Termina")
                }
            }
            Text("Il cronometro include i recuperi e continua anche se esci dalla schermata.", color = Muted, fontSize = 11.sp)
        }
    }
    if (confirmEnd && clock != null) AlertDialog(
        onDismissRequest = { confirmEnd = false },
        title = { Text("Terminare l’allenamento?") },
        text = { Text("La durata effettiva di ${clock.planName} verrà salvata nel calendario. Le serie e i risultati già registrati restano invariati.") },
        confirmButton = {
            TextButton(onClick = {
                confirmEnd = false
                runCatching { store.finishWorkout() }
                    .onSuccess {
                        Toast.makeText(ctx, "Allenamento salvato nel calendario", Toast.LENGTH_SHORT).show()
                        onFinish()
                    }
                    .onFailure { Toast.makeText(ctx, "Impossibile salvare la sessione", Toast.LENGTH_LONG).show() }
            }) { Text("Termina e salva") }
        },
        dismissButton = { TextButton(onClick = { confirmEnd = false }) { Text("Continua") } }
    )
}

@Composable
private fun AutoRestCard(enabled: Boolean, onChange: (Boolean) -> Unit) {
    ProCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Recupero automatico", color = White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("Avvia il recupero dell’esercizio quando registri una nuova serie.", color = Muted, fontSize = 12.sp)
            }
            Spacer(Modifier.width(10.dp))
            Switch(checked = enabled, onCheckedChange = onChange,
                modifier = Modifier.semantics { contentDescription = "Recupero automatico" })
        }
        if (enabled) Text("Non sostituisce un recupero già in corso o in pausa. Non parte se correggi una spunta già registrata.",
            color = Muted, fontSize = 11.sp)
    }
}

private data class DatedTrainingResult(
    val day: java.time.LocalDate,
    val group: String,
    val volume: Double?
)
private data class GroupVolume(val group: String, val volume: Double, val count: Int)

// Only one numeric load and one whole rep count count toward training
// tonnage. Duration, compound strings and unknown weights remain as results,
// but aren't guessed or multiplied by arbitrary factors.
private fun volumeReps(raw: String): Int? =
    raw.trim().replace(Regex("""\s*(?:reps?|rip\.?|ripetizioni)\s*$""", RegexOption.IGNORE_CASE), "")
        .trim().toIntOrNull()?.takeIf { it > 0 }

private fun trainingResult(entry: LogEntry, groupByName: Map<String, String>): DatedTrainingResult? {
    val day = progressDay(entry.date) ?: return null
    val group = entry.group.takeIf { it in muscleGroups.drop(1) }
        ?: groupByName[normalizedName(entry.exercise)]?.takeIf { it in muscleGroups.drop(1) }
        ?: inferMuscle(entry.exercise).group
    val kg = progressWeight(entry.kg)
    val reps = volumeReps(entry.reps)
    val volume = if (kg != null && reps != null) (kg * reps.toDouble()).takeIf { it.isFinite() && it <= 1e15 } else null
    return DatedTrainingResult(day, group, volume)
}

private fun volumeGroups(results: List<DatedTrainingResult>): List<GroupVolume> =
    results.filter { it.volume != null }.groupBy { it.group }.map { (name, rows) ->
        GroupVolume(name, rows.sumOf { it.volume ?: 0.0 }, rows.size)
    }.sortedWith(compareByDescending<GroupVolume> { it.volume }.thenBy { it.group })

private fun volumeLabel(value: Double): String = java.text.NumberFormat.getNumberInstance(Locale.ITALY).apply {
    maximumFractionDigits = 2
    minimumFractionDigits = 0
}.format(value) + " kg"

@Composable
private fun TrainingAnalyticsScreen(
    exercises: List<Exercise>,
    history: List<LogEntry>,
    sessions: List<CompletedWorkout>,
    onBack: () -> Unit
) {
    val today = java.time.LocalDate.now()
    val entries = remember(exercises, history) {
        val groups = exercises.associate { normalizedName(it.name) to it.muscle }
        history.mapNotNull { trainingResult(it, groups) }
    }
    val resultsByDay = remember(entries) { entries.groupBy { it.day } }
    val sessionsByDay = remember(sessions) {
        sessions.mapNotNull { record ->
            runCatching { java.time.LocalDate.parse(record.day) }.getOrNull()?.let { it to record }
        }.groupBy({ it.first }, { it.second })
    }
    var month by remember { mutableStateOf(java.time.YearMonth.from(today)) }
    var selectedDay by remember { mutableStateOf(today) }
    var allTime by remember { mutableStateOf(false) }
    val monthlyResults = remember(entries, month) { entries.filter { java.time.YearMonth.from(it.day) == month } }
    val monthlySessions = remember(sessionsByDay, month) { sessionsByDay.filterKeys { java.time.YearMonth.from(it) == month } }
    val recordedDays = monthlyResults.map { it.day }.toSet()
    val workoutDays = recordedDays + monthlySessions.keys
    val countSessions = monthlySessions.values.sumOf { it.size }
    val sessionMillis = monthlySessions.values.flatten().sumOf { it.elapsedMillis }
    val scopeResults = if (allTime) entries else monthlyResults
    val groups = remember(scopeResults) { volumeGroups(scopeResults) }
    val dayRows = resultsByDay[selectedDay].orEmpty()
    val daySessions = sessionsByDay[selectedDay].orEmpty().sortedBy { it.startedAt }
    val monthFormat = java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ITALY)
    val dayFormat = java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ITALY)
    val latestMonth = (resultsByDay.keys + sessionsByDay.keys)
        .maxOrNull()?.let { maxOf(java.time.YearMonth.from(it), java.time.YearMonth.from(today)) }
        ?: java.time.YearMonth.from(today)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            TextButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(5.dp)); Text("Progressi")
            }
            PageHeading("Calendario e volume", "Allenamenti, durata e carico totale registrato.")
        }
        item {
            ProCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(enabled = month.year > 1900 || month.monthValue > 1,
                        onClick = {
                            month = month.minusMonths(1)
                            selectedDay = month.atDay(1)
                        }) { Icon(Icons.Default.ChevronLeft, "Mese precedente", tint = Gold) }
                    Text(month.format(monthFormat).replaceFirstChar { it.titlecase(Locale.ITALY) },
                        color = White, fontWeight = FontWeight.Bold, fontSize = 19.sp,
                        modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    IconButton(enabled = month < latestMonth, onClick = {
                        month = month.plusMonths(1)
                        selectedDay = if (month == java.time.YearMonth.from(today)) today else month.atDay(1)
                    }) { Icon(Icons.Default.ChevronRight, "Mese successivo", tint = Gold) }
                }
                if (month != java.time.YearMonth.from(today)) {
                    TextButton(onClick = { month = java.time.YearMonth.from(today); selectedDay = today },
                        modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Torna a oggi") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    listOf("Lu", "Ma", "Me", "Gi", "Ve", "Sa", "Do").forEach { day ->
                        Text(day, color = Muted, fontSize = 11.sp,
                            modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
                val offset = month.atDay(1).dayOfWeek.value - 1
                val weeks = (offset + month.lengthOfMonth() + 6) / 7
                repeat(weeks) { week ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        repeat(7) { dayOfWeek ->
                            val number = week * 7 + dayOfWeek - offset + 1
                            if (number !in 1..month.lengthOfMonth()) {
                                Spacer(Modifier.weight(1f).height(42.dp))
                            } else {
                                val date = month.atDay(number)
                                val logged = resultsByDay[date].orEmpty().isNotEmpty()
                                val timed = sessionsByDay[date].orEmpty().isNotEmpty()
                                val selected = date == selectedDay
                                Surface(onClick = { selectedDay = date },
                                    modifier = Modifier.weight(1f).height(42.dp)
                                        .semantics { contentDescription = "${date.format(dayFormat)}${if (logged) ", risultati registrati" else ""}${if (timed) ", allenamento cronometrato" else ""}" },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) Gold else if (logged || timed) Gold.copy(alpha = .11f) else PanelLight,
                                    border = BorderStroke(1.dp, if (selected || date == today) Gold else Color.Transparent)) {
                                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center) {
                                        Text(number.toString(), color = if (selected) Black else White,
                                            fontWeight = if (logged || timed || selected) FontWeight.Bold else FontWeight.Normal,
                                            fontSize = 13.sp)
                                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp),
                                            modifier = Modifier.height(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            if (logged) Box(Modifier.size(5.dp).background(if (selected) Black else Gold, CircleShape))
                                            if (timed) Box(Modifier.size(5.dp).background(if (selected) Black.copy(alpha = .55f) else White, CircleShape))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(7.dp).background(Gold, CircleShape))
                    Text("Risultati", color = Muted, fontSize = 11.sp)
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.size(7.dp).background(White, CircleShape))
                    Text("Sessione cronometrata", color = Muted, fontSize = 11.sp)
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Metric("Giorni attivi nel mese", workoutDays.size.toString(), Modifier.weight(1f))
                Metric("Sessioni cronometrate", countSessions.toString(), Modifier.weight(1f))
            }
        }
        item {
            ProCard(Modifier.fillMaxWidth()) {
                SectionHeading(selectedDay.format(dayFormat).replaceFirstChar { it.titlecase(Locale.ITALY) })
                if (dayRows.isEmpty() && daySessions.isEmpty()) {
                    Text("Nessun risultato o sessione registrata.", color = Muted, fontSize = 13.sp)
                } else {
                    Text("${dayRows.size} risultati registrati · Volume ${if (dayRows.any { it.volume != null }) volumeLabel(dayRows.sumOf { it.volume ?: 0.0 }) else "—"}",
                        color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    daySessions.forEach { record ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.FitnessCenter, null, tint = Gold, modifier = Modifier.size(20.dp))
                            Text(record.planName, modifier = Modifier.weight(1f), color = White, fontSize = 13.sp)
                            Text(workoutTime(record.elapsedMillis), color = Gold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                    if (daySessions.isEmpty()) Text("Nessuna durata registrata per questa giornata.", color = Muted, fontSize = 11.sp)
                }
            }
        }
        if (countSessions > 0) item {
            ProCard(Modifier.fillMaxWidth()) {
                Text("Durata totale del mese", color = Muted, fontSize = 12.sp)
                Text(workoutTime(sessionMillis), color = Gold, fontSize = 27.sp, fontWeight = FontWeight.Black)
            }
        }
        item {
            ProCard(Modifier.fillMaxWidth()) {
                SectionHeading("Volume per gruppo muscolare")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !allTime, onClick = { allTime = false },
                        modifier = Modifier.weight(1f), label = { Text("Nel mese") })
                    FilterChip(selected = allTime, onClick = { allTime = true },
                        modifier = Modifier.weight(1f), label = { Text("Tutto lo storico") })
                }
                val totalVolume = groups.sumOf { it.volume }
                val maxVolume = groups.maxOfOrNull { it.volume }?.coerceAtLeast(1.0) ?: 1.0
                Text(if (groups.isEmpty()) "—" else volumeLabel(totalVolume), color = Gold, fontSize = 30.sp, fontWeight = FontWeight.Black)
                Text("Carico registrato × ripetizioni", color = Muted, fontSize = 12.sp)
                if (groups.isEmpty()) {
                    Text("Non ci sono ancora risultati con carico e ripetizioni numerici per questo periodo.", color = Muted, fontSize = 13.sp)
                } else groups.forEach { group ->
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(group.group, color = White, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                                modifier = Modifier.weight(1f))
                            Text(volumeLabel(group.volume), color = Gold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        LinearProgressIndicator(progress = (group.volume / maxVolume).toFloat().coerceIn(0f, 1f),
                            modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape), color = Gold, trackColor = Line)
                        Text("${group.count} risultati con valori numerici", color = Muted, fontSize = 11.sp)
                    }
                }
                val skipped = scopeResults.count { it.volume == null }
                if (skipped > 0) Text("$skipped risultati senza carico o ripetizioni numerici singoli esclusi dal volume.", color = Muted, fontSize = 11.sp)
                if (history.size > entries.size) Text("${history.size - entries.size} risultati senza data valida non inclusi nel calendario o volume.", color = Muted, fontSize = 11.sp)
                Text("Ogni risultato è attribuito al gruppo principale. Il carico inserito non viene raddoppiato per manubri o esercizi unilaterali.",
                    color = Muted, fontSize = 11.sp)
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

// --- Nutrition UI (version 2.0) ---
private fun nutritionLabel(value: Double): String = java.text.NumberFormat.getNumberInstance(Locale.ITALY).apply {
    maximumFractionDigits = 2
    minimumFractionDigits = 0
}.format(value)
private fun editableNumber(value: Double): String = java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
private val proteinColor = Color(0xFF8DBBFF)
private val carbsColor = Color(0xFFE2B954)
private val fatColor = Color(0xFF83D9AE)

@Composable
private fun NutritionTotalCard(values: NutritionValues, count: Int, heading: String) {
    ProCard(Modifier.fillMaxWidth()) {
        Text(heading, color = Muted, fontSize = 13.sp)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(if (count > 0) nutritionLabel(values.kcal) else "—", color = Gold, fontSize = 34.sp, fontWeight = FontWeight.Black)
            Text("kcal", color = Muted, fontSize = 15.sp, modifier = Modifier.padding(bottom = 5.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            NutritionMacro("Proteine", values.protein, count, proteinColor, Modifier.weight(1f))
            NutritionMacro("Carboidrati", values.carbs, count, carbsColor, Modifier.weight(1f))
            NutritionMacro("Grassi", values.fat, count, fatColor, Modifier.weight(1f))
        }
        if (count == 0) Text("Nessuna porzione registrata.", color = Muted, fontSize = 12.sp)
        else Text("$count porzioni · valori calcolati dai dati inseriti", color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun NutritionConsistencyWarning(values: NutritionValues) {
    if (!nutritionEnergyMismatch(values)) return
    Surface(color = PanelLight, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, GoldDark)) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Verifica i valori nutrizionali", color = Gold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text("Energia indicata: " + nutritionLabel(values.kcal) + " kcal · dai macro: circa " +
                nutritionLabel(nutritionMacroEnergy(values)) + " kcal.", color = White, fontSize = 12.sp)
            Text("La differenza può dipendere da fibre, altri componenti o arrotondamenti. Puoi mantenere i valori originali.",
                color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun NutritionMacro(label: String, value: Double, count: Int, tint: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(PanelLight).padding(9.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(if (count > 0) "${nutritionLabel(value)} g" else "—", color = tint, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            maxLines = 2)
        Text(label, color = Muted, fontSize = 10.sp)
    }
}

@Composable
private fun NutritionFoodEditor(food: NutritionFood?, dismiss: () -> Unit, save: (NutritionFood) -> Unit) {
    var name by remember(food?.id) { mutableStateOf(food?.name.orEmpty()) }
    var unit by remember(food?.id) { mutableStateOf(food?.unit ?: "g") }
    var kcal by remember(food?.id) { mutableStateOf(food?.per100?.kcal?.let(::editableNumber).orEmpty()) }
    var protein by remember(food?.id) { mutableStateOf(food?.per100?.protein?.let(::editableNumber).orEmpty()) }
    var carbs by remember(food?.id) { mutableStateOf(food?.per100?.carbs?.let(::editableNumber).orEmpty()) }
    var fat by remember(food?.id) { mutableStateOf(food?.per100?.fat?.let(::editableNumber).orEmpty()) }
    val k = nutritionNumber(kcal)
    val p = nutritionNumber(protein)
    val c = nutritionNumber(carbs)
    val f = nutritionNumber(fat)
    val valid = name.isNotBlank() && k != null && p != null && c != null && f != null
    AlertDialog(onDismissRequest = dismiss, title = { Text(if (food == null) "Nuovo alimento" else "Modifica alimento") },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(180) }, label = { Text("Nome alimento") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = unit == "g", onClick = { unit = "g" }, label = { Text("100 g") })
                    FilterChip(selected = unit == "ml", onClick = { unit = "ml" }, label = { Text("100 ml") })
                }
                Text("Inserisci i valori riportati sull’etichetta per 100 $unit. Se un valore è zero, scrivi 0.", fontSize = 12.sp, color = Muted)
                NutritionNumberField(kcal, { kcal = it }, "Energia (kcal)")
                NutritionNumberField(protein, { protein = it }, "Proteine (g)")
                NutritionNumberField(carbs, { carbs = it }, "Carboidrati (g)")
                NutritionNumberField(fat, { fat = it }, "Grassi (g)")
                if (k != null && p != null && c != null && f != null) NutritionConsistencyWarning(NutritionValues(k, p, c, f))
                if (food != null) Text("Lo storico e i modelli già salvati conservano i valori originali.", color = Muted, fontSize = 11.sp)
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = {
            if (k != null && p != null && c != null && f != null) {
                save(NutritionFood(food?.id ?: newId(), name.trim(), unit, NutritionValues(k, p, c, f)))
            }
        }) { Text("Salva") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Annulla") } })
}

@Composable
private fun NutritionNumberField(value: String, change: (String) -> Unit, label: String) {
    OutlinedTextField(value, { change(it.take(18)) }, label = { Text(label) }, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
}

private data class NutritionDestination(val day: String, val meal: String, val planId: String? = null)
private data class NutritionPortionAction(val destination: NutritionDestination, val portion: NutritionPortion)

@Composable
private fun NutritionFoodPicker(
    foods: List<NutritionFood>,
    meal: String,
    dismiss: () -> Unit,
    onNewFood: () -> Unit,
    save: (NutritionFood, Double) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var amount by remember { mutableStateOf("") }
    val selection = foods.firstOrNull { it.id == selectedId }
    val matching = remember(foods, search) {
        foods.filter { normalizedName(it.name).contains(normalizedName(search)) }.sortedBy { normalizedName(it.name) }
    }
    val quantity = nutritionNumber(amount)?.takeIf { it >= 0.001 }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Aggiungi · $meal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (selection == null) {
                    OutlinedTextField(search, { search = it.take(180) }, label = { Text("Cerca alimento") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true)
                    if (matching.isEmpty()) {
                        Text("Nessun alimento trovato. Aggiungine uno con i valori dell’etichetta.", color = Muted, fontSize = 12.sp)
                    } else {
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            items(matching.take(200), key = { it.id }) { food ->
                                Surface(onClick = { selectedId = food.id; amount = "" }, modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp), color = PanelLight) {
                                    Column(Modifier.padding(10.dp)) {
                                        Text(food.name, color = White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text("${nutritionLabel(food.per100.kcal)} kcal / 100 ${food.unit}", color = Muted, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                        if (matching.size > 200) Text("Restringi la ricerca per visualizzare altri risultati.", color = Muted, fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = onNewFood, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(5.dp))
                        Text("Crea alimento")
                    }
                } else {
                    Text(selection.name, color = Gold, fontWeight = FontWeight.Bold)
                    NutritionNumberField(amount, { amount = it }, "Quantità (${selection.unit})")
                    if (quantity != null) {
                        val values = selection.per100.scaled(quantity)
                        Text("${nutritionLabel(values.kcal)} kcal · P ${nutritionLabel(values.protein)} g · C ${nutritionLabel(values.carbs)} g · G ${nutritionLabel(values.fat)} g",
                            color = Muted, fontSize = 12.sp)
                    }
                    TextButton(onClick = { selectedId = null; amount = "" }) { Text("Cambia alimento") }
                }
            }
        },
        confirmButton = { TextButton(enabled = selection != null && quantity != null, onClick = {
            if (selection != null && quantity != null) save(selection, quantity)
        }) { Text("Aggiungi") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Annulla") } })
}

@Composable
private fun NutritionPortionEditor(action: NutritionPortionAction, dismiss: () -> Unit, save: (Double) -> Unit) {
    val portion = action.portion
    var amount by remember(portion.id) { mutableStateOf(editableNumber(portion.amount)) }
    val quantity = nutritionNumber(amount)?.takeIf { it >= 0.001 }
    AlertDialog(onDismissRequest = dismiss, title = { Text(portion.food.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NutritionNumberField(amount, { amount = it }, "Quantità (${portion.food.unit})")
                if (quantity != null) Text("${nutritionLabel(portion.food.per100.scaled(quantity).kcal)} kcal", color = Gold)
            }
        }, confirmButton = { TextButton(enabled = quantity != null, onClick = { quantity?.let(save) }) { Text("Salva") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Annulla") } })
}

@Composable
private fun NutritionPlanEditor(plan: NutritionPlan?, dismiss: () -> Unit, save: (NutritionPlan) -> Unit) {
    var name by remember(plan?.id) { mutableStateOf(plan?.name.orEmpty()) }
    var notes by remember(plan?.id) { mutableStateOf(plan?.notes.orEmpty()) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(if (plan == null) "Nuovo piano" else "Modifica piano") },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(180) }, label = { Text("Nome piano") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(notes, { notes = it.take(20000) }, label = { Text("Note (facoltative)") },
                    modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 8)
                Text("Un piano è un modello modificabile. Non aggiorna il diario finché non lo aggiungi a una giornata.", color = Muted, fontSize = 12.sp)
            }
        }, confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = {
            save(NutritionPlan(plan?.id ?: newId(), name.trim(), notes.trim(), plan?.portions.orEmpty()))
        }) { Text("Salva") } }, dismissButton = { TextButton(onClick = dismiss) { Text("Annulla") } })
}

@Composable
private fun NutritionPortionRow(portion: NutritionPortion, edit: () -> Unit, remove: () -> Unit) {
    val values = portion.values()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clickable(onClick = edit).padding(vertical = 6.dp)) {
            Text(portion.food.name, color = White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text("${nutritionLabel(portion.amount)} ${portion.food.unit} · P ${nutritionLabel(values.protein)} g · C ${nutritionLabel(values.carbs)} g · G ${nutritionLabel(values.fat)} g",
                color = Muted, fontSize = 11.sp)
        }
        Text("${nutritionLabel(values.kcal)} kcal", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        IconButton(onClick = remove, modifier = Modifier.size(38.dp)) {
            Icon(Icons.Default.Delete, "Rimuovi ${portion.food.name}", tint = Muted, modifier = Modifier.size(17.dp))
        }
    }
}

@Composable
private fun NutritionMealCard(meal: String, portions: List<NutritionPortion>,
    onAdd: () -> Unit, onEdit: (NutritionPortion) -> Unit, onRemove: (NutritionPortion) -> Unit) {
    ProCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(meal, color = White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                if (portions.isNotEmpty()) Text("${nutritionLabel(portions.nutritionTotal().kcal)} kcal", color = Gold, fontSize = 12.sp)
            }
            TextButton(onClick = onAdd) {
                Icon(Icons.Default.Add, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(4.dp)); Text("Aggiungi")
            }
        }
        if (portions.isEmpty()) Text("Nessun alimento", color = Muted, fontSize = 12.sp)
        else portions.forEachIndexed { index, portion ->
            if (index != 0) Separator()
            NutritionPortionRow(portion, { onEdit(portion) }, { onRemove(portion) })
        }
    }
}

@Composable
private fun NutritionScreen(store: WorkoutStore, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val data = store.data.nutrition
    val today = java.time.LocalDate.now()
    var dayIso by rememberSaveable { mutableStateOf(today.toString()) }
    val day = runCatching { java.time.LocalDate.parse(dayIso) }.getOrDefault(today)
    var page by rememberSaveable { mutableStateOf(0) }
    var smartOpen by rememberSaveable { mutableStateOf(false) }
    var smartDay by rememberSaveable { mutableStateOf(today.toString()) }
    var smartEditId by rememberSaveable { mutableStateOf<String?>(null) }
    var scanToDelete by remember { mutableStateOf<NutritionScanRecord?>(null) }
    var search by remember { mutableStateOf("") }
    var selectedPlanId by remember { mutableStateOf<String?>(null) }
    val selectedPlan = data.plans.firstOrNull { it.id == selectedPlanId }
    var picker by remember { mutableStateOf<NutritionDestination?>(null) }
    var resumePicker by remember { mutableStateOf<NutritionDestination?>(null) }
    var showFoodEditor by remember { mutableStateOf(false) }
    var foodToEdit by remember { mutableStateOf<NutritionFood?>(null) }
    var foodToDelete by remember { mutableStateOf<NutritionFood?>(null) }
    var portionToEdit by remember { mutableStateOf<NutritionPortionAction?>(null) }
    var portionToDelete by remember { mutableStateOf<NutritionPortionAction?>(null) }
    var showPlanEditor by remember { mutableStateOf(false) }
    var planToEdit by remember { mutableStateOf<NutritionPlan?>(null) }
    var planToDelete by remember { mutableStateOf<NutritionPlan?>(null) }
    var planToApply by remember { mutableStateOf<NutritionPlan?>(null) }
    var saveDayAsPlan by remember { mutableStateOf(false) }
    var graphDays by remember { mutableIntStateOf(7) }
    var graphMetric by remember { mutableIntStateOf(0) }
    val diaryPortions = remember(data.diary, day) { data.diary.filter { it.day == day.toString() }.map { it.portion } }
    val diaryMeals = remember(diaryPortions) { diaryPortions.groupBy { it.meal } }
    val visibleFoods = remember(data.foods, search) { data.foods.filter { normalizedName(it.name).contains(normalizedName(search)) }.sortedBy { normalizedName(it.name) } }
    val dateFormat = java.time.format.DateTimeFormatter.ofPattern("EEE d MMMM yyyy", Locale.ITALY)
    androidx.activity.compose.BackHandler {
        when {
            smartOpen -> { smartOpen = false; smartEditId = null }
            page == 2 && selectedPlanId != null -> selectedPlanId = null
            page != 0 -> page = 0
            else -> onBack()
        }
    }

    fun commit(transform: (NutritionData) -> NutritionData): Boolean = runCatching {
        store.editNutrition(transform(store.data.nutrition))
        true
    }.getOrElse {
        Toast.makeText(ctx, "Impossibile salvare: controlla lo spazio disponibile e la dimensione dell’archivio.", Toast.LENGTH_LONG).show()
        false
    }
    fun addPortion(destination: NutritionDestination, portion: NutritionPortion): Boolean =
        commit { current ->
            if (destination.planId == null) current.copy(diary = current.diary + NutritionDiaryEntry(destination.day, portion))
            else current.copy(plans = current.plans.map { plan ->
                if (plan.id == destination.planId) plan.copy(portions = plan.portions + portion) else plan
            })
        }
    fun editPortion(action: NutritionPortionAction, update: (NutritionPortion) -> NutritionPortion?): Boolean =
        commit { current ->
            if (action.destination.planId == null) current.copy(diary = current.diary.mapNotNull { row ->
                if (row.portion.id != action.portion.id) row
                else update(row.portion)?.let { row.copy(portion = it) }
            }) else current.copy(plans = current.plans.map { plan ->
                if (plan.id != action.destination.planId) plan
                else plan.copy(portions = plan.portions.mapNotNull { portion ->
                    if (portion.id == action.portion.id) update(portion) else portion
                })
            })
        }

    if (smartOpen) {
        val existing = data.scans.firstOrNull { it.id == smartEditId && it.day == smartDay }
        if (smartEditId != null && existing == null) {
            LaunchedEffect(smartEditId) {
                smartOpen = false; smartEditId = null; page = 0
                Toast.makeText(ctx, "Pasto non più disponibile", Toast.LENGTH_SHORT).show()
            }
            return
        }
        SmartNutritionScreen(day = smartDay, close = { smartOpen = false; smartEditId = null; page = 0 },
            existing = existing, existingPortions = existing?.let { data.scanPortions(it) }.orEmpty()) { title, meal, source, portions, thumbnail, favorite ->
            val saved = commit { current ->
                if (existing != null) {
                    current.replaceScan(existing, title, meal, portions)
                } else {
                    val scan = NutritionScanRecord(day = smartDay, meal = meal, title = title, source = source,
                        portionIds = portions.map { it.id }, thumbnail = thumbnail)
                    val entries = portions.map { NutritionDiaryEntry(smartDay, it) }
                    val nextPlans = if (favorite) current.plans + NutritionPlan(name = title,
                        notes = smartSourceLabel(source), portions = portions.map { it.copy(id = newId()) }) else current.plans
                    current.copy(diary = current.diary + entries, plans = nextPlans, scans = current.scans + scan)
                }
            }
            if (saved) {
                dayIso = smartDay
                Toast.makeText(ctx, if (existing == null) "Pasto salvato nel diario" else "Pasto aggiornato", Toast.LENGTH_SHORT).show()
            }
            saved
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp)) {
        item {
            PageHeading("Alimentazione", "Diario personale e pasti riutilizzabili.")
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf("Diario", "Alimenti", "Piani", "Grafici").forEachIndexed { index, label ->
                    FilterChip(selected = page == index, onClick = { page = index }, label = { Text(label) })
                }
            }
        }
        when (page) {
            0 -> {
                item {
                    ProCard(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { dayIso = day.minusDays(1).toString() }, enabled = day.year > 1900) {
                                Icon(Icons.Default.ChevronLeft, "Giorno precedente", tint = Gold)
                            }
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(if (day == today) "Oggi" else day.format(dateFormat), color = White,
                                    fontWeight = FontWeight.Bold, fontSize = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                if (day == today) Text(day.format(dateFormat), color = Muted, fontSize = 11.sp)
                            }
                            IconButton(onClick = { dayIso = day.plusDays(1).toString() }, enabled = day < today) {
                                Icon(Icons.Default.ChevronRight, "Giorno successivo", tint = Gold)
                            }
                        }
                        if (day != today) TextButton(onClick = { dayIso = today.toString() }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Torna a oggi") }
                    }
                }
                item { NutritionTotalCard(diaryPortions.nutritionTotal(), diaryPortions.size, "Totale registrato") }
                item {
                    ProCard(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconTile(Icons.Default.CameraAlt)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Smart Nutrition", color = White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                Text("Foto, etichetta o codice a barre", color = Muted, fontSize = 12.sp)
                            }
                        }
                        GoldButton("Registra pasto", Icons.Default.Add, { smartDay = day.toString(); smartEditId = null; smartOpen = true }, Modifier.fillMaxWidth())
                    }
                }
                val scanCards = data.scans.filter { it.day == day.toString() }
                if (scanCards.isNotEmpty()) item { SectionHeading("Pasti acquisiti") }
                items(scanCards, key = { "scan-" + it.id }) { record ->
                    SmartScanCard(record, data.scanPortions(record),
                        edit = { smartDay = record.day; smartEditId = record.id; smartOpen = true },
                        remove = { scanToDelete = record })
                }
                item {
                    OutlinedButton(onClick = { page = 2 }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Default.List, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(7.dp))
                        Text("Usa un piano alimentare")
                    }
                }
                mealNames.forEach { meal ->
                    item(key = "nutrition-meal-$meal") {
                        val destination = NutritionDestination(day.toString(), meal)
                        NutritionMealCard(meal, diaryMeals[meal].orEmpty(),
                            onAdd = { picker = destination },
                            onEdit = { portionToEdit = NutritionPortionAction(destination, it) },
                            onRemove = { portionToDelete = NutritionPortionAction(destination, it) })
                    }
                }
                if (diaryPortions.isNotEmpty()) item {
                    OutlinedButton(onClick = { saveDayAsPlan = true; planToEdit = null; showPlanEditor = true },
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Default.Check, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text("Salva questa giornata come piano")
                    }
                }
            }
            1 -> {
                item {
                    GoldButton("Nuovo alimento", Icons.Default.Add, { foodToEdit = null; showFoodEditor = true }, Modifier.fillMaxWidth())
                }
                item {
                    OutlinedTextField(search, { search = it.take(180) }, label = { Text("Cerca alimento") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Text("${data.foods.size} alimenti personali", color = Muted, fontSize = 12.sp)
                }
                if (visibleFoods.isEmpty()) item {
                    EmptyCard(Icons.Default.RestaurantMenu, if (data.foods.isEmpty()) "Archivio vuoto" else "Nessun risultato",
                        if (data.foods.isEmpty()) "Aggiungi i tuoi alimenti dai dati nutrizionali in etichetta." else "Prova un altro nome.")
                }
                items(visibleFoods, key = { "food-${it.id}" }) { food ->
                    ProCard(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).clickable { foodToEdit = food; showFoodEditor = true }) {
                                Text(food.name, color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Text("Per 100 ${food.unit} · ${nutritionLabel(food.per100.kcal)} kcal", color = Gold, fontSize = 12.sp)
                            }
                            IconButton(onClick = { foodToEdit = food; showFoodEditor = true }) {
                                Icon(Icons.Default.Edit, "Modifica alimento", tint = Gold, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { foodToDelete = food }) {
                                Icon(Icons.Default.Delete, "Elimina alimento", tint = Muted, modifier = Modifier.size(18.dp))
                            }
                        }
                        Text("P ${nutritionLabel(food.per100.protein)} g · C ${nutritionLabel(food.per100.carbs)} g · G ${nutritionLabel(food.per100.fat)} g",
                            color = Muted, fontSize = 12.sp)
                    }
                }
            }
            2 -> {
                if (selectedPlan == null) {
                    item { GoldButton("Nuovo piano", Icons.Default.Add, { planToEdit = null; saveDayAsPlan = false; showPlanEditor = true }, Modifier.fillMaxWidth()) }
                    if (data.plans.isEmpty()) item {
                        EmptyCard(Icons.Default.List, "Nessun piano", "Crea un modello con i tuoi pasti o salva una giornata del diario.")
                    }
                    items(data.plans, key = { "nutrition-plan-${it.id}" }) { plan ->
                        Surface(onClick = { selectedPlanId = plan.id }, modifier = Modifier.fillMaxWidth(),
                            shape = Shape, color = Panel, border = BorderStroke(1.dp, Line)) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(plan.name, color = White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                    Text(if (plan.portions.isEmpty()) "Modello da compilare" else "${plan.portions.size} porzioni · ${nutritionLabel(plan.portions.nutritionTotal().kcal)} kcal",
                                        color = Muted, fontSize = 12.sp)
                                }
                                Icon(Icons.Default.ChevronRight, null, tint = Gold)
                            }
                        }
                    }
                } else {
                    val plan = selectedPlan
                    item {
                        TextButton(onClick = { selectedPlanId = null }) {
                            Icon(Icons.Default.ArrowBack, null, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)); Text("Tutti i piani")
                        }
                        ProCard(Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(plan.name, color = White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                IconButton(onClick = { planToEdit = plan; saveDayAsPlan = false; showPlanEditor = true }) {
                                    Icon(Icons.Default.Edit, "Modifica piano", tint = Gold)
                                }
                                IconButton(onClick = { planToDelete = plan }) { Icon(Icons.Default.Delete, "Elimina piano", tint = Muted) }
                            }
                            if (plan.notes.isNotBlank()) {
                                var expanded by remember(plan.id) { mutableStateOf(false) }
                                Text(plan.notes, color = Muted, fontSize = 13.sp, maxLines = if (expanded) Int.MAX_VALUE else 5,
                                    overflow = TextOverflow.Ellipsis)
                                TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Riduci note" else "Leggi note") }
                            }
                        }
                    }
                    item { NutritionTotalCard(plan.portions.nutritionTotal(), plan.portions.size, "Totale del modello") }
                    item {
                        GoldButton("Aggiungi al diario del ${day.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM", Locale.ITALY))}",
                            Icons.Default.Check, { planToApply = plan }, Modifier.fillMaxWidth(), enabled = plan.portions.isNotEmpty())
                    }
                    mealNames.forEach { meal ->
                        item(key = "nutrition-plan-${plan.id}-$meal") {
                            val destination = NutritionDestination(day.toString(), meal, plan.id)
                            NutritionMealCard(meal, plan.portions.filter { it.meal == meal },
                                onAdd = { picker = destination },
                                onEdit = { portionToEdit = NutritionPortionAction(destination, it) },
                                onRemove = { portionToDelete = NutritionPortionAction(destination, it) })
                        }
                    }
                }
            }
            3 -> {
                item {
                    ProCard(Modifier.fillMaxWidth()) {
                        SectionHeading("Andamento registrato")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = graphDays == 7, onClick = { graphDays = 7 }, label = { Text("7 giorni") })
                            FilterChip(selected = graphDays == 30, onClick = { graphDays = 30 }, label = { Text("30 giorni") })
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Energia", "Proteine", "Carboidrati", "Grassi").forEachIndexed { index, label ->
                                FilterChip(selected = graphMetric == index, onClick = { graphMetric = index }, label = { Text(label) })
                            }
                        }
                        NutritionHistoryGraph(data.diary, today, graphDays, graphMetric)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }

    scanToDelete?.let { record ->
        AlertDialog(onDismissRequest = { scanToDelete = null }, title = { Text("Eliminare il pasto?") },
            text = { Text("Verranno rimossi «" + record.title + "» e i relativi ingredienti dal diario. I totali saranno aggiornati. Gli altri pasti e i piani salvati resteranno invariati.") },
            confirmButton = { TextButton(onClick = {
                if (commit { it.deleteScan(record) }) {
                    scanToDelete = null
                    Toast.makeText(ctx, "Pasto eliminato", Toast.LENGTH_SHORT).show()
                }
            }) { Text("Elimina", color = Red) } },
            dismissButton = { TextButton(onClick = { scanToDelete = null }) { Text("Annulla") } })
    }
    picker?.let { destination -> NutritionFoodPicker(data.foods, destination.meal,
        dismiss = { picker = null },
        onNewFood = { resumePicker = destination; picker = null; foodToEdit = null; showFoodEditor = true },
        save = { food, amount ->
            if (addPortion(destination, NutritionPortion(meal = destination.meal, food = food, amount = amount))) picker = null
        }) }
    if (showFoodEditor) NutritionFoodEditor(foodToEdit, dismiss = { showFoodEditor = false; resumePicker = null }, save = { food ->
        if (commit { current -> current.copy(foods =
            if (current.foods.any { it.id == food.id }) current.foods.map { if (it.id == food.id) food else it }
            else current.foods + food) }) {
            showFoodEditor = false
            picker = resumePicker
            resumePicker = null
        }
    })
    foodToDelete?.let { food -> AlertDialog(onDismissRequest = { foodToDelete = null },
        title = { Text("Rimuovere l’alimento?") }, text = { Text("Viene eliminato dall’archivio, ma le porzioni già registrate e i modelli restano invariati.") },
        confirmButton = { TextButton(onClick = {
            if (commit { it.copy(foods = it.foods.filterNot { row -> row.id == food.id }) }) foodToDelete = null
        }) { Text("Rimuovi", color = Red) } }, dismissButton = { TextButton(onClick = { foodToDelete = null }) { Text("Annulla") } }) }
    portionToEdit?.let { action -> NutritionPortionEditor(action, { portionToEdit = null }) { amount ->
        if (editPortion(action) { it.copy(amount = amount) }) portionToEdit = null
    } }
    portionToDelete?.let { action -> AlertDialog(onDismissRequest = { portionToDelete = null },
        title = { Text("Rimuovere la porzione?") }, text = { Text(action.portion.food.name) },
        confirmButton = { TextButton(onClick = { if (editPortion(action) { null }) portionToDelete = null }) { Text("Rimuovi", color = Red) } },
        dismissButton = { TextButton(onClick = { portionToDelete = null }) { Text("Annulla") } }) }
    if (showPlanEditor) NutritionPlanEditor(planToEdit, dismiss = { showPlanEditor = false; saveDayAsPlan = false }, save = { edited ->
        val plan = if (saveDayAsPlan) edited.copy(portions = diaryPortions.map { it.copy(id = newId()) }) else edited
        if (commit { current -> current.copy(plans = if (current.plans.any { it.id == plan.id })
                current.plans.map { if (it.id == plan.id) plan else it } else current.plans + plan) }) {
            showPlanEditor = false
            saveDayAsPlan = false
            selectedPlanId = plan.id
            page = 2
        }
    })
    planToDelete?.let { plan -> AlertDialog(onDismissRequest = { planToDelete = null },
        title = { Text("Eliminare il piano?") }, text = { Text("Le porzioni già copiate nel diario restano salvate.") },
        confirmButton = { TextButton(onClick = {
            if (commit { it.copy(plans = it.plans.filterNot { row -> row.id == plan.id }) }) {
                selectedPlanId = null; planToDelete = null
            }
        }) { Text("Elimina", color = Red) } }, dismissButton = { TextButton(onClick = { planToDelete = null }) { Text("Annulla") } }) }
    planToApply?.let { plan -> AlertDialog(onDismissRequest = { planToApply = null },
        title = { Text("Aggiungere il piano al diario?") },
        text = { Text("Aggiunge ${plan.portions.size} porzioni alla data ${day.format(dateFormat)} senza cancellare quelle già presenti. Conferma solo gli alimenti effettivamente consumati; potrai modificare le quantità.") },
        confirmButton = { TextButton(onClick = {
            if (commit { current -> current.copy(diary = current.diary + plan.portions.map {
                    NutritionDiaryEntry(day.toString(), it.copy(id = newId()))
                }) }) {
                planToApply = null; page = 0
            }
        }) { Text("Aggiungi") } }, dismissButton = { TextButton(onClick = { planToApply = null }) { Text("Annulla") } }) }
}

@Composable
private fun NutritionHistoryGraph(entries: List<NutritionDiaryEntry>, today: java.time.LocalDate, days: Int, metric: Int) {
    val rows = remember(entries, today, days) {
        val byDay = entries.groupBy { it.day }
        (0 until days).map { offset ->
            val date = today.minusDays(offset.toLong())
            val portions = byDay[date.toString()].orEmpty().map { it.portion }
            date to portions.takeIf { it.isNotEmpty() }?.nutritionTotal()
        }.reversed()
    }
    fun value(total: NutritionValues): Double = when (metric) {
        1 -> total.protein
        2 -> total.carbs
        3 -> total.fat
        else -> total.kcal
    }
    val unit = if (metric == 0) "kcal" else "g"
    val tint = when (metric) { 1 -> proteinColor; 2 -> carbsColor; 3 -> fatColor; else -> Gold }
    val max = rows.mapNotNull { it.second?.let(::value) }.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
    val count = rows.count { it.second != null }
    val label = java.time.format.DateTimeFormatter.ofPattern("dd/MM", Locale.ITALY)
    Text("$count giorni con dati registrati su $days", color = Muted, fontSize = 12.sp)
    if (count == 0) {
        Text("Registra alcuni pasti per visualizzare l’andamento.", color = Muted, fontSize = 13.sp)
    } else {
        rows.forEach { (date, total) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(date.format(label), color = Muted, fontSize = 11.sp, modifier = Modifier.width(43.dp))
                if (total == null) {
                    Spacer(Modifier.weight(1f).height(5.dp).background(Line.copy(alpha = .4f), CircleShape))
                    Text("—", color = Muted, fontSize = 11.sp, modifier = Modifier.widthIn(min = 65.dp))
                } else {
                    val amount = value(total)
                    LinearProgressIndicator(progress = (amount / max).toFloat().coerceIn(0f, 1f),
                        modifier = Modifier.weight(1f).height(7.dp).clip(CircleShape), color = tint, trackColor = Line)
                    Text("${nutritionLabel(amount)} $unit", color = White, fontSize = 11.sp,
                        modifier = Modifier.widthIn(min = 65.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
            }
        }
    }
    Text("I giorni senza registrazioni non sono considerati valori zero. I grafici mostrano i dati inseriti, non obiettivi consigliati.",
        color = Muted, fontSize = 11.sp)
}

// Native video overlay: the WebView lives directly in the Activity's hardware
// accelerated window, not in a Compose Dialog or an AndroidView drawing layer.
@Composable
private fun WorkoutVideoDialog(title: String, video: String, close: () -> Unit) {
    val ctx = LocalContext.current
    val latestClose by rememberUpdatedState(close)
    var owner: Context = ctx
    while (owner is android.content.ContextWrapper && owner !is ComponentActivity) {
        val next = owner.baseContext
        if (next === owner) break
        owner = next
    }
    val activity = owner as? ComponentActivity
    if (activity == null) {
        AlertDialog(
            onDismissRequest = close,
            title = { Text(title) },
            text = { Text("Il player non è disponibile in questa finestra.") },
            confirmButton = {
                TextButton(onClick = {
                    safeHttps(video)?.let { url ->
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
                    }
                    close()
                }) { Text("Apri video") }
            },
            dismissButton = { TextButton(onClick = close) { Text("Chiudi") } }
        )
        return
    }
    DisposableEffect(activity, title, video) {
        val root = requireNotNull(activity.findViewById<android.widget.FrameLayout>(android.R.id.content))
        val viewer = NativeWorkoutVideo(activity, root, title, video) { latestClose() }
        viewer.show()
        onDispose { viewer.dispose() }
    }
}

private class NativeWorkoutVideo(
    private val activity: ComponentActivity,
    private val root: android.widget.FrameLayout,
    private val title: String,
    private val video: String,
    private val close: () -> Unit
) {
    private val id = youtubeId(video)
    private val safe = safeHttps(video)
    private val origin = "https://" + activity.packageName.lowercase(Locale.US)
    private val gold = android.graphics.Color.parseColor("#E2B954")
    private val white = android.graphics.Color.parseColor("#F7F6F3")
    private val muted = android.graphics.Color.parseColor("#A9ADB2")
    private val panelColor = android.graphics.Color.parseColor("#191C1F")
    private val border = android.graphics.Color.parseColor("#34383B")
    private val red = android.graphics.Color.parseColor("#FF9B92")
    private val overlay = android.widget.FrameLayout(activity)
    private val panel = android.widget.LinearLayout(activity)
    private val status = android.widget.TextView(activity)
    private var web: android.webkit.WebView? = null
    private var expandButton: android.widget.Button? = null
    private var expanded = false
    private var disposed = false
    private var error = false
    private var fullScreenContainer: android.widget.FrameLayout? = null
    private var fullScreenCallback: android.webkit.WebChromeClient.CustomViewCallback? = null
    private val accessibilityStates = mutableListOf<Pair<android.view.View, Int>>()
    private val allowedHosts = setOf("www.youtube-nocookie.com", "youtube-nocookie.com", "www.youtube.com", "youtube.com")
    private val match = android.view.ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap = android.view.ViewGroup.LayoutParams.WRAP_CONTENT

    private fun dp(n: Int): Int = (n * activity.resources.displayMetrics.density + .5f).toInt()

    private fun rounded(fill: Int, stroke: Int = border, radius: Int = 12): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), stroke)
        }

    private fun button(text: String, action: () -> Unit): android.widget.Button =
        android.widget.Button(activity).apply {
            this.text = text
            isAllCaps = false
            textSize = 13f
            setTextColor(gold)
            setPadding(dp(7), 0, dp(7), 0)
            minimumWidth = 0
            minWidth = 0
            minimumHeight = 0
            minHeight = 0
            background = rounded(panelColor)
            backgroundTintList = null
            stateListAnimator = null
            setOnClickListener { action() }
        }

    private fun updateStatus(text: String, failed: Boolean = false) {
        if (disposed) return
        status.text = text
        status.setTextColor(if (failed) red else muted)
    }

    private fun gpuLabel(): String =
        if (web?.isHardwareAccelerated == true) "GPU attiva" else "GPU non attiva"

    private fun addGap(parent: android.widget.LinearLayout, size: Int) {
        parent.addView(android.view.View(activity), android.widget.LinearLayout.LayoutParams(match, dp(size)))
    }

    private val backCallback = object : androidx.activity.OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            if (fullScreenContainer != null) hideFullScreen()
            else close()
        }
    }

    private val lifecycleObserver = object : androidx.lifecycle.DefaultLifecycleObserver {
        override fun onPause(owner: androidx.lifecycle.LifecycleOwner) {
            pausePlayback()
        }

        override fun onResume(owner: androidx.lifecycle.LifecycleOwner) {
            if (!disposed) web?.onResume()
        }
    }

    // Native panel remains centered and usable in portrait or on a wider display.
    private fun sizePanel() {
        if (disposed) return
        val insets = androidx.core.view.ViewCompat.getRootWindowInsets(root)
            ?.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                androidx.core.view.WindowInsetsCompat.Type.displayCutout())
        val left = insets?.left ?: 0
        val top = insets?.top ?: 0
        val right = insets?.right ?: 0
        val bottom = insets?.bottom ?: 0
        overlay.setPadding(left, top, right, bottom)
        val availableWidth = (root.width - left - right - dp(24)).coerceAtLeast(dp(200))
        val availableHeight = (root.height - top - bottom).coerceAtLeast(dp(240))
        val width = minOf(availableWidth, dp(if (expanded) 880 else 640))
        val panelParams = panel.layoutParams as? android.widget.FrameLayout.LayoutParams
        if (panelParams != null && panelParams.width != width) {
            panelParams.width = width
            panel.layoutParams = panelParams
        }
        val videoWidth = (width - dp(24)).coerceAtLeast(dp(180))
        val desired = when {
            expanded -> availableHeight - dp(170)
            "shorts/" in video -> minOf(dp(330), (videoWidth * 16f / 9f).toInt())
            else -> maxOf(dp(200), (videoWidth * 9f / 16f).toInt())
        }
        val height = minOf(desired, availableHeight - dp(170)).coerceAtLeast(dp(100))
        web?.let { view ->
            val params = view.layoutParams
            if (params.height != height) {
                params.height = height
                view.layoutParams = params
            }
        }
    }

    private val rootLayoutListener = android.view.View.OnLayoutChangeListener { _, l, t, r, b, ol, ot, oright, ob ->
        if (l != ol || t != ot || r != oright || b != ob) sizePanel()
    }

    fun show() {
        // Add native views above the Compose content, in the SAME Activity
        // window. Avoid Compose clipping, graphics layers and secondary windows.
        overlay.setBackgroundColor(android.graphics.Color.parseColor("#D9000000"))
        overlay.isClickable = true
        overlay.isFocusableInTouchMode = true
        overlay.setOnClickListener { close() }
        panel.orientation = android.widget.LinearLayout.VERTICAL
        panel.setPadding(dp(12), dp(10), dp(12), dp(12))
        panel.background = rounded(panelColor, border, 20)
        panel.isClickable = true
        panel.clipToOutline = false
        panel.clipChildren = false
        panel.clipToPadding = false
        val header = android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val heading = android.widget.TextView(activity).apply {
            text = title
            setTextColor(white)
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        header.addView(heading, android.widget.LinearLayout.LayoutParams(0, wrap, 1f))
        val closeButton = button("×") { close() }.apply {
            textSize = 25f
            contentDescription = "Chiudi video"
        }
        header.addView(closeButton, android.widget.LinearLayout.LayoutParams(dp(44), dp(44)))
        panel.addView(header, android.widget.LinearLayout.LayoutParams(match, wrap))
        addGap(panel, 8)
        if (id != null) {
            val webView = buildPlayer(id)
            web = webView
            panel.addView(webView, android.widget.LinearLayout.LayoutParams(match, dp(220)))
            status.text = "Caricamento video…"
            status.textSize = 11f
            status.setTextColor(muted)
            status.maxLines = 3
            addGap(panel, 6)
            panel.addView(status, android.widget.LinearLayout.LayoutParams(match, wrap))
            val actions = android.widget.LinearLayout(activity).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
            }
            val retry = button("Riprova") { loadVideo() }
            val expand = button("Espandi") {
                expanded = !expanded
                expandButton?.text = if (expanded) "Riduci" else "Espandi"
                sizePanel()
            }
            expandButton = expand
            actions.addView(retry, android.widget.LinearLayout.LayoutParams(0, dp(44), 1f))
            actions.addView(android.view.View(activity), android.widget.LinearLayout.LayoutParams(dp(8), dp(1)))
            actions.addView(expand, android.widget.LinearLayout.LayoutParams(0, dp(44), 1f))
            addGap(panel, 6)
            panel.addView(actions, android.widget.LinearLayout.LayoutParams(match, wrap))
        } else {
            status.text = "Questo link deve essere aperto nel browser."
            status.textSize = 13f
            status.setTextColor(muted)
            panel.addView(status, android.widget.LinearLayout.LayoutParams(match, wrap))
        }
        addGap(panel, 8)
        panel.addView(button(if (id != null) "Apri su YouTube" else "Apri link") { openOriginal() }.apply {
            isEnabled = safe != null
        }, android.widget.LinearLayout.LayoutParams(match, dp(44)))

        overlay.addView(panel, android.widget.FrameLayout.LayoutParams(match, wrap, android.view.Gravity.CENTER))
        // Keep the underlying sheet out of accessibility navigation while the
        // modal overlay is present; restore it when the viewer closes.
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            accessibilityStates.add(child to child.importantForAccessibility)
            child.importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        root.addView(overlay, android.widget.FrameLayout.LayoutParams(match, match))
        if (Build.VERSION.SDK_INT >= 28) overlay.accessibilityPaneTitle = "Video dimostrativo"
        overlay.requestFocus()
        root.addOnLayoutChangeListener(rootLayoutListener)
        activity.onBackPressedDispatcher.addCallback(activity, backCallback)
        activity.lifecycle.addObserver(lifecycleObserver)
        sizePanel()
        // Request the first frame after the WebView is actually attached.
        web?.post { if (!disposed) loadVideo() }
    }

    private fun buildPlayer(videoId: String): android.webkit.WebView =
        android.webkit.WebView(activity).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            // LAYER_TYPE_NONE inherits the real hardware acceleration of the
            // Activity. Never use LAYER_TYPE_SOFTWARE for HTML5 video.
            setLayerType(android.view.View.LAYER_TYPE_NONE, null)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.setSupportMultipleWindows(false)
            webChromeClient = object : android.webkit.WebChromeClient() {
                override fun onShowCustomView(view: android.view.View, callback: android.webkit.WebChromeClient.CustomViewCallback) {
                    showFullScreen(view, callback)
                }

                override fun onHideCustomView() {
                    hideFullScreen()
                }
            }
            webViewClient = object : android.webkit.WebViewClient() {
                override fun onPageFinished(view: android.webkit.WebView, url: String) {
                    if (!error && !disposed) {
                        updateStatus("Player caricato · ${gpuLabel()}")
                    }
                }

                override fun shouldOverrideUrlLoading(view: android.webkit.WebView, request: android.webkit.WebResourceRequest): Boolean {
                    val uri = request.url
                    if (!uri.scheme.equals("https", true)) return true
                    if (!request.isForMainFrame) return false
                    val host = uri.host?.lowercase(Locale.US)
                    if (host != null && host in allowedHosts && uri.pathSegments.firstOrNull() == "embed" &&
                        uri.pathSegments.getOrNull(1) == videoId) return false
                    if (request.hasGesture()) {
                        pausePlayback()
                        runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                            .onFailure { Toast.makeText(activity, "Impossibile aprire il link", Toast.LENGTH_SHORT).show() }
                    } else {
                        error = true
                        updateStatus("Pagina esterna richiesta; puoi aprire il video su YouTube.", true)
                    }
                    return true
                }

                override fun onReceivedError(
                    view: android.webkit.WebView,
                    request: android.webkit.WebResourceRequest,
                    failure: android.webkit.WebResourceError
                ) {
                    if (request.isForMainFrame) {
                        error = true
                        updateStatus("Errore WebView ${failure.errorCode} · ${gpuLabel()}", true)
                    }
                }

                override fun onReceivedHttpError(
                    view: android.webkit.WebView,
                    request: android.webkit.WebResourceRequest,
                    response: android.webkit.WebResourceResponse
                ) {
                    if (request.isForMainFrame) {
                        error = true
                        updateStatus("Errore HTTP ${response.statusCode} · ${gpuLabel()}", true)
                    }
                }
            }
        }

    private fun loadVideo() {
        if (disposed) return
        val videoId = id ?: return
        val view = web ?: return
        error = false
        updateStatus("Caricamento… · ${gpuLabel()}")
        view.onResume()
        view.stopLoading()
        // Preserve the exact direct privacy-enhanced embed which already
        // loaded the preview and the audio in version 1.4.1.
        view.loadUrl("https://www.youtube-nocookie.com/embed/$videoId?playsinline=1&rel=0",
            mapOf("Referer" to "$origin/"))
    }

    private fun pausePlayback() {
        if (disposed) return
        web?.let { view ->
            // Pause visible media if possible, then pause the WebView itself.
            view.evaluateJavascript("document.querySelectorAll('video').forEach(function(v){v.pause();});", null)
            view.onPause()
        }
    }

    private fun openOriginal() {
        val url = safe ?: return
        pausePlayback()
        runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
            .onFailure { Toast.makeText(activity, "Nessuna app disponibile per aprire il video", Toast.LENGTH_SHORT).show() }
    }

    private fun showFullScreen(view: android.view.View, callback: android.webkit.WebChromeClient.CustomViewCallback) {
        if (disposed || fullScreenContainer != null) {
            callback.onCustomViewHidden()
            return
        }
        val container = android.widget.FrameLayout(activity).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            isClickable = true
        }
        fullScreenCallback = callback
        fullScreenContainer = container
        panel.visibility = android.view.View.GONE
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        container.addView(view, android.widget.FrameLayout.LayoutParams(match, match))
        val exit = button("Esci") { hideFullScreen() }
        exit.contentDescription = "Esci da schermo intero"
        container.addView(exit, android.widget.FrameLayout.LayoutParams(dp(68), dp(44),
            android.view.Gravity.TOP or android.view.Gravity.END).apply {
            topMargin = dp(8)
            rightMargin = dp(8)
        })
        overlay.addView(container, android.widget.FrameLayout.LayoutParams(match, match))
    }

    private fun hideFullScreen() {
        val container = fullScreenContainer ?: return
        val callback = fullScreenCallback
        fullScreenContainer = null
        fullScreenCallback = null
        overlay.removeView(container)
        container.removeAllViews()
        panel.visibility = android.view.View.VISIBLE
        callback?.onCustomViewHidden()
    }

    fun dispose() {
        if (disposed) return
        pausePlayback()
        disposed = true
        backCallback.remove()
        activity.lifecycle.removeObserver(lifecycleObserver)
        root.removeOnLayoutChangeListener(rootLayoutListener)
        hideFullScreen()
        web?.let { view ->
            view.stopLoading()
            view.webChromeClient = null
            view.webViewClient = android.webkit.WebViewClient()
            (view.parent as? android.view.ViewGroup)?.removeView(view)
            view.destroy()
        }
        web = null
        root.removeView(overlay)
        accessibilityStates.forEach { (child, previous) ->
            child.importantForAccessibility = previous
        }
        accessibilityStates.clear()
    }
}

// --- BODYBUILDING PRO 2.2 : Smart Nutrition ---
// Only explicit requests send photos. No provider API key is stored on the phone.
// A subclass avoids platform-specific problems with declaring FileProvider directly.
class SmartNutritionFileProvider : androidx.core.content.FileProvider()

private data class SmartConfig(val url: String = "", val token: String = "") {
    fun ready() = smartValidUrl(url) && token.matches(Regex("[A-Za-z0-9_-]{24,256}")) && !token.startsWith("sk-")
}
private fun smartValidUrl(value: String): Boolean = runCatching {
    val u = java.net.URI(value.trim())
    u.scheme.equals("https", true) && !u.host.isNullOrBlank() &&
        u.rawUserInfo == null && u.rawQuery == null && u.rawFragment == null
}.getOrDefault(false)
private const val SMART_KEY_ALIAS = "bbpro.smartnutrition.access.v1"
private fun smartSecretKey(): javax.crypto.SecretKey {
    val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    (ks.getKey(SMART_KEY_ALIAS, null) as? javax.crypto.SecretKey)?.let { return it }
    val generator = javax.crypto.KeyGenerator.getInstance("AES", "AndroidKeyStore")
    generator.init(android.security.keystore.KeyGenParameterSpec.Builder(
        SMART_KEY_ALIAS, android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
            android.security.keystore.KeyProperties.PURPOSE_DECRYPT
    ).setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE).build())
    return generator.generateKey()
}
private fun smartEncode(bytes: ByteArray) = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
private fun smartDecode(value: String) = android.util.Base64.decode(value, android.util.Base64.DEFAULT)
private fun loadSmartConfig(ctx: Context): SmartConfig {
    val prefs = ctx.getSharedPreferences("bbpro", Context.MODE_PRIVATE)
    val token = runCatching {
        val encrypted = prefs.getString("smart_token_enc", "").orEmpty().split(":")
        require(encrypted.size == 2)
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.DECRYPT_MODE, smartSecretKey(),
            javax.crypto.spec.GCMParameterSpec(128, smartDecode(encrypted[0])))
        String(cipher.doFinal(smartDecode(encrypted[1])), Charsets.UTF_8)
    }.getOrDefault("")
    return SmartConfig(prefs.getString("smart_url", "").orEmpty(), token)
}
private fun saveSmartConfig(ctx: Context, config: SmartConfig) {
    require(config.ready()) { "Indirizzo HTTPS o token non valido" }
    val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, smartSecretKey())
    val encrypted = smartEncode(cipher.iv) + ":" + smartEncode(cipher.doFinal(config.token.toByteArray(Charsets.UTF_8)))
    check(ctx.getSharedPreferences("bbpro", Context.MODE_PRIVATE).edit()
        .putString("smart_url", config.url.trim().trimEnd('/')).putString("smart_token_enc", encrypted).commit())
}
private fun smartCameraDir(ctx: Context) = java.io.File(ctx.cacheDir, "nutrition_camera").apply { mkdirs() }
private fun smartCameraFile(ctx: Context, name: String?): java.io.File? =
    name?.takeIf { it.matches(Regex("scan_[A-Za-z0-9_-]+[.]jpg")) }?.let { java.io.File(smartCameraDir(ctx), it) }

private fun smartBitmap(ctx: Context, uri: android.net.Uri): android.graphics.Bitmap {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Immagine non leggibile" }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2000) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888 }
    val original = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        ?: error("Immagine non leggibile")
    val orientation = runCatching {
        ctx.contentResolver.openInputStream(uri)?.use {
            android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)
        } ?: 1
    }.getOrDefault(1)
    val matrix = android.graphics.Matrix()
    when (orientation) {
        2 -> matrix.setScale(-1f, 1f)
        3 -> matrix.setRotate(180f)
        4 -> matrix.setScale(1f, -1f)
        5 -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
        6 -> matrix.setRotate(90f)
        7 -> { matrix.setRotate(270f); matrix.postScale(-1f, 1f) }
        8 -> matrix.setRotate(270f)
    }
    val rotated = if (matrix.isIdentity) original else android.graphics.Bitmap.createBitmap(
        original, 0, 0, original.width, original.height, matrix, true)
    val ratio = minOf(1f, 1600f / maxOf(rotated.width, rotated.height))
    return if (ratio == 1f) rotated else android.graphics.Bitmap.createScaledBitmap(
        rotated, (rotated.width * ratio).toInt().coerceAtLeast(1), (rotated.height * ratio).toInt().coerceAtLeast(1), true)
}
private fun smartJpeg(bitmap: android.graphics.Bitmap, maxSide: Int, quality: Int): ByteArray {
    val ratio = minOf(1f, maxSide.toFloat() / maxOf(bitmap.width, bitmap.height))
    val image = if (ratio == 1f) bitmap else android.graphics.Bitmap.createScaledBitmap(
        bitmap, (bitmap.width * ratio).toInt().coerceAtLeast(1), (bitmap.height * ratio).toInt().coerceAtLeast(1), true)
    return java.io.ByteArrayOutputStream().use { out ->
        check(image.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality, out)); out.toByteArray()
    }
}
private fun smartThumbnail(bitmap: android.graphics.Bitmap?): String {
    if (bitmap == null) return ""
    return runCatching {
        val bytes = smartJpeg(bitmap, 220, 45)
        if (bytes.size <= 18000) smartEncode(bytes) else ""
    }.getOrDefault("")
}
private fun smartRequest(config: SmartConfig, route: String, payload: JSONObject): JSONObject {
    require(config.ready()) { "Configura prima il servizio Smart Nutrition." }
    require(route in listOf("analyze", "barcode"))
    val url = java.net.URL(config.url.trimEnd('/') + "/" + route)
    val connection = url.openConnection() as javax.net.ssl.HttpsURLConnection
    try {
        connection.requestMethod = "POST"
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 15000
        connection.readTimeout = 70000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Authorization", "Bearer " + config.token)
        val bytes = payload.toString().toByteArray(Charsets.UTF_8)
        require(bytes.size <= 4_000_000) { "Foto troppo grande." }
        connection.setFixedLengthStreamingMode(bytes.size)
        connection.outputStream.use { it.write(bytes) }
        val status = connection.responseCode
        val body = (if (status in 200..299) connection.inputStream else connection.errorStream)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                require(out.size() + n <= 256000) { "Risposta troppo grande." }
                out.write(buffer, 0, n)
            }
            out.toString("UTF-8")
        }.orEmpty()
        if (status !in 200..299) {
            val message = runCatching { JSONObject(body).optString("error").take(240) }.getOrDefault("")
            error(message.ifBlank { "Il servizio non è disponibile (HTTP $status)." })
        }
        return JSONObject(body)
    } finally { connection.disconnect() }
}

private data class SmartIngredient(
    val id: String = newId(), val name: String = "", val unit: String = "g",
    val amount: String = "", val kcal: String = "", val protein: String = "",
    val carbs: String = "", val fat: String = ""
) {
    fun portion(meal: String): NutritionPortion? {
        val quantity = nutritionNumber(amount)?.takeIf { it >= 0.001 } ?: return null
        val k = nutritionNumber(kcal, 1000.0) ?: return null
        val p = nutritionNumber(protein, 100.0) ?: return null
        val c = nutritionNumber(carbs, 100.0) ?: return null
        val f = nutritionNumber(fat, 100.0) ?: return null
        if (name.isBlank() || p + c + f > 105.0 || unit !in listOf("g", "ml")) return null
        return NutritionPortion(id = id, meal = meal,
            food = NutritionFood(id = id, name = name.trim(), unit = unit, per100 = NutritionValues(k, p, c, f)),
            amount = quantity)
    }
}
private fun NutritionPortion.toSmartIngredient() = SmartIngredient(
    id = id, name = food.name, unit = food.unit, amount = editableNumber(amount),
    kcal = editableNumber(food.per100.kcal), protein = editableNumber(food.per100.protein),
    carbs = editableNumber(food.per100.carbs), fat = editableNumber(food.per100.fat)
)

private data class SmartResult(val title: String, val source: String, val notes: String, val barcode: String,
    val ingredients: List<SmartIngredient>, val servingAmount: Double? = null)
private fun smartResult(o: JSONObject): SmartResult {
    val ingredients = o.getJSONArray("ingredients").objects(20).map { row ->
        fun num(key: String, max: Double): String = row.optDouble(key, Double.NaN)
            .takeIf { it.isFinite() && it in 0.0..max }?.let(::editableNumber).orEmpty()
        SmartIngredient(name = row.optString("name").take(180), unit = if (row.optString("unit") == "ml") "ml" else "g",
            amount = num("amount", 10000.0), kcal = num("kcal", 1000.0), protein = num("protein", 100.0),
            carbs = num("carbs", 100.0), fat = num("fat", 100.0))
    }
    val source = o.optString("source").takeIf { it in listOf("ai", "label", "off", "barcode_image") } ?: "ai"
    return SmartResult(o.optString("title").take(180), source, o.optString("notes").take(1000),
        o.optString("barcode").filter { it in '0'..'9' }.take(14), ingredients,
        o.optDouble("servingAmount", Double.NaN).takeIf { it.isFinite() && it in 0.001..10000.0 })
}
private fun smartValidBarcode(code: String): Boolean {
    if (code.length !in listOf(8, 12, 13, 14) || code.any { it !in '0'..'9' }) return false
    val sum = code.dropLast(1).reversed().mapIndexed { i, char -> (char - '0') * if (i % 2 == 0) 3 else 1 }.sum()
    return (10 - sum % 10) % 10 == code.last() - '0'
}

@Composable
private fun SmartConfigDialog(config: SmartConfig, dismiss: () -> Unit, save: (SmartConfig) -> Unit, clear: () -> Unit) {
    var url by remember { mutableStateOf(config.url) }
    var token by remember { mutableStateOf(config.token) }
    val next = SmartConfig(url.trim(), token.trim())
    AlertDialog(onDismissRequest = dismiss, title = { Text("Configura servizio IA") },
        text = {
            Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Inserisci indirizzo HTTPS e token privato del tuo servizio. Non inserire la chiave API OpenAI.", color = Muted, fontSize = 13.sp)
                OutlinedTextField(url, { url = it.take(500) }, label = { Text("Indirizzo HTTPS") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(token, { token = it.take(256) }, label = { Text("Token del servizio") },
                    singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth())
                Text("La chiave IA resta sul server. L'analisi usa Internet e può comportare costi.", color = Muted, fontSize = 12.sp)
                if (config.url.isNotBlank()) TextButton(onClick = clear) { Text("Rimuovi configurazione", color = Red) }
            }
        },
        confirmButton = { TextButton(enabled = next.ready(), onClick = { save(next) }) { Text("Salva") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Annulla") } })
}
@Composable
private fun SmartIngredientDialog(item: SmartIngredient, close: () -> Unit, save: (SmartIngredient) -> Unit) {
    var row by remember(item.id) { mutableStateOf(item) }
    var energyForPortion by remember(item.id) { mutableStateOf(false) }
    var portionEnergy by remember(item.id) { mutableStateOf("") }
    val quantity = nutritionNumber(row.amount)?.takeIf { it >= 0.001 }
    val enteredEnergy = nutritionNumber(portionEnergy, 100000.0)
    val effective = if (energyForPortion) row.copy(kcal =
        if (enteredEnergy != null && quantity != null) editableNumber(enteredEnergy * 100.0 / quantity) else "") else row
    val portion = effective.portion("Altro")
    AlertDialog(onDismissRequest = close, title = { Text(if (item.name.isBlank()) "Nuovo ingrediente" else "Correggi ingrediente") },
        text = {
            Column(Modifier.heightIn(max = 470.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(row.name, { row = row.copy(name = it.take(180)) }, label = { Text("Alimento") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("g", "ml").forEach { unit -> ProChip(unit, row.unit == unit) { row = row.copy(unit = unit) } }
                }
                NutritionNumberField(row.amount, { row = row.copy(amount = it) }, "Quantità (" + row.unit + ")")
                Text("VALORI NUTRIZIONALI", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = energyForPortion, onCheckedChange = { usePortion ->
                        if (usePortion) {
                            portionEnergy = if (quantity != null) nutritionNumber(row.kcal, 1000.0)
                                ?.let { editableNumber(it * quantity / 100.0) }.orEmpty() else ""
                        } else row = effective
                        energyForPortion = usePortion
                    })
                    Text("Modifica le kcal della porzione", color = White, fontSize = 12.sp)
                }
                if (energyForPortion) {
                    NutritionNumberField(portionEnergy, { portionEnergy = it }, "Calorie della porzione (kcal)")
                    Text("Energia equivalente: " + (nutritionNumber(effective.kcal, 1000.0)?.let(::nutritionLabel) ?: "—") +
                        " kcal / 100 " + row.unit, color = Muted, fontSize = 11.sp)
                } else NutritionNumberField(row.kcal, { row = row.copy(kcal = it) }, "Energia per 100 " + row.unit + " (kcal)")
                NutritionNumberField(row.protein, { row = row.copy(protein = it) }, "Proteine (g / 100 " + row.unit + ")")
                NutritionNumberField(row.carbs, { row = row.copy(carbs = it) }, "Carboidrati (g / 100 " + row.unit + ")")
                NutritionNumberField(row.fat, { row = row.copy(fat = it) }, "Grassi (g / 100 " + row.unit + ")")
                if (portion == null) Text("Controlla i dati mancanti o non validi. Usa 0 solo quando sai che il valore è zero.", color = Muted, fontSize = 12.sp)
                else {
                    Text("Totale porzione: " + nutritionLabel(portion.values().kcal) + " kcal", color = Gold, fontWeight = FontWeight.Bold)
                    NutritionConsistencyWarning(portion.values())
                }
            }
        }, confirmButton = { TextButton(enabled = portion != null, onClick = { save(effective) }) { Text("Conferma") } },
        dismissButton = { TextButton(onClick = close) { Text("Annulla") } })
}
// A packaged product has known reference values even before consumption is
// specified. Display each independently; a missing macro must not blank the others.
@Composable
private fun SmartProductReference(row: SmartIngredient, servingAmount: Double?,
    changeAmount: (String) -> Unit, edit: () -> Unit, readLabel: (() -> Unit)?) {
    fun reference(raw: String, max: Double, suffix: String): String =
        nutritionNumber(raw, max)?.let { nutritionLabel(it) + suffix } ?: "—"
    val complete = nutritionNumber(row.kcal, 1000.0) != null &&
        nutritionNumber(row.protein, 100.0) != null && nutritionNumber(row.carbs, 100.0) != null &&
        nutritionNumber(row.fat, 100.0) != null
    ProCard(Modifier.fillMaxWidth()) {
        SectionHeading("Valori per 100 " + row.unit)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(reference(row.kcal, 1000.0, " kcal"), color = Gold, fontSize = 26.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = edit) { Icon(Icons.Default.Edit, "Correggi valori nutrizionali", tint = Gold) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(Triple("Proteine", row.protein, proteinColor), Triple("Carboidrati", row.carbs, carbsColor),
                Triple("Grassi", row.fat, fatColor)).forEach { (label, raw, tint) ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(PanelLight).padding(8.dp)) {
                    Text(reference(raw, 100.0, " g"), color = tint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(label, color = Muted, fontSize = 10.sp)
                }
            }
        }
        if (!complete) {
            Text("Alcuni valori mancano o non sono leggibili. Correggili dall'etichetta; non vengono sostituiti con zero.",
                color = Gold, fontSize = 12.sp)
            if (readLabel != null) OutlinedButton(onClick = readLabel, modifier = Modifier.fillMaxWidth()) { Text("Leggi la tabella nutrizionale") }
        }
        SectionHeading("Quanto ne hai consumato?")
        NutritionNumberField(row.amount, changeAmount, "Quantità (" + row.unit + ")")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { changeAmount("100") }) { Text("100 " + row.unit) }
            if (servingAmount != null && servingAmount != 100.0)
                OutlinedButton(onClick = { changeAmount(editableNumber(servingAmount)) }) {
                    Text("1 porzione · " + nutritionLabel(servingAmount) + " " + row.unit)
                }
        }
        Text(if (nutritionNumber(row.amount)?.let { it >= 0.001 } == true)
            "Il totale della porzione si aggiorna automaticamente."
            else "Inserisci il peso effettivo o seleziona la porzione indicata.", color = Muted, fontSize = 12.sp)
    }
}

private fun smartSourceLabel(source: String) = when(source) {
    "label" -> "Etichetta fotografata"
    "off" -> "Open Food Facts"
    "manual" -> "Inserimento manuale"
    else -> "Stima da fotografia · IA"
}

@Composable
private fun SmartNutritionScreen(day: String, close: () -> Unit,
    existing: NutritionScanRecord? = null, existingPortions: List<NutritionPortion> = emptyList(),
    save: (String, String, String, List<NutritionPortion>, String, Boolean) -> Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var config by remember { mutableStateOf(loadSmartConfig(ctx)) }
    var showSettings by remember { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf("food") }
    var pendingCamera by rememberSaveable { mutableStateOf<String?>(null) }
    var photo by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var barcode by rememberSaveable { mutableStateOf("") }
    var rows by remember(existing?.id) { mutableStateOf(existingPortions.map { it.toSmartIngredient() }) }
    var review by remember(existing?.id) { mutableStateOf(existing != null) }
    var title by remember(existing?.id) { mutableStateOf(existing?.title.orEmpty()) }
    var source by remember(existing?.id) { mutableStateOf(existing?.source ?: "manual") }
    var notes by remember { mutableStateOf("") }
    var servingAmount by remember { mutableStateOf<Double?>(null) }
    var meal by rememberSaveable(existing?.id) { mutableStateOf(existing?.meal ?: "Pranzo") }
    var favorite by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SmartIngredient?>(null) }
    var confirmClose by remember { mutableStateOf(false) }

    fun clearDraft() {
        rows = emptyList(); review = false; title = ""; notes = ""; source = "manual"; photo = null; status = ""; barcode = ""; favorite = false; servingAmount = null
    }
    fun finishResult(result: SmartResult) {
        if (result.source == "barcode_image") {
            barcode = result.barcode
            status = if (barcode.isBlank()) "Cifre non leggibili. Inserisci il codice manualmente."
                else "Controlla le cifre riconosciute e premi Cerca prodotto."
            return
        }
        title = result.title.ifBlank { if (mode == "food") "Pasto da verificare" else "Alimento da verificare" }
        source = result.source
        servingAmount = result.servingAmount
        val labelNeedsRetry = source == "label" && result.ingredients.size != 1
        rows = if (labelNeedsRetry) listOf(SmartIngredient(name = title)) else result.ingredients
        notes = if (labelNeedsRetry) "La tabella non è stata riconosciuta come un solo prodotto. Riprova inquadrando la tabella, oppure trascrivi i valori per 100 g/ml." else result.notes
        review = true
        status = if (labelNeedsRetry) "Controlla la tabella nutrizionale." else if (rows.isEmpty()) "Nessun ingrediente riconosciuto. Puoi aggiungerlo manualmente." else ""
    }
    fun decodePhoto(uri: android.net.Uri, deleteAfter: java.io.File? = null) {
        busy = true; status = "Preparazione foto…"
        scope.launch {
            try {
                photo = withContext(Dispatchers.IO) { smartBitmap(ctx, uri) }
                status = ""
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { status = "Immagine non leggibile. Riprova con una nuova foto." }
            finally { deleteAfter?.delete(); busy = false }
        }
    }

    val cameraContract = remember {
        object : ActivityResultContracts.TakePicture() {
            override fun createIntent(context: Context, input: android.net.Uri): Intent =
                super.createIntent(context, input).apply {
                    clipData = android.content.ClipData.newRawUri("nutrition_photo", input)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                }
        }
    }
    val camera = rememberLauncherForActivityResult(cameraContract) { success ->
        val file = smartCameraFile(ctx, pendingCamera)
        pendingCamera = null
        if (success && file != null && file.length() > 0) {
            val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".nutritionfiles", file)
            decodePhoto(uri, file)
        } else { file?.delete(); status = "Acquisizione annullata." }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) decodePhoto(uri)
    }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            smartCameraDir(ctx).listFiles()?.filter {
                it.isFile && it.name != pendingCamera && System.currentTimeMillis() - it.lastModified() > 86400000L
            }?.forEach { it.delete() }
        }
    }
    fun changeMode(value: String) { if (mode != value) { clearDraft(); mode = value } }
    fun takePhoto() {
        if (busy) return
        smartCameraFile(ctx, pendingCamera)?.delete()
        try {
            val file = java.io.File.createTempFile("scan_", ".jpg", smartCameraDir(ctx))
            pendingCamera = file.name
            val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".nutritionfiles", file)
            camera.launch(uri)
        } catch (_: Exception) {
            smartCameraFile(ctx, pendingCamera)?.delete(); pendingCamera = null
            status = "Fotocamera non disponibile. Puoi scegliere una foto dalla galleria."
        }
    }
    fun openGallery() { if (!busy) runCatching { gallery.launch("image/*") }.onFailure { status = "Galleria non disponibile." } }
    fun analyze() {
        val bitmap = photo ?: return
        if (!config.ready()) { showSettings = true; return }
        busy = true; status = "Analisi in corso…"
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val payload = JSONObject().put("mode", mode).put("image", smartEncode(smartJpeg(bitmap, 1600, 85)))
                    smartResult(smartRequest(config, "analyze", payload))
                }
                finishResult(result)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { status = e.message?.take(240) ?: "Analisi non riuscita. Riprova." }
            finally { busy = false }
        }
    }
    fun searchBarcode() {
        if (!smartValidBarcode(barcode)) { status = "Controlla il codice a barre."; return }
        if (!config.ready()) { showSettings = true; return }
        busy = true; status = "Ricerca prodotto…"
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    smartResult(smartRequest(config,"barcode",JSONObject().put("barcode",barcode)))
                }
                finishResult(result)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { status = e.message?.take(240) ?: "Ricerca non riuscita." }
            finally { busy = false }
        }
    }
    fun requestClose() { if (busy || review || photo != null) confirmClose = true else close() }
    androidx.activity.compose.BackHandler { requestClose() }

    val valid = rows.mapNotNull { it.portion(meal) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { requestClose() }) { Icon(Icons.Default.ArrowBack, "Torna al diario", tint = Gold) }
                Column(Modifier.weight(1f)) {
                    Text(if (existing != null) "Modifica pasto" else "Smart Nutrition", color = White, fontWeight = FontWeight.Black, fontSize = 23.sp)
                    Text(day, color = Muted, fontSize = 12.sp)
                }
                if (existing == null) IconButton(enabled = !busy, onClick = { showSettings = true }) { Icon(Icons.Default.Settings, "Configura servizio", tint = Gold) }
            }
        }
        if (busy || status.isNotBlank()) item {
            ProCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (busy) { CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)) }
                    Text(status, color = if (busy) Gold else White, fontSize = 13.sp)
                }
            }
        }
        if (!config.ready() && !review) item {
            ProCard(Modifier.fillMaxWidth()) {
                Text("Servizio IA da collegare", color = Gold, fontWeight = FontWeight.Bold)
                Text("Puoi acquisire foto e registrare un pasto manualmente. Per l'analisi e la ricerca del codice serve il servizio HTTPS.", color = Muted, fontSize = 13.sp)
                OutlinedButton(onClick = { showSettings = true }, modifier = Modifier.fillMaxWidth()) { Text("Configura servizio") }
            }
        }
        if (!review) {
            item {
                ProCard(Modifier.fillMaxWidth()) {
                    SectionHeading("Tipo di acquisizione")
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        ProChip("Piatto", mode == "food") { if (!busy) changeMode("food") }
                        ProChip("Etichetta", mode == "label") { if (!busy) changeMode("label") }
                        ProChip("Codice a barre", mode == "barcode_image") { if (!busy) changeMode("barcode_image") }
                    }
                    Text(when (mode) {
                        "label" -> "Inquadra la tabella completa dei valori nutrizionali, ben illuminata."
                        "barcode_image" -> "Fotografa le cifre stampate sotto il codice oppure inseriscile a mano; poi confermale."
                        else -> "Fotografa il piatto intero. Le quantità ricavate da una foto sono soltanto stime."
                    }, color = Muted, fontSize = 13.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GoldButton("Fotocamera", Icons.Default.CameraAlt, { takePhoto() }, Modifier.weight(1f), !busy)
                        OutlinedButton(enabled = !busy, onClick = { openGallery() }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                            Icon(Icons.Default.Image, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Galleria")
                        }
                    }
                }
            }
            photo?.let { bitmap ->
                item {
                    ProCard(Modifier.fillMaxWidth()) {
                        Image(bitmap.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 240.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit)
                        Text("Premendo Analizza, invierai la foto al servizio configurato e al fornitore IA. I metadati vengono rimossi.", color = Muted, fontSize = 12.sp)
                        GoldButton(if (mode == "barcode_image") "Leggi cifre dalla foto" else "Analizza con IA",
                            Icons.Default.Search, { analyze() }, Modifier.fillMaxWidth(), !busy)
                    }
                }
            }
            if (mode == "barcode_image") item {
                ProCard(Modifier.fillMaxWidth()) {
                    OutlinedTextField(barcode, { barcode = it.filter { ch -> ch in '0'..'9' }.take(14) },
                        label = { Text("Codice a barre") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(), enabled = !busy)
                    Text("La ricerca invia soltanto il codice a Open Food Facts attraverso il servizio. Verifica le cifre.", color = Muted, fontSize = 12.sp)
                    GoldButton("Cerca prodotto", Icons.Default.Search, { searchBarcode() }, Modifier.fillMaxWidth(), smartValidBarcode(barcode) && !busy)
                }
            }
            item {
                OutlinedButton(enabled = !busy, onClick = {
                    source = "manual"; title = "Pasto"; rows = emptyList(); notes = ""; review = true; status = ""
                }, modifier = Modifier.fillMaxWidth()) { Text("Inserisci ingredienti manualmente") }
            }
        } else {
            item {
                ProCard(Modifier.fillMaxWidth()) {
                    Text((if (existing != null) "Origine: " else "") + smartSourceLabel(source), color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    if (existing != null) {
                        val thumbnail = rememberScanThumbnail(existing.thumbnail)
                        if (thumbnail != null) Image(thumbnail, "Foto salvata", Modifier.size(100.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                    }
                    photo?.let { bitmap -> Image(bitmap.asImageBitmap(), null,
                        Modifier.fillMaxWidth().heightIn(max = 190.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit) }
                    OutlinedTextField(title, { title = it.take(180) }, label = { Text("Nome del pasto / alimento") }, modifier = Modifier.fillMaxWidth())
                    if (notes.isNotBlank()) Text(notes, color = Muted, fontSize = 12.sp)
                    Text(if (source in listOf("label", "off")) "Controlla la tabella e indica la quantità consumata."
                        else "Controlla gli ingredienti, i valori per 100 g/ml e il peso effettivo prima di salvare.", color = Muted, fontSize = 13.sp)
                }
            }
            val packagedProduct = if (source in listOf("label", "off")) rows.firstOrNull() else null
            if (packagedProduct != null) item(key = "product-reference") {
                SmartProductReference(packagedProduct, servingAmount,
                    changeAmount = { amount -> rows = rows.map { if (it.id == packagedProduct.id) it.copy(amount = amount) else it } },
                    edit = { editing = packagedProduct },
                    readLabel = if (existing == null) ({ clearDraft(); mode = "label" }) else null)
            }
            item { NutritionTotalCard(valid.nutritionTotal(), valid.size, if (valid.size == rows.size) "Totale calcolato"
                else if (packagedProduct != null) "Totale porzione · completa i dati" else "Totale parziale · completa i dati") }
            if (valid.isNotEmpty() && valid.size == rows.size && nutritionEnergyMismatch(valid.nutritionTotal()))
                item { NutritionConsistencyWarning(valid.nutritionTotal()) }
            item { SectionHeading(if (packagedProduct != null) "Alimenti registrati" else "Ingredienti",
                if (rows.size == 1) "1 alimento" else rows.size.toString() + " alimenti") }
            items(rows, key = { it.id }) { row ->
                val portion = row.portion(meal)
                ProCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { editing = row }) {
                            Text(row.name.ifBlank { "Ingrediente" }, color = White, fontWeight = FontWeight.Bold)
                            Text(if (portion != null) nutritionLabel(portion.amount) + " " + portion.food.unit + " · " + nutritionLabel(portion.values().kcal) + " kcal"
                                else "Dati da completare", color = if (portion == null) Red else Muted, fontSize = 12.sp)
                            if (portion != null && nutritionEnergyMismatch(portion.values()))
                                Text("Verifica calorie e macro", color = Gold, fontSize = 11.sp)
                        }
                        IconButton(onClick = { editing = row }) { Icon(Icons.Default.Edit, "Correggi ingrediente", tint = Gold) }
                        IconButton(onClick = { rows = rows.filterNot { it.id == row.id } }) { Icon(Icons.Default.Delete, "Rimuovi ingrediente", tint = Muted) }
                    }
                }
            }
            item {
                OutlinedButton(enabled = rows.size < 20, onClick = { editing = SmartIngredient() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(5.dp)); Text("Aggiungi ingrediente")
                }
            }
            item {
                ProCard(Modifier.fillMaxWidth()) {
                    SectionHeading("Registra in")
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        mealNames.forEach { name -> ProChip(name, meal == name) { meal = name } }
                    }
                    if (existing == null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = favorite, onCheckedChange = { favorite = it })
                        Text("Salva anche come piano riutilizzabile", color = White, fontSize = 13.sp)
                    }
                    GoldButton(if (existing != null) "Salva modifiche" else "Salva nel diario", Icons.Default.Check, {
                        if (save(title.trim(), meal, source, valid, existing?.thumbnail ?: smartThumbnail(photo), favorite)) close()
                    }, Modifier.fillMaxWidth(), title.isNotBlank() && rows.isNotEmpty() && valid.size == rows.size)
                    if (existing == null) TextButton(onClick = { clearDraft() }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Ripeti acquisizione") }
                    TextButton(onClick = { confirmClose = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text(if (existing != null) "Annulla modifiche" else "Annulla acquisizione") }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
    val edit = editing
    if (edit != null) SmartIngredientDialog(edit, { editing = null }) { updated ->
        rows = if (rows.any { it.id == updated.id }) rows.map { if (it.id == updated.id) updated else it } else rows + updated
        editing = null
    }
    if (showSettings) SmartConfigDialog(config, { showSettings = false }, save = { updated ->
        runCatching { saveSmartConfig(ctx, updated) }.onSuccess {
            config = updated; showSettings = false; status = "Configurazione salvata. Avvia la ricerca o l'analisi."
        }.onFailure { status = "Impossibile salvare il token in modo sicuro."; showSettings = false }
    }, clear = {
        ctx.getSharedPreferences("bbpro", Context.MODE_PRIVATE).edit().remove("smart_url").remove("smart_token_enc").apply()
        config = SmartConfig(); showSettings = false
    })
    if (confirmClose) AlertDialog(onDismissRequest = { confirmClose = false }, title = { Text(if (existing != null) "Annullare le modifiche?" else "Uscire dall'acquisizione?") },
        text = { Text("La foto e le modifiche non salvate verranno scartate. Il diario già registrato resterà invariato.") },
        confirmButton = { TextButton(onClick = { confirmClose = false; close() }) { Text("Esci") } },
        dismissButton = { TextButton(onClick = { confirmClose = false }) { Text("Continua") } })
}

@Composable
private fun rememberScanThumbnail(thumbnail: String): androidx.compose.ui.graphics.ImageBitmap? =
    remember(thumbnail) {
        runCatching {
            if (thumbnail.isBlank()) null else {
                val bytes = smartDecode(thumbnail)
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                if (opts.outWidth !in 1..240 || opts.outHeight !in 1..240) null
                else BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }
        }.getOrNull()
    }
@Composable
private fun SmartScanCard(record: NutritionScanRecord, portions: List<NutritionPortion>,
    edit: () -> Unit, remove: () -> Unit) {
    if (portions.isEmpty()) return
    val thumb = rememberScanThumbnail(record.thumbnail)
    ProCard(Modifier.fillMaxWidth().clickable(onClick = edit)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (thumb != null) {
                Image(thumb, null, Modifier.size(66.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                Spacer(Modifier.width(10.dp))
            } else { IconTile(Icons.Default.RestaurantMenu); Spacer(Modifier.width(10.dp)) }
            Column(Modifier.weight(1f)) {
                Text(record.title, color = White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(record.meal + " · " + smartSourceLabel(record.source), color = Muted, fontSize = 11.sp)
                val total = portions.nutritionTotal()
                Text(nutritionLabel(total.kcal) + " kcal", color = Gold, fontWeight = FontWeight.Bold)
            }
        }
        val total = portions.nutritionTotal()
        Text("P " + nutritionLabel(total.protein) + " g · C " + nutritionLabel(total.carbs) + " g · G " +
            nutritionLabel(total.fat) + " g", fontSize = 12.sp, color = Muted)
        if (nutritionEnergyMismatch(total) || portions.any { nutritionEnergyMismatch(it.values()) })
            Text("Verifica calorie e macro", color = Gold, fontSize = 11.sp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = edit, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Edit, null, tint = Gold, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp)); Text("Modifica pasto")
            }
            IconButton(onClick = remove) { Icon(Icons.Default.Delete, "Elimina " + record.title, tint = Red) }
        }
    }
}
