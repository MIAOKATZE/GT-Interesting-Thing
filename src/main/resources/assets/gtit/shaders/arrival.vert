// SPDX-License-Identifier: AGPL-3.0-only
#version 120
varying vec2 point;
void main() {
    point = gl_Vertex.xy * .5;
    gl_Position = gl_Vertex;
}
