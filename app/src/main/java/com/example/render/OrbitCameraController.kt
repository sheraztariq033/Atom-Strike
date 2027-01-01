package com.example.render

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Smooth spherical orbit camera controller framing the battlefield with responsive
 * two-finger touch orbit & pinch zoom that never disrupts single-finger aiming or combat controls.
 *
 * Exports per-frame screen-space angular velocity so the post-processing pipeline can apply
 * subtle camera-driven motion blur during fast pans/orbits.
 */
class OrbitCameraController {
    var targetYawOffsetDeg: Float = 0f
        private set
    var targetPitchOffsetDeg: Float = 0f
        private set
    var targetZoomScale: Float = 1.0f
        private set

    var currentYawOffsetDeg: Float = 0f
        private set
    var currentPitchOffsetDeg: Float = 0f
        private set
    var currentZoomScale: Float = 1.0f
        private set

    /** Normalized screen-space camera motion velocity for post-process velocity motion blur. */
    var motionBlurVelX: Float = 0f
        private set
    var motionBlurVelY: Float = 0f
        private set

    private var autoOrbitIdleTimer: Float = 2.0f
    private var autoOrbitPhase: Float = 0f

    val isOrbited: Boolean
        get() =
            kotlin.math.abs(currentYawOffsetDeg) > 1.0f ||
                kotlin.math.abs(currentPitchOffsetDeg) > 1.0f ||
                kotlin.math.abs(currentZoomScale - 1.0f) > 0.03f

    /**
     * Applies a two-finger orbit drag delta in screen pixels (or normalized deltas).
     */
    fun applyOrbitDrag(
        deltaX: Float,
        deltaY: Float,
    ) {
        autoOrbitIdleTimer = 0f
        targetYawOffsetDeg = (targetYawOffsetDeg + deltaX * YAW_SENSITIVITY_DEG_PER_PX).coerceIn(MIN_YAW_DEG, MAX_YAW_DEG)
        targetPitchOffsetDeg = (targetPitchOffsetDeg + deltaY * PITCH_SENSITIVITY_DEG_PER_PX).coerceIn(MIN_PITCH_DEG, MAX_PITCH_DEG)
    }

    /**
     * Applies a pinch zoom scale factor (> 1 zooms in, < 1 zooms out).
     */
    fun applyPinchZoom(scaleFactor: Float) {
        if (scaleFactor <= 0.01f) return
        autoOrbitIdleTimer = 0f
        targetZoomScale = (targetZoomScale / scaleFactor).coerceIn(MIN_ZOOM_SCALE, MAX_ZOOM_SCALE)
    }

    /**
     * Smoothly resets the orbit camera back to the default tactical framing.
     */
    fun resetOrbit() {
        targetYawOffsetDeg = 0f
        targetPitchOffsetDeg = 0f
        targetZoomScale = 1.0f
    }

    /**
     * Immediately adopts an exact orbit orientation (e.g., when seamlessly handing off from the
     * live 3D lobby demo camera into active gameplay) without snapping back or inducing blur.
     */
    fun adoptOrientation(
        yawOffsetDeg: Float,
        pitchOffsetDeg: Float = currentPitchOffsetDeg,
        zoomScale: Float = currentZoomScale,
    ) {
        val clampedYaw = normalizeAngleDeg(yawOffsetDeg).coerceIn(MIN_YAW_DEG, MAX_YAW_DEG)
        val clampedPitch = pitchOffsetDeg.coerceIn(MIN_PITCH_DEG, MAX_PITCH_DEG)
        val clampedZoom = zoomScale.coerceIn(MIN_ZOOM_SCALE, MAX_ZOOM_SCALE)
        targetYawOffsetDeg = clampedYaw
        currentYawOffsetDeg = clampedYaw
        targetPitchOffsetDeg = clampedPitch
        currentPitchOffsetDeg = clampedPitch
        targetZoomScale = clampedZoom
        currentZoomScale = clampedZoom
        motionBlurVelX = 0f
        motionBlurVelY = 0f
    }

    private fun normalizeAngleDeg(deg: Float): Float {
        var a = deg % 360f
        if (a > 180f) a -= 360f
        if (a < -180f) a += 360f
        return a
    }

    /**
     * Steps damped spherical interpolation and computes camera-velocity motion blur vector.
     * When [autoOrbit] is true (Lobby showcase) and [reducedMotion] is false, smoothly drifts
     * around the stronghold unless the user is actively dragging.
     */
    fun step(
        dt: Float,
        reducedMotion: Boolean = false,
        autoOrbit: Boolean = false,
    ) {
        if (dt <= 0f) {
            motionBlurVelX = 0f
            motionBlurVelY = 0f
            return
        }
        if (autoOrbit && !reducedMotion) {
            autoOrbitIdleTimer += dt
            if (autoOrbitIdleTimer > 1.8f) {
                autoOrbitPhase += dt * 0.24f
                val driftTarget = sin(autoOrbitPhase) * 26f
                targetYawOffsetDeg += (driftTarget - targetYawOffsetDeg) * (dt * 0.85f).coerceIn(0f, 1f)
            }
        }
        val prevYaw = currentYawOffsetDeg
        val prevPitch = currentPitchOffsetDeg
        val k = if (reducedMotion) 1f else (dt * ORBIT_DAMPING).coerceIn(0f, 1f)
        currentYawOffsetDeg += (targetYawOffsetDeg - currentYawOffsetDeg) * k
        currentPitchOffsetDeg += (targetPitchOffsetDeg - currentPitchOffsetDeg) * k
        currentZoomScale += (targetZoomScale - currentZoomScale) * k

        if (reducedMotion) {
            motionBlurVelX = 0f
            motionBlurVelY = 0f
        } else {
            val safeDt = dt.coerceAtLeast(0.004f)
            val yawRate = (currentYawOffsetDeg - prevYaw) / safeDt
            val pitchRate = (currentPitchOffsetDeg - prevPitch) / safeDt
            motionBlurVelX = (yawRate * 0.00038f).coerceIn(-MAX_BLUR_UV, MAX_BLUR_UV)
            motionBlurVelY = (pitchRate * 0.00028f).coerceIn(-MAX_BLUR_UV, MAX_BLUR_UV)
        }
    }

    /**
     * Transforms a base [AtomStrikeRenderer.CameraPose] by the current damped spherical orbit offsets
     * around the pose's look target, preserving safe ground clearance.
     */
    internal fun applyToPose(base: AtomStrikeRenderer.CameraPose): AtomStrikeRenderer.CameraPose {
        val dx = base.eyeX - base.targetX
        val dy = base.eyeY - base.targetY
        val dz = base.eyeZ - base.targetZ
        val baseRadius = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1f)
        val horizDist = sqrt(dx * dx + dz * dz).coerceAtLeast(0.001f)

        val baseYaw = kotlin.math.atan2(dx, dz)
        val basePitch = kotlin.math.atan2(dy, horizDist)

        val finalYaw = baseYaw + currentYawOffsetDeg * DEG_TO_RAD
        val finalPitch = (basePitch + currentPitchOffsetDeg * DEG_TO_RAD).coerceIn(MIN_ELEVATION_RAD, MAX_ELEVATION_RAD)
        val finalRadius = (baseRadius * currentZoomScale).coerceIn(10f, 52f)

        val cosPitch = cos(finalPitch)
        val eyeX = base.targetX + sin(finalYaw) * cosPitch * finalRadius
        val eyeY = (base.targetY + sin(finalPitch) * finalRadius).coerceAtLeast(4.2f)
        val eyeZ = base.targetZ + cos(finalYaw) * cosPitch * finalRadius

        return AtomStrikeRenderer.CameraPose(
            eyeX = eyeX,
            eyeY = eyeY,
            eyeZ = eyeZ,
            targetX = base.targetX,
            targetY = base.targetY,
            targetZ = base.targetZ,
        )
    }

    companion object {
        const val MIN_YAW_DEG = -180f
        const val MAX_YAW_DEG = 180f
        const val MIN_PITCH_DEG = -14f
        const val MAX_PITCH_DEG = 20f
        const val MIN_ZOOM_SCALE = 0.72f
        const val MAX_ZOOM_SCALE = 1.32f
        private const val YAW_SENSITIVITY_DEG_PER_PX = 0.16f
        private const val PITCH_SENSITIVITY_DEG_PER_PX = 0.11f
        private const val ORBIT_DAMPING = 9.5f
        private const val MAX_BLUR_UV = 0.024f
        private const val DEG_TO_RAD = (PI / 180.0).toFloat()
        private const val MIN_ELEVATION_RAD = (14.0 * PI / 180.0).toFloat()
        private const val MAX_ELEVATION_RAD = (64.0 * PI / 180.0).toFloat()
    }
}
