package com.hwface.editor.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hwface.editor.core.openHwt
import com.hwface.editor.core.readElements
import com.hwface.editor.data.RecentStore
import com.hwface.editor.data.SettingsStore
import com.hwface.editor.domain.PreviewValues
import com.hwface.editor.render.BitmapCache
import com.hwface.editor.render.DefaultFonts
import com.hwface.editor.render.FacePainter
import com.hwface.editor.ui.editor.EditorScreen
import com.hwface.editor.ui.editor.EditorViewModel
import com.hwface.editor.ui.gallery.GalleryScreen
import com.hwface.editor.ui.home.HomeScreen
import com.hwface.editor.ui.preview.PreviewScreen
import com.hwface.editor.ui.theme.ThemeMode
import com.hwface.editor.ui.theme.WatchfaceTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

enum class AppScreen { Home, Editor, Gallery, Preview }

internal fun findActivity(ctx: Context?): Activity? {
    var c = ctx
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Draws the face at a small size for the Recent list. Returns PNG bytes, or null when the file cannot be read. */
private fun makeThumb(bytes: ByteArray): ByteArray? = try {
    val opened = openHwt(bytes)
    val els = readElements(opened.layout, opened.images, opened.screen)
    val painter = FacePainter(opened.screen, PreviewValues(), DefaultFonts, BitmapCache())
    val bmp = painter.renderBitmap(els, opened.images, false, opened.screen.w, opened.screen.h)
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    out.toByteArray()
} catch (e: Exception) {
    null
}

@Composable
fun App(vm: EditorViewModel = viewModel()) {
    val ctx = LocalContext.current
    val recents = remember { RecentStore(ctx) }
    val settings = remember { SettingsStore(ctx) }
    val scope = rememberCoroutineScope()
    var recentItems by remember { mutableStateOf(recents.list()) }
    var screen by remember { mutableStateOf(AppScreen.Home) }
    var themeMode by remember { mutableStateOf(settings.themeMode) }
    val snackbarHost = remember { SnackbarHostState() }
    val view = LocalView.current
    val dark = when (themeMode) {
        ThemeMode.Dark -> true
        ThemeMode.Light -> false
        ThemeMode.System -> isSystemInDarkTheme()
    }
    // Light or dark status/nav bar icons follow the app theme, not the phone theme.
    SideEffect {
        val window = findActivity(view.context)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }

    LaunchedEffect(vm.toast?.id) {
        val t = vm.toast
        if (t != null) {
            snackbarHost.showSnackbar(t.text)
            vm.clearToast()
        }
    }

    WatchfaceTheme(themeMode) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = screen,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        val springSpec = spring<androidx.compose.ui.unit.IntOffset>(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
                        when {
                            targetState == AppScreen.Preview ->
                                (fadeIn(tween(240)) + scaleIn(initialScale = 0.92f, animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))) togetherWith
                                    (fadeOut(tween(160)) + scaleOut(targetScale = 1.03f, animationSpec = tween(180)))
                            initialState == AppScreen.Preview ->
                                (fadeIn(tween(220)) + scaleIn(initialScale = 0.97f)) togetherWith fadeOut(tween(160))
                            targetState == AppScreen.Gallery ->
                                (slideInVertically(springSpec) { it / 4 } + fadeIn(tween(220))) togetherWith
                                    (slideOutVertically(tween(180)) { -it / 6 } + fadeOut(tween(140)))
                            initialState == AppScreen.Gallery ->
                                (slideInVertically(springSpec) { -it / 4 } + fadeIn(tween(220))) togetherWith
                                    (slideOutVertically(tween(180)) { it / 6 } + fadeOut(tween(140)))
                            targetState.ordinal > initialState.ordinal ->
                                (slideInHorizontally(springSpec) { it / 4 } + fadeIn(tween(220))) togetherWith
                                    (slideOutHorizontally(tween(180)) { -it / 8 } + fadeOut(tween(140)))
                            else ->
                                (slideInHorizontally(springSpec) { -it / 4 } + fadeIn(tween(220))) togetherWith
                                    (slideOutHorizontally(tween(180)) { it / 8 } + fadeOut(tween(140)))
                        }
                    },
                    label = "appScreen",
                ) { target ->
                when (target) {
                    AppScreen.Home -> HomeScreen(
                        themeMode = themeMode,
                        onToggleTheme = {
                            themeMode = when (themeMode) {
                                ThemeMode.Dark -> ThemeMode.Light
                                ThemeMode.Light -> ThemeMode.System
                                ThemeMode.System -> ThemeMode.Dark
                            }
                            settings.themeMode = themeMode
                        },
                        recents = recentItems,
                        onOpenFile = { name, bytes ->
                            recents.save(name, bytes)
                            recentItems = recents.list()
                            vm.loadBytes(bytes)
                            screen = AppScreen.Editor
                            scope.launch {
                                val thumb = withContext(Dispatchers.IO) { makeThumb(bytes) }
                                if (thumb != null) {
                                    recents.saveThumb(name, thumb)
                                    recentItems = recents.list()
                                }
                            }
                        },
                        onOpenRecent = { item ->
                            val bytes = recents.load(item.name)
                            if (bytes != null) {
                                vm.loadBytes(bytes)
                                screen = AppScreen.Editor
                            } else {
                                recents.remove(item.name)
                                recentItems = recents.list()
                            }
                        },
                        onDeleteRecent = { item ->
                            recents.remove(item.name)
                            recentItems = recents.list()
                        },
                        onNewFace = { code, template ->
                            vm.newFromTemplate(code, template)
                            screen = AppScreen.Editor
                        },
                        onGallery = { screen = AppScreen.Gallery },
                    )
                    AppScreen.Editor -> EditorScreen(
                        vm = vm,
                        onBack = { screen = AppScreen.Home },
                        onPreview = { screen = AppScreen.Preview },
                    )
                    AppScreen.Gallery -> GalleryScreen(
                        editor = vm,
                        onBack = { screen = AppScreen.Home },
                        onOpenEditor = { screen = AppScreen.Editor },
                    )
                    AppScreen.Preview -> PreviewScreen(
                        vm = vm,
                        onExit = { screen = AppScreen.Editor },
                    )
                }
                }
                SnackbarHost(snackbarHost, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 128.dp)) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = if (vm.toast?.error == true) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.inverseSurface,
                        contentColor = if (vm.toast?.error == true) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.inverseOnSurface,
                    )
                }
            }
        }
    }
}
