    // Standing water, shared by everything the plot is made of. Where it can stand is a picture of the plot made once
    // (`presentation.PuddleMap`): how deep the ground lies there. The water rises in it as the ground gets wet and
    // shrinks into the deepest places as it dries.
    //   pool = how full the hollows are (0 none), the clock of the rings in seconds (64 make a round), how hard it rains
    float ringHash(highp vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }

    /** x: how much water stands here, y: the damp edge round it. */
    vec2 standing(float deep, float full, float rough) {
        float level = mix(1.02, 0.5, full);
        float lies = deep + rough;
        return vec2(smoothstep(level - 0.012, level + 0.035, lies), smoothstep(level - 0.26, level, lies)) * step(0.004, full);
    }

    /** The slope of rings spreading from drops: two sets of places, each drop somewhere else in its cell every time. */
    vec2 rings(highp vec2 p, highp float t, float hard, float pixel) {
        vec2 slope = vec2(0.0);
        for (int l = 0; l < 2; ++l) {
            float f = float(l);
            highp vec2 q = p * (2.6 + 1.3 * f) + 7.7 * f;
            highp vec2 cell = floor(q);
            highp float age = t * 0.75 + ringHash(cell + 3.1 * f) * 48.0;
            float turn = mod(floor(age), 48.0);
            age = fract(age);
            vec2 at = 0.32 + 0.36 * vec2(ringHash(cell + turn * 1.37), ringHash(cell.yx + turn * 2.11));
            float on = step(ringHash(cell + turn * 0.73 + 5.0), 0.30 + 0.70 * hard);
            vec2 d = fract(q) - at;
            float r = length(d);
            float band = (r - age * 0.30) * 30.0;
            slope += d / max(r, 0.001) * sin(band) * exp(-band * band * 0.16) * (1.0 - age) * smoothstep(0.0, 0.08, age) * on;
        }
        // Rings finer than a pixel would only glitter.
        return slope * (1.0 - smoothstep(0.012, 0.05, pixel));
    }
