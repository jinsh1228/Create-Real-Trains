#version 150

#moj_import <light.glsl>
#moj_import <fog.glsl>

in vec3 Position;
in vec3 Normal;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;

uniform sampler2D Sampler1, Sampler2;
uniform mat4 ModelViewMat, ProjMat, CarPose;
uniform mat3 CarNormal;
uniform vec4 CarLight, CarEye, CarPaint;
uniform vec2 CarWhite;
uniform int FogShape;
uniform vec3 Light0_Direction, Light1_Direction;

out float vertexDistance;
out vec2 texCoord0;
out vec4 vertexColor, lightMapColor, overlayColor;

// Same horizon reflection as CarMesh.steelTint, in vehicle coordinates.
vec3 brushedSteel(float polish, float base) {
    vec3 view = CarEye.xyz - Position;
    view *= inversesqrt(max(1e-8, dot(view,view)));
    float facing = dot(view,Normal);
    float y = 2.0*facing*Normal.y - view.y;
    float sky = (y-0.12)*5.0, ground = (y+0.29)*8.0;
    float edge = max(0.0,1.0-abs(facing));
    float value = base + polish*(32.0*y + 59.0/(1.0+sky*sky) - 28.0/(1.0+ground*ground) + 33.0*edge*edge);
    return floor(clamp(value + vec3(-12,0,20)*polish*y,115.0,255.0))/255.0;
}

void main() {
    vec4 point = CarPose * vec4(Position,1.0);
    gl_Position = ProjMat * ModelViewMat * point;
    vertexDistance = fog_distance(point.xyz,FogShape);
    ivec2 light = ivec2(UV2.x == 0 ? CarLight.xy : CarLight.zw);
    lightMapColor = texelFetch(Sampler2,light,0);
    overlayColor = texelFetch(Sampler1,UV1,0);
    texCoord0 = UV0;
    vec4 tint = Color;
    vec3 n = Normal;
    if (CarEye.w == 4.0 || CarEye.w == 7.0) {
        bool satin = CarEye.w == 7.0;
        n.y = mix(n.y,1.0,satin ? 0.25 : 0.46);
        tint.rgb = satin ? brushedSteel(0.36,219.0) : brushedSteel(1.0,188.0);
    } else if (CarPaint.w > 0.0 && UV2.y > 0 && UV2.y < 5) {
        texCoord0 = CarWhite;
        tint.rgb = CarPaint.rgb;
        if (CarPaint.w == 2.0 && UV2.y >= 2)
            tint.rgb = UV2.y == 2 ? vec3(243,223,171)/255.0 : vec3(193,201,207)/255.0;
    }
    // Uniform scale leaves the intentionally softened cabin normals intact.
    n = CarNormal * n;
    if (abs(dot(CarNormal[0],CarNormal[0])-1.0) + abs(dot(CarNormal[1],CarNormal[1])-1.0) > 0.0001)
        n = normalize(n);
    vertexColor = minecraft_mix_light(Light0_Direction,Light1_Direction,n,tint);
}
