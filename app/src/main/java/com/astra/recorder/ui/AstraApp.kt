package com.astra.recorder.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.astra.recorder.media.DeviceCapabilities
import com.astra.recorder.settings.SettingsStore
import com.astra.recorder.ui.components.AstraLogo
import com.astra.recorder.ui.components.LocalOpenDrawer
import com.astra.recorder.ui.screens.AboutScreen
import com.astra.recorder.ui.screens.AudioScreen
import com.astra.recorder.ui.screens.BubbleScreen
import com.astra.recorder.ui.screens.FpsScreen
import com.astra.recorder.ui.screens.HomeScreen
import com.astra.recorder.ui.screens.NoiseScreen
import com.astra.recorder.ui.screens.PenScreen
import com.astra.recorder.ui.screens.PermissionsScreen
import com.astra.recorder.ui.screens.QualityScreen
import com.astra.recorder.ui.screens.RecordSettingsScreen
import com.astra.recorder.ui.screens.StudioScreenV3
import com.astra.recorder.ui.screens.VideosScreen
import com.astra.recorder.ui.theme.AstraMuted
import com.astra.recorder.ui.theme.AstraPurple
import com.astra.recorder.ui.theme.AstraSurface
import com.astra.recorder.ui.theme.AstraWhite
import kotlinx.coroutines.launch

@Composable
fun AstraApp(store: SettingsStore) {
    val stack = remember { mutableStateListOf(Screen.Home) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val current = stack.last()

    fun go(s: Screen) {
        if (s == Screen.Home) {
            stack.clear()
            stack.add(Screen.Home)
        } else if (stack.last() != s) {
            stack.add(s)
        }
    }

    // If the saved quality is not supported by this device's encoder, fall back to the best supported one.
    LaunchedEffect(Unit) {
        val cur = DeviceCapabilities.find(store.quality)
        if (!DeviceCapabilities.supportsSize(cur)) {
            DeviceCapabilities.qualities.lastOrNull { DeviceCapabilities.supportsSize(it) }?.let { store.quality = it.label }
        }
    }

    BackHandler(enabled = drawerState.isOpen || stack.size > 1) {
        if (drawerState.isOpen) scope.launch { drawerState.close() } else stack.removeAt(stack.lastIndex)
    }

    CompositionLocalProvider(LocalOpenDrawer provides { scope.launch { drawerState.open() }; Unit }) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = drawerState.isOpen,
            drawerContent = {
                ModalDrawerSheet(drawerContainerColor = AstraSurface) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
                        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            AstraLogo(48.dp)
                            Spacer(Modifier.width(12.dp))
                            Text("ASTRA Recorder", color = AstraWhite, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        }
                        Spacer(Modifier.padding(4.dp))
                        Screen.values().forEach { s ->
                            NavigationDrawerItem(
                                label = { Text(s.title) },
                                selected = s == current,
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    go(s)
                                },
                                colors = NavigationDrawerItemDefaults.colors(
                                    selectedContainerColor = AstraPurple.copy(alpha = 0.28f),
                                    unselectedContainerColor = Color.Transparent,
                                    selectedTextColor = AstraWhite,
                                    unselectedTextColor = AstraMuted
                                ),
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        ) {
            val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
            when (current) {
                Screen.Home -> HomeScreen(store, ::go)
                Screen.Record -> RecordSettingsScreen(store, back)
                Screen.Audio -> AudioScreen(store, back, ::go)
                Screen.Quality -> QualityScreen(store, back)
                Screen.Fps -> FpsScreen(store, back)
                Screen.Bubble -> BubbleScreen(store, back, ::go)
                Screen.Pen -> PenScreen(store, back)
                Screen.Noise -> NoiseScreen(store, back)
                Screen.Studio -> StudioScreenV3(store, back)
                Screen.Videos -> VideosScreen(back)
                Screen.Permissions -> PermissionsScreen(back)
                Screen.About -> AboutScreen(back)
            }
        }
    }
}
