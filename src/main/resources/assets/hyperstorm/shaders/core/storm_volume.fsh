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

// Continuous 3D noise volume: no ellipsoids, spheres, or primitive cloud lobes.
float cloudDensity(vec3 p) {
    vec3 drift = vec3(uTime * 0.0017 * uWind, 0.0, -uTime * 0.0011 * uWind);
    vec3 q = p + drift;

    // Domain warping creates rolling, turbulent convective billows.
    vec3 warp = vec3(
        fbm(q * 2.7 + vec3(0.0, uTime * 0.0015, 0.0)),
        fbm(q * 2.7 + vec3(7.1, 2.3, 4.7)),
        fbm(q * 2.7 + vec3(3.4, 8.2, 1.6))
    ) - 0.5;
    vec3 v = q + warp * 0.34 * uDetail;

    float broad = fbm(v * 3.8 + vec3(0.0, uTime * 0.0018, 0.0));
    float billows = fbm(v * 7.2 - vec3(uTime * 0.0025, 0.0, 0.0));
    float medium = fbm(v * 15.0 + vec3(0.0, 0.0, uTime * 0.004));
    float fine = noise3(v * 31.0);
    float cellular = noise3(v * 58.9 + warp * 2.0);

    // The envelope bounds the weather volume; the cloud itself comes entirely from noise.
    float stormWidth = 1.0 - smoothstep(0.82, 1.20, abs(q.x));
    float stormDepth = 1.0 - smoothstep(0.68, 1.08, abs(q.z));
    float anvilHeight = smoothstep(-0.78, -0.40, q.y)
                      * (1.0 - smoothstep(0.78, 1.08, q.y));
    float envelope = stormWidth * stormDepth * anvilHeight;

    // Local density variations distinguish the updraft, overshooting top and shelf inflow.
    float updraftCore = exp(-dot(q.xz - vec2(-0.10, 0.0),
                                 q.xz - vec2(-0.10, 0.0)) * 2.1)
                       * smoothstep(-0.45, 0.12, q.y);
    float overshootRegion = exp(-pow((q.y - 0.68) * 3.2, 2.0))
                          * exp(-dot(q.xz, q.xz) * 3.0);
    float shelfRegion = exp(-pow((q.y + 0.48) * 4.0, 2.0))
                      * (1.0 - smoothstep(0.55, 1.0, abs(q.x)))
                      * (1.0 - smoothstep(0.55, 0.95, abs(q.z)));
    float convectiveBoost = updraftCore * 0.16 + overshootRegion * 0.10
                          + shelfRegion * 0.11;

    float erosion = (broad - 0.48) * 0.34
                  + (billows - 0.48) * 0.24
                  + (medium - 0.5) * 0.12
                  + (fine - 0.5) * 0.055
                  + (cellular - 0.5) * 0.035;
    float rawDensity = 0.48 + erosion + convectiveBoost;
    return clamp(smoothstep(0.49, 0.68, rawDensity) * envelope * uDetail, 0.0, 1.0);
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

    float rotation = angle * 2.7 - h * 22.0 + uTime * 0.0045 * uWind;
    vec3 spiralCoord = vec3(cos(rotation) * 2.7, h * 9.0,
                            sin(rotation) * 2.7);
    float turbulent = fbm(spiralCoord + vec3(uTime * 0.003, 0.0, 0.0));
    float fineTurbulence = noise3(spiralCoord * 3.4 - vec3(0.0, uTime * 0.008, 0.0));
    float radiusWobble = (turbulent - 0.48) * 0.115
                       + (fineTurbulence - 0.5) * 0.035;
    float radiusBand = 1.0 + 0.10 * sin(angle * 8.0 + h * 31.0 - uTime * 0.006);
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

float rainWallDensity(vec3 p) {
    // Narrow, vertically stretched precipitation shafts with wind-sheared edges.
    float shear = p.x + 0.22 * sin(p.y * 4.2 + uTime * 0.003 * uWind);
    float curtain = exp(-pow(shear * 2.7, 2.0));
    float bands = 0.58 + 0.42 * fbm(vec3(p.x * 8.0, p.y * 2.8,
                                         p.z * 4.0 + uTime * 0.004));
    float streaks = noise3(vec3(p.x * 24.0, p.y * 5.0,
                                 p.z * 13.0 + uTime * 0.008));
    float vertical = smoothstep(-0.98, -0.72, p.y)
                   * (1.0 - smoothstep(0.72, 0.98, p.y));
    float depth = 1.0 - smoothstep(0.35, 1.0, abs(p.z));
    return clamp(curtain * bands * smoothstep(0.28, 0.72, streaks)
                 * vertical * depth * 0.78, 0.0, 1.0);
}

float debrisDensity(vec3 p) {
    // Dust/spray cloud surrounding the circulation near ground level.
    float radius = length(p.xz);
    float orbitAngle = atan(p.z, p.x);
    float slowOrbit = orbitAngle - uTime * 0.0045 * uWind;
    float radialBand = exp(-pow((radius - (0.48 + 0.08 *
                           sin(slowOrbit * 5.0 + uTime * 0.001))) * 3.2, 2.0));
    float dust = fbm(vec3(p.x * 5.0, p.y * 3.2,
                          p.z * 5.0) + vec3(uTime * 0.002, 0.0,
                                            -uTime * 0.0025));
    float lowCloud = exp(-pow((p.y + 0.12) * 2.0, 2.0));
    float fragments = noise3(floor(p * vec3(15.0, 10.0, 15.0)) * 0.73);
    float chunkyDebris = smoothstep(0.66, 0.88, fragments)
                       * radialBand * lowCloud;
    float raggedDust = smoothstep(0.34, 0.66, dust)
                     * radialBand * lowCloud * 0.72;
    // Thin, irregular vertical streaks evoke uprooted vegetation in the debris veil.
    float treeLike = smoothstep(0.72, 0.94,
        noise3(vec3(floor(p.x * 19.0), p.y * 3.0,
                    floor(p.z * 19.0)) + vec3(0.0, uTime * 0.001, 0.0)))
        * exp(-pow((radius - 0.58) * 5.0, 2.0))
        * (1.0 - smoothstep(0.35, 0.92, abs(p.y)));
    return clamp(max(raggedDust, chunkyDebris * 0.82) + treeLike * 0.28, 0.0, 1.0);
}

float fieldDensity(vec3 p) {
    if (uShape == 1) return tornadoDensity(p);
    if (uShape == 2) return rainWallDensity(p);
    if (uShape == 3) return debrisDensity(p);
    return cloudDensity(p);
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
            float silverLining = rim * (uShape == 0 ? 0.30 : (uShape == 1 ? 0.10 : 0.03));
            float shade = (uShape == 2 ? 0.62 : (uShape == 3 ? 0.34 : 0.42)) + diffuse * 0.30;\n            shade *= heightLight * selfShadow
                        + silverLining;
            vec3 sampleLight = uColor.rgb * shade;

            float extinction = uShape == 1 ? 3.8 : (uShape == 2 ? 1.15 : (uShape == 3 ? 2.8 : 2.35));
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
