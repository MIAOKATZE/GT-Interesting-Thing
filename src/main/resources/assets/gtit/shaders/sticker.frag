// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
#version 120

uniform sampler2D silhouette;
uniform vec4 printRegion;
varying vec2 uv;
void main() {
    vec2 footprint = fwidth(uv);
    vec4 base = texture2D(silhouette, uv);
    if (base.a > .995) {
        // A single sample can land between both strokes of '=' when the cursor is tiny.
        // Four quarter-pixel taps cover the print without resampling the silhouette.
        float pixel = max(footprint.x, footprint.y);
        if (base.a == 1.0 && pixel > 1.0 / 128.0
            && all(greaterThan(uv, printRegion.xy)) && all(lessThan(uv, printRegion.zw))) {
            vec2 q = .25 * footprint;
            vec2 r = vec2(q.x, -q.y);
            vec4 mean = .25 * (texture2D(silhouette, uv + q) + texture2D(silhouette, uv - q)
                            + texture2D(silhouette, uv + r) + texture2D(silhouette, uv - r));
            if (mean.a == 1.0) base.rgb = mix(base.rgb, mean.rgb, smoothstep(1.0 / 128.0, 1.0 / 110.0, pixel));
        }
        gl_FragColor = base;
        return;
    }
    float edge = 0.0;
    float line = 0.0;
    // Sample the isolated, premultiplied character. The surrounding GUI is never read.
    for (int i = 0; i < 16; i++) {
        float a = float(i) * .39269908;
        vec2 direction = vec2(cos(a), sin(a)) / 128.0;
        edge = max(edge, texture2D(silhouette, uv + 2.10 * direction).a);
        line = max(line, texture2D(silhouette, uv + .38 * direction).a);
    }
    vec4 rim = vec4(.265,.129,.098,1.0) * line + vec4(1.0,.976,.919,1.0) * edge * (1.0-line);
    gl_FragColor = base + rim * (1.0-base.a);
}
