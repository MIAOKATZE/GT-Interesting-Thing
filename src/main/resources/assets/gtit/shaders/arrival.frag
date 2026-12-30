// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
#version 120
// A gold ribbon splits into two wings. The turquoise edge follows the shockwave at ground contact.
uniform float age, aspect, landing;
varying vec2 point;
const vec3 HONEY = vec3(1., .605, .185);
const vec3 MINT = vec3(.239, .94, .90);
float glow(float x, float width) {
    return 1. / (1. + x*x*width);
}
float hash(float n) { return fract(sin(n * 127.47 + 3.71) * 3197.173); }
void main() {
    vec2 p = vec2(point.x*aspect, point.y);
    float after = age-landing;
    float outflow = 1.-smoothstep(9.,29.,age);
    float seal = 1.-smoothstep(2.,10.,age);
    float wave = smoothstep(-1.,.8,after)*(1.-smoothstep(3.,16.,after));
    float open = smoothstep(0.,9.,age);
    float r = length(p);
    float a = atan(p.y+.000001,p.x);
    float rays = hash(floor(a * 49.));
    float flare = glow(p.y-.14*p.x,27000.) * exp(-3.8*abs(p.x)) * seal;
    float radius = .162+open*.13;
    float rim = glow(r-radius,17500.)*(.5+.5*cos(8.*a-age*.25));
    float ring = r - .085 - .091*max(after,0.);
    float waveLight = glow(ring,3100.) + .18*glow(ring+.062,480.);
    float wind = pow(rays,7.)*smoothstep(.14,.72,r)*(.5+.5*wave);
    // The curves move off the crosshair before either silhouette can be covered.
    float x=abs(p.x);
    float y=p.y-.36*x+.145*sin(x*6.2)-.13*open+.065;
    float sweep = smoothstep(.09,.31,x)*(1.-smoothstep(.33,.87,x))*(1.-smoothstep(.04,.27,abs(y)));
    float filaments = .18*glow(y,180.)+.27*glow(y,18500.)+.18*glow(y+.029,38000.);
    float feathers = pow(max(.0,cos(92.*(x-.38*y)-age*.30)),16.);
    vec3 radiance = HONEY * (.42*flare + seal*(rim*.48+.25*glow(r,24.))
        + sweep*(filaments+.24*feathers) + .50*wind);
    radiance += MINT*(.52*waveLight*wave+.13*glow(y-.06,4800.)*sweep);
    float focus = smoothstep(-1.5,.6,after)*(1.-smoothstep(-.04,.08,p.y));
    float clearFace = 1.-.94*focus*(1.-smoothstep(.055,.19,x));
    // Preserve a clear central sight line even on the first flash.
    float sight = smoothstep(.06,.17,r);
    gl_FragColor=vec4(radiance*outflow*clearFace*sight*.64,0.);
}
