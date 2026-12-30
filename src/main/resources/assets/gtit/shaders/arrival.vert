// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
#version 120
varying vec2 point;
void main() {
    point = gl_Vertex.xy * .5;
    gl_Position = gl_Vertex;
}
