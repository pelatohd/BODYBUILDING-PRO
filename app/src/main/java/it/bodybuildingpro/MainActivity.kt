package it.bodybuildingpro

import android.content.ContentValues
import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CountDownTimer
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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

// BODYBUILDING PRO 1.1 — Premium black & gold.
// The existing package, preferences name and routines/logs serialization are retained.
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

private val muscleGroups = listOf("Tutti", "Petto", "Schiena", "Spalle", "Gambe", "Bicipiti", "Tricipiti", "Addominali")
private const val DEFAULT_ROUTINE = "Panca piana|Petto|🏋️|4|8-10;Croci manubri|Petto|💪|3|12;Lat machine|Schiena|🦾|4|10;Rematore|Schiena|🏋️|3|10;Squat|Gambe|🦵|4|8-10;Leg press|Gambe|🦵|3|12;Shoulder press|Spalle|🏋️|3|10;Curl bilanciere|Bicipiti|💪|3|10;Push down|Tricipiti|💪|3|12;Crunch|Addominali|🔥|3|15"

data class Exercise(val name: String, val muscle: String, val icon: String, val sets: Int = 3, val reps: String = "10-12")
data class LogEntry(val exercise: String, val kg: String, val reps: String, val date: String)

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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { BodybuildingPro() }
    }
}

@Composable
fun BodybuildingPro() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("bbpro", Context.MODE_PRIVATE) }
    var tab by remember { mutableIntStateOf(0) }
    var routineName by remember { mutableStateOf(prefs.getString("routine_name", "Scheda A - Upper Body") ?: "Scheda A - Upper Body") }
    var routines by remember { mutableStateOf(prefs.getString("routines", DEFAULT_ROUTINE) ?: DEFAULT_ROUTINE) }
    var logs by remember { mutableStateOf(prefs.getString("logs", "") ?: "") }
    var selectedMuscle by remember { mutableStateOf("Tutti") }
    var restSeconds by remember { mutableIntStateOf(90) }
    var remaining by remember { mutableIntStateOf(90) }
    var timerRunning by remember { mutableStateOf(false) }
    var timerPaused by remember { mutableStateOf(false) }
    var timer by remember { mutableStateOf<CountDownTimer?>(null) }

    val exercises = remember(routines) { decodeExercises(routines) }
    val history = remember(logs) { decodeLogs(logs) }

    fun saveExercises(updated: List<Exercise>) {
        routines = encodeExercises(updated)
        prefs.edit().putString("routines", routines).apply()
    }

    fun saveName(name: String) {
        routineName = name
        prefs.edit().putString("routine_name", name).apply()
    }

    fun saveLog(exercise: String, kg: String, reps: String) {
        val date = SimpleDateFormat("dd/MM/yyyy", Locale.ITALY).format(Date())
        val entry = "$exercise|$kg kg|$reps reps|$date"
        logs = if (logs.isBlank()) entry else "$logs\n$entry"
        prefs.edit().putString("logs", logs).apply()
        Toast.makeText(ctx, "Risultato salvato", Toast.LENGTH_SHORT).show()
    }

    fun setDuration(seconds: Int) {
        timer?.cancel()
        timer = null
        restSeconds = seconds
        remaining = seconds
        timerRunning = false
        timerPaused = false
    }

    fun toggleTimer() {
        if (timerRunning) {
            timer?.cancel()
            timer = null
            timerRunning = false
            timerPaused = true
        } else {
            if (remaining <= 0) remaining = restSeconds
            timerRunning = true
            timerPaused = false
            timer = object : CountDownTimer(remaining * 1000L, 1000L) {
                override fun onTick(ms: Long) {
                    remaining = ((ms + 999L) / 1000L).toInt()
                }
                override fun onFinish() {
                    remaining = 0
                    timerRunning = false
                    timerPaused = false
                    timer = null
                    Toast.makeText(ctx, "Recupero terminato!", Toast.LENGTH_LONG).show()
                }
            }.start()
        }
    }

    DisposableEffect(Unit) {
        onDispose { timer?.cancel() }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Gold, onPrimary = Black, primaryContainer = Gold.copy(alpha = 0.15f),
            onPrimaryContainer = Gold, secondary = GoldDark, background = Black, onBackground = White,
            surface = Panel, onSurface = White, surfaceVariant = PanelLight,
            onSurfaceVariant = Muted, outline = Line, error = Red
        )
    ) {
        Scaffold(
            containerColor = Black,
            topBar = { BrandHeader() },
            bottomBar = { MainNavigation(tab, { tab = it }, timerRunning) }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when (tab) {
                    0 -> HomeScreen(routineName, exercises, history, timerRunning, remaining, { tab = it })
                    1 -> RoutineScreen(
                        routineName = routineName,
                        onNameChange = { saveName(it) },
                        exercises = exercises,
                        onDelete = { index -> saveExercises(exercises.filterIndexed { i, _ -> i != index }) },
                        onAdd = { tab = 2 },
                        onExport = { exportPdf(ctx, routineName.ifBlank { "Scheda" }, exercises) }
                    )
                    2 -> ExerciseScreen(
                        exercises = exercises,
                        selectedMuscle = selectedMuscle,
                        onMuscleChange = { selectedMuscle = it },
                        onAdd = { exercise ->
                            saveExercises(exercises + exercise)
                            selectedMuscle = exercise.muscle
                        }
                    )
                    3 -> ProgressScreen(exercises, history, { ex, kg, reps -> saveLog(ex, kg, reps) })
                    4 -> TimerScreen(restSeconds, remaining, timerRunning, timerPaused,
                        { setDuration(it) }, { toggleTimer() }, { setDuration(restSeconds) })
                }
            }
        }
    }
}

@Composable
private fun BrandHeader() {
    Column(Modifier.fillMaxWidth().background(Black).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(13.dp))
                    .background(Brush.linearGradient(listOf(Gold, GoldDark))),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.FitnessCenter, null, tint = Black, modifier = Modifier.size(27.dp))
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text("BODYBUILDING", color = White, fontSize = 13.sp,
                    fontWeight = FontWeight.Black, letterSpacing = 1.35.sp, maxLines = 1)
                Text("PRO", color = Gold, fontSize = 13.sp,
                    fontWeight = FontWeight.Black, letterSpacing = 3.sp)
            }
        }
        Separator()
    }
}

@Composable
private fun MainNavigation(selected: Int, onSelect: (Int) -> Unit, timerRunning: Boolean) {
    val labels = listOf("Home", "Scheda", "Esercizi", "Progressi", "Timer")
    val icons = listOf(Icons.Default.Home, Icons.Default.List, Icons.Default.FitnessCenter, Icons.Default.ShowChart, Icons.Default.Timer)
    Column {
        Separator()
        NavigationBar(containerColor = Panel, contentColor = White, tonalElevation = 0.dp) {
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
    exercises: List<Exercise>,
    history: List<LogEntry>,
    timerRunning: Boolean,
    remaining: Int,
    navigate: (Int) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { PageHeading("Il tuo allenamento", "Scheda, carichi e recuperi in un unico posto.") }
        item {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF332A19), Color(0xFF1D1D1A), Panel)))
                    .border(1.dp, Gold.copy(alpha = 0.35f), RoundedCornerShape(22.dp)).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Default.FitnessCenter)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("SCHEDA ATTIVA", color = Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Text(routineName.ifBlank { "La tua scheda" }, color = White, fontSize = 22.sp,
                            fontWeight = FontWeight.Bold, lineHeight = 26.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
                Text("${exercises.size} esercizi  •  ${exercises.sumOf { it.sets }} serie", color = Muted, fontSize = 14.sp)
                GoldButton("Apri scheda", Icons.Default.ArrowForward, { navigate(1) }, Modifier.fillMaxWidth())
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("Esercizi", exercises.size.toString(), Icons.Default.FitnessCenter, Modifier.weight(1f))
                StatCard("Risultati", history.size.toString(), Icons.Default.ShowChart, Modifier.weight(1f))
            }
        }
        if (timerRunning) {
            item {
                ProCard(Modifier.fillMaxWidth().clickable { navigate(4) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(Icons.Default.Timer)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Recupero in corso", color = White, fontWeight = FontWeight.Bold)
                            Text(formatTime(remaining), color = Gold, fontSize = 22.sp, fontWeight = FontWeight.Black)
                        }
                        Icon(Icons.Default.ChevronRight, "Apri timer", tint = Muted)
                    }
                }
            }
        }
        item { SectionHeading("Accesso rapido") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickAction("Archivio", "Trova esercizi", Icons.Default.FitnessCenter, { navigate(2) }, Modifier.weight(1f))
                QuickAction("Progressi", "Registra carichi", Icons.Default.ShowChart, { navigate(3) }, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickAction("Timer", "Recupero serie", Icons.Default.Timer, { navigate(4) }, Modifier.weight(1f))
                QuickAction("Scheda", "Modifica o esporta", Icons.Default.List, { navigate(1) }, Modifier.weight(1f))
            }
        }
        if (history.isNotEmpty()) {
            item { SectionHeading("Ultimo risultato") }
            item { LogCard(history.last()) }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, icon: ImageVector, modifier: Modifier) {
    ProCard(modifier) {
        Icon(icon, null, tint = Gold, modifier = Modifier.size(20.dp))
        Text(value, color = White, fontSize = 32.sp, fontWeight = FontWeight.Black, lineHeight = 36.sp)
        Text(label, color = Muted, fontSize = 13.sp)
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
private fun RoutineScreen(
    routineName: String, onNameChange: (String) -> Unit, exercises: List<Exercise>,
    onDelete: (Int) -> Unit, onAdd: () -> Unit, onExport: () -> Unit
) {
    var deleteIndex by remember { mutableStateOf<Int?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { PageHeading("La tua scheda", "Personalizza il programma di allenamento.") }
        item {
            ProCard(Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = routineName, onValueChange = onNameChange, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Nome scheda") }, singleLine = true, shape = RoundedCornerShape(12.dp),
                    leadingIcon = { Icon(Icons.Default.Edit, null, tint = Gold) }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                    Metric("Esercizi", exercises.size.toString(), Modifier.weight(1f))
                    Metric("Serie totali", exercises.sumOf { it.sets }.toString(), Modifier.weight(1f))
                }
                GoldButton("Esporta scheda PDF", Icons.Default.PictureAsPdf, onExport, Modifier.fillMaxWidth(), exercises.isNotEmpty())
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Esercizi inseriti", color = White, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = onAdd) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                    Text("Aggiungi")
                }
            }
        }
        if (exercises.isEmpty()) item { EmptyCard(Icons.Default.FitnessCenter, "Nessun esercizio", "Aggiungi un esercizio dall’archivio.") }
        items(exercises.size) { index ->
            ExerciseRow(exercises[index], index + 1) { deleteIndex = index }
        }
    }
    val index = deleteIndex
    if (index != null && index in exercises.indices) {
        AlertDialog(
            onDismissRequest = { deleteIndex = null },
            title = { Text("Rimuovere l’esercizio?") },
            text = { Text("${exercises[index].name} verrà rimosso dalla scheda e dall’archivio. I risultati già registrati restano nello storico.") },
            confirmButton = { TextButton(onClick = { onDelete(index); deleteIndex = null }) { Text("Rimuovi", color = Red) } },
            dismissButton = { TextButton(onClick = { deleteIndex = null }) { Text("Annulla") } }
        )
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

@Composable
private fun ExerciseRow(ex: Exercise, number: Int? = null, onDelete: (() -> Unit)? = null) {
    ProCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(PanelLight),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Default.FitnessCenter, null, tint = Gold, modifier = Modifier.size(25.dp))
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(ex.name, color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(ex.muscle, color = Muted, fontSize = 13.sp)
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, "Rimuovi ${ex.name}", tint = Muted) }
            } else if (number != null) {
                Text(number.toString(), color = Muted, fontSize = 12.sp)
            }
        }
        Separator()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("${ex.sets} serie", color = Gold, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text("${ex.reps} ripetizioni", color = White, fontSize = 13.sp)
            if (number != null) {
                Spacer(Modifier.weight(1f))
                Text("#$number", color = Muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ExerciseScreen(exercises: List<Exercise>, selectedMuscle: String, onMuscleChange: (String) -> Unit, onAdd: (Exercise) -> Unit) {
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
                    ProChip(muscle, selectedMuscle == muscle) { onMuscleChange(muscle) }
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
        items(filtered) { exercise -> ExerciseRow(exercise) }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProgressScreen(exercises: List<Exercise>, history: List<LogEntry>, save: (String, String, String) -> Unit) {
    var chosen by remember(exercises) { mutableStateOf(exercises.firstOrNull()?.name ?: "") }
    var expanded by remember { mutableStateOf(false) }
    var kg by remember { mutableStateOf("") }
    var reps by remember { mutableStateOf("10") }
    val weight = kg.trim().replace(',', '.').toDoubleOrNull()
    val valid = chosen.isNotBlank() && weight != null && weight.isFinite() && weight >= 0.0 && (reps.toIntOrNull() ?: 0) > 0

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { PageHeading("Carichi e progressi", "Registra le serie e consulta lo storico.") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("Risultati salvati", history.size.toString(), Icons.Default.ShowChart, Modifier.weight(1f))
                StatCard("Esercizi registrati", history.map { it.exercise }.distinct().size.toString(), Icons.Default.FitnessCenter, Modifier.weight(1f))
            }
        }
        item {
            ProCard(Modifier.fillMaxWidth()) {
                SectionHeading("Nuovo risultato")
                if (exercises.isEmpty()) {
                    Text("Aggiungi prima un esercizio nella scheda.", color = Muted, fontSize = 14.sp)
                } else {
                    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                        OutlinedTextField(
                            chosen, {}, readOnly = true, label = { Text("Esercizio") },
                            modifier = Modifier.menuAnchor().fillMaxWidth(),
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                            shape = RoundedCornerShape(12.dp)
                        )
                        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            exercises.forEach { ex ->
                                DropdownMenuItem(text = { Text(ex.name) }, onClick = { chosen = ex.name; expanded = false })
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(kg, { kg = it }, label = { Text("Kg") },
                            modifier = Modifier.weight(1f), singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(12.dp))
                        OutlinedTextField(reps, { reps = it }, label = { Text("Ripetizioni") },
                            modifier = Modifier.weight(1f), singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = RoundedCornerShape(12.dp))
                    }
                }
                GoldButton("Salva risultato", Icons.Default.Check, {
                    save(chosen, kg.trim(), reps.trim())
                    kg = ""
                }, Modifier.fillMaxWidth(), valid)
            }
        }
        item { SectionHeading("Storico", "${history.size} risultati") }
        if (history.isEmpty()) item { EmptyCard(Icons.Default.ShowChart, "Ancora nessun risultato", "Registra il primo carico per iniziare lo storico.") }
        items(history.asReversed()) { entry -> LogCard(entry) }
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
                if (entry.date.isNotBlank()) Text(entry.date, color = Muted, fontSize = 12.sp)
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
        item { PageHeading("Timer recupero", "Gestisci le pause tra una serie e l’altra.") }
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
                            Text(formatTime(remaining), color = White, fontSize = 49.sp, fontWeight = FontWeight.Black, lineHeight = 54.sp)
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
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    listOf(60, 90, 120, 180).forEach { seconds ->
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
