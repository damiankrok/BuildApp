    // The light in a cloud: the sun wrapped round soft edges and glowing through them against it; blue sky light in the
    // shade. lift: height in the heap; open: how much sky the place sees.
    vec3 cloudLight(vec3 n, float lift, float open) {
        float nl = dot(n, materialParams.toSun);
        float wrap = clamp((nl + 0.38) / 1.38, 0.0, 1.0);
        float sun = wrap * sqrt(wrap) * (0.40 + 0.60 * lift) * (0.34 + 0.66 * open);
        vec3 view = getWorldViewVector();
        float edge = 1.0 - clamp(dot(n, view), 0.0, 1.0);
        float through = pow(clamp(dot(-view, materialParams.toSun), 0.0, 1.0), 5.0) * edge * edge * (0.3 + 0.7 * lift);
        vec3 shade = mix(vec3(0.42, 0.66, 1.0), vec3(0.88, 0.95, 1.0), open * (0.4 + 0.6 * lift));
        vec3 light = materialParams.sunlight * (0.98 * sun + 0.9 * through)
            + mix(materialParams.below, materialParams.above, 0.55 + 0.45 * n.y) * shade * (0.45 + 0.55 * open);
        // An outline is thin vapour: it takes the light of the air behind it.
        float thin = edge * edge * edge;
        return mix(light, materialParams.sunlight * 0.40 + materialParams.above * 0.85, 0.45 * thin);
    }
