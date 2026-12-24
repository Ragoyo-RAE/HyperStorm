#version 150

in vec2 volumeUv;
in vec4 vertexColor;

uniform float uTime;
uniform int uShape;
uniform float uDensity;
uniform float uDetail;
uniform float uWind;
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
    float n000 = hash31(i);
    float n100 = hash31(i + vec3(1,0,0));
    float n010 = hash31(i + vec3(0,1,0));
    float n110 = hash31(i + vec3(1,1,0));
    float n001 = hash31(i + vec3(0,0,1));
    float n101 = hash31(i + vec3(1,0,1));
    float n011 = hash31(i + vec3(0,1,1));
    float n111 = hash31(i + vec3(1,1,1));
    return mix(mix(mix(n000,n100,f.x),mix(n010,n110,f.x),f.y),
               mix(mix(n001,n101,f.x),mix(n011,n111,f.x),f.y),f.z);
}

float fbm(vec3 p) {
    float sum = 0.0;
    float amplitude = 0.52;
    mat3 turn = mat3(0.00,0.80,0.60,-0.80,0.36,-0.48,-0.60,-0.48,0.64);
    for (int i = 0; i < 5; i++) {
        sum += noise3(p) * amplitude;
        p = turn * p * 2.02 + vec3(13.1, 7.7, 3.4);
        amplitude *= 0.48;
    }
    return sum;
}

float sdEllipsoid(vec3 p, vec3 radius) {
    float k0 = length(p / radius);
    float k1 = length(p / (radius * radius));
    return k0 * (k0 - 1.0) / max(k1, 0.0001);
}

float cloudBaseShape(vec3 p) {
    // Broad anvil, dense central updraft tower and several cauliflower turrets.
    float anvil = -sdEllipsoid(p - vec3(0.02, 0.20, 0.02), vec3(0.98, 0.43, 0.76));
    float tower = -sdEllipsoid(p - vec3(-0.08, -0.02, 0.02), vec3(0.48, 0.92, 0.48));
    float turretA = -sdEllipsoid(p - vec3(-0.43, 0.25, 0.12), vec3(0.43, 0.47, 0.42));
    float turretB = -sdEllipsoid(p - vec3(0.42, 0.28, -0.16), vec3(0.46, 0.50, 0.43));
    float turretC = -sdEllipsoid(p - vec3(0.05, 0.42, 0.42), vec3(0.40, 0.38, 0.34));
    return max(max(anvil, tower), max(turretA, max(turretB, turretC)));
}

float cloudDensity(vec3 p) {
    vec3 drift = vec3(uTime * 0.0017 * uWind, 0.0, -uTime * 0.0011 * uWind);
    vec3 q = p + drift;
    float shape = cloudBaseShape(q);
    float billows = fbm(q * 5.1 + vec3(0.0, uTime * 0.002, 0.0));
    float medium = fbm(q * 11.0 - vec3(uTime * 0.004, 0.0, 0.0));
    float fine = noise3(q * 29.0 + vec3(0.0, 0.0, uTime * 0.006));
    float erosion = (billows - 0.48) * 0.31
                  + (medium - 0.48) * 0.13
                  + (fine - 0.5) * 0.045;
    float vertical = smoothstep(-0.95, -0.48, q.y)
                   * (1.0 - smoothstep(0.70, 1.05, q.y));
    float d = shape * 2.2 + erosion * uDetail;
    return clamp(smoothstep(-0.11, 0.22, d) * vertical, 0.0, 1.0);
}

float tornadoProfile(float h) {
    // Wide condensation funnel under the cloud base, narrowing toward ground.
    float main = mix(0.105, 0.43, pow(clamp(h, 0.0, 1.0), 0.78));
    float neck = 0.035 * exp(-pow((h - 0.30) * 8.0, 2.0));
    float upperBulge = 0.075 * exp(-pow((h - 0.86) * 5.0, 2.0));
    return main + neck + upperBulge;
}

float tornadoDensity(vec3 p) {
    float h = clamp((p.y + 1.0) * 0.5, 0.0, 1.0);
    float angle = atan(p.z, p.x);
    float radius = length(p.xz);

    float rotation = angle * 2.7 - h * 22.0 + uTime * 0.034 * uWind;
    vec3 spiralCoord = vec3(cos(rotation) * 2.7, h * 9.0,
                            sin(rotation) * 2.7);
    float turbulent = fbm(spiralCoord + vec3(uTime * 0.003, 0.0, 0.0));
    float fineTurbulence = noise3(spiralCoord * 3.4 - vec3(0.0, uTime * 0.008, 0.0));
    float radiusWobble = (turbulent - 0.48) * 0.115
                       + (fineTurbulence - 0.5) * 0.035;
    float radiusBand = 1.0 + 0.10 * sin(angle * 8.0 + h * 31.0 - uTime * 0.045);
    float outerRadius = tornadoProfile(h) * radiusBand + radiusWobble;
    float innerRadius = max(0.015, outerRadius * (0.18 + 0.08 * turbulent));

    // Dense, ragged condensation sheath with a less opaque central cavity.
    float outer = 1.0 - smoothstep(outerRadius - 0.075, outerRadius + 0.045, radius);
    float inner = smoothstep(innerRadius - 0.025, innerRadius + 0.045, radius);
    float sheath = outer * inner;

    // Ragged streamers and spiral bands break up the otherwise smooth cone.
    float streamer = 0.78 + 0.22 * sin(rotation * 2.0 + turbulent * 8.0);
    float filament = smoothstep(0.20, 0.82,
        fbm(vec3(cos(angle * 3.0) * 3.0, h * 13.0,
                 sin(angle * 3.0) * 3.0) + uTime * 0.002));
    float verticalFade = smoothstep(0.015, 0.18, h)
                       * (1.0 - smoothstep(0.91, 1.0, h));
    float groundDust = (1.0 - smoothstep(0.0, 0.34, h))
                     * (1.0 - smoothstep(0.0, 0.78, radius));
    float dustNoise = fbm(vec3(p.x * 7.0, h * 10.0, p.z * 7.0)
                          + vec3(uTime * 0.004, 0.0, -uTime * 0.003));
    float dust = groundDust * smoothstep(0.30, 0.68, dustNoise) * 0.42;
    return clamp((sheath * streamer * (0.72 + filament * 0.28) + dust)
                 * verticalFade * uDetail, 0.0, 1.0);
}

float fieldDensity(vec3 p) {
    return uShape == 1 ? tornadoDensity(p) : cloudDensity(p);
}

vec3 estimateNormal(vec3 p, float centerDensity) {
    const float e = 0.018;
    vec3 gradient = vec3(
        fieldDensity(p + vec3(e,0,0)) - fieldDensity(p - vec3(e,0,0)),
        fieldDensity(p + vec3(0,e,0)) - fieldDensity(p - vec3(0,e,0)),
        fieldDensity(p + vec3(0,0,e)) - fieldDensity(p - vec3(0,0,e))
    );
    return normalize(-gradient + vec3(0.0001));
}

void main() {
    vec2 centered = volumeUv * 2.0 - 1.0;
    // Each screen pixel traces through a bounded local 3D volume.
    vec3 rayOrigin = vec3(centered, -1.18);
    vec3 rayDirection = vec3(0.0, 0.0, 1.0);
    const int STEPS = 64;
    float stepLength = 2.36 / float(STEPS);
    float transmittance = 1.0;
    vec3 radiance = vec3(0.0);
    vec3 lightDirection = normalize(vec3(-0.42, 0.72, -0.54));

    for (int i = 0; i < STEPS; i++) {
        vec3 p = rayOrigin + rayDirection * ((float(i) + 0.5) * stepLength);
        float density = fieldDensity(p) * uDensity;
        if (density > 0.012) {
            vec3 normal = estimateNormal(p, density);
            float diffuse = max(dot(normal, lightDirection), 0.0);
            float rim = pow(1.0 - abs(dot(normal, -rayDirection)), 2.0);
            float heightLight = clamp(p.y * 0.42 + 0.62, 0.18, 1.0);
            float selfShadow = 0.78 + 0.22 * diffuse;
            float silverLining = rim * (uShape == 0 ? 0.30 : 0.10);
            float shade = (0.42 + diffuse * 0.30) * heightLight * selfShadow
                        + silverLining;
            vec3 sampleLight = uColor.rgb * shade;

            float extinction = uShape == 1 ? 3.8 : 2.35;
            float opacity = 1.0 - exp(-density * stepLength * extinction);
            radiance += transmittance * opacity * sampleLight;
            transmittance *= 1.0 - opacity;
        }
        if (transmittance < 0.018) break;
    }

    float alpha = 1.0 - transmittance;
    if (uShape == 1) {
        vec2 ground = centered;
        float dustHaze = exp(-abs(ground.y + 0.88) * 9.0)
                       * (1.0 - smoothstep(0.20, 0.95, abs(ground.x)));
        radiance += vec3(0.30, 0.31, 0.32) * dustHaze * alpha * 0.10;
    }
    fragColor = vec4(radiance * vertexColor.rgb, alpha * uColor.a * vertexColor.a);
}
