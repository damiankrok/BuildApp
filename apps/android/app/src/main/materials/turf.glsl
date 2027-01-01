    // What the painted lawn (`soil.mat`) and the blades standing on it (`blades.mat`) have in common, so that one grows
    // out of the other: the same patches, the same way of the mower, the same light through it. After `noise.glsl`.

    // Turned by a little over a third of a round, and back.
    highp vec2 turned(highp vec2 q) { return vec2(q.x * -0.4481 - q.y * 0.8940, q.x * 0.8940 + q.y * -0.4481); }
    vec2 unturned(vec2 q) { return vec2(q.x * -0.4481 + q.y * 0.8940, q.x * -0.8940 + q.y * -0.4481); }

    /**
     * What grows better here and what worse, from a stride to the width of a garden (`GroundTextures.lay`): x patches of a
     * stride, y of a few metres, z clover, w daisies; and the same picture turned and three times as wide, so it never
     * comes back in step with itself.
     */
    highp vec2 laidAt(highp vec2 g) { return g * 0.0416667; }
    highp vec2 wideAt(highp vec2 g) { return turned(g) * 0.0129 + 0.37; }

    /** How dry the ground is under the grass here: 0 deep and cool, 1 light and yellow. */
    float thirsty(float patchy, float broad, float vast) {
        return clamp(0.5 + (broad - 0.5) * 1.20 + (vast - 0.5) * 1.10 + (patchy - 0.5) * 0.50, 0.0, 1.0);
    }
    vec3 greens(float thirst) { return mix(vec3(0.72, 0.89, 0.90), vec3(1.27, 1.10, 0.85), thirst); }

    /** Grass is half clear: against the sun it glows yellow, with the sun behind the eye it is full and even, across it is deepest. */
    vec3 against(vec3 eye, float high) {
        float flatly = 1.0 - clamp(abs(eye.y), 0.0, 1.0);
        float with = dot(normalize(eye.xz + 1e-4), normalize(frameUniforms.lightDirection.xz + 1e-4)) * flatly;
        return mix(vec3(1.0), vec3(1.36, 1.28, 0.80), clamp(-with, 0.0, 1.0) * (0.35 + 0.65 * high)) * (1.0 + 0.16 * clamp(with, 0.0, 1.0));
    }
