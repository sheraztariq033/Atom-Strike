package com.example.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import com.example.render.PbrSurfaceMapGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class BattleMapAssetTest {
    @Test
    fun allBattleMaps_haveUniqueBannerGroundAndCliffDrawables() {
        val maps = BattleMap.entries
        assertEquals(10, maps.size)
        assertEquals(6, maps.count { it.isCity })

        val uniqueBanners = maps.map { it.bannerRes }.toSet()
        val uniqueGrounds = maps.map { it.groundTexRes }.toSet()
        val uniqueCliffs = maps.map { it.cliffTexRes }.toSet()

        assertEquals("Every BattleMap must have a unique bannerRes", maps.size, uniqueBanners.size)
        assertEquals("Every BattleMap must have a unique groundTexRes", maps.size, uniqueGrounds.size)
        assertEquals("Every BattleMap must have a unique cliffTexRes", maps.size, uniqueCliffs.size)
    }

    @Test
    fun allBattleMaps_haveExplicitWeatherBiomes() {
        assertEquals(WeatherBiome.TEMPERATE_URBAN, BattleMap.NEW_YORK.weatherBiome)
        assertEquals(WeatherBiome.HUMID_RAIN, BattleMap.TOKYO.weatherBiome)
        assertEquals(WeatherBiome.MARITIME_URBAN, BattleMap.LONDON.weatherBiome)
        assertEquals(WeatherBiome.HUMID_RAIN, BattleMap.PARIS.weatherBiome)
        assertEquals(WeatherBiome.ARID_DESERT, BattleMap.CAIRO.weatherBiome)
        assertEquals(WeatherBiome.ARCTIC_FROST, BattleMap.NEO_MOSCOW.weatherBiome)
        assertEquals(WeatherBiome.ARID_DESERT, BattleMap.RED_CANYON.weatherBiome)
        assertEquals(WeatherBiome.ARCTIC_FROST, BattleMap.GLACIER_OUTPOST.weatherBiome)
        assertEquals(WeatherBiome.VOLCANIC, BattleMap.OBSIDIAN_CALDERA.weatherBiome)
        assertEquals(WeatherBiome.HUMID_RAIN, BattleMap.EMERALD_WASTELAND.weatherBiome)
    }

    @Test
    fun legacySavedCityNames_migrateCleanly() {
        assertEquals(BattleMap.TOKYO, BattleMap.fromSavedNameOrNull("NEO_TOKYO"))
        assertEquals(BattleMap.NEW_YORK, BattleMap.fromSavedNameOrNull("SOLAR_CITADEL"))
        assertEquals(BattleMap.LONDON, BattleMap.fromSavedNameOrNull("IRON_METROPOLIS"))
        assertEquals(BattleMap.PARIS, BattleMap.fromSavedNameOrNull("NEON_MEGACITY"))
        assertNull(BattleMap.fromSavedNameOrNull("NON_EXISTENT_MAP"))
        assertEquals(BattleMap.NEW_YORK, BattleMap.fromSavedName("NON_EXISTENT_MAP"))
    }

    @Test
    fun cityWebPAssets_decodeWithinCapsAndGeneratePbrSurfaceMaps() {
        val resources = ApplicationProvider.getApplicationContext<android.content.Context>().resources
        val cities = BattleMap.entries.filter { it.isCity }
        assertEquals(6, cities.size)

        for (city in cities) {
            val bannerOpts =
                BitmapFactory.Options().apply {
                    inScaled = false
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
            val bannerBmp = BitmapFactory.decodeResource(resources, city.bannerRes, bannerOpts)
            assertNotNull("Banner bitmap failed to decode for $city", bannerBmp)
            val maxBannerDim = maxOf(bannerBmp.width, bannerBmp.height)
            assertTrue(
                "Banner for $city exceeds 720px cap: ${bannerBmp.width}x${bannerBmp.height}",
                maxBannerDim <= 720 && bannerBmp.width > 0 && bannerBmp.height > 0,
            )
            bannerBmp.recycle()

            for ((label, texRes) in listOf("ground" to city.groundTexRes, "cliff" to city.cliffTexRes)) {
                val texOpts =
                    BitmapFactory.Options().apply {
                        inScaled = false
                        inPreferredConfig = Bitmap.Config.RGB_565
                    }
                val texBmp = BitmapFactory.decodeResource(resources, texRes, texOpts)
                assertNotNull("Terrain $label bitmap failed to decode for $city", texBmp)
                assertEquals("Terrain $label width for $city must be 512px", 512, texBmp.width)
                assertEquals("Terrain $label height for $city must be 512px", 512, texBmp.height)

                val surfaceBmp = PbrSurfaceMapGenerator.generateSurfaceBitmap(texBmp)
                assertEquals(256, surfaceBmp.width)
                assertEquals(256, surfaceBmp.height)
                surfaceBmp.recycle()
                texBmp.recycle()
            }
        }
    }
}
