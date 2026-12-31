package com.example.render

import com.example.data.DefenseShip
import com.example.data.EliteTrait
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class DynamicEntityBatchBuilderTest {
    private fun referenceTransform(
        x: Float,
        y: Float,
        z: Float,
        yawDeg: Float,
        sx: Float,
        sy: Float,
        sz: Float,
        pitchDeg: Float = 0f,
        rollDeg: Float = 0f,
    ): FloatArray {
        val m = FloatArray(16)
        BakedTransformMatrix.setIdentity(m)
        BakedTransformMatrix.translate(m, x, y, z)
        if (yawDeg != 0f) BakedTransformMatrix.rotateY(m, yawDeg)
        if (pitchDeg != 0f) BakedTransformMatrix.rotateX(m, pitchDeg)
        if (rollDeg != 0f) BakedTransformMatrix.rotateZ(m, rollDeg)
        BakedTransformMatrix.scale(m, sx, sy, sz)
        return m
    }

    private fun assertInstanceMatches(
        label: String,
        bucket: DynamicEntityBatchBuilder.InstanceBucket,
        instanceIndex: Int,
        expectedMatrix: FloatArray,
        ar: Float,
        ag: Float,
        ab: Float,
        er: Float,
        eg: Float,
        eb: Float,
        metallic: Float,
        roughness: Float,
        texMix: Float,
        tol: Float = 1e-5f,
    ) {
        val base = instanceIndex * DynamicEntityBatchBuilder.INSTANCE_FLOATS
        val buf = bucket.buffer
        for (k in 0 until 16) {
            assertEquals("$label matrix[$k]", expectedMatrix[k], buf.get(base + k), tol)
        }
        assertEquals("$label albedo.r", ar, buf.get(base + 16), tol)
        assertEquals("$label albedo.g", ag, buf.get(base + 17), tol)
        assertEquals("$label albedo.b", ab, buf.get(base + 18), tol)
        assertEquals("$label emissive.r", er, buf.get(base + 19), tol)
        assertEquals("$label emissive.g", eg, buf.get(base + 20), tol)
        assertEquals("$label emissive.b", eb, buf.get(base + 21), tol)
        assertEquals("$label metallic", metallic, buf.get(base + 22), tol)
        assertEquals("$label roughness", roughness, buf.get(base + 23), tol)
        assertEquals("$label texMix", texMix, buf.get(base + 24), tol)
    }

    @Test
    fun peakLateWaveCombat_staysUnder12DrawsPerPassAndMatchesOriginalFormulas() {
        val builder = DynamicEntityBatchBuilder()
        val skin = SiloSkin.entries.first()
        val mod =
            ModularBaseState(
                armorPlateTier = 3,
                turretPodTier = 3,
                missilePodTier = 3,
                shieldEmitterTier = 3,
                reactorCoreTier = 3,
                transformProgress = 1.0f,
                upgradePulse = 0.5f,
            )
        val recoil = 0.35f
        val leftTurretYaw = 0.42f
        val rightTurretYaw = -0.31f
        val worldTime = 14.25f

        val enemies =
            List(32) { i ->
                EnemyUnit(
                    id = i + 1,
                    archetype = EnemyArchetype.ARACHNID,
                    x = -15f + (i % 8) * 4.2f,
                    y = 0.5f,
                    z = -35f + (i / 8) * 6.0f,
                    yaw = 0.15f * i,
                    hp = 100f,
                    maxHp = 100f,
                    animPhase = i * 0.4f,
                    hitFlash = if (i == 0) 0.6f else 0f,
                )
            }
        val fuelDepots =
            listOf(
                FuelDepot(id = 1, x = -6f, y = 0.2f, z = -10f, pulsePhase = 1.2f),
                FuelDepot(id = 2, x = 6f, y = 0.3f, z = -14f, pulsePhase = 2.4f),
            )
        val supplyPods =
            listOf(
                SupplyPod(id = 1, x = -4f, y = 0.1f, z = -6f, groundY = 0.1f, landed = true, pulsePhase = 0.8f),
                SupplyPod(id = 2, x = 5f, y = 6.5f, z = -8f, groundY = 0.2f, landed = false, pulsePhase = 1.7f),
            )
        val missiles =
            listOf(
                MissileProjectile(
                    id = 1,
                    kind = WarheadKind.STANDARD,
                    startX = 0f,
                    startY = 2f,
                    startZ = 14f,
                    targetX = -5f,
                    targetY = 0f,
                    targetZ = -20f,
                    apexHeight = 12f,
                    duration = 2f,
                    damage = 100f,
                    blastRadius = 5f,
                    x = -2f,
                    y = 8f,
                    z = 0f,
                    dirX = -0.2f,
                    dirY = 0.6f,
                    dirZ = -0.8f,
                ),
                MissileProjectile(
                    id = 2,
                    kind = WarheadKind.CRYO,
                    startX = 0f,
                    startY = 2f,
                    startZ = 14f,
                    targetX = 5f,
                    targetY = 0f,
                    targetZ = -20f,
                    apexHeight = 12f,
                    duration = 2f,
                    damage = 100f,
                    blastRadius = 5f,
                    x = 2f,
                    y = 9f,
                    z = -2f,
                    dirX = 0.2f,
                    dirY = 0.5f,
                    dirZ = -0.8f,
                ),
                MissileProjectile(
                    id = 3,
                    kind = WarheadKind.RAIL,
                    startX = 0f,
                    startY = 2f,
                    startZ = 14f,
                    targetX = 0f,
                    targetY = 0f,
                    targetZ = -25f,
                    apexHeight = 8f,
                    duration = 1f,
                    damage = 150f,
                    blastRadius = 4f,
                    x = 0f,
                    y = 7f,
                    z = -5f,
                    dirX = 0f,
                    dirY = 0.3f,
                    dirZ = -0.95f,
                ),
                MissileProjectile(
                    id = 4,
                    kind = WarheadKind.NUKE,
                    startX = 0f,
                    startY = 2f,
                    startZ = 14f,
                    targetX = 1f,
                    targetY = 0f,
                    targetZ = -18f,
                    apexHeight = 16f,
                    duration = 2.5f,
                    damage = 500f,
                    blastRadius = 15f,
                    x = 0.5f,
                    y = 12f,
                    z = -3f,
                    dirX = 0.05f,
                    dirY = 0.4f,
                    dirZ = -0.9f,
                ),
            )
        val meteors =
            listOf(
                MeteorStrike(
                    id = 1,
                    targetX = -3f,
                    targetY = 0f,
                    targetZ = -12f,
                    startX = -10f,
                    startY = 30f,
                    startZ = -30f,
                    duration = 2f,
                    x = -6f,
                    y = 14f,
                    z = -20f,
                ),
                MeteorStrike(
                    id = 2,
                    targetX = 4f,
                    targetY = 0f,
                    targetZ = -15f,
                    startX = 12f,
                    startY = 30f,
                    startZ = -32f,
                    duration = 2f,
                    x = 8f,
                    y = 11f,
                    z = -22f,
                ),
            )

        builder.collectFrame(
            selectedShip = DefenseShip.VALKYRIE_GUNSHIP,
            selectedSkin = skin,
            modularBaseState = mod,
            siloRecoil = recoil,
            leftTurretYaw = leftTurretYaw,
            rightTurretYaw = rightTurretYaw,
            worldTime = worldTime,
            reducedMotionEnabled = false,
            enemies = enemies,
            fuelDepots = fuelDepots,
            supplyPods = supplyPods,
            missiles = missiles,
            meteors = meteors,
        )

        val drawsPerPass = builder.nonEmptyBucketCount()
        assertTrue("Expected at most 12 instanced draw calls per pass, got $drawsPerPass", drawsPerPass <= 12)
        assertTrue("Expected at most 24 instanced draw calls per frame, got ${drawsPerPass * 2}", drawsPerPass * 2 <= 24)
        assertEquals(550, builder.totalInstanceCount())

        val sx = TerrainHeightfield.SILO_X
        val sz = TerrainHeightfield.SILO_Z
        val armorHullBucket =
            builder.bucketFor(
                DynamicEntityBatchBuilder.TextureGroup.ARMOR,
                DynamicEntityBatchBuilder.MeshKind.ARMORED_HULL,
            )
        assertInstanceMatches(
            label = "Valkyrie landing pad cradle",
            bucket = armorHullBucket,
            instanceIndex = 0,
            expectedMatrix = referenceTransform(sx, 0.32f, sz, 0f, 5.4f, 0.62f, 5.8f),
            ar = skin.armorR * 0.52f,
            ag = skin.armorG * 0.52f,
            ab = skin.armorB * 0.56f,
            er = 0f,
            eg = 0f,
            eb = 0f,
            metallic = skin.metallic,
            roughness = 0.52f,
            texMix = 0.9f,
        )

        val armorSphereBucket =
            builder.bucketFor(
                DynamicEntityBatchBuilder.TextureGroup.ARMOR,
                DynamicEntityBatchBuilder.MeshKind.SPHERE,
            )
        assertEquals(1, armorSphereBucket.instanceCount)
        val emBoost = 0.45f + mod.upgradePulse * 2.1f
        val coreH = 2.8f + 1.0f * (1.2f + mod.reactorCoreTier * 0.45f)
        assertInstanceMatches(
            label = "Modular dorsal reactor core",
            bucket = armorSphereBucket,
            instanceIndex = 0,
            expectedMatrix = referenceTransform(sx, coreH, sz + 1.85f, worldTime * 45f, 0.78f, 0.78f, 0.78f),
            ar = skin.trimR,
            ag = skin.trimG,
            ab = skin.trimB,
            er = skin.trimR * 2.2f * emBoost,
            eg = skin.trimG * 2.2f * emBoost,
            eb = skin.trimB * 2.2f * emBoost,
            metallic = 0.2f,
            roughness = 0.15f,
            texMix = 0f,
        )

        val e0 = enemies[0]
        val yawDeg0 = Math.toDegrees(e0.yaw.toDouble()).toFloat()
        val bob0 = sin(e0.animPhase) * 0.10f
        val mechHullBucket =
            builder.bucketFor(
                DynamicEntityBatchBuilder.TextureGroup.MECH,
                DynamicEntityBatchBuilder.MeshKind.ARMORED_HULL,
            )
        assertInstanceMatches(
            label = "Arachnid[0] carapace",
            bucket = mechHullBucket,
            instanceIndex = 0,
            expectedMatrix = referenceTransform(e0.x, e0.y + 0.78f + bob0, e0.z, yawDeg0, 1.25f, 0.62f, 1.38f),
            ar = 0.28f,
            ag = 0.30f,
            ab = 0.35f,
            er = e0.hitFlash * 1.8f,
            eg = e0.hitFlash * 0.95f,
            eb = e0.hitFlash * 0.4f,
            metallic = 0.84f,
            roughness = 0.30f,
            texMix = 0.96f,
        )

        val mechBoxBucket =
            builder.bucketFor(
                DynamicEntityBatchBuilder.TextureGroup.MECH,
                DynamicEntityBatchBuilder.MeshKind.BOX,
            )
        assertEquals(32 * 12, mechBoxBucket.instanceCount)
        val c0 = cos(e0.yaw)
        val s0 = sin(e0.yaw)
        val side = -1f
        val legIdx = -1
        val stride = sin(e0.animPhase + legIdx * 1.5f + side * 1.6f) * 0.26f
        val lift = maxOf(0f, cos(e0.animPhase + legIdx * 1.5f + side * 1.6f)) * 0.22f
        val kx = e0.x + c0 * side * 0.82f + s0 * (legIdx * 0.38f + stride * 0.6f)
        val kz = e0.z - s0 * side * 0.82f + c0 * (legIdx * 0.38f + stride * 0.6f)
        val ky = e0.y + 0.96f + lift
        assertInstanceMatches(
            label = "Arachnid[0] leg femur",
            bucket = mechBoxBucket,
            instanceIndex = 0,
            expectedMatrix =
                referenceTransform(
                    (e0.x + kx) * 0.5f,
                    (e0.y + 0.82f + ky) * 0.5f,
                    (e0.z + kz) * 0.5f,
                    yawDeg0,
                    0.13f,
                    0.62f,
                    0.13f,
                    rollDeg = side * -58f,
                ),
            ar = 0.20f,
            ag = 0.22f,
            ab = 0.26f,
            er = e0.hitFlash * 1.8f * 0.35f,
            eg = e0.hitFlash * 0.95f * 0.35f,
            eb = e0.hitFlash * 0.4f * 0.35f,
            metallic = 0.85f,
            roughness = 0.36f,
            texMix = 0.6f,
        )

        val meteorBucket =
            builder.bucketFor(
                DynamicEntityBatchBuilder.TextureGroup.MECH,
                DynamicEntityBatchBuilder.MeshKind.BOULDER,
            )
        assertEquals(2, meteorBucket.instanceCount)
        val axisLen = sqrt(1f * 1f + 0.7f * 0.7f + 0.4f * 0.4f)
        val ax = 1f / axisLen
        val ay = 0.7f / axisLen
        val az = 0.4f / axisLen
        val rad = (worldTime * 180f) * (PI / 180.0)
        val sr = sin(rad).toFloat()
        val cr = cos(rad).toFloat()
        val nc = 1f - cr
        val expectedMeteorM =
            floatArrayOf(
                (ax * ax * nc + cr) * 1.05f,
                (ay * ax * nc + az * sr) * 1.05f,
                (az * ax * nc - ay * sr) * 1.05f,
                0f,
                (ax * ay * nc - az * sr) * 0.88f,
                (ay * ay * nc + cr) * 0.88f,
                (az * ay * nc + ax * sr) * 0.88f,
                0f,
                (ax * az * nc + ay * sr) * 1.15f,
                (ay * az * nc - ax * sr) * 1.15f,
                (az * az * nc + cr) * 1.15f,
                0f,
                meteors[0].x,
                meteors[0].y,
                meteors[0].z,
                1f,
            )
        assertInstanceMatches(
            label = "Meteor[0]",
            bucket = meteorBucket,
            instanceIndex = 0,
            expectedMatrix = expectedMeteorM,
            ar = 0.25f,
            ag = 0.12f,
            ab = 0.08f,
            er = 2.4f,
            eg = 0.72f,
            eb = 0.14f,
            metallic = 0.2f,
            roughness = 0.75f,
            texMix = 0.4f,
        )
    }

    @Test
    fun allEnemyArchetypesAndDefenseShips_emitExactExpectedPartCounts() {
        val builder = DynamicEntityBatchBuilder()

        val expectedEnemyParts =
            mapOf(
                EnemyArchetype.ARACHNID to 15,
                EnemyArchetype.IRONCLAD to 7,
                EnemyArchetype.VIPER to 5,
                EnemyArchetype.MORTAR to 2,
                EnemyArchetype.COLOSSUS to 11,
                EnemyArchetype.CYBORG_TROOPER to 6,
                EnemyArchetype.CYBORG_BERSERKER to 6,
                EnemyArchetype.CYBORG_SHIELD_GUARD to 4,
                EnemyArchetype.HOVER_DRONE to 4,
                EnemyArchetype.JUGGERNAUT_EXCAVATOR to 5,
                EnemyArchetype.GESTALT_SWARM_HIVE to 7,
                EnemyArchetype.CYBER_SERPENT to 5,
                EnemyArchetype.GRAVITY_ARCHITECT to 5,
                EnemyArchetype.PLASMA_FORGE_TITAN to 4,
                EnemyArchetype.MECHA_CENTAUR to 7,
                EnemyArchetype.VALKYRIE_DREADNOUGHT to 6,
                EnemyArchetype.TESLA_STORM_RIG to 5,
                EnemyArchetype.CHRONO_WEAVER to 2,
                EnemyArchetype.SKY_FORTRESS_CARRIER to 6,
                EnemyArchetype.MUTANT_STALKER_HOUND to 6,
                EnemyArchetype.RADIATION_LEVIATHAN to 4,
            )
        assertEquals(EnemyArchetype.entries.size, expectedEnemyParts.size)

        for ((archetype, expectedCount) in expectedEnemyParts) {
            builder.reset()
            val enemy =
                EnemyUnit(
                    id = archetype.ordinal + 1,
                    archetype = archetype,
                    x = 2.0f,
                    y = 1.0f,
                    z = -12.0f,
                    yaw = 0.5f,
                    hp = 100f,
                    maxHp = 100f,
                    animPhase = 1.1f,
                    eliteTrait = if (archetype.isBoss) null else EliteTrait.entries.first(),
                )
            builder.collectEnemy(enemy, worldTime = 5.0f)
            builder.finish()
            assertEquals("Part count mismatch for $archetype", expectedCount, builder.totalInstanceCount())
        }

        val expectedShipParts =
            mapOf(
                DefenseShip.VANGUARD_SILO to 15,
                DefenseShip.VALKYRIE_GUNSHIP to 21,
                DefenseShip.AEGIS_CRUISER to 21,
                DefenseShip.TITAN_DREADNOUGHT to 18,
            )
        assertEquals(DefenseShip.entries.size, expectedShipParts.size)

        for ((ship, expectedCount) in expectedShipParts) {
            builder.reset()
            builder.collectNuclearSilo(
                selectedShip = ship,
                skin = SiloSkin.entries[0],
                modularBaseState = ModularBaseState(),
                recoil = 0.2f,
                leftTurretYaw = 0.1f,
                rightTurretYaw = -0.1f,
                worldTime = 3.0f,
                reducedMotionEnabled = false,
            )
            builder.finish()
            assertEquals("Part count mismatch for $ship", expectedCount, builder.totalInstanceCount())
        }
    }

    @Test
    fun benchmark32EnemyWave_confirmsAtLeast95PercentDrawCallAndVaoReduction() {
        val builder = DynamicEntityBatchBuilder()
        val skin = SiloSkin.entries.first()
        val mod =
            ModularBaseState(
                armorPlateTier = 3,
                turretPodTier = 3,
                missilePodTier = 3,
                shieldEmitterTier = 3,
                reactorCoreTier = 3,
                transformProgress = 1.0f,
                upgradePulse = 0.25f,
            )
        val enemies =
            List(32) { i ->
                EnemyUnit(
                    id = i + 1,
                    archetype = EnemyArchetype.ARACHNID,
                    x = -15f + (i % 8) * 4f,
                    y = 0.5f,
                    z = -35f + (i / 8) * 6f,
                    yaw = 0.2f,
                    hp = 100f,
                    maxHp = 100f,
                    animPhase = i * 0.3f,
                )
            }
        val depots = listOf(FuelDepot(1, -6f, 0f, -10f, 1f), FuelDepot(2, 6f, 0f, -12f, 2f))
        val pods = listOf(SupplyPod(1, -4f, 0f, -6f, 0f, true, 0.5f), SupplyPod(2, 5f, 4f, -8f, 0f, false, 1.5f))
        val missiles =
            List(4) { i ->
                MissileProjectile(
                    id = i + 1,
                    kind = WarheadKind.entries[i % WarheadKind.entries.size],
                    startX = 0f,
                    startY = 2f,
                    startZ = 14f,
                    targetX = -6f + i * 4f,
                    targetY = 0f,
                    targetZ = -20f,
                    apexHeight = 12f,
                    duration = 2f,
                    damage = 100f,
                    blastRadius = 5f,
                    x = -3f + i * 2f,
                    y = 8f,
                    z = -2f,
                    dirX = 0f,
                    dirY = 0.5f,
                    dirZ = -0.86f,
                )
            }
        val meteors =
            listOf(
                MeteorStrike(1, -3f, 0f, -12f, -10f, 30f, -30f, 2f, x = -6f, y = 14f, z = -20f),
                MeteorStrike(2, 4f, 0f, -15f, 12f, 30f, -32f, 2f, x = 8f, y = 11f, z = -22f),
            )

        repeat(100) {
            builder.collectFrame(
                DefenseShip.VALKYRIE_GUNSHIP,
                skin,
                mod,
                0.2f,
                0.3f,
                -0.3f,
                10f,
                false,
                enemies,
                depots,
                pods,
                missiles,
                meteors,
            )
        }

        val unbatchedDrawsPerPass = builder.totalInstanceCount()
        val unbatchedDrawsPerFrame = unbatchedDrawsPerPass * 2
        val unbatchedVaoBindsPerFrame = unbatchedDrawsPerFrame * 2

        val instancedDrawsPerPass = builder.nonEmptyBucketCount()
        val instancedDrawsPerFrame = instancedDrawsPerPass * 2
        val instancedVaoBindsPerFrame = instancedDrawsPerFrame * 2

        val drawCallReduction = 1.0 - instancedDrawsPerFrame.toDouble() / unbatchedDrawsPerFrame.toDouble()
        val vaoBindReduction = 1.0 - instancedVaoBindsPerFrame.toDouble() / unbatchedVaoBindsPerFrame.toDouble()

        assertTrue("Expected >1,000 unbatched draws/frame, got $unbatchedDrawsPerFrame", unbatchedDrawsPerFrame > 1000)
        assertTrue("Expected <=24 instanced draws/frame, got $instancedDrawsPerFrame", instancedDrawsPerFrame <= 24)
        assertTrue(
            "Expected >=95% draw call reduction, got ${drawCallReduction * 100}%",
            drawCallReduction >= 0.95,
        )
        assertTrue(
            "Expected >=95% VAO bind reduction, got ${vaoBindReduction * 100}%",
            vaoBindReduction >= 0.95,
        )

        val iterations = 1000
        val startNanos = System.nanoTime()
        var checksum = 0
        repeat(iterations) {
            builder.collectFrame(
                DefenseShip.VALKYRIE_GUNSHIP,
                skin,
                mod,
                0.2f,
                0.3f,
                -0.3f,
                10f,
                false,
                enemies,
                depots,
                pods,
                missiles,
                meteors,
            )
            checksum += builder.totalInstanceCount()
        }
        val avgMicros = ((System.nanoTime() - startNanos).toDouble() / iterations) / 1000.0
        assertEquals(iterations * unbatchedDrawsPerPass, checksum)
        assertTrue("CPU collection should complete well under 2ms/frame (was ${avgMicros}us)", avgMicros < 2000.0)
        println(
            "DYNAMIC_ENTITY_INSTANCING_BENCHMARK: draws=$unbatchedDrawsPerFrame->$instancedDrawsPerFrame " +
                "(${String.format("%.2f", drawCallReduction * 100)}%), " +
                "vaoStateChanges=$unbatchedVaoBindsPerFrame->$instancedVaoBindsPerFrame " +
                "(${String.format("%.2f", vaoBindReduction * 100)}%), " +
                "avgPackTimeUs=${String.format("%.2f", avgMicros)}",
        )
    }

    @Test
    fun collectFrame_includeSiloFalse_omitsPrimitiveSiloWhileKeepingOtherEntities() {
        val builder = DynamicEntityBatchBuilder()
        val skin = SiloSkin.entries.first()
        val depot = FuelDepot(id = 1, x = 8f, y = 0f, z = -14f, pulsePhase = 0.5f)

        builder.collectFrame(
            selectedShip = DefenseShip.VALKYRIE_GUNSHIP,
            selectedSkin = skin,
            modularBaseState = ModularBaseState(),
            siloRecoil = 0f,
            leftTurretYaw = 0f,
            rightTurretYaw = 0f,
            worldTime = 1f,
            reducedMotionEnabled = false,
            enemies = emptyList(),
            fuelDepots = listOf(depot),
            supplyPods = emptyList(),
            missiles = emptyList(),
            meteors = emptyList(),
            includeSilo = true,
        )
        val countWithSilo = builder.totalInstanceCount()

        builder.collectFrame(
            selectedShip = DefenseShip.VALKYRIE_GUNSHIP,
            selectedSkin = skin,
            modularBaseState = ModularBaseState(),
            siloRecoil = 0f,
            leftTurretYaw = 0f,
            rightTurretYaw = 0f,
            worldTime = 1f,
            reducedMotionEnabled = false,
            enemies = emptyList(),
            fuelDepots = listOf(depot),
            supplyPods = emptyList(),
            missiles = emptyList(),
            meteors = emptyList(),
            includeSilo = false,
        )
        val countWithoutSilo = builder.totalInstanceCount()

        assertTrue("Expected non-empty depot instances when includeSilo = false", countWithoutSilo > 0)
        assertTrue(
            "Expected includeSilo = false ($countWithoutSilo) to omit silo instances compared to includeSilo = true ($countWithSilo)",
            countWithoutSilo < countWithSilo,
        )
    }
}
