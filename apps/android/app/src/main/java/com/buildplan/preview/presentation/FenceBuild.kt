package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3

/** Staggered placement in perimeter order. A gap still has a post, but no bay over the opening. */
internal class FenceBuild(postCount: Int, hasGate: Boolean, pending: Boolean = false) {
    private val last = (postCount - 1).coerceAtLeast(0)
    private val sweep = (last * 55).coerceAtMost(2240)
    fun postMs(index: Int) = index * sweep / last.coerceAtLeast(1)
    fun spanMs(index: Int) = postMs(index) + 108
    val gateMs = spanMs(last) + 175
    val duration = maxOf(600, if (hasGate) gateMs else spanMs(last)) + RISE_MS
    var elapsed = if (pending) 0 else duration
        private set
    private var previous: Long? = null

    /** Only the construction timeline re-arms a finished run. Sheets and cutaways can pause it. */
    fun step(building: Boolean, visible: Boolean, instant: Boolean, nowMs: Long) {
        when {
            instant -> elapsed = duration
            building -> elapsed = 0
            visible && elapsed < duration -> {
                elapsed = (elapsed + (nowMs - (previous ?: nowMs)).coerceIn(0, 64).toInt()).coerceAtMost(duration)
            }
        }
        previous = if (!building && !instant && visible && elapsed < duration) nowMs else null
    }

    /** One packed attribute per vertex. Every vertex of a bay shares a foot and start time. */
    fun attributes(points: List<Vec3>, sections: List<Section>): FloatArray {
        val data = FloatArray(points.size * 4)
        var at = 0
        for (section in sections) {
            val foot = section.foot
            val start = when (section.kind) {
                Kind.POST -> postMs(section.index)
                Kind.SPAN -> spanMs(section.index)
                Kind.GATE -> gateMs
                Kind.PAVING -> section.index + WayRipple.number(foot)
            }.toFloat()
            while (at < section.end) {
                val p = points[at]
                data[at*4] = (p.x-foot.x).toFloat()
                data[at*4+1] = (p.y-foot.y).toFloat()
                data[at*4+2] = (p.z-foot.z).toFloat()
                data[at*4+3] = start
                at++
            }
        }
        check(at == points.size)
        return data
    }

    enum class Kind { POST, SPAN, GATE, PAVING }
    class Section(val end: Int, val foot: Vec3, val kind: Kind, val index: Int)
    companion object { const val RISE_MS = 370 }
}
