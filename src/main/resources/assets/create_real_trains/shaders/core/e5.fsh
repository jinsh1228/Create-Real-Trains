#version 150

#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform vec4 ColorModulator, FogColor, CarEye;
uniform float FogStart, FogEnd, CarSnowEnd;
uniform vec4 CarSnow, Coat, Wayside;
uniform vec2 Pocket;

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

// JR Central J sets. The white film and painted aluminium skirt have a
// continuous clear coat. Reflections use the local horizon, nearby ground
// colours and roof coverage. No extra render pass or baked photo textures.
vec3 jPaint(vec3 base, vec3 p, vec3 n, vec3 v, vec3 r, float env) {
    float day = clamp(Coat.y,0.0,1.0);
    float station = Coat.z;
    float rough = 1.0 - .38*Coat.w;
    float rim = 1.0 - clamp(abs(dot(n,v)),0.0,1.0);
    float fresnel = .036 + .44*pow(rim,4.5);
    float grain = (e5Noise(p*vec3(95.,86.,92.))-.5) * (1.-smoothstep(3.,17.,vertexDistance));
    float h = r.y + .019*env + .009*grain + .003*sin(19.*p.z+4.*p.y);
    float horizon = smoothstep(-.115,.17,h);
    float sky = smoothstep(.06,.64,h);
    float bottom = 1.-smoothstep(1.535,1.57,p.y);
    float white = smoothstep(.64,.89,min(base.r,min(base.g,base.b)));
    float blue = smoothstep(.14,.32,base.b-base.r);
    float enamel = max(white,blue);
    float metal = bottom*(1.-enamel);
    // The fairing's colour is constant through the bends. The projected sky,
    // track and light levels supply the gradient instead of per-strip colours.
    base = mix(base,vec3(.473,.485,.525),metal);
    float under = 1.-smoothstep(.22,1.51,p.y);
    float flare = smoothstep(-.98,-.65,n.y) * (1.-smoothstep(-.33,.05,n.y));
    float face = 1.-smoothstep(-19.,-13.,p.z);
    float rail = exp(-abs(h+.41)*34.) + .48*exp(-abs(h+.56)*57.);
    float apron = smoothstep(.08,.95,abs(n.x)) * metal;
    float trackBed = (1.-smoothstep(-.85,-.45,h)) * apron;
    float ties = 1.-smoothstep(.012,.028+fwidth(p.z),abs(fract((Wayside.w+.7142857*p.z+1.8*r.z)/.64)-.5));
    float pole = (Wayside.w + .7142857*p.z + 5.*r.z/(.30+abs(r.x)))/40.;
    float mast = 1.-smoothstep(.003,.019+fwidth(pole),abs(fract(pole+.5)-.5));
    vec3 earth = mix(vec3(.27,.25,.26),Wayside.rgb,.27) + .06*env;
    earth = mix(earth, vec3(.29,.24,.21) + .08*ties,trackBed);
    vec3 field = mix(earth,vec3(.90,.94,1.0),horizon);
    field = mix(field,vec3(.55,.72,.93),sky);
    field *= 1.-.23*mast*(1.-sky);
    field += .28*rail*vec3(.93,.96,1.);
    field += .35*apron*vec3(.81,.87,.98)*exp(-abs(h+.74+.03*env)*43.);
    field *= 1.-.37*apron*mast;
    // On compound curves the narrow specular line runs along the eyebrow
    // and the broad second lobe follows the shoulder into the bodyside.
    float lip = .11+.018*sin(p.z*1.7)+.02*r.x;
    float strip = exp(-abs(h-lip)*64./rough);
    float broad = exp(-abs(h-.18)*7.);
    float sun = max(0.,dot(r,normalize(vec3(-.42,.56,-.72))));
    float gloss = .13*broad + (.11+.16*station)*strip + day*(.21*pow(sun,35.)+.55*pow(sun,420.));
    vec3 paint = base*(.898+.074*n.y+.046*n.x+.032*env+.012*grain);
    float centre = 1.-smoothstep(.04,1.14,abs(p.x));
    paint += face*white*centre * vec3(.039,.04,.053)*tanh(12.*p.x);
    paint -= face*white*vec3(.046,.039,.021)*(1.-smoothstep(.28,.94,n.y));
    paint += white*vec3(.04,.046,.055)*smoothstep(-.32,.19,n.y);
    paint *= 1.-.10*face*(1.-smoothstep(.0,.86,abs(p.x)))*(1.-white*.72);
    paint = mix(paint,field,min(.54,fresnel+.135*metal+.17*apron+.025*blue));
    paint += gloss*(.45+.55*rim)*mix(vec3(.91,.95,1.),vec3(1.),day);
    paint *= 1.-metal*(.37*under+.12*under*under-.038*flare);
    // Roll off white specular peaks instead of flattening the sunlit crown.
    vec3 hot = max(paint-.925,vec3(0.));
    paint = paint-hot+hot/(1.+hot*10.5);
    return paint;
}

void main() {
    // Closed panels and the rest of the body use a zero sign.
    if ((carPosition.z-Pocket.x)*Pocket.y < 0.) discard;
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
        if (Coat.x > .5) {
            surface.rgb = jPaint(surface.rgb,carPosition,n,v,r,env);
        } else {
        float teal = smoothstep(.19,.35,surface.g-surface.r);
        vec3 tint = mix(vec3(.80,.91,.91),vec3(.95,1.09,1.09),sky);
        surface.rgb = mix(surface.rgb,surface.rgb*tint,teal);
        surface.rgb += gleam*mix(vec3(.19,.19,.21),vec3(.38,.51,.56),teal);
        surface.rgb += vec3(.036,.075,.070)*sky*teal;
        surface.rgb += (.05*sky+.08*horizon)*env*vec3(.79,.92,1.0);
        // Ground shadow beneath the curved white cover fades into the lower lip.
        float cheek = (1.0-smoothstep(-23.43,-21.4,carPosition.z))
            * smoothstep(.36,.72,carPosition.y) * (1.0-smoothstep(.59,1.96,carPosition.y));
        surface.rgb *= 1.0-.28*cheek*(1.0-teal);
        }
    }
    // Up-facing equipment uses the common CRT geometric snow. Avoid a double coat.
    if ((any(greaterThan(CarSnow,vec4(.001))) || CarSnowEnd > .001)
            && !(CarEye.w == 0.0 && n.y > .4)) {
        surface.rgb = snow(surface.rgb,carPosition,n,gleam);
    }
    vec4 color = surface * diffuse * ColorModulator;
    if (Coat.x > .5 && CarEye.w == 7.) {
        float soft = .954 + .046*n.y + .024*n.x - .018*n.z;
        color.rgb = surface.rgb * mix(diffuse.rgb,vec3(soft),.79) * ColorModulator.rgb;
    }
    color.rgb = mix(overlayColor.rgb,color.rgb,overlayColor.a);
    // Painted metal still responds to the night sky, without turning solid blue.
    float neutral = dot(lightMapColor.rgb,vec3(.213,.715,.072));
    color.rgb *= mix(lightMapColor.rgb,vec3(neutral),CarEye.w == 7.0 ? .63 : .22);
    color.a *= lightMapColor.a;
    fragColor = linear_fog(color,vertexDistance,FogStart,FogEnd,FogColor);
}
