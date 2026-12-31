package com.hwface.editor.ui.preview

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.hwface.editor.ui.theme.expressivePress
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.hwface.editor.domain.PreviewValues
import com.hwface.editor.domain.WEEK
import com.hwface.editor.render.BitmapCache
import com.hwface.editor.render.FacePainter
import com.hwface.editor.ui.editor.EditorViewModel
import com.hwface.editor.ui.findActivity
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
    val view = LocalView.current
    // Hide the phone's status and navigation bars so only the face is on screen.
    DisposableEffect(Unit) {
        val window = findActivity(view.context)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    var pv by remember { mutableStateOf(nowPreview()) }
    var hint by remember { mutableStateOf(true) }
    val appear = remember { Animatable(0.86f) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow))
    }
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
    // One bitmap cache for the whole preview: the pictures stay decoded as the clock ticks.
    val cache = remember { BitmapCache() }
    val livePainter = remember(st.screen, pv, vm.fontResolver) { FacePainter(st.screen, pv, vm.fontResolver, cache) }
    val aod = st.aod
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onExit() },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = appear.value
                scaleY = appear.value
                alpha = ((appear.value - 0.84f) / 0.16f).coerceIn(0f, 1f)
            },
        ) {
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
                // Show the same mode (Normal or AOD) that is open in the editor.
                livePainter.draw(nc, st.els, st.images, null, aod)
                nc.restore()
            }
        }
        val aodEnabled = st.screen.aod != null || vm.hasAod()
        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedVisibility(visible = hint, enter = fadeIn(), exit = fadeOut()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xAA111111),
                    modifier = Modifier.padding(bottom = 12.dp),
                ) {
                    Text(
                        "Live preview \u00b7 tap the face to go back", color = Color.White,
                        style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
            }
            if (aodEnabled) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xCC1D2024),
                    modifier = Modifier.semantics { contentDescription = "Preview mode" },
                ) {
                    Row(
                        Modifier.padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        ModePill("Normal", selected = !aod, onClick = { vm.setMode(false) })
                        ModePill("AOD", selected = aod, onClick = { vm.setMode(true) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ModePill(label: String, selected: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = source,
        shape = RoundedCornerShape(18.dp),
        color = if (selected) Color(0xFFA8C8FF) else Color.Transparent,
        contentColor = if (selected) Color(0xFF06305F) else Color(0xFFE2E2E9),
        modifier = Modifier
            .height(36.dp)
            .expressivePress(source, pressedScale = 0.94f)
            .semantics { contentDescription = if (selected) "$label preview, selected" else "Switch to $label preview" },
    ) {
        Box(Modifier.padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}
