package com.example.render

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLES30
import android.opengl.GLUtils
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.GraphicsRecoveryBanner
import com.example.audio.ProceduralSoundEngine
import com.example.data.BattleMap
import com.example.game.GameSimulation
import com.example.ui.GameViewModel
import com.example.ui.theme.AtomStrikeTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.nio.Buffer
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [ShadowGLES20::class, ShadowGLES30::class, ShadowGLUtils::class])
class RendererLifecycleAndShaderGuardTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var appContext: Application
    private lateinit var soundEngine: ProceduralSoundEngine
    private lateinit var simulation: GameSimulation

    @Before
    fun setUp() {
        ShadowGLES30.reset()
        ShadowGLUtils.reset()
        appContext = ApplicationProvider.getApplicationContext()
        soundEngine = ProceduralSoundEngine(appContext)
        simulation = GameSimulation(soundEngine)
    }

    @After
    fun tearDown() {
        soundEngine.release()
    }

    @Test
    fun switchingMaps20Times_releasesEveryReplacedTerrainMeshWithZeroLeakedHandles() {
        val renderer = AtomStrikeRenderer(appContext, simulation)
        try {
            initializeRendererToStage6(renderer)

            val baselineBuffers = ShadowGLES30.liveBuffers.size
            val baselineVaos = ShadowGLES30.liveVaos.size
            val maps = BattleMap.entries

            var currentIdx = maps.indexOf(simulation.selectedMap)
            repeat(20) {
                currentIdx = (currentIdx + 1) % maps.size
                simulation.selectMap(maps[currentIdx])
                renderer.onDrawFrame(null)
            }

            assertEquals(
                "Expected zero leaked VBO/IBO handles across 20 map switches",
                baselineBuffers,
                ShadowGLES30.liveBuffers.size,
            )
            assertEquals(
                "Expected zero leaked VAO handles across 20 map switches",
                baselineVaos,
                ShadowGLES30.liveVaos.size,
            )
            assertTrue(
                "Expected at least 40 deleted terrain buffer handles (VBO+IBO x 20)",
                ShadowGLES30.deletedBuffersCount >= 40,
            )
            assertTrue(
                "Expected at least 20 deleted terrain VAO handles",
                ShadowGLES30.deletedVaosCount >= 20,
            )
        } finally {
            renderer.dispose()
        }
    }

    @Test
    fun stalePendingTextureUploads_areRecycledAndNeverUploaded() {
        val renderer = AtomStrikeRenderer(appContext, simulation)
        try {
            initializeRendererToStage6(renderer)

            val currentCtxGen = getAtomicIntField(renderer, "contextGeneration").get()
            val currentMapGen = getAtomicIntField(renderer, "mapGeneration").get()
            // Wait for any async texture decodes submitted during stage initialization to finish
            // before draining the queue so a late decode cannot race with our controlled uploads.
            val decodeExecutor =
                AtomStrikeRenderer::class.java
                    .getDeclaredField("texDecodeExecutor")
                    .apply { isAccessible = true }
                    .get(renderer) as ExecutorService
            decodeExecutor.submit {}.get(5, TimeUnit.SECONDS)
            val queue = getPendingUploadQueue(renderer)
            // Clear any uploads that may have been queued by async decode
            while (true) {
                val item = queue.poll() ?: break
                val bmp =
                    item.javaClass
                        .getDeclaredField("bitmap")
                        .apply { isAccessible = true }
                        .get(item) as Bitmap
                bmp.recycle()
            }
            ShadowGLUtils.reset()

            val staleContextBmp = Bitmap.createBitmap(4, 4, Bitmap.Config.RGB_565)
            val staleMapBmp = Bitmap.createBitmap(4, 4, Bitmap.Config.RGB_565)
            val currentBmp = Bitmap.createBitmap(4, 4, Bitmap.Config.RGB_565)

            queue.offer(newPendingUpload(101, staleContextBmp, currentCtxGen - 1, currentMapGen))
            queue.offer(newPendingUpload(102, staleMapBmp, currentCtxGen, currentMapGen - 1))
            queue.offer(newPendingUpload(103, currentBmp, currentCtxGen, currentMapGen))

            renderer.onDrawFrame(null)

            assertTrue("Stale context-generation bitmap must be recycled", staleContextBmp.isRecycled)
            assertTrue("Stale map-generation bitmap must be recycled", staleMapBmp.isRecycled)
            assertTrue("Current bitmap must be recycled after upload", currentBmp.isRecycled)
            assertFalse("Stale context bitmap must never be uploaded", ShadowGLUtils.uploadedBitmaps.contains(staleContextBmp))
            assertFalse("Stale map bitmap must never be uploaded", ShadowGLUtils.uploadedBitmaps.contains(staleMapBmp))
            assertEquals("Only the current bitmap should be uploaded", listOf(103), ShadowGLUtils.uploadedTexIds)

            // Verify onSurfaceCreated increments contextGeneration and drains/recycles queued bitmaps
            val queuedBeforeRecreate = Bitmap.createBitmap(4, 4, Bitmap.Config.RGB_565)
            queue.offer(newPendingUpload(104, queuedBeforeRecreate, currentCtxGen, currentMapGen))
            renderer.onSurfaceCreated(null, null)

            assertEquals(currentCtxGen + 1, getAtomicIntField(renderer, "contextGeneration").get())
            assertTrue("Queued bitmap must be recycled on surface recreation", queuedBeforeRecreate.isRecycled)
            assertTrue("Queue must be empty after onSurfaceCreated", queue.isEmpty())
        } finally {
            renderer.dispose()
        }
    }

    @Test
    fun renderer_storesApplicationContext_andDisposeCleansUpSafely() {
        val fakeActivityContext =
            object : ContextWrapper(appContext) {
                override fun getApplicationContext(): Context = appContext
            }

        val renderer = AtomStrikeRenderer(fakeActivityContext, simulation)
        val storedAppContext =
            AtomStrikeRenderer::class.java
                .getDeclaredField("appContext")
                .apply { isAccessible = true }
                .get(renderer) as Context
        assertSame("Renderer must store applicationContext, not Activity context", appContext, storedAppContext)

        assertNotNull(simulation.screenProjector)
        assertNotNull(simulation.screenRaycaster)
        assertNotNull(simulation.screenRayUnprojector)

        val pendingBmp = Bitmap.createBitmap(4, 4, Bitmap.Config.RGB_565)
        getPendingUploadQueue(renderer).offer(newPendingUpload(201, pendingBmp, 1, 0))

        renderer.dispose()

        assertNull("dispose() must clear simulation.screenProjector", simulation.screenProjector)
        assertNull("dispose() must clear simulation.screenRaycaster", simulation.screenRaycaster)
        assertNull("dispose() must clear simulation.screenRayUnprojector", simulation.screenRayUnprojector)
        assertTrue("dispose() must recycle queued bitmaps", pendingBmp.isRecycled)

        val executor =
            AtomStrikeRenderer::class.java
                .getDeclaredField("texDecodeExecutor")
                .apply { isAccessible = true }
                .get(renderer) as ExecutorService
        assertTrue("dispose() must shut down texDecodeExecutor", executor.isShutdown)
    }

    @Test
    fun dispose_doesNotClearProjectorOwnedByNewerRenderer() {
        val renderer1 = AtomStrikeRenderer(appContext, simulation)
        val renderer2 = AtomStrikeRenderer(appContext, simulation)
        try {
            val projector2 = simulation.screenProjector
            assertNotNull(projector2)

            renderer1.dispose()

            assertSame(
                "Disposing an older renderer must not clear callbacks owned by a newer renderer",
                projector2,
                simulation.screenProjector,
            )
            assertNotNull(simulation.screenRaycaster)
            assertNotNull(simulation.screenRayUnprojector)
        } finally {
            renderer2.dispose()
        }
    }

    @Test
    fun gameViewModel_onCleared_clearsSimulationProjectorCallbacks() {
        val viewModel = GameViewModel(appContext)
        val renderer = AtomStrikeRenderer(appContext, viewModel.simulation)
        try {
            assertNotNull(viewModel.simulation.screenProjector)
            assertNotNull(viewModel.simulation.screenRaycaster)
            assertNotNull(viewModel.simulation.screenRayUnprojector)

            val onCleared = GameViewModel::class.java.getDeclaredMethod("onCleared")
            onCleared.isAccessible = true
            onCleared.invoke(viewModel)

            assertNull(viewModel.simulation.screenProjector)
            assertNull(viewModel.simulation.screenRaycaster)
            assertNull(viewModel.simulation.screenRayUnprojector)
        } finally {
            renderer.dispose()
        }
    }

    @Test
    fun glShaders_createProgram_deletesShaderHandlesOnCompileAndLinkFailure() {
        // 1. Vertex compile failure
        ShadowGLES30.reset()
        ShadowGLES30.failVertexCompile = true
        assertEquals(0, GlShaders.createProgram(GlShaders.SKY_VERTEX, GlShaders.SKY_FRAGMENT))
        assertTrue("No shader handles should leak on vertex compile failure", ShadowGLES30.liveShaders.isEmpty())
        assertTrue("No program should be created on vertex compile failure", ShadowGLES30.livePrograms.isEmpty())

        // 2. Fragment compile failure
        ShadowGLES30.reset()
        ShadowGLES30.failFragmentCompile = true
        assertEquals(0, GlShaders.createProgram(GlShaders.SKY_VERTEX, GlShaders.SKY_FRAGMENT))
        assertTrue("Vertex shader must be deleted on fragment compile failure", ShadowGLES30.liveShaders.isEmpty())
        assertTrue("No program should be created on fragment compile failure", ShadowGLES30.livePrograms.isEmpty())

        // 3. Program link failure
        ShadowGLES30.reset()
        ShadowGLES30.failAllLinks = true
        assertEquals(0, GlShaders.createProgram(GlShaders.SKY_VERTEX, GlShaders.SKY_FRAGMENT))
        assertTrue("Both shader handles must be deleted on link failure", ShadowGLES30.liveShaders.isEmpty())
        assertTrue("Failed program must be deleted on link failure", ShadowGLES30.livePrograms.isEmpty())
        assertEquals("Expected 2 deleted shader handles on link failure", 2, ShadowGLES30.deletedShadersCount)
    }

    @Test
    fun coreShaderLinkFailures_skipZeroProgramCallsAndNotifyOnce() {
        val coreShaderMarkers = listOf("uSkyZenith", "uGroundTex", "uArmorTex")
        for (marker in coreShaderMarkers) {
            ShadowGLES30.reset()
            ShadowGLES30.failLinkWhenSourceContains = marker

            var failureCallbacks = 0
            val renderer =
                AtomStrikeRenderer(appContext, simulation) {
                    failureCallbacks += 1
                }
            try {
                initializeRendererToStage6(renderer)
                // Run several regular render frames
                repeat(3) { renderer.onDrawFrame(null) }

                assertFalse(
                    "Renderer must never call glUseProgram(0) when $marker fails to link",
                    ShadowGLES30.useProgramCalls.contains(0),
                )
                assertFalse(
                    "Renderer must never query uniform locations on program 0 when $marker fails to link",
                    ShadowGLES30.getUniformLocationProgramCalls.contains(0),
                )
                assertEquals(
                    "Core shader failure callback should fire once for $marker",
                    1,
                    failureCallbacks,
                )
            } finally {
                renderer.dispose()
            }
        }
    }

    @Test
    fun graphicsRecoveryBanner_showsPlainCopyAndInvokesRetry() {
        var retried = false
        composeRule.setContent {
            AtomStrikeTheme {
                GraphicsRecoveryBanner(onRetry = { retried = true })
            }
        }

        composeRule.onNodeWithTag("graphics_recovery_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Display issue detected").assertIsDisplayed()
        composeRule
            .onNodeWithText("3D graphics couldn't load properly. Retry, switch to Safe Mode, or copy diagnostics.")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("graphics_recovery_retry_button").assertIsDisplayed().performClick()

        assertTrue("Clicking Retry must invoke onRetry callback", retried)
    }

    @Test
    fun instancedEntityShaderFailure_fallsBackCleanlyToUnbatchedPathWithoutCoreFailure() {
        val instancedShaderMarkers = listOf("aInstAlbedo", "in mat4 aInstModel")
        for (marker in instancedShaderMarkers) {
            ShadowGLES30.reset()
            ShadowGLES30.failLinkWhenSourceContains = marker

            var failureCallbacks = 0
            val renderer =
                AtomStrikeRenderer(appContext, simulation) {
                    failureCallbacks += 1
                }
            try {
                initializeRendererToStage6(renderer)
                assertFalse(
                    "Instanced dynamic entity path must be disabled when $marker fails to link",
                    renderer.isDynamicEntityInstancingAvailable(),
                )
                repeat(2) { renderer.onDrawFrame(null) }

                assertEquals(
                    "Optional instanced shader failure must not trigger core shader recovery banner",
                    0,
                    failureCallbacks,
                )
                assertFalse(
                    "Fallback path must never call glUseProgram(0)",
                    ShadowGLES30.useProgramCalls.contains(0),
                )
            } finally {
                renderer.dispose()
            }
        }
    }

    @Test
    fun dynamicEntityInstancing_releasesAllVaosAndVbosOnTeardownAndRecreatesOnSurfaceReset() {
        val renderer = AtomStrikeRenderer(appContext, simulation)
        try {
            initializeRendererToStage6(renderer)
            assertTrue("Instanced dynamic entity path should be active", renderer.isDynamicEntityInstancingAvailable())

            val vaosBeforeRelease = ShadowGLES30.liveVaos.size
            val buffersBeforeRelease = ShadowGLES30.liveBuffers.size

            renderer.releaseDynamicEntityInstancing()

            assertFalse("Instanced path should be inactive after teardown", renderer.isDynamicEntityInstancingAvailable())
            val expectedDeletedVaos =
                DynamicEntityBatchBuilder.BUCKET_COUNT + Model3dBatchBuilder.MODEL_COUNT * 2
            val expectedDeletedBuffers =
                DynamicEntityBatchBuilder.BUCKET_COUNT + Model3dBatchBuilder.MODEL_COUNT * 3
            assertEquals(
                "Teardown must delete all dynamic entity and 3D model instanced VAOs and mesh VAOs",
                vaosBeforeRelease - expectedDeletedVaos,
                ShadowGLES30.liveVaos.size,
            )
            assertEquals(
                "Teardown must delete all dynamic entity and 3D model instance VBOs and mesh VBOs/IBOs",
                buffersBeforeRelease - expectedDeletedBuffers,
                ShadowGLES30.liveBuffers.size,
            )

            // Surface recreation cleanly rebuilds instanced VAOs and VBOs
            initializeRendererToStage6(renderer)
            assertTrue(
                "Instanced dynamic entity path should be restored after surface recreation",
                renderer.isDynamicEntityInstancingAvailable(),
            )
            renderer.onDrawFrame(null)
        } finally {
            renderer.dispose()
        }
    }

    @Test
    fun hdrAndBloomPasses_invalidateUnusedAttachmentsInExactOrder() {
        val renderer = AtomStrikeRenderer(appContext, simulation)
        try {
            initializeRendererToStage6(renderer)

            assertTrue("Expected HDR pipeline to be ready when FBOs are complete", getBooleanField(renderer, "hdrReady"))
            val hdrFbo = getIntField(renderer, "hdrFbo")
            val bloomFboA = getIntField(renderer, "bloomFboA")
            val bloomFboB = getIntField(renderer, "bloomFboB")
            assertTrue("Expected valid offscreen HDR/bloom FBO handles", hdrFbo > 0 && bloomFboA > 0 && bloomFboB > 0)

            ShadowGLES30.invalidateFramebufferCalls.clear()
            ShadowGLES30.framebufferEvents.clear()

            renderer.onDrawFrame(null)

            val expectedCalls =
                listOf(
                    ShadowGLES30.InvalidateFramebufferCall(
                        boundFramebuffer = hdrFbo,
                        target = GLES30.GL_FRAMEBUFFER,
                        attachments = listOf(GLES30.GL_DEPTH_ATTACHMENT),
                    ),
                    ShadowGLES30.InvalidateFramebufferCall(
                        boundFramebuffer = bloomFboA,
                        target = GLES30.GL_FRAMEBUFFER,
                        attachments = listOf(GLES30.GL_COLOR_ATTACHMENT0),
                    ),
                    ShadowGLES30.InvalidateFramebufferCall(
                        boundFramebuffer = bloomFboB,
                        target = GLES30.GL_FRAMEBUFFER,
                        attachments = listOf(GLES30.GL_COLOR_ATTACHMENT0),
                    ),
                    ShadowGLES30.InvalidateFramebufferCall(
                        boundFramebuffer = bloomFboA,
                        target = GLES30.GL_FRAMEBUFFER,
                        attachments = listOf(GLES30.GL_COLOR_ATTACHMENT0),
                    ),
                    ShadowGLES30.InvalidateFramebufferCall(
                        boundFramebuffer = 0,
                        target = GLES30.GL_FRAMEBUFFER,
                        attachments = listOf(GLES30.GL_COLOR, GLES30.GL_DEPTH),
                    ),
                )

            assertEquals(
                "Expected exact HDR depth, 3 bloom color, and default FBO color+depth invalidations",
                expectedCalls,
                ShadowGLES30.invalidateFramebufferCalls,
            )

            assertFalse(
                "hdrFbo must never invalidate GL_COLOR_ATTACHMENT0 before composite pass finishes",
                ShadowGLES30.invalidateFramebufferCalls.any {
                    it.boundFramebuffer == hdrFbo && it.attachments.contains(GLES30.GL_COLOR_ATTACHMENT0)
                },
            )

            // Verify each invalidation happens in the exact bind -> invalidate -> draw order for the post passes
            val events = ShadowGLES30.framebufferEvents
            val hdrInvalidateIdx = events.indexOf("invalidate:$hdrFbo:${GLES30.GL_DEPTH_ATTACHMENT}")
            val pass1BindIdx = events.indexOf("bind:$bloomFboA")
            assertTrue("hdrFbo depth invalidation must occur before bloomFboA binds", hdrInvalidateIdx in 0 until pass1BindIdx)

            val postEvents = events.subList(pass1BindIdx, events.size)
            assertEquals(
                listOf(
                    "bind:$bloomFboA",
                    "invalidate:$bloomFboA:${GLES30.GL_COLOR_ATTACHMENT0}",
                    "drawArrays:$bloomFboA",
                    "bind:$bloomFboB",
                    "invalidate:$bloomFboB:${GLES30.GL_COLOR_ATTACHMENT0}",
                    "drawArrays:$bloomFboB",
                    "bind:$bloomFboA",
                    "invalidate:$bloomFboA:${GLES30.GL_COLOR_ATTACHMENT0}",
                    "drawArrays:$bloomFboA",
                    "bind:0",
                    "invalidate:0:${GLES30.GL_COLOR},${GLES30.GL_DEPTH}",
                    "drawArrays:0",
                ),
                postEvents,
            )
        } finally {
            renderer.dispose()
        }
    }

    @Test
    fun fallbackWithoutHdrFbo_skipsHdrAndBloomFramebufferInvalidation() {
        ShadowGLES30.framebufferStatus = GLES30.GL_FRAMEBUFFER_INCOMPLETE_ATTACHMENT
        val renderer = AtomStrikeRenderer(appContext, simulation)
        try {
            initializeRendererToStage6(renderer)

            assertFalse("Expected HDR pipeline to be disabled when FBO status is incomplete", getBooleanField(renderer, "hdrReady"))

            ShadowGLES30.invalidateFramebufferCalls.clear()
            renderer.onDrawFrame(null)

            assertTrue(
                "Expected zero glInvalidateFramebuffer calls when falling back to default framebuffer",
                ShadowGLES30.invalidateFramebufferCalls.isEmpty(),
            )
        } finally {
            renderer.dispose()
        }
    }

    @Test
    fun startupFrames_bindInlineToneMapOnDirectFramebufferZero() {
        val renderer = AtomStrikeRenderer(appContext, simulation)
        try {
            renderer.onSurfaceCreated(null, null)
            renderer.onSurfaceChanged(null, 1080, 1920)

            // Frame 0: initStage 0 -> 1 (clear only, no sky/terrain draw)
            ShadowGLES30.uniform1fHistory.clear()
            renderer.onDrawFrame(null)
            assertTrue(
                "No uApplyToneMap uniform should be bound on Stage 0",
                ShadowGLES30.uniform1fHistory.none { it.second == "uApplyToneMap" },
            )

            // Frame 1: initStage 1 -> 2 (compiles skyProg, draws sky to framebuffer 0)
            ShadowGLES30.uniform1fHistory.clear()
            renderer.onDrawFrame(null)
            val skyProg = getIntField(renderer, "skyProg")
            assertTrue("Expected skyProg to be created in Stage 1", skyProg != 0)
            assertEquals(
                "Startup sky pass must enable inline tone mapping",
                listOf(1.0f),
                toneMapValuesForProgram(skyProg),
            )

            // Frame 2: initStage 2 -> 3 (draws sky)
            ShadowGLES30.uniform1fHistory.clear()
            renderer.onDrawFrame(null)
            assertEquals(
                "Stage 2 startup sky pass must enable inline tone mapping",
                listOf(1.0f),
                toneMapValuesForProgram(skyProg),
            )

            // Frame 3: initStage 3 -> 4 (compiles terrainProg, draws sky and terrain to framebuffer 0)
            ShadowGLES30.uniform1fHistory.clear()
            renderer.onDrawFrame(null)
            val terrainProg = getIntField(renderer, "terrainProg")
            assertTrue("Expected terrainProg to be created in Stage 3", terrainProg != 0)
            assertEquals(
                "Stage 3 startup sky pass must enable inline tone mapping",
                listOf(1.0f),
                toneMapValuesForProgram(skyProg),
            )
            assertEquals(
                "Stage 3 startup terrain pass must enable inline tone mapping",
                listOf(1.0f),
                toneMapValuesForProgram(terrainProg),
            )
        } finally {
            renderer.dispose()
        }
    }

    @Test
    fun hdrFallbackFrame_bindsInlineToneMapOneForAllScenePrograms() {
        ShadowGLES30.framebufferComplete = false
        val renderer = AtomStrikeRenderer(appContext, simulation)
        try {
            initializeRendererToStage6(renderer)
            assertFalse("hdrReady must be false when float FBOs are incomplete", getBooleanField(renderer, "hdrReady"))

            val skyProg = getIntField(renderer, "skyProg")
            val terrainProg = getIntField(renderer, "terrainProg")
            val staticEntityProg = getIntField(renderer, "staticEntityProg")
            val entityProg = getIntField(renderer, "entityProg")
            val compositeProg = getIntField(renderer, "compositeProg")

            ShadowGLES30.uniform1fHistory.clear()
            ShadowGLES30.useProgramCalls.clear()
            renderer.onDrawFrame(null)

            assertEquals("Sky must apply inline tone mapping on HDR fallback", listOf(1.0f), toneMapValuesForProgram(skyProg))
            assertEquals("Terrain must apply inline tone mapping on HDR fallback", listOf(1.0f), toneMapValuesForProgram(terrainProg))
            assertEquals("Entities must apply inline tone mapping on HDR fallback", listOf(1.0f), toneMapValuesForProgram(entityProg))
            if (ShadowGLES30.useProgramCalls.contains(staticEntityProg)) {
                assertEquals(
                    "Static entities must apply inline tone mapping on HDR fallback",
                    listOf(1.0f),
                    toneMapValuesForProgram(staticEntityProg),
                )
            }
            assertFalse(
                "Composite pass must be skipped when hdrReady is false",
                ShadowGLES30.useProgramCalls.contains(compositeProg),
            )
        } finally {
            renderer.dispose()
        }
    }

    @Test
    fun activeHdrFrame_bindsInlineToneMapZeroAndTracksSurfaceResizeFallback() {
        ShadowGLES30.framebufferComplete = true
        val renderer = AtomStrikeRenderer(appContext, simulation)
        try {
            initializeRendererToStage6(renderer)
            assertTrue("hdrReady must be true when float FBOs are complete", getBooleanField(renderer, "hdrReady"))

            val skyProg = getIntField(renderer, "skyProg")
            val terrainProg = getIntField(renderer, "terrainProg")
            val staticEntityProg = getIntField(renderer, "staticEntityProg")
            val entityProg = getIntField(renderer, "entityProg")
            val compositeProg = getIntField(renderer, "compositeProg")

            ShadowGLES30.uniform1fHistory.clear()
            ShadowGLES30.useProgramCalls.clear()
            renderer.onDrawFrame(null)

            assertEquals("Sky must output linear HDR when HDR pipeline is active", listOf(0.0f), toneMapValuesForProgram(skyProg))
            assertEquals("Terrain must output linear HDR when HDR pipeline is active", listOf(0.0f), toneMapValuesForProgram(terrainProg))
            assertEquals("Entities must output linear HDR when HDR pipeline is active", listOf(0.0f), toneMapValuesForProgram(entityProg))
            if (ShadowGLES30.useProgramCalls.contains(staticEntityProg)) {
                assertEquals(
                    "Static entities must output linear HDR when HDR pipeline is active",
                    listOf(0.0f),
                    toneMapValuesForProgram(staticEntityProg),
                )
            }
            assertTrue(
                "Composite pass must run when HDR pipeline is active",
                ShadowGLES30.useProgramCalls.contains(compositeProg),
            )

            // Simulate surface resize where float FBO allocation fails and flips hdrReady to false
            ShadowGLES30.framebufferComplete = false
            renderer.onSurfaceChanged(null, 720, 1280)
            assertFalse("hdrReady must flip to false after incomplete FBO resize", getBooleanField(renderer, "hdrReady"))

            ShadowGLES30.uniform1fHistory.clear()
            ShadowGLES30.useProgramCalls.clear()
            renderer.onDrawFrame(null)

            assertEquals("Sky must switch to inline tone mapping after fallback resize", listOf(1.0f), toneMapValuesForProgram(skyProg))
            assertEquals(
                "Terrain must switch to inline tone mapping after fallback resize",
                listOf(1.0f),
                toneMapValuesForProgram(terrainProg),
            )
            assertEquals(
                "Entities must switch to inline tone mapping after fallback resize",
                listOf(1.0f),
                toneMapValuesForProgram(entityProg),
            )
            if (ShadowGLES30.useProgramCalls.contains(staticEntityProg)) {
                assertEquals(
                    "Static entities must switch to inline tone mapping after fallback resize",
                    listOf(1.0f),
                    toneMapValuesForProgram(staticEntityProg),
                )
            }
            assertFalse(
                "Composite pass must be skipped after fallback resize",
                ShadowGLES30.useProgramCalls.contains(compositeProg),
            )
        } finally {
            renderer.dispose()
        }
    }

    private fun toneMapValuesForProgram(program: Int): List<Float> =
        ShadowGLES30.uniform1fHistory
            .filter { it.first == program && it.second == "uApplyToneMap" }
            .map { it.third }

    private fun getIntField(
        renderer: AtomStrikeRenderer,
        name: String,
    ): Int {
        val field = AtomStrikeRenderer::class.java.getDeclaredField(name)
        field.isAccessible = true
        return field.getInt(renderer)
    }

    private fun getBooleanField(
        renderer: AtomStrikeRenderer,
        name: String,
    ): Boolean {
        val field = AtomStrikeRenderer::class.java.getDeclaredField(name)
        field.isAccessible = true
        return field.getBoolean(renderer)
    }

    private fun initializeRendererToStage6(renderer: AtomStrikeRenderer) {
        renderer.onSurfaceCreated(null, null)
        renderer.onSurfaceChanged(null, 1080, 1920)
        // Stages 0..5 -> 6
        repeat(6) {
            renderer.onDrawFrame(null)
        }
    }

    private fun getAtomicIntField(
        renderer: AtomStrikeRenderer,
        name: String,
    ): AtomicInteger {
        val field = AtomStrikeRenderer::class.java.getDeclaredField(name)
        field.isAccessible = true
        return field.get(renderer) as AtomicInteger
    }

    @Suppress("UNCHECKED_CAST")
    private fun getPendingUploadQueue(renderer: AtomStrikeRenderer): ConcurrentLinkedQueue<Any> {
        val field = AtomStrikeRenderer::class.java.getDeclaredField("pendingTextureUploads")
        field.isAccessible = true
        return field.get(renderer) as ConcurrentLinkedQueue<Any>
    }

    private fun newPendingUpload(
        texId: Int,
        bitmap: Bitmap,
        ctxGen: Int,
        mapGen: Int,
    ): Any {
        val clazz = Class.forName("com.example.render.AtomStrikeRenderer\$PendingTextureUpload")
        val ctor =
            clazz.getDeclaredConstructor(
                Int::class.javaPrimitiveType,
                Bitmap::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
        ctor.isAccessible = true
        return ctor.newInstance(texId, bitmap, ctxGen, mapGen)
    }
}

@Implements(GLES30::class)
class ShadowGLES30 {
    data class InvalidateFramebufferCall(
        val boundFramebuffer: Int,
        val target: Int,
        val attachments: List<Int>,
    )

    companion object {
        private var nextId = 1
        val liveBuffers = mutableSetOf<Int>()
        val liveVaos = mutableSetOf<Int>()
        val liveShaders = mutableSetOf<Int>()
        val livePrograms = mutableSetOf<Int>()
        val shaderSources = mutableMapOf<Int, String>()
        val programShaders = mutableMapOf<Int, MutableList<Int>>()
        val useProgramCalls = mutableListOf<Int>()
        val getUniformLocationProgramCalls = mutableListOf<Int>()
        val invalidateFramebufferCalls = mutableListOf<InvalidateFramebufferCall>()
        val framebufferEvents = mutableListOf<String>()
        val uniformLocations = mutableMapOf<Int, Pair<Int, String>>()
        val uniform1fHistory = mutableListOf<Triple<Int, String, Float>>()

        var deletedBuffersCount = 0
        var deletedVaosCount = 0
        var deletedShadersCount = 0
        var lastBoundTextureId = 0
        var boundFramebuffer = 0
        var framebufferStatus = GLES30.GL_FRAMEBUFFER_COMPLETE
        var framebufferComplete: Boolean
            get() = framebufferStatus == GLES30.GL_FRAMEBUFFER_COMPLETE
            set(value) {
                framebufferStatus =
                    if (value) {
                        GLES30.GL_FRAMEBUFFER_COMPLETE
                    } else {
                        GLES30.GL_FRAMEBUFFER_UNSUPPORTED
                    }
            }

        var failVertexCompile = false
        var failFragmentCompile = false
        var failAllLinks = false
        var failLinkWhenSourceContains: String? = null

        internal val shaderTypes = mutableMapOf<Int, Int>()
        internal val shaderCompileOk = mutableMapOf<Int, Boolean>()
        internal val programLinkOk = mutableMapOf<Int, Boolean>()
        private var nextUniformLocation = 1

        internal fun allocId(): Int = nextId++

        internal fun allocUniformLocation(
            program: Int,
            name: String,
        ): Int {
            val location = nextUniformLocation++
            uniformLocations[location] = program to name
            return location
        }

        fun reset() {
            nextId = 1
            nextUniformLocation = 1
            liveBuffers.clear()
            liveVaos.clear()
            liveShaders.clear()
            livePrograms.clear()
            shaderSources.clear()
            programShaders.clear()
            useProgramCalls.clear()
            getUniformLocationProgramCalls.clear()
            invalidateFramebufferCalls.clear()
            framebufferEvents.clear()
            uniformLocations.clear()
            uniform1fHistory.clear()
            shaderTypes.clear()
            shaderCompileOk.clear()
            programLinkOk.clear()
            deletedBuffersCount = 0
            deletedVaosCount = 0
            deletedShadersCount = 0
            lastBoundTextureId = 0
            boundFramebuffer = 0
            framebufferStatus = GLES30.GL_FRAMEBUFFER_COMPLETE
            failVertexCompile = false
            failFragmentCompile = false
            failAllLinks = false
            failLinkWhenSourceContains = null
        }

        @JvmStatic
        @Implementation
        fun glGenVertexArrays(
            n: Int,
            arrays: IntArray,
            offset: Int,
        ) {
            for (i in 0 until n) {
                val id = allocId()
                arrays[offset + i] = id
                liveVaos.add(id)
            }
        }

        @JvmStatic
        @Implementation
        fun glDeleteVertexArrays(
            n: Int,
            arrays: IntArray,
            offset: Int,
        ) {
            for (i in 0 until n) {
                val id = arrays[offset + i]
                if (liveVaos.remove(id)) {
                    deletedVaosCount++
                }
            }
        }

        @JvmStatic
        @Implementation
        fun glBindVertexArray(array: Int) {}

        @JvmStatic
        @Implementation
        fun glInvalidateFramebuffer(
            target: Int,
            numAttachments: Int,
            attachments: IntArray,
            offset: Int,
        ) {
            val attachmentList = List(numAttachments) { i -> attachments[offset + i] }
            invalidateFramebufferCalls.add(
                InvalidateFramebufferCall(
                    boundFramebuffer = boundFramebuffer,
                    target = target,
                    attachments = attachmentList,
                ),
            )
            framebufferEvents.add("invalidate:$boundFramebuffer:${attachmentList.joinToString(",")}")
        }
    }
}

@Implements(GLES20::class)
class ShadowGLES20 {
    companion object {
        @JvmStatic
        @Implementation
        fun glGenBuffers(
            n: Int,
            buffers: IntArray,
            offset: Int,
        ) {
            for (i in 0 until n) {
                val id = ShadowGLES30.allocId()
                buffers[offset + i] = id
                ShadowGLES30.liveBuffers.add(id)
            }
        }

        @JvmStatic
        @Implementation
        fun glDeleteBuffers(
            n: Int,
            buffers: IntArray,
            offset: Int,
        ) {
            for (i in 0 until n) {
                val id = buffers[offset + i]
                if (ShadowGLES30.liveBuffers.remove(id)) {
                    ShadowGLES30.deletedBuffersCount++
                }
            }
        }

        @JvmStatic
        @Implementation
        fun glBindBuffer(
            target: Int,
            buffer: Int,
        ) {}

        @JvmStatic
        @Implementation
        fun glBufferData(
            target: Int,
            size: Int,
            data: Buffer?,
            usage: Int,
        ) {}

        @JvmStatic
        @Implementation
        fun glEnableVertexAttribArray(index: Int) {}

        @JvmStatic
        @Implementation
        fun glVertexAttribPointer(
            indx: Int,
            size: Int,
            type: Int,
            normalized: Boolean,
            stride: Int,
            offset: Int,
        ) {}

        @JvmStatic
        @Implementation
        fun glGenTextures(
            n: Int,
            textures: IntArray,
            offset: Int,
        ) {
            for (i in 0 until n) {
                textures[offset + i] = ShadowGLES30.allocId()
            }
        }

        @JvmStatic
        @Implementation
        fun glBindTexture(
            target: Int,
            texture: Int,
        ) {
            ShadowGLES30.lastBoundTextureId = texture
        }

        @JvmStatic
        @Implementation
        fun glTexParameteri(
            target: Int,
            pname: Int,
            param: Int,
        ) {}

        @JvmStatic
        @Implementation
        fun glTexImage2D(
            target: Int,
            level: Int,
            internalformat: Int,
            width: Int,
            height: Int,
            border: Int,
            format: Int,
            type: Int,
            pixels: Buffer?,
        ) {}

        @JvmStatic
        @Implementation
        fun glGenerateMipmap(target: Int) {}

        @JvmStatic
        @Implementation
        fun glActiveTexture(texture: Int) {}

        @JvmStatic
        @Implementation
        fun glCreateShader(type: Int): Int {
            val id = ShadowGLES30.allocId()
            ShadowGLES30.liveShaders.add(id)
            ShadowGLES30.shaderTypes[id] = type
            return id
        }

        @JvmStatic
        @Implementation
        fun glShaderSource(
            shader: Int,
            string: String,
        ) {
            ShadowGLES30.shaderSources[shader] = string
        }

        @JvmStatic
        @Implementation
        fun glCompileShader(shader: Int) {
            val type = ShadowGLES30.shaderTypes[shader]
            val failed =
                (type == GLES30.GL_VERTEX_SHADER && ShadowGLES30.failVertexCompile) ||
                    (type == GLES30.GL_FRAGMENT_SHADER && ShadowGLES30.failFragmentCompile)
            ShadowGLES30.shaderCompileOk[shader] = !failed
        }

        @JvmStatic
        @Implementation
        fun glGetShaderiv(
            shader: Int,
            pname: Int,
            params: IntArray,
            offset: Int,
        ) {
            if (pname == GLES30.GL_COMPILE_STATUS) {
                params[offset] = if (ShadowGLES30.shaderCompileOk[shader] == true) 1 else 0
            }
        }

        @JvmStatic
        @Implementation
        fun glGetShaderInfoLog(shader: Int): String = "mock shader log"

        @JvmStatic
        @Implementation
        fun glDeleteShader(shader: Int) {
            if (ShadowGLES30.liveShaders.remove(shader)) {
                ShadowGLES30.deletedShadersCount++
            }
        }

        @JvmStatic
        @Implementation
        fun glCreateProgram(): Int {
            val id = ShadowGLES30.allocId()
            ShadowGLES30.livePrograms.add(id)
            ShadowGLES30.programShaders[id] = mutableListOf()
            return id
        }

        @JvmStatic
        @Implementation
        fun glAttachShader(
            program: Int,
            shader: Int,
        ) {
            ShadowGLES30.programShaders.getOrPut(program) { mutableListOf() }.add(shader)
        }

        @JvmStatic
        @Implementation
        fun glLinkProgram(program: Int) {
            val attached = ShadowGLES30.programShaders[program].orEmpty()
            val marker = ShadowGLES30.failLinkWhenSourceContains
            val matchesMarker = marker != null && attached.any { ShadowGLES30.shaderSources[it]?.contains(marker) == true }
            ShadowGLES30.programLinkOk[program] = !(ShadowGLES30.failAllLinks || matchesMarker)
        }

        @JvmStatic
        @Implementation
        fun glGetProgramiv(
            program: Int,
            pname: Int,
            params: IntArray,
            offset: Int,
        ) {
            if (pname == GLES30.GL_LINK_STATUS) {
                params[offset] = if (ShadowGLES30.programLinkOk[program] == true) 1 else 0
            }
        }

        @JvmStatic
        @Implementation
        fun glGetProgramInfoLog(program: Int): String = "mock program link log"

        @JvmStatic
        @Implementation
        fun glDeleteProgram(program: Int) {
            ShadowGLES30.livePrograms.remove(program)
        }

        @JvmStatic
        @Implementation
        fun glUseProgram(program: Int) {
            ShadowGLES30.useProgramCalls.add(program)
        }

        @JvmStatic
        @Implementation
        fun glGetUniformLocation(
            program: Int,
            name: String,
        ): Int {
            ShadowGLES30.getUniformLocationProgramCalls.add(program)
            return if (program == 0) -1 else ShadowGLES30.allocUniformLocation(program, name)
        }

        @JvmStatic
        @Implementation
        fun glEnable(cap: Int) {}

        @JvmStatic
        @Implementation
        fun glDisable(cap: Int) {}

        @JvmStatic
        @Implementation
        fun glDepthFunc(func: Int) {}

        @JvmStatic
        @Implementation
        fun glDepthMask(flag: Boolean) {}

        @JvmStatic
        @Implementation
        fun glCullFace(mode: Int) {}

        @JvmStatic
        @Implementation
        fun glBlendFunc(
            sfactor: Int,
            dfactor: Int,
        ) {}

        @JvmStatic
        @Implementation
        fun glViewport(
            x: Int,
            y: Int,
            width: Int,
            height: Int,
        ) {}

        @JvmStatic
        @Implementation
        fun glClearColor(
            red: Float,
            green: Float,
            blue: Float,
            alpha: Float,
        ) {}

        @JvmStatic
        @Implementation
        fun glClear(mask: Int) {}

        @JvmStatic
        @Implementation
        fun glDrawArrays(
            mode: Int,
            first: Int,
            count: Int,
        ) {
            ShadowGLES30.framebufferEvents.add("drawArrays:${ShadowGLES30.boundFramebuffer}")
        }

        @JvmStatic
        @Implementation
        fun glGenFramebuffers(
            n: Int,
            framebuffers: IntArray,
            offset: Int,
        ) {
            for (i in 0 until n) {
                framebuffers[offset + i] = ShadowGLES30.allocId()
            }
        }

        @JvmStatic
        @Implementation
        fun glDeleteFramebuffers(
            n: Int,
            framebuffers: IntArray,
            offset: Int,
        ) {}

        @JvmStatic
        @Implementation
        fun glBindFramebuffer(
            target: Int,
            framebuffer: Int,
        ) {
            ShadowGLES30.boundFramebuffer = framebuffer
            ShadowGLES30.framebufferEvents.add("bind:$framebuffer")
        }

        @JvmStatic
        @Implementation
        fun glCheckFramebufferStatus(target: Int): Int = ShadowGLES30.framebufferStatus

        @JvmStatic
        @Implementation
        fun glGenRenderbuffers(
            n: Int,
            renderbuffers: IntArray,
            offset: Int,
        ) {
            for (i in 0 until n) {
                renderbuffers[offset + i] = ShadowGLES30.allocId()
            }
        }

        @JvmStatic
        @Implementation
        fun glDeleteRenderbuffers(
            n: Int,
            renderbuffers: IntArray,
            offset: Int,
        ) {}

        @JvmStatic
        @Implementation
        fun glBindRenderbuffer(
            target: Int,
            renderbuffer: Int,
        ) {}

        @JvmStatic
        @Implementation
        fun glRenderbufferStorage(
            target: Int,
            internalformat: Int,
            width: Int,
            height: Int,
        ) {}

        @JvmStatic
        @Implementation
        fun glFramebufferTexture2D(
            target: Int,
            attachment: Int,
            textarget: Int,
            texture: Int,
            level: Int,
        ) {}

        @JvmStatic
        @Implementation
        fun glFramebufferRenderbuffer(
            target: Int,
            attachment: Int,
            renderbuffertarget: Int,
            renderbuffer: Int,
        ) {}

        @JvmStatic
        @Implementation
        fun glDrawElements(
            mode: Int,
            count: Int,
            type: Int,
            offset: Int,
        ) {}

        @JvmStatic
        @Implementation
        fun glUniform1i(
            location: Int,
            x: Int,
        ) {}

        @JvmStatic
        @Implementation
        fun glUniform1f(
            location: Int,
            x: Float,
        ) {
            val entry = ShadowGLES30.uniformLocations[location]
            if (entry != null) {
                ShadowGLES30.uniform1fHistory.add(Triple(entry.first, entry.second, x))
            }
        }

        @JvmStatic
        @Implementation
        fun glUniform2f(
            location: Int,
            x: Float,
            y: Float,
        ) {}

        @JvmStatic
        @Implementation
        fun glUniform3f(
            location: Int,
            x: Float,
            y: Float,
            z: Float,
        ) {}

        @JvmStatic
        @Implementation
        fun glUniform3fv(
            location: Int,
            count: Int,
            v: FloatArray,
            offset: Int,
        ) {}

        @JvmStatic
        @Implementation
        fun glUniform4fv(
            location: Int,
            count: Int,
            v: FloatArray,
            offset: Int,
        ) {}

        @JvmStatic
        @Implementation
        fun glUniformMatrix4fv(
            location: Int,
            count: Int,
            transpose: Boolean,
            value: FloatArray,
            offset: Int,
        ) {}
    }
}

@Implements(GLUtils::class)
class ShadowGLUtils {
    companion object {
        val uploadedTexIds = mutableListOf<Int>()
        val uploadedBitmaps = mutableListOf<Bitmap>()

        fun reset() {
            uploadedTexIds.clear()
            uploadedBitmaps.clear()
        }

        @JvmStatic
        @Implementation
        fun texImage2D(
            target: Int,
            level: Int,
            bitmap: Bitmap,
            border: Int,
        ) {
            uploadedBitmaps.add(bitmap)
            // Capture the most recently bound texture via ShadowGLES30 if needed;
            // we track bound texId in ShadowGLES30 via glBindTexture below.
            uploadedTexIds.add(ShadowGLES30.lastBoundTextureId)
        }
    }
}
