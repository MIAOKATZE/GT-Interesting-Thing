// SPDX-License-Identifier: AGPL-3.0-only
#version 120

uniform sampler2D silhouette;
varying vec2 uv;
void main() {
    vec4 base = texture2D(silhouette, uv);
    if (base.a > .995) {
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
