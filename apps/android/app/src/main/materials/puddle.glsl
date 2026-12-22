    // Standing water, shared by everything the plot is made of. Where it can stand is a picture of the plot made once
    // (`presentation.PuddleMap`): how deep the ground lies there. The water rises in it as the ground gets wet and
    // shrinks into the deepest places as it dries.
    //   pool = how full the hollows are (0 none), the clock of the rings in seconds (64 make a round), how hard it rains,
    //          and how much light a white wall gives back now, for the house as the water shows it
    //   basin = how deep the ground lies (r); how high the house stands (g, 16 m) and how light its walls (b) and roofs (a)
    //           are there, both as square roots; over basinPlan (west, rear, 1 / size)
    float ringHash(highp vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }

    /** x: how much water stands here, y: the damp edge round it. */
    vec2 standing(float deep, float full, float rough) {
        float level = mix(1.02, 0.5, full);
        float lies = deep + rough;
        return vec2(smoothstep(level - 0.02, level + 0.07, lies), smoothstep(level - 0.24, level + 0.02, lies)) * step(0.004, full);
    }

    /** The slope of rings spreading from drops: two sets of places, each drop somewhere else in its cell every time. */
    vec2 rings(highp vec2 p, highp float t, float hard, float pixel) {
        vec2 slope = vec2(0.0);
        for (int l = 0; l < 2; ++l) {
            float f = float(l);
            highp vec2 q = p * (1.7 + 1.1 * f) + 7.7 * f;
            highp vec2 cell = floor(q);
            highp float age = t * 0.75 + ringHash(cell + 3.1 * f) * 48.0;
            float turn = mod(floor(age), 48.0);
            age = fract(age);
            vec2 at = 0.32 + 0.36 * vec2(ringHash(cell + turn * 1.37), ringHash(cell.yx + turn * 2.11));
            float on = step(ringHash(cell + turn * 0.73 + 5.0), 0.30 + 0.70 * hard);
            vec2 d = fract(q) - at;
            float r = length(d);
            float band = (r - age * 0.31) * 26.0;
            slope += d / max(r, 0.001) * sin(band) * exp(-band * band * 0.16) * (1.0 - age) * smoothstep(0.0, 0.08, age) * on;
        }
        // Rings finer than a pixel would only glitter.
        return slope * (1.0 - smoothstep(0.006, 0.026, pixel));
    }

    float ringNoise(highp vec2 x) {
        highp vec2 i = floor(x);
        vec2 f = fract(x);
        f = f * f * (3.0 - 2.0 * f);
        return mix(mix(ringHash(i), ringHash(i + vec2(1.0, 0.0)), f.x), mix(ringHash(i + vec2(0.0, 1.0)), ringHash(i + vec2(1.0, 1.0)), f.x), f.y);
    }

    /**
     * What a still puddle shows: rgb the house, if the mirrored look runs into it, and in a how bright the cloud is in
     * that direction (0 where the house stands before it). A dozen steps over the little plan of heights, only where
     * there is water at all.
     */
    vec4 mirrored(highp vec3 p, highp float ground, vec2 slope, vec3 light, highp float clock) {
        vec3 r = reflect(-getWorldViewVector(), normalize(vec3(-slope.x, 1.0, -slope.y)));
        r.y = max(r.y, 0.03);
        highp vec4 plan = materialParams.basinPlan;
        float t = 0.35;
        float hit = 0.0;
        float tone = 0.0;
        for (int i = 0; i < 14; ++i) {
            highp vec3 q = p + r * t;
            float high = texture(materialParams_basin, (q.xz - plan.xy) * plan.zw).g * 16.0;
            float under = high - (q.y - ground);
            if (under > 0.0) {
                // Back to where the look went in: the face it met there gives the colour, not the rooms behind it.
                float in_ = t;
                float out_ = t / 1.33;
                vec4 seen = vec4(0.0);
                for (int k = 0; k < 5; ++k) {
                    float mid = 0.5 * (in_ + out_);
                    q = p + r * mid;
                    vec4 there = texture(materialParams_basin, (q.xz - plan.xy) * plan.zw);
                    if (there.g * 16.0 > q.y - ground) { in_ = mid; seen = there; } else out_ = mid;
                }
                if (seen.g == 0.0) seen = texture(materialParams_basin, (p.xz + r.xz * in_ - plan.xy) * plan.zw);
                // Straight into a wall, or a glance off a slope only just higher than the look.
                float wall = smoothstep(0.25, 0.9, seen.g * 16.0 - (p.y + r.y * in_ - ground));
                tone = mix(seen.a * seen.a, seen.b * seen.b, wall);
                hit = 1.0;
                break;
            }
            t *= 1.33;
        }
        // Clouds low enough to slide against the ground as the eye moves.
        highp vec2 far = r.xz / (r.y + 0.30) + p.xz * 0.11;
        float cloud = ringNoise(far * 1.15 + vec2(clock * 0.015625, 0.0) * 2.0 + 40.0) * 0.6 + ringNoise(far * 2.9 + 11.0) * 0.4;
        return vec4(light * (max(tone, 0.09) * hit), (0.30 + 1.35 * cloud) * (1.0 - hit));
    }
