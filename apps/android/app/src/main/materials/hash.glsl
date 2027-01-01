    // A number in 0..1 for a knot of a lattice. Whole-number arithmetic, which every chip does the same way: with the
    // usual `fract(sin(dot()))` a phone's compiler may add up in another order for the same knot seen from the cell next
    // to it, a third of the knots come out different, and the noise tears along straight lines (OWNER, 1440).
    highp uint stirred(highp uint h) {
        h ^= h >> 15u; h *= 0x2c1b3c6du; h ^= h >> 12u; h *= 0x297a2d39u;
        return h ^ (h >> 15u);
    }
    highp uint knot(highp float v) { return uint(int(floor(v * 128.0))); }
    float knotHash(highp vec2 p) { return float(stirred(knot(p.x) * 0x9e3779b1u ^ knot(p.y) * 0x85ebca77u + 0x27d4eb2fu) >> 8u) * (1.0 / 16777216.0); }
    float knotHash(highp vec3 p) { return float(stirred(knot(p.x) * 0x9e3779b1u ^ knot(p.y) * 0x85ebca77u ^ knot(p.z) * 0xc2b2ae3du) >> 8u) * (1.0 / 16777216.0); }
