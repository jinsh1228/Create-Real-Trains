#version 150
uniform sampler2D SceneDepth;
uniform sampler2D SceneColor;
uniform mat4 Unproject;
uniform vec4 Lamp;
uniform vec3 Forward;
uniform float JProjector;
uniform vec4 Right;
uniform vec3 Beam; // far plane, half-width and distance before falloff
uniform float Limits[153];
in vec2 uv;
out vec4 fragColor;

float visible(int i, float z) {
    return 1.0 - smoothstep(0.15, 0.85, z - Limits[i]);
}

// Interpolate visibility rather than distance across the silhouette of a wall.
float shadow(vec3 p) {
    vec2 grid = clamp((p.xy / p.z + vec2(0.5,0.4375))*16.0, vec2(0), vec2(15.999,7.999));
    ivec2 cell = ivec2(grid);
    int i = cell.y*17+cell.x;
    vec2 f = fract(grid);
    return mix(mix(visible(i,p.z),visible(i+1,p.z),f.x),
               mix(visible(i+17,p.z),visible(i+18,p.z),f.x),f.y);
}

void main() {
    float depth = texture(SceneDepth, uv).r;
    if (depth >= 1.0) discard;
    vec4 point = Unproject * vec4(uv*2.0-1.0, depth*2.0-1.0, 1.0);
    vec3 delta = point.xyz/point.w - Lamp.xyz;
    vec3 p = vec3(dot(delta,Right.xyz), dot(delta,cross(Right.xyz,Forward)), dot(delta,Forward));
    if (p.z <= 0.0 || p.z >= Beam.x || abs(p.x) > Beam.y || p.y > 3.0 || p.y < -12.0) discard;

    if (JProjector > .5) {
        // One J-series housing per pass. The near reflector covers its own rail,
        // and the shallow long-throw optics overlap down the centreline.
        // Distances and spread are approximations, not a measured photometric map.
        float z = p.z;
        float x = p.x + Right.w * smoothstep(1.,32.,z);
        vec2 cone = vec2(x, p.y + .048*z) / vec2(.52+.050*z, .41+.047*z);
        vec2 nearCone = vec2(p.x+.21*Right.w, p.y+.174*z) / vec2(.77+.097*z, .68+.125*z);
        float reach = exp2(-dot(cone,cone)*1.47) * (1.-smoothstep(Beam.z,Beam.x,z));
        float spread = exp2(-dot(nearCone,nearCone)*1.18) * (1.-smoothstep(9.,35.,z));
        float power = .77*reach + .67*spread;
        power *= smoothstep(1.50,4.80,z) * (1.-smoothstep(.30,1.14+.012*z,p.y));
        if (power < .001) discard;
        vec3 rgb = texture(SceneColor,uv).rgb;
        vec3 reflected = (rgb*1.85+vec3(.072,.076,.083)) * (1.-rgb);
        fragColor = vec4(Lamp.w*power*shadow(p)*reflected*vec3(.976,.992,1.),0.);
        return;
    }

    // Two lenses resolve into one broad pool beyond the near field. Leave a soft
    // cutoff above the rail and spill onto sleepers immediately below the cab.
    bool highSpeed = Beam.x > 60.0;
    float w = 1.22 + (highSpeed ? 0.136 : 0.175)*p.z;
    float lateral = 1.0 - smoothstep(0.05,1.0,abs(abs(p.x)-Right.w)/w);
    float center = (1.0-smoothstep(0.0,w+Right.w,abs(p.x)))*0.78;
    float top = 1.0-smoothstep(-0.24,0.65+0.035*p.z,p.y);
    float low = smoothstep(-6.3-0.075*p.z,-4.4-0.05*p.z,p.y);
    float range = (0.26+0.74*smoothstep(0.0,6.5,p.z))*(1.0-smoothstep(Beam.z,Beam.x,p.z));
    // E5's lamps sit above the windscreen, 9.13 blocks behind the tip. A ray
    // just grazing the crown first meets the rail ~20.7 blocks from the visor.
    // Retain the elevated portion of the beam on tunnel walls and other objects.
    if (highSpeed) {
        float slope = -p.y / p.z;
        float occlusion = 1.0 - smoothstep(.172,.201,slope);
        range *= smoothstep(9.15,11.3,p.z) * occlusion;
    }
    float energy = Lamp.w * max(lateral,center) * top * low * range * shadow(p);
    if (energy < 0.002) discard;
    // Reflect the actual track, ballast and terrain colours, including Create geometry.
    vec3 surface = texture(SceneColor,uv).rgb;
    vec3 reflected = (surface*1.62 + vec3(0.066,0.071,0.076))*(1.0-surface);
    fragColor = vec4(energy*reflected*vec3(0.93,0.977,1.0), 0.0);
}
