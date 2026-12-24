#version 150

in vec2 volumeUv;
in vec4 vertexColor;

uniform float uTime;
uniform int uShape;
uniform float uDensity;
uniform vec4 uColor;

out vec4 fragColor;

float hash31(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.yzx + 33.33);
    return fract((p.x + p.y) * p.z);
}

float noise3(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);

    float n000 = hash31(i + vec3(0.0, 0.0, 0.0));
    float n100 = hash31(i + vec3(1.0, 0.0, 0.0));
    float n010 = hash31(i + vec3(0.0, 1.0, 0.0));
    float n110 = hash31(i + vec3(1.0, 1.0, 0.0));
    float n001 = hash31(i + vec3(0.0, 0.0, 1.0));
    float n101 = hash31(i + vec3(1.0, 0.0, 1.0));
    float n011 = hash31(i + vec3(0.0, 1.0, 1.0));
    float n111 = hash31(i + vec3(1.0, 1.0, 1.0));

    float x00 = mix(n000, n100, f.x);
    float x10 = mix(n010, n110, f.x);
    float x01 = mix(n001, n101, f.x);
    float x11 = mix(n011, n111, f.x);
    return mix(mix(x00, x10, f.y), mix(x01, x11, f.y), f.z);
}

float fbm(vec3 p) {
    float value = 0.0;
    float amplitude = 0.55;
    for (int octave = 0; octave < 4; octave++) {
        value += noise3(p) * amplitude;
        p *= 2.03;
        amplitude *= 0.5;
    }
    return value;
}

float cloudDensity(vec3 p) {
    float ellipsoid = 1.0 - length(vec3(p.x * 0.82, p.y * 1.15, p.z * 0.72));
    float billow = fbm(p * 4.2 + vec3(uTime * 0.012, uTime * 0.004, -uTime * 0.009));
    float detail = fbm(p * 10.5 - vec3(uTime * 0.02, 0.0, uTime * 0.015));
    return smoothstep(-0.18, 0.58, ellipsoid + (billow - 0.42) * 0.92 + (detail - 0.45) * 0.24);
}

float tornadoDensity(vec3 p) {
    float height = clamp((p.y + 1.0) * 0.5, 0.0, 1.0);
    float funnelRadius = mix(0.12, 0.48, pow(height, 0.82));
    float angle = atan(p.z, p.x);
    float swirl = angle * 3.0 - height * 19.0 + uTime * 1.8;
    float radialNoise = fbm(vec3(cos(swirl) * 2.4, height * 7.0, sin(swirl) * 2.4));
    float radius = length(p.xz);
    float banding = 0.78 + 0.22 * sin(angle * 7.0 + height * 24.0 - uTime * 2.4);
    float edge = funnelRadius * (0.72 + radialNoise * 0.62) * banding;
    float core = 1.0 - smoothstep(edge - 0.075, edge + 0.09, radius);
    float verticalFade = smoothstep(0.0, 0.16, height) * (1.0 - smoothstep(0.82, 1.0, height));
    return core * verticalFade;
}

void main() {
    vec2 centered = volumeUv * 2.0 - 1.0;
    vec3 rayOrigin = vec3(centered, -1.25);
    vec3 rayDirection = vec3(0.0, 0.0, 1.0);

    const int STEPS = 40;
    float stepLength = 2.5 / float(STEPS);
    float transmittance = 1.0;
    vec3 accumulatedLight = vec3(0.0);
    vec3 baseColor = uColor.rgb;

    for (int i = 0; i < STEPS; i++) {
        vec3 samplePosition = rayOrigin + rayDirection * ((float(i) + 0.5) * stepLength);
        float density = (uShape == 1 ? tornadoDensity(samplePosition) : cloudDensity(samplePosition));
        density *= uDensity;

        if (density > 0.012) {
            float lightingNoise = fbm(samplePosition * 5.0 + vec3(uTime * 0.01));
            float light = 0.48 + lightingNoise * 0.30 + max(samplePosition.y, 0.0) * 0.18;
            vec3 shaded = baseColor * light;
            float absorption = 1.0 - exp(-density * stepLength * (uShape == 1 ? 3.4 : 2.1));
            accumulatedLight += transmittance * absorption * shaded;
            transmittance *= 1.0 - absorption;
        }

        if (transmittance < 0.025) break;
    }

    float alpha = 1.0 - transmittance;
    if (uShape == 1) {
        accumulatedLight += vec3(0.42, 0.45, 0.49) * alpha * 0.16;
    }
    fragColor = vec4(accumulatedLight * vertexColor.rgb, alpha * vertexColor.a);
}
