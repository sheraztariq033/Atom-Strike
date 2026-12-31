package com.example.game

import com.example.data.EnemyArchetype
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Carnegie Mellon University (CMU Graphics Lab) motion-capture locomotion profiles
 * for humanoid troopers, heavy hydraulic mechs, and quadruped/arachnid walkers.
 */
enum class MocapRigProfile(
    val strideLength: Float,
    val strideFrequency: Float,
    val pelvisBounceAmp: Float,
    val pelvisSwayAmp: Float,
    val spineCounterYawDeg: Float,
    val armSwingAmpDeg: Float,
    val footLiftHeight: Float,
    val thighLength: Float,
    val shinLength: Float,
    val hipLateralOffset: Float,
    val hydraulicStompFactor: Float,
    val followThroughStiffness: Float,
    val followThroughDamping: Float,
    val hasClothCape: Boolean,
) {
    CMU_HUMANOID_WALK(
        strideLength = 1.45f,
        strideFrequency = 1.85f,
        pelvisBounceAmp = 0.085f,
        pelvisSwayAmp = 0.065f,
        spineCounterYawDeg = 11.5f,
        armSwingAmpDeg = 28.0f,
        footLiftHeight = 0.24f,
        thighLength = 0.62f,
        shinLength = 0.58f,
        hipLateralOffset = 0.26f,
        hydraulicStompFactor = 0.0f,
        followThroughStiffness = 38.0f,
        followThroughDamping = 6.8f,
        hasClothCape = true,
    ),
    CMU_HUMANOID_RUN(
        strideLength = 2.05f,
        strideFrequency = 2.65f,
        pelvisBounceAmp = 0.135f,
        pelvisSwayAmp = 0.085f,
        spineCounterYawDeg = 16.5f,
        armSwingAmpDeg = 46.0f,
        footLiftHeight = 0.40f,
        thighLength = 0.62f,
        shinLength = 0.58f,
        hipLateralOffset = 0.26f,
        hydraulicStompFactor = 0.0f,
        followThroughStiffness = 44.0f,
        followThroughDamping = 6.2f,
        hasClothCape = true,
    ),
    CMU_MECH_HYDRAULIC(
        strideLength = 2.35f,
        strideFrequency = 1.15f,
        pelvisBounceAmp = 0.16f,
        pelvisSwayAmp = 0.11f,
        spineCounterYawDeg = 7.5f,
        armSwingAmpDeg = 14.0f,
        footLiftHeight = 0.36f,
        thighLength = 1.15f,
        shinLength = 1.10f,
        hipLateralOffset = 0.72f,
        hydraulicStompFactor = 0.85f,
        followThroughStiffness = 24.0f,
        followThroughDamping = 5.4f,
        hasClothCape = false,
    ),
    CMU_QUADRUPED_ARACHNID(
        strideLength = 1.60f,
        strideFrequency = 2.40f,
        pelvisBounceAmp = 0.065f,
        pelvisSwayAmp = 0.055f,
        spineCounterYawDeg = 6.0f,
        armSwingAmpDeg = 22.0f,
        footLiftHeight = 0.28f,
        thighLength = 0.85f,
        shinLength = 0.90f,
        hipLateralOffset = 0.65f,
        hydraulicStompFactor = 0.25f,
        followThroughStiffness = 34.0f,
        followThroughDamping = 7.2f,
        hasClothCape = false,
    ),
    AERIAL_HOVER(
        strideLength = 0.0f,
        strideFrequency = 1.2f,
        pelvisBounceAmp = 0.20f,
        pelvisSwayAmp = 0.08f,
        spineCounterYawDeg = 4.0f,
        armSwingAmpDeg = 0.0f,
        footLiftHeight = 0.0f,
        thighLength = 0.5f,
        shinLength = 0.5f,
        hipLateralOffset = 0.4f,
        hydraulicStompFactor = 0.0f,
        followThroughStiffness = 28.0f,
        followThroughDamping = 5.2f,
        hasClothCape = false,
    ),
    ;

    companion object {
        fun forArchetype(archetype: EnemyArchetype): MocapRigProfile =
            when {
                archetype.isAerial -> AERIAL_HOVER

                archetype == EnemyArchetype.CYBORG_BERSERKER ||
                    archetype == EnemyArchetype.MUTANT_STALKER_HOUND -> CMU_HUMANOID_RUN

                archetype == EnemyArchetype.CYBORG_TROOPER ||
                    archetype == EnemyArchetype.CYBORG_SHIELD_GUARD -> CMU_HUMANOID_WALK

                archetype == EnemyArchetype.ARACHNID ||
                    archetype == EnemyArchetype.MECHA_CENTAUR -> CMU_QUADRUPED_ARACHNID

                else -> CMU_MECH_HYDRAULIC
            }
    }
}

/**
 * Analytical 2-bone leg IK solution in the sagittal plane.
 */
data class LegIkSolution(
    val hipPitchDeg: Float,
    val kneeFlexDeg: Float,
    val anklePitchDeg: Float,
    val reachClamped: Boolean,
)

/**
 * Strict stance-phase foot planting & ground-pinning state for a single foot.
 * When [isPlanted] is true, [pinnedX]/[pinnedY]/[pinnedZ] stay locked to terrain with zero sliding.
 */
class FootPlantState(
    var isPlanted: Boolean = true,
    var pinnedX: Float = 0f,
    var pinnedY: Float = 0f,
    var pinnedZ: Float = 0f,
    var swingStartX: Float = 0f,
    var swingStartY: Float = 0f,
    var swingStartZ: Float = 0f,
    var currentX: Float = 0f,
    var currentY: Float = 0f,
    var currentZ: Float = 0f,
    var stanceWeight: Float = 1f,
    var liftHeight: Float = 0f,
    var hipPitchDeg: Float = 0f,
    var kneeFlexDeg: Float = 0f,
    var anklePitchDeg: Float = 0f,
    var initialized: Boolean = false,
    var justPlantedThisStep: Boolean = false,
)

/**
 * Secondary inertia follow-through spring-damper state for upper torso, head,
 * weapon barrel recoil, and antennae/cables.
 */
class FollowThroughState(
    var torsoLagPitchDeg: Float = 0f,
    var torsoLagPitchVel: Float = 0f,
    var torsoLagRollDeg: Float = 0f,
    var torsoLagRollVel: Float = 0f,
    var headLagYawDeg: Float = 0f,
    var headLagYawVel: Float = 0f,
    var weaponRecoilLag: Float = 0f,
    var weaponRecoilVel: Float = 0f,
    var antennaLagX: Float = 0f,
    var antennaLagVelX: Float = 0f,
    var antennaLagZ: Float = 0f,
    var antennaLagVelZ: Float = 0f,
    var prevVx: Float = 0f,
    var prevVz: Float = 0f,
    var prevYaw: Float = 0f,
    var initialized: Boolean = false,
)

/**
 * Verlet/spring-chain cloth node for capes, tactical cloaks, banners, and harness straps.
 */
class ClothNode(
    var x: Float,
    var y: Float,
    var z: Float,
    var prevX: Float = x,
    var prevY: Float = y,
    var prevZ: Float = z,
    val pinned: Boolean = false,
)

/**
 * Verlet cloth ribbon/chain solver state with fixed segment rest lengths and ground collision.
 */
class ClothChainState(
    val segmentLength: Float,
    val nodes: Array<ClothNode>,
    val width: Float = 0.72f,
    val colorR: Float = 0.72f,
    val colorG: Float = 0.16f,
    val colorB: Float = 0.18f,
    val damping: Float = 0.96f,
    val windResponsiveness: Float = 1.15f,
) {
    companion object {
        fun createChain(
            anchorX: Float,
            anchorY: Float,
            anchorZ: Float,
            nodeCount: Int = 5,
            segmentLength: Float = 0.42f,
            width: Float = 0.72f,
            colorR: Float = 0.72f,
            colorG: Float = 0.16f,
            colorB: Float = 0.18f,
        ): ClothChainState {
            val count = nodeCount.coerceAtLeast(2)
            val nodes =
                Array(count) { i ->
                    ClothNode(
                        x = anchorX,
                        y = anchorY - i * segmentLength,
                        z = anchorZ - i * segmentLength * 0.25f,
                        pinned = (i == 0),
                    )
                }
            return ClothChainState(
                segmentLength = segmentLength,
                nodes = nodes,
                width = width,
                colorR = colorR,
                colorG = colorG,
                colorB = colorB,
            )
        }
    }
}

/**
 * Complete motion-capture rig pose & simulation state attached to an articulated character or mech.
 */
class MocapRigState(
    val profile: MocapRigProfile,
    var gaitCycle: Float = 0f,
    var pelvisBounceY: Float = 0f,
    var pelvisSwayX: Float = 0f,
    var spineCounterYawDeg: Float = 0f,
    var spineLeanPitchDeg: Float = 0f,
    var leftArmSwingDeg: Float = 0f,
    var rightArmSwingDeg: Float = 0f,
    var hydraulicCompressionY: Float = 0f,
    val leftFoot: FootPlantState = FootPlantState(),
    val rightFoot: FootPlantState = FootPlantState(),
    val followThrough: FollowThroughState = FollowThroughState(),
    var clothCape: ClothChainState? = null,
)

/**
 * Carnegie Mellon motion-capture style locomotion, strict stance-phase foot-planting IK,
 * secondary follow-through spring-damper, and Verlet cloth solver.
 */
object MocapRigEngine {
    private const val TWO_PI = (2.0 * PI).toFloat()
    private const val RAD_TO_DEG = (180.0 / PI).toFloat()
    private const val CLOTH_GRAVITY = -18.5f
    private const val CLOTH_CONSTRAINT_ITERATIONS = 4

    /**
     * Analytically solves 2-bone leg IK in the sagittal plane from hip origin to foot target,
     * returning hip pitch, knee flexion, and ankle counter-pitch in degrees.
     */
    fun solveTwoBoneLegIk(
        hipToFootForward: Float,
        hipToFootDown: Float,
        thighLength: Float,
        shinLength: Float,
    ): LegIkSolution {
        val l1 = thighLength.coerceAtLeast(0.05f)
        val l2 = shinLength.coerceAtLeast(0.05f)
        val rawDist = sqrt(hipToFootForward * hipToFootForward + hipToFootDown * hipToFootDown)
        val minReach = kotlin.math.abs(l1 - l2) + 0.02f
        val maxReach = (l1 + l2) - 0.01f
        val clampedDist = rawDist.coerceIn(minReach, maxReach)
        val reachClamped = rawDist > maxReach || rawDist < minReach

        // Law of cosines for internal knee angle
        val cosKnee = ((l1 * l1 + l2 * l2 - clampedDist * clampedDist) / (2f * l1 * l2)).coerceIn(-1f, 1f)
        val kneeInternalRad = acos(cosKnee)
        val kneeFlexDeg = ((PI.toFloat() - kneeInternalRad) * RAD_TO_DEG).coerceIn(0f, 145f)

        // Law of cosines for hip offset from direct hip->foot vector
        val cosHipOffset = ((l1 * l1 + clampedDist * clampedDist - l2 * l2) / (2f * l1 * clampedDist)).coerceIn(-1f, 1f)
        val hipOffsetRad = acos(cosHipOffset)
        val targetAngleRad = atan2(hipToFootForward, hipToFootDown.coerceAtLeast(0.01f))
        val hipPitchDeg = (targetAngleRad + hipOffsetRad) * RAD_TO_DEG
        val anklePitchDeg = -(hipPitchDeg - kneeFlexDeg * 0.65f).coerceIn(-35f, 35f)

        return LegIkSolution(
            hipPitchDeg = hipPitchDeg,
            kneeFlexDeg = kneeFlexDeg,
            anklePitchDeg = anklePitchDeg,
            reachClamped = reachClamped,
        )
    }

    /**
     * Advances a [MocapRigState] by [dt] seconds with CMU mocap harmonic curves,
     * strict stance-phase ground-pinning foot planting, secondary follow-through inertia,
     * and optional Verlet cloth cape simulation.
     *
     * @return true if a heavy heel-strike footfall occurred this frame (for spawning contact sparks/dust).
     */
    fun stepMocapRig(
        rig: MocapRigState,
        worldX: Float,
        worldY: Float,
        worldZ: Float,
        yawRad: Float,
        vx: Float,
        vz: Float,
        dt: Float,
        wind: Vec3 = Vec3(0f, 0f, 0f),
        terrainHeight: (Float, Float) -> Float = { x, z -> TerrainHeightfield.getHeight(x, z) },
    ): Boolean {
        if (dt <= 0f) return false
        val p = rig.profile
        val horizSpeed = sqrt(vx * vx + vz * vz)
        val moveFactor = (horizSpeed / 4.2f).coerceIn(0f, 1.45f)

        // Advance gait cycle proportionally to locomotion speed (keeps foot cadence synced to stride)
        val cycleRate =
            if (p.strideLength > 0.05f && horizSpeed > 0.08f) {
                (horizSpeed / (p.strideLength * 1.45f)).coerceIn(0.45f, 3.6f)
            } else {
                p.strideFrequency * 0.35f
            }
        rig.gaitCycle = (rig.gaitCycle + dt * cycleRate * TWO_PI) % TWO_PI

        val phase = rig.gaitCycle
        val speedBlend = moveFactor.coerceIn(0f, 1f)

        // CMU mocap harmonic locomotion curves:
        // - Pelvis vertical bounce is 2x gait frequency (peaks at mid-stance of each leg)
        // - Pelvis mediolateral sway is 1x gait frequency (shifts weight over stance leg)
        // - Spine counter-rotates against pelvis yaw to conserve upper-body angular momentum
        val rawBounce = sin(phase * 2f - PI.toFloat() * 0.35f) * p.pelvisBounceAmp * speedBlend
        val hydraulicDip =
            if (p.hydraulicStompFactor > 0f) {
                val stompPulse = max(0f, -cos(phase * 2f))
                -stompPulse * stompPulse * p.pelvisBounceAmp * p.hydraulicStompFactor * speedBlend
            } else {
                0f
            }
        rig.hydraulicCompressionY = hydraulicDip
        rig.pelvisBounceY = rawBounce + hydraulicDip
        rig.pelvisSwayX = sin(phase) * p.pelvisSwayAmp * speedBlend
        rig.spineCounterYawDeg = -sin(phase) * p.spineCounterYawDeg * speedBlend
        rig.spineLeanPitchDeg = (moveFactor * 6.5f).coerceIn(0f, 12f)
        rig.leftArmSwingDeg = sin(phase) * p.armSwingAmpDeg * speedBlend
        rig.rightArmSwingDeg = -sin(phase) * p.armSwingAmpDeg * speedBlend

        // Strict Foot Planting (Stance-Phase IK / Ground-Pinning)
        val fwdX = sin(yawRad)
        val fwdZ = cos(yawRad)
        val rightX = cos(yawRad)
        val rightZ = -sin(yawRad)

        var heavyFootfall = false
        if (p != MocapRigProfile.AERIAL_HOVER) {
            val leftStruck =
                stepFootPlanting(
                    foot = rig.leftFoot,
                    sideSign = -1f,
                    footPhase = phase,
                    worldX = worldX,
                    worldY = worldY,
                    worldZ = worldZ,
                    fwdX = fwdX,
                    fwdZ = fwdZ,
                    rightX = rightX,
                    rightZ = rightZ,
                    speedBlend = speedBlend,
                    profile = p,
                    terrainHeight = terrainHeight,
                )
            val rightStruck =
                stepFootPlanting(
                    foot = rig.rightFoot,
                    sideSign = 1f,
                    footPhase = (phase + PI.toFloat()) % TWO_PI,
                    worldX = worldX,
                    worldY = worldY,
                    worldZ = worldZ,
                    fwdX = fwdX,
                    fwdZ = fwdZ,
                    rightX = rightX,
                    rightZ = rightZ,
                    speedBlend = speedBlend,
                    profile = p,
                    terrainHeight = terrainHeight,
                )
            heavyFootfall = (leftStruck || rightStruck) && p.hydraulicStompFactor >= 0.25f && speedBlend > 0.25f
        }

        // Secondary Follow-Through (spring-damper inertia lag)
        stepFollowThrough(
            ft = rig.followThrough,
            vx = vx,
            vz = vz,
            yawRad = yawRad,
            dt = dt,
            stiffness = p.followThroughStiffness,
            damping = p.followThroughDamping,
        )

        // Verlet cloth simulation for tactical cloak / cape if present
        val cape = rig.clothCape
        if (cape != null) {
            val anchorX = worldX - fwdX * 0.45f
            val anchorY = worldY + 1.65f + rig.pelvisBounceY
            val anchorZ = worldZ - fwdZ * 0.45f
            stepClothChain(
                cloth = cape,
                anchorX = anchorX,
                anchorY = anchorY,
                anchorZ = anchorZ,
                wind = Vec3(wind.x - vx * 0.65f, wind.y, wind.z - vz * 0.65f),
                dt = dt,
                terrainHeight = terrainHeight,
            )
        }

        return heavyFootfall
    }

    private fun stepFootPlanting(
        foot: FootPlantState,
        sideSign: Float,
        footPhase: Float,
        worldX: Float,
        worldY: Float,
        worldZ: Float,
        fwdX: Float,
        fwdZ: Float,
        rightX: Float,
        rightZ: Float,
        speedBlend: Float,
        profile: MocapRigProfile,
        terrainHeight: (Float, Float) -> Float,
    ): Boolean {
        foot.justPlantedThisStep = false
        val hipX = worldX + rightX * (profile.hipLateralOffset * sideSign)
        val hipZ = worldZ + rightZ * (profile.hipLateralOffset * sideSign)
        val hipY = worldY + (profile.thighLength + profile.shinLength) * 0.88f

        if (!foot.initialized) {
            val gy = terrainHeight(hipX, hipZ)
            foot.pinnedX = hipX
            foot.pinnedY = gy
            foot.pinnedZ = hipZ
            foot.currentX = hipX
            foot.currentY = gy
            foot.currentZ = hipZ
            foot.isPlanted = true
            foot.stanceWeight = 1f
            foot.liftHeight = 0f
            foot.initialized = true
        }

        // Phase in [0, PI) = Stance phase (strict ground pin, zero horizontal slide)
        // Phase in [PI, 2*PI) = Swing phase (smooth parabolic lift & forward reach)
        val inStancePhase = footPhase < PI.toFloat() || speedBlend < 0.06f
        val strideHalf = profile.strideLength * 0.5f * speedBlend
        val targetStepX = hipX + fwdX * strideHalf
        val targetStepZ = hipZ + fwdZ * strideHalf
        val targetStepY = terrainHeight(targetStepX, targetStepZ)

        // Check if planted foot fell too far behind hip (safety re-step on knockback/teleport)
        val dxFromHip = foot.pinnedX - hipX
        val dzFromHip = foot.pinnedZ - hipZ
        val distFromHip = sqrt(dxFromHip * dxFromHip + dzFromHip * dzFromHip)
        val maxPlantRadius = (profile.strideLength * 1.15f).coerceAtLeast(1.2f)

        if (inStancePhase && distFromHip <= maxPlantRadius) {
            if (!foot.isPlanted) {
                // Heel-strike: lock foot strictly onto terrain at current landing point
                foot.pinnedX = targetStepX
                foot.pinnedZ = targetStepZ
                foot.pinnedY = targetStepY
                foot.isPlanted = true
                foot.justPlantedThisStep = true
            }
            // Strictly pinned: ZERO horizontal sliding during stance phase
            foot.currentX = foot.pinnedX
            foot.currentY = foot.pinnedY
            foot.currentZ = foot.pinnedZ
            foot.stanceWeight = 1f
            foot.liftHeight = 0f
        } else {
            if (foot.isPlanted) {
                foot.swingStartX = foot.pinnedX
                foot.swingStartY = foot.pinnedY
                foot.swingStartZ = foot.pinnedZ
                foot.isPlanted = false
            }
            val swingT =
                if (footPhase >= PI.toFloat()) {
                    ((footPhase - PI.toFloat()) / PI.toFloat()).coerceIn(0f, 1f)
                } else {
                    0.5f
                }
            val smoothT = swingT * swingT * (3f - 2f * swingT)
            val lift = sin(swingT * PI.toFloat()) * profile.footLiftHeight * speedBlend.coerceAtLeast(0.35f)
            val sx = foot.swingStartX + (targetStepX - foot.swingStartX) * smoothT
            val sz = foot.swingStartZ + (targetStepZ - foot.swingStartZ) * smoothT
            val groundAtSwing = terrainHeight(sx, sz)
            val sy = (foot.swingStartY + (targetStepY - foot.swingStartY) * smoothT).coerceAtLeast(groundAtSwing) + lift

            foot.currentX = sx
            foot.currentY = sy
            foot.currentZ = sz
            foot.stanceWeight = 0f
            foot.liftHeight = lift
            if (distFromHip > maxPlantRadius) {
                foot.pinnedX = targetStepX
                foot.pinnedY = targetStepY
                foot.pinnedZ = targetStepZ
            }
        }

        // Solve 2-bone analytical leg IK from hip to planted/swinging foot
        val relX = foot.currentX - hipX
        val relZ = foot.currentZ - hipZ
        val forwardProj = relX * fwdX + relZ * fwdZ
        val downProj = (hipY - foot.currentY).coerceAtLeast(0.05f)
        val ik = solveTwoBoneLegIk(forwardProj, downProj, profile.thighLength, profile.shinLength)
        foot.hipPitchDeg = ik.hipPitchDeg
        foot.kneeFlexDeg = ik.kneeFlexDeg
        foot.anklePitchDeg = ik.anklePitchDeg

        return foot.justPlantedThisStep
    }

    /**
     * Advances secondary follow-through spring-damper inertia (upper torso lag, head stabilization,
     * weapon recoil recovery, and cable/antenna whip).
     */
    fun stepFollowThrough(
        ft: FollowThroughState,
        vx: Float,
        vz: Float,
        yawRad: Float,
        dt: Float,
        stiffness: Float = 32f,
        damping: Float = 6f,
    ) {
        if (dt <= 0f) return
        val safeDt = dt.coerceAtMost(0.05f)
        if (!ft.initialized) {
            ft.prevVx = vx
            ft.prevVz = vz
            ft.prevYaw = yawRad
            ft.initialized = true
            return
        }

        // Linear acceleration drives torso pitch/roll inertia lag & antenna whip
        val ax = ((vx - ft.prevVx) / safeDt).coerceIn(-35f, 35f)
        val az = ((vz - ft.prevVz) / safeDt).coerceIn(-35f, 35f)
        val fwdX = sin(yawRad)
        val fwdZ = cos(yawRad)
        val rightX = cos(yawRad)
        val rightZ = -sin(yawRad)

        val fwdAccel = ax * fwdX + az * fwdZ
        val latAccel = ax * rightX + az * rightZ
        var dYaw = yawRad - ft.prevYaw
        while (dYaw > PI.toFloat()) dYaw -= TWO_PI
        while (dYaw < -PI.toFloat()) dYaw += TWO_PI
        val yawRateDeg = ((dYaw / safeDt) * RAD_TO_DEG).coerceIn(-360f, 360f)

        ft.prevVx = vx
        ft.prevVz = vz
        ft.prevYaw = yawRad

        // Target lag opposes sudden acceleration (follow-through inertia)
        val targetPitch = (-fwdAccel * 0.55f).coerceIn(-18f, 18f)
        val targetRoll = (-latAccel * 0.45f).coerceIn(-16f, 16f)
        val targetHeadYaw = (-yawRateDeg * 0.08f).coerceIn(-22f, 22f)

        // Critically-damped spring integration
        val pitchAccel = (targetPitch - ft.torsoLagPitchDeg) * stiffness - ft.torsoLagPitchVel * damping
        ft.torsoLagPitchVel += pitchAccel * safeDt
        ft.torsoLagPitchDeg = (ft.torsoLagPitchDeg + ft.torsoLagPitchVel * safeDt).coerceIn(-28f, 28f)

        val rollAccel = (targetRoll - ft.torsoLagRollDeg) * stiffness - ft.torsoLagRollVel * damping
        ft.torsoLagRollVel += rollAccel * safeDt
        ft.torsoLagRollDeg = (ft.torsoLagRollDeg + ft.torsoLagRollVel * safeDt).coerceIn(-24f, 24f)

        val headAccel = (targetHeadYaw - ft.headLagYawDeg) * (stiffness * 1.1f) - ft.headLagYawVel * (damping * 1.15f)
        ft.headLagYawVel += headAccel * safeDt
        ft.headLagYawDeg = (ft.headLagYawDeg + ft.headLagYawVel * safeDt).coerceIn(-30f, 30f)

        val recoilAccel = -ft.weaponRecoilLag * (stiffness * 1.5f) - ft.weaponRecoilVel * (damping * 1.25f)
        ft.weaponRecoilVel += recoilAccel * safeDt
        ft.weaponRecoilLag = (ft.weaponRecoilLag + ft.weaponRecoilVel * safeDt).coerceIn(-1.5f, 1.5f)

        val antAccelX = (-ax * 0.03f - ft.antennaLagX) * (stiffness * 0.7f) - ft.antennaLagVelX * (damping * 0.65f)
        ft.antennaLagVelX += antAccelX * safeDt
        ft.antennaLagX = (ft.antennaLagX + ft.antennaLagVelX * safeDt).coerceIn(-0.85f, 0.85f)

        val antAccelZ = (-az * 0.03f - ft.antennaLagZ) * (stiffness * 0.7f) - ft.antennaLagVelZ * (damping * 0.65f)
        ft.antennaLagVelZ += antAccelZ * safeDt
        ft.antennaLagZ = (ft.antennaLagZ + ft.antennaLagVelZ * safeDt).coerceIn(-0.85f, 0.85f)
    }

    /**
     * Injects an impact recoil impulse into [FollowThroughState] so hits produce authentic
     * upper-torso stagger, weapon kick, and antenna/cable whip follow-through.
     */
    fun applyImpactRecoil(
        ft: FollowThroughState,
        impulsePitchVel: Float,
        impulseRollVel: Float = 0f,
        weaponKick: Float = 0.65f,
    ) {
        ft.torsoLagPitchVel = (ft.torsoLagPitchVel + impulsePitchVel).coerceIn(-180f, 180f)
        ft.torsoLagRollVel = (ft.torsoLagRollVel + impulseRollVel).coerceIn(-140f, 140f)
        ft.weaponRecoilVel = (ft.weaponRecoilVel + weaponKick * 8f).coerceIn(-25f, 25f)
        ft.antennaLagVelZ = (ft.antennaLagVelZ - impulsePitchVel * 0.025f).coerceIn(-12f, 12f)
    }

    /**
     * Advances a Verlet/spring-chain cloth solver ([ClothChainState]) under gravity,
     * air damping, and weather crosswind, enforcing exact segment length constraints
     * and ground-plane collision clamping.
     */
    fun stepClothChain(
        cloth: ClothChainState,
        anchorX: Float,
        anchorY: Float,
        anchorZ: Float,
        wind: Vec3,
        dt: Float,
        terrainHeight: (Float, Float) -> Float = { x, z -> TerrainHeightfield.getHeight(x, z) },
    ) {
        if (dt <= 0f || cloth.nodes.isEmpty()) return
        val safeDt = dt.coerceAtMost(0.04f)
        val dtSq = safeDt * safeDt
        val nodes = cloth.nodes

        // Pin root node to attachment anchor
        nodes[0].x = anchorX
        nodes[0].y = anchorY
        nodes[0].z = anchorZ
        nodes[0].prevX = anchorX
        nodes[0].prevY = anchorY
        nodes[0].prevZ = anchorZ

        val damp = exp(-(1f - cloth.damping) * safeDt * 60f).coerceIn(0.80f, 0.995f)
        val windX = wind.x * cloth.windResponsiveness
        val windY = wind.y * cloth.windResponsiveness
        val windZ = wind.z * cloth.windResponsiveness

        // 1. Verlet position integration
        for (i in 1 until nodes.size) {
            val n = nodes[i]
            val vx = (n.x - n.prevX) * damp
            val vy = (n.y - n.prevY) * damp
            val vz = (n.z - n.prevZ) * damp
            n.prevX = n.x
            n.prevY = n.y
            n.prevZ = n.z
            // Subtle aerodynamic flutter proportional to node depth along cloth
            val flutter = sin((n.x + n.z) * 3.2f + i * 1.4f) * 0.45f
            n.x += vx + (windX + flutter) * dtSq
            n.y += vy + (CLOTH_GRAVITY + windY) * dtSq
            n.z += vz + (windZ + flutter * 0.6f) * dtSq
        }

        // 2. Iterative distance constraint relaxation + terrain floor clamp
        val restLen = cloth.segmentLength.coerceAtLeast(0.05f)
        for (iter in 0 until CLOTH_CONSTRAINT_ITERATIONS) {
            nodes[0].x = anchorX
            nodes[0].y = anchorY
            nodes[0].z = anchorZ
            for (i in 0 until nodes.size - 1) {
                val a = nodes[i]
                val b = nodes[i + 1]
                val dx = b.x - a.x
                val dy = b.y - a.y
                val dz = b.z - a.z
                val dist = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.0001f)
                val diff = (dist - restLen) / dist
                if (a.pinned || i == 0) {
                    b.x -= dx * diff
                    b.y -= dy * diff
                    b.z -= dz * diff
                } else {
                    val half = diff * 0.5f
                    a.x += dx * half
                    a.y += dy * half
                    a.z += dz * half
                    b.x -= dx * half
                    b.y -= dy * half
                    b.z -= dz * half
                }
            }
            for (i in 1 until nodes.size) {
                val n = nodes[i]
                val minY = terrainHeight(n.x, n.z) + 0.08f
                if (n.y < minY) {
                    n.y = minY
                }
            }
        }
    }
}
