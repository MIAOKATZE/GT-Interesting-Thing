// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
#version 120

uniform sampler2D palette;
varying vec2 chip;
varying vec3 face;
varying vec3 paint;
varying vec2 local;
varying float depth;

void main() {
    if (paint.b > .99) {
        // The soft lobe recedes with height. Only the much smaller contact
        // lobe touches the foot. Both fade inside the 128px portal.
        float soft = max(0.0, 1.0 - dot(chip, chip));
        vec2 border = min(local, 128.0 - local);
        float a = soft * soft * (paint.r + paint.g * soft);
        gl_FragColor = vec4(.188, .094, .122, a * smoothstep(0.0, 3.0, min(border.x, border.y)));
        return;
    }

    vec4 swatch = texture2D(palette, chip);
    if (swatch.a <= .45) discard;
    vec3 c = swatch.rgb;
    vec3 n = face * inversesqrt(max(dot(face, face), .000001));
    float key = dot(n, normalize(vec3(-.34, .81, .55)));
    int kind = int(paint.b * 255.0 + .5);
    if (kind == 32) {
        // Printed characters are relief geometry on the actual keycap.
        c *= .831;
    } else if (kind == 10) {
        float k = n.y > .84 ? 1.0 : n.y < -.5 ? .77 : .89 + key * .11;
        c *= vec3(k, mix(k, k*k, .35), mix(k, k*k, .25));
    } else if (kind == 28 || kind == 29) {
        float rim = smoothstep(.69, .99, dot(n, normalize(vec3(-.26, .36, .89))));
        c *= mix(vec3(.76, .65, .64), vec3(1.06, 1.06, 1.04), smoothstep(-.69, .86, key));
        if (kind == 28) c = mix(c, vec3(1., .935, .747), .28 * rim * rim);
        else c *= mix(.85, 1., smoothstep(-11., -.6, local.y));
    } else if (kind >= 6) {
        c *= mix(vec3(.84, .78, .78), vec3(1.035, 1.025, 1.009), smoothstep(-.85, 1.0, key));
        if (kind == 25 || kind == 26) {
            // A curved band travels with this lock. No time-driven shimmer.
            float front = kind == 25 ? 1.0 : 0.0;
            float strand = local.y + mix(5.2, 7.17, front) + .17 * local.x;
            float light = smoothstep(.20, .93, dot(n, vec3(-.35, .24, .90)));
            float band = abs(strand + 2.3 * n.x - 1.37 * n.y);
            float gloss = mix(.63, 1.0, front) * light * (1.0 - smoothstep(.56, 1.49, band));
            float shade = smoothstep(.2, .82, abs(n.x)) * (1.0 - light);
            c *= mix(vec3(1.0), vec3(.97, .87, .83), shade);
            c = mix(c, vec3(1.0, .919, .715), .48 * gloss);
        }
        if (kind == 8) c *= mix(.89, 1.0, smoothstep(-19.5, 4.5, depth));
    } else if (kind != 2) {
        float amount = kind == 1 ? .016 : kind == 3 ? .042 : kind == 5 ? .02 : .067;
        c *= mix(1.0 - amount, 1.0, smoothstep(-19.0, 11.0, depth));
    }
    gl_FragColor = vec4(clamp(c, 0.0, 1.0), swatch.a);
}
