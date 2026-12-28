package com.hwface.editor.ui.preview

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import com.hwface.editor.domain.PreviewValues
import com.hwface.editor.domain.WEEK
import com.hwface.editor.render.FacePainter
import com.hwface.editor.ui.editor.EditorViewModel
import kotlinx.coroutines.delay
import java.util.Calendar
import kotlin.math.min

private fun nowPreview(): PreviewValues {
    val cal = Calendar.getInstance()
    val weekday = WEEK[((cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 7) % 7]
    return PreviewValues(
        time = "%02d:%02d".format(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE)),
        day = "%02d".format(cal.get(Calendar.DAY_OF_MONTH)),
        month = "%02d".format(cal.get(Calendar.MONTH) + 1),
        weekday = weekday,
        second = cal.get(Calendar.SECOND),
    )
}

/** Chrome-free full-screen preview with the real time, so dynamic elements move. Tap anywhere to leave. */
@Composable
fun PreviewScreen(vm: EditorViewModel, onExit: () -> Unit) {
    BackHandler { onExit() }
    var pv by remember { mutableStateOf(nowPreview()) }
    var hint by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        while (true) {
            pv = nowPreview()
            delay(250)
        }
    }
    LaunchedEffect(Unit) {
        delay(2200)
        hint = false
    }
    val st = vm.state
    val painter = remember(st.screen, vm.fontResolver) { FacePainter(st.screen, pv, vm.fontResolver) }
    val livePainter = remember(st.screen, pv) { FacePainter(st.screen, pv, vm.fontResolver) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onExit() },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = st.screen.w.toFloat()
            val sh = st.screen.h.toFloat()
            val z = min(size.width / sw, size.height / sh)
            val ox = (size.width - sw * z) / 2f
            val oy = (size.height - sh * z) / 2f
            drawIntoCanvas { c ->
                val nc = c.nativeCanvas
                nc.save()
                nc.translate(ox, oy)
                nc.scale(z, z)
                livePainter.draw(nc, st.els, st.images, null, false)
                nc.restore()
            }
        }
        AnimatedVisibility(visible = hint, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xAA111111),
                modifier = Modifier.padding(bottom = 32.dp),
            ) {
                Text(
                    "Live preview \u00b7 tap to go back", color = Color.White,
                    style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
    }
}
