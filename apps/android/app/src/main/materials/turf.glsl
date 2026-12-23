    // What the painted lawn (`soil.mat`) and the blades standing on it (`blades.mat`) have in common, so that one grows
    // out of the other: the same patches, the same way of the mower, the same light through it. After `noise.glsl`.

    // Turned by a little over a third of a round, and back.
    highp vec2 turned(highp vec2 q) { return vec2(q.x * -0.4481 - q.y * 0.8940, q.x * 0.8940 + q.y * -0.4481); }
    vec2 unturned(vec2 q) { return vec2(q.x * -0.4481 + q.y * 0.8940, q.x * -0.8940 + q.y * -0.4481); }

    // Broad patches, from a stride to the width of a garden, never a pattern.
    float patches(highp vec2 g) { return ringNoise(g * 0.83 + 3.0); }
    float plains(highp vec2 g) { return ringNoise(turned(g) * 0.29 + 11.0); }
    float vastly(highp vec2 g) { return ringNoise(g * 0.107 + 31.0); }

    /** How dry the ground is under the grass here: 0 deep and cool, 1 light and yellow. */
    float thirsty(float patchy, float broad, float vast) {
        return clamp(0.5 + (broad - 0.5) * 0.85 + (vast - 0.5) * 0.75 + (patchy - 0.5) * 0.45, 0.0, 1.0);
    }
    vec3 greens(float thirst) { return mix(vec3(0.82, 0.92, 0.88), vec3(1.18, 1.08, 0.90), thirst); }

    /** How much lighter the grass is for the way it was mown, seen from here. */
    float mown(highp vec2 g, float patchy, float vast, vec3 eye) {
        float row = sin((g.x * 0.94 + g.y * 0.34 + 0.22 * (patchy - 0.5) + 0.8 * vast) * 5.7);
        return 0.135 * row / sqrt(row * row + 0.22) * dot(normalize(eye.xz + 1e-4), vec2(-0.34, 0.94));
    }

    /** Grass is half clear: against the sun it glows yellow, with the sun behind the eye it is full and even, across it is deepest. */
    vec3 against(vec3 eye, float high) {
        float flatly = 1.0 - clamp(abs(eye.y), 0.0, 1.0);
        float with = dot(normalize(eye.xz + 1e-4), normalize(frameUniforms.lightDirection.xz + 1e-4)) * flatly;
        return mix(vec3(1.0), vec3(1.36, 1.28, 0.80), clamp(-with, 0.0, 1.0) * (0.35 + 0.65 * high)) * (1.0 + 0.16 * clamp(with, 0.0, 1.0));
    }
