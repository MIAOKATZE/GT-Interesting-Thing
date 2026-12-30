// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
#version 120

// Swatch rows select a finish. Current lights and camera are shared with the gallery and desktop baker.
uniform sampler2D palette;
uniform float sun;
varying vec2 chip;
varying vec3 local;
varying vec3 face;

vec4 soap(vec3 n, vec3 dye, float spec, float rim) {
    float radius = length(n.xy);
    float angle = .72 * radius + .24 * n.x - .25 * n.y + .044 * sun;
    vec3 band = .55 + .45 * cos(6.2831853 * (vec3(.0, .33, .66) + angle));
    vec3 c = mix(vec3(.93, .99, 1.0), mix(dye, band, .68), .38 + .27 * radius + .25 * rim);
    c += vec3(.18, .15, .18) * smoothstep(.74, .93, radius);
    // An offset crescent follows the squashed surface. Leave the suspended face legible.
    vec2 glass = n.xy + vec2(-.06 * sun, .01);
    float arc = 1.0 - smoothstep(.021, .057, abs(length(glass) - .765));
    float reflection = arc * (smoothstep(.62, .748, dot(glass, vec2(-.63, .81)))
                       + .86 * smoothstep(.64, .774, dot(glass, vec2(.65, -.86))));
    reflection += 1.0 - smoothstep(.024, .066, length(glass - vec2(-.752, .111)));
    reflection += 1.0 - smoothstep(.054, .122, length(glass - vec2(-.469, .341)));
    reflection = min(1.0, reflection + .12 * smoothstep(.972, .995, spec));
    float alpha = min(.97, .34 + .26 * radius + .29 * smoothstep(.61, .89, radius) + .13 * rim);
    // MiaoVision uses separate SRC_ALPHA / ONE blending into the premultiplied target.
    return mix(vec4(c, alpha), vec4(1.0, 1.0, .991, 1.0), reflection);
}

void main() {
    vec3 dye = texture2D(palette, chip).rgb;
    float row = floor(chip.y * 16.0);
    vec3 n = normalize(face);
    vec3 light = normalize(vec3(-.52 + .19 * sun, .72, .60));
    float key = dot(light, n);
    float spec = max(0.0, dot(n, normalize(light + vec3(0.0, 0.0, 1.0))));
    float facing = clamp(n.z, 0.0, 1.0);
    float rim = pow(1.0 - facing, 3.0);
    if (row == 3.0) {
        if (n.z < 0.0) discard;
        gl_FragColor = soap(n, dye, spec, rim);
        return;
    }

    vec3 c;
    if (row == 1.0) {
        // A warm ground band, cool sky reflection and bright metal edges.
        float band = n.y + .18 * n.x + .13 * sun;
        c = dye * mix(vec3(.68, .42, .33), vec3(1.09, 1.12, .97), smoothstep(-.17, -.04, band));
        c += vec3(.42, .37, .15) * smoothstep(.37, .45, band) * (1.0 - smoothstep(.48, .73, band));
        c += vec3(.42, .27, .13) * (rim + (1.0 - smoothstep(-.95, -.63, band)) * .87);
        c = mix(c, vec3(1.0, .995, .87), .93 * smoothstep(.928, .973, spec));
    } else if (row == 2.0) {
        c = dye * (.96 + .04 * max(key, 0.0));
    } else if (row == 6.0) {
        c = mix(dye, vec3(1.0), .22 * facing + .38 * rim);
    } else {
        vec3 shade = mix(vec3(.78, .64, .73), vec3(.98, .90, .88), smoothstep(-.15, .13, key));
        c = dye * mix(shade, vec3(1.06, 1.025, .98), smoothstep(.49, .60, key));
        c += vec3(.074, .032, .026) * (1.0 - smoothstep(-.84, .0, n.y));
        if (row == 4.0) {
            float silk = smoothstep(.42, .76, key + .13 * n.x);
            float fibres = sin(local.y * 5.85 - abs(local.x) * 3.6 + .8 * local.z);
            c += vec3(.085, .074, .052) * (silk + .48 * rim) + .022 * fibres;
        } else if (row == 5.0) {
            float fleece = sin(dot(local, vec3(2.4, 2.7, -1.7)));
            c += vec3(.124, .092, .062) * pow(1.0 - facing, 2.0) + .021 * fleece;
        } else {
            c += vec3(.10, .075, .042) * rim;
            c = mix(c, vec3(1.0, .94, .85), .34 * smoothstep(.966, .986, spec));
        }
    }
    gl_FragColor = vec4(c, 1.0);
}
