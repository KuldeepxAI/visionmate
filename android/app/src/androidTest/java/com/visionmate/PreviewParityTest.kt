package com.visionmate

import android.graphics.*
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import com.visionmate.ui.screens.CaptureScreen
import com.visionmate.ui.screens.ResultScreen
import com.visionmate.ui.theme.VisionMateTheme
import com.visionmate.voice.VoicePhase
import com.visionmate.voice.VoiceUiState
import android.net.Uri
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.visionmate.model.*
import com.visionmate.ui.VisionMateViewModel
import org.junit.*
import java.io.File

/** Opt in on the isolated preview with a covered camera. Never log the camera or OCR output. */
class PreviewParityTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun cameraAndConversation() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        Assume.assumeTrue(context.packageName == "com.visionmate.preview" &&
            InstrumentationRegistry.getArguments().getString("parity") == "yes")
        var activity: MainActivity? = null
        fun main(block: () -> Unit) = inst.runOnMainSync { block() }
        fun waitFor(label: String, condition: () -> Boolean) {
            repeat(160) {
                if (condition()) return
                Thread.sleep(100)
            }
            error("Timeout at $label")
        }
        waitFor("foreground") {
            main {
                activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<MainActivity>().firstOrNull()
            }
            activity != null
        }
        lateinit var vm: VisionMateViewModel
        main { vm = ViewModelProvider(checkNotNull(activity))[VisionMateViewModel::class.java] }
        fun state() = vm.uiState.value
        fun node(tag: String) = ui.onNodeWithTag(tag)
        fun click(tag: String) = node(tag).performSemanticsAction(SemanticsActions.OnClick)
        waitFor("camera permission") { state().hasCameraPermission && state().safetyNoticeAcknowledged }
        Thread.sleep(1500)
        val before = state()
        val file = File(context.cacheDir, "preview-parity-label.png")
        try {
            main { vm.setAutoSpeak(false); vm.setVolumeShutter(true); vm.setTapShutter(false) }
            waitFor("preferences") { !state().autoSpeakResults && state().volumeShutterEnabled && !state().tapShutterEnabled }
            node("tap_shutter").assertDoesNotExist()
            node("camera_preview_view").performTouchInput { click() }
            Thread.sleep(400)
            check(!state().isProcessing && state().currentScreen == VisionScreen.CAPTURE)
            click("open_settings_button")
            node("toggle_tap_shutter").performScrollTo().assertIsOff().performClick()
            waitFor("enable") { state().tapShutterEnabled }
            click("setup_back_button")
            waitFor("bound") { state().currentScreen == VisionScreen.CAPTURE }
            Thread.sleep(1700)
            node("tap_shutter").assertIsDisplayed().assertHasClickAction()
            click("language_toggle_button")
            waitFor("language") { state().selectedLanguage != before.selectedLanguage }
            check(!state().isProcessing)
            click("language_toggle_button")
            waitFor("restore language") { state().selectedLanguage == before.selectedLanguage }
            fun capture(label: String, trigger: () -> Unit) {
                val mode = state().activeMode
                trigger()
                waitFor(label) { state().isProcessing || state().canOverrideQualityGate || state().currentScreen == VisionScreen.RESULT }
                check(state().activeMode == mode)
                node("tap_shutter").assertDoesNotExist()
                waitFor("quality or result") { state().canOverrideQualityGate || state().currentScreen == VisionScreen.RESULT }
                main { vm.stopSpeechOrProcessing(); vm.navigateTo(VisionScreen.CAPTURE) }
                Thread.sleep(1500)
            }
            capture("tap") { node("tap_shutter").performTouchInput { click() } }
            capture("volume") { inst.sendKeyDownUpSync(KeyEvent.KEYCODE_VOLUME_UP) }
            val bitmap = Bitmap.createBitmap(1300, 880, Bitmap.Config.ARGB_8888)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 96f }
            Canvas(bitmap).apply {
                drawColor(Color.WHITE)
                drawText("TEA", 80f, 330f, paint)
                drawText("COFFEE", 740f, 330f, paint)
                drawText("MRP Rs. 120", 330f, 620f, paint)
            }
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            main { vm.analyzePickedPhoto(Uri.fromFile(file), CaptureMode.READ_TEXT) }
            waitFor("offline OCR") { state().latestResult?.text?.contains("COFFEE", true) == true }
            node("result_text_card").assertExists()
            node("ask_by_voice_button").assertHasClickAction()
            node("type_question_button").assertHasClickAction()
            for ((q, expected) in listOf("Chai kidhar hai?" to "tea", "Aur doosra?" to "coffee", "Daam?" to "packet")) {
                main { vm.askTyped(q) }
                waitFor("Hinglish $expected") {
                    val h = state().latestResult?.followUpHistory.orEmpty()
                    h.size >= 2 && h[h.lastIndex - 1].text == q && h.last().text.contains(expected,true)
                }
            }
            node("result_copy_button").assertHasClickAction()
            if (state().isSpeaking) {
                click("result_stop_button")
                waitFor("speech stopped") { !state().isSpeaking }
            }
            node("result_listen_button").assertHasClickAction()
            node(if (before.selectedLanguage == AppLanguage.HINDI) "followup_chip_पहली_लाइन"
                else "followup_chip_first_line").assertHasClickAction()
            click("result_retake_button")
            click("view_last_result_button")
            check(state().latestResult?.followUpHistory?.size == 6)
            click("result_back_button")
            click("open_settings_button")
            node("toggle_tap_shutter").performScrollTo().assertIsOn().performClick()
            waitFor("disable") { !state().tapShutterEnabled }
            click("setup_back_button")
            node("tap_shutter").assertDoesNotExist()
        } finally {
            file.delete()
            main {
                vm.stopSpeechOrProcessing()
                vm.navigateTo(VisionScreen.CAPTURE)
                vm.setLanguage(before.selectedLanguage)
                vm.setTapShutter(before.tapShutterEnabled)
                vm.setVolumeShutter(before.volumeShutterEnabled)
                vm.setAutoSpeak(before.autoSpeakResults)
            }
            waitFor("restore settings") {
                state().autoSpeakResults == before.autoSpeakResults &&
                    state().tapShutterEnabled == before.tapShutterEnabled &&
                    state().volumeShutterEnabled == before.volumeShutterEnabled &&
                    state().selectedLanguage == before.selectedLanguage
            }
        }
        // Cover busy and accessibility states without requiring microphone audio or model downloads.
        val host = checkNotNull(activity)
        var reads = 0
        var descriptions = 0
        var interrupts = 0
        var stops = 0
        val ready = VisionMateUiState(hasCameraPermission = true, safetyNoticeAcknowledged = true,
            tapShutterEnabled = true, hasTorchUnit = true)
        val camera = mutableStateOf(ready)
        val result = mutableStateOf<CaptureResultItem?>(null)
        main {
            host.setContent {
                VisionMateTheme {
                    val item = result.value
                    if (item == null) {
                        CaptureScreen(camera.value, host, { _, _ -> }, {}, { reads++ }, { descriptions++ },
                            {}, {}, {}, {}, {}, {}, {})
                    } else {
                        ResultScreen(item, false, PackInstallState.NotInstalled, {}, { stops++ }, {}, {},
                            onAskByVoice = { interrupts++ }, talkBack = true,
                            voiceState = VoiceUiState(hasMicPermission = true))
                    }
                }
            }
        }
        ui.waitForIdle()
        click("tap_shutter")
        ui.runOnIdle { camera.value = ready.copy(activeMode = CaptureMode.DESCRIBE_SCENE, isTalkBackActive = true) }
        click("tap_shutter")
        for (tag in listOf("pick_photo_button", "torch_toggle_button", "open_settings_button",
            "language_toggle_button", "type_question_button", "visi_live_orb")) click(tag)
        check(reads == 1 && descriptions == 1)
        click("read_text_button")
        click("describe_scene_button")
        check(reads == 2 && descriptions == 2)
        for (blocked in listOf(ready.copy(isSpeaking = true), ready.copy(isProcessing = true),
            ready.copy(hasCameraPermission = false), ready.copy(safetyNoticeAcknowledged = false),
            ready.copy(canOverrideQualityGate = true)) +
            VoicePhase.entries.filter { it != VoicePhase.IDLE && it != VoicePhase.PAUSED }
                .map { ready.copy(voiceState = VoiceUiState(phase = it)) }) {
            ui.runOnIdle { camera.value = blocked }
            node("tap_shutter").assertDoesNotExist()
        }
        val sample = CaptureResultItem(1, CaptureMode.DESCRIBE_SCENE, AppLanguage.ENGLISH,
            "Tea and coffee", "Offline", 200)
        for (busy in listOf(sample.copy(isStreaming = true), sample.copy(isAnsweringFollowUp = true))) {
            ui.runOnIdle { result.value = busy }
            click("ask_by_voice_button")
            click("result_text_card")
            click("result_stop_button")
            node("type_question_button").assertHasClickAction()
        }
        check(interrupts == 4 && stops == 2)
    }
}
