package ai.antigem.ui.components

import android.Manifest
import android.content.Intent
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.TransferableContent
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import ai.antigem.theme.isAppInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ImageNotSupported
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import android.net.Uri
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import ai.antigem.domain.model.AiModel
import ai.antigem.domain.model.ChatAttachment
import ai.antigem.domain.model.ModelFamily
import ai.antigem.domain.model.ModelQuota
import ai.antigem.domain.model.ThinkingPreference
import ai.antigem.theme.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import ai.antigem.i18n.L

/**
 * Elegant 4-bar audio waveform icon matching Claude's signature voice mode button.
 */
@Composable
fun ClaudeWaveformIcon(
    modifier: Modifier = Modifier,
    color: Color = Color.Black
) {
    Canvas(modifier = modifier.size(16.dp)) {
        val barWidth = 2.2.dp.toPx()
        val spacing = 1.8.dp.toPx()
        val heights = listOf(0.35f, 0.75f, 1.0f, 0.5f)
        val totalWidth = heights.size * barWidth + (heights.size - 1) * spacing
        val startX = (size.width - totalWidth) / 2f
        val centerY = size.height / 2f

        heights.forEachIndexed { index, fraction ->
            val barHeight = size.height * fraction
            val x = startX + index * (barWidth + spacing)
            val top = centerY - barHeight / 2f
            drawRoundRect(
                color = color,
                topLeft = Offset(x, top),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

/**
 * Live audio waveform visualizer that dynamically draws bars reflecting
 * real-time microphone input volume amplitude.
 */
@Composable
fun LiveAudioWaveform(
    amplitudes: List<Float>,
    isPaused: Boolean,
    modifier: Modifier = Modifier,
    barColor: Color = ai.antigem.theme.AppColors.danger
) {
    Canvas(modifier = modifier) {
        val count = amplitudes.size.coerceAtLeast(1)
        val spacing = 2.dp.toPx()
        val totalSpacing = spacing * (count - 1)
        val availableWidth = size.width - totalSpacing
        val barWidth = (availableWidth / count).coerceIn(2.dp.toPx(), 4.dp.toPx())
        val maxHeight = size.height
        val midY = maxHeight / 2f

        for (i in amplitudes.indices) {
            val amp = amplitudes[i]
            val barHeight = (maxHeight * amp).coerceAtLeast(3.dp.toPx())
            val x = i * (barWidth + spacing)
            val top = midY - (barHeight / 2f)

            drawRoundRect(
                color = if (isPaused) barColor.copy(alpha = 0.35f) else barColor,
                topLeft = Offset(x, top),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

/**
 * Claude Android style unified input bar:
 * - Single rounded container enclosing text field, attachments, [+] button, model selector pill, and voice recorder / send button.
 * - Dynamic microphone icon with native MediaRecorder audio recording, stop & attach, or direct send.
 */
/**
 * Lets the keyboard insert images into the box (Gboard asks the box which content it takes; without this it says
 * "AntiGem doesn't support image insertion here") and lets Paste take a copied image. The files go to [onUris]; any text
 * is left for the box to insert as usual.
 */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.pastedFilesReceiver(onUris: (List<Uri>) -> Unit): Modifier = contentReceiver(object : ReceiveContentListener {
    override fun onReceive(transferableContent: TransferableContent): TransferableContent? {
        val uris = mutableListOf<Uri>()
        val rest = transferableContent.consume { item -> item.uri?.also { uris += it } != null }
        if (uris.isNotEmpty()) onUris(uris)
        return rest
    }
})

@Composable
fun ChatInputBar(
    selectedModel: AiModel,
    quota: ModelQuota?,
    thinkingPreference: ThinkingPreference,
    /** The typed text; the keyboard edits it directly, so typing never waits on the screen redrawing. */
    textFieldState: TextFieldState,
    onOpenModelSelector: () -> Unit,
    onOpenThinkingSelector: () -> Unit,
    isStreaming: Boolean,
    isBackgroundActive: Boolean = false,
    onSendMessage: (String) -> Unit,
    onStopStreaming: () -> Unit,
    attachments: List<ChatAttachment> = emptyList(),
    isUploadingAttachment: Boolean = false,
    /** Files being copied to the agent's machine: attachment id → 0..1. */
    attachmentProgress: Map<String, Float> = emptyMap(),
    onRemoveAttachment: (String) -> Unit = {},
    onAddAttachment: (ChatAttachment) -> Unit = {},
    onAttachClick: () -> Unit = {},
    /**
     * Images or files put into the box from outside: the keyboard's clipboard or image insert (Gboard), or Paste of a
     * copied image. They become attachments; pasted text still goes into the box. Null: the box takes text only.
     */
    onPasteUris: ((List<Uri>) -> Unit)? = null,
    onTranscribeAudioFile: ((File, onDone: (String) -> Unit, onError: (String) -> Unit) -> Unit)? = null,
    isTranscribingAudio: Boolean = false,
    speechManager: ai.antigem.data.audio.SpeechTranscriber? = null,
    cascadeId: String = "",
    isOnline: Boolean = true,
    isAuth: Boolean = true,
    /** Shown when sending is blocked because [isOnline] is false. */
    offlineMessage: String = L.components.chatInputBar.serverIsOfflineStartTheServer,
    /** The agent cannot read audio (Claude): the mic records and transcribes to text instead of attaching a file. */
    voiceNotesAsText: Boolean = false,
    /** The agent has no voice input: no dictation or voice-note buttons; Send stays in their place. */
    voiceEnabled: Boolean = true,
    /**
     * The agent's model takes audio (Antigravity): the mic records a voice note it hears. Off: only dictation (the
     * speech becomes text in the box), and an inactive Send where the mic was.
     */
    voiceNotesEnabled: Boolean = true,
    focusRequester: FocusRequester = remember { FocusRequester() },
    /** Messages sent while the agent was working, waiting to be delivered (card above the box). */
    queuedMessages: List<ai.antigem.domain.model.QueuedMessage> = emptyList(),
    onSendQueuedNow: (String) -> Unit = {},
    onDeleteQueued: (String) -> Unit = {},
    /** Antigravity chats: start a live voice call with the agent (null = no call button). */
    onStartVoiceCall: (() -> Unit)? = null,
    /** A voice call is running (the call button lights up and opens it). */
    voiceCallActive: Boolean = false,
    /**
     * The text box fills the height it is given (pass a [modifier] with a weight): a big editor, with the buttons row
     * still at its bottom. Its button shows in the box's top-right corner from the third line of text on.
     */
    expanded: Boolean = false,
    onExpandedChange: (Boolean) -> Unit = {},
    petSettings: ai.antigem.ui.components.pet.PetSettings? = null,
    onOpenPetsSettings: (() -> Unit)? = null,
    topControls: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()
    val isDark = isAppInDarkTheme()

    // Audio recording & Speech-to-Text state
    var recordMode by remember { mutableStateOf(AudioRecordMode.VOICE_NOTE) }
    var isLiveDictating by remember { mutableStateOf(false) }
    var isDictationPaused by remember { mutableStateOf(false) }
    var baseTextBeforeDictation by remember { mutableStateOf("") }
    var pendingActionAfterPermission by remember { mutableStateOf<String?>(null) }

    var isRecordingAudio by remember { mutableStateOf(false) }
    var isRecordingPaused by remember { mutableStateOf(false) }
    var recordingDurationSeconds by remember { mutableIntStateOf(0) }
    var mediaRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var currentRecordingFile by remember { mutableStateOf<File?>(null) }
    var recordingJob by remember { mutableStateOf<Job?>(null) }
    val waveformAmplitudes = remember { mutableStateListOf<Float>() }

    // Stream live waveform amplitudes from AGY speech manager when active
    LaunchedEffect(isRecordingAudio, isLiveDictating, recordMode, speechManager) {
        if ((isRecordingAudio || isLiveDictating) && speechManager != null) {
            speechManager.latestAmplitude.collect { amp ->
                if (waveformAmplitudes.size >= 24) {
                    waveformAmplitudes.removeAt(0)
                }
                waveformAmplitudes.add(amp)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                mediaRecorder?.stop()
                mediaRecorder?.release()
            } catch (_: Exception) {}
            speechManager?.cancelTranscriptionSession()
        }
    }

    fun startAudioRecording() {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) {
            return
        }

        // set until the recorder has started, so a failed prepare()/start() releases it
        var unstartedRecorder: MediaRecorder? = null
        try {
            val audioFile = File(context.cacheDir, "voice_note_${System.currentTimeMillis()}.m4a")
            currentRecordingFile = audioFile

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            unstartedRecorder = recorder

            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioEncodingBitRate(128000)
            recorder.setAudioSamplingRate(44100)
            recorder.setOutputFile(audioFile.absolutePath)
            recorder.prepare()
            recorder.start()
            unstartedRecorder = null

            mediaRecorder = recorder
            isRecordingAudio = true
            isRecordingPaused = false
            recordingDurationSeconds = 0
            waveformAmplitudes.clear()
            repeat(24) { waveformAmplitudes.add(0.08f) }

            recordingJob = coroutineScope.launch {
                var msElapsed = 0L
                while (isRecordingAudio && isActive) {
                    delay(50)
                    if (!isRecordingPaused) {
                        msElapsed += 50
                        if (msElapsed >= 1000) {
                            msElapsed -= 1000
                            recordingDurationSeconds++
                        }

                        val maxAmp = try {
                            recorder.maxAmplitude
                        } catch (_: Exception) { 0 }

                        val normalized = (maxAmp.toFloat() / 22000f).coerceIn(0f, 1f)
                        val target = (normalized * 0.92f + 0.08f).coerceIn(0.08f, 1f)

                        if (waveformAmplitudes.size >= 24) {
                            waveformAmplitudes.removeAt(0)
                        }
                        waveformAmplitudes.add(target)
                    } else {
                        if (waveformAmplitudes.size >= 24) {
                            waveformAmplitudes.removeAt(0)
                        }
                        val last = waveformAmplitudes.lastOrNull() ?: 0.08f
                        waveformAmplitudes.add((last * 0.85f).coerceAtLeast(0.08f))
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("ChatInputBar", "Failed to start recording: ${e.message}")
            unstartedRecorder?.let { runCatching { it.release() } }
            Toast.makeText(context, L.components.chatInputBar.couldNotStartAudioRecording, Toast.LENGTH_SHORT).show()
        }
    }

    fun togglePauseAudioRecording() {
        if (recordMode == AudioRecordMode.TRANSCRIBE) {
            if (isRecordingPaused) speechManager?.resumeTranscriptionSession() else speechManager?.pauseTranscriptionSession()
            isRecordingPaused = !isRecordingPaused
            return
        }
        val rec = mediaRecorder ?: return
        try {
            if (isRecordingPaused) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    rec.resume()
                }
                isRecordingPaused = false
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    rec.pause()
                }
                isRecordingPaused = true
            }
        } catch (e: Exception) {
            Log.w("ChatInputBar", "Error toggling pause: ${e.message}")
        }
    }

    var startLiveDictationAction by remember { mutableStateOf<() -> Unit>({}) }
    var startAutoTranscribeAction by remember { mutableStateOf<() -> Unit>({}) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            when (pendingActionAfterPermission) {
                "LIVE_DICTATION" -> startLiveDictationAction()
                "AUTO_TRANSCRIBE" -> startAutoTranscribeAction()
                else -> startAudioRecording()
            }
        } else {
            Toast.makeText(context, L.components.chatInputBar.microphonePermissionRequiredForSpeech, Toast.LENGTH_SHORT).show()
        }
        pendingActionAfterPermission = null
    }

    fun triggerMicClick() {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (hasPermission) {
            startAudioRecording()
        } else {
            pendingActionAfterPermission = "AUDIO_RECORDING"
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun cancelAudioRecording() {
        if (recordMode == AudioRecordMode.TRANSCRIBE) {
            speechManager?.cancelTranscriptionSession()
        }
        val file = currentRecordingFile
        recordingJob?.cancel()
        try {
            mediaRecorder?.stop()
            mediaRecorder?.release()
        } catch (_: Exception) {}
        finally {
            mediaRecorder = null
            isRecordingAudio = false
            isRecordingPaused = false
            currentRecordingFile = null
            recordingDurationSeconds = 0
            waveformAmplitudes.clear()
            recordMode = AudioRecordMode.VOICE_NOTE
        }
        file?.delete()
    }

    fun startLiveDictation() {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPerm) {
            pendingActionAfterPermission = "LIVE_DICTATION"
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }

        val sm = speechManager
        if (sm == null) {
            Toast.makeText(context, L.components.chatInputBar.speechServiceUnavailable, Toast.LENGTH_SHORT).show()
            return
        }

        baseTextBeforeDictation = textFieldState.text.toString()
        isLiveDictating = true
        isDictationPaused = false
        recordMode = AudioRecordMode.LIVE_DICTATION

        val selStart = textFieldState.selection.start.coerceIn(0, textFieldState.text.length)
        val selEnd = textFieldState.selection.end.coerceIn(0, textFieldState.text.length)
        val pre = textFieldState.text.substring(0, selStart)
        val post = textFieldState.text.substring(selEnd)

        sm.startTranscriptionSession(
            scope = coroutineScope,
            cascadeId = cascadeId,
            preCursorText = pre,
            postCursorText = post,
            onPartialText = { partial ->
                val sep = if (baseTextBeforeDictation.isNotBlank() && !baseTextBeforeDictation.endsWith(" ")) " " else ""
                val combined = baseTextBeforeDictation + sep + partial
                textFieldState.setTextAndPlaceCursorAtEnd(combined)
            },
            onFinalText = { finalText ->
                val sep = if (baseTextBeforeDictation.isNotBlank() && !baseTextBeforeDictation.endsWith(" ")) " " else ""
                val combined = baseTextBeforeDictation + sep + finalText
                textFieldState.setTextAndPlaceCursorAtEnd(combined)
                baseTextBeforeDictation = combined
            },
            onError = { err ->
                Toast.makeText(context, L.components.chatInputBar.dictationErr(err), Toast.LENGTH_SHORT).show()
                isLiveDictating = false
                isDictationPaused = false
                recordMode = AudioRecordMode.VOICE_NOTE
            }
        )
    }
    startLiveDictationAction = { startLiveDictation() }

    fun stopLiveDictation() {
        // The field already shows every utterance (finals via onFinalText, the unfinished one via onPartialText), so
        // stop adds nothing; appending the stop text again duplicated it once the utterance had been finalized.
        speechManager?.stopTranscriptionSession()
        isLiveDictating = false
        isDictationPaused = false
        recordMode = AudioRecordMode.VOICE_NOTE
    }

    fun startAutoTranscribe() {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPerm) {
            pendingActionAfterPermission = "AUTO_TRANSCRIBE"
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }

        val sm = speechManager
        if (sm == null) {
            Toast.makeText(context, L.components.chatInputBar.speechServiceUnavailable, Toast.LENGTH_SHORT).show()
            return
        }

        baseTextBeforeDictation = textFieldState.text.toString()
        recordMode = AudioRecordMode.TRANSCRIBE
        isRecordingAudio = true
        isRecordingPaused = false
        recordingDurationSeconds = 0
        waveformAmplitudes.clear()
        repeat(24) { waveformAmplitudes.add(0.08f) }

        recordingJob = coroutineScope.launch {
            while (isRecordingAudio && isActive) {
                delay(1000)
                if (!isRecordingPaused) {
                    recordingDurationSeconds++
                }
            }
        }

        val selStart = textFieldState.selection.start.coerceIn(0, textFieldState.text.length)
        val selEnd = textFieldState.selection.end.coerceIn(0, textFieldState.text.length)
        val pre = textFieldState.text.substring(0, selStart)
        val post = textFieldState.text.substring(selEnd)

        sm.startTranscriptionSession(
            scope = coroutineScope,
            cascadeId = cascadeId,
            preCursorText = pre,
            postCursorText = post,
            onPartialText = { /* In auto transcribe mode, we finalize upon tapping stop */ },
            onFinalText = { finalText ->
                val sep = if (baseTextBeforeDictation.isNotBlank() && !baseTextBeforeDictation.endsWith(" ")) " " else ""
                val combined = baseTextBeforeDictation + sep + finalText
                textFieldState.setTextAndPlaceCursorAtEnd(combined)
            },
            onError = { err ->
                Toast.makeText(context, L.components.chatInputBar.transcribeErr(err), Toast.LENGTH_SHORT).show()
                cancelAudioRecording()
            }
        )
    }
    startAutoTranscribeAction = { startAutoTranscribe() }

    fun stopAudioRecording(andSend: Boolean) {
        val currentMode = recordMode
        val dur = recordingDurationSeconds
        recordingJob?.cancel()

        if (currentMode == AudioRecordMode.TRANSCRIBE) {
            speechManager?.stopTranscriptionSession { finalText ->
                if (finalText.isNotBlank()) {
                    val cur = baseTextBeforeDictation
                    val sep = if (cur.isNotBlank() && !cur.endsWith(" ")) " " else ""
                    val combined = cur + sep + finalText
                    textFieldState.setTextAndPlaceCursorAtEnd(combined)
                    if (andSend) {
                        if (!isAuth) {
                            Toast.makeText(context, L.components.chatInputBar.pleaseSignInFirstToSend, Toast.LENGTH_SHORT).show()
                        } else {
                            onSendMessage(combined.trim())
                            textFieldState.clearText()
                        }
                    }
                } else {
                    Toast.makeText(context, L.components.chatInputBar.noSpeechRecognized, Toast.LENGTH_SHORT).show()
                }
            }
            isRecordingAudio = false
            isRecordingPaused = false
            recordingDurationSeconds = 0
            waveformAmplitudes.clear()
            recordMode = AudioRecordMode.VOICE_NOTE
            return
        }

        val file = currentRecordingFile
        try {
            mediaRecorder?.stop()
            mediaRecorder?.release()
        } catch (e: Exception) {
            Log.w("ChatInputBar", "Error stopping recorder: ${e.message}")
        } finally {
            mediaRecorder = null
            isRecordingAudio = false
            isRecordingPaused = false
            currentRecordingFile = null
            recordingDurationSeconds = 0
            waveformAmplitudes.clear()
            recordMode = AudioRecordMode.VOICE_NOTE
        }

        if (file != null && file.exists() && file.length() > 0) {
            val att = ChatAttachment(
                id = UUID.randomUUID().toString(),
                name = "Voice Note (${formatAudioDuration(dur)})",
                path = file.absolutePath,
                isAudio = true,
                durationSeconds = dur,
                size = file.length(),
                mimeType = "audio/mp4"
            )

            if (andSend) {
                if (!isAuth) {
                    Toast.makeText(context, L.components.chatInputBar.pleaseSignInFirstToSend, Toast.LENGTH_SHORT).show()
                    onAddAttachment(att)
                } else {
                    onAddAttachment(att)
                    val trimmed = textFieldState.text.toString().trim()
                    onSendMessage(trimmed)
                    textFieldState.clearText()
                }
            } else {
                onAddAttachment(att)
            }
        }
    }

    // derived, so the bar redraws only when the box turns empty / non-empty, not on every key press
    val hasText by remember(textFieldState) { derivedStateOf { textFieldState.text.isNotBlank() } }
    val canSend = hasText || attachments.isNotEmpty()
    // attachments still being prepared or copied must be ready first (they go with the message)
    val attachmentsBusy = isUploadingAttachment || attachmentProgress.isNotEmpty()
    val familyColor = if (selectedModel.family == ModelFamily.CLAUDE) ClaudeTerracotta else GeminiBlue
    val fileLinkHandler = LocalFileLinkHandler.current
    var previewImageUrl by remember { mutableStateOf<String?>(null) }
    // lines of the typed text (all of them, also those scrolled out of the 6-line box): the expand button from 3 on
    var textLineCount by remember { mutableIntStateOf(0) }
    val showExpandButton = expanded || textLineCount >= 3
    val talkBackOn = rememberTalkBackOn()
    // a voice note replaces the text box with the recording row: back to the normal size
    LaunchedEffect(isRecordingAudio) { if (isRecordingAudio && expanded) onExpandedChange(false) }

    if (previewImageUrl != null) {
        FullScreenImageDialog(
            imageUrl = previewImageUrl!!,
            title = L.components.chatInputBar.attachmentPreview,
            onDismiss = { previewImageUrl = null }
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(ai.antigem.theme.chatPartBackground())
    ) {
        val reduceMotion = rememberReduceMotion()
        val haptic = LocalHapticFeedback.current
        val isCosmicTheme = ai.antigem.theme.ThemeManager.current.id == "antigravity_cosmic"
        val densityObj = androidx.compose.ui.platform.LocalDensity.current
        val imeOpen = if (petSettings?.hideWithKeyboard == true) {
            WindowInsets.ime.getBottom(densityObj) > 0
        } else false
        val showCompanions = petSettings != null && petSettings.dockCompanions && !expanded && !isRecordingAudio && !imeOpen
        val inputAccent = when {
            isRecordingAudio -> if (isRecordingPaused) AppColors.warning else AppColors.danger
            isLiveDictating -> MaterialTheme.colorScheme.primary
            isCosmicTheme -> Color(0xFF8B7BFF)
            else -> null
        }
        val composerBaseTint = if (isCosmicTheme && isDark) Color(0xFF13141F).copy(alpha = 0.88f) else DesignGlass.TintDark

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (expanded) Modifier.fillMaxHeight() else Modifier)
        ) {
            if (queuedMessages.isNotEmpty()) {
                if (topControls != null && !expanded) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        topControls()
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    QueuedMessagesCard(
                        messages = queuedMessages,
                        onSendNow = onSendQueuedNow,
                        onDelete = onDeleteQueued
                    )
                }
            }

            val topAreaControls = queuedMessages.isEmpty() && topControls != null && !expanded
            val companionsPerchPx = with(densityObj) { 56.dp.roundToPx() }
            val surfaceTopGapPx = with(densityObj) { 2.dp.roundToPx() }
            androidx.compose.ui.layout.Layout(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (expanded) Modifier.weight(1f) else Modifier),
                content = {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (topAreaControls) {
                            topControls!!()
                        }
                    }
                    SoftGlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .padding(top = 2.dp, bottom = 6.dp)
                            .then(
                                if (reduceMotion) Modifier
                                else Modifier.animateContentSize(animationSpec = MotionTokens.SizeSpring)
                            )
                            .then(if (expanded) Modifier.fillMaxHeight() else Modifier),
                        shape = DesignRadii.glassShape,
                        baseColor = composerBaseTint,
                        level = GlassLevel.ELEVATED,
                        accent = inputAccent,
                        shadowElevation = DesignElevation.floating,
                        blurRadius = DesignGlass.BlurRadius,
                        useLiveBackdrop = true
                    ) {
                if (isRecordingAudio) {
                    val pulseAlpha = if (reduceMotion) 0.9f else {
                        val infiniteTransition = rememberInfiniteTransition(label = "recPulse")
                        val anim by infiniteTransition.animateFloat(
                            initialValue = 0.30f,
                            targetValue = 1f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(600, easing = FastOutSlowInEasing),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "recAlpha"
                        )
                        anim
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Pulsing red recording dot (steady amber if paused)
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isRecordingPaused) ai.antigem.theme.AppColors.warning
                                    else ai.antigem.theme.AppColors.danger.copy(alpha = pulseAlpha)
                                )
                                // TalkBack says "Recording" / "Recording paused" (remembered: the pulse redraws this every frame)
                                .then(remember(isRecordingPaused) {
                                    Modifier.semantics {
                                        contentDescription = if (isRecordingPaused) L.components.a11y.recordingPaused else L.components.a11y.recording
                                        liveRegion = LiveRegionMode.Polite
                                    }
                                })
                        )

                        Spacer(modifier = Modifier.width(6.dp))

                        // Duration timer
                        Text(
                            text = formatAudioDuration(recordingDurationSeconds),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = if (isRecordingPaused) ai.antigem.theme.AppColors.warning else MaterialTheme.colorScheme.onSurface
                        )

                        if (recordMode == AudioRecordMode.TRANSCRIBE) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = ClaudeTerracotta.copy(alpha = 0.15f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.GraphicEq,
                                        contentDescription = null,
                                        modifier = Modifier.size(10.dp),
                                        tint = ClaudeTerracotta
                                    )
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Text(
                                        text = L.components.chatInputBar.transcribe,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ClaudeTerracotta
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        // Real-time live audio waveform visualizer based on speaking volume
                        LiveAudioWaveform(
                            amplitudes = waveformAmplitudes,
                            isPaused = isRecordingPaused,
                            modifier = Modifier
                                .weight(1f)
                                .height(26.dp)
                                .padding(horizontal = 4.dp)
                                .clearAndSetSemantics { },
                            barColor = if (isRecordingPaused) ai.antigem.theme.AppColors.warning else ai.antigem.theme.AppColors.danger
                        )

                        Spacer(modifier = Modifier.width(4.dp))

                        Surface(
                            onClick = { togglePauseAudioRecording() },
                            shape = CircleShape,
                            color = if (isRecordingPaused) ai.antigem.theme.AppColors.warning.copy(alpha = 0.16f) else SoftGlass.containerColor(AppColors.surface, isDark, GlassLevel.SUBTLE),
                            border = BorderStroke(1.dp, if (isRecordingPaused) SoftGlass.borderBrush(isDark, AppColors.warning, GlassLevel.SUBTLE) else SoftGlass.borderBrush(isDark, level = GlassLevel.SUBTLE)),
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isRecordingPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                    contentDescription = if (isRecordingPaused) L.components.chatInputBar.resume else L.common.pause,
                                    tint = if (isRecordingPaused) ai.antigem.theme.AppColors.warning else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        // 2. Cancel / Discard
                        IconButton(
                            onClick = { cancelAudioRecording() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = L.components.chatInputBar.cancelRecording,
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        Surface(
                            onClick = { stopAudioRecording(andSend = false) },
                            shape = CircleShape,
                            color = SoftGlass.containerColor(AppColors.surface, isDark, GlassLevel.SUBTLE),
                            border = BorderStroke(1.dp, SoftGlass.borderBrush(isDark, level = GlassLevel.SUBTLE)),
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Stop,
                                    contentDescription = L.components.chatInputBar.stopAttach,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        // 4. Send directly
                        Surface(
                            onClick = { stopAudioRecording(andSend = true) },
                            shape = CircleShape,
                            color = ClaudeTerracotta,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.ArrowUpward,
                                    contentDescription = L.components.chatInputBar.sendVoiceNote,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (expanded) Modifier.fillMaxHeight() else Modifier)
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        // Live Dictation Listening Banner with Pause / Resume and Stop
                        if (isLiveDictating) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isDictationPaused) ai.antigem.theme.AppColors.warning.copy(alpha = 0.12f) else GeminiBlue.copy(alpha = 0.12f),
                                border = BorderStroke(
                                    1.dp,
                                    if (isDictationPaused) ai.antigem.theme.AppColors.warning.copy(alpha = 0.4f) else GeminiBlue.copy(alpha = 0.4f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (isDictationPaused) ai.antigem.theme.AppColors.warning else ai.antigem.theme.AppColors.danger)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isDictationPaused) L.components.chatInputBar.dictationPausedTapResumeToSpeak else L.components.chatInputBar.listeningSpeakNow,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }
                                    )

                                    // Pause / Resume button
                                    Surface(
                                        onClick = {
                                            if (isDictationPaused) {
                                                speechManager?.resumeTranscriptionSession()
                                                isDictationPaused = false
                                            } else {
                                                speechManager?.pauseTranscriptionSession()
                                                isDictationPaused = true
                                            }
                                        },
                                        shape = CircleShape,
                                        color = if (isDictationPaused) ai.antigem.theme.AppColors.warning.copy(alpha = 0.18f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (isDictationPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                                contentDescription = if (isDictationPaused) L.components.chatInputBar.resume else L.common.pause,
                                                tint = if (isDictationPaused) ai.antigem.theme.AppColors.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(6.dp))

                                    // Stop button
                                    Surface(
                                        onClick = { stopLiveDictation() },
                                        shape = CircleShape,
                                        color = ai.antigem.theme.AppColors.danger.copy(alpha = 0.12f),
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Stop,
                                                contentDescription = L.common.stop,
                                                tint = ai.antigem.theme.AppColors.danger,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Audio Transcribing Banner
                        if (isTranscribingAudio) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ClaudeTerracotta.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, ClaudeTerracotta.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(13.dp),
                                        strokeWidth = 2.dp,
                                        color = ClaudeTerracotta
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = L.components.chatInputBar.transcribingAudioViaAgyHub,
                                        fontSize = 12.sp,
                                        color = ClaudeTerracotta,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                                    )
                                }
                            }
                        }

                        // 1. Text Field Area on Top
                        val pasteReceiver = remember(onPasteUris) { onPasteUris?.let { Modifier.pastedFilesReceiver(it) } ?: Modifier }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (expanded) Modifier.weight(1f) else Modifier)
                        ) {
                        TextField(
                        state = textFieldState,
                        placeholder = {
                            Text(
                                text = L.components.chatInputBar.replyToValue(selectedModel.displayName.split(" ").firstOrNull() ?: L.components.chatInputBar.gemini),
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f)
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (expanded) Modifier.fillMaxHeight() else Modifier)
                            .focusRequester(focusRequester)
                            .then(pasteReceiver)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                            cursorColor = MaterialTheme.colorScheme.primary
                        ),
                        textStyle = TextStyle(
                            fontSize = 15.sp,
                            lineHeight = 21.sp
                        ),
                        // expanded: as tall as the box, longer text scrolls inside
                        lineLimits = if (expanded) TextFieldLineLimits.MultiLine() else TextFieldLineLimits.MultiLine(maxHeightInLines = 6),
                        onTextLayout = { getResult -> textLineCount = getResult()?.lineCount ?: 0 },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default)
                    )
                        // Expand / shrink, neatly inset top-right without overlapping typed text
                        if (showExpandButton) {
                            val expandInteraction = remember { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = DesignSpacing.sm, end = DesignSpacing.xs)
                                    .a11yMinTouchTarget(talkBackOn)
                                    .size(36.dp)
                                    .pressScale(expandInteraction)
                                    .clip(CircleShape)
                                    .clickable(
                                        interactionSource = expandInteraction,
                                        indication = null,
                                        role = Role.Button
                                    ) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onExpandedChange(!expanded)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (expanded) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                                    contentDescription = if (expanded) L.components.chatInputBar.shrinkTheTextBox else L.components.chatInputBar.expandTheTextBox,
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        }

                    // 2. Attachments Preview (if any)
                    if (attachments.isNotEmpty() || isUploadingAttachment) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isUploadingAttachment) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = SoftGlass.containerColor(MaterialTheme.colorScheme.surfaceContainerHigh, isDark, GlassLevel.SUBTLE),
                                    border = BorderStroke(1.dp, SoftGlass.borderBrush(isDark, level = GlassLevel.SUBTLE))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = ClaudeTerracotta
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = L.components.chatInputBar.preparingAttachment,
                                            fontSize = 11.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            for (att in attachments) {
                                val isImg = isImageAttachment(att)
                                val copyProgress = attachmentProgress[att.id]

                                val imgSource = remember(att) {
                                    when {
                                        !att.localUri.isNullOrBlank() -> att.localUri
                                        !att.url.isNullOrBlank() -> att.url
                                        att.path.isNotBlank() -> if (att.path.startsWith("file://") || att.path.startsWith("http")) att.path else "file://${att.path}"
                                        else -> null
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = SoftGlass.containerColor(MaterialTheme.colorScheme.surfaceContainerHigh, isDark, GlassLevel.SUBTLE),
                                    border = BorderStroke(1.dp, SoftGlass.borderBrush(isDark, level = GlassLevel.SUBTLE))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        // Clickable preview + name container
                                        Row(
                                            modifier = Modifier
                                                .clickable(role = Role.Button, onClickLabel = L.common.open) {
                                                    if (att.reference && !isImg) {
                                                        // a file on the agent's machine: opened like any file link (encoded, the handler decodes);
                                                        // still copying: nothing to open yet
                                                        if (att.path.isNotBlank()) fileLinkHandler.onOpenFile(java.net.URLEncoder.encode(att.path, "UTF-8"))
                                                        return@clickable
                                                    }
                                                    val ext = (att.name.ifBlank { att.path }).substringAfterLast('.', "").lowercase()
                                                    val isText = att.mimeType?.startsWith("text/") == true ||
                                                            att.mimeType?.contains("json") == true ||
                                                            att.mimeType?.contains("javascript") == true ||
                                                            att.mimeType?.contains("xml") == true ||
                                                            att.mimeType?.contains("yaml") == true ||
                                                            att.mimeType?.contains("toml") == true ||
                                                            ext in listOf("txt", "md", "markdown", "kt", "kts", "java", "py", "js", "ts", "jsx", "tsx", "html", "css", "json", "xml", "yaml", "yml", "toml", "sh", "bash", "c", "cpp", "h", "hpp", "rs", "go", "sql", "gradle", "properties", "conf", "ini", "log", "env")
                                                    if (isImg && imgSource != null) {
                                                        previewImageUrl = imgSource
                                                    } else if (isText) {
                                                        val targetPath = when {
                                                            att.path.isNotBlank() -> att.path
                                                            !att.localUri.isNullOrBlank() -> att.localUri
                                                            else -> att.name
                                                        }
                                                        fileLinkHandler.onOpenFile(targetPath)
                                                    } else {
                                                        try {
                                                            val uri = when {
                                                                !att.url.isNullOrBlank() && (att.url.startsWith("content://") || att.url.startsWith("file://")) -> Uri.parse(att.url)
                                                                att.path.isNotBlank() && File(att.path).exists() -> {
                                                                    val file = File(att.path)
                                                                    androidx.core.content.FileProvider.getUriForFile(
                                                                        context,
                                                                        "${context.packageName}.fileprovider",
                                                                        file
                                                                    )
                                                                }
                                                                !att.url.isNullOrBlank() -> Uri.parse(att.url)
                                                                else -> null
                                                            }
                                                            if (uri != null) {
                                                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                                                    setDataAndType(uri, att.mimeType ?: "*/*")
                                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                                }
                                                                context.startActivity(Intent.createChooser(intent, L.components.chatInputBar.openName(att.name)))
                                                            } else {
                                                                Toast.makeText(context, att.name, Toast.LENGTH_SHORT).show()
                                                            }
                                                        } catch (e: Exception) {
                                                            Toast.makeText(context, L.components.chatInputBar.cannotOpenMessage(e.message), Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                }
                                                .padding(start = 5.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (isImg && imgSource != null) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(36.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                ) {
                                                    AsyncImage(
                                                        model = imgSource,
                                                        contentDescription = null,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                }
                                            } else if (att.isAudio) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Mic,
                                                    contentDescription = null,
                                                    tint = ClaudeTerracotta,
                                                    modifier = Modifier.size(20.dp).padding(start = 4.dp)
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Outlined.InsertDriveFile,
                                                    contentDescription = null,
                                                    tint = ClaudeTerracotta,
                                                    modifier = Modifier.size(20.dp).padding(start = 4.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Column(modifier = Modifier.widthIn(max = 130.dp)) {
                                                Text(
                                                    text = att.name,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                // a file sent by path: its size, or how far its copy to the agent's machine is
                                                if (copyProgress != null) {
                                                    Text(
                                                        text = "Copying ${(copyProgress * 100).toInt()}%",
                                                        fontSize = 10.5.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1
                                                    )
                                                    LinearProgressIndicator(
                                                        progress = { copyProgress },
                                                        modifier = Modifier
                                                            .width(110.dp)
                                                            .padding(top = 2.dp)
                                                            .height(3.dp)
                                                            .clip(RoundedCornerShape(2.dp)),
                                                        color = ClaudeTerracotta
                                                    )
                                                } else if (att.reference && att.size > 0) {
                                                    Text(
                                                        text = ai.antigem.data.files.FileKinds.formatSize(att.size),
                                                        fontSize = 10.5.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(2.dp))
                                        IconButton(
                                            onClick = { onRemoveAttachment(att.id) },
                                            modifier = Modifier.size(24.dp).padding(end = 4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Close,
                                                contentDescription = L.components.a11y.removeName(att.name),
                                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // a text-only model gets no image: OpenCode tells it the file could not be read. Sending stays allowed.
                    if (selectedModel.supportsImages == false && attachments.any { isImageAttachment(it) }) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button, onClickLabel = L.components.chatInputBar.switchModel, onClick = onOpenModelSelector)
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ImageNotSupported,
                                contentDescription = null,
                                tint = ClaudeTerracotta,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = L.components.chatInputBar.displaynameCantReadImagesSoIt(selectedModel.displayName),
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // 3. Bottom Action Row: [+] [Model Chip] ... [Voice / Send / Stop Button]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 4.dp, bottom = 2.dp, top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val pillFill = SoftGlass.containerColor(AppColors.surface, isDark, GlassLevel.SUBTLE, liveBlur = true)
                        val pillBorder = SoftGlass.borderBrush(isDark, level = GlassLevel.SUBTLE)
                        val pillIconTint = if (isDark) Color.White.copy(alpha = 0.92f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                        val pillTextTint = if (isDark) Color.White.copy(alpha = 0.95f) else MaterialTheme.colorScheme.onSurface

                        val attachInteraction = remember { MutableInteractionSource() }
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onAttachClick()
                            },
                            interactionSource = attachInteraction,
                            shape = CircleShape,
                            color = pillFill,
                            border = BorderStroke(1.dp, pillBorder),
                            modifier = Modifier.size(38.dp).pressScale(attachInteraction)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = L.components.chatInputBar.addAttachments,
                                    tint = pillIconTint,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            val modelPillInteraction = remember { MutableInteractionSource() }
                            Surface(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    focusManager.clearFocus(force = true)
                                    keyboardController?.hide()
                                    onOpenModelSelector()
                                },
                                interactionSource = modelPillInteraction,
                                shape = DesignRadii.pillShape,
                                color = pillFill,
                                border = BorderStroke(1.dp, pillBorder),
                                modifier = Modifier.defaultMinSize(minHeight = 36.dp).pressScale(modelPillInteraction)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AutoAwesome,
                                        contentDescription = null,
                                        tint = familyColor,
                                        modifier = Modifier
                                            .size(13.dp)
                                            .breathePulse(
                                                enabled = isStreaming,
                                                minAlpha = 0.65f,
                                                maxAlpha = 1f,
                                                minScale = 0.92f,
                                                maxScale = 1.08f,
                                                durationMs = 1100
                                            )
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    AnimatedContent(
                                        targetState = selectedModel.displayName,
                                        transitionSpec = { MotionTokens.pillSwapTransition(reduceMotion) },
                                        modifier = Modifier.weight(1f, fill = false),
                                        label = "input_model_name"
                                    ) { modelName ->
                                        Text(
                                            text = modelName,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = pillTextTint,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    val effortLabel = remember(selectedModel.tier, selectedModel.levelKey) {
                                        when (selectedModel.levelKey.lowercase()) {
                                            "minimal" -> "Min"
                                            "low" -> "Low"
                                            "medium", "med" -> "Med"
                                            "high" -> "High"
                                            "xhigh" -> "XHigh"
                                            "max" -> "Max"
                                            else -> when (selectedModel.tier?.lowercase().orEmpty()) {
                                                "medium" -> "Med"
                                                "extra high", "extra-high" -> "XHigh"
                                                else -> selectedModel.tier.orEmpty()
                                            }
                                        }
                                    }
                                    if (selectedModel.groupKey.isBlank() && effortLabel.isNotBlank()) {
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "\u00B7 $effortLabel",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isDark) Color(0xFFC4B5FD) else Color(0xFF5B4BFF),
                                            maxLines = 1
                                        )
                                    }

                                    // 5h or 7d share left (picked in the model sheet; 7d when the model has no 5h limit)
                                    val left = quota?.pillRemaining
                                    val pctText = quota?.pillText
                                    if (left != null && pctText != null) {
                                        Spacer(modifier = Modifier.width(4.dp))
                                        // same colour as the model picker's meter for this limit
                                        val badgeColor = ai.antigem.ui.models.quotaLeftColor(left)
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(badgeColor.copy(alpha = 0.15f))
                                                // TalkBack: "48.8% left" / "75% left this week" instead of "7 d 75%"
                                                .clearAndSetSemantics {
                                                    contentDescription = if (quota?.pillIsWeekly == true) L.components.a11y.quotaLeftWeekly(pctText) else L.components.a11y.quotaLeft(pctText)
                                                }
                                                .padding(horizontal = 4.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = if (quota?.pillIsWeekly == true) "7d $pctText" else pctText,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = badgeColor
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(2.dp))
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = L.components.chatInputBar.switchModel,
                                        tint = if (isDark) Color.White.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }

                        if (onStartVoiceCall != null && !isRecordingAudio && !isLiveDictating) {
                            val voiceCallInteraction = remember { MutableInteractionSource() }
                            Surface(
                                onClick = onStartVoiceCall,
                                interactionSource = voiceCallInteraction,
                                shape = CircleShape,
                                color = if (voiceCallActive) GeminiBlue else pillFill,
                                border = BorderStroke(
                                    1.dp,
                                    if (voiceCallActive) SoftGlass.borderBrush(isDark, GeminiBlue, GlassLevel.SUBTLE) else pillBorder
                                ),
                                modifier = Modifier
                                    .size(34.dp)
                                    .pressScale(voiceCallInteraction)
                                    .then(if (voiceCallActive) Modifier.semantics { stateDescription = L.common.active } else Modifier)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.HeadsetMic,
                                        contentDescription = if (voiceCallActive) L.components.chatInputBar.openVoiceCall else L.components.chatInputBar.startVoiceCall,
                                        tint = if (voiceCallActive) Color.White else pillIconTint,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .breathePulse(enabled = voiceCallActive, minAlpha = 0.72f, maxAlpha = 1f, durationMs = 1200)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                        }

                        if (voiceEnabled && !isStreaming && !isRecordingAudio) {
                            val dictationInteraction = remember { MutableInteractionSource() }
                            Surface(
                                onClick = {
                                    if (isLiveDictating) {
                                        stopLiveDictation()
                                    } else {
                                        startLiveDictation()
                                    }
                                },
                                interactionSource = dictationInteraction,
                                shape = CircleShape,
                                color = if (isLiveDictating) GeminiBlue.copy(alpha = 0.16f) else pillFill,
                                border = BorderStroke(
                                    1.dp,
                                    if (isLiveDictating) SoftGlass.borderBrush(isDark, GeminiBlue, GlassLevel.SUBTLE) else pillBorder
                                ),
                                modifier = Modifier
                                    .size(34.dp)
                                    .pressScale(dictationInteraction)
                                    .then(if (isLiveDictating) Modifier.semantics { stateDescription = L.common.active } else Modifier)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.GraphicEq,
                                        contentDescription = if (isLiveDictating) L.components.chatInputBar.stopDictation else L.components.chatInputBar.liveDictation,
                                        tint = if (isLiveDictating) GeminiBlue else pillIconTint,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .breathePulse(enabled = isLiveDictating, minAlpha = 0.65f, maxAlpha = 1f, minScale = 0.90f, maxScale = 1.10f, durationMs = 900)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                        }

                        // Action Button (Stop / Send / Voice Recorder) with animated transitions & haptics
                        val actionState = when {
                            isStreaming && !canSend -> 0
                            canSend -> 1
                            !voiceEnabled || !voiceNotesEnabled -> 2
                            else -> 3
                        }
                        AnimatedContent(
                            targetState = actionState,
                            transitionSpec = { MotionTokens.pillSwapTransition(reduceMotion) },
                            label = "input_action_state"
                        ) { state ->
                            when (state) {
                                0 -> {
                                    val stopInteraction = remember { MutableInteractionSource() }
                                    Surface(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onStopStreaming()
                                        },
                                        interactionSource = stopInteraction,
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(40.dp).pressScale(stopInteraction)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Stop,
                                                contentDescription = L.common.stop,
                                                tint = MaterialTheme.colorScheme.onError,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                }
                                1 -> {
                                    val sendBlocked = !isAuth || !isOnline || attachmentsBusy
                                    val sendBtnColor = if (sendBlocked) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                                    else if (isBackgroundActive) ai.antigem.theme.AppColors.warning
                                    else MaterialTheme.colorScheme.primary
                                    val sendStateDesc = when {
                                        !isAuth -> L.common.needsSignIn
                                        attachmentsBusy -> L.components.chatInputBar.preparingAttachment
                                        !isOnline -> offlineMessage
                                        else -> null
                                    }
                                    val sendInteraction = remember { MutableInteractionSource() }
                                    Surface(
                                        onClick = {
                                            val trimmed = textFieldState.text.toString().trim()
                                            if (!isAuth) {
                                                Toast.makeText(context, L.components.chatInputBar.pleaseSignInFirstToSend, Toast.LENGTH_SHORT).show()
                                                return@Surface
                                            }
                                            if (attachmentsBusy) {
                                                Toast.makeText(context, L.components.chatInputBar.waitUntilTheAttachmentsAreReady, Toast.LENGTH_SHORT).show()
                                                return@Surface
                                            }
                                            if (!isOnline) {
                                                Toast.makeText(context, offlineMessage, Toast.LENGTH_SHORT).show()
                                                return@Surface
                                            }
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            if (isLiveDictating) {
                                                stopLiveDictation()
                                            }
                                            onSendMessage(trimmed)
                                            textFieldState.clearText()
                                        },
                                        interactionSource = sendInteraction,
                                        shape = CircleShape,
                                        color = sendBtnColor,
                                        modifier = Modifier
                                            .size(40.dp)
                                            .pressScale(sendInteraction, enabled = !sendBlocked)
                                            .then(if (sendStateDesc != null) Modifier.semantics { stateDescription = sendStateDesc } else Modifier)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.shimmerSweep(
                                                enabled = !sendBlocked,
                                                color = Color.White,
                                                maxAlpha = 0.16f,
                                                durationMs = 1100,
                                                delayBetweenMs = 2800
                                            )
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ArrowUpward,
                                                contentDescription = L.common.send,
                                                tint = if (sendBlocked) ai.antigem.theme.AppColors.textSecondary
                                                else if (isBackgroundActive) ai.antigem.theme.AppColors.onBackground
                                                else MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                                2 -> {
                                    Surface(
                                        onClick = {},
                                        enabled = false,
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.ArrowUpward,
                                                contentDescription = L.common.send,
                                                tint = ai.antigem.theme.AppColors.textSecondary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                                else -> {
                                    val voiceBgColor = MaterialTheme.colorScheme.primary
                                    val voiceIconColor = MaterialTheme.colorScheme.onPrimary
                                    val micInteraction = remember { MutableInteractionSource() }
                                    Surface(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            if (voiceNotesAsText) {
                                                startAutoTranscribe()
                                            } else {
                                                recordMode = AudioRecordMode.VOICE_NOTE
                                                triggerMicClick()
                                            }
                                        },
                                        interactionSource = micInteraction,
                                        shape = CircleShape,
                                        color = voiceBgColor,
                                        shadowElevation = 2.dp,
                                        modifier = Modifier.size(40.dp).pressScale(micInteraction)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.Mic,
                                                contentDescription = if (voiceNotesAsText) L.components.chatInputBar.recordAndTranscribe else L.components.chatInputBar.recordVoiceNote,
                                                tint = voiceIconColor,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                }
                }
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (showCompanions) {
                        ai.antigem.ui.components.pet.ComposerCompanionsBar(
                            settings = petSettings!!,
                            isStreaming = isStreaming,
                            onOpenSettings = { onOpenPetsSettings?.invoke() },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        ) { measurables, constraints ->
            val relaxed = constraints.copy(minWidth = 0, minHeight = 0)
            val controlsPlaceable = measurables[0].measure(relaxed)
            val companionsPlaceable = measurables[2].measure(relaxed)
            val minTopForPets = if (showCompanions) (companionsPerchPx - surfaceTopGapPx).coerceAtLeast(0) else 0
            val topReserve = maxOf(controlsPlaceable.height, minTopForPets)
            val composerConstraints = if (expanded && constraints.hasBoundedHeight) {
                val remH = (constraints.maxHeight - topReserve).coerceAtLeast(0)
                constraints.copy(minHeight = remH, maxHeight = remH)
            } else {
                constraints.copy(minHeight = 0)
            }
            val surfacePlaceable = measurables[1].measure(composerConstraints)
            val totalH = (topReserve + surfacePlaceable.height).coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(constraints.maxWidth, totalH) {
                val controlsY = (topReserve - controlsPlaceable.height).coerceAtLeast(0)
                controlsPlaceable.placeRelative(0, controlsY)
                surfacePlaceable.placeRelative(0, topReserve)
                if (showCompanions) {
                    val companionsY = (topReserve + surfaceTopGapPx - companionsPerchPx).coerceAtLeast(0)
                    companionsPlaceable.placeRelative(0, companionsY)
                }
            }
        }
    }
}
}

enum class AudioRecordMode { VOICE_NOTE, TRANSCRIBE, LIVE_DICTATION }

/** An attachment shown and sent as a picture; an image sent only by path (too big to shrink, TIFF, …) counts as a file. */
private fun isImageAttachment(att: ChatAttachment): Boolean =
    !(att.reference && att.base64.isNullOrBlank()) && (
        att.isImage || att.name.endsWith(".jpg", true) || att.name.endsWith(".png", true) ||
            att.name.endsWith(".jpeg", true) || att.name.endsWith(".webp", true) ||
            att.name.endsWith(".gif", true) || att.mimeType?.startsWith("image/") == true
        )
