package com.hwface.editor.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hwface.editor.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class UiSmokeTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val w = view.width.coerceAtLeast(1)
        val h = view.height.coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val dir = File("build/shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun openAnalog() {
        rule.onNodeWithText("Analog").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodes(androidx.compose.ui.test.hasText("Export"))
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun closeSheet() {
        rule.onNodeWithContentDescription("Close").performClick()
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
    }

    @Test
    fun homeAndEditorScreens() {
        shot("01-home")
        openAnalog()
        shot("02-editor-normal")

        // The Normal/AOD chip is on the size row; the Export menu has the same switch.
        rule.onNodeWithContentDescription("Normal screen. Switch to always-on display").performClick()
        rule.waitForIdle()
        shot("03-editor-aod")
        rule.onNodeWithContentDescription("Always-on display. Switch to the normal screen").performClick()
        rule.waitForIdle()

        // Snap to grid chip turns the grid off and on.
        rule.onNodeWithContentDescription("Snap to grid on").performClick()
        rule.onNodeWithContentDescription("Snap to grid off").assertExists()
        rule.onNodeWithContentDescription("Snap to grid off").performClick()
        rule.onNodeWithContentDescription("Snap to grid on").assertExists()

        rule.onNodeWithContentDescription("Layers tab").performClick()
        shot("04-editor-layers-sheet")
        closeSheet()

        rule.onNodeWithContentDescription("Add tab").performClick()
        shot("05-editor-add-sheet")
        closeSheet()

        rule.onNodeWithContentDescription("Properties tab").performClick()
        shot("06-editor-properties-sheet")
        closeSheet()

        rule.onNodeWithContentDescription("More export options").performClick()
        rule.onNodeWithText("Export .hwt").assertExists()
        rule.onNodeWithText("Share .hwt").assertExists()
        rule.onNodeWithText("Always-on display (AOD)").assertExists()
        rule.onNodeWithText("Blank preview in watch list").assertExists()
        shot("07-export-menu")
    }

    @Test
    fun lightThemeEditor() {
        rule.onNodeWithContentDescription("Change theme (Dark)").performClick()
        openAnalog()
        shot("09-editor-light")
    }

    @Test
    fun livePreview() {
        openAnalog()
        rule.onNodeWithContentDescription("Play preview").performClick()
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(400)
        shot("08-live-preview")
    }
}
