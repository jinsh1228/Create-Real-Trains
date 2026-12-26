#version 150

#moj_import <light.glsl>
#moj_import <fog.glsl>

in vec3 Position;
in vec3 Normal;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;

uniform sampler2D Sampler1, Sampler2;
uniform mat4 ModelViewMat, ProjMat, CarPose;
uniform mat3 CarNormal;
uniform vec4 CarLight, CarEye;
uniform int FogShape;
uniform vec3 Light0_Direction, Light1_Direction;

out float vertexDistance;
out vec2 texCoord;
out vec3 carPosition, carNormal;
out vec4 diffuse, lightMapColor, overlayColor;

void main() {
    vec4 point = CarPose * vec4(Position,1.0);
    gl_Position = ProjMat * ModelViewMat * point;
    vertexDistance = fog_distance(point.xyz,FogShape);
    lightMapColor = texelFetch(Sampler2,ivec2(CarLight.xy),0);
    overlayColor = texelFetch(Sampler1,UV1,0);
    texCoord = UV0;
    carPosition = Position;
    carNormal = Normal;
    vec3 n = Normal;
    if (CarEye.w == 7.0) {
        n.y = mix(n.y,1.0,.32);
    }
    diffuse = minecraft_mix_light(Light0_Direction,Light1_Direction,normalize(CarNormal*n),Color);
}
