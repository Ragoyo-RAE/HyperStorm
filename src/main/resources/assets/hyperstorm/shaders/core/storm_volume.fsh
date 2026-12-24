#version 150
in vec3 worldPosition;
in vec4 vertexColor;
uniform float uTime;
uniform int uShape;
uniform float uDensity;
uniform float uDetail;
uniform float uWind;
uniform vec4 uColor;
uniform vec3 uCamera;
uniform vec3 uCenter;
uniform vec3 uHalfSize;
out vec4 fragColor;

float hash31(vec3 p){p=fract(p*.1031);p+=dot(p,p.yzx+33.33);return fract((p.x+p.y)*p.z);}
float hsNoise3(vec3 p){
 vec3 i=floor(p),f=fract(p);f=f*f*(3.0-2.0*f);
 float a=hash31(i),b=hash31(i+vec3(1,0,0)),c=hash31(i+vec3(0,1,0)),d=hash31(i+vec3(1,1,0));
 float e=hash31(i+vec3(0,0,1)),f1=hash31(i+vec3(1,0,1)),g=hash31(i+vec3(0,1,1)),h=hash31(i+vec3(1,1,1));
 return mix(mix(mix(a,b,f.x),mix(c,d,f.x),f.y),mix(mix(e,f1,f.x),mix(g,h,f.x),f.y),f.z);
}
float fbm(vec3 p){
 float sum=0.0,amp=.52,total=0.0;
 mat3 rot=mat3(0,.8,.6,-.8,.36,-.48,-.6,-.48,.64);
 for(int i=0;i<6;i++){sum+=hsNoise3(p)*amp;total+=amp;p=rot*p*2.02+vec3(13.1,7.7,3.4);amp*=.48;}
 return sum/total;
}

// A continuous turbulent density field: no cloud meshes, spheres or ellipsoid lobes.
float cloudDensity(vec3 p){
 vec3 q=p+vec3(uTime*.00075*uWind,0,-uTime*.00048*uWind);
 vec3 warp=vec3(fbm(q*2.9+vec3(0,uTime*.0005,0)),fbm(q*2.9+vec3(7.1,2.3,4.7)),fbm(q*2.9+vec3(3.4,8.2,1.6)))-.5;
 vec3 v=q+warp*.42*uDetail;
 float macro=fbm(v*3.5),billow=fbm(v*7.8+vec3(0,uTime*.0007,0));
 float medium=fbm(v*16.0-vec3(uTime*.001,0,0)),fine=hsNoise3(v*34.0),wisps=hsNoise3(v*61.0+warp*2.0);
 float width=1.0-smoothstep(.78,1.18,abs(q.x+.10*sin(q.z*2.8)));
 float depth=1.0-smoothstep(.70,1.12,abs(q.z));
 float base=smoothstep(-.94,-.60,q.y),top=1.0-smoothstep(.82,1.02,q.y);
 float envelope=width*depth*base*top;
 float updraft=exp(-dot(q.xz-vec2(-.16,.02),q.xz-vec2(-.16,.02))*2.0)*smoothstep(-.55,.18,q.y);
 float overshoot=exp(-pow((q.y-.72)*3.5,2.0))*exp(-dot(q.xz,q.xz)*2.5);
 float shelf=exp(-pow((q.y+.50)*3.2,2.0))*(1.0-smoothstep(.62,1.0,abs(q.x)));
 float convective=updraft*.075+overshoot*.055+shelf*.065;
 float field=macro*.43+billow*.34+medium*.15+fine*.055+wisps*.025;
 float body=smoothstep(.505-convective,.665-convective,field);
 float edge=smoothstep(.18,.72,fine*.62+wisps*.38);
 return clamp(body*envelope*(.76+edge*.24),0,1);
}
float tornadoProfile(float h){return mix(.085,.39,pow(clamp(h,0,1),.78))+.035*exp(-pow((h-.30)*8,2))+.075*exp(-pow((h-.86)*5,2));}
float tornadoDensity(vec3 p){
 float h=clamp((p.y+1)*.5,0,1),angle=atan(p.z,p.x),radius=length(p.xz);
 float spin=angle*2.7-h*22+uTime*.0042*uWind;
 vec3 sc=vec3(cos(spin)*2.7,h*9,sin(spin)*2.7);
 float turb=fbm(sc+vec3(uTime*.0007,0,0)),fine=hsNoise3(sc*3.4-vec3(0,uTime*.0015,0));
 float outerR=tornadoProfile(h)*(1+.09*sin(angle*8+h*31-uTime*.004))+(turb-.5)*.11+(fine-.5)*.03;
 float innerR=max(.012,outerR*(.18+.08*turb));
 float sheath=(1-smoothstep(outerR-.065,outerR+.045,radius))*smoothstep(innerR-.025,innerR+.045,radius);
 float streamer=.76+.24*sin(spin*2+turb*8);
 float filament=smoothstep(.18,.82,fbm(vec3(cos(angle*3)*3,h*13,sin(angle*3)*3)+uTime*.0006));
 float fade=smoothstep(.012,.16,h)*(1-smoothstep(.92,1,h));
 float dust=(1-smoothstep(0,.38,h))*(1-smoothstep(0,.82,radius))*smoothstep(.28,.68,fbm(vec3(p.x*7,h*10,p.z*7)))*.44;
 return clamp((sheath*streamer*(.70+filament*.30)+dust)*fade*uDetail,0,1);
}
float rainWallDensity(vec3 p){
 float shear=p.x+.18*sin(p.y*4.5+uTime*.0015*uWind);
 float curtain=exp(-pow(shear*2.4,2));
 float bands=.55+.45*fbm(vec3(p.x*7,p.y*3,p.z*4+uTime*.002));
 float streaks=hsNoise3(vec3(p.x*26,p.y*5,p.z*15+uTime*.004));
 float vertical=smoothstep(-1,-.78,p.y)*(1-smoothstep(.76,1,p.y));
 return clamp(curtain*bands*smoothstep(.20,.68,streaks)*vertical*.82,0,1);
}
float debrisDensity(vec3 p){
 float radius=length(p.xz),angle=atan(p.z,p.x)-uTime*.0048*uWind;
 float ring=.50+.075*sin(angle*5+uTime*.001);
 float orbit=exp(-pow((radius-ring)*3,2));
 float dust=fbm(vec3(p.x*5,p.y*3,p.z*5)+vec3(uTime*.0009,0,-uTime*.001));
 float ground=exp(-pow((p.y+.12)*2,2));
 float gaps=smoothstep(.26,.72,dust),spray=hsNoise3(p*18+vec3(0,uTime*.001,0));
 return clamp(orbit*ground*(gaps*.68+smoothstep(.64,.88,spray)*.32),0,1);
}
float fieldDensity(vec3 p){if(uShape==1)return tornadoDensity(p);if(uShape==2)return rainWallDensity(p);if(uShape==3)return debrisDensity(p);return cloudDensity(p);}
vec3 normalAt(vec3 p){
 const float e=.012;
 return normalize(-vec3(fieldDensity(p+vec3(e,0,0))-fieldDensity(p-vec3(e,0,0)),fieldDensity(p+vec3(0,e,0))-fieldDensity(p-vec3(0,e,0)),fieldDensity(p+vec3(0,0,e))-fieldDensity(p-vec3(0,0,e)))+vec3(.00001));
}
float lightTransmittance(vec3 p,vec3 l){
 float optical=0;
 for(int i=1;i<=5;i++) optical+=fieldDensity(p+l*(float(i)*.065));
 return exp(-optical*(uShape==0?.34:.20));
}
bool boxHit(vec3 o,vec3 d,out float nearT,out float farT){
 vec3 sd=vec3(d.x<0.0?-max(abs(d.x),.00001):max(abs(d.x),.00001),
              d.y<0.0?-max(abs(d.y),.00001):max(abs(d.y),.00001),
              d.z<0.0?-max(abs(d.z),.00001):max(abs(d.z),.00001));
 vec3 a=(-vec3(1)-o)/sd,b=(vec3(1)-o)/sd;
 vec3 lo=min(a,b),hi=max(a,b);
 nearT=max(max(max(lo.x,lo.y),lo.z),0);farT=min(min(hi.x,hi.y),hi.z);
 return farT>nearT;
}
void main(){
 // Perspective rays intersect a world-aligned 3D volume, not a camera-facing billboard.
 vec3 origin=(uCamera-uCenter)/uHalfSize;
 vec3 surface=(worldPosition-uCenter)/uHalfSize;
 vec3 direction=normalize(surface-origin);
 float nearT,farT;if(!boxHit(origin,direction,nearT,farT))discard;
 float stepLength=(farT-nearT)/80.0,trans=1.0;vec3 light=vec3(0);
 vec3 sun=normalize(vec3(-.42,.72,-.54));
 for(int i=0;i<80;i++){
  vec3 p=origin+direction*(nearT+(float(i)+.5)*stepLength);
  float density=fieldDensity(p)*uDensity;
  if(density>.008){
   vec3 n=normalAt(p);float diffuse=max(dot(n,sun),0);
   float rim=pow(1-abs(dot(n,-direction)),2);
   float shadow=lightTransmittance(p,sun);
   float height=clamp(p.y*.38+.64,.16,1);
   float phase=.72+.28*pow(max(dot(direction,-sun),0),2);
   float ambient=uShape==0?.24:(uShape==2?.34:.12);
   float shade=(ambient+diffuse*.32+rim*(uShape==0?.32:.08))*height*(.58+shadow*.42)*phase;
   float extinction=uShape==1?3.7:(uShape==2?1.25:(uShape==3?2.5:2.15));
   float opacity=1-exp(-density*stepLength*extinction);
   light+=trans*opacity*uColor.rgb*shade;trans*=1-opacity;
  }
  if(trans<.012)break;
 }
 float alpha=1-trans;fragColor=vec4(light*vertexColor.rgb,alpha*uColor.a*vertexColor.a);
}