package com.hwface.editor.ui

import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hwface.editor.core.ARGB8888
import com.hwface.editor.core.Picture
import com.hwface.editor.render.pictureToBitmap
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class PictureBitmapTest {

    @Test
    fun straightAlphaPixelsArePremultipliedForAndroidBitmap() {
        // Raw ARGB8888 is stored as B, G, R, A. Pixel 0 is white with zero alpha (colour kept),
        // pixel 1 is opaque, pixel 2 is 50% white.
        val raw = byteArrayOf(
            255.toByte(), 255.toByte(), 255.toByte(), 0,
            255.toByte(), 0, 0, 255.toByte(),
            255.toByte(), 255.toByte(), 255.toByte(), 128.toByte(),
        )
        val bmp = pictureToBitmap(Picture(ARGB8888, 3, 1, raw))
        // Clear pixels must stay clear, even when they still hold a colour.
        assertEquals(0, bmp.getPixel(0, 0))
        // 50% white keeps its alpha and stays neutral (red, green and blue are equal).
        val half = bmp.getPixel(2, 0)
        assertEquals(128, Color.alpha(half))
        assertEquals(Color.red(half), Color.green(half))
        assertEquals(Color.green(half), Color.blue(half))
        // The opaque pixel keeps alpha 255 and is not faded.
        val opaque = bmp.getPixel(1, 0)
        assertEquals(0xFF, Color.alpha(opaque))
        assertEquals(255, Color.red(opaque) + Color.green(opaque) + Color.blue(opaque))
    }
}
