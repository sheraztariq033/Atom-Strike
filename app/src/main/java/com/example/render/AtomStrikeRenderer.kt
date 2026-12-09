package com.example.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import com.example.R
import com.example.data.EnemyArchetype
import com.example.game.EnemyUnit
import com.example.game.GamePhase
import com.example.game.GameSimulation
import com.example.game.TerrainHeightfield
import com.example.game.WarheadKind
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class AtomStrikeRenderer(
    private val context: Context,
    private val simulation: GameSimulation
) : GLSurfaceView.Renderer {

    private class LightUniforms(prog: Int) {
        val uCameraPos = GLES30.glGetUniformLocation(prog, "uCameraPos")
        val uSunDir = GLES30.glGetUniformLocation(prog, "uSunDir")
        val uSunColor = GLES30.glGetUniformLocation(prog, "uSunColor")
        val uSunIntensity = GLES30.glGetUniformLocation(prog, "uSunIntensity")
        val uAmbientSky = GLES30.glGetUniformLocation(prog, "uAmbientSky")
        val uAmbientGround = GLES30.glGetUniformLocation(prog, "uAmbientGround")
        val uFogColor = GLES30.glGetUniformLocation(prog, "uFogColor")
        val uFogDensity = GLES30.glGetUniformLocation(prog, "uFogDensity")
        val uNumLights = GLES30.glGetUniformLocation(prog, "uNumLights")
        val uLightPosRad = GLES30.glGetUniformLocation(prog, "uLightPosRad")
        val uLightCol = GLES30.glGetUniformLocation(prog, "uLightCol")
    }

    private class PendingTextureUpload(val texId: Int, val bitmap: Bitmap)

    private var skyProg = 0
    private var terrainProg = 0
    private var entityProg = 0
    private var shieldProg = 0
    private var vfxProg = 0

    // Cached uniform locations (zero per-frame glGetUniformLocation calls)
    private var uSkyZenith = -1
    private var uSkyHorizon = -1
    private var uSkySunColor = -1
    private var uSkySunScreenPos = -1
    private var uSkyDustIntensity = -1
    private var uSkyTime = -1

    private lateinit var terrainLights: LightUniforms
    private var uTerrainViewProj = -1
    private var uTerrainGroundTex = -1
    private var uTerrainCliffTex = -1
    private var uTerrainNumCraters = -1
    private var uTerrainCraters = -1

    private lateinit var entityLights: LightUniforms
    private var uEntityModel = -1
    private var uEntityViewProj = -1
    private var uEntityArmorTex = -1
    private var uEntityAlbedo = -1
    private var uEntityEmissive = -1
    private var uEntityMetallic = -1
    private var uEntityRoughness = -1
    private var uEntityTexMix = -1

    private var uShieldModel = -1
    private var uShieldViewProj = -1
    private var uShieldCameraPos = -1
    private var uShieldColor = -1
    private var uShieldStrength = -1
    private var uShieldTime = -1
    private var uShieldNumRipples = -1
    private var uShieldRipples = -1

    private var uVfxModel = -1
    private var uVfxViewProj = -1
    private var uVfxCameraPos = -1
    private var uVfxColor = -1
    private var uVfxAlpha = -1
    private var uVfxCoreGlow = -1

    private var texGround = 0
    private var texCliff = 0
    private var texArmor = 0

    private val texDecodeExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "PbrTexDecoder").apply { isDaemon = true }
    }
    private val pendingTextureUploads = ConcurrentLinkedQueue<PendingTextureUpload>()

    private var skyVao = 0
    private var skyVbo = 0
    private lateinit var terrainMesh: GlMesh
    private lateinit var boxMesh: GlMesh
    private lateinit var cylMesh: GlMesh
    private lateinit var coneMesh: GlMesh
    private lateinit var sphereMesh: GlMesh
    private lateinit var ringMesh: GlMesh

    private var viewportW = 1
    private var viewportH = 1
    private var lastFrameNanos = 0L

    // Camera state & matrices (synchronized under cameraLock for touch raycasting)
    private val cameraLock = Any()
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val viewProjMatrix = FloatArray(16)
    private val invViewProjMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)

    private var camEyeX = 0f
    private var camEyeY = 16.5f
    private var camEyeZ = 27.2f
    private var camTargetX = 0f
    private var camTargetY = 0.8f
    private var camTargetZ = -7.5f
    private var currentCamX = 11f
    private var currentCamY = 9.5f
    private var currentCamZ = 24f
    private var currentLookX = -2.2f
    private var currentLookY = 2.0f
    private var currentLookZ = 11f

    // Reusable uniform buffers (zero per-frame GC allocation)
    private val lightPosRad = FloatArray(8 * 4)
    private val lightCol = FloatArray(8 * 3)
    private var activeLightCount = 0
    private val craterUniforms = FloatArray(14 * 4)
    private val rippleUniforms = FloatArray(4 * 4)

    @Volatile
    var armoryShowcaseActive: Boolean = false

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)

        skyProg = GlShaders.createProgram(GlShaders.SKY_VERTEX, GlShaders.SKY_FRAGMENT)
        terrainProg = GlShaders.createProgram(GlShaders.TERRAIN_VERTEX, GlShaders.TERRAIN_FRAGMENT)
        entityProg = GlShaders.createProgram(GlShaders.ENTITY_VERTEX, GlShaders.ENTITY_FRAGMENT)
        shieldProg = GlShaders.createProgram(GlShaders.SHIELD_VERTEX, GlShaders.SHIELD_FRAGMENT)
        vfxProg = GlShaders.createProgram(GlShaders.VFX_VERTEX, GlShaders.VFX_FRAGMENT)

        cacheUniformLocations()

        // Create instant 1x1 fallback textures so the first frame renders in < 40ms
        // and never stalls SurfaceSyncGroup. High-res PBR textures stream in off-thread!
        texGround = createSolidFallbackTexture(186, 114, 72)
        texCliff = createSolidFallbackTexture(152, 82, 54)
        texArmor = createSolidFallbackTexture(88, 94, 102)
        enqueueAsyncTextureDecode(texGround, R.drawable.img_tex_canyon_rock_1796816561510)
        enqueueAsyncTextureDecode(texCliff, R.drawable.img_tex_cliff_strata_1796816587200)
        enqueueAsyncTextureDecode(texArmor, R.drawable.img_tex_armor_metal_1796816560847)

        initSkyQuad()
        terrainMesh = MeshBuilders.createTerrainMesh(64, 68)
        boxMesh = MeshBuilders.createUnitBox()
        cylMesh = MeshBuilders.createCylinder(12)
        coneMesh = MeshBuilders.createCone(10)
        sphereMesh = MeshBuilders.createSphere(14, 22)
        ringMesh = MeshBuilders.createFlatRing(0.76f, 32)

        lastFrameNanos = System.nanoTime()
    }

    private fun cacheUniformLocations() {
        uSkyZenith = GLES30.glGetUniformLocation(skyProg, "uSkyZenith")
        uSkyHorizon = GLES30.glGetUniformLocation(skyProg, "uSkyHorizon")
        uSkySunColor = GLES30.glGetUniformLocation(skyProg, "uSunColor")
        uSkySunScreenPos = GLES30.glGetUniformLocation(skyProg, "uSunScreenPos")
        uSkyDustIntensity = GLES30.glGetUniformLocation(skyProg, "uDustIntensity")
        uSkyTime = GLES30.glGetUniformLocation(skyProg, "uTime")

        terrainLights = LightUniforms(terrainProg)
        uTerrainViewProj = GLES30.glGetUniformLocation(terrainProg, "uViewProj")
        uTerrainGroundTex = GLES30.glGetUniformLocation(terrainProg, "uGroundTex")
        uTerrainCliffTex = GLES30.glGetUniformLocation(terrainProg, "uCliffTex")
        uTerrainNumCraters = GLES30.glGetUniformLocation(terrainProg, "uNumCraters")
        uTerrainCraters = GLES30.glGetUniformLocation(terrainProg, "uCraters")

        entityLights = LightUniforms(entityProg)
        uEntityModel = GLES30.glGetUniformLocation(entityProg, "uModel")
        uEntityViewProj = GLES30.glGetUniformLocation(entityProg, "uViewProj")
        uEntityArmorTex = GLES30.glGetUniformLocation(entityProg, "uArmorTex")
        uEntityAlbedo = GLES30.glGetUniformLocation(entityProg, "uAlbedo")
        uEntityEmissive = GLES30.glGetUniformLocation(entityProg, "uEmissive")
        uEntityMetallic = GLES30.glGetUniformLocation(entityProg, "uMetallic")
        uEntityRoughness = GLES30.glGetUniformLocation(entityProg, "uRoughness")
        uEntityTexMix = GLES30.glGetUniformLocation(entityProg, "uTexMix")

        uShieldModel = GLES30.glGetUniformLocation(shieldProg, "uModel")
        uShieldViewProj = GLES30.glGetUniformLocation(shieldProg, "uViewProj")
        uShieldCameraPos = GLES30.glGetUniformLocation(shieldProg, "uCameraPos")
        uShieldColor = GLES30.glGetUniformLocation(shieldProg, "uShieldColor")
        uShieldStrength = GLES30.glGetUniformLocation(shieldProg, "uShieldStrength")
        uShieldTime = GLES30.glGetUniformLocation(shieldProg, "uTime")
        uShieldNumRipples = GLES30.glGetUniformLocation(shieldProg, "uNumRipples")
        uShieldRipples = GLES30.glGetUniformLocation(shieldProg, "uRipples")

        uVfxModel = GLES30.glGetUniformLocation(vfxProg, "uModel")
        uVfxViewProj = GLES30.glGetUniformLocation(vfxProg, "uViewProj")
        uVfxCameraPos = GLES30.glGetUniformLocation(vfxProg, "uCameraPos")
        uVfxColor = GLES30.glGetUniformLocation(vfxProg, "uColor")
        uVfxAlpha = GLES30.glGetUniformLocation(vfxProg, "uAlpha")
        uVfxCoreGlow = GLES30.glGetUniformLocation(vfxProg, "uCoreGlow")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = width.coerceAtLeast(1)
        viewportH = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, viewportW, viewportH)
        val aspect = viewportW.toFloat() / viewportH.toFloat()
        synchronized(cameraLock) {
            Matrix.perspectiveM(projMatrix, 0, 46f, aspect, 0.5f, 180f)
        }
    }

    override fun onDrawFrame(gl: GL10?) {
        // Upload at most one asynchronously decoded PBR texture per frame to keep frame times crisp
        val nextUpload = pendingTextureUploads.poll()
        if (nextUpload != null) {
            uploadBitmapToTexture(nextUpload.texId, nextUpload.bitmap)
            nextUpload.bitmap.recycle()
        }

        val now = System.nanoTime()
        val dt = ((now - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        lastFrameNanos = now

        simulation.step(dt)

        GLES30.glClearColor(0.08f, 0.06f, 0.06f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        synchronized(simulation.lock) {
            updateCamera(dt)
            collectDynamicLights()
            drawSky()
            drawTerrain()
            drawEntitiesPass()
            drawShieldDome()
            drawVfxPass()
        }
    }

    fun screenToTerrain(screenX: Float, screenY: Float, outHit: FloatArray): Boolean {
        val w = viewportW
        val h = viewportH
        if (w <= 1 || h <= 1) return false

        val ndcX = (2f * screenX / w) - 1f
        val ndcY = 1f - (2f * screenY / h)

        val nearPt = FloatArray(4)
        val farPt = FloatArray(4)
        synchronized(cameraLock) {
            Matrix.multiplyMV(nearPt, 0, invViewProjMatrix, 0, floatArrayOf(ndcX, ndcY, -1f, 1f), 0)
            Matrix.multiplyMV(farPt, 0, invViewProjMatrix, 0, floatArrayOf(ndcX, ndcY, 1f, 1f), 0)
        }
        if (abs(nearPt[3]) < 0.0001f || abs(farPt[3]) < 0.0001f) return false

        val ox = nearPt[0] / nearPt[3]
        val oy = nearPt[1] / nearPt[3]
        val oz = nearPt[2] / nearPt[3]
        val fx = farPt[0] / farPt[3]
        val fy = farPt[1] / farPt[3]
        val fz = farPt[2] / farPt[3]

        val dx = fx - ox
        val dy = fy - oy
        val dz = fz - oz
        val len = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.0001f)
        return TerrainHeightfield.raycast(ox, oy, oz, dx / len, dy / len, dz / len, outHit)
    }

    private fun updateCamera(dt: Float) {
        val t = simulation.worldTime
        val isShowcase = simulation.phase == GamePhase.TITLE
        if (isShowcase) {
            if (armoryShowcaseActive) {
                val orbit = t * 0.35f
                camEyeX = 3.2f + sin(orbit) * 6.5f
                camEyeY = 5.4f
                camEyeZ = TerrainHeightfield.SILO_Z + 8.5f + cos(orbit) * 3.5f
                camTargetX = -1.8f
                camTargetY = 2.0f
                camTargetZ = TerrainHeightfield.SILO_Z - 0.5f
            } else {
                val sway = sin(t * 0.22f)
                camEyeX = 3.5f + sway * 5.2f
                camEyeY = 10.2f + cos(t * 0.17f) * 1.1f
                camEyeZ = 25.4f + cos(t * 0.22f) * 1.6f
                camTargetX = -3.4f
                camTargetY = 1.8f
                camTargetZ = 1.5f
            }
        } else {
            camEyeX = 0f
            camEyeY = 16.2f
            camEyeZ = 26.8f
            camTargetX = 0f
            camTargetY = 0.7f
            camTargetZ = -6.8f
        }

        val lerpK = (dt * 4.5f).coerceIn(0f, 1f)
        currentCamX += (camEyeX - currentCamX) * lerpK
        currentCamY += (camEyeY - currentCamY) * lerpK
        currentCamZ += (camEyeZ - currentCamZ) * lerpK
        currentLookX += (camTargetX - currentLookX) * lerpK
        currentLookY += (camTargetY - currentLookY) * lerpK
        currentLookZ += (camTargetZ - currentLookZ) * lerpK

        val shake = simulation.cameraShake
        val shakeX = if (shake > 0.01f) sin(t * 63f) * shake * 0.65f else 0f
        val shakeY = if (shake > 0.01f) cos(t * 77f) * shake * 0.55f else 0f

        synchronized(cameraLock) {
            Matrix.setLookAtM(
                viewMatrix, 0,
                currentCamX + shakeX, currentCamY + shakeY, currentCamZ,
                currentLookX + shakeX * 0.4f, currentLookY + shakeY * 0.4f, currentLookZ,
                0f, 1f, 0f
            )
            Matrix.multiplyMM(viewProjMatrix, 0, projMatrix, 0, viewMatrix, 0)
            Matrix.invertM(invViewProjMatrix, 0, viewProjMatrix, 0)
        }
    }

    private fun collectDynamicLights() {
        var idx = 0
        fun pushLight(x: Float, y: Float, z: Float, rad: Float, r: Float, g: Float, b: Float) {
            if (idx >= 8) return
            lightPosRad[idx * 4] = x
            lightPosRad[idx * 4 + 1] = y
            lightPosRad[idx * 4 + 2] = z
            lightPosRad[idx * 4 + 3] = rad
            lightCol[idx * 3] = r
            lightCol[idx * 3 + 1] = g
            lightCol[idx * 3 + 2] = b
            idx++
        }

        val skin = simulation.selectedSkin
        pushLight(
            TerrainHeightfield.SILO_X, 3.4f, TerrainHeightfield.SILO_Z, 13.5f,
            skin.shieldR * 0.9f, skin.shieldG * 0.9f, skin.shieldB * 0.9f
        )

        if (simulation.orbitalLaserActive) {
            val gy = TerrainHeightfield.getHeight(simulation.orbitalLaserX, simulation.orbitalLaserZ)
            pushLight(simulation.orbitalLaserX, gy + 2.4f, simulation.orbitalLaserZ, 22f, 1.4f, 2.2f, 2.8f)
        }

        for (ex in simulation.explosions) {
            if (idx >= 8) break
            val fade = (1f - ex.elapsed / ex.duration).coerceIn(0f, 1f)
            val power = if (ex.isNuke) 4.2f else 2.2f
            pushLight(
                ex.x, ex.y + 2.0f, ex.z,
                ex.maxRadius * 3.2f,
                ex.r * fade * power, ex.g * fade * power, ex.b * fade * power
            )
        }

        for (m in simulation.missiles) {
            if (idx >= 8) break
            pushLight(m.x, m.y, m.z, 14f, 1.8f, 1.15f, 0.32f)
        }

        for (met in simulation.meteors) {
            if (idx >= 8) break
            pushLight(met.x, met.y, met.z, 16f, 2.0f, 0.62f, 0.18f)
        }

        activeLightCount = idx
    }

    private fun drawSky() {
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(skyProg)
        val atm = simulation.atmosphere
        GLES30.glUniform3f(uSkyZenith, atm.skyZenithR, atm.skyZenithG, atm.skyZenithB)
        GLES30.glUniform3f(uSkyHorizon, atm.skyHorizonR, atm.skyHorizonG, atm.skyHorizonB)
        GLES30.glUniform3f(uSkySunColor, atm.sunR, atm.sunG, atm.sunB)
        GLES30.glUniform2f(uSkySunScreenPos, 0.72f, 0.80f)
        GLES30.glUniform1f(uSkyDustIntensity, atm.dustIntensity)
        GLES30.glUniform1f(uSkyTime, simulation.worldTime)

        GLES30.glBindVertexArray(skyVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
        GLES30.glDepthMask(true)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    private fun drawTerrain() {
        GLES30.glUseProgram(terrainProg)
        GLES30.glUniformMatrix4fv(uTerrainViewProj, 1, false, viewProjMatrix, 0)
        bindLightingUniforms(terrainLights)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texGround)
        GLES30.glUniform1i(uTerrainGroundTex, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texCliff)
        GLES30.glUniform1i(uTerrainCliffTex, 1)

        val numCraters = simulation.craters.size.coerceAtMost(14)
        for (i in 0 until numCraters) {
            val c = simulation.craters[i]
            craterUniforms[i * 4] = c.x
            craterUniforms[i * 4 + 1] = c.z
            craterUniforms[i * 4 + 2] = c.radius
            craterUniforms[i * 4 + 3] = c.heat
        }
        GLES30.glUniform1i(uTerrainNumCraters, numCraters)
        if (numCraters > 0) {
            GLES30.glUniform4fv(uTerrainCraters, numCraters, craterUniforms, 0)
        }

        terrainMesh.draw()
    }

    private fun drawEntitiesPass() {
        GLES30.glUseProgram(entityProg)
        GLES30.glUniformMatrix4fv(uEntityViewProj, 1, false, viewProjMatrix, 0)
        bindLightingUniforms(entityLights)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texArmor)
        GLES30.glUniform1i(uEntityArmorTex, 0)

        drawNuclearSilo()

        for (e in simulation.enemies) {
            drawEnemy(e)
        }

        for (pod in simulation.supplyPods) {
            drawSupplyPod(pod.x, pod.y, pod.z, pod.landed, pod.pulsePhase)
        }

        for (m in simulation.missiles) {
            drawMissile(m.x, m.y, m.z, m.dirX, m.dirY, m.dirZ, m.kind == WarheadKind.NUKE)
        }

        for (met in simulation.meteors) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, met.x, met.y, met.z)
            Matrix.rotateM(modelMatrix, 0, simulation.worldTime * 180f, 1f, 0.7f, 0.4f)
            Matrix.scaleM(modelMatrix, 0, 0.95f, 0.78f, 1.05f)
            drawMeshPbr(sphereMesh, 0.25f, 0.14f, 0.10f, 2.2f, 0.65f, 0.12f, 0.2f, 0.75f, 0.4f)
        }
    }

    private fun drawNuclearSilo() {
        val sx = TerrainHeightfield.SILO_X
        val sz = TerrainHeightfield.SILO_Z
        val skin = simulation.selectedSkin
        val recoil = simulation.siloRecoil

        setTransform(sx, 0.35f, sz, 0f, 5.6f, 0.75f, 5.6f)
        drawMeshPbr(cylMesh, skin.armorR * 0.62f, skin.armorG * 0.62f, skin.armorB * 0.65f, 0f, 0f, 0f, skin.metallic, 0.52f, 0.85f)

        setTransform(sx, 1.45f, sz, 0f, 3.3f, 2.1f, 3.3f)
        drawMeshPbr(cylMesh, skin.armorR, skin.armorG, skin.armorB, 0f, 0f, 0f, skin.metallic, skin.roughness, 0.92f)

        val doorSpread = 0.88f + recoil * 0.38f
        setTransform(sx - doorSpread, 1.95f, sz, 0f, 1.25f, 2.35f, 2.65f)
        drawMeshPbr(boxMesh, skin.armorR * 0.82f, skin.armorG * 0.82f, skin.armorB * 0.85f, 0f, 0f, 0f, skin.metallic, skin.roughness, 0.9f)
        setTransform(sx + doorSpread, 1.95f, sz, 0f, 1.25f, 2.35f, 2.65f)
        drawMeshPbr(boxMesh, skin.armorR * 0.82f, skin.armorG * 0.82f, skin.armorB * 0.85f, 0f, 0f, 0f, skin.metallic, skin.roughness, 0.9f)

        setTransform(sx, 2.45f, sz, 0f, 1.65f, 0.55f, 1.65f)
        val throatGlow = 0.9f + recoil * 2.5f
        drawMeshPbr(
            cylMesh, 0.15f, 0.15f, 0.18f,
            skin.trimR * throatGlow, skin.trimG * throatGlow, skin.trimB * throatGlow,
            0.8f, 0.25f, 0.2f
        )

        setTransform(sx, 1.25f, sz - 1.95f, 0f, 1.5f, 1.6f, 0.7f)
        drawMeshPbr(boxMesh, skin.trimR, skin.trimG, skin.trimB, skin.trimR * 0.15f, skin.trimG * 0.15f, skin.trimB * 0.15f, skin.metallic, 0.32f, 0.65f)
        setTransform(sx, 1.25f, sz + 1.95f, 0f, 1.5f, 1.6f, 0.7f)
        drawMeshPbr(boxMesh, skin.trimR, skin.trimG, skin.trimB, skin.trimR * 0.15f, skin.trimG * 0.15f, skin.trimB * 0.15f, skin.metallic, 0.32f, 0.65f)

        drawCiwsTurret(sx - 3.1f, sz + 0.1f, simulation.leftTurretYaw, skin.armorR, skin.armorG, skin.armorB, skin.shieldR, skin.shieldG, skin.shieldB)
        drawCiwsTurret(sx + 3.1f, sz + 0.1f, simulation.rightTurretYaw, skin.armorR, skin.armorG, skin.armorB, skin.shieldR, skin.shieldG, skin.shieldB)
    }

    private fun drawCiwsTurret(
        x: Float, z: Float, yawRad: Float,
        ar: Float, ag: Float, ab: Float,
        glowR: Float, glowG: Float, glowB: Float
    ) {
        setTransform(x, 0.95f, z, 0f, 1.2f, 1.8f, 1.2f)
        drawMeshPbr(cylMesh, ar * 0.75f, ag * 0.75f, ab * 0.78f, 0f, 0f, 0f, 0.78f, 0.38f, 0.85f)

        val yawDeg = Math.toDegrees(yawRad.toDouble()).toFloat()
        setTransform(x, 2.05f, z, yawDeg, 1.05f, 0.68f, 1.35f)
        drawMeshPbr(boxMesh, ar, ag, ab, 0f, 0f, 0f, 0.82f, 0.32f, 0.9f)

        val sinY = sin(yawRad)
        val cosY = cos(yawRad)
        for (side in floatArrayOf(-0.26f, 0.26f)) {
            val bx = x + cosY * side + sinY * 0.85f
            val bz = z - sinY * side + cosY * 0.85f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, bx, 2.08f, bz)
            Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, 90f, 1f, 0f, 0f)
            Matrix.scaleM(modelMatrix, 0, 0.16f, 1.25f, 0.16f)
            drawMeshPbr(cylMesh, 0.25f, 0.28f, 0.32f, glowR * 0.45f, glowG * 0.45f, glowB * 0.45f, 0.9f, 0.22f, 0.5f)
        }
    }

    private fun drawEnemy(e: EnemyUnit) {
        val flash = e.hitFlash
        val stunned = e.stunTimer > 0f
        val yawDeg = Math.toDegrees(e.yaw.toDouble()).toFloat()
        val emR = if (stunned) 0.2f else flash * 1.6f
        val emG = if (stunned) 0.85f else flash * 0.9f
        val emB = if (stunned) 1.2f else flash * 0.4f

        when (e.archetype) {
            EnemyArchetype.ARACHNID -> {
                val bob = sin(e.animPhase) * 0.10f
                setTransform(e.x, e.y + 0.72f + bob, e.z, yawDeg, 1.05f, 0.58f, 1.25f)
                drawMeshPbr(boxMesh, 0.22f, 0.24f, 0.28f, emR, emG, emB, 0.78f, 0.36f, 0.9f)
                setTransform(e.x + sin(e.yaw) * 0.55f, e.y + 0.78f + bob, e.z + cos(e.yaw) * 0.55f, yawDeg, 0.28f, 0.22f, 0.25f)
                drawMeshPbr(sphereMesh, 0.9f, 0.1f, 0.1f, 2.2f, 0.18f, 0.22f, 0.2f, 0.2f, 0f)
                val c = cos(e.yaw); val s = sin(e.yaw)
                for (side in floatArrayOf(-1f, 1f)) {
                    for (legIdx in -1..1) {
                        val stride = sin(e.animPhase + legIdx * 1.4f + side * 1.6f) * 0.28f
                        val lx = e.x + c * side * 0.85f + s * (legIdx * 0.42f + stride)
                        val lz = e.z - s * side * 0.85f + c * (legIdx * 0.42f + stride)
                        setTransform(lx, e.y + 0.42f, lz, yawDeg + side * 25f, 0.14f, 0.88f, 0.14f)
                        drawMeshPbr(boxMesh, 0.14f, 0.15f, 0.18f, emR * 0.3f, emG * 0.3f, emB * 0.3f, 0.8f, 0.42f, 0.5f)
                    }
                }
            }

            EnemyArchetype.IRONCLAD -> {
                val stride = sin(e.animPhase) * 0.35f
                val c = cos(e.yaw); val s = sin(e.yaw)
                setTransform(e.x, e.y + 1.55f + abs(stride) * 0.2f, e.z, yawDeg, 1.75f, 1.35f, 1.55f)
                drawMeshPbr(boxMesh, 0.30f, 0.32f, 0.36f, emR, emG, emB, 0.82f, 0.34f, 0.95f)
                setTransform(e.x, e.y + 2.38f + abs(stride) * 0.2f, e.z, yawDeg, 1.2f, 0.58f, 1.1f)
                drawMeshPbr(cylMesh, 0.24f, 0.27f, 0.30f, emR * 0.6f, emG * 0.6f, emB * 0.6f, 0.85f, 0.3f, 0.9f)
                setTransform(e.x + s * 0.82f, e.y + 1.65f, e.z + c * 0.82f, yawDeg, 0.36f, 0.36f, 0.22f)
                drawMeshPbr(sphereMesh, 1.0f, 0.15f, 0.2f, 2.8f, 0.22f, 0.26f, 0.1f, 0.2f, 0f)
                for (side in floatArrayOf(-0.62f, 0.62f)) {
                    val legZOff = if (side < 0f) stride else -stride
                    setTransform(e.x + c * side + s * legZOff, e.y + 0.65f, e.z - s * side + c * legZOff, yawDeg, 0.45f, 1.3f, 0.52f)
                    drawMeshPbr(boxMesh, 0.20f, 0.21f, 0.24f, emR * 0.4f, emG * 0.4f, emB * 0.4f, 0.78f, 0.4f, 0.8f)
                }
            }

            EnemyArchetype.VIPER -> {
                val bank = sin(simulation.worldTime * 2.2f + e.id) * 22f
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, e.x, e.y, e.z)
                Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                Matrix.rotateM(modelMatrix, 0, bank, 0f, 0f, 1f)
                Matrix.scaleM(modelMatrix, 0, 0.68f, 0.38f, 2.25f)
                drawMeshPbr(boxMesh, 0.20f, 0.22f, 0.29f, emR, emG, emB, 0.88f, 0.24f, 0.9f)

                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, e.x, e.y, e.z)
                Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                Matrix.rotateM(modelMatrix, 0, bank, 0f, 0f, 1f)
                Matrix.scaleM(modelMatrix, 0, 2.85f, 0.14f, 0.95f)
                drawMeshPbr(boxMesh, 0.26f, 0.28f, 0.35f, emR * 0.6f, emG * 0.6f, emB * 0.6f, 0.86f, 0.25f, 0.85f)

                setTransform(e.x - sin(e.yaw) * 1.15f, e.y, e.z - cos(e.yaw) * 1.15f, yawDeg, 0.32f, 0.24f, 0.32f)
                drawMeshPbr(sphereMesh, 0.9f, 0.2f, 1.0f, 2.4f, 0.4f, 2.8f, 0.2f, 0.2f, 0f)
            }

            EnemyArchetype.MORTAR -> {
                setTransform(e.x, e.y + 0.62f, e.z, yawDeg, 1.95f, 0.78f, 2.25f)
                drawMeshPbr(boxMesh, 0.34f, 0.30f, 0.24f, emR, emG, emB, 0.72f, 0.42f, 0.92f)
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, e.x, e.y + 1.38f, e.z)
                Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                Matrix.rotateM(modelMatrix, 0, 42f, 1f, 0f, 0f)
                Matrix.scaleM(modelMatrix, 0, 0.44f, 1.85f, 0.44f)
                drawMeshPbr(cylMesh, 0.24f, 0.24f, 0.28f, 1.4f, 0.45f, 0.12f, 0.85f, 0.28f, 0.6f)
            }

            EnemyArchetype.COLOSSUS -> {
                val stride = sin(e.animPhase) * 0.55f
                val pulse = 0.75f + 0.25f * sin(simulation.worldTime * 5.5f)
                val c = cos(e.yaw); val s = sin(e.yaw)

                setTransform(e.x, e.y + 3.4f, e.z, yawDeg, 3.6f, 2.6f, 3.0f)
                drawMeshPbr(boxMesh, 0.22f, 0.24f, 0.28f, emR, emG, emB, 0.88f, 0.28f, 0.96f)

                for (side in floatArrayOf(-2.25f, 2.25f)) {
                    setTransform(e.x + c * side, e.y + 4.0f, e.z - s * side, yawDeg, 1.45f, 1.85f, 2.2f)
                    drawMeshPbr(boxMesh, 0.35f, 0.16f, 0.18f, emR * 0.8f, emG * 0.4f, emB * 0.4f, 0.86f, 0.30f, 0.9f)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, e.x + c * side + s * 1.4f, e.y + 3.45f, e.z - s * side + c * 1.4f)
                    Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                    Matrix.rotateM(modelMatrix, 0, 90f, 1f, 0f, 0f)
                    Matrix.scaleM(modelMatrix, 0, 0.45f, 2.6f, 0.45f)
                    drawMeshPbr(cylMesh, 0.18f, 0.18f, 0.22f, 1.2f * pulse, 0.15f, 0.18f, 0.92f, 0.22f, 0.7f)
                }

                setTransform(e.x + s * 1.55f, e.y + 3.45f, e.z + c * 1.55f, yawDeg, 0.95f, 0.95f, 0.55f)
                drawMeshPbr(sphereMesh, 1.0f, 0.15f, 0.15f, 3.6f * pulse, 0.35f * pulse, 0.25f, 0.1f, 0.15f, 0f)

                for (side in floatArrayOf(-1.35f, 1.35f)) {
                    val off = if (side < 0f) stride else -stride
                    setTransform(e.x + c * side + s * off, e.y + 1.35f, e.z - s * side + c * off, yawDeg, 1.05f, 2.7f, 1.15f)
                    drawMeshPbr(boxMesh, 0.18f, 0.19f, 0.22f, emR * 0.4f, emG * 0.4f, emB * 0.4f, 0.84f, 0.38f, 0.88f)
                }
            }
        }
    }

    private fun drawSupplyPod(x: Float, y: Float, z: Float, landed: Boolean, pulsePhase: Float) {
        val pulse = 0.65f + 0.35f * sin(pulsePhase)
        setTransform(x, y + 0.85f, z, pulsePhase * 12f, 1.35f, 1.55f, 1.35f)
        drawMeshPbr(cylMesh, 0.24f, 0.32f, 0.36f, 0.18f * pulse, 1.2f * pulse, 0.92f * pulse, 0.75f, 0.32f, 0.7f)

        setTransform(x, y + 1.85f, z, 0f, 0.48f, 0.48f, 0.48f)
        drawMeshPbr(sphereMesh, 0.2f, 1.0f, 0.8f, 0.6f * pulse, 2.8f * pulse, 2.1f * pulse, 0.1f, 0.2f, 0f)

        if (!landed) {
            setTransform(x, y + 4.2f, z, 0f, 2.2f, 1.1f, 2.2f)
            drawMeshPbr(sphereMesh, 0.92f, 0.58f, 0.18f, 0.35f, 0.20f, 0.05f, 0.1f, 0.85f, 0f)
        }
    }

    private fun drawMissile(x: Float, y: Float, z: Float, dx: Float, dy: Float, dz: Float, isNuke: Boolean) {
        val scale = if (isNuke) 2.1f else 1.0f
        val upLen = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.0001f)
        val ux = dx / upLen; val uy = dy / upLen; val uz = dz / upLen
        val refX = if (abs(uy) > 0.9f) 1f else 0f
        val refY = if (abs(uy) > 0.9f) 0f else 1f
        val refZ = 0f
        var rx = refY * uz - refZ * uy
        var ry = refZ * ux - refX * uz
        var rz = refX * uy - refY * ux
        val rLen = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(0.0001f)
        rx /= rLen; ry /= rLen; rz /= rLen
        val fx = uy * rz - uz * ry
        val fy = uz * rx - ux * rz
        val fz = ux * ry - uy * rx

        modelMatrix[0] = rx * 0.34f * scale; modelMatrix[1] = ry * 0.34f * scale; modelMatrix[2] = rz * 0.34f * scale; modelMatrix[3] = 0f
        modelMatrix[4] = ux * 1.85f * scale; modelMatrix[5] = uy * 1.85f * scale; modelMatrix[6] = uz * 1.85f * scale; modelMatrix[7] = 0f
        modelMatrix[8] = fx * 0.34f * scale; modelMatrix[9] = fy * 0.34f * scale; modelMatrix[10] = fz * 0.34f * scale; modelMatrix[11] = 0f
        modelMatrix[12] = x; modelMatrix[13] = y; modelMatrix[14] = z; modelMatrix[15] = 1f

        drawMeshPbr(
            cylMesh,
            if (isNuke) 0.95f else 0.78f,
            if (isNuke) 0.76f else 0.78f,
            if (isNuke) 0.22f else 0.80f,
            if (isNuke) 1.5f else 0.8f,
            if (isNuke) 0.85f else 0.45f,
            0.12f,
            0.85f, 0.24f, 0.5f
        )

        setTransform(x - ux * 0.95f * scale, y - uy * 0.95f * scale, z - uz * 0.95f * scale, 0f, 0.38f * scale, 0.38f * scale, 0.38f * scale)
        drawMeshPbr(sphereMesh, 1.0f, 0.85f, 0.35f, 3.6f, 2.2f, 0.55f, 0f, 0.2f, 0f)
    }

    private fun drawShieldDome() {
        val shieldRatio = if (simulation.phase == GamePhase.TITLE) {
            0.95f
        } else {
            val frac = simulation.shieldFraction
            if (frac <= 0.01f) 0.08f else 0.25f + 0.75f * frac
        }
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)

        GLES30.glUseProgram(shieldProg)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, TerrainHeightfield.SILO_X, 0.1f, TerrainHeightfield.SILO_Z)
        Matrix.scaleM(modelMatrix, 0, 5.15f, 4.45f, 5.15f)

        GLES30.glUniformMatrix4fv(uShieldModel, 1, false, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(uShieldViewProj, 1, false, viewProjMatrix, 0)
        GLES30.glUniform3f(uShieldCameraPos, currentCamX, currentCamY, currentCamZ)
        val skin = simulation.selectedSkin
        GLES30.glUniform3f(uShieldColor, skin.shieldR, skin.shieldG, skin.shieldB)
        GLES30.glUniform1f(uShieldStrength, shieldRatio)
        GLES30.glUniform1f(uShieldTime, simulation.worldTime)

        val numRip = simulation.shieldRipples.size.coerceAtMost(4)
        for (i in 0 until numRip) {
            val r = simulation.shieldRipples[i]
            rippleUniforms[i * 4] = r.dirX
            rippleUniforms[i * 4 + 1] = r.dirY
            rippleUniforms[i * 4 + 2] = r.dirZ
            rippleUniforms[i * 4 + 3] = (r.elapsed / r.duration).coerceIn(0f, 1f)
        }
        GLES30.glUniform1i(uShieldNumRipples, numRip)
        if (numRip > 0) {
            GLES30.glUniform4fv(uShieldRipples, numRip, rippleUniforms, 0)
        }

        sphereMesh.draw()

        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun drawVfxPass() {
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)

        GLES30.glUseProgram(vfxProg)
        GLES30.glUniformMatrix4fv(uVfxViewProj, 1, false, viewProjMatrix, 0)
        GLES30.glUniform3f(uVfxCameraPos, currentCamX, currentCamY, currentCamZ)

        for (met in simulation.meteors) {
            val p = (met.elapsed / met.duration).coerceIn(0f, 1f)
            val pulse = 0.65f + 0.35f * sin(simulation.worldTime * 16f)
            for (ringScale in floatArrayOf(5.8f, 3.8f, 1.8f)) {
                setTransform(met.targetX, met.targetY + 0.14f, met.targetZ, 0f, ringScale, 1f, ringScale)
                drawMeshVfx(ringMesh, 1.0f, 0.14f, 0.20f, (0.35f + p * 0.55f) * pulse, 0.2f)
            }
        }

        for (ret in simulation.reticles) {
            val t = (ret.elapsed / ret.duration).coerceIn(0f, 1f)
            val rad = 2.6f * (1.25f - t * 0.65f)
            setTransform(ret.x, ret.y + 0.12f, ret.z, simulation.worldTime * 90f, rad, 1f, rad)
            drawMeshVfx(ringMesh, 1.0f, 0.72f, 0.18f, (1f - t) * 0.85f, 0.5f)
        }

        for (sw in simulation.shockwaves) {
            val t = (sw.elapsed / sw.duration).coerceIn(0f, 1f)
            val eased = 1f - (1f - t) * (1f - t)
            val rad = 0.8f + sw.maxRadius * eased
            setTransform(sw.x, sw.y + 0.15f, sw.z, 0f, rad, 1f, rad)
            drawMeshVfx(ringMesh, sw.r, sw.g, sw.b, (1f - t) * 0.92f, 0.7f)
        }

        for (ex in simulation.explosions) {
            val t = (ex.elapsed / ex.duration).coerceIn(0f, 1f)
            val grow = sin(t * PI * 0.65).toFloat().coerceAtLeast(0.1f)
            val fade = (1f - t) * (1f - t * 0.35f)
            val rOuter = ex.maxRadius * grow
            setTransform(ex.x, ex.y + rOuter * 0.35f, ex.z, 0f, rOuter, rOuter * 0.85f, rOuter)
            drawMeshVfx(sphereMesh, ex.r, ex.g * 0.7f, ex.b * 0.4f, fade * 0.85f, 0.65f)
            setTransform(ex.x, ex.y + rOuter * 0.32f, ex.z, 0f, rOuter * 0.56f, rOuter * 0.52f, rOuter * 0.56f)
            drawMeshVfx(sphereMesh, 1.0f, 0.96f, 0.78f, fade * 0.95f, 1.0f)

            if (ex.isNuke) {
                val stemH = 14f * grow
                setTransform(ex.x, ex.y + stemH * 0.5f, ex.z, 0f, 3.2f, stemH, 3.2f)
                drawMeshVfx(cylMesh, 1.0f, 0.55f, 0.18f, fade * 0.82f, 0.6f)
                setTransform(ex.x, ex.y + stemH, ex.z, 0f, 11.5f * grow, 4.8f * grow, 11.5f * grow)
                drawMeshVfx(sphereMesh, 1.0f, 0.72f, 0.25f, fade * 0.9f, 0.85f)
            }
        }

        if (simulation.orbitalLaserActive) {
            val lx = simulation.orbitalLaserX
            val lz = simulation.orbitalLaserZ
            val gy = TerrainHeightfield.getHeight(lx, lz)
            val pulse = 0.85f + 0.15f * sin(simulation.worldTime * 35f)
            setTransform(lx, gy + 24f, lz, 0f, 3.4f * pulse, 48f, 3.4f * pulse)
            drawMeshVfx(cylMesh, 0.18f, 0.86f, 1.0f, 0.48f, 0.65f)
            setTransform(lx, gy + 24f, lz, 0f, 1.25f * pulse, 48f, 1.25f * pulse)
            drawMeshVfx(cylMesh, 0.95f, 0.98f, 1.0f, 0.95f, 1.0f)
            setTransform(lx, gy + 0.5f, lz, 0f, 3.6f * pulse, 2.2f * pulse, 3.6f * pulse)
            drawMeshVfx(sphereMesh, 0.45f, 0.94f, 1.0f, 0.88f, 1.0f)
            setTransform(lx, gy + 0.18f, lz, simulation.worldTime * 120f, 5.4f, 1f, 5.4f)
            drawMeshVfx(ringMesh, 0.35f, 0.92f, 1.0f, 0.82f, 0.8f)
        }

        for (tr in simulation.tracers) {
            val alpha = (1f - tr.elapsed / tr.duration).coerceIn(0f, 1f)
            drawBeamSegment(tr.x1, tr.y1, tr.z1, tr.x2, tr.y2, tr.z2, tr.width, tr.r, tr.g, tr.b, alpha)
        }

        for (shot in simulation.enemyShots) {
            setTransform(shot.x, shot.y, shot.z, 0f, 0.42f, 0.42f, 0.42f)
            drawMeshVfx(sphereMesh, 1.0f, 0.24f, 0.28f, 0.92f, 0.85f)
        }

        for (p in simulation.particles) {
            val fade = (1f - p.elapsed / p.lifetime).coerceIn(0f, 1f)
            val s = p.size * (0.45f + 0.55f * fade)
            setTransform(p.x, p.y, p.z, 0f, s, s, s)
            drawMeshVfx(sphereMesh, p.r, p.g, p.b, fade * 0.85f, 0.7f)
        }

        val atm = simulation.atmosphere
        val dustAlpha = (0.14f + atm.dustIntensity * 0.32f)
        for (d in simulation.ambientDust) {
            setTransform(d[0], d[1], d[2], 0f, 0.18f * d[3], 0.10f * d[3], 0.18f * d[3])
            drawMeshVfx(sphereMesh, atm.skyHorizonR, atm.skyHorizonG, atm.skyHorizonB, dustAlpha, 0.1f)
        }

        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun drawBeamSegment(
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        width: Float, r: Float, g: Float, b: Float, alpha: Float
    ) {
        val dx = x2 - x1; val dy = y2 - y1; val dz = z2 - z1
        val length = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.01f)
        val ux = dx / length; val uy = dy / length; val uz = dz / length
        val refX = if (abs(uy) > 0.9f) 1f else 0f
        val refY = if (abs(uy) > 0.9f) 0f else 1f
        val refZ = 0f
        var rx = refY * uz - refZ * uy
        var ry = refZ * ux - refX * uz
        var rz = refX * uy - refY * ux
        val rLen = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(0.0001f)
        rx /= rLen; ry /= rLen; rz /= rLen
        val fx = uy * rz - uz * ry
        val fy = uz * rx - ux * rz
        val fz = ux * ry - uy * rx

        modelMatrix[0] = rx * width; modelMatrix[1] = ry * width; modelMatrix[2] = rz * width; modelMatrix[3] = 0f
        modelMatrix[4] = ux * length; modelMatrix[5] = uy * length; modelMatrix[6] = uz * length; modelMatrix[7] = 0f
        modelMatrix[8] = fx * width; modelMatrix[9] = fy * width; modelMatrix[10] = fz * width; modelMatrix[11] = 0f
        modelMatrix[12] = (x1 + x2) * 0.5f; modelMatrix[13] = (y1 + y2) * 0.5f; modelMatrix[14] = (z1 + z2) * 0.5f; modelMatrix[15] = 1f

        drawMeshVfx(cylMesh, r, g, b, alpha, 0.9f)
    }

    private fun bindLightingUniforms(u: LightUniforms) {
        val atm = simulation.atmosphere
        GLES30.glUniform3f(u.uCameraPos, currentCamX, currentCamY, currentCamZ)
        GLES30.glUniform3f(u.uSunDir, atm.sunDirX, atm.sunDirY, atm.sunDirZ)
        GLES30.glUniform3f(u.uSunColor, atm.sunR, atm.sunG, atm.sunB)
        GLES30.glUniform1f(u.uSunIntensity, atm.sunIntensity)
        GLES30.glUniform3f(u.uAmbientSky, atm.ambientSkyR, atm.ambientSkyG, atm.ambientSkyB)
        GLES30.glUniform3f(u.uAmbientGround, atm.ambientGroundR, atm.ambientGroundG, atm.ambientGroundB)
        GLES30.glUniform3f(u.uFogColor, atm.fogR, atm.fogG, atm.fogB)
        GLES30.glUniform1f(u.uFogDensity, atm.fogDensity)
        GLES30.glUniform1i(u.uNumLights, activeLightCount)
        if (activeLightCount > 0) {
            GLES30.glUniform4fv(u.uLightPosRad, activeLightCount, lightPosRad, 0)
            GLES30.glUniform3fv(u.uLightCol, activeLightCount, lightCol, 0)
        }
    }

    private fun setTransform(x: Float, y: Float, z: Float, yawDeg: Float, sx: Float, sy: Float, sz: Float) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        if (yawDeg != 0f) Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
    }

    private fun drawMeshPbr(
        mesh: GlMesh,
        ar: Float, ag: Float, ab: Float,
        er: Float, eg: Float, eb: Float,
        metallic: Float, roughness: Float, texMix: Float
    ) {
        GLES30.glUniformMatrix4fv(uEntityModel, 1, false, modelMatrix, 0)
        GLES30.glUniform3f(uEntityAlbedo, ar, ag, ab)
        GLES30.glUniform3f(uEntityEmissive, er, eg, eb)
        GLES30.glUniform1f(uEntityMetallic, metallic)
        GLES30.glUniform1f(uEntityRoughness, roughness)
        GLES30.glUniform1f(uEntityTexMix, texMix)
        mesh.draw()
    }

    private fun drawMeshVfx(mesh: GlMesh, r: Float, g: Float, b: Float, alpha: Float, coreGlow: Float) {
        GLES30.glUniformMatrix4fv(uVfxModel, 1, false, modelMatrix, 0)
        GLES30.glUniform3f(uVfxColor, r, g, b)
        GLES30.glUniform1f(uVfxAlpha, alpha)
        GLES30.glUniform1f(uVfxCoreGlow, coreGlow)
        mesh.draw()
    }

    private fun initSkyQuad() {
        val quad = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val vaos = IntArray(1)
        val vbos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        GLES30.glGenBuffers(1, vbos, 0)
        skyVao = vaos[0]
        skyVbo = vbos[0]
        GLES30.glBindVertexArray(skyVao)
        val buf = ByteBuffer.allocateDirect(quad.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(quad)
        buf.position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, skyVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 2 * 4, 0)
        GLES30.glBindVertexArray(0)
    }

    private fun createSolidFallbackTexture(r: Int, g: Int, b: Int): Int {
        val texIds = IntArray(1)
        GLES30.glGenTextures(1, texIds, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texIds[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        val pixel = ByteBuffer.allocateDirect(4).apply {
            put(r.toByte()); put(g.toByte()); put(b.toByte()); put(255.toByte())
            position(0)
        }
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixel)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return texIds[0]
    }

    private fun enqueueAsyncTextureDecode(texId: Int, resId: Int) {
        val appContext = context.applicationContext
        texDecodeExecutor.execute {
            try {
                val opts = BitmapFactory.Options().apply {
                    inScaled = false
                    inSampleSize = 2
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                val bmp = BitmapFactory.decodeResource(appContext.resources, resId, opts)
                if (bmp != null) {
                    pendingTextureUploads.offer(PendingTextureUpload(texId, bmp))
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun uploadBitmapToTexture(texId: Int, bmp: Bitmap) {
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }
}
