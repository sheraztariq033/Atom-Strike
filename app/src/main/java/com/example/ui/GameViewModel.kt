package com.example.ui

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
import com.example.data.DailyContractRecord
import com.example.data.DailyOperationRecord
import com.example.data.DailyOpsGenerator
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
    CODEX,
    LEADERBOARD,
    DAILY_OPS
}

class GameViewModel(application: Application) : AndroidViewModel(application), SimulationListener {

    val soundEngine = ProceduralSoundEngine(application)
    val simulation = GameSimulation(soundEngine)

    private val database: AtomStrikeDatabase by lazy { AtomStrikeDatabase.getInstance(application) }
    private val repository: GameRepository by lazy {
        GameRepository(
            highScoreDao = database.highScoreDao(),
            careerProfileDao = database.careerProfileDao(),
            dailyOpsDao = database.dailyOpsDao()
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

    private val _todayEpochDay = MutableStateFlow(DailyOpsGenerator.currentUtcEpochDay())
    val todayEpochDay: StateFlow<Long> = _todayEpochDay.asStateFlow()

    private val _dailyContracts = MutableStateFlow<List<DailyContractRecord>>(
        DailyOpsGenerator.generateContracts(_todayEpochDay.value)
    )
    val dailyContracts: StateFlow<List<DailyContractRecord>> = _dailyContracts.asStateFlow()

    private val _dailyOperation = MutableStateFlow<DailyOperationRecord?>(
        DailyOpsGenerator.generateOperation(_todayEpochDay.value)
    )
    val dailyOperation: StateFlow<DailyOperationRecord?> = _dailyOperation.asStateFlow()

    private val _systemReducedMotion = MutableStateFlow(isSystemReducedMotionEnabled(application))
    val systemReducedMotion: StateFlow<Boolean> = _systemReducedMotion.asStateFlow()

    private val _reducedMotionEnabled = MutableStateFlow(_systemReducedMotion.value)
    val reducedMotionEnabled: StateFlow<Boolean> = _reducedMotionEnabled.asStateFlow()

    private val _graphicsErrorVisible = MutableStateFlow(false)
    val graphicsErrorVisible: StateFlow<Boolean> = _graphicsErrorVisible.asStateFlow()

    init {
        simulation.listener = this
        simulation.setReducedMotion(_reducedMotionEnabled.value)
        // Defer Room DB bootstrap onto IO after Frame 0 commits so startup never stalls SurfaceSyncGroup
        viewModelScope.launch(Dispatchers.IO) {
            delay(140L)
            val sync = repository.ensureDailyStateSynced()
            _todayEpochDay.value = sync.epochDay
            _careerProfile.value = sync.profile
            _dailyContracts.value = sync.contracts
            _dailyOperation.value = sync.operation
            syncProfileToEngine(sync.profile)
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
                repository.activeEpochDay.collect { day ->
                    _todayEpochDay.value = day
                }
            }
            launch {
                repository.dailyContracts.collect { contracts ->
                    if (contracts.isNotEmpty()) {
                        _dailyContracts.value = contracts
                    }
                }
            }
            launch {
                repository.dailyOperation.collect { op ->
                    if (op != null) {
                        _dailyOperation.value = op
                    }
                }
            }
        }
    }

    private fun syncProfileToEngine(profile: CareerProfile) {
        val skin = SiloSkin.entries.firstOrNull { it.name == profile.selectedSkinName } ?: SiloSkin.DESERT_VANGUARD
        val diff = DifficultyMode.entries.firstOrNull { it.name == profile.selectedDifficultyName } ?: DifficultyMode.STANDARD
        val map = BattleMap.entries.firstOrNull { it.name == profile.selectedMapName } ?: BattleMap.NEO_TOKYO
        soundEngine.sfxEnabled = profile.sfxEnabled
        soundEngine.hapticsEnabled = profile.hapticsEnabled
        simulation.setSkin(skin)
        if (simulation.activeDailyOperation == null) {
            simulation.setDifficulty(diff)
            simulation.setMap(map)
        }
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
        val dailyOpEpochDay = simulation.activeDailyOperation?.epochDay
        viewModelScope.launch(Dispatchers.IO) {
            val result = repository.recordCompletedRun(
                score = score,
                waveReached = wave,
                kills = kills,
                bossesDefeated = bossesDefeated,
                difficulty = difficulty,
                skin = skin,
                map = map,
                dailyOperationEpochDay = dailyOpEpochDay
            )
            simulation.markRunSaveResult(
                isNewBest = result.isNewHighScore,
                unlocked = result.newlyUnlockedSkins,
                completedContractTitles = result.newlyCompletedContracts.map { it.title },
                streakAdvancedToDay = result.streakAdvancedToDay,
                dailyOpBonusCredits = result.dailyOpBonusCredits,
                unlockedBadges = result.newlyUnlockedBadges
            )
        }
    }

    fun startGame() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.7f, 0.02f)
        _activeModal.value = ActiveModal.NONE
        val profile = _careerProfile.value
        val diff = DifficultyMode.entries.firstOrNull { it.name == profile.selectedDifficultyName } ?: DifficultyMode.STANDARD
        val map = BattleMap.entries.firstOrNull { it.name == profile.selectedMapName } ?: BattleMap.NEO_TOKYO
        simulation.setDifficulty(diff)
        simulation.setMap(map)
        simulation.startNewRun()
    }

    fun restartCurrentRun() {
        val activeOp = simulation.activeDailyOperation
        if (activeOp != null) {
            soundEngine.play(SoundEffect.UI_CLICK, 0.7f, 0.02f)
            _activeModal.value = ActiveModal.NONE
            simulation.startDailyOperation(activeOp)
        } else {
            startGame()
        }
    }

    fun openDailyOps() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.65f, 0.03f)
        _activeModal.value = ActiveModal.DAILY_OPS
        viewModelScope.launch(Dispatchers.IO) {
            repository.ensureDailyStateSynced()
        }
    }

    fun claimStreakReward() {
        viewModelScope.launch(Dispatchers.IO) {
            val claimed = repository.claimDailyStreakReward()
            if (claimed != null) {
                soundEngine.play(SoundEffect.UPGRADE_CHIME, 0.75f, 0.03f)
            }
        }
    }

    fun claimContractReward(contractId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val claimed = repository.claimContractReward(contractId)
            if (claimed != null) {
                soundEngine.play(SoundEffect.UPGRADE_CHIME, 0.75f, 0.03f)
            }
        }
    }

    fun launchDailyOperation() {
        val op = _dailyOperation.value ?: DailyOpsGenerator.generateOperation(_todayEpochDay.value)
        val config = DailyOpsGenerator.toOperationConfig(op)
        soundEngine.play(SoundEffect.UI_CLICK, 0.75f, 0.02f)
        _activeModal.value = ActiveModal.NONE
        simulation.startDailyOperation(config)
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
        simulation.pauseIfPlaying()
    }

    fun returnToMenu() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.6f, 0.02f)
        _activeModal.value = ActiveModal.NONE
        simulation.returnToTitle()
        val profile = _careerProfile.value
        val diff = DifficultyMode.entries.firstOrNull { it.name == profile.selectedDifficultyName } ?: DifficultyMode.STANDARD
        val map = BattleMap.entries.firstOrNull { it.name == profile.selectedMapName } ?: BattleMap.NEO_TOKYO
        simulation.setDifficulty(diff)
        simulation.setMap(map)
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
        soundEngine.release()
    }
}
