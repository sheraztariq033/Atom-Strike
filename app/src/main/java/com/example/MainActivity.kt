package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.game.GamePhase
import com.example.render.AtomStrikeGlView
import com.example.ui.ActiveModal
import com.example.ui.ArmoryOverlay
import com.example.ui.CodexOverlay
import com.example.ui.CombatHud
import com.example.ui.GameOverOverlay
import com.example.ui.GameViewModel
import com.example.ui.LeaderboardOverlay
import com.example.ui.MapsOverlay
import com.example.ui.PauseOverlay
import com.example.ui.TitleOverlay
import com.example.ui.UpgradeDraftOverlay
import com.example.ui.theme.AtomStrikeTheme

class MainActivity : ComponentActivity() {

    private val viewModel: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureImmersiveLandscape()

        setContent {
            AtomStrikeTheme {
                AtomStrikeScreen(viewModel = viewModel)
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }

    private fun configureImmersiveLandscape() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()
    }

    private fun hideSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}

@Composable
private fun AtomStrikeScreen(viewModel: GameViewModel) {
    val hud by viewModel.hudState.collectAsStateWithLifecycle()
    val profile by viewModel.careerProfile.collectAsStateWithLifecycle()
    val topScores by viewModel.topScores.collectAsStateWithLifecycle()
    val activeModal by viewModel.activeModal.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val glView = remember {
        AtomStrikeGlView(context, viewModel.simulation)
    }

    // Sync Armory live 3D close-up camera mode
    LaunchedEffect(activeModal) {
        glView.renderer.armoryShowcaseActive = (activeModal == ActiveModal.ARMORY)
    }

    // Lifecycle binding for GLSurfaceView & auto-pause on background
    DisposableEffect(lifecycleOwner, glView) {
        var wasPaused = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    if (wasPaused) {
                        glView.onResume()
                        wasPaused = false
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    wasPaused = true
                    viewModel.pauseIfPlaying()
                    glView.onPause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // System back button handling
    BackHandler(enabled = activeModal != ActiveModal.NONE || hud.phase != GamePhase.TITLE) {
        when {
            activeModal != ActiveModal.NONE -> viewModel.closeModal()
            hud.phase == GamePhase.PLAYING -> viewModel.togglePause()
            hud.phase == GamePhase.PAUSED -> viewModel.togglePause()
            hud.phase == GamePhase.GAME_OVER -> viewModel.returnToMenu()
            else -> Unit
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Real-time OpenGL ES 3.0 3D PBR Battlefield Viewport
        AndroidView(
            factory = { glView },
            modifier = Modifier.fillMaxSize()
        )

        // Cinematic incandescent flash overlay during Atom Strike Nuke detonation
        if (hud.nukeFlashAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        androidx.compose.ui.graphics.Color(1f, 0.94f, 0.78f, hud.nukeFlashAlpha * 0.75f)
                    )
            )
        }

        // Compose Tactical UI Layer
        when (hud.phase) {
            GamePhase.TITLE -> {
                when (activeModal) {
                    ActiveModal.NONE -> TitleOverlay(
                        profile = profile,
                        selectedMap = hud.selectedMap,
                        selectedDifficulty = hud.difficulty,
                        onSelectDifficulty = viewModel::selectDifficulty,
                        onPlayNow = viewModel::startGame,
                        onOpenMaps = viewModel::openMaps,
                        onOpenArmory = viewModel::openArmory,
                        onOpenCodex = viewModel::openCodex,
                        onOpenLeaderboard = viewModel::openLeaderboard,
                        onToggleSfx = viewModel::toggleSfx,
                        onToggleHaptics = viewModel::toggleHaptics
                    )
                    ActiveModal.MAPS -> MapsOverlay(
                        selectedMap = hud.selectedMap,
                        onSelectMap = viewModel::selectMap,
                        onDeployNow = viewModel::startGame,
                        onClose = viewModel::closeModal
                    )
                    ActiveModal.ARMORY -> ArmoryOverlay(
                        profile = profile,
                        previewedSkin = hud.selectedSkin,
                        onPreviewSkin = viewModel::previewSkinLive,
                        onEquipSkin = viewModel::equipSkin,
                        onClose = viewModel::closeModal
                    )
                    ActiveModal.CODEX -> CodexOverlay(
                        onClose = viewModel::closeModal
                    )
                    ActiveModal.LEADERBOARD -> LeaderboardOverlay(
                        scores = topScores,
                        onClose = viewModel::closeModal
                    )
                }
            }

            GamePhase.PLAYING -> {
                CombatHud(
                    hud = hud,
                    sfxEnabled = profile.sfxEnabled,
                    onPause = viewModel::togglePause,
                    onToggleSfx = viewModel::toggleSfx,
                    onFireSuperweapon = viewModel::fireSuperweapon,
                    onSelectWarhead = viewModel::selectWarhead
                )
            }

            GamePhase.PAUSED -> {
                CombatHud(
                    hud = hud,
                    sfxEnabled = profile.sfxEnabled,
                    onPause = viewModel::togglePause,
                    onToggleSfx = viewModel::toggleSfx,
                    onFireSuperweapon = viewModel::fireSuperweapon,
                    onSelectWarhead = viewModel::selectWarhead
                )
                PauseOverlay(
                    sfxEnabled = profile.sfxEnabled,
                    hapticsEnabled = profile.hapticsEnabled,
                    onToggleSfx = viewModel::toggleSfx,
                    onToggleHaptics = viewModel::toggleHaptics,
                    onResume = viewModel::togglePause,
                    onRestart = viewModel::startGame,
                    onReturnMenu = viewModel::returnToMenu
                )
            }

            GamePhase.UPGRADE_DRAFT -> {
                UpgradeDraftOverlay(
                    waveCleared = hud.wave,
                    choices = hud.upgradeChoices,
                    activeUpgrades = hud.activeUpgrades,
                    onPickUpgrade = viewModel::pickUpgrade
                )
            }

            GamePhase.GAME_OVER -> {
                GameOverOverlay(
                    hud = hud,
                    onRestart = viewModel::startGame,
                    onReturnMenu = viewModel::returnToMenu
                )
            }
        }
    }
}
