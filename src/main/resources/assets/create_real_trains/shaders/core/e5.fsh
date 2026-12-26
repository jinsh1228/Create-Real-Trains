#version 150

#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform vec4 ColorModulator, FogColor, CarEye;
uniform float FogStart, FogEnd, CarSnowEnd;
uniform vec4 CarSnow;

in float vertexDistance;
in vec2 texCoord;
in vec3 carPosition, carNormal;
in vec4 diffuse, lightMapColor, overlayColor;
out vec4 fragColor;

// Noise is locked to each car, so the drift sticks to the surface through curves and portals.
float hash(vec3 cell) {
    vec3 q = fract(cell*.1031);
    q += dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}

float e5Noise(vec3 p) {
    vec3 i = floor(p), t = fract(p);
    t = t*t*(3.0-2.0*t);
    vec3 x = vec3(1,0,0), y = x.zxy, z = x.yzx;
    return mix(mix(mix(hash(i),hash(i+x),t.x),mix(hash(i+y),hash(i+x+y),t.x),t.y),
               mix(mix(hash(i+z),hash(i+x+z),t.x),mix(hash(i+y+z),hash(i+x+y+z),t.x),t.y),t.z);
}

vec3 snow(vec3 paint, vec3 p, vec3 n, float gleam) {
    float roof = max(n.y,0.0) * smoothstep(3.0,5.6,p.y);
    float skirt = 1.0 - smoothstep(.43,2.36,p.y);
    float front = (1.0-smoothstep(-22.9,-9.7,p.z))*max(.2,max(-n.z,n.y));
    // Bogie pockets and inter-car recesses retain more snow than the smooth sides.
    float pockets = 1.0 - smoothstep(.8,4.1,abs(abs(p.z)-15.4));
    float recess = smoothstep(18.0,21.75,abs(p.z));
    float exposure = max(max(roof*.84, front*.89),skirt*(.58+.36*pockets+.4*recess));
    if (exposure < .025) return paint;
    float edge = e5Noise(p*vec3(2.7,3.9,1.6));
    float clumps = e5Noise(p*10.0);
    float grain = e5Noise(p*44.0);
    float t = clamp((p.z + 16.0) / 8.0, 0.0, 4.0);
    float cover = t >= 3.0 ? mix(CarSnow.w, CarSnowEnd, t-3.0)
                           : mix(CarSnow[int(t)], CarSnow[int(t)+1], fract(t));
    if (cover <= .001) return paint;
    float threshold = cover*exposure + .53*edge + .23*clumps + .13*grain;
    float frost = smoothstep(.80,.976,threshold)*smoothstep(0.0,.21,cover);
    float melt = smoothstep(.62,.88,threshold) * (1.0-frost);
    paint *= 1.0-.17*melt;
    paint += vec3(.34,.45,.53)*melt*gleam;
    vec3 ice = mix(vec3(.59,.70,.80),vec3(1.0,.99,.97),.37*edge+.32*clumps+.29*grain);
    return mix(paint,ice,frost);
}

void main() {
    vec4 surface = texture(Sampler0,texCoord);
    if (surface.a < .1) discard;
    vec3 n = normalize(carNormal);
    vec3 v = normalize(CarEye.xyz-carPosition);
    vec3 r = reflect(-v,n);
    float env = 0.0;
    if (CarEye.w == 7.0) {
        // Broad variations across curved panels, locked to the reflected
        // view direction. Small vertical ripples break up the horizon line.
        env = e5Noise(r*vec3(7,4,7)+carPosition*vec3(.12,.19,.18))-.5;
    }
    float altitude = r.y + env*.034;
    float sky = smoothstep(-.14,.26,altitude);
    float edge = 1.0-abs(dot(n,v));
    float horizon = 1.0/(1.0+pow(abs(altitude-.11)*14.0,2.0));
    float sheen = pow(max(0.0,dot(r,normalize(vec3(-.52,.62,-.58)))),22.0);
    float gleam = .36*horizon+.47*sheen+.187*edge*edge;
    if (CarEye.w == 7.0) {
        float teal = smoothstep(.19,.35,surface.g-surface.r);
        vec3 tint = mix(vec3(.76,.88,.91),vec3(.93,1.11,1.16),sky);
        surface.rgb = mix(surface.rgb,surface.rgb*tint,teal);
        surface.rgb += gleam*mix(vec3(.19,.19,.21),vec3(.38,.51,.56),teal);
        surface.rgb += vec3(.036,.076,.116)*sky*teal;
        surface.rgb += (.05*sky+.08*horizon)*env*vec3(.79,.92,1.0);
        // Ground shadow beneath the curved white cover fades into the lower lip.
        float cheek = (1.0-smoothstep(-23.43,-21.4,carPosition.z))
            * smoothstep(.36,.72,carPosition.y) * (1.0-smoothstep(.59,1.96,carPosition.y));
        surface.rgb *= 1.0-.28*cheek*(1.0-teal);
    }
    // Up-facing equipment uses the common CRT geometric snow. Avoid a double coat.
    if ((any(greaterThan(CarSnow,vec4(.001))) || CarSnowEnd > .001)
            && !(CarEye.w == 0.0 && n.y > .4)) {
        surface.rgb = snow(surface.rgb,carPosition,n,gleam);
    }
    vec4 color = surface * diffuse * ColorModulator;
    color.rgb = mix(overlayColor.rgb,color.rgb,overlayColor.a);
    color *= lightMapColor;
    fragColor = linear_fog(color,vertexDistance,FogStart,FogEnd,FogColor);
}
