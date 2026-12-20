package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import kotlin.math.*

/** One shared batch in units of IslandSky.span. The deck and the cliffs write depth,
 * so the moving cloud banks can pass in front of one ridge and behind the next. */
internal object CloudBasin {
    private const val GRID = 56
    private const val SIDES = 11
    const val PEAKS = 42
    private const val STRIDE = 5
    private val sun = Vec3(-0.54, 0.62, 0.57).normalized()

    fun peak(i: Int): Vec3 {
        val a = i * 2.39996323
        val r = 1.57 + 0.154 * i + Scenery.hash01(i + 10) * 0.50
        return Vec3(cos(a) * r, -0.46 - 0.80 * Scenery.hash01(21 * i + 133), sin(a) * r)
    }

    // Only the GPU moves the deck. Orbit, zoom, weather and plot changes share this mesh.
    val vertices: FloatArray by lazy {
        val count = GRID * GRID * 6 + PEAKS * (SIDES * 9 * 3 + 4 * 15 * 3)
        val data = FloatArray(count * STRIDE)
        var at = 0
        fun vertex(v: Vec3, kind: Double, value: Double) {
            data[at++] = v.x.toFloat()
            data[at++] = v.y.toFloat()
            data[at++] = v.z.toFloat()
            data[at++] = kind.toFloat()
            data[at++] = value.toFloat()
        }
        // Pack most subdivisions near the island, then stretch the skirt to the horizon.
        val axis = DoubleArray(GRID + 1) {
            val t = it * (2.0 / GRID) - 1
            4.2 * t + 5.0 * t.pow(5) + 35.0 * t.pow(25)
        }
        fun deck(x: Int, z: Int) = vertex(Vec3(axis[x], -1.72, axis[z]), -1.0, 0.0)
        for (z in 0 until GRID) for (x in 0 until GRID) {
            deck(x,z); deck(x,z+1); deck(x+1,z)
            deck(x+1,z); deck(x,z+1); deck(x+1,z+1)
        }
        repeat(PEAKS) { i ->
            val top = peak(i)
            val width = 0.135 + 0.31 * Scenery.hash01(17 * i + 51)
            fun tri(a: Vec3, b: Vec3, c: Vec3, foliage: Boolean) {
                val n = ((b - a) cross (c - a)).normalized()
                val light = (n dot sun).coerceIn(-1.0, 1.0) * 0.5 + 0.5
                val kind = if (foliage) 1.0 else 0.0
                vertex(a,kind,light); vertex(b,kind,light); vertex(c,kind,light)
            }
            // Irregular tapered stacks, stone ledges and a soft cap above each vertical face.
            val levels = doubleArrayOf(-2.41, top.y - 0.57, top.y - 0.23, top.y - 0.09, top.y)
            val crownSize = 0.34 + 0.51 * Scenery.hash01(44 * i + 5)
            val radii = doubleArrayOf(1.7, 1.07, 0.78 + 0.26*crownSize, 0.4 + 0.75*crownSize, crownSize)
            val rings = Array(levels.size) { k ->
                Array(SIDES) { j ->
                    val theta = j * (2 * PI / SIDES) + i
                    val w = width * radii[k] * (0.66 + 0.58 * Scenery.hash01(i*121 + j))
                    val shift = levels[k] - top.y
                    Vec3(top.x + w*cos(theta) + shift*0.17*sin(i.toDouble()),
                        levels[k] + 0.076*Scenery.hash01(k*53 + j*7 + i),
                        top.z + w*sin(theta) + shift*0.15*cos(i.toDouble()))
                }
            }
            for (j in 0 until SIDES) {
                val next = (j+1) % SIDES
                for (k in 1 until rings.size) {
                    val upper = rings[k]
                    val lower = rings[k-1]
                    tri(lower[j],upper[j],lower[next],k == 4 && j % 3 != 0)
                    tri(upper[j],upper[next],lower[next],k == 4)
                }
                tri(rings.last()[j],top + Vec3.UP * 0.083,rings.last()[next],true)
            }
            // Small groups of trees break the silhouettes, including in an overhead view.
            repeat(4) { j ->
                val t = j*1.6+i
                val centre = top + Vec3(cos(t)*0.49*crownSize*width,0.038,sin(t)*0.49*crownSize*width)
                val r = width*(0.17 + 0.21*Scenery.hash01(j+i*37))
                val h = r*(1.15 + Scenery.hash01(i+j*17))
                fun edge(k: Int, upper: Boolean): Vec3 {
                    val angle = k * (2*PI/5) + t
                    val radius = if (upper) r*0.76 else r
                    return centre + Vec3(cos(angle)*radius, if (upper) h*0.68 else 0.0, sin(angle)*radius)
                }
                val crown = centre + Vec3.UP * h
                repeat(5) { k ->
                    val a = edge(k,true)
                    val b = edge(k+1,true)
                    tri(edge(k,false),a,edge(k+1,false),true)
                    tri(a,b,edge(k+1,false),true)
                    tri(a,crown,b,true)
                }
            }
        }
        check(at == data.size)
        data
    }
}
