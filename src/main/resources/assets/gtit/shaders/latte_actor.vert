// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
#version 120

varying vec2 chip;
varying vec3 face;
varying vec3 paint;
varying vec2 local;
varying float depth;

void main() {
    gl_Position = ftransform();
    chip = gl_MultiTexCoord0.xy;
    paint = gl_Color.rgb;
    local = paint.b > .99 ? gl_Vertex.xy : (paint.rg * 255.0 - 128.0) * .25;
    face = gl_NormalMatrix * gl_Normal;
    depth = (gl_NormalMatrix * gl_Vertex.xyz).z;
}
