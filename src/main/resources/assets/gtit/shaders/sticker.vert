// SPDX-License-Identifier: AGPL-3.0-only
#version 120

varying vec2 uv;
void main() {
    gl_Position = ftransform();
    uv = gl_MultiTexCoord0.xy;
}
