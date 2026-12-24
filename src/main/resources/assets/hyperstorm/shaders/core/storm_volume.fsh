#version 150

in vec3 worldPosition;
in vec4 vertexColor;

uniform float uTime;
uniform int uShape;
uniform int uStepCount;
uniform float uDensity;
uniform float uDetail;
uniform float uWind;
uniform float uPressureDrop;
uniform float uMesoRotation;
uniform float uWetness;
uniform vec2 uWindDirection;
uniform vec2 uViewportSize;
uniform mat4 uInverseProjection;
uniform sampler2D uDepthTexture;
uniform vec4 uColor;
uniform vec3 uCamera;
uniform vec3 uCenter;
uniform vec3 uHalfSize;
uniform vec3 uViewAxisX;
uniform vec3 uViewAxisY;
uniform vec3 uViewAxisZ;

out vec4 fragColor;

float hash31(vec3 p) {
    p = fract(p * .1031);
    p += dot(p, p.yzx + 33.33);
    return fract((p.x + p.y) * p.z);
}

float hsNoise3(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);

    float a = hash31(i);
    float b = hash31(i + vec3(1, 0, 0));
    float c = hash31(i + vec3(0, 1, 0));
    float d = hash31(i + vec3(1, 1, 0));
    float e = hash31(i + vec3(0, 0, 1));
    float f1 = hash31(i + vec3(1, 0, 1));
    float g = hash31(i + vec3(0, 1, 1));
    float h = hash31(i + vec3(1, 1, 1));

    return mix(
        mix(mix(a, b, f.x), mix(c, d, f.x), f.y),
        mix(mix(e, f1, f.x), mix(g, h, f.x), f.y),
        f.z
    );
}

float fbm(vec3 p) {
    float sum = 0.0;
    float amplitude = .52;
    float total = 0.0;
    mat3 rotation = mat3(
        0, .8, .6,
        -.8, .36, -.48,
        -.6, -.48, .64
    );

    for (int octave = 0; octave < 6; octave++) {
        sum += hsNoise3(p) * amplitude;
        total += amplitude;
        p = rotation * p * 2.02 + vec3(13.1, 7.7, 3.4);
        amplitude *= .48;
    }
    return sum / total;
}

// Continuous, domain-warped cloud density: no stacked spheres or ellipsoid lobes.
float cloudDensity(vec3 p) {
    float mesoAngle = uTime * (.00028 + uMesoRotation * .00115);
    float mesoCos = cos(mesoAngle);
    float mesoSin = sin(mesoAngle);
    vec2 stormRelative = p.xz;
    vec2 rotatingStorm = vec2(
        stormRelative.x * mesoCos - stormRelative.y * mesoSin,
        stormRelative.x * mesoSin + stormRelative.y * mesoCos
    );
    vec3 advected = vec3(rotatingStorm.x, p.y, rotatingStorm.y)
        + vec3(uWindDirection.x, 0.0, uWindDirection.y)
        * (uTime * .00075 * uWind);
    vec3 warp = vec3(
        fbm(advected * 2.9 + vec3(0, uTime * .0005, 0)),
        fbm(advected * 2.9 + vec3(7.1, 2.3, 4.7)),
        fbm(advected * 2.9 + vec3(3.4, 8.2, 1.6))
    ) - .5;

    vec3 q = advected + warp * .42 * uDetail;
    float macroShape = fbm(q * 3.5);
    float billows = fbm(q * 7.8 + vec3(0, uTime * .0007, 0));
    float medium = fbm(q * 16.0 - vec3(uTime * .001, 0, 0));
    float fine = hsNoise3(q * 34.0);
    float wisps = hsNoise3(q * 61.0 + warp * 2.0);

    float width = 1.0 - smoothstep(.78, 1.18, abs(q.x + .10 * sin(q.z * 2.8)));
    float depth = 1.0 - smoothstep(.70, 1.12, abs(q.z));
    float cloudBase = smoothstep(-.94, -.60, q.y);
    float cloudTop = 1.0 - smoothstep(.82, 1.02, q.y);
    float envelope = width * depth * cloudBase * cloudTop;

    float updraft = exp(-dot(q.xz - vec2(-.16, .02), q.xz - vec2(-.16, .02)) * 2.0)
        * smoothstep(-.55, .18, q.y);
    float overshoot = exp(-pow((q.y - .72) * 3.5, 2.0)) * exp(-dot(q.xz, q.xz) * 2.5);
    float shelf = exp(-pow((q.y + .50) * 3.2, 2.0))
        * (1.0 - smoothstep(.62, 1.0, abs(q.x)));
    float pressureForcing = clamp(uPressureDrop / 45.0, 0.0, 1.0);
    float convective = updraft * (.075 + pressureForcing * .018)
        + overshoot * .055 + shelf * (.065 + pressureForcing * .012);

    float field = macroShape * .43 + billows * .34 + medium * .15
        + fine * .055 + wisps * .025;
    float body = smoothstep(.505 - convective, .665 - convective, field);
    float edge = smoothstep(.18, .72, fine * .62 + wisps * .38);
    return clamp(body * envelope * (.76 + edge * .24), 0.0, 1.0);
}

// Rotating low-level mesocyclone structure: two broad spiral inflow bands
// wrap a lowered wall-cloud ring and tighten as storm organisation increases.
float mesocycloneDensity(vec3 p) {
    float rotation = clamp(uMesoRotation, 0.0, 1.0);
    float radius = length(p.xz);
    float angle = atan(p.z, p.x);
    float angularDrift = uTime * (.00042 + rotation * .00135);
    float spiralPhase = angle + radius * (5.2 + rotation * 3.8) - angularDrift;
    float armA = pow(max(0.0, .5 + .5 * cos(spiralPhase)), 5.0);
    float armB = pow(max(0.0, .5 + .5 * cos(spiralPhase + 3.14159)), 7.0) * .62;
    float outerInflow = smoothstep(.20, .48, radius) * (1.0 - smoothstep(.91, 1.08, radius));
    float wallCloudRing = exp(-pow((radius - (.43 + .035 * sin(angle * 2.0 - angularDrift))) * 5.0, 2.0));
    float loweredBase = exp(-pow((p.y + .42 + .10 * cos(angle - angularDrift)) * 3.1, 2.0));
    float risingTower = exp(-dot(p.xz - vec2(-.12, .04), p.xz - vec2(-.12, .04)) * 8.0)
        * smoothstep(-.38, .24, p.y) * (1.0 - smoothstep(.72, 1.0, p.y));
    float turbulentEdges = .68 + .32 * fbm(vec3(p.x * 8.0, p.y * 5.0, p.z * 8.0)
        + vec3(uTime * .0008, 0.0, -uTime * .0006));
    float organisedBands = (armA + armB) * outerInflow
        * exp(-pow((p.y + .27) * 2.0, 2.0));
    float wallCloud = wallCloudRing * loweredBase * (.42 + rotation * .40);
    return clamp((organisedBands * (.20 + rotation * .72)
        + wallCloud * (.18 + rotation * .48)
        + risingTower * (.08 + rotation * .26)) * turbulentEdges * uDetail, 0.0, 1.0);
}

float tornadoProfile(float height) {
    float pressureCore = clamp(uPressureDrop / 45.0, 0.0, 1.0);
    return mix(.085, .39, pow(clamp(height, 0.0, 1.0), .78)) * (1.0 + pressureCore * .24)
        + .035 * exp(-pow((height - .30) * 8.0, 2.0))
        + .075 * exp(-pow((height - .86) * 5.0, 2.0));
}

float tornadoDensity(vec3 p) {
    float height = clamp((p.y + 1.0) * .5, 0.0, 1.0);
    float angle = atan(p.z, p.x);
    float radius = length(p.xz);
    float spin = angle * 2.7 - height * 22.0 + uTime * .0042 * uWind;

    vec3 spiral = vec3(cos(spin) * 2.7, height * 9.0, sin(spin) * 2.7);
    float turbulence = fbm(spiral + vec3(uTime * .0007, 0, 0));
    float fine = hsNoise3(spiral * 3.4 - vec3(0, uTime * .0015, 0));
    float outerRadius = tornadoProfile(height)
        * (1.0 + .09 * sin(angle * 8.0 + height * 31.0 - uTime * .004))
        + (turbulence - .5) * .11 + (fine - .5) * .03;
    float innerRadius = max(.012, outerRadius * (.18 + .08 * turbulence));
    float sheath = (1.0 - smoothstep(outerRadius - .065, outerRadius + .045, radius))
        * smoothstep(innerRadius - .025, innerRadius + .045, radius);
    float streamer = .76 + .24 * sin(spin * 2.0 + turbulence * 8.0);
    float filament = smoothstep(.18, .82,
        fbm(vec3(cos(angle * 3.0) * 3.0, height * 13.0, sin(angle * 3.0) * 3.0)
        + uTime * .0006));
    float fade = smoothstep(.012, .16, height) * (1.0 - smoothstep(.92, 1.0, height));
    float dust = (1.0 - smoothstep(0.0, .38, height))
        * (1.0 - smoothstep(0.0, .82, radius))
        * smoothstep(.28, .68, fbm(vec3(p.x * 7.0, height * 10.0, p.z * 7.0))) * .44;

    return clamp((sheath * streamer * (.70 + filament * .30) + dust) * fade * uDetail, 0.0, 1.0);
}

float rainWallDensity(vec3 p) {
    vec2 crossWind = vec2(-uWindDirection.y, uWindDirection.x);
    float crosswindPosition = dot(p.xz, crossWind);
    float shear = crosswindPosition + .18 * sin(p.y * 4.5 + uTime * .0015 * uWind);
    float curtain = exp(-pow(shear * 2.4, 2.0));
    float bands = .55 + .45 * fbm(vec3(p.x * 7.0, p.y * 3.0, p.z * 4.0 + uTime * .002));
    float streaks = hsNoise3(vec3(p.x * 26.0, p.y * 5.0, p.z * 15.0 + uTime * .004));
    vec3 dropSpace = vec3(p.x * 46.0 - p.y * .72,
        p.y * 5.2 - uTime * .0026, p.z * 42.0 - p.y * .38);
    vec3 dropCell = floor(dropSpace);
    vec3 dropLocal = fract(dropSpace);
    float dropX = hash31(dropCell + vec3(3.1, 8.7, 2.4));
    float dropZ = hash31(dropCell + vec3(6.2, 1.9, 9.3));
    vec2 dropOffset = dropLocal.xz - vec2(dropX, dropZ);
    float dropCore = exp(-dot(dropOffset, dropOffset) * 1450.0);
    float dropLength = smoothstep(.015, .12, dropLocal.y)
        * (1.0 - smoothstep(.72, .98, dropLocal.y));
    float individualDrops = dropCore * dropLength;
    float vertical = smoothstep(-1.0, -.78, p.y) * (1.0 - smoothstep(.76, 1.0, p.y));
    float rainBody = smoothstep(.20, .68, streaks) * .34;
    return clamp(curtain * bands * vertical * (rainBody + individualDrops * 1.9), 0.0, 1.0);
}

float debrisDensity(vec3 p) {
    float radius = length(p.xz);
    float angle = atan(p.z, p.x) - uTime * .0048 * uWind;
    float ring = .50 + .075 * sin(angle * 5.0 + uTime * .001);
    float orbit = exp(-pow((radius - ring) * 3.0, 2.0));
    float dust = fbm(vec3(p.x * 5.0, p.y * 3.0, p.z * 5.0)
        + vec3(uTime * .0009, 0, -uTime * .001));
    float ground = exp(-pow((p.y + .12) * 2.0, 2.0));
    float gaps = smoothstep(.26, .72, dust);
    float spray = hsNoise3(p * 18.0 + vec3(0, uTime * .001, 0));
    return clamp(orbit * ground * (gaps * .68 + smoothstep(.64, .88, spray) * .32), 0.0, 1.0);
}


float segmentDistance(vec3 point, vec3 start, vec3 finish) {
    vec3 segment = finish - start;
    float lengthSquared = max(dot(segment, segment), .0001);
    float along = clamp(dot(point - start, segment) / lengthSquared, 0.0, 1.0);
    return length(point - (start + segment * along));
}

// A short, branching electrical discharge embedded in the cloud volume.
// The pulse envelope creates paired flashes rather than a continuously glowing line.
float lightningPulse() {
    float phase = mod(uTime + 37.0, 260.0);
    float firstFlash = exp(-pow((phase - 188.0) * .16, 2.0));
    float returnStroke = .62 * exp(-pow((phase - 192.5) * .20, 2.0));
    return clamp(firstFlash + returnStroke, 0.0, 1.0);
}

float lightningEmission(vec3 p) {
    float pulse = lightningPulse();
    if (pulse < .002) return 0.0;

    float timeWarp = uTime * .0018;
    vec3 a = vec3(-.20, -.985, .10);
    vec3 b = vec3(-.08 + .045 * sin(timeWarp * 2.0), -.40,
        .06 + .035 * cos(timeWarp * 1.7));
    vec3 c = vec3(.015 + .055 * sin(timeWarp * 1.3 + 1.0), .08,
        -.025 + .04 * cos(timeWarp * 1.9));
    vec3 d = vec3(-.045 + .06 * sin(timeWarp * 1.6 + 2.0), .48,
        .035 + .045 * cos(timeWarp * 1.4));
    vec3 e = vec3(.025, .88, -.04);

    float distanceToBolt = min(
        min(segmentDistance(p, a, b), segmentDistance(p, b, c)),
        min(segmentDistance(p, c, d), segmentDistance(p, d, e))
    );

    // Four staggered forks split from the main channel and taper toward their tips.
    for (int branch = 0; branch < 4; branch++) {
        float index = float(branch);
        float side = (branch == 0 || branch == 2) ? -1.0 : 1.0;
        float branchY = -.54 + index * .34;
        float branchX = -.13 + .055 * sin(branchY * 7.0 + timeWarp * 2.0);
        float branchZ = .055 * cos(branchY * 5.0 + timeWarp);
        vec3 forkStart = vec3(branchX, branchY, branchZ);
        vec3 forkEnd = forkStart + vec3(
            side * (.19 + .035 * sin(index * 3.1 + timeWarp)),
            .12 + .025 * cos(index * 2.0),
            side * (.10 + .035 * cos(index * 4.0 + timeWarp))
        );
        vec3 forkTip = forkEnd + vec3(
            side * .105, -.095, side * .065
        );
        distanceToBolt = min(distanceToBolt, segmentDistance(p, forkStart, forkEnd));
        distanceToBolt = min(distanceToBolt, segmentDistance(p, forkEnd, forkTip));
    }

    float hotCore = exp(-distanceToBolt * 190.0);
    float blueHalo = exp(-distanceToBolt * 34.0);
    return pulse * (hotCore * 1.0 + blueHalo * .16);
}

float fieldDensity(vec3 p) {
    if (uShape == 1) return tornadoDensity(p);
    if (uShape == 2) return rainWallDensity(p);
    if (uShape == 3) return debrisDensity(p);
    if (uShape == 4) return lightningEmission(p);
    if (uShape == 7) return mesocycloneDensity(p);
    if (uShape == 6) {
        vec2 worldXZ = uCenter.xz + p.xz * uHalfSize.xz;
        vec2 tile = floor(worldXZ / 4.0);
        vec2 local = fract(worldXZ / 4.0);
        float tileSeed = hash31(vec3(tile.x, 17.0, tile.y));
        vec2 puddleCenter = vec2(hash31(vec3(tile, 3.7)),
            hash31(vec3(tile + vec2(11.3, 5.1), 8.2)));
        vec2 puddleDelta = (local - puddleCenter) * vec2(1.0, 1.35);
        float puddleShape = 1.0 - smoothstep(.12, .47, length(puddleDelta));
        float puddleMask = step(.31, tileSeed);
        float surfaceFilm = .045 + puddleShape * puddleMask * .82;
        float ripplePhase = length(puddleDelta) * 34.0 - uTime * .052 - tileSeed * 6.2831;
        float ripple = pow(.5 + .5 * sin(ripplePhase), 12.0) * puddleShape * puddleMask;
        float surfaceMask = exp(-abs(p.y) * 72.0);
        return clamp((surfaceFilm + ripple * .10) * surfaceMask * uWetness, 0.0, 1.0);
    }
    if (uShape == 5) {
        float radius = length(p.xz);
        float seed = hash31(floor(uCenter / 4.0));
        float cycle = fract(uTime * .012 + seed);
        float ringRadius = .10 + cycle * .82;
        float expandingRing = exp(-pow((radius - ringRadius) * 48.0, 2.0)) * (1.0 - cycle);
        float impactCrown = exp(-pow((radius - .105) * 26.0, 2.0)) * exp(-cycle * 5.0);
        float surfaceMask = exp(-abs(p.y) * 38.0);
        float fineRipples = .5 + .5 * sin(radius * 92.0 - uTime * .075);
        return clamp((expandingRing * .92 + impactCrown * .26
            + expandingRing * fineRipples * .18) * surfaceMask, 0.0, 1.0);
    }
    return cloudDensity(p);
}

bool boxHit(vec3 origin, vec3 direction, out float nearT, out float farT) {
    vec3 safeDirection = vec3(
        abs(direction.x) < .00001 ? (direction.x < 0.0 ? -.00001 : .00001) : direction.x,
        abs(direction.y) < .00001 ? (direction.y < 0.0 ? -.00001 : .00001) : direction.y,
        abs(direction.z) < .00001 ? (direction.z < 0.0 ? -.00001 : .00001) : direction.z
    );
    vec3 first = (-vec3(1.0) - origin) / safeDirection;
    vec3 second = (vec3(1.0) - origin) / safeDirection;
    vec3 lower = min(first, second);
    vec3 upper = max(first, second);
    nearT = max(max(max(lower.x, lower.y), lower.z), 0.0);
    farT = min(min(upper.x, upper.y), upper.z);
    return farT > nearT;
}

float lightTransmittance(vec3 position, vec3 lightDirection) {
    float opticalDepth = 0.0;
    for (int sampleIndex = 1; sampleIndex <= 3; sampleIndex++) {
        opticalDepth += fieldDensity(position + lightDirection * (float(sampleIndex) * .085));
    }
    return exp(-opticalDepth * (uShape == 0 ? .34 : .20));
}

void main() {
    // The cube vertices are transformed by Minecraft's camera matrix. Rebuild the ray
    // in world axes using the transformed basis, then intersect the true world-space box.
    vec3 rayCamera = normalize(worldPosition);
    vec3 rayWorld = normalize(vec3(
        dot(rayCamera, uViewAxisX),
        dot(rayCamera, uViewAxisY),
        dot(rayCamera, uViewAxisZ)
    ));

    vec3 origin = (uCamera - uCenter) / uHalfSize;
    vec3 direction = rayWorld / uHalfSize;
    float nearT;
    float farT;
    if (!boxHit(origin, direction, nearT, farT)) discard;

    float stepLength = (farT - nearT) / float(uStepCount);
    float jitter = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))
        + uTime * .013) * 43758.5453);
    float transmittance = 1.0;
    vec3 accumulatedLight = vec3(0.0);
    vec3 sunWorld = normalize(vec3(-.42, .72, -.54));
    vec3 sunLocal = normalize(sunWorld / uHalfSize);
    float shadow = 1.0;

    for (int sampleIndex = 0; sampleIndex < 96; sampleIndex++) {
        if (sampleIndex >= uStepCount) break;
        float distanceAlongRay = nearT + (float(sampleIndex) + jitter) * stepLength;
        if (distanceAlongRay > farT) break;

        vec2 screenUv = gl_FragCoord.xy / uViewportSize;
        float sceneDepth = texture(uDepthTexture, screenUv).r;
        if (sceneDepth < .999999) {
            vec4 sceneView = uInverseProjection
                * vec4(screenUv * 2.0 - 1.0, sceneDepth * 2.0 - 1.0, 1.0);
            sceneView.xyz /= sceneView.w;
            float opaqueDistance = length(sceneView.xyz);
            if (distanceAlongRay > opaqueDistance + .12) break;
        }

        vec3 position = origin + direction * distanceAlongRay;
        float density = fieldDensity(position) * uDensity;
        if (density > .008) {
            // Reuse a short light march for four view samples. This avoids the former
            // twelve-fold density-evaluation cost of finite-difference normals plus shadows.
            if ((sampleIndex & 3) == 0) {
                shadow = lightTransmittance(position, sunLocal);
            }

            float forwardScatter = pow(max(dot(-rayWorld, sunWorld), 0.0), 2.0);
            float rimLight = pow(1.0 - abs(dot(rayWorld, sunWorld)), 2.0);
            float heightLight = clamp(position.y * .38 + .64, .16, 1.0);
            float ambient = uShape == 0 ? .24 : (uShape == 2 ? .34 : .12);
            float phase = .72 + .28 * forwardScatter;
            float cloudFlash = (uShape == 0 || uShape == 7) ? lightningPulse() : 0.0;
            float shade = (ambient + shadow * .24 + rimLight * (uShape == 0 ? .18 : .07)
                + forwardScatter * .08 + cloudFlash * .72) * heightLight * phase;
            if (uShape == 6) {
                vec3 reflectedView = reflect(rayWorld, vec3(0.0, 1.0, 0.0));
                float specular = pow(max(dot(reflectedView, sunWorld), 0.0), 38.0);
                shade = (.22 + specular * .95) * (.45 + uWetness * .55);
            }

            float extinction = uShape == 1 ? 3.7
                : (uShape == 2 ? 1.65 : (uShape == 3 ? 2.5 : (uShape == 4 ? 6.2 : ((uShape == 5 || uShape == 6) ? 3.0 : 2.15))));
            float opacity = 1.0 - exp(-density * stepLength * extinction);
            accumulatedLight += transmittance * opacity * uColor.rgb * shade;
            if (uShape == 6) {
                accumulatedLight += transmittance * opacity * vec3(.30, .39, .48)
                    * pow(max(dot(reflect(rayWorld, vec3(0.0, 1.0, 0.0)), sunWorld), 0.0), 38.0) * .55;
            }
            if (uShape == 0) {
                float bolt = lightningEmission(position) * cloudDensity(position);
                accumulatedLight += transmittance * vec3(.64, .78, 1.0)
                    * bolt * stepLength * 5.5;
            } else if (uShape == 4) {
                accumulatedLight += transmittance * vec3(.58, .76, 1.0)
                    * lightningEmission(position) * stepLength * 8.0;
            }
            transmittance *= 1.0 - opacity;
        }
        if (transmittance < .012) break;
    }

    float alpha = 1.0 - transmittance;
    fragColor = vec4(accumulatedLight * vertexColor.rgb, alpha * uColor.a * vertexColor.a);
}
