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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Black = Color(0xFF101010)
private val Panel = Color(0xFF1C1C1C)
private val Gold = Color(0xFFD4AF37)
private val Muted = Color(0xFFB7B0A0)

data class Exercise(val name:String, val muscle:String, val icon:String, val sets:Int=3, val reps:String="10-12")
data class LogEntry(val exercise:String, val kg:String, val reps:String, val date:String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { BodybuildingPro() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BodybuildingPro() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("bbpro", Context.MODE_PRIVATE) }
    var tab by remember { mutableStateOf(0) }
    var routineName by remember { mutableStateOf("Scheda A - Upper Body") }
    var selectedMuscle by remember { mutableStateOf("Petto") }
    var routines by remember { mutableStateOf(prefs.getString("routines", "Panca piana|Petto|🏋️|4|8-10;Croci manubri|Petto|💪|3|12;Lat machine|Schiena|🦾|4|10;Rematore|Schiena|🏋️|3|10;Squat|Gambe|🦵|4|8-10;Leg press|Gambe|🦵|3|12;Shoulder press|Spalle|🏋️|3|10;Curl bilanciere|Bicipiti|💪|3|10;Push down|Tricipiti|💪|3|12;Crunch|Addominali|🔥|3|15")!!) }
    var logs by remember { mutableStateOf(prefs.getString("logs", "")!!) }
    var newExercise by remember { mutableStateOf("") }
    var kg by remember { mutableStateOf("") }
    var reps by remember { mutableStateOf("10") }
    var restSeconds by remember { mutableIntStateOf(90) }
    var remaining by remember { mutableIntStateOf(0) }
    var timerRunning by remember { mutableStateOf(false) }
    var timer by remember { mutableStateOf<CountDownTimer?>(null) }

    val exercises = remember(routines) {
        routines.split(";").filter { it.isNotBlank() }.mapNotNull {
            val p=it.split("|"); if(p.size>=5) Exercise(p[0],p[1],p[2],p[3].toIntOrNull()?:3,p[4]) else null
        }
    }
    val muscles = listOf("Tutti","Petto","Schiena","Spalle","Gambe","Bicipiti","Tricipiti","Addominali")
    fun saveRoutines(s:String) { routines=s; prefs.edit().putString("routines",s).apply() }
    fun saveLog(entry:String) { logs = if(logs.isBlank()) entry else "$logs\n$entry"; prefs.edit().putString("logs",logs).apply() }

    MaterialTheme(colorScheme = darkColorScheme(primary=Gold, background=Black, surface=Panel, onPrimary=Black, onBackground=Color.White, onSurface=Color.White)) {
        Scaffold(containerColor=Black, topBar={
            Column(Modifier.fillMaxWidth().background(Black).padding(horizontal=20.dp, vertical=16.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("BB", color=Gold, fontSize=28.sp, fontWeight=FontWeight.Black)
                    Spacer(Modifier.width(10.dp))
                    Column { Text("BODYBUILDING PRO", color=Color.White, fontWeight=FontWeight.Bold, letterSpacing=2.sp); Text("TRAIN • TRACK • IMPROVE", color=Gold, fontSize=10.sp, letterSpacing=2.sp) }
                }
            }
        }, bottomBar={
            NavigationBar(containerColor=Panel, contentColor=Gold) {
                listOf("Home","Scheda","Esercizi","Progressi","Timer").forEachIndexed { i,s ->
                    NavigationBarItem(selected=tab==i,onClick={tab=i},icon={ Icon(listOf(Icons.Default.Home,Icons.Default.List,Icons.Default.FitnessCenter,Icons.Default.ShowChart,Icons.Default.Timer)[i],null) },label={Text(s)},colors=NavigationBarItemDefaults.colors(selectedIconColor=Gold,selectedTextColor=Gold,indicatorColor=Gold.copy(alpha=.15f),unselectedIconColor=Muted,unselectedTextColor=Muted))
                }
            }
        }) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(horizontal=16.dp)) {
                when(tab) {
                    0 -> {
                        Text("IL TUO ALLENAMENTO", color=Muted, fontSize=12.sp, letterSpacing=2.sp)
                        Text("Costruisci la tua\nversione migliore.", color=Color.White, fontSize=29.sp, fontWeight=FontWeight.Bold, lineHeight=34.sp)
                        Spacer(Modifier.height(18.dp))
                        GoldCard { Text("SCHEDA ATTIVA", color=Gold, fontSize=11.sp); Text(routineName, color=Color.White, fontSize=20.sp, fontWeight=FontWeight.Bold); Text("${exercises.size} esercizi • programma personalizzabile", color=Muted) }
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                            StatCard("ESERCIZI",exercises.size.toString(),Modifier.weight(1f))
                            StatCard("SESSIONI",logs.lines().count { it.isNotBlank() }.toString(),Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(18.dp))
                        Text("ACCESSO RAPIDO", color=Gold, fontWeight=FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        listOf("Crea o modifica la scheda" to 1,"Consulta l'archivio esercizi" to 2,"Registra carichi e ripetizioni" to 3,"Avvia il timer recupero" to 4).forEach { (s,t) ->
                            Card(Modifier.fillMaxWidth().padding(vertical=4.dp).clickable { tab=t }, colors=CardDefaults.cardColors(containerColor=Panel)) { Text("›  $s", Modifier.padding(16.dp), color=Color.White) }
                        }
                    }
                    1 -> {
                        SectionTitle("LA TUA SCHEDA","Personalizza il programma")
                        OutlinedTextField(routineName,{routineName=it},label={Text("Nome scheda")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                        Spacer(Modifier.height(10.dp))
                        Text("ESERCIZI INSERITI", color=Gold, fontWeight=FontWeight.Bold)
                        LazyColumn(Modifier.weight(1f)) {
                            items(exercises) { ex -> ExerciseRow(ex, onDelete={
                                saveRoutines(exercises.filterNot { it==ex }.joinToString(";") { "${it.name}|${it.muscle}|${it.icon}|${it.sets}|${it.reps}" })
                            }) }
                        }
                        Button(onClick={exportPdf(ctx,routineName,exercises)},modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Black)) { Icon(Icons.Default.PictureAsPdf,null); Spacer(Modifier.width(8.dp)); Text("ESPORTA SCHEDA IN PDF",fontWeight=FontWeight.Bold) }
                    }
                    2 -> {
                        SectionTitle("ARCHIVIO ESERCIZI","Seleziona un gruppo muscolare")
                        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            muscles.take(4).forEach { m -> FilterChip(selected=selectedMuscle==m,onClick={selectedMuscle=m},label={Text(m)},colors=FilterChipDefaults.filterChipColors(selectedContainerColor=Gold,selectedLabelColor=Black)) }
                        }
                        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) { muscles.drop(4).forEach { m -> FilterChip(selected=selectedMuscle==m,onClick={selectedMuscle=m},label={Text(m)},colors=FilterChipDefaults.filterChipColors(selectedContainerColor=Gold,selectedLabelColor=Black)) } }
                        LazyColumn(Modifier.weight(1f)) {
                            items(exercises.filter { selectedMuscle=="Tutti" || it.muscle==selectedMuscle }) { ex -> ExerciseRow(ex) }
                        }
                        OutlinedTextField(newExercise,{newExercise=it},label={Text("Nuovo esercizio")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                        Button(onClick={
                            if(newExercise.isNotBlank()) { saveRoutines((routines.trimEnd(';')+";${newExercise}|$selectedMuscle|🏋️|3|10-12").trimStart(';')); newExercise="" }
                        },modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Black)) { Text("AGGIUNGI ALL'ARCHIVIO") }
                    }
                    3 -> {
                        SectionTitle("CARICHI & PROGRESSI","Registra i tuoi risultati")
                        var chosen by remember { mutableStateOf(exercises.firstOrNull()?.name ?: "") }
                        var expanded by remember { mutableStateOf(false) }
                        ExposedDropdownMenuBox(expanded=expanded,onExpandedChange={expanded=it}) {
                            OutlinedTextField(chosen,{chosen=it},readOnly=true,label={Text("Esercizio")},modifier=Modifier.menuAnchor().fillMaxWidth(),trailingIcon={ExposedDropdownMenuDefaults.TrailingIcon(expanded)})
                            ExposedDropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) { exercises.forEach { DropdownMenuItem(text={Text(it.name)},onClick={chosen=it.name;expanded=false}) } }
                        }
                        OutlinedTextField(kg,{kg=it},label={Text("Carico (kg)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(reps,{reps=it},label={Text("Ripetizioni")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth())
                        Button(onClick={
                            if(kg.isNotBlank() && chosen.isNotBlank()) { saveLog("$chosen|$kg kg|$reps reps|${SimpleDateFormat("dd/MM/yyyy",Locale.ITALY).format(Date())}"); kg="" }
                        },modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Black)) { Text("SALVA RISULTATO") }
                        Spacer(Modifier.height(14.dp)); Text("STORICO",color=Gold,fontWeight=FontWeight.Bold)
                        LazyColumn { items(logs.lines().filter{it.isNotBlank()}.reversed()) { line -> Card(Modifier.fillMaxWidth().padding(vertical=3.dp),colors=CardDefaults.cardColors(containerColor=Panel)) { Text(line.replace("|","  •  "),Modifier.padding(12.dp),color=Color.White) } } }
                    }
                    4 -> {
                        SectionTitle("TIMER RECUPERO","Gestisci le pause tra le serie")
                        Spacer(Modifier.height(35.dp))
                        Text(String.format("%02d:%02d",remaining/60,remaining%60),Modifier.fillMaxWidth(),color=Gold,fontSize=64.sp,fontWeight=FontWeight.Bold,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                        Text(if(timerRunning) "RECUPERO IN CORSO" else "PRONTO",Modifier.fillMaxWidth(),color=Muted,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                        Spacer(Modifier.height(28.dp))
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                            listOf(60,90,120,180).forEach { s -> FilterChip(selected=restSeconds==s,onClick={restSeconds=s;remaining=s;timer?.cancel();timerRunning=false},label={Text("${s/60} min" + if(s%60>0) " 30s" else "")},colors=FilterChipDefaults.filterChipColors(selectedContainerColor=Gold,selectedLabelColor=Black)) }
                        }
                        Spacer(Modifier.height(22.dp))
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                            Button(onClick={
                                if(!timerRunning) { remaining=if(remaining<=0) restSeconds else remaining; timerRunning=true
                                    timer=object:CountDownTimer(remaining*1000L,1000){ override fun onTick(ms:Long){remaining=((ms+999)/1000).toInt()}; override fun onFinish(){remaining=0;timerRunning=false;Toast.makeText(ctx,"Recupero terminato!",Toast.LENGTH_LONG).show()} }.start()
                                }
                            },modifier=Modifier.weight(1f),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Black)) { Text(if(timerRunning) "IN CORSO" else "AVVIA") }
                            OutlinedButton(onClick={timer?.cancel();timerRunning=false;remaining=0},modifier=Modifier.weight(1f)) { Text("RESET") }
                        }
                    }
                }
            }
        }
    }
}

@Composable fun GoldCard(content:@Composable ColumnScope.()->Unit) { Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(18.dp)) { Column(Modifier.padding(18.dp),content=content) } }
@Composable fun StatCard(label:String,value:String,modifier:Modifier=Modifier) { Card(modifier,colors=CardDefaults.cardColors(containerColor=Panel)) { Column(Modifier.padding(16.dp)) { Text(label,color=Muted,fontSize=10.sp); Text(value,color=Gold,fontSize=27.sp,fontWeight=FontWeight.Bold) } } }
@Composable fun SectionTitle(title:String,sub:String) { Text(title,color=Gold,fontWeight=FontWeight.Black,fontSize=23.sp); Text(sub,color=Muted,fontSize=13.sp); Spacer(Modifier.height(14.dp)) }
@Composable fun ExerciseRow(ex:Exercise,onDelete:(()->Unit)?=null) { Card(Modifier.fillMaxWidth().padding(vertical=4.dp),colors=CardDefaults.cardColors(containerColor=Panel)) { Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically) { Text(ex.icon,fontSize=26.sp); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text(ex.name,color=Color.White,fontWeight=FontWeight.Bold); Text("${ex.muscle} • ${ex.sets} serie • ${ex.reps} rip.",color=Muted,fontSize=12.sp) }; if(onDelete!=null) IconButton(onClick=onDelete) { Icon(Icons.Default.Delete,null,tint=Gold) } } } }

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
