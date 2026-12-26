#version 150
uniform sampler2D SceneDepth;
uniform sampler2D SceneColor;
uniform mat4 Unproject;
uniform vec4 Lamp;
uniform vec3 Forward;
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

    // Two lenses resolve into one broad pool beyond the near field. Leave a soft
    // cutoff above the rail and spill onto sleepers immediately below the cab.
    bool highSpeed = Beam.x > 60.0;
    float w = 1.22 + (highSpeed ? 0.136 : 0.175)*p.z;
    float lateral = 1.0 - smoothstep(0.05,1.0,abs(abs(p.x)-Right.w)/w);
    float center = (1.0-smoothstep(0.0,w+Right.w,abs(p.x)))*0.78;
    float top = 1.0-smoothstep(-0.24,0.65+0.035*p.z,p.y);
    float low = smoothstep(-6.3-0.075*p.z,-4.4-0.05*p.z,p.y);
    float range = (0.26+0.74*smoothstep(0.0,6.5,p.z))*(1.0-smoothstep(Beam.z,Beam.x,p.z));
    // The long nose lies ahead of the E5 lamp. Preserve the driver’s dark foreground.
    if (highSpeed) range *= smoothstep(7.5,10.0,p.z);
    float energy = Lamp.w * max(lateral,center) * top * low * range * shadow(p);
    if (energy < 0.002) discard;
    // Reflect the actual track, ballast and terrain colours, including Create geometry.
    vec3 surface = texture(SceneColor,uv).rgb;
    vec3 reflected = (surface*1.62 + vec3(0.066,0.071,0.076))*(1.0-surface);
    fragColor = vec4(energy*reflected*vec3(0.93,0.977,1.0), 0.0);
}
