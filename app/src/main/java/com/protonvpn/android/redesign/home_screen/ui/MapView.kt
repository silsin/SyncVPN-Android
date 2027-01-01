/*
 * Copyright (c) 2024 Proton AG
 *
 * This file is part of ProtonVPN.
 *
 * ProtonVPN is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * ProtonVPN is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with ProtonVPN.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.protonvpn.android.redesign.home_screen.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.provider.Settings
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.protonvpn.android.R
import com.protonvpn.android.tv.main.CountryHighlight
import com.protonvpn.android.tv.main.CountryHighlightInfo
import com.protonvpn.android.tv.main.MapRegion
import com.protonvpn.android.tv.main.MapRendererConfig
import com.protonvpn.android.tv.main.RenderedMap
import com.protonvpn.android.tv.main.TvMapRenderer
import com.protonvpn.android.tv.main.translateNewToOldMapCoordinates
import com.protonvpn.android.tv.main.translateRegionPointToMapCoordinates
import com.protonvpn.android.utils.ViewUtils.toPx
import com.protonvpn.android.utils.inCoordsOf
import com.protonvpn.android.utils.scale
import com.protonvpn.android.utils.withPadding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

private val FUZZY_BORDER_COUNTRIES = setOf("India")

data class PinInfo(val pos: MapRegion, val highlight: CountryHighlight)

/**
 * The whole world is drawn once into one big bitmap; the user's drag / pinch / twist only moves a matrix over it.
 * The view is clamped so the screen is always completely covered by map (never an empty area), and nothing moves
 * on its own except when the app recentres the map on another place.
 */
class MapView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var renderedMap: RenderedMap? = null
    private var renderTimeInfo: Pair<Long, CountryHighlight?>? = null // when the highlight stage started
    private var animateOnNextPicture = false

    private var pins: List<PinInfo> = emptyList()
    private var markers: List<MapRegion> = emptyList()
    private var stage: CountryHighlight? = null
    private var stageKnown = false
    private var latestId = -1L
    private var sized = false
    private var worldPx = 2048

    // What the user sees: the world point in the middle of the screen, pixels per world unit, rotation in degrees.
    private var centerX = 0.5f
    private var centerY = TvMapRenderer.NORMAL_H / 2f
    private var pxPerUnit = 1f
    private var rotation = 0f
    private var hasView = false
    private var lastDefault: MapRegion? = null
    private var viewAnimator: ValueAnimator? = null

    private class FocusArgs(
        val region: MapRegion,
        val highlights: List<CountryHighlightInfo>?,
        val bias: Float,
    )
    private var focusArgs: FocusArgs? = null

    private val worldMatrix = Matrix()
    private val gestureMatrix = Matrix()
    private val inverseMatrix = Matrix()
    private val matrixValues = FloatArray(9)
    private val point = FloatArray(2)
    private val stateOut = FloatArray(4)
    private val worldRect = RectF(0f, 0f, 1f, TvMapRenderer.NORMAL_H)
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    // The app icon is rendered once into a small bitmap: drawing the adaptive icon drawable per marker per frame is slow.
    private val markerBitmap: Bitmap? by lazy {
        val size = ((MARKER_RADIUS - MARKER_RING_WIDTH) * 2).roundToInt().coerceAtLeast(1)
        // ic_launcher is the SyncVPN icon (ic_launcher_round is still the Proton one).
        ContextCompat.getDrawable(context, R.mipmap.ic_launcher)?.let { drawable ->
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { bitmap ->
                val canvas = Canvas(bitmap)
                val clip = android.graphics.Path().apply {
                    addCircle(size / 2f, size / 2f, size / 2f, android.graphics.Path.Direction.CW)
                }
                canvas.clipPath(clip)
                // An adaptive icon only shows its middle two thirds; draw it 1.5x so that part fills the circle.
                val grow = (size * 0.25f).roundToInt()
                drawable.setBounds(-grow, -grow, size + grow, size + grow)
                drawable.draw(canvas)
            }
        }
    }
    private val markerBackground = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val markerRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = MARKER_RING_WIDTH
    }

    /** Called with the marker index and the marker position in window pixels (x, y). */
    var onMarkerClick: ((Int, Float, Float) -> Unit)? = null

    /** Called when the user taps the map where there is no server marker. */
    var onEmptyTap: (() -> Unit)? = null
    private val markerScreenIndex = ArrayList<Int>()
    private val markerScreenX = ArrayList<Float>()
    private val markerScreenY = ArrayList<Float>()

    // ---- View state helpers ----

    private fun clampInto(cx: Float, cy: Float, s: Float, rot: Float, out: FloatArray) {
        var r = rot % 360f
        if (r > 180f) r -= 360f
        if (r <= -180f) r += 360f
        val w = width.toFloat()
        val h = height.toFloat()
        // Zoomed out no further than the world covering the unrotated screen.
        val minS = max(w / 1f, h / TvMapRenderer.NORMAL_H)
        val maxS = max(minS, worldPx * MAX_OVERSAMPLE)
        // Free movement: east-west wraps around the globe; north-south goes until the edge of the world
        // is in the middle of the screen (beyond the edge there is only sea).
        out[0] = cx - floor(cx)
        out[1] = cy.coerceIn(0f, TvMapRenderer.NORMAL_H)
        out[2] = s.coerceIn(minS, maxS)
        out[3] = r
    }

    /** The copy of world x that is nearest to the middle of the screen. */
    private fun nearestX(x: Float) = x + (centerX - x).roundToInt()

    private fun setState(cx: Float, cy: Float, s: Float, rot: Float) {
        clampInto(cx, cy, s, rot, stateOut)
        centerX = stateOut[0]; centerY = stateOut[1]; pxPerUnit = stateOut[2]; rotation = stateOut[3]
        hasView = true
        invalidate()
    }

    private fun buildMatrix(out: Matrix) {
        out.setTranslate(-centerX, -centerY)
        out.postScale(pxPerUnit, pxPerUnit)
        out.postRotate(rotation)
        out.postTranslate(width / 2f, height / 2f)
    }

    private fun setStateFromMatrix(m: Matrix) {
        if (!m.invert(inverseMatrix)) return
        m.getValues(matrixValues)
        val a = matrixValues[Matrix.MSCALE_X]
        val b = matrixValues[Matrix.MSKEW_Y]
        val s = hypot(a, b)
        if (s <= 0f) return
        point[0] = width / 2f; point[1] = height / 2f
        inverseMatrix.mapPoints(point)
        setState(point[0], point[1], s, Math.toDegrees(kotlin.math.atan2(b, a).toDouble()).toFloat())
    }

    /** Moves to a view (smoothly when there is already one on screen). */
    private fun goTo(cx: Float, cy: Float, s: Float, rot: Float, smooth: Boolean) {
        viewAnimator?.cancel()
        clampInto(cx, cy, s, rot, stateOut)
        val tx = stateOut[0]; val ty = stateOut[1]; val ts = stateOut[2]; val tr = stateOut[3]
        if (!smooth || !animate) {
            setState(tx, ty, ts, tr)
            return
        }
        val fx = centerX; val fy = centerY; val fs = pxPerUnit; val fr = rotation
        // Go the short way round the globe and round the compass.
        val dx = (tx - fx) - (tx - fx).roundToInt()
        val dr = (tr - fr) - ((tr - fr) / 360f).roundToInt() * 360f
        // Zoom is interpolated on a log scale so it feels even.
        viewAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = RECENTER_DURATION_MS
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener {
                val f = it.animatedValue as Float
                val ls = kotlin.math.exp(kotlin.math.ln(fs) + (kotlin.math.ln(ts) - kotlin.math.ln(fs)) * f)
                setState(fx + dx * f, fy + (ty - fy) * f, ls, fr + dr * f)
            }
            start()
        }
    }

    // ---- Touch: drag to move, pinch to zoom, two fingers to rotate ----

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downMarker = -1
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var moved = false
    private var prevDist = 0f
    private var prevAngle = 0f
    private var prevMidX = 0f
    private var prevMidY = 0f

    private fun markerAt(x: Float, y: Float): Int {
        val reach = MARKER_RADIUS * 1.8f
        var best = -1
        var bestDist = reach * reach
        for (i in markerScreenIndex.indices) {
            val dx = markerScreenX[i] - x
            val dy = markerScreenY[i] - y
            val d = dx * dx + dy * dy
            if (d <= bestDist) { bestDist = d; best = markerScreenIndex[i] }
        }
        return best
    }

    private fun startMultiTouch(event: MotionEvent) {
        val dx = event.getX(1) - event.getX(0)
        val dy = event.getY(1) - event.getY(0)
        prevDist = hypot(dx, dy).coerceAtLeast(1f)
        prevAngle = Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble()).toFloat()
        prevMidX = (event.getX(0) + event.getX(1)) / 2
        prevMidY = (event.getY(0) + event.getY(1)) / 2
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!hasView) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                viewAnimator?.cancel()
                downMarker = markerAt(event.x, event.y)
                downX = event.x; downY = event.y
                lastX = event.x; lastY = event.y
                moved = false
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount >= 2) {
                    moved = true
                    startMultiTouch(event)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2) {
                    val dx = event.getX(1) - event.getX(0)
                    val dy = event.getY(1) - event.getY(0)
                    val dist = hypot(dx, dy).coerceAtLeast(1f)
                    val angle = Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble()).toFloat()
                    val midX = (event.getX(0) + event.getX(1)) / 2
                    val midY = (event.getY(0) + event.getY(1)) / 2
                    buildMatrix(gestureMatrix)
                    gestureMatrix.postTranslate(midX - prevMidX, midY - prevMidY)
                    val factor = dist / prevDist
                    gestureMatrix.postScale(factor, factor, midX, midY)
                    if (ROTATION_ENABLED) gestureMatrix.postRotate(angle - prevAngle, midX, midY)
                    setStateFromMatrix(gestureMatrix)
                    prevDist = dist; prevAngle = angle; prevMidX = midX; prevMidY = midY
                } else {
                    if (!moved && hypot(event.x - downX, event.y - downY) > touchSlop) moved = true
                    if (moved) {
                        buildMatrix(gestureMatrix)
                        gestureMatrix.postTranslate(event.x - lastX, event.y - lastY)
                        setStateFromMatrix(gestureMatrix)
                    }
                    lastX = event.x; lastY = event.y
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                // Continue dragging with the finger that is still down.
                val remaining = if (event.actionIndex == 0) 1 else 0
                if (event.pointerCount > remaining) {
                    lastX = event.getX(remaining); lastY = event.getY(remaining)
                }
                if (event.pointerCount - 1 >= 2) startMultiTouch(event)
            }
            MotionEvent.ACTION_UP -> {
                if (downMarker >= 0 && !moved) {
                    performClick()
                    val at = markerScreenIndex.indexOf(downMarker)
                    if (at >= 0) {
                        val loc = IntArray(2)
                        getLocationInWindow(loc)
                        onMarkerClick?.invoke(downMarker, loc[0] + markerScreenX[at], loc[1] + markerScreenY[at])
                    }
                }
                if (downMarker < 0 && !moved) onEmptyTap?.invoke()
                downMarker = -1
                parent?.requestDisallowInterceptTouchEvent(false)
            }
            MotionEvent.ACTION_CANCEL -> {
                downMarker = -1
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    // ---- Rendering ----

    private val pinInterpolator = DecelerateInterpolator(1.5f)
    private val outerPinBitmapDisconnected by lazy { BitmapFactory.decodeResource(resources, R.drawable.map_pin_outer_disconnected) }
    private val outerPinBitmapProtected by lazy { BitmapFactory.decodeResource(resources, R.drawable.map_pin_outer_protected) }

    private lateinit var mapRenderer: TvMapRenderer
    private lateinit var elapsedClockMs: () -> Long
    private lateinit var pinColorPaints: Map<CountryHighlight, Paint>
    private var animate: Boolean = true
    private var mapBackground: Int = Color.BLACK

    fun init(
        config: MapRendererConfig,
        pinColorConfig: Map<CountryHighlight, Int>,
        fadeInDurationMs: Long,
        elapsedClockMs: () -> Long
    ) {
        this.elapsedClockMs = elapsedClockMs
        mapBackground = config.background
        this.pinColorPaints = pinColorConfig.mapValues { Paint().apply { color = it.value } }
        alpha = 0f
        animate = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        ) != 0f
        mapRenderer = TvMapRenderer(
            context,
            (context as ComponentActivity).lifecycleScope,
            config,
            FUZZY_BORDER_COUNTRIES
        ) { map, id ->
            if (id == latestId) {
                if (renderedMap == null) {
                    animate()
                        .alpha(1f)
                        .duration = fadeInDurationMs
                }
                renderedMap = map
                if (animateOnNextPicture || renderTimeInfo == null) {
                    renderTimeInfo = Pair(elapsedClockMs(), stage)
                    animateOnNextPicture = false
                }
                invalidate()
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0 || !::mapRenderer.isInitialized) return
        // Big enough to look sharp when the map covers the screen, small enough for memory / GPU texture limits.
        val coverWidth = max(w.toFloat(), h / TvMapRenderer.NORMAL_H)
        worldPx = coverWidth.roundToInt().coerceIn(MIN_WORLD_PX, MAX_WORLD_PX)
        val id = mapRenderer.updateSize(worldPx, (worldPx * TvMapRenderer.NORMAL_H).roundToInt())
        if (id != null) latestId = id
        sized = true
        lastDefault = null // the screen changed: recentre
        applyFocus()
    }

    private fun applyFocus() {
        val args = focusArgs ?: return
        if (!sized || width == 0 || height == 0) return

        val previousId = latestId
        val id = mapRenderer.update(newHighlights = args.highlights, newMapRegion = TvMapRenderer.FULL_REGION)
        latestId = id
        if (id != previousId) animateOnNextPicture = true

        val viewportNormalH = height / width.toFloat()
        val default = args.region.expandToAspectRatio(viewportNormalH, args.bias)
        if (default != lastDefault) {
            lastDefault = default
            val scale = max(width / default.w, max(width / 1f, height / TvMapRenderer.NORMAL_H))
            // The default view (unlike the user's own movement) does not show anything beyond the world's edge.
            val halfH = height / scale / 2f
            val cy = (default.y + default.h / 2f).coerceIn(halfH, max(halfH, TvMapRenderer.NORMAL_H - halfH))
            goTo(default.x + default.w / 2f, cy, scale, 0f, smooth = hasView)
        }
    }

    /**
     * Shows [focusRegion] (the default view for the current connection state), highlights countries and sets the
     * pins and server markers. The view only jumps when the focus region changes; the user's own movement stays.
     */
    fun focusRegionInCenter(
        mainScope: CoroutineScope,
        focusRegion: MapRegion,
        newHighlights: List<CountryHighlightInfo>?,
        newPins: List<PinInfo>,
        highlightStage: CountryHighlight?,
        bias: Float,
        markers: List<MapRegion> = emptyList(),
    ) = mainScope.launch {
        pins = newPins
        if (this@MapView.markers != markers) this@MapView.markers = markers
        if (!stageKnown || stage != highlightStage) {
            stageKnown = true
            stage = highlightStage
            animateOnNextPicture = true
            // No new picture is coming when only the stage changed: restart the pin animation now.
            if (renderedMap != null) renderTimeInfo = Pair(elapsedClockMs(), highlightStage)
        }
        focusArgs = FocusArgs(focusRegion, newHighlights, bias)
        applyFocus()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0 || !hasView) return
        val map = renderedMap ?: return
        buildMatrix(worldMatrix)
        canvas.drawColor(mapBackground)
        canvas.save()
        canvas.concat(worldMatrix)
        // Repeat the world sideways as far as the screen (at any rotation) can see.
        val reach = hypot(width.toFloat(), height.toFloat()) / 2f / pxPerUnit
        for (copy in floor(centerX - reach).toInt()..floor(centerX + reach).toInt()) {
            worldRect.offsetTo(copy.toFloat(), 0f)
            canvas.drawBitmap(map.bitmap, null, worldRect, bitmapPaint)
        }
        canvas.restore()

        canvas.drawServerMarkers()
        canvas.drawPins()
    }

    private fun toScreen(x: Float, y: Float) {
        point[0] = x; point[1] = y
        worldMatrix.mapPoints(point)
    }

    // Lat/long -> map is only a close fit, so a coastal city can land in the sea. Move such points onto the
    // nearest land of the drawn map (land = any pixel that is not the sea colour). Cached per marker list / bitmap.
    private var snapBitmap: Bitmap? = null
    private var snapMarkers: List<MapRegion>? = null
    private var snapped: Array<PointF?> = emptyArray()

    private fun snappedPosition(index: Int, marker: MapRegion): PointF {
        val bmp = renderedMap?.bitmap ?: return PointF(marker.x, marker.y)
        if (snapBitmap !== bmp || snapMarkers !== markers) {
            snapBitmap = bmp; snapMarkers = markers
            snapped = arrayOfNulls(markers.size)
        }
        snapped.getOrNull(index)?.let { return it }
        val result = computeSnap(bmp, marker)
        if (index in snapped.indices) snapped[index] = result
        return result
    }

    private fun computeSnap(bmp: Bitmap, marker: MapRegion): PointF {
        val sea = mapBackground
        val pxX = bmp.width.toFloat()
        val pxY = bmp.height / TvMapRenderer.NORMAL_H
        fun isLand(x: Int, y: Int) = x in 0 until bmp.width && y in 0 until bmp.height && bmp.getPixel(x, y) != sea
        val bx = marker.x * pxX
        val by = marker.y * pxY
        if (isLand(bx.roundToInt(), by.roundToInt())) return PointF(marker.x, marker.y)
        // How far to look: SNAP_MAX_DP at the most zoomed-out view, in bitmap pixels.
        val bitmapPerDp = bmp.width / max(width.toFloat(), height / TvMapRenderer.NORMAL_H)
        val maxR = (SNAP_MAX_DP.toPx() * bitmapPerDp).roundToInt().coerceAtLeast(4)
        var r = 2
        while (r <= maxR) {
            for (k in 0 until 16) {
                val a = k * (Math.PI / 8)
                val x = (bx + r * cos(a)).roundToInt()
                val y = (by + r * sin(a)).roundToInt()
                if (isLand(x, y)) {
                    // A little further inland so the marker sits on the country, not on its edge.
                    val inset = INLAND_DP.toPx() * bitmapPerDp
                    return PointF((x + inset * cos(a)).toFloat() / pxX, (y + inset * sin(a)).toFloat() / pxY)
                }
            }
            r += 2
        }
        return PointF(marker.x, marker.y)
    }

    /** One circle with the app icon per server location that is inside the visible area. */
    private fun Canvas.drawServerMarkers() {
        val icon = markerBitmap ?: return
        val radius = MARKER_RADIUS
        val inner = radius - MARKER_RING_WIDTH
        markerRing.color = pinColorPaints[CountryHighlight.CONNECTED]?.color ?: Color.GREEN
        var drawn = 0
        markerScreenIndex.clear(); markerScreenX.clear(); markerScreenY.clear()
        for ((index, marker) in markers.withIndex()) {
            val p = snappedPosition(index, marker)
            toScreen(nearestX(p.x), p.y)
            val cx = point[0]
            val cy = point[1]
            if (cx < -radius || cy < -radius || cx > width + radius || cy > height + radius) continue
            if (++drawn > MAX_VISIBLE_MARKERS) break
            markerScreenIndex.add(index); markerScreenX.add(cx); markerScreenY.add(cy)

            drawCircle(cx, cy, radius + MARKER_RING_WIDTH / 2, markerBackground)
            drawBitmap(icon, cx - inner, cy - inner, null)
            drawCircle(cx, cy, radius, markerRing)
        }
    }

    private fun innerPinRadius(elapsedS: Float, stage: CountryHighlight?) : Float? {
        if (!animate || stage == CountryHighlight.CONNECTED) return innerPinSize

        if (elapsedS < INNER_PIN_START_DELAY_S) return null
        val stageS = elapsedS - INNER_PIN_START_DELAY_S
        return if (stageS < INNER_PIN_SHOW_DURATION_S)
            innerPinSize * pinInterpolator.getInterpolation(stageS / INNER_PIN_SHOW_DURATION_S)
        else
            innerPinSize
    }

    private fun outerPinRadius(elapsedS: Float, stage: CountryHighlight?) : Float? {
        if (!animate) return outerPinFullSize

        val startDelay = if (stage == CountryHighlight.CONNECTED) 0f else OUTER_PIN_START_DELAY_S
        if (elapsedS < startDelay) return null
        val stageS = elapsedS - startDelay
        return if (stageS < OUTER_PIN_SHOW_DURATION_S) {
            // Showing
            outerPinFullSize * pinInterpolator.getInterpolation(stageS / OUTER_PIN_SHOW_DURATION_S)
        } else {
            // Pulsing
            val pulseStageS = (stageS - OUTER_PIN_SHOW_DURATION_S) % OUTER_PIN_PULSE_DURATION_S
            val halfPulse = OUTER_PIN_PULSE_DURATION_S / 2
            val size = if (pulseStageS > halfPulse) {
                // Growing phase
                pinInterpolator.getInterpolation((pulseStageS - halfPulse) / halfPulse)
            } else {
                // Shrinking phase
                1f - pinInterpolator.getInterpolation(pulseStageS / halfPulse)
            }
            val diff = outerPinFullSize - outerPinSmallSize
            outerPinSmallSize + diff * size
        }
    }

    private fun Canvas.drawPins() {
        renderTimeInfo?.let { timeInfo ->
            val animationElapsedS = (elapsedClockMs() - timeInfo.first) / 1000f

            for (pin in pins) {
                toScreen(nearestX(pin.pos.x), pin.pos.y)
                val pinInViewCoord = RectF(point[0], point[1], point[0], point[1])

                val outerPinBitmap = when (pin.highlight) {
                    CountryHighlight.SELECTED -> outerPinBitmapDisconnected
                    CountryHighlight.CONNECTED -> outerPinBitmapProtected
                    CountryHighlight.CONNECTING -> null // No outer bitmap when connecting
                }
                if (outerPinBitmap != null) {
                    outerPinRadius(animationElapsedS, timeInfo.second)?.let { padding ->
                        drawBitmap(
                            outerPinBitmap,
                            null,
                            pinInViewCoord.withPadding(padding),
                            null
                        )
                    }
                }
                innerPinRadius(animationElapsedS, timeInfo.second)?.let { radius ->
                    pinColorPaints[pin.highlight]?.let { innerPaint ->
                        // No white disc behind the dot; the dot is a bit larger so it stays easy to see.
                        drawCircle(pinInViewCoord.left, pinInViewCoord.top, radius * 0.7f, innerPaint)
                    }
                }
            }
            // Keep animating pins
            if (pins.isNotEmpty() && animate)
                invalidate()
        }
    }

    private val outerPinFullSize get() = 48 * resources.displayMetrics.density
    private val outerPinSmallSize get() = 32 * resources.displayMetrics.density
    private val innerPinSize get() = 12 * resources.displayMetrics.density

    companion object {
        const val MIN_WORLD_PX = 2048
        const val MAX_WORLD_PX = 4096 // also the usual GPU texture limit
        const val MAX_OVERSAMPLE = 2.5f // how far past 1 bitmap pixel = 1 screen pixel you can zoom in
        const val RECENTER_DURATION_MS = 500L
        const val ROTATION_ENABLED = false

        const val INNER_PIN_START_DELAY_S = 0.2f
        const val INNER_PIN_SHOW_DURATION_S = 0.4f

        const val OUTER_PIN_START_DELAY_S = 0.7f
        const val OUTER_PIN_SHOW_DURATION_S = 1f
        const val OUTER_PIN_PULSE_DURATION_S = 3f


        const val MAX_VISIBLE_MARKERS = 80
        const val SNAP_MAX_DP = 14
        const val INLAND_DP = 2
        val MARKER_RADIUS = 11.toPx().toFloat()
        val MARKER_RING_WIDTH = 2.toPx().toFloat()
    }
}

fun logMapLocation(region: RectF, x: Float, y: Float, viewWidth: Int, viewHeight: Int) {
    val px = region.left + (x / viewWidth) * region.width()
    val py = region.top + (y / viewHeight) * region.height()
    val newMapCoord = PointF(px, py).translateRegionPointToMapCoordinates()
    val oldMapCoord = newMapCoord.translateNewToOldMapCoordinates()
    println("Map coordinates: new=$newMapCoord old=$oldMapCoord")
}
