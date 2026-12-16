package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Upgrade
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BattleMap
import com.example.data.EnemyEvolutionCatalog
import com.example.data.SettlementBranch
import com.example.data.SettlementCatalog
import com.example.data.SettlementProgressEntity
import com.example.game.EarthGlobeMath
import com.example.game.GlobeInertia
import com.example.game.GlobePinHitCandidate
import com.example.game.GlobeRotation
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.ObsidianBackdrop
import com.example.ui.theme.OrdnanceAmber
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SupplyEmerald
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Landscape split-view Interactive Finger-Rotatable 3D Post-Nuclear Earth Globe.
 * Left 58%: Drag-to-rotate 3D globe with inertia, continents, wasteland vs. lush green
 * terraformed zones, and tappable 3D settlement & villain pins.
 * Right 42%: Selected sector stronghold artwork, villain overlord portrait, terraforming
 * greenery bar, 1,200-upgrade progress, and direct Deploy / Upgrades CTAs.
 */
@Composable
fun EarthGlobeOverlay(
    selectedMap: BattleMap,
    settlements: Map<BattleMap, SettlementProgressEntity>,
    alloyBalance: Int,
    onSelectMap: (BattleMap) -> Unit,
    onOpenUpgrades: (BattleMap) -> Unit,
    onDeployMission: (BattleMap) -> Unit,
    onClose: () -> Unit,
) {
    val specs = remember { SettlementCatalog.settlements }
    val selectedSpec = remember(selectedMap) { SettlementCatalog.specFor(selectedMap) }
    val selectedEntity =
        settlements[selectedMap]
            ?: SettlementProgressEntity(
                mapName = selectedMap.name,
                isReclaimed = selectedMap == BattleMap.NEW_YORK,
            )
    val selectedTier = selectedEntity.strongholdTierEnum()
    val reducedMotion = LocalReducedMotion.current
    val currentOnSelectMap by rememberUpdatedState(onSelectMap)

    val initialFocus = remember(selectedSpec) { EarthGlobeMath.rotationToFocus(selectedSpec.latDeg, selectedSpec.lonDeg) }
    var rotation by remember { mutableStateOf(initialFocus) }
    var targetFocus by remember { mutableStateOf<GlobeRotation?>(null) }
    var inertia by remember { mutableStateOf(GlobeInertia()) }
    var isDragging by remember { mutableStateOf(false) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var pulsePhase by remember { mutableFloatStateOf(0f) }

    // Smoothly focus globe whenever selectedMap changes from quick-jump pills
    LaunchedEffect(selectedMap) {
        val spec = SettlementCatalog.specFor(selectedMap)
        targetFocus = EarthGlobeMath.rotationToFocus(spec.latDeg, spec.lonDeg)
        inertia = GlobeInertia()
    }

    val isPhysicsActive =
        !isDragging &&
            (
                targetFocus != null ||
                    kotlin.math.abs(inertia.yawVelocityRadPerSec) > 0.01f ||
                    kotlin.math.abs(inertia.pitchVelocityRadPerSec) > 0.01f
            )

    // Physics loop for finger-drag inertia and focus-snap easing (idles cleanly at rest)
    LaunchedEffect(isPhysicsActive) {
        if (!isPhysicsActive) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dt =
                    if (lastNanos == 0L) {
                        0.016f
                    } else {
                        ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                    }
                lastNanos = frameNanos
                pulsePhase = (pulsePhase + dt * 3.2f) % 6.28318f

                val focus = targetFocus
                if (focus != null) {
                    val next = EarthGlobeMath.lerpRotation(rotation, focus, (dt * 7.5f).coerceIn(0f, 1f))
                    rotation = next
                    val dYaw = kotlin.math.abs(EarthGlobeMath.shortestAngleDelta(next.yawRad, focus.yawRad))
                    val dPitch = kotlin.math.abs(next.pitchRad - focus.pitchRad)
                    if (dYaw < 0.008f && dPitch < 0.008f) {
                        rotation = focus
                        targetFocus = null
                    }
                } else if (kotlin.math.abs(inertia.yawVelocityRadPerSec) > 0.01f ||
                    kotlin.math.abs(inertia.pitchVelocityRadPerSec) > 0.01f
                ) {
                    val (nextRot, nextInertia) = EarthGlobeMath.stepInertia(rotation, inertia, dt)
                    rotation = nextRot
                    inertia = nextInertia
                }
            }
            if (targetFocus == null &&
                kotlin.math.abs(inertia.yawVelocityRadPerSec) <= 0.01f &&
                kotlin.math.abs(inertia.pitchVelocityRadPerSec) <= 0.01f
            ) {
                break
            }
        }
    }

    val reclaimedCount = remember(settlements) { settlements.values.count { it.isReclaimed }.coerceAtLeast(1) }
    val globalTerraforming =
        remember(settlements) {
            if (settlements.isEmpty()) {
                0
            } else {
                (settlements.values.sumOf { it.terraformingPercent } / BattleMap.entries.size).coerceIn(0, 100)
            }
        }
    val totalGlobalUpgrades = remember(settlements) { settlements.values.sumOf { it.totalUpgradeLevels } }
    val enemyThreatProfile =
        remember(selectedMap, reclaimedCount, selectedEntity.missionsCompleted, selectedEntity.totalUpgradeLevels) {
            EnemyEvolutionCatalog.computeSectorThreatProfile(
                map = selectedMap,
                reclaimedSettlementCount = reclaimedCount,
                wave = (selectedEntity.missionsCompleted + 1).coerceAtLeast(1),
                settlementTotalUpgrades = selectedEntity.totalUpgradeLevels,
            )
        }

    TacticalModalDialog(
        paneTitle = "Post-Nuclear Earth Globe",
        onDismissRequest = onClose,
        style = TacticalModalStyle.CENTERED,
        dismissOnBackPress = true,
        dismissOnClickOutside = false,
        testTag = "earth_globe_modal",
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0xFF0A1624), Color(0xFF050A12), Color(0xFF03060B)),
                        ),
                    ).windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // LEFT 58%: Interactive Finger-Rotatable 3D Earth Globe Viewport
                Box(
                    modifier =
                        Modifier
                            .weight(0.58f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF040911))
                            .border(1.2.dp, CarbonBorder.copy(alpha = 0.85f), RoundedCornerShape(14.dp)),
                ) {
                    Canvas(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .testTag("earth_globe_canvas")
                                .onSizeChanged { canvasSize = it }
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDragStart = {
                                            isDragging = true
                                            targetFocus = null
                                        },
                                        onDragEnd = { isDragging = false },
                                        onDragCancel = { isDragging = false },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            val rPx = min(canvasSize.width, canvasSize.height).coerceAtLeast(120) * 0.39f
                                            rotation =
                                                EarthGlobeMath.applyDragDelta(
                                                    current = rotation,
                                                    dragDeltaX = dragAmount.x,
                                                    dragDeltaY = dragAmount.y,
                                                    radiusPx = rPx,
                                                )
                                            inertia =
                                                GlobeInertia(
                                                    yawVelocityRadPerSec = (dragAmount.x / rPx * 8.5f).coerceIn(-4.5f, 4.5f),
                                                    pitchVelocityRadPerSec = (dragAmount.y / rPx * 8.5f).coerceIn(-3.0f, 3.0f),
                                                )
                                        },
                                    )
                                }.pointerInput(specs) {
                                    val hitRadiusPx = 28.dp.toPx()
                                    detectTapGestures { tapOffset ->
                                        val w = canvasSize.width.toFloat()
                                        val h = canvasSize.height.toFloat()
                                        if (w <= 0f || h <= 0f) return@detectTapGestures
                                        val cx = w * 0.5f
                                        val cy = h * 0.52f
                                        val radius = min(w, h) * 0.39f
                                        val pins =
                                            specs.map { spec ->
                                                val proj =
                                                    EarthGlobeMath.projectLatLon(
                                                        latDeg = spec.latDeg,
                                                        lonDeg = spec.lonDeg,
                                                        rotation = rotation,
                                                        centerX = cx,
                                                        centerY = cy,
                                                        radiusPx = radius,
                                                    )
                                                GlobePinHitCandidate(spec.map, proj)
                                            }
                                        val hitMap = EarthGlobeMath.hitTestPin(tapOffset.x, tapOffset.y, pins, hitRadiusPx = hitRadiusPx)
                                        if (hitMap != null) {
                                            currentOnSelectMap(hitMap)
                                        }
                                    }
                                },
                    ) {
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.52f
                        val radius = min(size.width, size.height) * 0.39f
                        val greenRatio = (globalTerraforming / 100f).coerceIn(0f, 1f)

                        // 1. Starfield backdrop
                        for (i in 0 until 44) {
                            val sx = ((i * 197 + 31) % 997) / 997f * size.width
                            val sy = ((i * 353 + 73) % 991) / 991f * size.height
                            val alpha = 0.22f + ((i * 29) % 10) * 0.055f
                            drawCircle(Color.White.copy(alpha = alpha), radius = if (i % 5 == 0) 1.8f else 1.1f, center = Offset(sx, sy))
                        }

                        // 2. Atmospheric halo (shifts from irradiated amber to lush emerald-cyan as Earth heals)
                        val atmoColor =
                            Color(
                                red = 0.85f * (1f - greenRatio) + 0.18f * greenRatio,
                                green = 0.42f * (1f - greenRatio) + 0.92f * greenRatio,
                                blue = 0.22f * (1f - greenRatio) + 0.72f * greenRatio,
                                alpha = 0.34f,
                            )
                        drawCircle(
                            brush =
                                Brush.radialGradient(
                                    colors = listOf(atmoColor, atmoColor.copy(alpha = 0.08f), Color.Transparent),
                                    center = Offset(cx, cy),
                                    radius = radius * 1.24f,
                                ),
                            radius = radius * 1.24f,
                            center = Offset(cx, cy),
                        )

                        // 3. Ocean sphere with 3D sunlit terminator shading
                        val oceanLight =
                            Color(
                                red = 0.09f * (1f - greenRatio) + 0.07f * greenRatio,
                                green = 0.20f * (1f - greenRatio) + 0.34f * greenRatio,
                                blue = 0.32f * (1f - greenRatio) + 0.48f * greenRatio,
                            )
                        drawCircle(
                            brush =
                                Brush.radialGradient(
                                    colors = listOf(oceanLight, Color(0xFF0A192A), Color(0xFF030810)),
                                    center = Offset(cx - radius * 0.28f, cy - radius * 0.26f),
                                    radius = radius * 1.25f,
                                ),
                            radius = radius,
                            center = Offset(cx, cy),
                        )

                        // 4. Lat/Lon holographic graticule grid
                        val gridColor = Color(0x224CD7F6)
                        for (lat in listOf(-60f, -30f, 0f, 30f, 60f)) {
                            val path = Path()
                            var started = false
                            var lon = -180f
                            while (lon <= 180f) {
                                val p = EarthGlobeMath.projectLatLon(lat, lon, rotation, cx, cy, radius)
                                if (p.isVisible) {
                                    if (!started) {
                                        path.moveTo(p.screenX, p.screenY)
                                        started = true
                                    } else {
                                        path.lineTo(p.screenX, p.screenY)
                                    }
                                } else {
                                    started = false
                                }
                                lon += 10f
                            }
                            drawPath(path, gridColor, style = Stroke(width = 1f))
                        }
                        for (lon in -150..180 step 30) {
                            val path = Path()
                            var started = false
                            var lat = -80f
                            while (lat <= 80f) {
                                val p = EarthGlobeMath.projectLatLon(lat, lon.toFloat(), rotation, cx, cy, radius)
                                if (p.isVisible) {
                                    if (!started) {
                                        path.moveTo(p.screenX, p.screenY)
                                        started = true
                                    } else {
                                        path.lineTo(p.screenX, p.screenY)
                                    }
                                } else {
                                    started = false
                                }
                                lat += 10f
                            }
                            drawPath(path, gridColor, style = Stroke(width = 1f))
                        }

                        // 5. Projected 3D Continents (wasteland ash/ochre transitioning to emerald)
                        val landFill =
                            Color(
                                red = 0.36f * (1f - greenRatio) + 0.14f * greenRatio,
                                green = 0.26f * (1f - greenRatio) + 0.56f * greenRatio,
                                blue = 0.18f * (1f - greenRatio) + 0.32f * greenRatio,
                                alpha = 0.82f,
                            )
                        val landStroke =
                            Color(
                                red = 0.72f * (1f - greenRatio) + 0.32f * greenRatio,
                                green = 0.44f * (1f - greenRatio) + 0.92f * greenRatio,
                                blue = 0.24f * (1f - greenRatio) + 0.58f * greenRatio,
                                alpha = 0.85f,
                            )
                        for (continentPoints in EarthGlobeMath.continentPolygons) {
                            val projected =
                                continentPoints.map { (lat, lon) ->
                                    EarthGlobeMath.projectLatLon(lat, lon, rotation, cx, cy, radius)
                                }
                            val visiblePoints = projected.filter { it.isVisible }
                            if (visiblePoints.size >= 3) {
                                val path = Path()
                                var first = true
                                for (pt in projected) {
                                    if (pt.isVisible) {
                                        if (first) {
                                            path.moveTo(pt.screenX, pt.screenY)
                                            first = false
                                        } else {
                                            path.lineTo(pt.screenX, pt.screenY)
                                        }
                                    }
                                }
                                path.close()
                                drawPath(path, landFill)
                                drawPath(path, landStroke, style = Stroke(width = 1.6f))
                            }
                        }

                        // 6. Terraformed Lush Green Biosphere Auras around reclaimed sectors
                        for (spec in specs) {
                            val entity = settlements[spec.map]
                            val terraform = entity?.terraformingPercent ?: 0
                            val reclaimed = entity?.isReclaimed ?: (spec.map == BattleMap.NEW_YORK)
                            val proj = EarthGlobeMath.projectLatLon(spec.latDeg, spec.lonDeg, rotation, cx, cy, radius)
                            if (proj.isVisible && (reclaimed || terraform > 0)) {
                                val glowR = radius * (0.09f + (terraform / 100f) * 0.15f)
                                drawCircle(
                                    brush =
                                        Brush.radialGradient(
                                            colors =
                                                listOf(
                                                    SupplyEmerald.copy(alpha = 0.58f),
                                                    SupplyEmerald.copy(alpha = 0.18f),
                                                    Color.Transparent,
                                                ),
                                            center = Offset(proj.screenX, proj.screenY),
                                            radius = glowR,
                                        ),
                                    radius = glowR,
                                    center = Offset(proj.screenX, proj.screenY),
                                )
                            }
                        }

                        // 7. Outer globe rim highlight
                        drawCircle(
                            color = AegisCyan.copy(alpha = 0.55f),
                            radius = radius,
                            center = Offset(cx, cy),
                            style = Stroke(width = 2.0f),
                        )

                        // 8. Interactive 3D Settlement & Villain Pins
                        val pulse = 0.72f + 0.28f * sin(pulsePhase)
                        for (spec in specs) {
                            val proj = EarthGlobeMath.projectLatLon(spec.latDeg, spec.lonDeg, rotation, cx, cy, radius)
                            if (!proj.isVisible) continue
                            val entity = settlements[spec.map]
                            val reclaimed = entity?.isReclaimed ?: (spec.map == BattleMap.NEW_YORK)
                            val terraform = entity?.terraformingPercent ?: 0
                            val isSelected = spec.map == selectedMap
                            val pinColor =
                                when {
                                    terraform >= 50 -> SupplyEmerald
                                    reclaimed -> AegisCyan
                                    else -> SignalCrimson
                                }
                            val baseR = if (isSelected) 9.5f else 6.5f
                            if (isSelected) {
                                drawCircle(
                                    color = OrdnanceAmber.copy(alpha = 0.85f * pulse),
                                    radius = baseR * 2.1f,
                                    center = Offset(proj.screenX, proj.screenY),
                                    style = Stroke(width = 2.2f),
                                )
                            }
                            drawCircle(
                                color = pinColor.copy(alpha = 0.30f * pulse),
                                radius = baseR * 1.55f,
                                center = Offset(proj.screenX, proj.screenY),
                            )
                            drawCircle(
                                color = pinColor,
                                radius = baseR,
                                center = Offset(proj.screenX, proj.screenY),
                            )
                            drawCircle(
                                color = Color.White,
                                radius = baseR * 0.36f,
                                center = Offset(proj.screenX, proj.screenY),
                            )
                        }
                    }

                    // Top-left planetary telemetry header
                    Column(
                        modifier =
                            Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xCC07111C))
                                .border(1.dp, AegisCyan.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Default.Public, contentDescription = null, tint = AegisCyan, modifier = Modifier.size(15.dp))
                            Text(
                                text = "POST-NUCLEAR EARTH · 3D GLOBE",
                                color = HudTextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.1.sp,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "HAVENS $reclaimedCount/10",
                                color = AegisCyan,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            Text(
                                text = "BIOSPHERE $globalTerraforming%",
                                color = SupplyEmerald,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            Text(
                                text = "UPGRADES $totalGlobalUpgrades",
                                color = OrdnanceAmber,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }

                    // Bottom-left rotation controls & gesture hint
                    Row(
                        modifier =
                            Modifier
                                .align(Alignment.BottomStart)
                                .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlobeQuickButton(label = "◀ SPIN") {
                            targetFocus = null
                            rotation = rotation.copy(yawRad = EarthGlobeMath.normalizeAngle(rotation.yawRad - 0.52f))
                        }
                        GlobeQuickButton(label = "FOCUS") {
                            targetFocus = EarthGlobeMath.rotationToFocus(selectedSpec.latDeg, selectedSpec.lonDeg)
                        }
                        GlobeQuickButton(label = "SPIN ▶") {
                            targetFocus = null
                            rotation = rotation.copy(yawRad = EarthGlobeMath.normalizeAngle(rotation.yawRad + 0.52f))
                        }
                        Text(
                            text = "DRAG TO ROTATE · TAP PIN",
                            color = HudTextMuted,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }

                // RIGHT 42%: Selected Sector Stronghold Artwork, Villain Threat & Actions
                Column(
                    modifier =
                        Modifier
                            .weight(0.42f)
                            .fillMaxHeight()
                            .testTag("earth_globe_detail_panel")
                            .clip(RoundedCornerShape(14.dp))
                            .background(CarbonSurface.copy(alpha = 0.94f))
                            .border(1.2.dp, CarbonBorder.copy(alpha = 0.9f), RoundedCornerShape(14.dp))
                            .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    // Header row: Sector Name + Close
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedSpec.settlementName.uppercase(),
                                color = HudTextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.8.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${selectedSpec.map.displayName} · ${selectedSpec.regionName}",
                                color = HudTextSecondary,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(OrdnanceAmber.copy(alpha = 0.16f))
                                        .border(1.dp, OrdnanceAmber.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 7.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = "$alloyBalance ALLOY",
                                    color = OrdnanceAmber,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Black,
                                )
                            }
                            Box(
                                modifier =
                                    Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color(0x33FFFFFF))
                                        .clickable(onClick = onClose)
                                        .testTag("earth_globe_close_button"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Close Globe",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }

                    // Stronghold Evolution Artwork Banner + Overlord Villain Portrait inset
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(106.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(
                                    1.2.dp,
                                    if (selectedEntity.isReclaimed) SupplyEmerald.copy(alpha = 0.7f) else SignalCrimson.copy(alpha = 0.7f),
                                    RoundedCornerShape(10.dp),
                                ),
                    ) {
                        Image(
                            painter = painterResource(id = selectedTier.artworkRes),
                            contentDescription = selectedTier.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(Color(0x55040911), Color(0x11040911), Color(0xDD040911)),
                                        ),
                                    ),
                        )
                        // Status pill top-left
                        val statusColor = if (selectedEntity.isReclaimed) SupplyEmerald else SignalCrimson
                        val statusLabel =
                            if (selectedEntity.isReclaimed) {
                                "RECLAIMED · TIER ${selectedTier.tierNumber}"
                            } else {
                                "HOSTILE WASTELAND"
                            }
                        Box(
                            modifier =
                                Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(statusColor.copy(alpha = 0.88f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = statusLabel,
                                color = Color(0xFF040911),
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.6.sp,
                            )
                        }
                        // Overlord Villain portrait inset top-right
                        Row(
                            modifier =
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xDD08101C))
                                    .border(1.dp, SignalCrimson.copy(alpha = 0.75f), RoundedCornerShape(8.dp))
                                    .padding(3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Image(
                                painter = painterResource(id = selectedSpec.overlordArchetype.portraitRes),
                                contentDescription = selectedSpec.overlordArchetype.label,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(6.dp)),
                            )
                            Column(modifier = Modifier.padding(end = 4.dp)) {
                                Text(
                                    text = "OVERLORD",
                                    color = SignalCrimson,
                                    fontSize = 7.sp,
                                    fontWeight = FontWeight.Black,
                                )
                                Text(
                                    text = selectedSpec.overlordArchetype.label,
                                    color = Color.White,
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        // Stronghold Tier label bottom-left
                        Text(
                            text = "${selectedTier.title.uppercase()} · ${selectedSpec.storyLore}",
                            color = HudTextPrimary,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier =
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                        )
                    }

                    // Progress bars: Terraforming Greenery & 1,200 Area Upgrades
                    Column(
                        modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        GlobeProgressBar(
                            label = "TERRAFORMING GREENERY",
                            valueText = "${selectedEntity.terraformingPercent}% LUSH",
                            fraction = (selectedEntity.terraformingPercent / 100f).coerceIn(0f, 1f),
                            color = SupplyEmerald,
                        )
                        GlobeProgressBar(
                            label = "SETTLEMENT UPGRADES",
                            valueText = "${selectedEntity.totalUpgradeLevels} / ${SettlementBranch.TOTAL_UPGRADES_PER_AREA}",
                            fraction =
                                (selectedEntity.totalUpgradeLevels.toFloat() / SettlementBranch.TOTAL_UPGRADES_PER_AREA).coerceIn(
                                    0f,
                                    1f,
                                ),
                            color = AegisCyan,
                        )
                        GlobeProgressBar(
                            label = "ENEMY EVOLUTION · ${enemyThreatProfile.stageLabel}",
                            valueText =
                                "LV ${enemyThreatProfile.totalEvolutionLevel} / ${enemyThreatProfile.maxEvolutionLevel} · " +
                                    "${enemyThreatProfile.regionalVariantCount} TYPES",
                            fraction =
                                (
                                    enemyThreatProfile.totalEvolutionLevel.toFloat() /
                                        enemyThreatProfile.maxEvolutionLevel
                                ).coerceIn(0f, 1f),
                            color = SignalCrimson,
                        )

                        // Quick-jump continent selector pills
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            for (spec in specs) {
                                val ent = settlements[spec.map]
                                val isSel = spec.map == selectedMap
                                val rec = ent?.isReclaimed ?: (spec.map == BattleMap.NEW_YORK)
                                val pillAccent = if (rec) SupplyEmerald else SignalCrimson
                                Box(
                                    modifier =
                                        Modifier
                                            .testTag("globe_sector_pill_${spec.map.name}")
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (isSel) pillAccent.copy(alpha = 0.25f) else Color(0x550C1726))
                                            .border(
                                                width = if (isSel) 1.5.dp else 1.dp,
                                                color = if (isSel) pillAccent else CarbonBorder,
                                                shape = RoundedCornerShape(6.dp),
                                            ).clickable { onSelectMap(spec.map) }
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = spec.map.displayName,
                                        color = if (isSel) Color.White else HudTextSecondary,
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    // Bottom Action Buttons: UPGRADES & TERRAFORM + DEPLOY MISSION
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val canUpgrade = selectedEntity.isReclaimed
                        Box(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .testTag("globe_open_upgrades_button")
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (canUpgrade) SupplyEmerald.copy(alpha = 0.18f) else Color(0x331B2635))
                                    .border(1.3.dp, if (canUpgrade) SupplyEmerald else CarbonBorder, RoundedCornerShape(9.dp))
                                    .clickable(enabled = canUpgrade) { onOpenUpgrades(selectedMap) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    Icons.Default.Park,
                                    contentDescription = null,
                                    tint = if (canUpgrade) SupplyEmerald else HudTextMuted,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = if (canUpgrade) "UPGRADE & PLANT" else "RECLAIM FIRST",
                                    color = if (canUpgrade) SupplyEmerald else HudTextMuted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 0.6.sp,
                                )
                            }
                        }
                        Box(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .testTag("globe_deploy_button")
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(OrdnanceAmber)
                                    .clickable { onDeployMission(selectedMap) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = ObsidianBackdrop,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = if (selectedEntity.isReclaimed) "DEFEND SECTOR" else "RECLAIM SECTOR",
                                    color = ObsidianBackdrop,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 0.6.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlobeQuickButton(
    label: String,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .clip(RoundedCornerShape(7.dp))
                .background(Color(0xCC091524))
                .border(1.dp, AegisCyan.copy(alpha = 0.55f), RoundedCornerShape(7.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            color = AegisCyan,
            fontSize = 9.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.6.sp,
        )
    }
}

@Composable
private fun GlobeProgressBar(
    label: String,
    valueText: String,
    fraction: Float,
    color: Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = label, color = HudTextSecondary, fontSize = 8.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.7.sp)
            Text(text = valueText, color = color, fontSize = 9.sp, fontWeight = FontWeight.Black)
        }
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0x33FFFFFF)),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                        .fillMaxHeight()
                        .background(color),
            )
        }
    }
}
