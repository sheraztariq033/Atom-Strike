package com.example.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.ProceduralSoundEngine
import com.example.audio.SoundEffect
import com.example.data.AtomStrikeDatabase
import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.DailyBountyCatalog
import com.example.data.DifficultyMode
import com.example.data.GameRepository
import com.example.data.HighScoreRecord
import com.example.data.SiloSkin
import com.example.data.SuperweaponType
import com.example.data.UpgradeDefinition
import com.example.data.WarheadMode
import com.example.data.currentUtcEpochDay
import com.example.game.GameHudState
import com.example.game.GamePhase
import com.example.game.GameSimulation
import com.example.game.SimulationListener
import com.example.monetization.MonetizationGateway
import com.example.monetization.MonetizationUiState
import com.example.monetization.PlayMonetizationGateway
import com.example.monetization.RewardedAdPlacement
import com.example.monetization.RewardedAdResult
import com.example.monetization.ShopProduct
import com.example.monetization.ShopProductType
import com.example.monetization.VerifiedPurchase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class ActiveModal {
    NONE,
    MAPS,
    ARMORY,
    SHOP,
    CODEX,
    LEADERBOARD
}

class GameViewModel(
    application: Application,
    private val monetizationGateway: MonetizationGateway,
    private val databaseOverride: AtomStrikeDatabase? = null
) : AndroidViewModel(application), SimulationListener {

    constructor(application: Application) : this(
        application = application,
        monetizationGateway = PlayMonetizationGateway(application),
        databaseOverride = null
    )

    val soundEngine = ProceduralSoundEngine(application)
    val simulation = GameSimulation(soundEngine)

    private val database: AtomStrikeDatabase by lazy {
        databaseOverride ?: AtomStrikeDatabase.getInstance(application)
    }
    private val repository: GameRepository by lazy {
        GameRepository(
            highScoreDao = database.highScoreDao(),
            careerProfileDao = database.careerProfileDao(),
            purchaseLedgerDao = database.purchaseLedgerDao()
        )
    }

    private val _hudState = MutableStateFlow(GameHudState())
    val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _activeModal = MutableStateFlow(ActiveModal.NONE)
    val activeModal: StateFlow<ActiveModal> = _activeModal.asStateFlow()

    private val _careerProfile = MutableStateFlow(CareerProfile())
    val careerProfile: StateFlow<CareerProfile> = _careerProfile.asStateFlow()

    private val _topScores = MutableStateFlow<List<HighScoreRecord>>(emptyList())
    val topScores: StateFlow<List<HighScoreRecord>> = _topScores.asStateFlow()

    private val _systemReducedMotion = MutableStateFlow(isSystemReducedMotionEnabled(application))
    val systemReducedMotion: StateFlow<Boolean> = _systemReducedMotion.asStateFlow()

    private val _reducedMotionEnabled = MutableStateFlow(_systemReducedMotion.value)
    val reducedMotionEnabled: StateFlow<Boolean> = _reducedMotionEnabled.asStateFlow()

    val monetizationState: StateFlow<MonetizationUiState> = monetizationGateway.state

    private val _runCoresEarned = MutableStateFlow(0)
    val runCoresEarned: StateFlow<Int> = _runCoresEarned.asStateFlow()

    private val _doubleCoresClaimed = MutableStateFlow(false)
    val doubleCoresClaimed: StateFlow<Boolean> = _doubleCoresClaimed.asStateFlow()

    private val _graphicsErrorVisible = MutableStateFlow(false)
    val graphicsErrorVisible: StateFlow<Boolean> = _graphicsErrorVisible.asStateFlow()

    init {
        simulation.listener = this
        simulation.setReducedMotion(_reducedMotionEnabled.value)
        // Defer Room DB bootstrap onto IO after Frame 0 commits so startup never stalls SurfaceSyncGroup
        viewModelScope.launch(Dispatchers.IO) {
            delay(140L)
            val initial = repository.ensureProfileInitialized()
            _careerProfile.value = initial
            syncProfileToEngine(initial)
            launch {
                repository.careerProfile.collect { profile ->
                    _careerProfile.value = profile
                    syncProfileToEngine(profile)
                }
            }
            launch {
                repository.topScores.collect { scores ->
                    _topScores.value = scores
                }
            }
            launch {
                monetizationGateway.grantedPurchases.collect { purchase ->
                    applyVerifiedPurchase(purchase)
                }
            }
            launch {
                monetizationGateway.state.collect { state ->
                    soundEngine.externalMute = state.isExternalOverlayActive
                }
            }
            // Initialize AdMob and Play Billing off the startup frame after Room bootstrap
            monetizationGateway.initialize()
        }
    }

    private fun syncProfileToEngine(profile: CareerProfile) {
        val skin = SiloSkin.entries.firstOrNull { it.name == profile.selectedSkinName } ?: SiloSkin.DESERT_VANGUARD
        val diff = DifficultyMode.entries.firstOrNull { it.name == profile.selectedDifficultyName } ?: DifficultyMode.STANDARD
        val map = BattleMap.entries.firstOrNull { it.name == profile.selectedMapName } ?: BattleMap.NEO_TOKYO
        soundEngine.sfxEnabled = profile.sfxEnabled
        soundEngine.hapticsEnabled = profile.hapticsEnabled
        simulation.setSkin(skin)
        simulation.setDifficulty(diff)
        simulation.setMap(map)
        syncMotionPolicy(profile)
    }

    private fun syncMotionPolicy(profile: CareerProfile = _careerProfile.value) {
        val effective = resolveReducedMotion(_systemReducedMotion.value, profile.reducedMotionEnabled)
        _reducedMotionEnabled.value = effective
        simulation.setReducedMotion(effective)
    }

    fun refreshSystemMotionScale(context: Context = getApplication()) {
        val systemEnabled = isSystemReducedMotionEnabled(context)
        _systemReducedMotion.value = systemEnabled
        syncMotionPolicy()
    }

    override fun onHudSnapshot(state: GameHudState) {
        _hudState.value = state
    }

    override fun onRunEnded(
        score: Int,
        wave: Int,
        kills: Int,
        bossesDefeated: Int,
        difficulty: DifficultyMode,
        skin: SiloSkin,
        map: BattleMap
    ) {
        viewModelScope.launch {
            val result = repository.recordCompletedRun(
                score = score,
                waveReached = wave,
                kills = kills,
                bossesDefeated = bossesDefeated,
                difficulty = difficulty,
                skin = skin,
                map = map
            )
            _runCoresEarned.value = result.coresEarned
            simulation.markRunSaveResult(result.isNewHighScore, result.newlyUnlockedSkins)
        }
    }

    fun startGame() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.7f, 0.02f)
        _activeModal.value = ActiveModal.NONE
        _runCoresEarned.value = 0
        _doubleCoresClaimed.value = false
        simulation.startNewRun()
    }

    fun openMaps() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.65f, 0.03f)
        _activeModal.value = ActiveModal.MAPS
    }

    fun openArmory() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.65f, 0.03f)
        if (simulation.phase == GamePhase.GAME_OVER) {
            simulation.returnToTitle()
        }
        _activeModal.value = ActiveModal.ARMORY
    }

    fun openShop() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.65f, 0.03f)
        monetizationGateway.clearStatusMessage()
        if (simulation.phase == GamePhase.GAME_OVER) {
            simulation.returnToTitle()
        }
        _activeModal.value = ActiveModal.SHOP
    }

    fun purchaseProduct(activity: Activity?, product: ShopProduct) {
        soundEngine.play(SoundEffect.UI_CLICK, 0.65f, 0.03f)
        monetizationGateway.launchPurchase(activity, product)
    }

    fun restorePurchases() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.6f, 0.03f)
        monetizationGateway.reconcilePurchases()
    }

    fun onResumeReconcilePurchases() {
        monetizationGateway.reconcilePurchases()
    }

    fun requestSecondWind(activity: Activity?) {
        if (!hudState.value.canUseSecondWind) return
        if (_careerProfile.value.removeAdsOwned) {
            simulation.reviveSecondWind()
            return
        }
        viewModelScope.launch {
            val result = monetizationGateway.showRewardedAd(activity, RewardedAdPlacement.SECOND_WIND)
            if (result is RewardedAdResult.RewardEarned) {
                simulation.reviveSecondWind()
            }
        }
    }

    fun requestDoubleCores(activity: Activity?) {
        val bonus = _runCoresEarned.value
        if (_doubleCoresClaimed.value || bonus <= 0) return
        if (_careerProfile.value.removeAdsOwned) {
            _doubleCoresClaimed.value = true
            viewModelScope.launch(Dispatchers.IO) {
                val updated = repository.addAtomCores(bonus)
                _careerProfile.value = updated
            }
            soundEngine.play(SoundEffect.UPGRADE_CHIME, 0.75f, 0.03f)
            return
        }
        viewModelScope.launch {
            val result = monetizationGateway.showRewardedAd(activity, RewardedAdPlacement.DOUBLE_CORES)
            if (result is RewardedAdResult.RewardEarned) {
                _doubleCoresClaimed.value = true
                viewModelScope.launch(Dispatchers.IO) {
                    val updated = repository.addAtomCores(bonus)
                    _careerProfile.value = updated
                }
                soundEngine.play(SoundEffect.UPGRADE_CHIME, 0.75f, 0.03f)
            }
        }
    }

    fun requestRewardedDraftReroll(activity: Activity?) {
        if (!hudState.value.canUseRewardedDraftReroll) return
        if (_careerProfile.value.removeAdsOwned) {
            simulation.rewardedRerollUpgradeDraft()
            return
        }
        viewModelScope.launch {
            val result = monetizationGateway.showRewardedAd(activity, RewardedAdPlacement.DRAFT_REROLL)
            if (result is RewardedAdResult.RewardEarned) {
                simulation.rewardedRerollUpgradeDraft()
            }
        }
    }

    private suspend fun applyVerifiedPurchase(purchase: VerifiedPurchase) {
        val product = ShopProduct.fromProductId(purchase.productId) ?: return
        val granted = repository.recordPurchaseGrant(
            purchaseToken = purchase.purchaseToken,
            productId = purchase.productId,
            orderId = purchase.orderId,
            coresDelta = product.coresAmount,
            unlockRemoveAds = product.type == ShopProductType.REMOVE_ADS,
            markStarterBundleClaimed = product.type == ShopProductType.STARTER_BUNDLE,
            unlockSkins = product.unlockedSkins,
            bonusRerollsDelta = product.bonusRerolls,
            state = if (purchase.isRestored) "RESTORED" else "GRANTED"
        )
        if (granted) {
            soundEngine.play(SoundEffect.UPGRADE_CHIME, 0.8f, 0.03f)
        }
    }

    fun openCodex() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.65f, 0.03f)
        _activeModal.value = ActiveModal.CODEX
    }

    fun openLeaderboard() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.65f, 0.03f)
        _activeModal.value = ActiveModal.LEADERBOARD
    }

    fun selectMap(map: BattleMap) {
        simulation.selectMap(map)
        viewModelScope.launch {
            repository.selectMap(map)
        }
    }

    fun closeModal() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.55f, 0.03f)
        _activeModal.value = ActiveModal.NONE
        // Restore persisted skin in case user previewed a locked skin
        val profile = careerProfile.value
        val savedSkin = SiloSkin.entries.firstOrNull { it.name == profile.selectedSkinName } ?: SiloSkin.DESERT_VANGUARD
        simulation.setSkin(savedSkin)
    }

    fun previewSkinLive(skin: SiloSkin) {
        soundEngine.play(SoundEffect.UI_CLICK, 0.55f, 0.04f)
        simulation.setSkin(skin)
    }

    fun equipSkin(skin: SiloSkin) {
        soundEngine.play(SoundEffect.UPGRADE_CHIME, 0.7f, 0.03f)
        simulation.setSkin(skin)
        _careerProfile.value = _careerProfile.value.copy(selectedSkinName = skin.name)
        viewModelScope.launch {
            repository.selectSkin(skin)
        }
    }

    fun selectDifficulty(mode: DifficultyMode) {
        soundEngine.play(SoundEffect.UI_CLICK, 0.6f, 0.04f)
        simulation.setDifficulty(mode)
        viewModelScope.launch {
            repository.selectDifficulty(mode)
        }
    }

    fun toggleSfx() {
        val next = !careerProfile.value.sfxEnabled
        soundEngine.sfxEnabled = next
        if (next) soundEngine.play(SoundEffect.UI_CLICK, 0.6f, 0.02f)
        viewModelScope.launch {
            repository.setSfxEnabled(next)
        }
    }

    fun toggleHaptics() {
        val next = !careerProfile.value.hapticsEnabled
        soundEngine.hapticsEnabled = next
        viewModelScope.launch {
            repository.setHapticsEnabled(next)
        }
    }

    fun toggleReducedMotion() {
        val next = !careerProfile.value.reducedMotionEnabled
        val updated = _careerProfile.value.copy(reducedMotionEnabled = next)
        _careerProfile.value = updated
        syncMotionPolicy(updated)
        viewModelScope.launch {
            repository.setReducedMotionEnabled(next)
        }
    }

    fun claimDailyBounty() {
        val today = currentUtcEpochDay()
        val state = DailyBountyCatalog.resolveState(_careerProfile.value, today)
        if (!state.isClaimable) return
        soundEngine.play(SoundEffect.UPGRADE_CHIME, 0.7f, 0.03f)
        _careerProfile.value = _careerProfile.value.copy(
            dailyBountyEpochDay = today,
            dailyBountyProgress = state.progress,
            dailyBountyClaimed = true
        )
        viewModelScope.launch {
            repository.claimDailyBounty()
        }
    }

    fun togglePause() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.55f, 0.02f)
        simulation.togglePause()
    }

    fun pauseIfPlaying() {
        simulation.setPaused(true)
    }

    fun returnToMenu() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.6f, 0.02f)
        _activeModal.value = ActiveModal.NONE
        _runCoresEarned.value = 0
        _doubleCoresClaimed.value = false
        simulation.returnToTitle()
    }

    fun pickUpgrade(upgrade: UpgradeDefinition) {
        simulation.selectUpgrade(upgrade)
    }

    fun rerollUpgradeDraft() {
        simulation.rerollUpgradeDraft()
    }

    fun skipUpgradeDraft() {
        simulation.skipUpgradeDraft()
    }

    fun fireSuperweapon(type: SuperweaponType) {
        simulation.activateSuperweapon(type)
    }

    fun selectWarhead(mode: WarheadMode) {
        simulation.selectWarheadMode(mode)
    }

    fun onCoreShaderFailure() {
        _graphicsErrorVisible.value = true
    }

    fun clearGraphicsError() {
        _graphicsErrorVisible.value = false
    }

    fun setReticleFocusActive(active: Boolean) {
        simulation.setReticleFocusActive(active)
    }

    fun moveReticle(dx: Float, dz: Float) {
        simulation.moveReticle(dx, dz)
    }

    fun cycleReticleTarget(direction: Int, wrap: Boolean = true): Boolean {
        return simulation.cycleReticleTarget(direction, wrap)
    }

    fun fireAtReticle() {
        simulation.fireAtReticle()
    }

    fun redirectOrbitalBeamToReticle(): Boolean {
        return simulation.redirectOrbitalBeamToReticle()
    }

    fun toggleOrbitalLaserAutoSweep() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.6f, 0.04f)
        simulation.toggleOrbitalLaserAutoSweep()
    }

    override fun onCleared() {
        super.onCleared()
        simulation.listener = null
        simulation.screenProjector = null
        simulation.screenRaycaster = null
        simulation.screenRayUnprojector = null
        monetizationGateway.release()
        soundEngine.release()
    }
}
