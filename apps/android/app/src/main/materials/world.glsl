    // Shared by the island's world (sea, rock, leaves): one sun and a sky of two colours, with no shadow map, no
    // reflections and no probes per pixel. The renderer sets both from the look's own sun and sky (`WorldLight`),
    // so they follow the clock, the weather and the phases. The view's height fog comes on top.
    vec3 skyLight(vec3 n) {
        return mix(materialParams.below, materialParams.above, n.y * 0.5 + 0.5);
    }
    // What the cloud beside a rock looks like where they meet.
    vec3 mistLight() {
        return materialParams.sunlight * 0.36 + mix(materialParams.below, materialParams.above, 0.6) * 0.86;
    }
    // 0 high on the rock, 1 where it goes into the cloud: wisps first, then all of it.
    float mist(highp float y, float deck, float wisp) {
        if (materialParams.deck.w < 0.5 || deck < -0.99) return 0.0;
        highp float up = (y - materialParams.deck.x) / materialParams.deck.y - deck * 1.5;
        float low = 1.0 - smoothstep(-0.01, materialParams.deck.z * (0.55 + 0.9 * wisp), up);
        float veil = 0.30 * (1.0 - smoothstep(0.0, materialParams.deck.z * 3.6, up));
        return clamp(low + veil * (1.0 - low), 0.0, 1.0);
    }
