package com.example

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.DefenseShip
import com.example.data.HangarUpgrade
import com.example.data.OverclockCatalog
import com.example.data.SettlementProgressEntity
import com.example.data.SiloSkin
import com.example.data.SuperweaponType
import com.example.data.UpgradeDefinition
import com.example.data.WarheadMode
import com.example.game.GameHudState
import com.example.game.GamePhase
import com.example.game.ProjectedOverlayState
import com.example.monetization.MonetizationFeedback
import com.example.render.AtomStrikeGlView
import com.example.ui.ActiveModal
import com.example.ui.BattlefieldAssistiveLayer
import com.example.ui.CodexOverlay
import com.example.ui.CombatHud
import com.example.ui.DailyOpsOverlay
import com.example.ui.EarthGlobeOverlay
import com.example.ui.GameOverOverlay
import com.example.ui.GameViewModel
import com.example.ui.HangarOverlay
import com.example.ui.LeaderboardOverlay
import com.example.ui.LocalReducedMotion
import com.example.ui.MapsOverlay
import com.example.ui.OverwriteCheckpointDialog
import com.example.ui.PauseConfirmAction
import com.example.ui.PauseOverlay
import com.example.ui.RaidIntroOverlay
import com.example.ui.SettingsOverlay
import com.example.ui.SettlementUpgradesOverlay
import com.example.ui.ShopOverlay
import com.example.ui.StoryChapterVictoryOverlay
import com.example.ui.TitleOverlay
import com.example.ui.UpgradeDraftOverlay
import com.example.ui.statusLiveRegion
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.AtomStrikeTheme
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.ObsidianBackdrop
import com.example.ui.theme.OrdnanceAmber
import com.example.ui.theme.SignalCrimson
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

class MainActivity : ComponentActivity() {
    private val viewModel: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            AtomStrikeTheme {
                AtomStrikeScreen(viewModel = viewModel)
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            // Post system-bar hiding after initial SurfaceSyncGroup frame completes to prevent wmsSync races
            window.decorView.post {
                hideSystemBars()
            }
        } else {
            viewModel.pauseIfPlaying()
        }
    }

    private fun hideSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}

@Composable
internal fun AtomStrikeScreen(
    viewModel: GameViewModel,
    mountGlView: Boolean = true,
    onRootCompose: (() -> Unit)? = null,
) {
    onRootCompose?.invoke()

    val route by viewModel.screenRouteState.collectAsStateWithLifecycle()
    val profile by viewModel.careerProfile.collectAsStateWithLifecycle()
    val topScores by viewModel.topScores.collectAsStateWithLifecycle()
    val dailyContracts by viewModel.dailyContracts.collectAsStateWithLifecycle()
    val dailyOperation by viewModel.dailyOperation.collectAsStateWithLifecycle()
    val todayEpochDay by viewModel.todayEpochDay.collectAsStateWithLifecycle()
    val leaderboardDifficulty by viewModel.leaderboardDifficultyFilter.collectAsStateWithLifecycle()
    val activeModal by viewModel.activeModal.collectAsStateWithLifecycle()
    val mapsInitialTab by viewModel.mapsInitialTab.collectAsStateWithLifecycle()
    val monetization by viewModel.monetizationState.collectAsStateWithLifecycle()
    val debriefDoubledRunId by viewModel.debriefDoubledRunId.collectAsStateWithLifecycle()
    val savedCheckpoint by viewModel.savedCheckpoint.collectAsStateWithLifecycle()
    val settlements by viewModel.settlements.collectAsStateWithLifecycle()
    val upgradeTargetMap by viewModel.upgradeTargetMap.collectAsStateWithLifecycle()
    val pendingRunLaunch by viewModel.pendingRunLaunch.collectAsStateWithLifecycle()
    val reducedMotion by viewModel.reducedMotionEnabled.collectAsStateWithLifecycle()
    val systemReducedMotion by viewModel.systemReducedMotion.collectAsStateWithLifecycle()
    val graphicsErrorVisible by viewModel.graphicsErrorVisible.collectAsStateWithLifecycle()
    val graphicsSafeMode by viewModel.graphicsSafeMode.collectAsStateWithLifecycle()
    val storageBootstrapError by viewModel.storageBootstrapError.collectAsStateWithLifecycle()
    val storageSynced by viewModel.storageSynced.collectAsStateWithLifecycle()

    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = LocalActivity.current
    val context = LocalContext.current
    val copyDiagnostics: () -> Unit = {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(
            ClipData.newPlainText("Atom Strike Diagnostics", viewModel.buildDiagnosticsReport()),
        )
    }

    SyncPhaseOrientation(phase = route.phase)

    // Defer GLSurfaceView creation until Compose's first two frames have committed so
    // ViewRootImpl's initial SurfaceSyncGroup (wmsSync-VRI) finishes in <30ms without EGL contention.
    var glMounted by remember { mutableStateOf(false) }
    var glView by remember { mutableStateOf<AtomStrikeGlView?>(null) }
    var glMountGeneration by remember { mutableIntStateOf(0) }
    var pauseConfirmAction by remember { mutableStateOf<PauseConfirmAction?>(null) }

    LaunchedEffect(route.phase) {
        if (route.phase != GamePhase.PAUSED) {
            pauseConfirmAction = null
        }
    }

    if (mountGlView) {
        LaunchedEffect(Unit) {
            withFrameNanos { }
            withFrameNanos { }
            delay(160L)
            glMounted = true
            // Initialize Firebase Auth, App Check, Firestore, Play Billing v7, and AdMob mediation post-frame
            viewModel.initializeMonetizationPostFrame()
        }
    }

    // Sync Armory live 3D close-up camera mode
    LaunchedEffect(activeModal, glView) {
        glView?.renderer?.armoryShowcaseActive = (activeModal == ActiveModal.ARMORY)
    }

    LaunchedEffect(graphicsSafeMode) {
        if (graphicsSafeMode) {
            glView = null
        }
    }

    // Lifecycle binding for GLSurfaceView & auto-pause on background
    DisposableEffect(lifecycleOwner, glView) {
        val currentGlView = glView
        var wasPaused = false
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> {
                        viewModel.refreshSystemMotionScale()
                        viewModel.onAppForegrounded()
                        if (wasPaused) {
                            currentGlView?.onResume()
                            wasPaused = false
                        }
                    }

                    Lifecycle.Event.ON_PAUSE -> {
                        wasPaused = true
                        viewModel.pauseIfPlaying()
                        viewModel.onAppBackgrounded()
                        currentGlView?.queueEvent { viewModel.simulation.drainPendingCommands() }
                        currentGlView?.onPause()
                    }

                    else -> {
                        Unit
                    }
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            currentGlView?.dispose()
        }
    }

    // Track modal and phase transitions to restore focus to the triggering control on dialog close
    var previousModal by remember { mutableStateOf(activeModal) }
    var previousPhase by remember { mutableStateOf(route.phase) }
    var restoreTitleFocusModal by remember { mutableStateOf<ActiveModal?>(null) }
    val combatPauseFocusRequester = remember { FocusRequester() }

    LaunchedEffect(activeModal, route.phase) {
        when {
            route.phase == GamePhase.TITLE &&
                activeModal == ActiveModal.NONE &&
                previousModal != ActiveModal.NONE -> {
                restoreTitleFocusModal = previousModal
            }

            route.phase == GamePhase.TITLE &&
                activeModal == ActiveModal.NONE &&
                (previousPhase == GamePhase.GAME_OVER || previousPhase == GamePhase.CHAPTER_VICTORY) -> {
                restoreTitleFocusModal = ActiveModal.NONE
            }

            route.phase == GamePhase.PLAYING &&
                (previousPhase == GamePhase.PAUSED || previousPhase == GamePhase.UPGRADE_DRAFT) -> {
                withFrameNanos { }
                runCatching { combatPauseFocusRequester.requestFocus() }
            }
        }
        previousModal = activeModal
        previousPhase = route.phase
    }

    // System back button handling: active dialogs intercept Back directly via onDismissRequest
    BackHandler(enabled = route.phase == GamePhase.PLAYING) {
        viewModel.togglePause()
    }

    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        val isReducedMotion = LocalReducedMotion.current
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(ObsidianBackdrop),
        ) {
            // Real-time OpenGL ES 3.0 3D PBR Battlefield Viewport (mounted cleanly post-first-frame; skipped in Safe Mode)
            if (mountGlView && glMounted && !graphicsSafeMode) {
                key(glMountGeneration) {
                    AndroidView(
                        factory = { ctx ->
                            AtomStrikeGlView(
                                context = ctx,
                                simulation = viewModel.simulation,
                                onCoreShaderFailure = viewModel::onCoreShaderFailure,
                            ).also { created ->
                                created.renderer.armoryShowcaseActive = (activeModal == ActiveModal.ARMORY)
                                glView = created
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            // Reusable keyboard, D-pad, Switch Access, and TalkBack command layer over the GL viewport
            if (route.phase == GamePhase.PLAYING) {
                BattlefieldAssistiveLayerHost(
                    hudStateFlow = viewModel.hudState,
                    onFocusChanged = viewModel::setReticleFocusActive,
                    onMoveReticle = viewModel::moveReticle,
                    onCycleTarget = viewModel::cycleReticleTarget,
                    onFireAtReticle = viewModel::fireAtReticle,
                    onRedirectOrbitalBeam = viewModel::redirectOrbitalBeamToReticle,
                    onSelectWarhead = viewModel::selectWarhead,
                    onFireSuperweapon = viewModel::fireSuperweapon,
                    onReloadWeapon = viewModel::reloadWeapon,
                    onPause = viewModel::togglePause,
                )
            }

            // Reduced-area radial flash fallback in default mode (WCAG 2.3.1 G176); fully suppressed in reduced motion or reduced flash & shake
            NukeFlashOverlay(
                nukeFlashAlphaFlow = viewModel.nukeFlashAlpha,
                reducedFlashAndShake = profile.reducedFlashAndShake,
            )

            // Compose Tactical UI Layer
            when (route.phase) {
                GamePhase.TITLE -> {
                    when (activeModal) {
                        ActiveModal.NONE -> {
                            TitleOverlay(
                                profile = profile,
                                selectedMap = route.selectedMap,
                                selectedDifficulty = route.difficulty,
                                atomCores = monetization.atomCores,
                                savedCheckpoint = savedCheckpoint,
                                reducedMotionEnabled = isReducedMotion,
                                dailyContracts = dailyContracts,
                                todayEpochDay = todayEpochDay,
                                onSelectDifficulty = viewModel::selectDifficulty,
                                onPlayNow = { viewModel.requestStartGame(playRaidIntro = true) },
                                onResumeRun = viewModel::resumeSavedRun,
                                onOpenDailyOps = viewModel::openDailyOps,
                                onOpenEarthGlobe = viewModel::openEarthGlobe,
                                onOpenStory = viewModel::openStoryCampaign,
                                onOpenMaps = { viewModel.openMaps(initialTab = 1) },
                                onOpenArmory = viewModel::openArmory,
                                onOpenShop = viewModel::openShop,
                                onOpenCodex = viewModel::openCodex,
                                onOpenLeaderboard = viewModel::openLeaderboard,
                                onOpenSettings = viewModel::openSettings,
                                onToggleSfx = viewModel::toggleSfx,
                                onToggleHaptics = viewModel::toggleHaptics,
                                onToggleReducedMotion = viewModel::toggleReducedMotion,
                                restoreFocusModal = restoreTitleFocusModal,
                                onFocusRestored = { restoreTitleFocusModal = null },
                            )
                        }

                        ActiveModal.EARTH_GLOBE -> {
                            EarthGlobeOverlay(
                                selectedMap = route.selectedMap,
                                settlements = settlements,
                                alloyBalance = profile.alloyBalance,
                                onSelectMap = viewModel::selectMap,
                                onOpenUpgrades = viewModel::openSettlementUpgrades,
                                onDeployMission = viewModel::deployFromGlobe,
                                onClose = viewModel::closeModal,
                            )
                        }

                        ActiveModal.SETTLEMENT_UPGRADES -> {
                            val activeSettlement =
                                settlements[upgradeTargetMap]
                                    ?: SettlementProgressEntity(
                                        mapName = upgradeTargetMap.name,
                                        isReclaimed = upgradeTargetMap == BattleMap.NEW_YORK,
                                    )
                            SettlementUpgradesOverlay(
                                map = upgradeTargetMap,
                                settlement = activeSettlement,
                                alloyBalance = profile.alloyBalance,
                                onPurchaseUpgrade = viewModel::purchaseSettlementUpgrade,
                                onBackToGlobe = viewModel::openEarthGlobe,
                                onClose = viewModel::closeModal,
                            )
                        }

                        ActiveModal.DAILY_OPS -> {
                            DailyOpsOverlay(
                                profile = profile,
                                todayEpochDay = todayEpochDay,
                                contracts = dailyContracts,
                                operation = dailyOperation,
                                reducedMotionEnabled = isReducedMotion,
                                onClaimStreak = viewModel::claimStreakReward,
                                onClaimContract = viewModel::claimContractReward,
                                onLaunchDailyOp = viewModel::requestLaunchDailyOperation,
                                onOpenHangar = viewModel::openArmory,
                                onClose = viewModel::closeModal,
                            )
                        }

                        ActiveModal.SHOP -> {
                            ShopOverlay(
                                state = monetization,
                                profile = profile,
                                onSignInOrSync = { viewModel.signInOrSyncCloud(activity) },
                                onRestorePurchases = viewModel::restoreShopPurchases,
                                onPurchaseProduct = { productId -> viewModel.purchaseShopProduct(activity, productId) },
                                onEquipSkin = viewModel::equipSkin,
                                onDismissStatus = viewModel::dismissShopFeedback,
                                onClose = viewModel::closeModal,
                                onRetryAction = { viewModel.retryShopAction(activity) },
                            )
                        }

                        ActiveModal.MAPS -> {
                            MapsOverlayHost(
                                hudStateFlow = viewModel.hudState,
                                selectedMap = route.selectedMap,
                                highestStoryChapterUnlocked = profile.highestStoryChapterUnlocked,
                                completedStoryChapters = profile.completedStoryChapters(),
                                initialTab = mapsInitialTab,
                                onSelectMap = viewModel::selectMap,
                                onPreviewMap = viewModel::previewMapLive,
                                onRerollDistrict = viewModel::rerollDistrict,
                                onToggleAutoRandomize = viewModel::setAutoRandomizeDistrict,
                                onLaunchStoryChapter = { chapter ->
                                    viewModel.requestStartStoryChapter(chapterNumber = chapter, playRaidIntro = true)
                                },
                                onDeployNow = { viewModel.requestStartGame(playRaidIntro = true) },
                                onClose = viewModel::closeModal,
                            )
                        }

                        ActiveModal.ARMORY -> {
                            HangarOverlayHost(
                                hudStateFlow = viewModel.hudState,
                                profile = profile,
                                previewedSkin = route.selectedSkin,
                                atomCores = monetization.atomCores,
                                cloudOwnedSkins = monetization.ownedSkins,
                                onPreviewShip = viewModel::previewShipLive,
                                onUnlockShip = viewModel::unlockShip,
                                onEquipShip = viewModel::equipShip,
                                onDeployShip = viewModel::requestDeployShip,
                                onPurchaseUpgrade = viewModel::purchaseHangarUpgrade,
                                onPreviewSkin = viewModel::previewSkinLive,
                                onEquipSkin = viewModel::equipSkin,
                                onOpenShop = viewModel::openShop,
                                onOpenDailyOps = viewModel::openDailyOps,
                                onClose = viewModel::closeModal,
                            )
                        }

                        ActiveModal.CODEX -> {
                            CodexOverlay(
                                onClose = viewModel::closeModal,
                                onReplayTraining = viewModel::replayTraining,
                            )
                        }

                        ActiveModal.LEADERBOARD -> {
                            LeaderboardOverlay(
                                scores = topScores,
                                selectedDifficulty = leaderboardDifficulty,
                                onSelectDifficulty = viewModel::selectLeaderboardDifficulty,
                                profile = profile,
                                onClose = viewModel::closeModal,
                            )
                        }

                        ActiveModal.SETTINGS -> {
                            SettingsOverlay(
                                sfxEnabled = profile.sfxEnabled,
                                sfxVolume = profile.sfxVolume,
                                hapticsEnabled = profile.hapticsEnabled,
                                reducedFlashAndShake = profile.reducedFlashAndShake,
                                reducedMotionEnabled = isReducedMotion,
                                systemReducedMotion = systemReducedMotion,
                                graphicsSafeMode = graphicsSafeMode,
                                storageSynced = storageSynced && storageBootstrapError == null,
                                onToggleSfx = viewModel::toggleSfx,
                                onSfxVolumeChange = viewModel::previewSfxVolume,
                                onSfxVolumeChangeFinished = viewModel::setSfxVolume,
                                onToggleHaptics = viewModel::toggleHaptics,
                                onToggleReducedFlashAndShake = viewModel::toggleReducedFlashAndShake,
                                onToggleReducedMotion = viewModel::toggleReducedMotion,
                                onToggleGraphicsSafeMode = viewModel::toggleGraphicsSafeMode,
                                onCopyDiagnostics = copyDiagnostics,
                                onReplayTraining = viewModel::replayTraining,
                                onClose = viewModel::closeModal,
                            )
                        }
                    }
                }

                GamePhase.RAID_INTRO -> {
                    RaidIntroHost(
                        hudStateFlow = viewModel.hudState,
                        onSkip = viewModel::skipRaidIntro,
                    )
                }

                GamePhase.PLAYING, GamePhase.PAUSED -> {
                    CombatHudHost(
                        hudStateFlow = viewModel.hudState,
                        projectedOverlayStateFlow = viewModel.projectedOverlayState,
                        sfxEnabled = profile.sfxEnabled,
                        isPaused = route.phase == GamePhase.PAUSED,
                        onPause = viewModel::togglePause,
                        onToggleSfx = viewModel::toggleSfx,
                        onToggleFastForward = viewModel::toggleFastForward,
                        onFireSuperweapon = viewModel::fireSuperweapon,
                        onSelectWarhead = viewModel::selectWarhead,
                        pauseButtonFocusRequester = combatPauseFocusRequester,
                        onSkipOnboarding = viewModel::skipOnboarding,
                        onToggleOrbitalAutoSweep = viewModel::toggleOrbitalLaserAutoSweep,
                        onJoystickAim = viewModel::setJoystickAim,
                        onFireAtCurrentAim = viewModel::fireAtCurrentAim,
                        onReloadWeapon = viewModel::reloadWeapon,
                        joystickControlEnabled = profile.joystickControlEnabled,
                        reducedFlashAndShake = profile.reducedFlashAndShake,
                    )
                    if (route.phase == GamePhase.PAUSED) {
                        if (activeModal == ActiveModal.CODEX) {
                            CodexOverlay(
                                onClose = viewModel::closeModal,
                                onReplayTraining = viewModel::replayTraining,
                            )
                        } else {
                            PauseOverlayHost(
                                hudStateFlow = viewModel.hudState,
                                sfxEnabled = profile.sfxEnabled,
                                sfxVolume = profile.sfxVolume,
                                hapticsEnabled = profile.hapticsEnabled,
                                reducedFlashAndShake = profile.reducedFlashAndShake,
                                reducedMotionEnabled = isReducedMotion,
                                systemReducedMotion = systemReducedMotion,
                                joystickControlEnabled = profile.joystickControlEnabled,
                                fastForwardEnabled = profile.fastForwardEnabled,
                                pendingAction = pauseConfirmAction,
                                onPendingActionChange = { pauseConfirmAction = it },
                                onToggleSfx = viewModel::toggleSfx,
                                onSfxVolumeChange = viewModel::previewSfxVolume,
                                onSfxVolumeChangeFinished = viewModel::setSfxVolume,
                                onToggleHaptics = viewModel::toggleHaptics,
                                onToggleReducedFlashAndShake = viewModel::toggleReducedFlashAndShake,
                                onToggleReducedMotion = viewModel::toggleReducedMotion,
                                onToggleJoystickControl = viewModel::toggleJoystickControl,
                                onToggleFastForward = viewModel::toggleFastForward,
                                onOpenCodex = viewModel::openCodex,
                                onResume = viewModel::togglePause,
                                onRestart = viewModel::restartCurrentRun,
                                onReturnMenu = viewModel::returnToMenu,
                                onReplayTraining = viewModel::replayTraining,
                                onOpenSettings = viewModel::openSettings,
                            )
                        }
                        if (activeModal == ActiveModal.SETTINGS) {
                            SettingsOverlay(
                                sfxEnabled = profile.sfxEnabled,
                                sfxVolume = profile.sfxVolume,
                                hapticsEnabled = profile.hapticsEnabled,
                                reducedFlashAndShake = profile.reducedFlashAndShake,
                                reducedMotionEnabled = isReducedMotion,
                                systemReducedMotion = systemReducedMotion,
                                graphicsSafeMode = graphicsSafeMode,
                                storageSynced = storageSynced && storageBootstrapError == null,
                                onToggleSfx = viewModel::toggleSfx,
                                onSfxVolumeChange = viewModel::previewSfxVolume,
                                onSfxVolumeChangeFinished = viewModel::setSfxVolume,
                                onToggleHaptics = viewModel::toggleHaptics,
                                onToggleReducedFlashAndShake = viewModel::toggleReducedFlashAndShake,
                                onToggleReducedMotion = viewModel::toggleReducedMotion,
                                onToggleGraphicsSafeMode = viewModel::toggleGraphicsSafeMode,
                                onCopyDiagnostics = copyDiagnostics,
                                onReplayTraining = viewModel::replayTraining,
                                onClose = viewModel::closeModal,
                            )
                        }
                    }
                }

                GamePhase.UPGRADE_DRAFT -> {
                    UpgradeDraftHost(
                        hudStateFlow = viewModel.hudState,
                        onPickUpgrade = viewModel::pickUpgrade,
                        onReroll = viewModel::rerollUpgradeDraft,
                        onSkip = viewModel::skipUpgradeDraft,
                        onPause = viewModel::togglePause,
                        removeAdsOwned = monetization.removeAdsOwned,
                        bonusDraftRerolls = monetization.bonusDraftRerolls,
                        isMonetizationBusy = monetization.isBusy,
                        rewardStatusMessage = monetization.statusMessage,
                        isRewardError = monetization.isErrorMessage,
                        onConsumeBonusDraftReroll = viewModel::consumeStarterKitDraftReroll,
                        rewardFeedback = monetization.draftRewardFeedback,
                        onDismissRewardFeedback = viewModel::dismissDraftRewardFeedback,
                        onRewardedReroll = { viewModel.requestRewardedDraftReroll(activity) },
                    )
                }

                GamePhase.CHAPTER_VICTORY -> {
                    StoryChapterVictoryHost(
                        hudStateFlow = viewModel.hudState,
                        onNextChapter = { nextChapter ->
                            viewModel.startStoryChapter(chapterNumber = nextChapter, playRaidIntro = true)
                        },
                        onContinueEndless = viewModel::continueEndlessFromVictory,
                        onReplayChapter = viewModel::restartCurrentRun,
                        onReturnMenu = viewModel::returnToMenu,
                    )
                }

                GamePhase.GAME_OVER -> {
                    GameOverHost(
                        hudStateFlow = viewModel.hudState,
                        profile = profile,
                        cloudOwnedSkins = monetization.ownedSkins,
                        onEquipSkin = viewModel::equipSkin,
                        onRestart = viewModel::restartCurrentRun,
                        onOpenArmory = viewModel::openArmoryFromGameOver,
                        onOpenDailyOps = viewModel::openDailyOpsFromGameOver,
                        onOpenShop = viewModel::openShop,
                        onReturnMenu = viewModel::returnToMenu,
                        removeAdsOwned = monetization.removeAdsOwned,
                        debriefDoubledRunId = debriefDoubledRunId,
                        rewardFeedback = monetization.debriefRewardFeedback,
                        onDismissRewardFeedback = viewModel::dismissDebriefRewardFeedback,
                        onRetryReward = { viewModel.retryDebriefReward(activity) },
                        onSecondWindRevive = { viewModel.requestSecondWindRevive(activity) },
                        onDoubleDebriefCores = { viewModel.requestDoubleDebriefCores(activity) },
                    )
                }
            }

            if (graphicsErrorVisible || storageBootstrapError != null) {
                Column(
                    modifier =
                        Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (storageBootstrapError != null) {
                        StorageRecoveryBanner(
                            onRetry = viewModel::retryBootstrap,
                            onDismiss = viewModel::dismissStorageBootstrapError,
                        )
                    }
                    if (graphicsErrorVisible) {
                        GraphicsRecoveryBanner(
                            onRetry = {
                                viewModel.setGraphicsSafeMode(false)
                                viewModel.clearGraphicsError()
                                glView = null
                                glMountGeneration += 1
                            },
                            onEnableSafeMode = {
                                viewModel.setGraphicsSafeMode(true)
                                glView = null
                            },
                            onCopyDiagnostics = copyDiagnostics,
                            onDismiss = viewModel::dismissGraphicsError,
                        )
                    }
                }
            }

            val checkpointToOverwrite = savedCheckpoint
            val queuedLaunch = pendingRunLaunch
            if (queuedLaunch != null && checkpointToOverwrite != null) {
                OverwriteCheckpointDialog(
                    checkpoint = checkpointToOverwrite,
                    pendingLaunch = queuedLaunch,
                    onConfirm = viewModel::confirmPendingRunLaunch,
                    onDismiss = viewModel::dismissPendingRunLaunch,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StorageRecoveryBanner(
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .statusLiveRegion(LiveRegionMode.Assertive)
                .testTag("storage_recovery_banner"),
        shape = RoundedCornerShape(12.dp),
        color = CarbonElevated,
        border = BorderStroke(1.dp, OrdnanceAmber),
        tonalElevation = 6.dp,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.storage_recovery_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = HudTextPrimary,
                )
                Text(
                    text = stringResource(R.string.storage_recovery_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = HudTextSecondary,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Button(
                    onClick = onRetry,
                    modifier = Modifier.testTag("storage_recovery_retry_button"),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = OrdnanceAmber,
                            contentColor = ObsidianBackdrop,
                        ),
                ) {
                    Text(
                        text = stringResource(R.string.recovery_retry),
                        fontWeight = FontWeight.Bold,
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("storage_recovery_dismiss_button"),
                ) {
                    Text(
                        text = stringResource(R.string.recovery_dismiss),
                        color = HudTextSecondary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GraphicsRecoveryBanner(
    onRetry: () -> Unit,
    onEnableSafeMode: () -> Unit = {},
    onCopyDiagnostics: () -> Unit = {},
    onDismiss: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .statusLiveRegion(LiveRegionMode.Assertive)
                .testTag("graphics_recovery_banner"),
        shape = RoundedCornerShape(12.dp),
        color = CarbonElevated,
        border = BorderStroke(1.dp, SignalCrimson),
        tonalElevation = 6.dp,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.graphics_recovery_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = HudTextPrimary,
                )
                Text(
                    text = stringResource(R.string.graphics_recovery_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = HudTextSecondary,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Button(
                    onClick = onRetry,
                    modifier = Modifier.testTag("graphics_recovery_retry_button"),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = OrdnanceAmber,
                            contentColor = ObsidianBackdrop,
                        ),
                ) {
                    Text(
                        text = stringResource(R.string.recovery_retry),
                        fontWeight = FontWeight.Bold,
                    )
                }
                OutlinedButton(
                    onClick = onEnableSafeMode,
                    modifier = Modifier.testTag("graphics_recovery_safe_mode_button"),
                    border = BorderStroke(1.dp, AegisCyan),
                ) {
                    Text(
                        text = stringResource(R.string.recovery_safe_mode),
                        color = AegisCyan,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                OutlinedButton(
                    onClick = onCopyDiagnostics,
                    modifier = Modifier.testTag("graphics_recovery_diagnostics_button"),
                    border = BorderStroke(1.dp, CarbonBorder),
                ) {
                    Text(
                        text = stringResource(R.string.recovery_copy_diagnostics),
                        color = HudTextPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("graphics_recovery_dismiss_button"),
                ) {
                    Text(
                        text = stringResource(R.string.recovery_dismiss),
                        color = HudTextSecondary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
internal fun NukeFlashOverlay(
    nukeFlashAlphaFlow: StateFlow<Float>,
    reducedFlashAndShake: Boolean = false,
) {
    val isReducedMotion = LocalReducedMotion.current
    if (isReducedMotion || reducedFlashAndShake) return
    val nukeFlashAlpha by nukeFlashAlphaFlow.collectAsStateWithLifecycle()
    if (nukeFlashAlpha > 0.01f) {
        val cappedAlpha = (nukeFlashAlpha * 0.45f).coerceIn(0f, 0.45f)
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .testTag("nuke_flash_overlay")
                    .background(
                        Brush.radialGradient(
                            0.0f to Color(1f, 0.94f, 0.78f, cappedAlpha),
                            0.38f to Color(1f, 0.94f, 0.78f, cappedAlpha * 0.35f),
                            0.72f to Color.Transparent,
                        ),
                    ),
        )
    }
}

@Composable
private fun BattlefieldAssistiveLayerHost(
    hudStateFlow: StateFlow<GameHudState>,
    onFocusChanged: (Boolean) -> Unit,
    onMoveReticle: (dx: Float, dz: Float) -> Unit,
    onCycleTarget: (direction: Int, wrap: Boolean) -> Boolean,
    onFireAtReticle: () -> Unit,
    onRedirectOrbitalBeam: () -> Boolean,
    onSelectWarhead: (WarheadMode) -> Unit,
    onFireSuperweapon: (SuperweaponType) -> Unit,
    onReloadWeapon: () -> Unit = {},
    onPause: () -> Unit,
) {
    val hud by hudStateFlow.collectAsStateWithLifecycle()
    BattlefieldAssistiveLayer(
        hud = hud,
        onFocusChanged = onFocusChanged,
        onMoveReticle = onMoveReticle,
        onCycleTarget = onCycleTarget,
        onFireAtReticle = onFireAtReticle,
        onRedirectOrbitalBeam = onRedirectOrbitalBeam,
        onSelectWarhead = onSelectWarhead,
        onFireSuperweapon = onFireSuperweapon,
        onPause = onPause,
        onReloadWeapon = onReloadWeapon,
    )
}

@Composable
private fun CombatHudHost(
    hudStateFlow: StateFlow<GameHudState>,
    projectedOverlayStateFlow: StateFlow<ProjectedOverlayState>,
    sfxEnabled: Boolean,
    isPaused: Boolean,
    onPause: () -> Unit,
    onToggleSfx: () -> Unit,
    onToggleFastForward: () -> Unit = {},
    onFireSuperweapon: (SuperweaponType) -> Unit,
    onSelectWarhead: (WarheadMode) -> Unit,
    pauseButtonFocusRequester: FocusRequester? = null,
    onSkipOnboarding: () -> Unit = {},
    onToggleOrbitalAutoSweep: () -> Unit,
    onJoystickAim: (normX: Float, normY: Float, firing: Boolean) -> Unit = { _, _, _ -> },
    onFireAtCurrentAim: () -> Unit = {},
    onReloadWeapon: () -> Unit = {},
    joystickControlEnabled: Boolean = false,
    reducedFlashAndShake: Boolean = false,
) {
    val hud by hudStateFlow.collectAsStateWithLifecycle()
    CombatHud(
        hud = hud,
        sfxEnabled = sfxEnabled,
        onPause = onPause,
        onToggleSfx = onToggleSfx,
        onToggleFastForward = onToggleFastForward,
        onFireSuperweapon = onFireSuperweapon,
        onSelectWarhead = onSelectWarhead,
        pauseButtonFocusRequester = pauseButtonFocusRequester,
        onSkipOnboarding = onSkipOnboarding,
        onToggleOrbitalAutoSweep = onToggleOrbitalAutoSweep,
        onJoystickAim = onJoystickAim,
        onFireAtCurrentAim = onFireAtCurrentAim,
        onReloadWeapon = onReloadWeapon,
        joystickControlEnabled = joystickControlEnabled,
        reducedFlashAndShake = reducedFlashAndShake,
        isPaused = isPaused,
        projectedOverlayStateFlow = projectedOverlayStateFlow,
    )
}

@Composable
private fun UpgradeDraftHost(
    hudStateFlow: StateFlow<GameHudState>,
    onPickUpgrade: (UpgradeDefinition) -> Unit,
    onReroll: () -> Unit,
    onSkip: () -> Unit,
    onPause: () -> Unit,
    removeAdsOwned: Boolean = false,
    bonusDraftRerolls: Int = 0,
    isMonetizationBusy: Boolean = false,
    rewardStatusMessage: String? = null,
    isRewardError: Boolean = false,
    onConsumeBonusDraftReroll: (() -> Unit)? = null,
    rewardFeedback: MonetizationFeedback? = null,
    onDismissRewardFeedback: (() -> Unit)? = null,
    onRewardedReroll: (() -> Unit)? = null,
) {
    val hud by hudStateFlow.collectAsStateWithLifecycle()
    UpgradeDraftOverlay(
        hud = hud,
        onPickUpgrade = onPickUpgrade,
        onReroll = onReroll,
        onSkip = onSkip,
        onPause = onPause,
        removeAdsOwned = removeAdsOwned,
        bonusDraftRerolls = bonusDraftRerolls,
        isMonetizationBusy = isMonetizationBusy,
        rewardStatusMessage = rewardStatusMessage,
        isRewardError = isRewardError,
        onConsumeBonusDraftReroll = onConsumeBonusDraftReroll,
        rewardFeedback = rewardFeedback,
        onDismissRewardFeedback = onDismissRewardFeedback,
        onRewardedReroll = onRewardedReroll,
    )
}

@Composable
private fun GameOverHost(
    hudStateFlow: StateFlow<GameHudState>,
    profile: CareerProfile,
    cloudOwnedSkins: Set<String> = emptySet(),
    onEquipSkin: (SiloSkin) -> Unit,
    onRestart: () -> Unit,
    onOpenArmory: (SiloSkin?) -> Unit,
    onOpenDailyOps: () -> Unit = {},
    onOpenShop: () -> Unit = {},
    onReturnMenu: () -> Unit,
    removeAdsOwned: Boolean = false,
    debriefDoubledRunId: String? = null,
    rewardFeedback: MonetizationFeedback? = null,
    onDismissRewardFeedback: (() -> Unit)? = null,
    onRetryReward: (() -> Unit)? = null,
    onSecondWindRevive: (() -> Unit)? = null,
    onDoubleDebriefCores: (() -> Unit)? = null,
) {
    val hud by hudStateFlow.collectAsStateWithLifecycle()
    GameOverOverlay(
        hud = hud,
        profile = profile,
        cloudOwnedSkins = cloudOwnedSkins,
        onEquipSkin = onEquipSkin,
        onRestart = onRestart,
        onOpenArmory = onOpenArmory,
        onOpenDailyOps = onOpenDailyOps,
        onOpenShop = onOpenShop,
        onReturnMenu = onReturnMenu,
        removeAdsOwned = removeAdsOwned,
        debriefCoresDoubled = debriefDoubledRunId == hud.runId && hud.runId.isNotEmpty(),
        rewardFeedback = rewardFeedback,
        onDismissRewardFeedback = onDismissRewardFeedback,
        onRetryReward = onRetryReward,
        onSecondWindRevive = onSecondWindRevive,
        onDoubleDebriefCores = onDoubleDebriefCores,
    )
}

@Composable
private fun StoryChapterVictoryHost(
    hudStateFlow: StateFlow<GameHudState>,
    onNextChapter: (Int) -> Unit,
    onContinueEndless: () -> Unit,
    onReplayChapter: () -> Unit,
    onReturnMenu: () -> Unit,
) {
    val hud by hudStateFlow.collectAsStateWithLifecycle()
    StoryChapterVictoryOverlay(
        hud = hud,
        onNextChapter = onNextChapter,
        onContinueEndless = onContinueEndless,
        onReplayChapter = onReplayChapter,
        onReturnMenu = onReturnMenu,
    )
}

@Composable
private fun MapsOverlayHost(
    hudStateFlow: StateFlow<GameHudState>,
    selectedMap: BattleMap,
    highestStoryChapterUnlocked: Int,
    completedStoryChapters: Set<Int>,
    initialTab: Int? = null,
    onSelectMap: (BattleMap) -> Unit,
    onPreviewMap: ((BattleMap) -> Unit)? = null,
    onRerollDistrict: () -> Unit,
    onToggleAutoRandomize: (Boolean) -> Unit,
    onLaunchStoryChapter: (Int) -> Unit,
    onDeployNow: () -> Unit,
    onClose: () -> Unit,
) {
    val hud by hudStateFlow.collectAsStateWithLifecycle()
    MapsOverlay(
        selectedMap = selectedMap,
        activeSeed = hud.activeSeed,
        autoRandomize = hud.autoRandomizeDistrict,
        highestStoryChapterUnlocked = highestStoryChapterUnlocked,
        completedStoryChapters = completedStoryChapters,
        initialTab = initialTab,
        onSelectMap = onSelectMap,
        onPreviewMap = onPreviewMap,
        onRerollDistrict = onRerollDistrict,
        onToggleAutoRandomize = onToggleAutoRandomize,
        onLaunchStoryChapter = onLaunchStoryChapter,
        onDeployNow = onDeployNow,
        onClose = onClose,
    )
}

@Composable
private fun HangarOverlayHost(
    hudStateFlow: StateFlow<GameHudState>,
    profile: CareerProfile,
    previewedSkin: SiloSkin,
    atomCores: Int = 0,
    cloudOwnedSkins: Set<String> = emptySet(),
    onPreviewShip: (DefenseShip) -> Unit,
    onUnlockShip: (DefenseShip) -> Unit,
    onEquipShip: (DefenseShip) -> Unit,
    onDeployShip: (DefenseShip) -> Unit,
    onPurchaseUpgrade: (HangarUpgrade) -> Unit,
    onPreviewSkin: (SiloSkin) -> Unit,
    onEquipSkin: (SiloSkin) -> Unit,
    onOpenShop: (() -> Unit)? = null,
    onOpenDailyOps: (() -> Unit)? = null,
    onClose: () -> Unit,
) {
    val hud by hudStateFlow.collectAsStateWithLifecycle()
    HangarOverlay(
        profile = profile,
        previewedShip = hud.selectedShip,
        previewedSkin = previewedSkin,
        atomCores = atomCores,
        cloudOwnedSkins = cloudOwnedSkins,
        onPreviewShip = onPreviewShip,
        onUnlockShip = onUnlockShip,
        onEquipShip = onEquipShip,
        onDeployShip = onDeployShip,
        onPurchaseUpgrade = onPurchaseUpgrade,
        onPreviewSkin = onPreviewSkin,
        onEquipSkin = onEquipSkin,
        onOpenShop = onOpenShop,
        onOpenDailyOps = onOpenDailyOps,
        onClose = onClose,
    )
}

@Composable
private fun RaidIntroHost(
    hudStateFlow: StateFlow<GameHudState>,
    onSkip: () -> Unit,
) {
    val hud by hudStateFlow.collectAsStateWithLifecycle()
    RaidIntroOverlay(
        hud = hud,
        onSkip = onSkip,
    )
}

@Composable
private fun PauseOverlayHost(
    hudStateFlow: StateFlow<GameHudState>,
    sfxEnabled: Boolean,
    sfxVolume: Float,
    hapticsEnabled: Boolean,
    reducedFlashAndShake: Boolean,
    reducedMotionEnabled: Boolean,
    systemReducedMotion: Boolean,
    joystickControlEnabled: Boolean,
    fastForwardEnabled: Boolean = false,
    pendingAction: PauseConfirmAction?,
    onPendingActionChange: (PauseConfirmAction?) -> Unit,
    onToggleSfx: () -> Unit,
    onSfxVolumeChange: (Float) -> Unit,
    onSfxVolumeChangeFinished: (Float) -> Unit,
    onToggleHaptics: () -> Unit,
    onToggleReducedFlashAndShake: () -> Unit,
    onToggleReducedMotion: () -> Unit,
    onToggleJoystickControl: () -> Unit,
    onToggleFastForward: () -> Unit = {},
    onOpenCodex: () -> Unit = {},
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onReturnMenu: () -> Unit,
    onReplayTraining: () -> Unit,
    onOpenSettings: () -> Unit = {},
) {
    val hud by hudStateFlow.collectAsStateWithLifecycle()
    PauseOverlay(
        sfxEnabled = sfxEnabled,
        sfxVolume = sfxVolume,
        hapticsEnabled = hapticsEnabled,
        reducedFlashAndShake = reducedFlashAndShake,
        reducedMotionEnabled = reducedMotionEnabled,
        systemReducedMotion = systemReducedMotion,
        joystickControlEnabled = joystickControlEnabled,
        fastForwardEnabled = fastForwardEnabled,
        wave = hud.wave,
        score = hud.score,
        kills = hud.kills,
        selectedMap = hud.selectedMap,
        selectedShip = hud.selectedShip,
        storyChapterNumber = hud.storyChapterNumber,
        isDailyOperation = hud.activeDailyOperation != null,
        overclockStacks =
            hud.activeUpgrades.entries
                .filter { (id, _) -> OverclockCatalog.all.any { it.id == id } }
                .sumOf { it.value },
        activeUpgrades = hud.activeUpgrades,
        pendingAction = pendingAction,
        onPendingActionChange = onPendingActionChange,
        onToggleSfx = onToggleSfx,
        onSfxVolumeChange = onSfxVolumeChange,
        onSfxVolumeChangeFinished = onSfxVolumeChangeFinished,
        onToggleHaptics = onToggleHaptics,
        onToggleReducedFlashAndShake = onToggleReducedFlashAndShake,
        onToggleReducedMotion = onToggleReducedMotion,
        onToggleJoystickControl = onToggleJoystickControl,
        onToggleFastForward = onToggleFastForward,
        onOpenCodex = onOpenCodex,
        onResume = onResume,
        onRestart = onRestart,
        onReturnMenu = onReturnMenu,
        onReplayTraining = onReplayTraining,
        onOpenSettings = onOpenSettings,
    )
}

/**
 * Maps each [GamePhase] to its requested activity orientation.
 *
 * Non-combat phases ([GamePhase.TITLE], [GamePhase.PAUSED], [GamePhase.UPGRADE_DRAFT],
 * [GamePhase.CHAPTER_VICTORY], [GamePhase.GAME_OVER]) honor the user's orientation preference via
 * [ActivityInfo.SCREEN_ORIENTATION_FULL_USER] in compliance with WCAG 2.2 SC 1.3.4 (Orientation).
 *
 * Active combat phases ([GamePhase.RAID_INTRO], [GamePhase.PLAYING]) use
 * [ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE] under the WCAG 2.2 SC 1.3.4 essential
 * orientation exception for the 3D horizontal battlefield camera and dual-zone touch aim controls,
 * without displaying a blocking reorientation prompt (avoiding Failure F100).
 */
internal fun orientationForPhase(phase: GamePhase): Int =
    when (phase) {
        GamePhase.TITLE,
        GamePhase.PAUSED,
        GamePhase.UPGRADE_DRAFT,
        GamePhase.CHAPTER_VICTORY,
        GamePhase.GAME_OVER,
        -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER

        GamePhase.RAID_INTRO,
        GamePhase.PLAYING,
        -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

internal tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

@Composable
internal fun SyncPhaseOrientation(phase: GamePhase) {
    val context = LocalContext.current
    LaunchedEffect(phase) {
        val activity = context.findActivity() ?: return@LaunchedEffect
        val targetOrientation = orientationForPhase(phase)
        if (activity.requestedOrientation != targetOrientation) {
            activity.requestedOrientation = targetOrientation
        }
    }
}
