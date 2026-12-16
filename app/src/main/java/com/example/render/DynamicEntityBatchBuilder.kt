package com.example.render

import com.example.data.DefenseShip
import com.example.data.EnemyArchetype
import com.example.data.SiloSkin
import com.example.game.EnemyUnit
import com.example.game.FuelDepot
import com.example.game.MeteorStrike
import com.example.game.MissileProjectile
import com.example.game.ModularBaseState
import com.example.game.SupplyPod
import com.example.game.TerrainHeightfield
import com.example.game.WarheadKind
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Zero-allocation CPU-side instance collector for all dynamic PBR entities
 * (player defense base & modular attachments, enemies, fuel depots, supply pods,
 * missiles, and meteors).
 *
 * Groups sub-parts into direct native [FloatBuffer] buckets keyed by ([TextureGroup], [MeshKind]).
 * Each instance stores 25 floats:
 * - `[0..15]`: column-major 4x4 model matrix (`aInstModel`, locations 3..6)
 * - `[16..18]`: albedo RGB (`aInstAlbedo`, location 7)
 * - `[19..21]`: emissive RGB (`aInstEmissive`, location 8)
 * - `[22..24]`: material `(metallic, roughness, texMix)` (`aInstMaterial`, location 9)
 */
class DynamicEntityBatchBuilder(
    initialBucketCapacity: Int = INITIAL_BUCKET_CAPACITY,
) {
    enum class TextureGroup(
        val index: Int,
    ) {
        ARMOR(0),
        MECH(1),
    }

    enum class MeshKind(
        val index: Int,
    ) {
        BOX(0),
        ARMORED_HULL(1),
        SPHERE(2),
        CYL(3),
        CONE(4),
        BOULDER(5),
    }

    class InstanceBucket(
        val textureGroup: TextureGroup,
        val meshKind: MeshKind,
        initialCapacity: Int,
    ) {
        var capacity: Int = initialCapacity.coerceAtLeast(1)
            private set

        var instanceCount: Int = 0
            private set

        var buffer: FloatBuffer = allocateDirectFloatBuffer(capacity * INSTANCE_FLOATS)
            private set

        fun reset() {
            instanceCount = 0
            buffer.clear()
        }

        fun finish() {
            buffer.flip()
        }

        fun append(
            modelMatrix: FloatArray,
            ar: Float,
            ag: Float,
            ab: Float,
            er: Float,
            eg: Float,
            eb: Float,
            metallic: Float,
            roughness: Float,
            texMix: Float,
        ) {
            val nextCount = instanceCount + 1
            if (nextCount > capacity) {
                growCapacity(nextCount)
            }
            val buf = buffer
            buf.put(modelMatrix, 0, 16)
            buf.put(ar)
            buf.put(ag)
            buf.put(ab)
            buf.put(er)
            buf.put(eg)
            buf.put(eb)
            buf.put(metallic)
            buf.put(roughness)
            buf.put(texMix)
            instanceCount = nextCount
        }

        private fun growCapacity(minCapacity: Int) {
            var newCap = capacity.coerceAtLeast(INITIAL_BUCKET_CAPACITY)
            while (newCap < minCapacity) {
                newCap *= 2
            }
            val writtenFloats = instanceCount * INSTANCE_FLOATS
            val newBuf = allocateDirectFloatBuffer(newCap * INSTANCE_FLOATS)
            if (writtenFloats > 0) {
                val oldBuf = buffer
                oldBuf.flip()
                newBuf.put(oldBuf)
            }
            buffer = newBuf
            capacity = newCap
        }
    }

    private val buckets: Array<InstanceBucket> =
        Array(BUCKET_COUNT) { idx ->
            val texGroup = TextureGroup.entries[idx / MESH_KIND_COUNT]
            val meshKind = MeshKind.entries[idx % MESH_KIND_COUNT]
            InstanceBucket(texGroup, meshKind, initialBucketCapacity)
        }

    // Reusable scratch matrix for zero-allocation transforms
    private val modelMatrix = FloatArray(16)

    fun bucketAt(index: Int): InstanceBucket = buckets[index]

    fun bucketFor(
        textureGroup: TextureGroup,
        meshKind: MeshKind,
    ): InstanceBucket = buckets[bucketIndex(textureGroup, meshKind)]

    fun reset() {
        for (i in 0 until BUCKET_COUNT) {
            buckets[i].reset()
        }
    }

    fun finish() {
        for (i in 0 until BUCKET_COUNT) {
            buckets[i].finish()
        }
    }

    fun nonEmptyBucketCount(): Int {
        var count = 0
        for (i in 0 until BUCKET_COUNT) {
            if (buckets[i].instanceCount > 0) count++
        }
        return count
    }

    fun totalInstanceCount(): Int {
        var total = 0
        for (i in 0 until BUCKET_COUNT) {
            total += buckets[i].instanceCount
        }
        return total
    }

    /**
     * Collects all dynamic entities for the current frame in a single pass and flips
     * all bucket buffers for GPU upload.
     */
    fun collectFrame(
        selectedShip: DefenseShip,
        selectedSkin: SiloSkin,
        modularBaseState: ModularBaseState,
        siloRecoil: Float,
        leftTurretYaw: Float,
        rightTurretYaw: Float,
        worldTime: Float,
        reducedMotionEnabled: Boolean,
        enemies: List<EnemyUnit>,
        fuelDepots: List<FuelDepot>,
        supplyPods: List<SupplyPod>,
        missiles: List<MissileProjectile>,
        meteors: List<MeteorStrike>,
    ) {
        reset()

        collectNuclearSilo(
            selectedShip = selectedShip,
            skin = selectedSkin,
            modularBaseState = modularBaseState,
            recoil = siloRecoil,
            leftTurretYaw = leftTurretYaw,
            rightTurretYaw = rightTurretYaw,
            worldTime = worldTime,
            reducedMotionEnabled = reducedMotionEnabled,
        )

        val enemyCount = enemies.size
        for (i in 0 until enemyCount) {
            collectEnemy(enemies[i], worldTime)
        }

        val depotCount = fuelDepots.size
        for (i in 0 until depotCount) {
            val depot = fuelDepots[i]
            collectFuelDepot(depot.x, depot.y, depot.z, depot.pulsePhase)
        }

        val podCount = supplyPods.size
        for (i in 0 until podCount) {
            val pod = supplyPods[i]
            collectSupplyPod(pod.x, pod.y, pod.z, pod.landed, pod.pulsePhase)
        }

        val missileCount = missiles.size
        for (i in 0 until missileCount) {
            collectMissile(missiles[i])
        }

        val meteorCount = meteors.size
        for (i in 0 until meteorCount) {
            val met = meteors[i]
            collectMeteor(met.x, met.y, met.z, worldTime)
        }

        finish()
    }

    fun collectNuclearSilo(
        selectedShip: DefenseShip,
        skin: SiloSkin,
        modularBaseState: ModularBaseState,
        recoil: Float,
        leftTurretYaw: Float,
        rightTurretYaw: Float,
        worldTime: Float,
        reducedMotionEnabled: Boolean,
    ) {
        val sx = TerrainHeightfield.SILO_X
        val sz = TerrainHeightfield.SILO_Z

        when (selectedShip) {
            DefenseShip.VANGUARD_SILO -> collectVanguardSilo(sx, sz, skin, recoil, leftTurretYaw, rightTurretYaw)
            DefenseShip.VALKYRIE_GUNSHIP -> collectValkyrieGunship(sx, sz, skin, recoil, leftTurretYaw, rightTurretYaw)
            DefenseShip.AEGIS_CRUISER -> collectAegisCruiser(sx, sz, skin, recoil, leftTurretYaw, rightTurretYaw)
            DefenseShip.TITAN_DREADNOUGHT -> collectTitanDreadnought(sx, sz, skin, recoil, leftTurretYaw, rightTurretYaw)
        }
        collectModularBaseAttachments(
            sx = sx,
            sz = sz,
            skin = skin,
            mod = modularBaseState,
            leftTurretYaw = leftTurretYaw,
            rightTurretYaw = rightTurretYaw,
            worldTime = worldTime,
            reducedMotionEnabled = reducedMotionEnabled,
        )
    }

    private fun collectModularBaseAttachments(
        sx: Float,
        sz: Float,
        skin: SiloSkin,
        mod: ModularBaseState,
        leftTurretYaw: Float,
        rightTurretYaw: Float,
        worldTime: Float,
        reducedMotionEnabled: Boolean,
    ) {
        val deploy = mod.transformProgress.coerceIn(0f, 1f)
        val pulse = mod.upgradePulse.coerceIn(0f, 1f)
        val emBoost = 0.45f + pulse * 2.1f

        // 1. Reactive Armor Skirt Plates (mount radially as Hull upgrades increase)
        if (mod.armorPlateTier > 0) {
            val plateCount = 2 + mod.armorPlateTier * 2
            val radius = 2.8f + deploy * 1.15f
            for (i in 0 until plateCount) {
                val ang = (i.toFloat() / plateCount) * 6.28318f + 0.4f
                val px = sx + cos(ang) * radius
                val pz = sz + sin(ang) * radius
                val yaw = Math.toDegrees((-ang).toDouble()).toFloat()
                setTransform(px, 0.85f + deploy * 0.35f, pz, yaw, 0.55f, 1.15f + mod.armorPlateTier * 0.18f, 1.45f)
                emitArmor(
                    MeshKind.ARMORED_HULL,
                    skin.armorR * 0.9f,
                    skin.armorG * 0.9f,
                    skin.armorB * 0.95f,
                    skin.trimR * pulse * 0.8f,
                    skin.trimG * pulse * 0.8f,
                    skin.trimB * pulse * 0.8f,
                    0.88f,
                    0.28f,
                    0.92f,
                )
            }
        }

        // 2. Articulated Twin Turret Pods (elevate and track targets as Turret upgrades increase)
        if (mod.turretPodTier > 0) {
            for (sIdx in 0..1) {
                val side = SIGNS[sIdx]
                val tx = sx + side * (2.6f + deploy * 1.35f)
                val ty = 1.6f + deploy * (0.65f + mod.turretPodTier * 0.22f)
                val tz = sz - 0.6f
                val yaw = Math.toDegrees((if (side < 0f) leftTurretYaw else rightTurretYaw).toDouble()).toFloat()
                setTransform(tx, ty, tz, yaw, 0.95f, 0.85f, 1.15f)
                emitArmor(MeshKind.ARMORED_HULL, skin.armorR, skin.armorG, skin.armorB, 0f, 0f, 0f, 0.90f, 0.25f, 0.88f)
                // Twin elevated rotary barrels
                val barrels = if (mod.turretPodTier >= 2) TURRET_BARREL_OFFSETS_DUAL else TURRET_BARREL_OFFSETS_SINGLE
                for (bIdx in barrels.indices) {
                    val bOff = barrels[bIdx]
                    setTransform(tx + bOff, ty + 0.15f, tz - 0.85f, yaw, 0.18f, 0.18f, 1.45f + mod.turretPodTier * 0.22f)
                    emitArmor(
                        MeshKind.BOX,
                        0.76f,
                        0.80f,
                        0.86f,
                        skin.trimR * emBoost,
                        skin.trimG * emBoost,
                        skin.trimB * emBoost,
                        0.95f,
                        0.18f,
                        0.6f,
                    )
                }
            }
        }

        // 3. Unfolding VLS Missile Racks (unfold laterally behind bastion as Warhead/Salvo upgrades increase)
        if (mod.missilePodTier > 0) {
            for (sIdx in 0..1) {
                val side = SIGNS[sIdx]
                val mx = sx + side * (2.1f + deploy * 1.45f)
                val my = 1.4f + deploy * 0.95f
                val mz = sz + 1.5f
                setTransform(mx, my, mz, side * -18f * deploy, 1.05f, 1.25f + mod.missilePodTier * 0.22f, 1.15f)
                emitArmor(MeshKind.ARMORED_HULL, 0.24f, 0.28f, 0.34f, 0f, 0f, 0f, 0.86f, 0.32f, 0.9f)
                // Glowing warhead tips inside VLS rack
                setTransform(mx, my + 0.78f + mod.missilePodTier * 0.12f, mz, 0f, 0.65f, 0.32f, 0.65f)
                emitArmor(MeshKind.CONE, 1.0f, 0.56f, 0.14f, 1.8f * emBoost, 0.85f * emBoost, 0.18f * emBoost, 0.2f, 0.2f, 0f)
            }
        }

        // 4. Orbiting Aegis Shield Projector Pylons (rise & orbit as Shield upgrades increase)
        if (mod.shieldEmitterTier > 0) {
            val pylons = 2 + mod.shieldEmitterTier
            val orbitSpeed = if (reducedMotionEnabled) 0f else worldTime * 0.95f
            for (i in 0 until pylons) {
                val ang = orbitSpeed + (i.toFloat() / pylons) * 6.28318f
                val ex = sx + cos(ang) * (3.2f + deploy * 0.8f)
                val ez = sz + sin(ang) * (3.2f + deploy * 0.8f)
                val ey = 2.4f + deploy * 0.95f + sin(worldTime * 3.0f + i) * 0.18f
                setTransform(ex, ey, ez, 0f, 0.36f, 0.85f, 0.36f)
                emitArmor(MeshKind.CYL, 0.22f, 0.78f, 1.0f, 0.35f * emBoost, 1.7f * emBoost, 2.4f * emBoost, 0.5f, 0.2f, 0.3f)
            }
        }

        // 5. Ascending Dorsal Reactor Core Spire (rises at center-rear as Reactor/Overdrive upgrades increase)
        if (mod.reactorCoreTier > 0) {
            val coreH = 2.8f + deploy * (1.2f + mod.reactorCoreTier * 0.45f)
            setTransform(sx, coreH, sz + 1.85f, worldTime * 45f, 0.78f, 0.78f, 0.78f)
            emitArmor(
                MeshKind.SPHERE,
                skin.trimR,
                skin.trimG,
                skin.trimB,
                skin.trimR * 2.2f * emBoost,
                skin.trimG * 2.2f * emBoost,
                skin.trimB * 2.2f * emBoost,
                0.2f,
                0.15f,
                0f,
            )
        }
    }

    private fun collectVanguardSilo(
        sx: Float,
        sz: Float,
        skin: SiloSkin,
        recoil: Float,
        leftTurretYaw: Float,
        rightTurretYaw: Float,
    ) {
        // Massive octagonal reinforced armored bunker base
        setTransform(sx, 0.48f, sz, 0f, 6.2f, 0.96f, 6.2f)
        emitArmor(
            MeshKind.ARMORED_HULL,
            skin.armorR * 0.65f,
            skin.armorG * 0.65f,
            skin.armorB * 0.68f,
            0f,
            0f,
            0f,
            skin.metallic,
            0.48f,
            0.9f,
        )

        // Upper beveled octagonal silo bastion
        setTransform(sx, 1.55f, sz, 0f, 4.1f, 1.65f, 4.1f)
        emitArmor(MeshKind.ARMORED_HULL, skin.armorR, skin.armorG, skin.armorB, 0f, 0f, 0f, skin.metallic, skin.roughness, 0.95f)

        // Gleaming Nuclear ICBM Warhead visibly primed inside launch bay (drops on recoil!)
        val icbmY = 2.85f - recoil * 0.95f
        setTransform(sx, icbmY, sz, 0f, 1.25f, 1.75f, 1.25f)
        emitArmor(MeshKind.CYL, 0.72f, 0.74f, 0.78f, skin.trimR * 0.15f, skin.trimG * 0.15f, skin.trimB * 0.15f, 0.92f, 0.20f, 0.65f)
        setTransform(sx, icbmY + 1.45f, sz, 0f, 1.25f, 1.25f, 1.25f)
        emitArmor(
            MeshKind.CONE,
            skin.trimR,
            skin.trimG,
            skin.trimB,
            skin.trimR * 0.35f,
            skin.trimG * 0.35f,
            skin.trimB * 0.35f,
            0.90f,
            0.18f,
            0.45f,
        )

        // Twin armored blast bay buttresses that open slightly during salvo recoil
        val doorSpread = 1.25f + recoil * 0.32f
        setTransform(sx - doorSpread, 1.95f, sz, 0f, 1.05f, 2.35f, 2.45f)
        emitArmor(
            MeshKind.BOX,
            skin.armorR * 0.82f,
            skin.armorG * 0.82f,
            skin.armorB * 0.85f,
            0f,
            0f,
            0f,
            skin.metallic,
            skin.roughness,
            0.92f,
        )
        setTransform(sx + doorSpread, 1.95f, sz, 0f, 1.05f, 2.35f, 2.45f)
        emitArmor(
            MeshKind.BOX,
            skin.armorR * 0.82f,
            skin.armorG * 0.82f,
            skin.armorB * 0.85f,
            0f,
            0f,
            0f,
            skin.metallic,
            skin.roughness,
            0.92f,
        )

        // Glowing launch throat collar
        val throatGlow = 0.85f + recoil * 2.8f
        setTransform(sx, 2.28f, sz, 0f, 1.95f, 0.35f, 1.95f)
        emitArmor(
            MeshKind.CYL,
            0.15f,
            0.15f,
            0.18f,
            skin.trimR * throatGlow,
            skin.trimG * throatGlow,
            skin.trimB * throatGlow,
            0.8f,
            0.25f,
            0.2f,
        )

        // Left & Right CIWS Auto-Turret Pylons
        collectCiwsTurret(
            sx - 3.3f,
            sz + 0.15f,
            leftTurretYaw,
            skin.armorR,
            skin.armorG,
            skin.armorB,
            skin.shieldR,
            skin.shieldG,
            skin.shieldB,
        )
        collectCiwsTurret(
            sx + 3.3f,
            sz + 0.15f,
            rightTurretYaw,
            skin.armorR,
            skin.armorG,
            skin.armorB,
            skin.shieldR,
            skin.shieldG,
            skin.shieldB,
        )
    }

    private fun collectValkyrieGunship(
        sx: Float,
        sz: Float,
        skin: SiloSkin,
        recoil: Float,
        leftTurretYaw: Float,
        rightTurretYaw: Float,
    ) {
        // Low-profile landing pad cradle
        setTransform(sx, 0.32f, sz, 0f, 5.4f, 0.62f, 5.8f)
        emitArmor(
            MeshKind.ARMORED_HULL,
            skin.armorR * 0.52f,
            skin.armorG * 0.52f,
            skin.armorB * 0.56f,
            0f,
            0f,
            0f,
            skin.metallic,
            0.52f,
            0.9f,
        )

        // Sleek elongated gunship fuselage
        setTransform(sx, 1.38f, sz - 0.35f, 0f, 2.35f, 1.15f, 5.6f)
        emitArmor(MeshKind.BOX, skin.armorR, skin.armorG, skin.armorB, 0f, 0f, 0f, skin.metallic, skin.roughness, 0.94f)

        // Forward armored nose cockpit canopy
        setTransform(sx, 1.52f, sz - 3.45f, 0f, 1.65f, 0.88f, 1.85f)
        emitArmor(
            MeshKind.ARMORED_HULL,
            skin.armorR * 0.88f,
            skin.armorG * 0.88f,
            skin.armorB * 0.92f,
            skin.shieldR * 0.28f,
            skin.shieldG * 0.28f,
            skin.shieldB * 0.28f,
            0.92f,
            0.18f,
            0.55f,
        )

        // Swept delta wing sponsons (left & right)
        setTransform(sx - 2.65f, 1.25f, sz + 0.15f, -18f, 3.3f, 0.42f, 2.4f)
        emitArmor(
            MeshKind.BOX,
            skin.armorR * 0.86f,
            skin.armorG * 0.86f,
            skin.armorB * 0.90f,
            0f,
            0f,
            0f,
            skin.metallic,
            skin.roughness,
            0.92f,
        )
        setTransform(sx + 2.65f, 1.25f, sz + 0.15f, 18f, 3.3f, 0.42f, 2.4f)
        emitArmor(
            MeshKind.BOX,
            skin.armorR * 0.86f,
            skin.armorG * 0.86f,
            skin.armorB * 0.90f,
            0f,
            0f,
            0f,
            skin.metallic,
            skin.roughness,
            0.92f,
        )

        // Dorsal twin-salvo missile pods (recoil visibly on launch)
        val podY = 2.35f - recoil * 0.65f
        for (sIdx in 0..1) {
            val side = VALKYRIE_POD_SIDES[sIdx]
            setTransform(sx + side, podY, sz - 0.15f, 0f, 0.82f, 1.35f, 0.82f)
            emitArmor(MeshKind.CYL, 0.72f, 0.75f, 0.80f, skin.trimR * 0.22f, skin.trimG * 0.22f, skin.trimB * 0.22f, 0.92f, 0.20f, 0.65f)
            setTransform(sx + side, podY + 1.02f, sz - 0.15f, 0f, 0.82f, 0.88f, 0.82f)
            emitArmor(
                MeshKind.CONE,
                skin.trimR,
                skin.trimG,
                skin.trimB,
                skin.trimR * 0.45f,
                skin.trimG * 0.45f,
                skin.trimB * 0.45f,
                0.90f,
                0.18f,
                0.45f,
            )
        }

        // Rear twin vertical stabilizers + glowing thruster exhausts
        val thrustGlow = 1.15f + recoil * 2.4f
        for (sIdx in 0..1) {
            val side = VALKYRIE_STAB_SIDES[sIdx]
            setTransform(sx + side, 2.05f, sz + 2.15f, 0f, 0.26f, 1.45f, 1.35f)
            emitArmor(
                MeshKind.BOX,
                skin.armorR * 0.78f,
                skin.armorG * 0.78f,
                skin.armorB * 0.82f,
                0f,
                0f,
                0f,
                skin.metallic,
                skin.roughness,
                0.9f,
            )
            setTransform(sx + side * 0.78f, 1.30f, sz + 2.68f, 0f, 0.72f, 0.75f, 0.72f, pitchDeg = 90f)
            emitArmor(
                MeshKind.CYL,
                0.18f,
                0.20f,
                0.24f,
                skin.shieldR * thrustGlow,
                skin.shieldG * thrustGlow,
                skin.shieldB * thrustGlow,
                0.85f,
                0.22f,
                0.2f,
            )
        }

        // Wing-mounted CIWS turrets
        collectCiwsTurret(
            sx - 3.85f,
            sz + 0.35f,
            leftTurretYaw,
            skin.armorR,
            skin.armorG,
            skin.armorB,
            skin.shieldR,
            skin.shieldG,
            skin.shieldB,
        )
        collectCiwsTurret(
            sx + 3.85f,
            sz + 0.35f,
            rightTurretYaw,
            skin.armorR,
            skin.armorG,
            skin.armorB,
            skin.shieldR,
            skin.shieldG,
            skin.shieldB,
        )
    }

    private fun collectAegisCruiser(
        sx: Float,
        sz: Float,
        skin: SiloSkin,
        recoil: Float,
        leftTurretYaw: Float,
        rightTurretYaw: Float,
    ) {
        // Broad octagonal fortified cruiser deck
        setTransform(sx, 0.56f, sz, 0f, 7.2f, 1.12f, 6.8f)
        emitArmor(
            MeshKind.ARMORED_HULL,
            skin.armorR * 0.72f,
            skin.armorG * 0.72f,
            skin.armorB * 0.76f,
            0f,
            0f,
            0f,
            skin.metallic,
            0.42f,
            0.92f,
        )

        // Stepped armored citadel bridge
        setTransform(sx, 1.55f, sz + 0.35f, 0f, 4.6f, 1.25f, 3.9f)
        emitArmor(MeshKind.BOX, skin.armorR, skin.armorG, skin.armorB, 0f, 0f, 0f, skin.metallic, skin.roughness, 0.95f)

        // Upper command superstructure
        setTransform(sx, 2.48f, sz + 0.65f, 0f, 2.8f, 0.95f, 2.3f)
        emitArmor(
            MeshKind.ARMORED_HULL,
            skin.armorR * 0.92f,
            skin.armorG * 0.92f,
            skin.armorB * 0.96f,
            0f,
            0f,
            0f,
            skin.metallic,
            0.28f,
            0.90f,
        )

        // Four perimeter glowing shield-emitter pylons in a defensive diamond
        val emitterGlow = 1.25f + recoil * 1.8f
        for (i in 0 until 4) {
            val ox = AEGIS_PYLON_OFFSETS_X[i]
            val oz = AEGIS_PYLON_OFFSETS_Z[i]
            setTransform(sx + ox, 1.75f, sz + oz, 0f, 0.62f, 1.75f, 0.62f)
            emitArmor(MeshKind.CYL, skin.armorR * 0.75f, skin.armorG * 0.75f, skin.armorB * 0.80f, 0f, 0f, 0f, skin.metallic, 0.32f, 0.85f)
            setTransform(sx + ox, 2.92f, sz + oz, 0f, 0.68f, 0.78f, 0.68f)
            emitArmor(
                MeshKind.CONE,
                skin.shieldR,
                skin.shieldG,
                skin.shieldB,
                skin.shieldR * emitterGlow,
                skin.shieldG * emitterGlow,
                skin.shieldB * emitterGlow,
                0.75f,
                0.20f,
                0.2f,
            )
        }

        // Recessed forward VLS missile tube & primed interceptor
        val vlsY = 2.45f - recoil * 0.85f
        setTransform(sx, vlsY, sz - 1.25f, 0f, 1.15f, 1.35f, 1.15f)
        emitArmor(MeshKind.CYL, 0.74f, 0.78f, 0.84f, skin.trimR * 0.18f, skin.trimG * 0.18f, skin.trimB * 0.18f, 0.90f, 0.22f, 0.6f)
        setTransform(sx, vlsY + 1.10f, sz - 1.25f, 0f, 1.15f, 0.98f, 1.15f)
        emitArmor(
            MeshKind.CONE,
            skin.trimR,
            skin.trimG,
            skin.trimB,
            skin.trimR * 0.35f,
            skin.trimG * 0.35f,
            skin.trimB * 0.35f,
            0.88f,
            0.20f,
            0.45f,
        )

        // Elevated point-defense CIWS turrets
        collectCiwsTurret(
            sx - 3.55f,
            sz - 0.15f,
            leftTurretYaw,
            skin.armorR,
            skin.armorG,
            skin.armorB,
            skin.shieldR,
            skin.shieldG,
            skin.shieldB,
        )
        collectCiwsTurret(
            sx + 3.55f,
            sz - 0.15f,
            rightTurretYaw,
            skin.armorR,
            skin.armorG,
            skin.armorB,
            skin.shieldR,
            skin.shieldG,
            skin.shieldB,
        )
    }

    private fun collectTitanDreadnought(
        sx: Float,
        sz: Float,
        skin: SiloSkin,
        recoil: Float,
        leftTurretYaw: Float,
        rightTurretYaw: Float,
    ) {
        // Massive armored dreadnought fortress hull
        setTransform(sx, 0.68f, sz, 0f, 7.8f, 1.36f, 7.2f)
        emitArmor(
            MeshKind.ARMORED_HULL,
            skin.armorR * 0.62f,
            skin.armorG * 0.62f,
            skin.armorB * 0.66f,
            0f,
            0f,
            0f,
            skin.metallic,
            0.45f,
            0.92f,
        )

        // Heavy side armor sponsons
        setTransform(sx - 3.15f, 1.52f, sz + 0.15f, 0f, 1.55f, 1.45f, 4.9f)
        emitArmor(
            MeshKind.BOX,
            skin.armorR * 0.84f,
            skin.armorG * 0.84f,
            skin.armorB * 0.88f,
            0f,
            0f,
            0f,
            skin.metallic,
            skin.roughness,
            0.94f,
        )
        setTransform(sx + 3.15f, 1.52f, sz + 0.15f, 0f, 1.55f, 1.45f, 4.9f)
        emitArmor(
            MeshKind.BOX,
            skin.armorR * 0.84f,
            skin.armorG * 0.84f,
            skin.armorB * 0.88f,
            0f,
            0f,
            0f,
            skin.metallic,
            skin.roughness,
            0.94f,
        )

        // Central dreadnought bastion core
        setTransform(sx, 1.85f, sz, 0f, 4.5f, 1.95f, 4.8f)
        emitArmor(MeshKind.ARMORED_HULL, skin.armorR, skin.armorG, skin.armorB, 0f, 0f, 0f, skin.metallic, skin.roughness, 0.96f)

        // Towering twin-rail orbital siege gantry
        val railSpread = 1.05f + recoil * 0.25f
        setTransform(sx - railSpread, 3.25f, sz - 0.25f, 0f, 0.58f, 3.35f, 1.25f)
        emitArmor(MeshKind.BOX, skin.armorR * 0.90f, skin.armorG * 0.90f, skin.armorB * 0.95f, 0f, 0f, 0f, 0.92f, 0.22f, 0.9f)
        setTransform(sx + railSpread, 3.25f, sz - 0.25f, 0f, 0.58f, 3.35f, 1.25f)
        emitArmor(MeshKind.BOX, skin.armorR * 0.90f, skin.armorG * 0.90f, skin.armorB * 0.95f, 0f, 0f, 0f, 0.92f, 0.22f, 0.9f)

        // Glowing central siege railgun core + heavy warhead nose cone
        val coreGlow = 1.25f + recoil * 3.0f
        val coreY = 3.25f - recoil * 0.85f
        setTransform(sx, coreY, sz - 0.25f, 0f, 1.05f, 2.35f, 1.05f)
        emitArmor(
            MeshKind.CYL,
            0.22f,
            0.24f,
            0.28f,
            skin.trimR * coreGlow,
            skin.trimG * coreGlow,
            skin.trimB * coreGlow,
            0.92f,
            0.18f,
            0.25f,
        )
        setTransform(sx, coreY + 1.65f, sz - 0.25f, 0f, 1.25f, 1.35f, 1.25f)
        emitArmor(
            MeshKind.CONE,
            skin.trimR,
            skin.trimG,
            skin.trimB,
            skin.trimR * 0.55f,
            skin.trimG * 0.55f,
            skin.trimB * 0.55f,
            0.92f,
            0.16f,
            0.4f,
        )

        // Rear fusion reactor stacks
        for (sIdx in 0..1) {
            val side = TITAN_STACK_SIDES[sIdx]
            setTransform(sx + side, 2.35f, sz + 2.25f, 0f, 0.95f, 1.85f, 0.95f)
            emitArmor(
                MeshKind.CYL,
                skin.armorR * 0.72f,
                skin.armorG * 0.72f,
                skin.armorB * 0.76f,
                skin.trimR * 0.35f,
                skin.trimG * 0.35f,
                skin.trimB * 0.35f,
                0.88f,
                0.26f,
                0.6f,
            )
        }

        // Heavy broadside CIWS turrets
        collectCiwsTurret(
            sx - 4.15f,
            sz + 0.10f,
            leftTurretYaw,
            skin.armorR,
            skin.armorG,
            skin.armorB,
            skin.shieldR,
            skin.shieldG,
            skin.shieldB,
        )
        collectCiwsTurret(
            sx + 4.15f,
            sz + 0.10f,
            rightTurretYaw,
            skin.armorR,
            skin.armorG,
            skin.armorB,
            skin.shieldR,
            skin.shieldG,
            skin.shieldB,
        )
    }

    private fun collectCiwsTurret(
        x: Float,
        z: Float,
        yawRad: Float,
        ar: Float,
        ag: Float,
        ab: Float,
        glowR: Float,
        glowG: Float,
        glowB: Float,
    ) {
        setTransform(x, 0.95f, z, 0f, 1.35f, 1.85f, 1.35f)
        emitArmor(MeshKind.ARMORED_HULL, ar * 0.78f, ag * 0.78f, ab * 0.80f, 0f, 0f, 0f, 0.80f, 0.36f, 0.88f)

        val yawDeg = Math.toDegrees(yawRad.toDouble()).toFloat()
        setTransform(x, 2.08f, z, yawDeg, 1.1f, 0.68f, 1.4f)
        emitArmor(MeshKind.ARMORED_HULL, ar, ag, ab, 0f, 0f, 0f, 0.85f, 0.30f, 0.92f)

        val sinY = sin(yawRad)
        val cosY = cos(yawRad)
        for (sIdx in 0..1) {
            val side = CIWS_BARREL_SIDES[sIdx]
            val bx = x + cosY * side + sinY * 0.9f
            val bz = z - sinY * side + cosY * 0.9f
            setTransform(bx, 2.10f, bz, yawDeg, 0.16f, 1.35f, 0.16f, pitchDeg = 90f)
            emitArmor(MeshKind.CYL, 0.25f, 0.28f, 0.32f, glowR * 0.55f, glowG * 0.55f, glowB * 0.55f, 0.92f, 0.22f, 0.5f)
        }
    }

    fun collectFuelDepot(
        x: Float,
        y: Float,
        z: Float,
        pulsePhase: Float,
    ) {
        val pulse = 0.65f + 0.35f * sin(pulsePhase)
        // Base armored rack
        setTransform(x, y + 0.25f, z, 25f, 2.2f, 0.45f, 1.9f)
        emitMech(MeshKind.ARMORED_HULL, 0.22f, 0.23f, 0.26f, 0f, 0f, 0f, 0.78f, 0.42f, 0.85f)
        // 3 pressurized hazard crimson-amber fuel tanks
        for (i in 0 until 3) {
            setTransform(x + FUEL_TANK_OFFSETS_X[i], y + 1.05f, z + FUEL_TANK_OFFSETS_Z[i], 0f, 0.72f, 1.45f, 0.72f)
            emitMech(MeshKind.CYL, 0.88f, 0.18f, 0.12f, 0.95f * pulse, 0.28f * pulse, 0.06f, 0.65f, 0.32f, 0.55f)
        }
        // Glowing hazard core cap
        setTransform(x, y + 1.95f, z, 0f, 0.42f, 0.42f, 0.42f)
        emitMech(MeshKind.SPHERE, 1.0f, 0.65f, 0.15f, 2.4f * pulse, 1.1f * pulse, 0.18f, 0.1f, 0.2f, 0f)
    }

    fun collectEnemy(
        e: EnemyUnit,
        worldTime: Float,
    ) {
        val flash = e.hitFlash
        val frozen = e.freezeTimer > 0f
        val stunned = e.stunTimer > 0f
        val yawDeg = Math.toDegrees(e.yaw.toDouble()).toFloat()
        val trait = e.eliteTrait
        val eliteScale = if (trait != null && !e.archetype.isBoss) 1.18f else 1.0f

        val emR =
            when {
                frozen -> 0.12f + flash * 1.2f
                stunned -> 0.2f
                trait != null -> trait.tintR * 0.65f + flash * 1.4f
                else -> flash * 1.8f
            }
        val emG =
            when {
                frozen -> 0.78f + flash * 0.8f
                stunned -> 0.88f
                trait != null -> trait.tintG * 0.65f + flash * 0.8f
                else -> flash * 0.95f
            }
        val emB =
            when {
                frozen -> 1.45f
                stunned -> 1.25f
                trait != null -> trait.tintB * 0.65f + flash * 0.4f
                else -> flash * 0.4f
            }

        when (e.archetype) {
            EnemyArchetype.ARACHNID -> {
                val bob = sin(e.animPhase) * 0.10f
                val c = cos(e.yaw)
                val s = sin(e.yaw)
                // Tapered octagonal metallic spider carapace
                setTransform(e.x, e.y + 0.78f * eliteScale + bob, e.z, yawDeg, 1.25f * eliteScale, 0.62f * eliteScale, 1.38f * eliteScale)
                emitMech(MeshKind.ARMORED_HULL, 0.28f, 0.30f, 0.35f, emR, emG, emB, 0.84f, 0.30f, 0.96f)
                // Twin glowing crimson optic eyes
                for (eIdx in 0..1) {
                    val eyeSide = ARACHNID_EYE_SIDES[eIdx]
                    setTransform(
                        e.x + s * 0.60f * eliteScale + c * eyeSide * eliteScale,
                        e.y + 0.84f * eliteScale + bob,
                        e.z + c * 0.60f * eliteScale - s * eyeSide * eliteScale,
                        yawDeg,
                        0.20f * eliteScale,
                        0.16f * eliteScale,
                        0.20f * eliteScale,
                    )
                    emitMech(MeshKind.SPHERE, 1.0f, 0.12f, 0.15f, 2.6f, 0.22f, 0.25f, 0.1f, 0.2f, 0f)
                }
                // 6 articulated two-segment bent spider legs (angled upper femur + planted lower tibia)
                for (sIdx in 0..1) {
                    val side = SIGNS[sIdx]
                    for (legIdx in -1..1) {
                        val stride = sin(e.animPhase + legIdx * 1.5f + side * 1.6f) * 0.26f
                        val lift = maxOf(0f, cos(e.animPhase + legIdx * 1.5f + side * 1.6f)) * 0.22f
                        // Knee joint outward from carapace
                        val kx = e.x + c * side * 0.82f * eliteScale + s * (legIdx * 0.38f + stride * 0.6f) * eliteScale
                        val kz = e.z - s * side * 0.82f * eliteScale + c * (legIdx * 0.38f + stride * 0.6f) * eliteScale
                        val ky = e.y + 0.96f * eliteScale + lift
                        // Upper femur
                        setTransform(
                            (e.x + kx) * 0.5f,
                            (e.y + 0.82f * eliteScale + ky) * 0.5f,
                            (e.z + kz) * 0.5f,
                            yawDeg,
                            0.13f * eliteScale,
                            0.62f * eliteScale,
                            0.13f * eliteScale,
                            rollDeg = side * -58f,
                        )
                        emitMech(MeshKind.BOX, 0.20f, 0.22f, 0.26f, emR * 0.35f, emG * 0.35f, emB * 0.35f, 0.85f, 0.36f, 0.6f)
                        // Lower tibia down to ground
                        val fx = e.x + c * side * 1.24f * eliteScale + s * (legIdx * 0.52f + stride) * eliteScale
                        val fz = e.z - s * side * 1.24f * eliteScale + c * (legIdx * 0.52f + stride) * eliteScale
                        setTransform(
                            (kx + fx) * 0.5f,
                            (ky + e.y + lift * 0.4f) * 0.5f,
                            (kz + fz) * 0.5f,
                            yawDeg,
                            0.11f * eliteScale,
                            0.98f * eliteScale,
                            0.11f * eliteScale,
                            rollDeg = side * 24f,
                        )
                        emitMech(MeshKind.BOX, 0.15f, 0.16f, 0.20f, emR * 0.25f, emG * 0.25f, emB * 0.25f, 0.82f, 0.40f, 0.5f)
                    }
                }
            }

            EnemyArchetype.IRONCLAD -> {
                val stride = sin(e.animPhase) * 0.35f
                val c = cos(e.yaw)
                val s = sin(e.yaw)
                // Tapered armored mech torso
                setTransform(
                    e.x,
                    e.y + (1.62f + abs(stride) * 0.2f) * eliteScale,
                    e.z,
                    yawDeg,
                    1.95f * eliteScale,
                    1.45f * eliteScale,
                    1.75f * eliteScale,
                )
                emitMech(MeshKind.ARMORED_HULL, 0.34f, 0.36f, 0.42f, emR, emG, emB, 0.86f, 0.30f, 0.96f)
                // Shoulder armor cap
                setTransform(
                    e.x,
                    e.y + (2.48f + abs(stride) * 0.2f) * eliteScale,
                    e.z,
                    yawDeg,
                    1.35f * eliteScale,
                    0.55f * eliteScale,
                    1.25f * eliteScale,
                )
                emitMech(MeshKind.ARMORED_HULL, 0.26f, 0.29f, 0.34f, emR * 0.6f, emG * 0.6f, emB * 0.6f, 0.88f, 0.26f, 0.92f)
                // Blazing crimson front chest core
                setTransform(
                    e.x + s * 0.85f * eliteScale,
                    e.y + 1.72f * eliteScale,
                    e.z + c * 0.85f * eliteScale,
                    yawDeg,
                    0.42f * eliteScale,
                    0.42f * eliteScale,
                    0.26f * eliteScale,
                )
                emitMech(MeshKind.SPHERE, 1.0f, 0.15f, 0.2f, 3.0f, 0.25f, 0.28f, 0.1f, 0.2f, 0f)
                // Twin arm autocannons & heavy legs
                for (sIdx in 0..1) {
                    val side = IRONCLAD_ARM_SIDES[sIdx]
                    setTransform(
                        e.x + (c * side + s * 0.55f) * eliteScale,
                        e.y + 1.55f * eliteScale,
                        e.z + (-s * side + c * 0.55f) * eliteScale,
                        yawDeg,
                        0.26f * eliteScale,
                        1.35f * eliteScale,
                        0.26f * eliteScale,
                        pitchDeg = 90f,
                    )
                    emitMech(MeshKind.CYL, 0.22f, 0.24f, 0.28f, 0.6f, 0.12f, 0.12f, 0.90f, 0.26f, 0.7f)
                }
                for (sIdx in 0..1) {
                    val side = IRONCLAD_LEG_SIDES[sIdx]
                    val legZOff = if (side < 0f) stride else -stride
                    setTransform(
                        e.x + (c * side + s * legZOff) * eliteScale,
                        e.y + 0.68f * eliteScale,
                        e.z + (-s * side + c * legZOff) * eliteScale,
                        yawDeg,
                        0.48f * eliteScale,
                        1.35f * eliteScale,
                        0.56f * eliteScale,
                    )
                    emitMech(MeshKind.ARMORED_HULL, 0.22f, 0.24f, 0.28f, emR * 0.4f, emG * 0.4f, emB * 0.4f, 0.82f, 0.36f, 0.85f)
                }
            }

            EnemyArchetype.VIPER -> {
                val bank = sin(worldTime * 2.2f + e.id) * 24f
                // Sleek fighter fuselage
                setTransform(e.x, e.y, e.z, yawDeg, 0.75f * eliteScale, 0.42f * eliteScale, 2.45f * eliteScale, rollDeg = bank)
                emitMech(MeshKind.ARMORED_HULL, 0.24f, 0.26f, 0.35f, emR, emG, emB, 0.90f, 0.22f, 0.95f)
                // Swept forward nose cone
                setTransform(
                    e.x + sin(e.yaw) * 1.45f * eliteScale,
                    e.y,
                    e.z + cos(e.yaw) * 1.45f * eliteScale,
                    yawDeg,
                    0.68f * eliteScale,
                    1.15f * eliteScale,
                    0.40f * eliteScale,
                    pitchDeg = 90f,
                )
                emitMech(MeshKind.CONE, 0.30f, 0.32f, 0.42f, emR * 0.5f, emG * 0.5f, emB * 0.5f, 0.9f, 0.22f, 0.8f)
                // Wide delta wings
                setTransform(e.x, e.y, e.z, yawDeg, 3.15f * eliteScale, 0.12f * eliteScale, 1.05f * eliteScale, rollDeg = bank)
                emitMech(MeshKind.ARMORED_HULL, 0.28f, 0.30f, 0.40f, emR * 0.6f, emG * 0.6f, emB * 0.6f, 0.88f, 0.24f, 0.9f)
                // Twin glowing magenta thruster nacelles
                val c = cos(e.yaw)
                val s = sin(e.yaw)
                for (sIdx in 0..1) {
                    val side = VIPER_THRUSTER_SIDES[sIdx]
                    setTransform(
                        e.x + (-s * 1.25f + c * side) * eliteScale,
                        e.y,
                        e.z + (-c * 1.25f - s * side) * eliteScale,
                        yawDeg,
                        0.28f * eliteScale,
                        0.22f * eliteScale,
                        0.28f * eliteScale,
                    )
                    emitMech(MeshKind.SPHERE, 0.95f, 0.2f, 1.0f, 2.8f, 0.45f, 3.2f, 0.1f, 0.2f, 0f)
                }
            }

            EnemyArchetype.MORTAR -> {
                setTransform(e.x, e.y + 0.68f * eliteScale, e.z, yawDeg, 2.2f * eliteScale, 0.85f * eliteScale, 2.45f * eliteScale)
                emitMech(MeshKind.ARMORED_HULL, 0.38f, 0.33f, 0.27f, emR, emG, emB, 0.78f, 0.38f, 0.95f)
                setTransform(
                    e.x,
                    e.y + 1.48f * eliteScale,
                    e.z,
                    yawDeg,
                    0.48f * eliteScale,
                    2.0f * eliteScale,
                    0.48f * eliteScale,
                    pitchDeg = 42f,
                )
                emitMech(MeshKind.CYL, 0.24f, 0.24f, 0.28f, 1.6f, 0.48f, 0.12f, 0.88f, 0.26f, 0.65f)
            }

            EnemyArchetype.COLOSSUS -> {
                val stride = sin(e.animPhase) * 0.55f
                val pulse = 0.75f + 0.25f * sin(worldTime * 5.5f)
                val c = cos(e.yaw)
                val s = sin(e.yaw)

                // Sculpted octagonal dreadnought chest armor
                setTransform(e.x, e.y + 3.45f, e.z, yawDeg, 4.0f, 2.75f, 3.3f)
                emitMech(MeshKind.ARMORED_HULL, 0.28f, 0.30f, 0.36f, emR, emG, emB, 0.90f, 0.26f, 0.98f)

                // Armored dreadnought helmet head with twin blazing red eyes
                setTransform(e.x + s * 0.35f, e.y + 5.15f, e.z + c * 0.35f, yawDeg, 1.65f, 1.15f, 1.55f)
                emitMech(MeshKind.ARMORED_HULL, 0.22f, 0.24f, 0.28f, emR * 0.7f, emG * 0.5f, emB * 0.5f, 0.92f, 0.24f, 0.95f)
                for (eIdx in 0..1) {
                    val eye = COLOSSUS_EYE_SIDES[eIdx]
                    setTransform(e.x + s * 1.05f + c * eye, e.y + 5.15f, e.z + c * 1.05f - s * eye, yawDeg, 0.26f, 0.18f, 0.20f)
                    emitMech(MeshKind.SPHERE, 1.0f, 0.12f, 0.12f, 3.8f, 0.25f, 0.22f, 0.1f, 0.15f, 0f)
                }

                // Broad armored shoulder pauldrons & twin siege cannons
                for (sIdx in 0..1) {
                    val side = COLOSSUS_SHOULDER_SIDES[sIdx]
                    setTransform(e.x + c * side, e.y + 4.15f, e.z - s * side, yawDeg, 1.65f, 1.95f, 2.35f)
                    emitMech(MeshKind.ARMORED_HULL, 0.42f, 0.16f, 0.18f, emR * 0.8f, emG * 0.4f, emB * 0.4f, 0.88f, 0.28f, 0.92f)
                    setTransform(
                        e.x + c * side + s * 1.5f,
                        e.y + 3.45f,
                        e.z - s * side + c * 1.5f,
                        yawDeg,
                        0.48f,
                        2.9f,
                        0.48f,
                        pitchDeg = 90f,
                    )
                    emitMech(MeshKind.CYL, 0.18f, 0.18f, 0.22f, 1.5f * pulse, 0.18f, 0.18f, 0.92f, 0.22f, 0.7f)
                }

                // Giant glowing incandescent chest reactor core
                setTransform(e.x + s * 1.65f, e.y + 3.45f, e.z + c * 1.65f, yawDeg, 1.05f, 1.05f, 0.60f)
                emitMech(MeshKind.SPHERE, 1.0f, 0.15f, 0.15f, 3.8f * pulse, 0.35f * pulse, 0.25f, 0.1f, 0.15f, 0f)

                // Heavy hydraulic titan legs
                for (sIdx in 0..1) {
                    val side = COLOSSUS_LEG_SIDES[sIdx]
                    val off = if (side < 0f) stride else -stride
                    setTransform(e.x + c * side + s * off, e.y + 1.38f, e.z - s * side + c * off, yawDeg, 1.18f, 2.75f, 1.25f)
                    emitMech(MeshKind.ARMORED_HULL, 0.20f, 0.22f, 0.26f, emR * 0.4f, emG * 0.4f, emB * 0.4f, 0.86f, 0.34f, 0.90f)
                }
            }

            EnemyArchetype.CYBORG_TROOPER -> {
                val c = cos(e.yaw)
                val s = sin(e.yaw)
                val stride = sin(e.animPhase * 1.4f) * 0.34f * eliteScale
                val bob = abs(cos(e.animPhase * 1.4f)) * 0.14f * eliteScale
                // Articulated cybernetic legs
                for (sIdx in 0..1) {
                    val side = TROOPER_LEG_SIDES[sIdx]
                    val legOff = if (side < 0f) stride else -stride
                    setTransform(
                        e.x + c * side * eliteScale + s * legOff,
                        e.y + 0.58f * eliteScale,
                        e.z - s * side * eliteScale + c * legOff,
                        yawDeg,
                        0.32f * eliteScale,
                        1.15f * eliteScale,
                        0.34f * eliteScale,
                    )
                    emitMech(MeshKind.BOX, 0.22f, 0.28f, 0.36f, emR * 0.3f, emG * 0.3f, emB * 0.3f, 0.85f, 0.30f, 0.9f)
                }
                // Armored cyber-torso + glowing cyan core
                setTransform(e.x, e.y + 1.45f * eliteScale + bob, e.z, yawDeg, 0.96f * eliteScale, 0.98f * eliteScale, 0.62f * eliteScale)
                emitMech(MeshKind.ARMORED_HULL, 0.20f, 0.30f, 0.40f, emR, emG, emB, 0.88f, 0.24f, 0.94f)
                // Helmet & glowing cyan optic visor
                setTransform(e.x, e.y + 2.18f * eliteScale + bob, e.z, yawDeg, 0.56f * eliteScale, 0.52f * eliteScale, 0.58f * eliteScale)
                emitMech(MeshKind.SPHERE, 0.24f, 0.30f, 0.38f, emR * 0.4f, emG * 0.4f, emB * 0.4f, 0.9f, 0.22f, 0.8f)
                setTransform(
                    e.x + s * 0.26f * eliteScale,
                    e.y + 2.20f * eliteScale + bob,
                    e.z + c * 0.26f * eliteScale,
                    yawDeg,
                    0.46f * eliteScale,
                    0.16f * eliteScale,
                    0.22f * eliteScale,
                )
                emitMech(MeshKind.BOX, 0.22f, 0.95f, 1.0f, 0.35f, 2.4f, 2.8f, 0.1f, 0.15f, 0f)
                // Plasma rifle held forward
                setTransform(
                    e.x + c * 0.58f * eliteScale + s * 0.52f * eliteScale,
                    e.y + 1.42f * eliteScale + bob,
                    e.z - s * 0.58f * eliteScale + c * 0.52f * eliteScale,
                    yawDeg,
                    0.22f * eliteScale,
                    0.22f * eliteScale,
                    1.15f * eliteScale,
                )
                emitMech(MeshKind.BOX, 0.18f, 0.22f, 0.28f, 0.2f, 1.6f, 2.2f, 0.9f, 0.2f, 0.7f)
            }

            EnemyArchetype.CYBORG_BERSERKER -> {
                val c = cos(e.yaw)
                val s = sin(e.yaw)
                val stride = sin(e.animPhase * 2.1f) * 0.46f * eliteScale
                val swing = cos(e.animPhase * 2.1f) * 0.35f * eliteScale
                // Sprinting cyber-legs
                for (sIdx in 0..1) {
                    val side = BERSERKER_LEG_SIDES[sIdx]
                    val legOff = if (side < 0f) stride else -stride
                    setTransform(
                        e.x + c * side * eliteScale + s * legOff,
                        e.y + 0.62f * eliteScale,
                        e.z - s * side * eliteScale + c * legOff,
                        yawDeg,
                        0.34f * eliteScale,
                        1.22f * eliteScale,
                        0.36f * eliteScale,
                    )
                    emitMech(MeshKind.BOX, 0.34f, 0.14f, 0.24f, emR * 0.4f, emG * 0.4f, emB * 0.4f, 0.88f, 0.26f, 0.92f)
                }
                // Aggressive spiked torso & crimson visor
                setTransform(e.x, e.y + 1.52f * eliteScale, e.z, yawDeg, 1.08f * eliteScale, 1.02f * eliteScale, 0.72f * eliteScale)
                emitMech(MeshKind.ARMORED_HULL, 0.38f, 0.12f, 0.22f, emR + 0.35f, emG, emB + 0.15f, 0.90f, 0.22f, 0.95f)
                setTransform(e.x, e.y + 2.24f * eliteScale, e.z, yawDeg, 0.58f * eliteScale, 0.54f * eliteScale, 0.60f * eliteScale)
                emitMech(MeshKind.SPHERE, 0.95f, 0.16f, 0.48f, 2.5f, 0.3f, 1.2f, 0.2f, 0.2f, 0f)
                // Twin glowing plasma energy blades swinging on both arms
                for (sIdx in 0..1) {
                    val side = BERSERKER_BLADE_SIDES[sIdx]
                    val armSwing = if (side < 0f) swing else -swing
                    setTransform(
                        e.x + c * side * eliteScale + s * (0.62f + armSwing) * eliteScale,
                        e.y + 1.38f * eliteScale,
                        e.z - s * side * eliteScale + c * (0.62f + armSwing) * eliteScale,
                        yawDeg,
                        0.16f * eliteScale,
                        0.28f * eliteScale,
                        1.65f * eliteScale,
                    )
                    emitMech(MeshKind.BOX, 1.0f, 0.20f, 0.55f, 2.8f, 0.35f, 1.4f, 0.15f, 0.15f, 0f)
                }
            }

            EnemyArchetype.CYBORG_SHIELD_GUARD -> {
                val c = cos(e.yaw)
                val s = sin(e.yaw)
                val stride = sin(e.animPhase * 0.9f) * 0.24f * eliteScale
                // Heavy armored legs
                for (sIdx in 0..1) {
                    val side = SHIELD_GUARD_LEG_SIDES[sIdx]
                    val legOff = if (side < 0f) stride else -stride
                    setTransform(
                        e.x + c * side * eliteScale + s * legOff,
                        e.y + 0.72f * eliteScale,
                        e.z - s * side * eliteScale + c * legOff,
                        yawDeg,
                        0.48f * eliteScale,
                        1.42f * eliteScale,
                        0.50f * eliteScale,
                    )
                    emitMech(MeshKind.ARMORED_HULL, 0.24f, 0.30f, 0.36f, emR * 0.3f, emG * 0.3f, emB * 0.3f, 0.92f, 0.28f, 0.96f)
                }
                // Heavy exo-torso
                setTransform(e.x, e.y + 1.78f * eliteScale, e.z, yawDeg, 1.42f * eliteScale, 1.25f * eliteScale, 0.96f * eliteScale)
                emitMech(MeshKind.ARMORED_HULL, 0.28f, 0.34f, 0.42f, emR, emG, emB, 0.92f, 0.24f, 0.96f)
                // Large glowing frontal Aegis energy riot shield
                setTransform(
                    e.x + s * 0.95f * eliteScale,
                    e.y + 1.55f * eliteScale,
                    e.z + c * 0.95f * eliteScale,
                    yawDeg,
                    1.85f * eliteScale,
                    2.15f * eliteScale,
                    0.18f * eliteScale,
                )
                emitMech(MeshKind.BOX, 0.18f, 0.82f, 1.0f, 0.35f, 1.85f, 2.8f, 0.3f, 0.15f, 0.2f)
            }

            EnemyArchetype.HOVER_DRONE -> {
                val c = cos(e.yaw)
                val s = sin(e.yaw)
                val pulse = 0.75f + 0.25f * sin(worldTime * 6.0f + e.id)
                // Sleek floating Wraith Hover-Tank hull
                setTransform(e.x, e.y, e.z, yawDeg, 1.95f * eliteScale, 0.65f * eliteScale, 2.35f * eliteScale)
                emitMech(MeshKind.ARMORED_HULL, 0.24f, 0.26f, 0.34f, emR, emG, emB, 0.90f, 0.22f, 0.94f)
                // Twin side anti-gravity thruster nacelles with glowing cyan underside pods
                for (sIdx in 0..1) {
                    val side = HOVER_DRONE_NACELLE_SIDES[sIdx]
                    setTransform(
                        e.x + c * side * eliteScale,
                        e.y - 0.12f * eliteScale,
                        e.z - s * side * eliteScale,
                        yawDeg,
                        0.62f * eliteScale,
                        0.45f * eliteScale,
                        1.85f * eliteScale,
                    )
                    emitMech(MeshKind.CYL, 0.22f, 0.85f, 1.0f, 0.25f * pulse, 1.9f * pulse, 2.6f * pulse, 0.6f, 0.2f, 0.4f)
                }
                // Dorsal rotating rail turret
                setTransform(e.x, e.y + 0.56f * eliteScale, e.z, yawDeg, 0.75f * eliteScale, 0.42f * eliteScale, 1.45f * eliteScale)
                emitMech(MeshKind.BOX, 0.75f, 0.78f, 0.85f, 1.4f * pulse, 0.45f * pulse, 2.2f * pulse, 0.92f, 0.18f, 0.7f)
            }
        }
    }

    fun collectSupplyPod(
        x: Float,
        y: Float,
        z: Float,
        landed: Boolean,
        pulsePhase: Float,
    ) {
        val pulse = 0.65f + 0.35f * sin(pulsePhase)
        setTransform(x, y + 0.85f, z, pulsePhase * 12f, 1.45f, 1.65f, 1.45f)
        emitMech(MeshKind.ARMORED_HULL, 0.24f, 0.36f, 0.40f, 0.18f * pulse, 1.35f * pulse, 1.05f * pulse, 0.80f, 0.30f, 0.78f)

        setTransform(x, y + 1.92f, z, 0f, 0.50f, 0.50f, 0.50f)
        emitMech(MeshKind.SPHERE, 0.2f, 1.0f, 0.8f, 0.6f * pulse, 2.9f * pulse, 2.2f * pulse, 0.1f, 0.2f, 0f)

        if (!landed) {
            setTransform(x, y + 4.3f, z, 0f, 2.3f, 1.15f, 2.3f)
            emitMech(MeshKind.SPHERE, 0.95f, 0.60f, 0.18f, 0.35f, 0.20f, 0.05f, 0.1f, 0.85f, 0f)
        }
    }

    fun collectMissile(m: MissileProjectile) {
        val isNuke = m.kind == WarheadKind.NUKE
        val scale =
            if (isNuke) {
                2.2f
            } else if (m.kind == WarheadKind.RAIL) {
                1.25f
            } else {
                1.0f
            }
        val upLen = sqrt(m.dirX * m.dirX + m.dirY * m.dirY + m.dirZ * m.dirZ).coerceAtLeast(0.0001f)
        val ux = m.dirX / upLen
        val uy = m.dirY / upLen
        val uz = m.dirZ / upLen
        setAlignedBasisTransform(m.x, m.y, m.z, ux, uy, uz, 0.36f * scale, 1.95f * scale)

        val er: Float
        val eg: Float
        val eb: Float
        when (m.kind) {
            WarheadKind.CRYO -> {
                er = 0.25f
                eg = 1.4f
                eb = 1.8f
            }

            WarheadKind.RAIL -> {
                er = 1.5f
                eg = 0.4f
                eb = 1.8f
            }

            WarheadKind.NUKE -> {
                er = 1.8f
                eg = 1.0f
                eb = 0.2f
            }

            else -> {
                er = 1.0f
                eg = 0.55f
                eb = 0.12f
            }
        }

        emitMech(MeshKind.CYL, 0.82f, 0.84f, 0.88f, er, eg, eb, 0.88f, 0.22f, 0.5f)
        setTransform(
            m.x - ux * 0.95f * scale,
            m.y - uy * 0.95f * scale,
            m.z - uz * 0.95f * scale,
            0f,
            0.42f * scale,
            0.42f * scale,
            0.42f * scale,
        )
        emitMech(MeshKind.SPHERE, 1.0f, 0.9f, 0.5f, er * 2.4f, eg * 2.4f, eb * 2.4f, 0f, 0.2f, 0f)
    }

    fun collectMeteor(
        x: Float,
        y: Float,
        z: Float,
        worldTime: Float,
    ) {
        setMeteorTransform(x, y, z, worldTime)
        emitMech(MeshKind.BOULDER, 0.25f, 0.12f, 0.08f, 2.4f, 0.72f, 0.14f, 0.2f, 0.75f, 0.4f)
    }

    private fun emitArmor(
        meshKind: MeshKind,
        ar: Float,
        ag: Float,
        ab: Float,
        er: Float,
        eg: Float,
        eb: Float,
        metallic: Float,
        roughness: Float,
        texMix: Float,
    ) {
        buckets[meshKind.index].append(modelMatrix, ar, ag, ab, er, eg, eb, metallic, roughness, texMix)
    }

    private fun emitMech(
        meshKind: MeshKind,
        ar: Float,
        ag: Float,
        ab: Float,
        er: Float,
        eg: Float,
        eb: Float,
        metallic: Float,
        roughness: Float,
        texMix: Float,
    ) {
        buckets[MESH_KIND_COUNT + meshKind.index].append(modelMatrix, ar, ag, ab, er, eg, eb, metallic, roughness, texMix)
    }

    private fun setTransform(
        x: Float,
        y: Float,
        z: Float,
        yawDeg: Float,
        sx: Float,
        sy: Float,
        sz: Float,
        pitchDeg: Float = 0f,
        rollDeg: Float = 0f,
    ) {
        BakedTransformMatrix.setIdentity(modelMatrix)
        BakedTransformMatrix.translate(modelMatrix, x, y, z)
        if (yawDeg != 0f) BakedTransformMatrix.rotateY(modelMatrix, yawDeg)
        if (pitchDeg != 0f) BakedTransformMatrix.rotateX(modelMatrix, pitchDeg)
        if (rollDeg != 0f) BakedTransformMatrix.rotateZ(modelMatrix, rollDeg)
        BakedTransformMatrix.scale(modelMatrix, sx, sy, sz)
    }

    private fun setAlignedBasisTransform(
        cx: Float,
        cy: Float,
        cz: Float,
        ux: Float,
        uy: Float,
        uz: Float,
        radialScale: Float,
        axialScale: Float,
    ) {
        val refX = if (abs(uy) > 0.9f) 1f else 0f
        val refY = if (abs(uy) > 0.9f) 0f else 1f
        val refZ = 0f
        var rx = refY * uz - refZ * uy
        var ry = refZ * ux - refX * uz
        var rz = refX * uy - refY * ux
        val rLen = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(0.0001f)
        rx /= rLen
        ry /= rLen
        rz /= rLen
        val fx = uy * rz - uz * ry
        val fy = uz * rx - ux * rz
        val fz = ux * ry - uy * rx

        modelMatrix[0] = rx * radialScale
        modelMatrix[1] = ry * radialScale
        modelMatrix[2] = rz * radialScale
        modelMatrix[3] = 0f
        modelMatrix[4] = ux * axialScale
        modelMatrix[5] = uy * axialScale
        modelMatrix[6] = uz * axialScale
        modelMatrix[7] = 0f
        modelMatrix[8] = fx * radialScale
        modelMatrix[9] = fy * radialScale
        modelMatrix[10] = fz * radialScale
        modelMatrix[11] = 0f
        modelMatrix[12] = cx
        modelMatrix[13] = cy
        modelMatrix[14] = cz
        modelMatrix[15] = 1f
    }

    private fun setMeteorTransform(
        x: Float,
        y: Float,
        z: Float,
        worldTime: Float,
    ) {
        // Matches: setIdentityM -> translateM(x, y, z) -> rotateM(worldTime * 180f, 1f, 0.7f, 0.4f) -> scaleM(1.05f, 0.88f, 1.15f)
        val rad = (worldTime * 180f) * (PI / 180.0)
        val s = sin(rad).toFloat()
        val c = cos(rad).toFloat()
        val nc = 1f - c

        val ux = METEOR_AXIS_X
        val uy = METEOR_AXIS_Y
        val uz = METEOR_AXIS_Z

        val sx = 1.05f
        val sy = 0.88f
        val sz = 1.15f

        modelMatrix[0] = (ux * ux * nc + c) * sx
        modelMatrix[1] = (uy * ux * nc + uz * s) * sx
        modelMatrix[2] = (uz * ux * nc - uy * s) * sx
        modelMatrix[3] = 0f

        modelMatrix[4] = (ux * uy * nc - uz * s) * sy
        modelMatrix[5] = (uy * uy * nc + c) * sy
        modelMatrix[6] = (uz * uy * nc + ux * s) * sy
        modelMatrix[7] = 0f

        modelMatrix[8] = (ux * uz * nc + uy * s) * sz
        modelMatrix[9] = (uy * uz * nc - ux * s) * sz
        modelMatrix[10] = (uz * uz * nc + c) * sz
        modelMatrix[11] = 0f

        modelMatrix[12] = x
        modelMatrix[13] = y
        modelMatrix[14] = z
        modelMatrix[15] = 1f
    }

    companion object {
        const val INSTANCE_FLOATS = 25
        const val INSTANCE_STRIDE_BYTES = INSTANCE_FLOATS * 4
        const val TEXTURE_GROUP_COUNT = 2
        const val MESH_KIND_COUNT = 6
        const val BUCKET_COUNT = TEXTURE_GROUP_COUNT * MESH_KIND_COUNT
        const val INITIAL_BUCKET_CAPACITY = 64

        fun bucketIndex(
            textureGroup: TextureGroup,
            meshKind: MeshKind,
        ): Int = textureGroup.index * MESH_KIND_COUNT + meshKind.index

        private fun allocateDirectFloatBuffer(floatCount: Int): FloatBuffer =
            ByteBuffer
                .allocateDirect(floatCount * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()

        private val SIGNS = floatArrayOf(-1f, 1f)
        private val TURRET_BARREL_OFFSETS_DUAL = floatArrayOf(-0.26f, 0.26f)
        private val TURRET_BARREL_OFFSETS_SINGLE = floatArrayOf(0f)
        private val VALKYRIE_POD_SIDES = floatArrayOf(-0.85f, 0.85f)
        private val VALKYRIE_STAB_SIDES = floatArrayOf(-1.25f, 1.25f)
        private val AEGIS_PYLON_OFFSETS_X = floatArrayOf(-2.45f, 2.45f, -2.45f, 2.45f)
        private val AEGIS_PYLON_OFFSETS_Z = floatArrayOf(-2.15f, -2.15f, 2.35f, 2.35f)
        private val TITAN_STACK_SIDES = floatArrayOf(-1.65f, 1.65f)
        private val CIWS_BARREL_SIDES = floatArrayOf(-0.28f, 0.28f)
        private val FUEL_TANK_OFFSETS_X = floatArrayOf(-0.48f, 0.52f, 0.02f)
        private val FUEL_TANK_OFFSETS_Z = floatArrayOf(-0.35f, -0.30f, 0.48f)
        private val ARACHNID_EYE_SIDES = floatArrayOf(-0.22f, 0.22f)
        private val IRONCLAD_ARM_SIDES = floatArrayOf(-0.98f, 0.98f)
        private val IRONCLAD_LEG_SIDES = floatArrayOf(-0.62f, 0.62f)
        private val VIPER_THRUSTER_SIDES = floatArrayOf(-0.42f, 0.42f)
        private val COLOSSUS_EYE_SIDES = floatArrayOf(-0.34f, 0.34f)
        private val COLOSSUS_SHOULDER_SIDES = floatArrayOf(-2.45f, 2.45f)
        private val COLOSSUS_LEG_SIDES = floatArrayOf(-1.42f, 1.42f)
        private val TROOPER_LEG_SIDES = floatArrayOf(-0.34f, 0.34f)
        private val BERSERKER_LEG_SIDES = floatArrayOf(-0.38f, 0.38f)
        private val BERSERKER_BLADE_SIDES = floatArrayOf(-0.78f, 0.78f)
        private val SHIELD_GUARD_LEG_SIDES = floatArrayOf(-0.46f, 0.46f)
        private val HOVER_DRONE_NACELLE_SIDES = floatArrayOf(-1.18f, 1.18f)

        private val METEOR_AXIS_LEN = sqrt(1f * 1f + 0.7f * 0.7f + 0.4f * 0.4f)
        private val METEOR_AXIS_X = 1f / METEOR_AXIS_LEN
        private val METEOR_AXIS_Y = 0.7f / METEOR_AXIS_LEN
        private val METEOR_AXIS_Z = 0.4f / METEOR_AXIS_LEN
    }
}
