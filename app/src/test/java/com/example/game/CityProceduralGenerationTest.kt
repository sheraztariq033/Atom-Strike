package com.example.game

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.audio.ProceduralSoundEngine
import com.example.data.BattleMap
import com.example.data.DifficultyMode
import com.example.data.EnemyArchetype
import com.example.data.SiloSkin
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CityProceduralGenerationTest {
    private lateinit var soundEngine: ProceduralSoundEngine
    private lateinit var simulation: GameSimulation

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        soundEngine =
            ProceduralSoundEngine(context).apply {
                sfxEnabled = false
                hapticsEnabled = false
            }
        simulation = GameSimulation(soundEngine)
    }

    @After
    fun tearDown() {
        simulation.listener = null
        soundEngine.release()
    }

    @Test
    fun battleMap_exposesSixRealWorldCitiesAndNoFictionalCityNames() {
        val cities = BattleMap.entries.filter { it.isCity }
        assertEquals(6, cities.size)
        assertEquals(
            setOf("NEW_YORK", "TOKYO", "LONDON", "PARIS", "CAIRO", "NEO_MOSCOW"),
            cities.map { it.name }.toSet(),
        )
        val allNames = BattleMap.entries.map { it.name }.toSet()
        for (legacy in listOf("NEO_TOKYO", "SOLAR_CITADEL", "IRON_METROPOLIS", "NEON_MEGACITY")) {
            assertFalse("Fictional city $legacy must not exist", legacy in allNames)
        }
    }

    @Test
    fun legacySavedMapNames_migrateToRealWorldCities() {
        assertEquals(BattleMap.TOKYO, BattleMap.fromSavedName("NEO_TOKYO"))
        assertEquals(BattleMap.NEW_YORK, BattleMap.fromSavedName("SOLAR_CITADEL"))
        assertEquals(BattleMap.LONDON, BattleMap.fromSavedName("IRON_METROPOLIS"))
        assertEquals(BattleMap.PARIS, BattleMap.fromSavedName("NEON_MEGACITY"))
        assertEquals(BattleMap.NEW_YORK, BattleMap.fromSavedName("UNKNOWN_CITY"))
        assertEquals(BattleMap.GLACIER_OUTPOST, BattleMap.fromSavedName("GLACIER_OUTPOST"))
    }

    @Test
    fun terrainHeightfield_preservesFlatSiloPadAcrossAllCitiesAndSeeds() {
        val cities = BattleMap.entries.filter { it.isCity }
        val seeds = longArrayOf(0x84F2A9L, 0x123456L, 0xABCDEFL, 0x55AA33L)
        for (city in cities) {
            for (seed in seeds) {
                // Sample inside SILO_PAD_RADIUS * 0.72f (~4.46f) around (SILO_X, SILO_Z)
                for (dx in floatArrayOf(-3.0f, 0f, 3.0f)) {
                    for (dz in floatArrayOf(-3.0f, 0f, 3.0f)) {
                        val x = TerrainHeightfield.SILO_X + dx
                        val z = TerrainHeightfield.SILO_Z + dz
                        val dist = sqrt(dx * dx + dz * dz)
                        if (dist <= TerrainHeightfield.SILO_PAD_RADIUS * 0.70f) {
                            val h = TerrainHeightfield.getHeight(x, z, city, seed)
                            assertEquals(
                                "Silo pad must remain flat for $city seed=$seed at ($x,$z)",
                                0f,
                                h,
                                0.0001f,
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun cityGeneration_isDeterministicForSameMapAndSeed() {
        val cities = BattleMap.entries.filter { it.isCity }
        val seed = 0x77C1E2L
        for (city in cities) {
            val propsA = CityLayoutGenerator.generate(city, seed)
            val propsB = CityLayoutGenerator.generate(city, seed)
            assertEquals(propsA.size, propsB.size)
            for (i in propsA.indices) {
                assertEquals(propsA[i].kind, propsB[i].kind)
                assertEquals(propsA[i].x, propsB[i].x, 0.0001f)
                assertEquals(propsA[i].y, propsB[i].y, 0.0001f)
                assertEquals(propsA[i].z, propsB[i].z, 0.0001f)
                assertEquals(propsA[i].scaleX, propsB[i].scaleX, 0.0001f)
                assertEquals(propsA[i].scaleY, propsB[i].scaleY, 0.0001f)
            }
        }
    }

    @Test
    fun eachRealWorldCity_placesItsRecognizableLandmarkAndKeepsCorridorClear() {
        val expectedLandmarks =
            mapOf(
                BattleMap.NEW_YORK to PropKind.EMPIRE_SPIRE,
                BattleMap.TOKYO to PropKind.TOKYO_TOWER,
                BattleMap.LONDON to PropKind.BIG_BEN_TOWER,
                BattleMap.PARIS to PropKind.EIFFEL_TOWER,
            )
        val solidKinds =
            setOf(
                PropKind.SKYSCRAPER,
                PropKind.INDUSTRIAL_STACK,
                PropKind.EMPIRE_SPIRE,
                PropKind.TOKYO_TOWER,
                PropKind.BIG_BEN_TOWER,
                PropKind.EIFFEL_TOWER,
            )
        val seeds = longArrayOf(0x84F2A9L, 0x001122L, 0xCAFE42L, 0x998877L)

        for ((city, landmarkKind) in expectedLandmarks) {
            for (seed in seeds) {
                val props = CityLayoutGenerator.generate(city, seed)
                assertTrue(
                    "$city must include landmark $landmarkKind for seed=$seed",
                    props.any { it.kind == landmarkKind },
                )
                for (prop in props) {
                    if (prop.kind in solidKinds && prop.z > CityLayoutGenerator.NORTH_VISTA_MAX_Z) {
                        val innerEdgeX = abs(prop.x) - prop.scaleX * 0.5f
                        assertTrue(
                            "Solid prop ${prop.kind} at x=${prop.x}, z=${prop.z} clipped corridor in $city",
                            innerEdgeX >= CityLayoutGenerator.CORRIDOR_HALF_WIDTH,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun consecutiveRuns_withAutoRandomizeEnabled_rollNewSeedAndRebuildTerrainAndProps() {
        simulation.selectMap(BattleMap.NEW_YORK)
        simulation.setAutoRandomizeDistrict(true)
        simulation.drainPendingCommands()

        simulation.startNewRun()
        simulation.drainPendingCommands()
        val seed1 = simulation.activeSeed
        val props1 = simulation.canyonProps.map { Triple(it.x, it.y, it.z) }
        val heights1 = sampleTerrainGrid(BattleMap.NEW_YORK, seed1)

        simulation.startNewRun()
        simulation.drainPendingCommands()
        val seed2 = simulation.activeSeed
        val props2 = simulation.canyonProps.map { Triple(it.x, it.y, it.z) }
        val heights2 = sampleTerrainGrid(BattleMap.NEW_YORK, seed2)

        assertNotEquals("Consecutive runs must produce distinct activeSeed values", seed1, seed2)
        assertNotEquals("Consecutive runs must produce distinct canyonProps coordinates", props1, props2)
        assertNotEquals("Consecutive runs must produce distinct terrain height samples", heights1, heights2)
    }

    @Test
    fun deployWithAutoRandomizeOff_preservesDisplayedSeed() {
        simulation.selectMap(BattleMap.LONDON)
        simulation.setDistrictSeed(0x42BEEFL)
        simulation.setAutoRandomizeDistrict(false)
        simulation.drainPendingCommands()

        val expectedSeed = simulation.activeSeed
        val expectedProps = simulation.canyonProps.map { Triple(it.x, it.y, it.z) }

        simulation.startNewRun()
        simulation.drainPendingCommands()

        assertEquals(expectedSeed, simulation.activeSeed)
        assertEquals(expectedProps, simulation.canyonProps.map { Triple(it.x, it.y, it.z) })
    }

    @Test
    fun rerollDistrict_updatesSeedAndPropsImmediately() {
        simulation.selectMap(BattleMap.PARIS)
        simulation.setDistrictSeed(0x112233L)
        simulation.drainPendingCommands()
        val beforeSeed = simulation.activeSeed
        val beforeProps = simulation.canyonProps.map { Triple(it.x, it.y, it.z) }

        simulation.rerollDistrict()
        simulation.drainPendingCommands()

        assertNotEquals(beforeSeed, simulation.activeSeed)
        assertNotEquals(beforeProps, simulation.canyonProps.map { Triple(it.x, it.y, it.z) })
    }

    @Test
    fun nonCityMaps_generateSharedRadarTowersBiomePropsAndTerrainHeights() {
        val expectedCounts =
            mapOf(
                BattleMap.GLACIER_OUTPOST to mapOf(PropKind.RADAR_TOWER to 2, PropKind.CRYSTAL_SPIRE to 10),
                BattleMap.OBSIDIAN_CALDERA to mapOf(PropKind.RADAR_TOWER to 2, PropKind.LAVA_VENT to 6, PropKind.BOULDER to 4),
                BattleMap.EMERALD_WASTELAND to mapOf(PropKind.RADAR_TOWER to 2, PropKind.ANCIENT_RUIN to 7, PropKind.BOULDER to 3),
                BattleMap.RED_CANYON to mapOf(PropKind.RADAR_TOWER to 2, PropKind.BOULDER to 12),
            )

        for ((map, expectedKindCounts) in expectedCounts) {
            simulation.selectMap(map)
            simulation.drainPendingCommands()
            val props = simulation.canyonProps
            val actualKindCounts = props.groupingBy { it.kind }.eachCount()
            assertEquals("Unexpected prop kind counts for $map", expectedKindCounts, actualKindCounts)

            assertEquals("First prop must be left radar tower for $map", PropKind.RADAR_TOWER, props[0].kind)
            assertEquals(-14.8f, props[0].x, 0.0001f)
            assertEquals(9.5f, props[0].z, 0.0001f)
            assertEquals("Second prop must be right radar tower for $map", PropKind.RADAR_TOWER, props[1].kind)
            assertEquals(14.5f, props[1].x, 0.0001f)
            assertEquals(5.2f, props[1].z, 0.0001f)

            val seed = simulation.activeSeed
            for (prop in props) {
                val expectedY = TerrainHeightfield.getHeight(prop.x, prop.z, map, seed)
                assertEquals(
                    "Prop ${prop.kind} at (${prop.x}, ${prop.z}) must sit on terrain in $map",
                    expectedY,
                    prop.y,
                    0.0001f,
                )
            }
        }
    }

    @Test
    fun terrainHeightfield_cachedSeedParamsMatchUncachedReferenceAcrossCitiesAndSeedSwitches() {
        val cities = BattleMap.entries.filter { it.isCity }
        val seeds = longArrayOf(TerrainHeightfield.DEFAULT_SEED, 0x123456L, 0xABCDEFL, 0x55AA33L, 0x000001L)
        val xs = floatArrayOf(-38.5f, -25.2f, -14.8f, -3.1f, 0f, 6.4f, 15.1f, 27.3f, 36.8f)
        val zs = floatArrayOf(-54.0f, -38.2f, -21.5f, -8.0f, 5.2f, 14.5f, 22.0f)

        // Sequential per-seed queries (cache hits) and interleaved seed switches (cache misses)
        for (city in cities) {
            for (x in xs) {
                for (z in zs) {
                    for (seed in seeds) {
                        val actual = TerrainHeightfield.getHeight(x, z, city, seed)
                        val expected = referenceUncachedCityHeight(x, z, city, seed)
                        assertEquals(
                            "Mismatch for $city seed=$seed at ($x,$z)",
                            expected.toRawBits(),
                            actual.toRawBits(),
                        )
                    }
                }
            }
        }
    }

    @Test
    fun terrainHeightfield_raycastIsBitIdenticalAcrossCityMapsAndSeeds() {
        val prevMap = TerrainHeightfield.activeMap
        val prevSeed = TerrainHeightfield.activeSeed
        try {
            val cities = BattleMap.entries.filter { it.isCity }
            val seeds = longArrayOf(TerrainHeightfield.DEFAULT_SEED, 0x77C1E2L, 0x42BEEFL)
            val rays =
                arrayOf(
                    floatArrayOf(0f, 16.2f, 26.8f, 0f, -0.45f, -0.89302856f),
                    floatArrayOf(0f, 16.2f, 26.8f, -0.35f, -0.38f, -0.8562126f),
                    floatArrayOf(0f, 16.2f, 26.8f, 0.40f, -0.25f, -0.8817596f),
                    floatArrayOf(0f, 16.2f, 26.8f, 0.15f, 0.22f, -0.9638725f),
                )
            val actualHit = FloatArray(3)
            val expectedHit = FloatArray(3)
            for (city in cities) {
                for (seed in seeds) {
                    TerrainHeightfield.activeMap = city
                    TerrainHeightfield.activeSeed = seed
                    for (ray in rays) {
                        val okActual =
                            TerrainHeightfield.raycast(
                                ray[0],
                                ray[1],
                                ray[2],
                                ray[3],
                                ray[4],
                                ray[5],
                                actualHit,
                            )
                        val okExpected =
                            referenceUncachedRaycast(
                                ray[0],
                                ray[1],
                                ray[2],
                                ray[3],
                                ray[4],
                                ray[5],
                                city,
                                seed,
                                expectedHit,
                            )
                        assertEquals(okExpected, okActual)
                        for (i in 0..2) {
                            assertEquals(
                                "Raycast hit[$i] mismatch for $city seed=$seed",
                                expectedHit[i].toRawBits(),
                                actualHit[i].toRawBits(),
                            )
                        }
                    }
                }
            }
        } finally {
            TerrainHeightfield.activeMap = prevMap
            TerrainHeightfield.activeSeed = prevSeed
        }
    }

    @Test
    fun stationaryEnemies_reuseGroundYAndAerialHoverDroneTracksHeightfield() {
        simulation.selectMap(BattleMap.TOKYO)
        simulation.setDistrictSeed(0x334455L)
        simulation.setAutoRandomizeDistrict(false)
        simulation.drainPendingCommands()
        simulation.startNewRun()
        simulation.drainPendingCommands()

        // Complete raid intro if active so phase reaches PLAYING
        repeat(350) {
            if (simulation.phase == GamePhase.PLAYING) return@repeat
            simulation.step(0.02f)
        }
        assertEquals(GamePhase.PLAYING, simulation.phase)

        simulation.enemies.clear()
        val mortarX = -14.5f
        val mortarZ = TerrainHeightfield.SILO_Z - 8.0f
        val mortarGroundH = TerrainHeightfield.getHeight(mortarX, mortarZ)
        assertNotEquals(0f, mortarGroundH, 0.0001f)
        val mortar =
            EnemyUnit(
                id = 9001,
                archetype = EnemyArchetype.MORTAR,
                x = mortarX,
                y = mortarGroundH,
                z = mortarZ,
                groundY = mortarGroundH,
                hp = 500f,
                maxHp = 500f,
                attackCooldown = 10f,
            )

        val ironX = 5.5f
        val ironZ = TerrainHeightfield.SILO_Z - 4.0f
        val ironGroundH = TerrainHeightfield.getHeight(ironX, ironZ)
        val ironclad =
            EnemyUnit(
                id = 9002,
                archetype = EnemyArchetype.IRONCLAD,
                x = ironX,
                y = ironGroundH,
                z = ironZ,
                groundY = ironGroundH,
                hp = 500f,
                maxHp = 500f,
                attackCooldown = 10f,
            )

        val droneX = 10.5f
        val droneZ = TerrainHeightfield.SILO_Z - 6.0f
        val droneGroundH = TerrainHeightfield.getHeight(droneX, droneZ)
        val drone =
            EnemyUnit(
                id = 9003,
                archetype = EnemyArchetype.HOVER_DRONE,
                x = droneX,
                y = droneGroundH + 5.8f,
                z = droneZ,
                groundY = droneGroundH,
                hp = 500f,
                maxHp = 500f,
                attackCooldown = 10f,
            )

        simulation.enemies.add(mortar)
        simulation.enemies.add(ironclad)
        simulation.enemies.add(drone)

        repeat(10) {
            simulation.step(0.016f)
            assertEquals(mortarX, mortar.x, 0f)
            assertEquals(mortarZ, mortar.z, 0f)
            assertEquals(mortarGroundH.toRawBits(), mortar.groundY.toRawBits())
            assertEquals(mortarGroundH.toRawBits(), mortar.y.toRawBits())

            assertEquals(ironX, ironclad.x, 0f)
            assertEquals(ironZ, ironclad.z, 0f)
            assertEquals(ironGroundH.toRawBits(), ironclad.groundY.toRawBits())
            assertEquals(ironGroundH.toRawBits(), ironclad.y.toRawBits())

            val expectedDroneGround = TerrainHeightfield.getHeight(drone.x, drone.z)
            assertEquals(expectedDroneGround.toRawBits(), drone.groundY.toRawBits())
            val expectedDroneY = expectedDroneGround + 5.8f + sin(simulation.worldTime * 3.1f + drone.id) * 0.8f
            assertEquals(expectedDroneY.toRawBits(), drone.y.toRawBits())
        }
    }

    private fun referenceSeedUnit(
        seed: Long,
        slot: Int,
    ): Float {
        var h = seed xor (slot.toLong() * 0x9E3779B97F4A7C15UL.toLong())
        h = (h xor (h ushr 30)) * -0x40a7b892e31b1a47L
        h = (h xor (h ushr 27)) * -0x6b2fb644ecceee15L
        h = h xor (h ushr 31)
        return ((h ushr 40) and 0xFFFFFFL).toFloat() / 16777216f
    }

    private fun referenceUncachedCityHeight(
        x: Float,
        z: Float,
        map: BattleMap,
        seed: Long,
    ): Float {
        val absX = abs(x)
        val s0 = referenceSeedUnit(seed, 0)
        val s1 = referenceSeedUnit(seed, 1)
        val s2 = referenceSeedUnit(seed, 2)
        val s3 = referenceSeedUnit(seed, 3)
        val rawCityH =
            when (map) {
                BattleMap.NEW_YORK -> {
                    val avenueHalf = 13.7f + s0 * 0.9f
                    val curbStep = TerrainHeightfield.smoothStep(avenueHalf, avenueHalf + 1.4f, absX) * (0.55f + s1 * 0.25f)
                    val crossStreetPhase = s2 * 6.2831855f
                    val crossRipple =
                        0.14f * sin(z * (0.22f + s3 * 0.08f) + crossStreetPhase) *
                            (1f - TerrainHeightfield.smoothStep(13.5f, 17.0f, absX))
                    val blockTier1 =
                        TerrainHeightfield.smoothStep(23.5f + s1 * 1.5f, 26.8f + s1 * 1.5f, absX) * (2.1f + s2 * 0.8f)
                    val blockTier2 = TerrainHeightfield.smoothStep(32.5f, 36.2f, absX) * (2.8f + s3 * 1.1f)
                    val northPlateau = TerrainHeightfield.smoothStep(45.5f, 53.5f, -z) * (2.6f + s0 * 1.0f)
                    val roadCrown = 0.09f * cos((x / avenueHalf).coerceIn(-1.5f, 1.5f))
                    roadCrown + crossRipple + curbStep + blockTier1 + blockTier2 + northPlateau
                }

                BattleMap.TOKYO -> {
                    val curveShift = (1.1f + s0 * 0.9f) * sin(z * (0.075f + s1 * 0.03f) + s2 * 6.2831855f)
                    val laneDist = abs(x - curveShift)
                    val curbStep = TerrainHeightfield.smoothStep(13.4f, 15.0f, laneDist) * (0.68f + s2 * 0.28f)
                    val wardTerrace1 = TerrainHeightfield.smoothStep(21.5f, 24.8f, laneDist) * (2.4f + s0 * 1.0f)
                    val wardTerrace2 = TerrainHeightfield.smoothStep(30.5f, 34.5f, laneDist) * (3.4f + s3 * 1.2f)
                    val baySlope = TerrainHeightfield.smoothStep(43.0f, 52.5f, -z) * (3.1f + s1 * 1.1f)
                    val expresswayCrown =
                        0.12f * cos((laneDist / 13.5f).coerceIn(0f, 1.5f)) +
                            0.11f * sin(z * 0.19f + s3 * 6.2831855f) * TerrainHeightfield.smoothStep(13.0f, 22.0f, laneDist)
                    expresswayCrown + curbStep + wardTerrace1 + wardTerrace2 + baySlope
                }

                BattleMap.LONDON -> {
                    val quayWidth = 14.2f + s0 * 0.8f
                    val lowerQuay = TerrainHeightfield.smoothStep(quayWidth, quayWidth + 1.5f, absX) * (0.78f + s1 * 0.26f)
                    val upperEmbankment = TerrainHeightfield.smoothStep(24.0f, 27.5f, absX) * (2.3f + s2 * 0.9f)
                    val cityRise = TerrainHeightfield.smoothStep(33.5f, 37.5f, absX) * (2.6f + s0 * 0.9f)
                    val bridgeApproachZ = -18.0f - s3 * 14.0f
                    val bridgeSwell =
                        (0.32f + s1 * 0.18f) *
                            exp(-(((z - bridgeApproachZ) * (z - bridgeApproachZ)) / 85.0f)) *
                            TerrainHeightfield.smoothStep(11.0f, 16.5f, absX)
                    val northBank = TerrainHeightfield.smoothStep(46.5f, 54.5f, -z) * (2.9f + s2 * 0.8f)
                    val riverCrown = -0.08f * cos((x / quayWidth).coerceIn(-1.5f, 1.5f))
                    riverCrown + lowerQuay + upperEmbankment + cityRise + bridgeSwell + northBank
                }

                BattleMap.PARIS -> {
                    val boulevardHalf = 14.0f + s0 * 0.7f
                    val balustrade =
                        TerrainHeightfield.smoothStep(boulevardHalf, boulevardHalf + 1.6f, absX) * (0.52f + s2 * 0.22f)
                    val plazaZ = -12.0f - s1 * 18.0f
                    val radialPlaza =
                        (0.45f + s3 * 0.28f) *
                            exp(-(((z - plazaZ) * (z - plazaZ)) / 110.0f)) *
                            TerrainHeightfield.smoothStep(14.5f, 22.0f, absX)
                    val haussmannBlock = TerrainHeightfield.smoothStep(25.0f, 28.5f, absX) * (1.85f + s0 * 0.75f)
                    val outerTerrace = TerrainHeightfield.smoothStep(34.0f, 38.0f, absX) * (2.4f + s1 * 0.9f)
                    val champDeMars = TerrainHeightfield.smoothStep(44.5f, 53.0f, -z) * (3.2f + s3 * 0.9f)
                    val promenadeCrown = 0.11f * cos((x / boulevardHalf).coerceIn(-1.5f, 1.5f))
                    promenadeCrown + balustrade + radialPlaza + haussmannBlock + outerTerrace + champDeMars
                }

                BattleMap.CAIRO -> {
                    val causewayHalf = 13.8f + s0 * 0.9f
                    val zigguratCurb =
                        TerrainHeightfield.smoothStep(causewayHalf, causewayHalf + 1.5f, absX) * (0.64f + s1 * 0.26f)
                    val obeliskPlazaZ = -14.0f - s2 * 16.0f
                    val obeliskPlinth =
                        (0.42f + s3 * 0.26f) *
                            exp(-(((z - obeliskPlazaZ) * (z - obeliskPlazaZ)) / 95.0f)) *
                            TerrainHeightfield.smoothStep(12.5f, 19.5f, absX)
                    val zigguratTier1 =
                        TerrainHeightfield.smoothStep(22.5f + s2 * 1.4f, 26.0f + s2 * 1.4f, absX) * (2.25f + s0 * 0.85f)
                    val zigguratTier2 = TerrainHeightfield.smoothStep(31.5f, 35.5f, absX) * (2.95f + s1 * 1.05f)
                    val pyramidPlateau = TerrainHeightfield.smoothStep(44.0f, 52.5f, -z) * (3.15f + s3 * 0.95f)
                    val sandstoneCrown =
                        0.10f * cos((x / causewayHalf).coerceIn(-1.5f, 1.5f)) +
                            0.09f * sin(z * (0.18f + s0 * 0.06f) + s1 * 6.2831855f) *
                            (1f - TerrainHeightfield.smoothStep(13.0f, 17.5f, absX))
                    sandstoneCrown + zigguratCurb + obeliskPlinth + zigguratTier1 + zigguratTier2 + pyramidPlateau
                }

                BattleMap.NEO_MOSCOW -> {
                    val railCorridorHalf = 13.6f + s0 * 0.85f
                    val bastionWall1 =
                        TerrainHeightfield.smoothStep(railCorridorHalf, railCorridorHalf + 1.35f, absX) * (0.76f + s2 * 0.28f)
                    val railCrossZ = -16.0f - s1 * 15.0f
                    val railEmbankment =
                        (0.38f + s0 * 0.22f) *
                            exp(-(((z - railCrossZ) * (z - railCrossZ)) / 80.0f)) *
                            TerrainHeightfield.smoothStep(11.5f, 17.0f, absX)
                    val fortressTier1 =
                        TerrainHeightfield.smoothStep(22.0f + s3 * 1.4f, 25.5f + s3 * 1.4f, absX) * (2.45f + s1 * 0.90f)
                    val fortressTier2 = TerrainHeightfield.smoothStep(31.0f, 35.0f, absX) * (3.25f + s2 * 1.10f)
                    val citadelNorthWall = TerrainHeightfield.smoothStep(45.0f, 53.5f, -z) * (3.30f + s0 * 1.05f)
                    val frostTrench =
                        -0.09f * cos((x / railCorridorHalf).coerceIn(-1.5f, 1.5f)) +
                            0.08f * cos(z * (0.20f + s3 * 0.07f) + s2 * 6.2831855f) *
                            TerrainHeightfield.smoothStep(12.5f, 20.0f, absX)
                    frostTrench + bastionWall1 + railEmbankment + fortressTier1 + fortressTier2 + citadelNorthWall
                }

                else -> {
                    val sidewalkStep = TerrainHeightfield.smoothStep(14.0f, 15.6f, absX) * 0.58f
                    val outerBlock =
                        TerrainHeightfield.smoothStep(24.5f, 27.5f, absX) * 2.2f +
                            TerrainHeightfield.smoothStep(33.0f, 36.5f, absX) * 3.0f
                    val northShelf = TerrainHeightfield.smoothStep(46.0f, 54.0f, -z) * 2.8f
                    val roadCrown = 0.08f * cos((x / 14f).coerceIn(-1.5f, 1.5f))
                    roadCrown + sidewalkStep + outerBlock + northShelf
                }
            }
        val dx = x - TerrainHeightfield.SILO_X
        val dz = z - TerrainHeightfield.SILO_Z
        val dist = sqrt(dx * dx + dz * dz)
        val padBlend =
            TerrainHeightfield.smoothStep(
                TerrainHeightfield.SILO_PAD_RADIUS * 0.72f,
                TerrainHeightfield.SILO_PAD_RADIUS * 1.45f,
                dist,
            )
        return rawCityH * padBlend
    }

    private fun referenceUncachedRaycast(
        ox: Float,
        oy: Float,
        oz: Float,
        dx: Float,
        dy: Float,
        dz: Float,
        map: BattleMap,
        seed: Long,
        outHit: FloatArray,
    ): Boolean {
        var prevT = 1f
        var prevDiff = (oy + dy * prevT) - referenceUncachedCityHeight(ox + dx * prevT, oz + dz * prevT, map, seed)
        val maxT = 115f
        val step = 1.15f
        var t = prevT + step
        while (t <= maxT) {
            val px = ox + dx * t
            val py = oy + dy * t
            val pz = oz + dz * t
            val diff = py - referenceUncachedCityHeight(px, pz, map, seed)
            if (diff <= 0f && prevDiff >= 0f) {
                var lo = prevT
                var hi = t
                repeat(7) {
                    val mid = (lo + hi) * 0.5f
                    val mx = ox + dx * mid
                    val my = oy + dy * mid
                    val mz = oz + dz * mid
                    if (my - referenceUncachedCityHeight(mx, mz, map, seed) > 0f) lo = mid else hi = mid
                }
                val finalT = (lo + hi) * 0.5f
                val hx = (ox + dx * finalT).coerceIn(TerrainHeightfield.PLAYABLE_MIN_X - 4f, TerrainHeightfield.PLAYABLE_MAX_X + 4f)
                val hz = (oz + dz * finalT).coerceIn(TerrainHeightfield.PLAYABLE_MIN_Z, TerrainHeightfield.PLAYABLE_MAX_Z)
                outHit[0] = hx
                outHit[1] = referenceUncachedCityHeight(hx, hz, map, seed)
                outHit[2] = hz
                return true
            }
            prevT = t
            prevDiff = diff
            t += step
        }
        if (dy < -0.01f) {
            val pt = -oy / dy
            if (pt > 0f && pt < 140f) {
                val hx = (ox + dx * pt).coerceIn(TerrainHeightfield.PLAYABLE_MIN_X, TerrainHeightfield.PLAYABLE_MAX_X)
                val hz = (oz + dz * pt).coerceIn(TerrainHeightfield.PLAYABLE_MIN_Z, TerrainHeightfield.PLAYABLE_MAX_Z)
                outHit[0] = hx
                outHit[1] = referenceUncachedCityHeight(hx, hz, map, seed)
                outHit[2] = hz
                return true
            }
        }
        if (abs(dz) > 0.0001f) {
            val boundaryZ = if (dz < 0f) TerrainHeightfield.PLAYABLE_MIN_Z else TerrainHeightfield.PLAYABLE_MAX_Z
            val planeT = (boundaryZ - oz) / dz
            if (planeT > 0f) {
                val hx = (ox + dx * planeT).coerceIn(TerrainHeightfield.PLAYABLE_MIN_X, TerrainHeightfield.PLAYABLE_MAX_X)
                outHit[0] = hx
                outHit[1] = referenceUncachedCityHeight(hx, boundaryZ, map, seed)
                outHit[2] = boundaryZ
                return true
            }
        }
        val hx = (ox + dx * 60f).coerceIn(TerrainHeightfield.PLAYABLE_MIN_X, TerrainHeightfield.PLAYABLE_MAX_X)
        val hz = (oz + dz * 60f).coerceIn(TerrainHeightfield.PLAYABLE_MIN_Z, TerrainHeightfield.PLAYABLE_MAX_Z)
        outHit[0] = hx
        outHit[1] = referenceUncachedCityHeight(hx, hz, map, seed)
        outHit[2] = hz
        return true
    }

    @Test
    fun cairoAndNeoMoscow_produceDistinctSeededHeightsAndFlatSiloPad() {
        val seedA = 0x123456L
        val seedB = 0xFEDCBAL
        for (city in listOf(BattleMap.CAIRO, BattleMap.NEO_MOSCOW)) {
            assertEquals(
                "$city must have 0f height at (SILO_X, SILO_Z) for seedA",
                0f,
                TerrainHeightfield.getHeight(TerrainHeightfield.SILO_X, TerrainHeightfield.SILO_Z, city, seedA),
                0.0001f,
            )
            assertEquals(
                "$city must have 0f height at (SILO_X, SILO_Z) for seedB",
                0f,
                TerrainHeightfield.getHeight(TerrainHeightfield.SILO_X, TerrainHeightfield.SILO_Z, city, seedB),
                0.0001f,
            )

            val heightsA = sampleTerrainGrid(city, seedA)
            val heightsB = sampleTerrainGrid(city, seedB)
            assertNotEquals("$city heightfield must vary across district seeds", heightsA, heightsB)
            assertEquals("$city heightfield must be deterministic for the same seed", heightsA, sampleTerrainGrid(city, seedA))
        }

        // Verify CAIRO and NEO_MOSCOW have distinct urban terrain profiles for the same seed
        assertNotEquals(
            "CAIRO and NEO_MOSCOW should produce distinct heightfields for the same seed",
            sampleTerrainGrid(BattleMap.CAIRO, seedA),
            sampleTerrainGrid(BattleMap.NEO_MOSCOW, seedA),
        )
    }

    private fun sampleTerrainGrid(
        map: BattleMap,
        seed: Long,
    ): List<Float> {
        val out = mutableListOf<Float>()
        for (x in floatArrayOf(-34f, -26f, -15f, 0f, 15f, 26f, 34f)) {
            for (z in floatArrayOf(-50f, -32f, -18f, -4f)) {
                out.add(TerrainHeightfield.getHeight(x, z, map, seed))
            }
        }
        return out
    }
}
