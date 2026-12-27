package com.visionmate

import android.graphics.*
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.visionmate.model.*
import com.visionmate.ocr.MlKitOcrEngine
import com.visionmate.pack.PackManager
import com.visionmate.scene.*
import com.visionmate.voice.DocumentReader
import java.io.File
import kotlinx.coroutines.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Explicit opt-in only. Uses a bundled newspaper and generated fixtures, never user media. */
class PocoConversationTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private fun now() = SystemClock.elapsedRealtime()
    private fun report(msg: String) { Log.i("VMFixture", msg) }

    @Test fun appTurns() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("fixtures") == "yes")
        val app = ctx.applicationContext as android.app.Application
        val store = androidx.lifecycle.ViewModelStore()
        val vm = withContext(Dispatchers.Main) {
            androidx.lifecycle.ViewModelProvider(store,
                androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory(app))[com.visionmate.ui.VisionMateViewModel::class.java]
        }
        val file = File.createTempFile("vmFixture", ".jpg", ctx.cacheDir)
        val uri = android.net.Uri.fromFile(file)
        suspend fun waitFor(predicate: (VisionMateUiState) -> Boolean) {
            withTimeout(45000) { while (!predicate(vm.uiState.value)) delay(20) }
        }
        suspend fun action(block: () -> Unit) = withContext(Dispatchers.Main) { block() }
        try {
            ctx.assets.open("test_image.jpg").use { src -> file.outputStream().use { dst -> src.copyTo(dst) } }
            waitFor { it.voiceAvailability.ttsReady && it.packState is PackInstallState.Active }
            val cues = vm.uiState.value.sonarFeedbackEnabled
            suspend fun checkCue(start: Long) {
                waitFor { it.processingMessage == "I'm checking the photo." || it.latestResult != null || it.statusIsWarning }
                check(vm.uiState.value.isProcessing && vm.uiState.value.latestResult == null)
                report("app progress elapsed=" + (now() - start))
                check(vm.uiState.value.voiceState.phase == com.visionmate.voice.VoicePhase.THINKING)
            }
            report("app cues=" + cues)
            var start = now()
            action { vm.analyzePickedPhoto(uri, CaptureMode.DESCRIBE_SCENE) }
            if (cues) {
                checkCue(start)
                action { vm.stopSpeechOrProcessing() }
                delay(1500)
                check(!vm.uiState.value.isProcessing && vm.uiState.value.processingMessage.isEmpty())
                check(vm.uiState.value.latestResult == null)
                check(vm.uiState.value.voiceState.phase == com.visionmate.voice.VoicePhase.IDLE)
                report("app progress cancelled")
                start = now()
                action { vm.analyzePickedPhoto(uri, CaptureMode.DESCRIBE_SCENE) }
                checkCue(start)
                delay(2300)
                if (vm.uiState.value.isProcessing) {
                    check(vm.uiState.value.voiceState.phase == com.visionmate.voice.VoicePhase.THINKING)
                    report("app still thinking after cue")
                }
            }
            waitFor { it.latestResult != null || it.statusIsWarning }
            report("app first=" + (now()-start) + " warning=" + vm.uiState.value.statusIsWarning)
            check(!vm.uiState.value.statusIsWarning)
            waitFor { !it.latestResult!!.isStreaming }
            check(vm.uiState.value.latestResult?.canAskFollowUp == true) { "Unexpected fallback after recreation" }
            report("app final=" + (now()-start) + " tts=" + vm.uiState.value.isSpeaking)
            action { vm.stopSpeechOrProcessing() }
            for (q in listOf("What is the main headline?", "What date is it?", "What about the newspaper name?")) {
                start = now()
                action { vm.askTyped(q) }
                waitFor { it.latestResult?.isAnsweringFollowUp == false }
                val reply = vm.uiState.value.latestResult!!.followUpHistory.last().text
                check(!reply.contains("imported photo"))
                if (q.contains("date")) check(!reply.contains("late city", true) && !reply.contains("recent publication", true))
                report("app " + q + " total=" + (now()-start) + " " + vm.uiState.value.latestResult?.followUpHistory?.lastOrNull()?.text)
                delay(300)
                val stop = now()
                val speaking = vm.uiState.value.isSpeaking
                action { vm.stopSpeechOrProcessing() }
                waitFor { !it.isSpeaking }
                report("app stop speaking=" + speaking + " stateDelay=" + (now()-stop))
            }
            action { vm.askTyped("repeat") }
            delay(500)
            report("app replay tts=" + vm.uiState.value.isSpeaking)
            action { vm.stopSpeechOrProcessing() }
            val card = Bitmap.createBitmap(900, 600, Bitmap.Config.ARGB_8888)
            val c = Canvas(card)
            c.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 85f; color = Color.BLACK }
            listOf("ASSAM TEA", "200 g", "MRP Rs. 120").forEachIndexed { i, line -> c.drawText(line, 90f, 130f + 150f*i, paint) }
            file.outputStream().use { card.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            card.recycle()
            start = now()
            action { vm.analyzePickedPhoto(uri, CaptureMode.READ_TEXT) }
            waitFor { it.latestResult != null || it.statusIsWarning }
            report("app OCR=" + (now()-start) + " warning=" + vm.uiState.value.statusIsWarning)
            check(vm.uiState.value.latestResult?.canAskFollowUp == false)
            check(vm.uiState.value.latestResult!!.text.contains("ASSAM"))
            for ((query, expected) in listOf("chai kidhar hai" to "tea", "kitne gram hai" to "200 g", "daam" to "120")) {
                start = now()
                action { vm.askTyped(query) }
                val text = vm.uiState.value.latestResult!!.followUpHistory.last().text
                check(text.contains(expected, ignoreCase = true)) { "Missing fixture evidence for $query" }
                report("app $query elapsed=" + (now()-start) + " " + text)
            }
            for (cmd in listOf("first", "next", "previous", "price")) {
                action { vm.onQuickAction(cmd) }
                report("app " + cmd + " " + vm.uiState.value.latestResult?.followUpHistory?.lastOrNull()?.text)
                delay(200)
            }
            val pair = Bitmap.createBitmap(1200, 600, Bitmap.Config.ARGB_8888)
            Canvas(pair).apply {
                drawColor(Color.WHITE)
                drawText("TEA", 80f, 220f, paint)
                drawText("COFFEE", 800f, 220f, paint)
                drawText("MRP Rs. 120", 80f, 420f, paint)
            }
            file.outputStream().use { pair.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            pair.recycle()
            action { vm.analyzePickedPhoto(uri, CaptureMode.READ_TEXT) }
            waitFor { it.latestResult != null || it.statusIsWarning }
            for ((q, expected) in listOf("chai kidhar hai" to "left", "aur doosra" to "right", "daam" to "Ek packet")) {
                action { vm.askTyped(q) }
                val answer = vm.uiState.value.latestResult!!.followUpHistory.last().text
                report("pair $q $answer")
                check(answer.contains(expected, true))
            }
            action { vm.askTyped("skip updates") }
            check(vm.uiState.value.latestResult!!.followUpHistory.last().text.contains("skip"))
            action { vm.askTyped("give me updates") }
            check(vm.uiState.value.latestResult!!.followUpHistory.last().text.contains("photo"))
            action { vm.askTyped("stop listening") }
            delay(4000)
            check(vm.uiState.value.latestResult == null && vm.uiState.value.voiceState.phase == com.visionmate.voice.VoicePhase.IDLE)
            report("app end=" + vm.uiState.value.voiceState.phase + " cleared=" + (vm.uiState.value.latestResult == null))
        } finally {
            action { store.clear() }
            file.delete()
        }
        Unit
    }

    @Test fun readerLifecycle() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("fixtures") == "yes")
        val bitmap = ctx.assets.open("test_image.jpg").use { BitmapFactory.decodeStream(it) }!!
        val metrics = FrameMetrics(130.0, 220.0, 0)
        try {
            repeat(3) { i ->
                val reader = MlKitOcrEngine()
                val basic = OfflineSceneEngine(reader)
                try {
                    val interrupted = async(Dispatchers.Default) { basic.describe(bitmap, AppLanguage.ENGLISH, metrics) }
                    delay(80)
                    interrupted.cancelAndJoin()
                    val result = basic.describe(bitmap, AppLanguage.ENGLISH, metrics)
                    check(result.description.isNotBlank())
                    report("fallback close/reopen pass " + i)
                } finally {
                    basic.close()
                    reader.close()
                }
            }
        } finally {
            bitmap.recycle()
        }
    }

    @Test fun localPackAndTurns() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("fixtures") == "yes")
        val info = DeviceCompatibilityChecker.inspect(ctx)
        check(info.canLoadVlmNow)
        val root = File(ctx.filesDir, "visionmate_packs")
        val pack = PackManager(rootDir = root, nativeSmokeTester = { w, p -> LlamaCppBridge.smokeTestPack(ctx, w.absolutePath, p.absolutePath) })
        check(LlamaCppBridge.ensureInitialized(ctx))
        if (pack.state.value is PackInstallState.NotInstalled) {
            check(info.canDownloadVlm)
            val m = ModelPackManifest.VISION_PSY2_850M
            val stage = File(root, "staging/" + m.id)
            val w = File(stage, m.weightsFileName)
            val p = File(stage, m.projectorFileName)
            check(w.isFile && p.isFile)
            pack.installFromLocalFiles(m.id, m.displayName, w, p, m.weightsSha256, m.projectorSha256).getOrThrow()
            report("Local pack verified")
        }
        check(pack.state.value is PackInstallState.Active)
        val ocr = MlKitOcrEngine()
        val translator = HindiTranslator()
        val budget = InstrumentationRegistry.getArguments().getString("tokens")?.toInt() ?: LlamaSceneEngine.DEFAULT_IMAGE_TOKENS
        require(budget in 96..144)
        report("budget=$budget")
        val engine = LlamaSceneEngine(ctx, pack, OfflineSceneEngine(ocr), translator, imageTokens = budget)
        val manager = VisionModelManager(engine)
        val metrics = FrameMetrics(130.0, 220.0, 0)
        val newspaper = ctx.assets.open("test_image.jpg").use { BitmapFactory.decodeStream(it) }!!
        val card = Bitmap.createBitmap(900, 600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(card)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val en = AppLanguage.ENGLISH
        suspend fun photo(id: String, image: Bitmap, q: String?) {
            val start = now()
            var first = -1L
            val res = manager.describeSceneStream(manager.nextRequestId(), image, en, metrics, q) { _, initial, _ ->
                if (initial) first = now() - start
            }
            report(id + " first=" + first + " total=" + (now()-start) + " " + res.engineName + " " + res.description.take(300))
        }
        suspend fun ask(q: String) {
            val start = now()
            var first = -1L
            val answer = manager.askFollowUpStream(manager.nextRequestId(), q, en) { _, initial ->
                if (initial) first = now() - start
            }
            check(!answer.isNullOrBlank()) { "No cached reply" }
            report(q + " first=" + first + " total=" + (now()-start) + " " + answer?.take(280))
        }
        try {
            report("Hindi translation installed=" + translator.isModelDownloaded())
            photo("paper", newspaper, null)
            ask("What newspaper is it?")
            ask("What is the main headline?")
            ask("What date is printed at the top?")
            ask("What color is the car in this picture?")
            canvas.drawColor(Color.WHITE)
            paint.color = Color.RED
            canvas.drawCircle(195f, 300f, 120f, paint)
            paint.color = Color.BLUE
            canvas.drawRect(570f, 180f, 810f, 420f, paint)
            photo("shapes", card, "Where is the red circle?")
            ask("What about the other shape?")
            ask("How many triangles are there?")
            ask("Neela wala kidhar hai?")
            val turn = com.visionmate.voice.Companion().plan("Neela wala kidhar hai?", en)
            ask((turn as com.visionmate.voice.Companion.Turn.Look).question)
            canvas.drawColor(Color.WHITE)
            paint.color = Color.BLACK
            paint.textSize = 80f
            listOf("ASSAM TEA", "200 g", "MRP Rs. 120").forEachIndexed { i, line ->
                canvas.drawText(line, 90f, 130f + 150f*i, paint)
            }
            repeat(3) {
                val start = now()
                val result = ocr.recognize(card, en, metrics)
                val reader = DocumentReader()
                reader.reset(result.text)
                report("OCR " + (now()-start) + " price=" + reader.price(en) + " lines=" + result.lineCount)
            }
            photo("label", card, "What product is this?")
            ask("How much does it weigh?")
            ask("What is the expiry date?")
            val request = manager.nextRequestId()
            val job = async(Dispatchers.IO) { manager.describeScene(request, card, en, metrics) }
            delay(450)
            val start = now()
            manager.cancelActiveRequests()
            try { job.await(); error("Not cancelled") } catch (_: CancellationException) { report("cancel=" + (now()-start)) }
            photo("recovery", newspaper, "What is the main headline?")
            report(File("/proc/self/status").readLines().filter { it.startsWith("VmHWM:") || it.startsWith("VmRSS:") }.joinToString())
        } finally {
            manager.close()
            card.recycle()
            newspaper.recycle()
        }
    }
}
