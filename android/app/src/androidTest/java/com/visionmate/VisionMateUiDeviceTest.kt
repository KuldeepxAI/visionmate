package com.visionmate

import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VisionMateUiDeviceTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun hasTag(tag: String): Boolean =
        runCatching {
            composeRule.onAllNodesWithTag(tag, useUnmergedTree = false).fetchSemanticsNodes().isNotEmpty()
        }.getOrDefault(false)

    private fun readTagText(tag: String): String =
        runCatching {
            val node = composeRule.onAllNodesWithTag(tag, useUnmergedTree = false).fetchSemanticsNodes().firstOrNull()
                ?: return ""
            node.config.getOrElse(SemanticsProperties.Text) { emptyList() }
                .joinToString(" ") { it.text }
        }.getOrDefault("")

    private fun triggerTagAction(tag: String) {
        val node = composeRule.onAllNodesWithTag(tag, useUnmergedTree = false).fetchSemanticsNodes().firstOrNull()
            ?: error("Tag '$tag' not found on screen")
        var invoked = false
        composeRule.runOnUiThread {
            invoked = node.config.getOrNull(SemanticsActions.OnClick)
                ?.action?.invoke() ?: false
        }
        if (!invoked) {
            composeRule.onNodeWithTag(tag, useUnmergedTree = false).performClick()
        }
    }

    private fun clickTagNoWait(tag: String) {
        triggerTagAction(tag)
    }

    private fun waitForTagNoIdle(tag: String, timeoutMs: Long = 10_000L): Boolean {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            if (hasTag(tag)) return true
            Thread.sleep(200L)
        }
        return false
    }

    private fun dismissSafetyDialogIfShown() {
        Log.i(TAG, "Step 1: Checking FirstRunSafetyDialog...")
        if (waitForTagNoIdle("safety_acknowledge_button", 3_000L)) {
            clickTagNoWait("safety_lang_hi")
            assertTrue("Expected Hindi safety dialog toggle", waitForTagNoIdle("safety_acknowledge_button", 3_000L))
            clickTagNoWait("safety_lang_en")
            clickTagNoWait("safety_acknowledge_button")
            Log.i(TAG, "Dismissed FirstRunSafetyDialog cleanly.")
        } else {
            Log.i(TAG, "FirstRunSafetyDialog already acknowledged.")
        }
    }

    private fun awaitResultOrAnalyzeAnyway(label: String, timeoutMs: Long = 25_000L) {
        val start = System.currentTimeMillis()
        var clickedOverride = false
        while (System.currentTimeMillis() - start < timeoutMs) {
            if (hasTag("result_selectable_text")) {
                val txt = readTagText("result_selectable_text")
                Log.i(TAG, "[$label] ResultScreen reached in ${System.currentTimeMillis() - start}ms! text='${txt.take(180)}'")
                return
            }
            if (!clickedOverride && hasTag("analyze_anyway_button")) {
                Log.i(TAG, "[$label] Quality gate triggered -> tapping analyze_anyway_button")
                clickedOverride = true
                runCatching { triggerTagAction("analyze_anyway_button") }
            }
            Thread.sleep(300L)
        }
        assertTrue(
            "[$label] Expected ResultScreen (result_selectable_text) within ${timeoutMs}ms",
            hasTag("result_selectable_text"),
        )
    }

    @Test
    fun endToEndUiLanguageSetupAndLiveCameraCaptureWorkOnDevice() {
        // Avoid indefinite waits on infiniteRepeat animations (SonarProcessingOverlay)
        dismissSafetyDialogIfShown()

        // 2. Verify CaptureScreen primary dock and top bar controls
        assertTrue("read_text_button missing", waitForTagNoIdle("read_text_button", 5_000L))
        assertTrue("describe_scene_button missing", hasTag("describe_scene_button"))
        assertTrue("language_toggle_button missing", hasTag("language_toggle_button"))
        assertTrue("open_settings_button missing", hasTag("open_settings_button"))
        assertTrue("pick_photo_button missing", hasTag("pick_photo_button"))
        Log.i(TAG, "Step 2: CaptureScreen controls verified. torchVisible=${hasTag("torch_toggle_button")}")

        // 3. Live Language Toggle (EN -> हिन्दी -> EN)
        triggerTagAction("language_toggle_button")
        Thread.sleep(800L)
        val hindiText = readTagText("read_text_button")
        Log.i(TAG, "Step 3: After toggle -> read_text_button='$hindiText'")
        assertTrue("Expected Hindi label after toggle, got '$hindiText'", hindiText.contains("टेक्स्ट"))
        triggerTagAction("language_toggle_button")
        Thread.sleep(800L)
        val enText = readTagText("read_text_button")
        Log.i(TAG, "Step 3: Toggled back -> read_text_button='$enText'")

        // 4. Settings & SetupScreen navigation
        triggerTagAction("open_settings_button")
        assertTrue("setup_back_button missing", waitForTagNoIdle("setup_back_button", 5_000L))
        triggerTagAction("setup_lang_hi")
        Thread.sleep(500L)
        triggerTagAction("setup_lang_en")
        Thread.sleep(500L)
        triggerTagAction("setup_back_button")
        assertTrue("Did not return to CaptureScreen", waitForTagNoIdle("read_text_button", 5_000L))
        Log.i(TAG, "Step 4: Settings round-trip verified.")

        // 5. Live CameraX Read Text + ResultScreen Copy / Listen / Back
        val hasCamera = !hasTag("grant_camera_permission_button")
        Log.i(TAG, "Step 5: hasCameraPermission=$hasCamera, torchVisible=${hasTag("torch_toggle_button")}")
        if (hasCamera) {
            Thread.sleep(1_500L)
            triggerTagAction("read_text_button")
            awaitResultOrAnalyzeAnyway("READ_TEXT", 25_000L)
            triggerTagAction("result_copy_button")
            Thread.sleep(400L)
            if (hasTag("result_listen_button")) {
                triggerTagAction("result_listen_button")
                Thread.sleep(800L)
            }
            if (hasTag("result_stop_button")) {
                triggerTagAction("result_stop_button")
                Thread.sleep(300L)
            }
            triggerTagAction("result_back_button")
            assertTrue("Did not return from Read Text result", waitForTagNoIdle("describe_scene_button", 5_000L))

            // 6. Live CameraX Describe Scene (ML Kit offline analyzer fallback) + Back
            Thread.sleep(1_000L)
            triggerTagAction("describe_scene_button")
            awaitResultOrAnalyzeAnyway("DESCRIBE_SCENE", 25_000L)
            triggerTagAction("result_back_button")
            assertTrue("Did not return from Describe Scene result", waitForTagNoIdle("read_text_button", 5_000L))
            Log.i(TAG, "Step 6: Full live CameraX Read Text + Describe Scene UI cycle passed!")
        } else {
            Log.w(TAG, "CAMERA permission was not granted before test.")
        }
    }

    companion object {
        private const val TAG = "VisionMateUiTest"
    }
}
