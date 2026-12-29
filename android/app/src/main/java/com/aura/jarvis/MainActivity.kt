package com.aura.jarvis

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import java.util.Locale

enum class AssistantPhase(val label: String, val accent: Color) {
    IDLE("STANDBY", Color(0xFF00D4FF)),
    LISTENING("LISTENING", Color(0xFF38F2FF)),
    THINKING("PROCESSING", Color(0xFF7B8CFF)),
    SPEAKING("SPEAKING", Color(0xFF8FF7FF))
}

data class ChatMessage(val fromUser: Boolean, val text: String)

private val BgDeep = Color(0xFF050A14)
private val BgCard = Color(0xFF0C172B)
private val BorderCyan = Color(0x4400D4FF)
private val AccentCyan = Color(0xFF00D4FF)
private val TextPrimary = Color(0xFFEAF7FF)
private val TextMuted = Color(0xFF7FA3C2)

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private lateinit var store: AssistantStore
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val phaseState = mutableStateOf(AssistantPhase.IDLE)
    private val partialTranscript = mutableStateOf("")
    private val messages = mutableStateListOf<ChatMessage>()

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            beginListening()
        } else {
            appendAssistant("Microphone access is needed for voice input. You can still type below.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = AssistantStore(this)
        tts = TextToSpeech(this, this)

        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(createRecognitionListener())
            }
        }

        val greeting = store.userName.takeIf { it.isNotBlank() }?.let { "Good to see you, $it." }
            ?: "Systems ready."
        messages.add(ChatMessage(false, "$greeting Tap the mic or type a command to begin."))

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = AccentCyan,
                    background = BgDeep,
                    surface = BgCard,
                    onBackground = TextPrimary,
                    onSurface = TextPrimary
                )
            ) {
                AuraApp()
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val uk = Locale.UK
            val langResult = tts?.setLanguage(uk)
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.setLanguage(Locale.US)
            }
            tts?.setSpeechRate(1.02f)
            tts?.setPitch(0.96f)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    runOnUiThread { phaseState.value = AssistantPhase.SPEAKING }
                }

                override fun onDone(utteranceId: String?) {
                    runOnUiThread { phaseState.value = AssistantPhase.IDLE }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    runOnUiThread { phaseState.value = AssistantPhase.IDLE }
                }
            })
            ttsReady = true
        }
    }

    private fun createRecognitionListener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            phaseState.value = AssistantPhase.LISTENING
            partialTranscript.value = ""
        }

        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            if (phaseState.value == AssistantPhase.LISTENING) {
                phaseState.value = AssistantPhase.THINKING
            }
        }

        override fun onError(error: Int) {
            partialTranscript.value = ""
            phaseState.value = AssistantPhase.IDLE
        }

        override fun onResults(results: Bundle?) {
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = matches?.firstOrNull().orEmpty().trim()
            partialTranscript.value = ""
            if (text.isNotEmpty()) {
                handleUserInput(text)
            } else {
                phaseState.value = AssistantPhase.IDLE
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            partialTranscript.value = matches?.firstOrNull().orEmpty()
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun toggleMic() {
        when (phaseState.value) {
            AssistantPhase.SPEAKING -> {
                tts?.stop()
                phaseState.value = AssistantPhase.IDLE
            }
            AssistantPhase.LISTENING -> {
                speechRecognizer?.stopListening()
                phaseState.value = AssistantPhase.IDLE
            }
            else -> {
                val granted = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) beginListening() else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    private fun beginListening() {
        val sr = speechRecognizer
        if (sr == null) {
            appendAssistant("Speech recognition isn't available on this device.")
            return
        }
        tts?.stop()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
        }
        sr.startListening(intent)
    }

    private fun handleUserInput(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        messages.add(ChatMessage(true, text))
        phaseState.value = AssistantPhase.THINKING

        when (val local = CommandEngine.handleLocal(this, store, text)) {
            is CommandResult.Reply -> appendAssistant(local.text)
            CommandResult.NeedsAi -> {
                if (store.apiKey.isBlank()) {
                    appendAssistant(
                        "I handle time, battery, alarms, timers, reminders, calls, SMS drafts, math, and memory offline. Add an API key in Settings to unlock full AI answers."
                    )
                } else {
                    // Handled via coroutine in Composable caller if needed; fallback launcher below
                    pendingAiQuery.value = text
                }
            }
        }
    }

    private val pendingAiQuery = mutableStateOf<String?>(null)

    private fun appendAssistant(text: String) {
        messages.add(ChatMessage(false, text))
        if (store.voiceEnabled && ttsReady) {
            val spoken = text.replace("•", "").take(500)
            tts?.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, "aura_${System.currentTimeMillis()}")
        } else {
            phaseState.value = AssistantPhase.IDLE
        }
    }

    @Composable
    private fun AuraApp() {
        val scope = rememberCoroutineScope()
        val listState = rememberLazyListState()
        var inputText by remember { mutableStateOf("") }
        var showMemory by remember { mutableStateOf(false) }
        var showSettings by remember { mutableStateOf(false) }

        val phase = phaseState.value
        val partial = partialTranscript.value

        LaunchedEffect(messages.size) {
            if (messages.isNotEmpty()) {
                listState.animateScrollToItem(messages.lastIndex)
            }
        }

        LaunchedEffect(pendingAiQuery.value) {
            val q = pendingAiQuery.value ?: return@LaunchedEffect
            pendingAiQuery.value = null
            scope.launch {
                val res = AiClient.ask(
                    provider = store.provider,
                    apiKey = store.apiKey,
                    modelOverride = store.modelOverride,
                    systemPrompt = CommandEngine.buildSystemPrompt(store),
                    userMessage = q
                )
                res.onSuccess { appendAssistant(it) }
                    .onFailure { appendAssistant("I couldn't reach ${store.provider.displayName}: ${it.message}") }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF040914), Color(0xFF071225), Color(0xFF040812))
                    )
                )
                .imePadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = AccentCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "AURA",
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp,
                            letterSpacing = 4.sp
                        )
                    }
                    Row {
                        IconButton(onClick = { showMemory = true }) {
                            Icon(Icons.Rounded.Psychology, contentDescription = "Memory", tint = AccentCyan)
                        }
                        IconButton(onClick = { showSettings = true }) {
                            Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = TextMuted)
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                // Holographic Core Avatar
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    HolographicCore(phase = phase)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (partial.isNotBlank()) "\"$partial\"" else phase.label,
                        color = phase.accent,
                        fontSize = 11.sp,
                        letterSpacing = 3.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(Modifier.height(12.dp))

                // Conversation Log
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(messages) { msg ->
                        MessageBubble(msg)
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Input Dock
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Ask AURA...", color = TextMuted) },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentCyan,
                            unfocusedBorderColor = BorderCyan,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedContainerColor = BgCard,
                            unfocusedContainerColor = BgCard
                        ),
                        trailingIcon = {
                            if (inputText.isNotBlank()) {
                                IconButton(onClick = {
                                    handleUserInput(inputText)
                                    inputText = ""
                                }) {
                                    Icon(Icons.Rounded.Send, contentDescription = "Send", tint = AccentCyan)
                                }
                            }
                        }
                    )
                    Spacer(Modifier.width(10.dp))
                    FloatingActionButton(
                        onClick = { toggleMic() },
                        shape = CircleShape,
                        containerColor = phase.accent,
                        contentColor = BgDeep,
                        modifier = Modifier.size(54.dp)
                    ) {
                        Icon(
                            imageVector = when (phase) {
                                AssistantPhase.LISTENING, AssistantPhase.SPEAKING -> Icons.Rounded.Stop
                                else -> Icons.Rounded.Mic
                            },
                            contentDescription = "Voice"
                        )
                    }
                }
            }
        }

        if (showMemory) {
            MemoryDialog(store = store, onDismiss = { showMemory = false })
        }
        if (showSettings) {
            SettingsDialog(store = store, onDismiss = { showSettings = false })
        }
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
private fun HolographicCore(phase: AssistantPhase) {
    val transition = rememberInfiniteTransition(label = "core")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (phase) {
                    AssistantPhase.THINKING -> 2600
                    AssistantPhase.LISTENING -> 4200
                    else -> 12000
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "angle"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (phase == AssistantPhase.IDLE) 2200 else 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Box(modifier = Modifier.size(168.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeOuter = Stroke(width = 4f, cap = StrokeCap.Round)
            drawArc(
                color = phase.accent.copy(alpha = 0.85f * pulse),
                startAngle = angle,
                sweepAngle = 110f,
                useCenter = false,
                style = strokeOuter
            )
            drawArc(
                color = phase.accent.copy(alpha = 0.5f * pulse),
                startAngle = angle + 180f,
                sweepAngle = 95f,
                useCenter = false,
                style = strokeOuter
            )
        }
        Image(
            painter = painterResource(id = R.drawable.jarvis_avatar),
            contentDescription = "AURA avatar",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(142.dp)
                .clip(CircleShape)
                .border(2.dp, phase.accent.copy(alpha = 0.75f * pulse), CircleShape)
        )
    }
}

@Composable
private fun MessageBubble(msg: ChatMessage) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (msg.fromUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            color = if (msg.fromUser) Color(0xFF0E2942) else BgCard,
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (msg.fromUser) 18.dp else 4.dp,
                bottomEnd = if (msg.fromUser) 4.dp else 18.dp
            ),
            border = BorderStroke(1.dp, if (msg.fromUser) AccentCyan.copy(alpha = 0.45f) else BorderCyan),
            modifier = Modifier.widthIn(max = 310.dp)
        ) {
            Text(
                text = msg.text,
                color = TextPrimary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun MemoryDialog(store: AssistantStore, onDismiss: () -> Unit) {
    var memories by remember { mutableStateOf(store.getMemories()) }
    var reminders by remember { mutableStateOf(store.getReminders()) }
    var newFact by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgCard,
        title = { Text("Memory & Reminders", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newFact,
                        onValueChange = { newFact = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Add a fact...", color = TextMuted) },
                        singleLine = true
                    )
                    Spacer(Modifier.width(6.dp))
                    Button(
                        onClick = {
                            store.addMemory(newFact)
                            newFact = ""
                            memories = store.getMemories()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = BgDeep)
                    ) { Text("Add") }
                }
                Text("MEMORIES (${memories.size})", color = AccentCyan, fontSize = 11.sp, letterSpacing = 1.5.sp)
                if (memories.isEmpty()) {
                    Text("No saved facts yet.", color = TextMuted, fontSize = 13.sp)
                } else {
                    memories.take(6).forEachIndexed { idx, fact ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(fact, color = TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            IconButton(onClick = {
                                store.removeMemoryAt(idx)
                                memories = store.getMemories()
                            }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = TextMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                Text("REMINDERS (${reminders.size})", color = AccentCyan, fontSize = 11.sp, letterSpacing = 1.5.sp)
                if (reminders.isEmpty()) {
                    Text("No active reminders.", color = TextMuted, fontSize = 13.sp)
                } else {
                    reminders.take(6).forEachIndexed { idx, rem ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(rem, color = TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            IconButton(onClick = {
                                store.removeReminderAt(idx)
                                reminders = store.getReminders()
                            }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = TextMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = AccentCyan) }
        }
    )
}

@Composable
private fun SettingsDialog(store: AssistantStore, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(store.userName) }
    var voice by remember { mutableStateOf(store.voiceEnabled) }
    var provider by remember { mutableStateOf(store.provider) }
    var apiKey by remember { mutableStateOf(store.apiKey) }
    var model by remember { mutableStateOf(store.modelOverride) }
    var menuOpen by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgCard,
        title = { Text("AURA Settings", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Your Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Spoken Voice (TTS)", color = TextPrimary, fontSize = 14.sp)
                    Switch(
                        checked = voice,
                        onCheckedChange = { voice = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = AccentCyan)
                    )
                }
                Box {
                    OutlinedButton(onClick = { menuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("AI Provider: ${provider.displayName}", color = TextPrimary)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        AiProvider.entries.forEach { entry ->
                            DropdownMenuItem(
                                text = { Text(entry.displayName) },
                                onClick = {
                                    provider = entry
                                    menuOpen = false
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key (optional)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Model Override (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Stored locally on your device only. Leave blank to use built-in offline commands.",
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextMuted) }
        },
        confirmButton = {
            Button(
                onClick = {
                    store.userName = name
                    store.voiceEnabled = voice
                    store.provider = provider
                    store.apiKey = apiKey
                    store.modelOverride = model
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = BgDeep)
            ) { Text("Save") }
        }
    )
}
