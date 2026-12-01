package com.merchdept.thor404

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot

/**
 * Smooth horizontal scrolling for timelines: drag, fling with momentum,
 * eased jumps (animateTo), and two-finger pinch zoom. Positions and the visible
 * span are in content units (steps for the step sequencer, bars for the pattern sequencer).
 */
class Scroller(var span: Float, private val minSpan: Float, private val maxSpan: Float) {
    var pos = 0f
    var length = 0f
    private var vel = 0f
    private var target = Float.NaN

    // drag
    private var dragId = -1
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastT = 0L
    var moved = false
        private set
    /** Where the last tap (a touch that never moved) landed, in screen x. */
    var tapX = 0f
        private set
    var tapY = 0f
        private set

    // pinch
    private val pts = HashMap<Int, Float>()
    private var pinch = false
    private var pinchDist = 0f
    private var pinchSpan = 0f
    private var pinchAnchor = 0f

    val dragging: Boolean get() = dragId >= 0 || pinch
    val maxPos: Float get() = (length - span).coerceAtLeast(0f)

    fun clampSpan() {
        span = span.coerceIn(minSpan, maxSpan)
    }

    /** Returns true for a tap (finger went up without dragging). */
    fun touch(x: Float, y: Float, action: Int, id: Int, left: Float, width: Float, now: Long): Boolean {
        when (action) {
            VirtualView.DOWN -> {
                pts[id] = x
                if (pts.size == 2) {
                    val xs = pts.values.toList()
                    pinch = true
                    moved = true
                    pinchDist = abs(xs[0] - xs[1]).coerceAtLeast(20f)
                    pinchSpan = span
                    val mid = (xs[0] + xs[1]) / 2f
                    pinchAnchor = pos + (mid - left) / width * span
                    dragId = -1
                } else if (pts.size == 1) {
                    dragId = id
                    downX = x
                    downY = y
                    lastX = x
                    lastT = now
                    moved = false
                    vel = 0f
                    target = Float.NaN
                }
            }
            VirtualView.MOVE -> {
                pts[id] = x
                if (pinch && pts.size >= 2) {
                    val xs = pts.values.toList()
                    val d = abs(xs[0] - xs[1]).coerceAtLeast(20f)
                    span = (pinchSpan * pinchDist / d).coerceIn(minSpan, maxSpan)
                    val mid = (xs[0] + xs[1]) / 2f
                    pos = (pinchAnchor - (mid - left) / width * span).coerceIn(0f, maxPos)
                } else if (id == dragId) {
                    if (!moved && hypot(x - downX, y - downY) > 10f) moved = true
                    if (moved) {
                        val upp = span / width
                        val dx = x - lastX
                        pos = (pos - dx * upp).coerceIn(-span * 0.08f, maxPos + span * 0.08f)
                        val dt = ((now - lastT).coerceAtLeast(1L)) / 1000f
                        vel = 0.6f * vel + 0.4f * (-dx * upp / dt)
                        lastX = x
                        lastT = now
                    }
                }
            }
            VirtualView.UP -> {
                pts.remove(id)
                if (pinch) {
                    if (pts.isEmpty()) pinch = false
                    vel = 0f
                    return false
                }
                if (id == dragId) {
                    dragId = -1
                    if (!moved) {
                        tapX = downX
                        tapY = downY
                        return true
                    }
                    if (now - lastT > 90) vel = 0f
                }
            }
        }
        return false
    }

    fun animateTo(p: Float) {
        target = p.coerceIn(0f, maxPos)
        vel = 0f
    }

    /** Keep [p] on screen, easing over if it isn't. */
    fun reveal(p: Float, margin: Float = 1f) {
        if (dragging) return
        val cur = if (target.isNaN()) pos else target
        if (p < cur + margin * 0.5f) animateTo(p - margin)
        else if (p > cur + span - margin) animateTo(p - span + margin + 1f)
    }

    /** Follow a moving playhead: keep it a quarter of the way in, smoothly. */
    fun follow(p: Float, dt: Float) {
        if (dragging || abs(vel) > 0.01f) return
        target = Float.NaN
        val want = (p - span * 0.25f).coerceIn(0f, maxPos)
        // jump back quickly when the playhead wraps to the start
        val k = if (want < pos - span) 18f else 9f
        pos += (want - pos) * (dt * k).coerceAtMost(1f)
    }

    fun tick(dt: Float) {
        if (dragging) return
        if (!target.isNaN()) {
            pos += (target - pos) * (dt * 12f).coerceAtMost(1f)
            if (abs(target - pos) < 0.002f * span) {
                pos = target
                target = Float.NaN
            }
        } else if (vel != 0f) {
            pos += vel * dt
            vel *= exp(-dt * 3.5f)
            if (abs(vel) < 0.02f * span) vel = 0f
        }
        // rubber band back inside
        if (pos < 0f) {
            pos += (0f - pos) * (dt * 14f).coerceAtMost(1f)
            if (pos > -0.001f) pos = 0f
            vel = 0f
        } else if (pos > maxPos) {
            pos += (maxPos - pos) * (dt * 14f).coerceAtMost(1f)
            if (pos < maxPos + 0.001f) pos = maxPos
            vel = 0f
        }
    }
}
