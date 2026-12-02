package com.rohit.jarvis

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Cyan = Color(0xFF00E5FF)
private val Violet = Color(0xFFB57CFF)
private val Green = Color(0xFF3DFF9A)
private val Bg = Color(0xFF05080F)
private val Panel = Color(0xFF0D1524)
private val Muted = Color(0xFF7C8AA5)

class MainActivity : ComponentActivity() {
    val resumeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Cyan, onPrimary = Color.Black, secondary = Violet,
                    background = Bg, onBackground = Color.White,
                    surface = Panel, onSurface = Color.White, surfaceVariant = Color(0xFF16213A),
                ),
            ) { JarvisApp(this) }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
    }
}

private fun granted(ctx: Context, p: String) =
    ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

@Composable
fun JarvisApp(act: MainActivity) {
    var tab by remember { mutableIntStateOf(0) }
    Scaffold(
        containerColor = Bg,
        bottomBar = {
            NavigationBar(containerColor = Panel) {
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 },
                    icon = { Text("◉", fontSize = 18.sp) }, label = { Text("JARVIS") })
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1 },
                    icon = { Text("⚙", fontSize = 18.sp) }, label = { Text("Settings") })
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (tab == 0) HomeScreen(act) else SettingsScreen()
        }
    }
}

// ------------------------------------------------------------------ HOME

@Composable
fun HomeScreen(act: MainActivity) {
    val ctx = LocalContext.current
    val state by Bus.state.collectAsState()
    val log by Bus.log.collectAsState()
    val partial by Bus.partial.collectAsState()
    val error by Bus.error.collectAsState()

    val tick = act.resumeTick.intValue
    val micOk = remember(tick) { granted(ctx, Manifest.permission.RECORD_AUDIO) }
    val notifOk = remember(tick) {
        Build.VERSION.SDK_INT < 33 || granted(ctx, Manifest.permission.POST_NOTIFICATIONS)
    }
    val overlayOk = remember(tick) { Settings.canDrawOverlays(ctx) }
    val batteryOk = remember(tick) {
        (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(ctx.packageName)
    }

    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(log.size, log.lastOrNull()?.text) {
        if (log.isNotEmpty()) listState.animateScrollToItem(log.size - 1)
    }

    val perms = remember {
        if (Build.VERSION.SDK_INT >= 33)
            arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
        else arrayOf(Manifest.permission.RECORD_AUDIO)
    }
    var pendingText by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        act.resumeTick.intValue++
        if (res[Manifest.permission.RECORD_AUDIO] == true) {
            val t = pendingText
            if (t != null) JarvisService.ask(ctx, t) else JarvisService.start(ctx)
        }
        pendingText = null
    }

    fun send() {
        val t = input.trim()
        if (t.isEmpty()) return
        input = ""
        if (micOk) JarvisService.ask(ctx, t) else { pendingText = t; launcher.launch(perms) }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(10.dp))
        Text("J A R V I S", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Cyan)
        OrbCanvas(state, 150.dp)
        Text(
            when (state) {
                JState.OFF -> "Offline"
                JState.IDLE -> "Say “Hello Jarvis”"
                JState.LISTENING -> "Listening…"
                JState.THINKING -> "Thinking…"
                JState.SPEAKING -> "Speaking…"
            },
            color = Color.White, fontSize = 16.sp,
        )
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                when {
                    state != JState.OFF -> JarvisService.stop(ctx)
                    !micOk -> launcher.launch(perms)
                    else -> JarvisService.start(ctx)
                }
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (state == JState.OFF) Cyan else Color(0xFF2A3350),
                contentColor = if (state == JState.OFF) Color.Black else Color.White),
            shape = RoundedCornerShape(50),
        ) { Text(if (state == JState.OFF) "Activate JARVIS" else "Stop JARVIS", fontWeight = FontWeight.SemiBold) }

        if (!micOk) SetupRow("Microphone permission needed", "Allow") { launcher.launch(perms) }
        if (!overlayOk) SetupRow("Show the island over other apps", "Enable") {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
        }
        if (!batteryOk) SetupRow("Keep JARVIS alive in background", "Allow") {
            ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        if (!notifOk) SetupRow("Notifications (keeps service visible)", "Allow") { launcher.launch(perms) }
        if (error.isNotBlank()) Text(error, color = Color(0xFFFF8A80), fontSize = 12.sp, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp))

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(log) { Bubble(it) }
        }
        if (partial.isNotBlank()) Text("“$partial”", color = Green, fontSize = 13.sp, modifier = Modifier.padding(4.dp))

        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Type to JARVIS…", color = Muted) },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
            )
            Spacer(Modifier.size(8.dp))
            Button(onClick = { send() }, shape = RoundedCornerShape(50)) { Text("Send") }
        }
    }
}

@Composable
fun SetupRow(text: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("⚠ $text", Modifier.weight(1f), fontSize = 13.sp, color = Color(0xFFFFB74D))
        TextButton(onClick = onClick) { Text(action) }
    }
}

@Composable
fun Bubble(m: Msg) {
    Row(Modifier.fillMaxWidth(),
        horizontalArrangement = if (m.fromUser) Arrangement.End else Arrangement.Start) {
        Box(
            Modifier.widthIn(max = 300.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(if (m.fromUser) Color(0xFF12324A) else Panel)
                .padding(horizontal = 14.dp, vertical = 9.dp),
        ) { Text(m.text.ifEmpty { "…" }, color = Color.White, fontSize = 15.sp) }
    }
}

@Composable
fun OrbCanvas(state: JState, size: Dp) {
    val inf = rememberInfiniteTransition(label = "orb")
    val rot by inf.animateFloat(0f, 360f,
        infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "rot")
    val pulse by inf.animateFloat(0.92f, 1.08f,
        infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    val col = when (state) {
        JState.LISTENING -> Green
        JState.THINKING -> Violet
        JState.OFF -> Color(0xFF45506B)
        else -> Cyan
    }
    Canvas(Modifier.size(size)) {
        val c = center
        val r = this.size.minDimension / 2
        drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.35f), Color.Transparent), c, r), r * pulse)
        drawCircle(col, r * 0.30f * pulse)
        rotate(rot) {
            drawArc(col, 0f, 110f, false, Offset(c.x - r * 0.8f, c.y - r * 0.8f), Size(r * 1.6f, r * 1.6f), style = Stroke(5f))
            drawArc(col, 180f, 110f, false, Offset(c.x - r * 0.8f, c.y - r * 0.8f), Size(r * 1.6f, r * 1.6f), style = Stroke(5f))
        }
        rotate(-rot * 1.6f) {
            drawArc(col.copy(alpha = 0.7f), 60f, 80f, false, Offset(c.x - r * 0.58f, c.y - r * 0.58f), Size(r * 1.16f, r * 1.16f), style = Stroke(4f))
            drawArc(col.copy(alpha = 0.7f), 240f, 80f, false, Offset(c.x - r * 0.58f, c.y - r * 0.58f), Size(r * 1.16f, r * 1.16f), style = Stroke(4f))
        }
    }
}

// -------------------------------------------------------------- SETTINGS

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var llmKey by remember { mutableStateOf(prefs.llmKey) }
    var picoKey by remember { mutableStateOf(prefs.picoKey) }
    var model by remember { mutableStateOf(prefs.model) }
    var baseUrl by remember { mutableStateOf(prefs.baseUrl) }
    var lang by remember { mutableStateOf(prefs.lang) }
    var islandY by remember { mutableIntStateOf(prefs.islandY) }
    var memory by remember { mutableStateOf(prefs.memory) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Settings", fontSize = 24.sp, fontWeight = FontWeight.Bold)

        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Free keys (no credit card)", color = Cyan, fontWeight = FontWeight.SemiBold)
                Field("AI key (Groq)", llmKey, true, "Get it free: console.groq.com → API Keys") { llmKey = it; prefs.llmKey = it }
                Field("Picovoice AccessKey (“Jarvis” wake word)", picoKey, true,
                    "Get it free: console.picovoice.ai → AccessKey") { picoKey = it; prefs.picoKey = it }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("AI engine", color = Cyan, fontWeight = FontWeight.SemiBold)
                Field("Model", model, false,
                    "llama-3.1-8b-instant = fastest · llama-3.3-70b-versatile = smarter") { model = it; prefs.model = it }
                Field("API base URL", baseUrl, false,
                    "Groq is the default. Any OpenAI-compatible URL works (e.g. Gemini’s OpenAI endpoint).") {
                    baseUrl = it; prefs.baseUrl = it
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Voice language", color = Cyan, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("en-IN" to "English", "hi-IN" to "हिन्दी", "mr-IN" to "मराठी").forEach { (code, name) ->
                        FilterChip(selected = lang == code, onClick = { lang = code; prefs.lang = code },
                            label = { Text(name) })
                    }
                }
                Text("Island height: $islandY dp  (move it next to your camera)", fontSize = 13.sp)
                Slider(value = islandY.toFloat(), onValueChange = { islandY = it.toInt() },
                    onValueChangeFinished = { prefs.islandY = islandY }, valueRange = 0f..60f)
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Memory  (say “Remember that …”)", color = Cyan, fontWeight = FontWeight.SemiBold)
                if (memory.isEmpty()) Text("Nothing remembered yet.", color = Muted, fontSize = 13.sp)
                memory.forEach { Text("• $it", fontSize = 14.sp) }
                if (memory.isNotEmpty()) OutlinedButton(onClick = { prefs.memory = emptyList(); memory = emptyList() }) {
                    Text("Clear memory")
                }
            }
        }

        Button(
            onClick = {
                JarvisService.stop(ctx)
                Handler(Looper.getMainLooper()).postDelayed({
                    if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
                        JarvisService.start(ctx)
                }, 700)
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(50),
        ) { Text("Save & restart JARVIS") }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Field(label: String, value: String, secret: Boolean, hint: String, onChange: (String) -> Unit) {
    Column {
        OutlinedTextField(
            value = value, onValueChange = onChange, label = { Text(label) },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        )
        Text(hint, fontSize = 11.sp, color = Muted, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
    }
}
