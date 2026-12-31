package com.example.render

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.View
import com.example.R
import com.example.game.GamePhase
import com.example.game.GameSimulation

@SuppressLint("ViewConstructor")
class AtomStrikeGlView(
    context: Context,
    private val simulation: GameSimulation,
    onCoreShaderFailure: (() -> Unit)? = null,
) : GLSurfaceView(context) {
    val renderer: AtomStrikeRenderer

    private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var orbitActive: Boolean = false
    private var lastOrbitMidX: Float = 0f
    private var lastOrbitMidY: Float = 0f
    private var lastPinchSpan: Float = 0f
    private var lastSingleX: Float = 0f
    private var lastSingleY: Float = 0f

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 0, 16, 0)
        preserveEGLContextOnPause = true
        contentDescription = context.getString(R.string.battlefield_content_description)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        renderer = AtomStrikeRenderer(context.applicationContext, simulation, onCoreShaderFailure)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    fun dispose() {
        renderer.dispose()
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                orbitActive = false
                val index = event.actionIndex
                activePointerId = event.getPointerId(index)
                lastSingleX = event.getX(index)
                lastSingleY = event.getY(index)
                if (simulation.phase != GamePhase.TITLE) {
                    simulation.onBattlefieldScreenTouchDown(lastSingleX, lastSingleY)
                }
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                val index = event.actionIndex
                if (activePointerId == MotionEvent.INVALID_POINTER_ID) {
                    activePointerId = event.getPointerId(index)
                    lastSingleX = event.getX(index)
                    lastSingleY = event.getY(index)
                    if (simulation.phase != GamePhase.TITLE) {
                        simulation.onBattlefieldScreenTouchDown(lastSingleX, lastSingleY)
                    }
                } else {
                    if (event.pointerCount == 2) {
                        lastOrbitMidX = (event.getX(0) + event.getX(1)) * 0.5f
                        lastOrbitMidY = (event.getY(0) + event.getY(1)) * 0.5f
                        val dx = event.getX(1) - event.getX(0)
                        val dy = event.getY(1) - event.getY(0)
                        lastPinchSpan = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
                    }
                    if (simulation.phase != GamePhase.TITLE) {
                        simulation.onBattlefieldScreenSecondaryTap(event.getX(index), event.getY(index))
                    }
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2) {
                    val midX = (event.getX(0) + event.getX(1)) * 0.5f
                    val midY = (event.getY(0) + event.getY(1)) * 0.5f
                    val dx = event.getX(1) - event.getX(0)
                    val dy = event.getY(1) - event.getY(0)
                    val span = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
                    val moveX = midX - lastOrbitMidX
                    val moveY = midY - lastOrbitMidY
                    val spanDelta = kotlin.math.abs(span - lastPinchSpan)
                    if (!orbitActive && (moveX * moveX + moveY * moveY > 144f || spanDelta > 18f)) {
                        orbitActive = true
                    }
                    if (orbitActive) {
                        renderer.orbitCamera.applyOrbitDrag(moveX, moveY)
                        if (lastPinchSpan > 20f && span > 20f) {
                            renderer.orbitCamera.applyPinchZoom(span / lastPinchSpan)
                        }
                    }
                    lastOrbitMidX = midX
                    lastOrbitMidY = midY
                    lastPinchSpan = span
                    return true
                }
                if (!orbitActive && activePointerId != MotionEvent.INVALID_POINTER_ID) {
                    val index = event.findPointerIndex(activePointerId)
                    if (index >= 0) {
                        val x = event.getX(index)
                        val y = event.getY(index)
                        if (simulation.phase == GamePhase.TITLE) {
                            renderer.orbitCamera.applyOrbitDrag(x - lastSingleX, y - lastSingleY)
                        } else {
                            simulation.onBattlefieldScreenTouchMove(x, y)
                        }
                        lastSingleX = x
                        lastSingleY = y
                    }
                }
                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {
                if (event.pointerCount <= 2) {
                    orbitActive = false
                }
                val actionIndex = event.actionIndex
                val liftedPointerId = event.getPointerId(actionIndex)
                if (liftedPointerId == activePointerId) {
                    val newIndex = if (actionIndex == 0) 1 else 0
                    if (newIndex < event.pointerCount) {
                        activePointerId = event.getPointerId(newIndex)
                        simulation.onBattlefieldScreenTouchMove(event.getX(newIndex), event.getY(newIndex))
                    } else {
                        activePointerId = MotionEvent.INVALID_POINTER_ID
                        simulation.onBattlefieldTouchUp()
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                orbitActive = false
                activePointerId = MotionEvent.INVALID_POINTER_ID
                simulation.onBattlefieldTouchUp()
                performClick()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                orbitActive = false
                activePointerId = MotionEvent.INVALID_POINTER_ID
                simulation.onBattlefieldTouchUp()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
