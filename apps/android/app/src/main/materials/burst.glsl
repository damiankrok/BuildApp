    // The way of one thrown piece (`presentation.RoofBurst.path`): flung, down on the slope, sliding, over the eaves.
    // custom0 = where it was, and when it left; custom1 = its throw, and the air's drag on it;
    // custom2 = when it comes down, leaves the slope and ends (after it left), and its size; custom3 = the slope, its number.
    vec3 falling(float k, float weight) {
        return materialParams.wind * (k / (k + 1.5)) + vec3(0.0, -9.81 * weight / k, 0.0);
    }
    highp vec3 flight(highp vec3 p, vec3 v, float k, float weight, highp float t) {
        vec3 end = falling(k, weight);
        return p + (v - end) * ((1.0 - exp(-k * t)) / k) + end * t;
    }
    vec3 speedAt(vec3 v, float k, float weight, highp float t) {
        vec3 end = falling(k, weight);
        return end + (v - end) * exp(-k * t);
    }
