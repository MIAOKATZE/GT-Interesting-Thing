// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
#version 120

uniform sampler2D silhouette;
uniform vec3 foot;
uniform vec3 trim;
varying vec2 uv;

// The width is in model units, independent of the framebuffer or GUI scale.
float border() {
    float a = 0.0;
    for (int i = 0; i < 12; i++) {
        float angle = float(i) * .52359878;
        vec2 offset = vec2(cos(angle), sin(angle)) * (1.21 / 64.0);
        a = max(a, texture2D(silhouette, uv + offset).a);
    }
    return smoothstep(.05, .82, a);
}

void main() {
    // Downsample premultiplied colour and coverage together at small pointer sizes.
    vec2 d = clamp(.25 * fwidth(uv), vec2(.22 / 192.0), vec2(2.4 / 192.0));
    vec4 a = texture2D(silhouette, uv + d);
    vec4 b = texture2D(silhouette, uv - d);
    d.y = -d.y;
    vec4 c = texture2D(silhouette, uv + d);
    vec4 e = texture2D(silhouette, uv - d);
    vec4 base = .25 * (a + b + c + e);
    // Do not put an opaque backing behind a transparent film.
    if (min(min(a.a, b.a), min(c.a, e.a)) < .32) {
        base += vec4(1.0, .979, .928, 1.0) * border() * (1.0 - base.a);
    }
    vec2 floorPos = (uv - vec2(.5, foot.x)) / vec2(foot.y, .052);
    float ground = foot.z * (1.0 - smoothstep(.0, 1.0, dot(floorPos, floorPos)));
    // Reuse the lit front wall while the prize passes the rim, without a second mesh pass.
    float lip = 1.0 - smoothstep(.0, .012, uv.y - .434 + .138 * (uv.x - .5));
    float visibility = trim.x * mix(1.0, lip, trim.y);
    float gleam = max(0.0, 1.0 - abs(uv.x - .19 * uv.y - trim.z) * 12.0);
    if (trim.z > .0) base.rgb += vec3(.25, .17, .064) * gleam * gleam * base.a;
    gl_FragColor = visibility * (base + vec4(.23, .095, .13, 1.0) * ground * (1.0 - base.a));
}
