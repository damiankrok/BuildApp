    // A number in 0..1 for a place, and smooth noise over a lattice of ones: for the ground, its water and its grass.
    float ringHash(highp vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }

    float ringNoise(highp vec2 x) {
        highp vec2 i = floor(x);
        vec2 f = fract(x);
        f = f * f * (3.0 - 2.0 * f);
        return mix(mix(ringHash(i), ringHash(i + vec2(1.0, 0.0)), f.x), mix(ringHash(i + vec2(0.0, 1.0)), ringHash(i + vec2(1.0, 1.0)), f.x), f.y);
    }
