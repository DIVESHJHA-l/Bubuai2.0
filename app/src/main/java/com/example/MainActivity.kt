package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.configureAppCheck
import com.example.ui.BubuViewModel
import com.example.ui.screens.CommandHudScreen
import com.example.ui.screens.SystemSettingsScreen
import com.example.ui.screens.VisionInspectorScreen
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.BubuTheme
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid

const val ROUTE_CORE = "core"
const val ROUTE_VISION = "vision"
const val ROUTE_SYSTEM = "system"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before rendering UI or creating ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            BubuTheme {
                BubuApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BubuApp(viewModel: BubuViewModel = viewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_CORE

    val mode by viewModel.mode.collectAsStateWithLifecycle()
    val micAmplitude by viewModel.micAmplitude.collectAsStateWithLifecycle()
    val statusDetail by viewModel.statusDetail.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val readiness by viewModel.readiness.collectAsStateWithLifecycle()
    val conversation by viewModel.conversation.collectAsStateWithLifecycle()
    val liveTraces by viewModel.liveTraces.collectAsStateWithLifecycle()
    val pendingConfirmation by viewModel.pendingConfirmation.collectAsStateWithLifecycle()
    val errorBanner by viewModel.errorBanner.collectAsStateWithLifecycle()
    val latestSnapshot by viewModel.latestSnapshot.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshReadiness()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshReadiness()
        if (granted && settings.backgroundListeningEnabled) {
            viewModel.startBackgroundAssistant()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshReadiness()
    }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            viewModel.onMediaProjectionGranted(result.resultCode, data)
        }
        viewModel.refreshReadiness()
    }

    fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openBatterySettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val navItems = listOf(
        Triple(ROUTE_CORE, stringResource(R.string.nav_core), Icons.Rounded.GraphicEq to Icons.Outlined.Tune),
        Triple(ROUTE_VISION, stringResource(R.string.nav_vision), Icons.Rounded.RemoveRedEye to Icons.Outlined.RemoveRedEye),
        Triple(ROUTE_SYSTEM, stringResource(R.string.nav_settings), Icons.Rounded.Settings to Icons.Outlined.Settings)
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 720.dp

        Scaffold(
            containerColor = ObsidianVoid,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "BUBU",
                            style = MaterialTheme.typography.headlineMedium,
                            color = ArcCyan
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = ObsidianVoid,
                        titleContentColor = ArcCyan
                    )
                )
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(containerColor = ObsidianSurface) {
                        navItems.forEach { (route, label, icons) ->
                            val selected = currentRoute == route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(route) {
                                        popUpTo(ROUTE_CORE) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) icons.first else icons.second,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("nav_$route")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(containerColor = ObsidianSurface) {
                        navItems.forEach { (route, label, icons) ->
                            val selected = currentRoute == route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(route) {
                                        popUpTo(ROUTE_CORE) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) icons.first else icons.second,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("rail_$route")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_CORE
                    ) {
                        composable(ROUTE_CORE) {
                            CommandHudScreen(
                                mode = mode,
                                micAmplitude = micAmplitude,
                                statusDetail = statusDetail,
                                partialTranscript = partialTranscript,
                                readiness = readiness,
                                conversation = conversation,
                                liveTraces = liveTraces,
                                pendingConfirmation = pendingConfirmation,
                                errorBanner = errorBanner,
                                onStartBackground = { viewModel.startBackgroundAssistant() },
                                onStopBackground = { viewModel.stopBackgroundAssistant() },
                                onStartVoiceSession = { viewModel.startManualSession() },
                                onEndSessionToStandby = { viewModel.endConversationToStandby() },
                                onInterruptSpeech = { viewModel.interruptCurrentSpeech() },
                                onSubmitTextCommand = { viewModel.submitTextCommand(it) },
                                onConfirmAction = { viewModel.respondToConfirmation(it) },
                                onRequestMicPermission = {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onRequestNotificationPermission = { requestNotifications() },
                                onOpenAccessibilitySettings = { openAccessibilitySettings() },
                                onRequestVisualCapture = {
                                    mediaProjectionLauncher.launch(viewModel.createMediaProjectionIntent())
                                },
                                onDismissError = { viewModel.clearError() }
                            )
                        }

                        composable(ROUTE_VISION) {
                            BackHandler {
                                navController.navigate(ROUTE_CORE) {
                                    popUpTo(ROUTE_CORE) { inclusive = false }
                                    launchSingleTop = true
                                }
                            }
                            VisionInspectorScreen(
                                snapshot = latestSnapshot,
                                readiness = readiness,
                                onInspectScreenNow = { viewModel.inspectScreenNow() },
                                onGrantProjection = {
                                    mediaProjectionLauncher.launch(viewModel.createMediaProjectionIntent())
                                },
                                onStopProjection = { viewModel.stopMediaProjection() },
                                onOpenAccessibilitySettings = { openAccessibilitySettings() }
                            )
                        }

                        composable(ROUTE_SYSTEM) {
                            BackHandler {
                                navController.navigate(ROUTE_CORE) {
                                    popUpTo(ROUTE_CORE) { inclusive = false }
                                    launchSingleTop = true
                                }
                            }
                            SystemSettingsScreen(
                                settings = settings,
                                readiness = readiness,
                                onUpdateOwnerName = { viewModel.updateOwnerName(it) },
                                onUpdateWakePhrases = { viewModel.updateWakePhrases(it) },
                                onSetActivationSound = { viewModel.setActivationSoundEnabled(it) },
                                onSetBackgroundListening = { viewModel.setBackgroundListeningEnabled(it) },
                                onSetEndOfSpeechMs = { viewModel.setEndOfSpeechSilenceMs(it) },
                                onSetIdleTimeoutSec = { viewModel.setSessionIdleTimeoutSec(it) },
                                onSetBargeInEnabled = { viewModel.setBargeInEnabled(it) },
                                onSetBargeInSensitivity = { viewModel.setBargeInSensitivity(it) },
                                onSetSpeechLocale = { viewModel.setSpeechLocale(it) },
                                onSetCloudVisionEnabled = { viewModel.setCloudVisionEnabled(it) },
                                onSetTtsRate = { viewModel.setTtsSpeechRate(it) },
                                onRequestMicPermission = {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onRequestNotificationPermission = { requestNotifications() },
                                onOpenAccessibilitySettings = { openAccessibilitySettings() },
                                onOpenBatterySettings = { openBatterySettings() }
                            )
                        }
                    }
                }
            }
        }
    }
}
