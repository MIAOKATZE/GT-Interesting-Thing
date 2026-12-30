// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
#version 120

varying vec2 chip;
varying vec3 local;
varying vec3 face;
void main() {
    gl_Position = ftransform();
    chip = gl_MultiTexCoord0.xy;
    local = (gl_Color.rgb * 255.0 - 128.0) * .25;
    face = gl_NormalMatrix * gl_Normal;
}
