package com.arwen.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.arwen.app.gate.DeviceCapabilityGate
import com.arwen.app.gate.IncompatibleDeviceScreen
import com.arwen.app.ui.library.LibraryScreen
import com.arwen.app.ui.player.AudiobookPlayerScreen
import com.arwen.app.ui.settings.SettingsScreen
import com.arwen.app.ui.theme.ArwenTheme
import com.arwen.core.player.AudiobookPlayerController
import com.arwen.core.tts.KokoroTtsSynthesizer
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var playerController: AudiobookPlayerController

    @Inject
    lateinit var kokoroSynthesizer: KokoroTtsSynthesizer

    private val requestNotificationsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val capabilityReport = DeviceCapabilityGate.evaluate(this)

        if (!capabilityReport.isCompatible) {
            setContent {
                ArwenTheme {
                    IncompatibleDeviceScreen(
                        report = capabilityReport,
                        onCloseApp = { finishAffinity() },
                    )
                }
            }
            return
        }

        requestNotificationPermissionIfNeeded()

        setContent {
            ArwenTheme {
                LaunchedEffect(Unit) {
                    lifecycleScope.launch {
                        runCatching { kokoroSynthesizer.warmup() }
                    }
                }

                val navController = rememberNavController()
                NavHost(
                    navController = navController,
                    startDestination = ROUTE_LIBRARY,
                ) {
                    composable(ROUTE_LIBRARY) {
                        LibraryScreen(
                            onOpenBook = { bookId ->
                                navController.navigate("player/$bookId")
                            },
                            onOpenSettings = {
                                navController.navigate(ROUTE_SETTINGS)
                            },
                        )
                    }
                    composable(ROUTE_SETTINGS) {
                        SettingsScreen(
                            onBack = { navController.popBackStack() },
                        )
                    }
                    composable(
                        route = ROUTE_PLAYER,
                        arguments = listOf(navArgument("bookId") { type = NavType.StringType }),
                    ) {
                        AudiobookPlayerScreen(
                            onBack = { navController.popBackStack() },
                        )
                    }
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        if (::playerController.isInitialized) {
            playerController.persistProgressNow()
        }
    }

    override fun onStop() {
        super.onStop()
        if (::playerController.isInitialized) {
            playerController.persistProgressNow()
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestNotificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    companion object {
        private const val ROUTE_LIBRARY = "library"
        private const val ROUTE_SETTINGS = "settings"
        private const val ROUTE_PLAYER = "player/{bookId}"
    }
}
