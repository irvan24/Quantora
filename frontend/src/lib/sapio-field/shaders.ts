export const vertex = /* glsl */ `#version 300 es
precision highp float;
in vec2 position;
in vec2 uv;
out vec2 vTextureCoord;
void main() {
  vTextureCoord = uv;
  gl_Position = vec4(position, 0.0, 1.0);
}
`;

// Approved Unicorn B — Sapio Monochrome Field, adapted only for the OGL host.
export const fragment = /* glsl */ `#version 300 es
precision highp float;
precision highp int;
in vec2 vTextureCoord;
uniform vec2 uResolution;
uniform vec2 uMousePos;
uniform float uTrackMouse;
uniform float uTime;
uniform vec2 uPos;
uniform float uScale;
uniform float uDensity;
uniform float uTurbulence;
uniform float uFrequency;
uniform float uBrightness;
uniform vec3 uCoreColor;
uniform vec3 uAccentColor;
out vec4 fragColor;

float hash(vec2 p) { return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453123); }
float noise(vec2 p) {
 vec2 i=floor(p); vec2 f=p-i; f=f*f*(3.0-2.0*f);
 return mix(mix(hash(i),hash(i+vec2(1,0)),f.x),mix(hash(i+vec2(0,1)),hash(i+vec2(1,1)),f.x),f.y);
}
float fbm(vec2 p) {
 float a=noise(p)*.56;
 p=mat2(1.6,1.2,-1.2,1.6)*p+3.7;
 a+=noise(p)*.28;
 p=mat2(1.6,1.2,-1.2,1.6)*p+7.1;
 return a+noise(p)*.16;
}
uvec2 pcg2d(uvec2 v) {
 v=v*1664525u+1013904223u;
 v.x+=v.y*v.y*1664525u+1013904223u;
 v.y+=v.x*v.x*1664525u+1013904223u;
 v^=v>>16;
 v.x+=v.y*v.y*1664525u+1013904223u;
 v.y+=v.x*v.x*1664525u+1013904223u;
 return v;
}
float randFibo(vec2 p) {
 uvec2 v=pcg2d(floatBitsToUint(p));
 return float(v.x^v.y)/float(0xffffffffu);
}
float grains(vec2 p,float t,float density) {
 vec2 i=floor(p); vec2 f=p-i;
 vec2 j=vec2(randFibo(i),randFibo(i+71.3));
 vec2 c=.25+j*.5+vec2(sin(t+j.y*6.28),cos(t*.73+j.x*6.28))*.065;
 float d=length(f-c);
 float radius=.10+.13*randFibo(i+13.7);
 float point=1.0-smoothstep(radius*.15,radius,d);
 return point*smoothstep(1.0-density,1.0-density+.10,randFibo(i+39.1));
}

void main() {
 vec2 uv=vTextureCoord;
 float aspect=uResolution.x/uResolution.y;
 float t=uTime*.002;
 vec2 p=(uv-uPos)*vec2(aspect,1)/(0.65+uScale*.7);
 vec2 d=(uv-uMousePos)*vec2(aspect,1);
 p+=d*exp(-dot(d,d)*20.0)*uTrackMouse*.055;
 vec2 warp=vec2(fbm(p*2.0+vec2(t*.1,7.0)),fbm(p*2.4+vec2(4.0,-t*.13)))-.5;
 vec2 q=p+warp*uTurbulence*.45;
 float n=fbm(q*4.0+vec2(t*.035,1.0));
 float height=q.y*.9+q.x*q.x*.12+.14*sin(q.x*3.4)+n*.19;
 float phase=height*(32.0+uFrequency*28.0);
 float contour=pow(.5+.5*cos(phase),7.0);
 float softFold=pow(.5+.5*cos(phase-.8),2.0)*.27;
 float region=.82+.18*exp(-pow((q.y+q.x*.08)/.62,4.0));
 float erode=smoothstep(.27,.62,fbm(q*5.0+vec2(-t*.04,13.0)));
 float mask=region*(.48+erode*.52);
 float g1=grains((p+warp*.04)*420.0,t*.17,uDensity);
 float g2=grains((p+warp*.035)*230.0+19.0,t*.13,uDensity*.8);
 float textureGrain=noise((p+warp*.035)*700.0);
 float particulate=g1*1.15+g2*.42+pow(textureGrain,5.0)*.36;
 vec3 material=mix(uAccentColor,uCoreColor,contour);
 vec3 generated=vec3(.0025)+material*mask*(contour*.95+softFold)*(.025+particulate*4.1)*uBrightness*2.3;
 generated=1.0-exp(-generated);
 fragColor=vec4(generated,1.0);
}`;
