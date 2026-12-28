package com.hwface.editor.ui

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hwface.editor.data.RecentStore
import com.hwface.editor.ui.editor.EditorScreen
import com.hwface.editor.ui.editor.EditorViewModel
import com.hwface.editor.ui.gallery.GalleryScreen
import com.hwface.editor.ui.home.HomeScreen
import com.hwface.editor.ui.preview.PreviewScreen
import com.hwface.editor.ui.theme.ThemeMode
import com.hwface.editor.ui.theme.WatchfaceTheme

enum class AppScreen { Home, Editor, Gallery, Preview }

@Composable
fun App(vm: EditorViewModel = viewModel()) {
    val ctx = LocalContext.current
    val recents = remember { RecentStore(ctx) }
    var recentItems by remember { mutableStateOf(recents.list()) }
    var screen by remember { mutableStateOf(AppScreen.Home) }
    var themeMode by remember { mutableStateOf(ThemeMode.Dark) }
    val snackbarHost = remember { SnackbarHostState() }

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
                when (screen) {
                    AppScreen.Home -> HomeScreen(
                        themeMode = themeMode,
                        onToggleTheme = {
                            themeMode = when (themeMode) {
                                ThemeMode.Dark -> ThemeMode.Light
                                ThemeMode.Light -> ThemeMode.System
                                ThemeMode.System -> ThemeMode.Dark
                            }
                        },
                        recents = recentItems,
                        onOpenFile = { name, bytes ->
                            recents.save(name, bytes)
                            recentItems = recents.list()
                            vm.loadBytes(bytes)
                            screen = AppScreen.Editor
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
                SnackbarHost(snackbarHost, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 96.dp)) { data ->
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
