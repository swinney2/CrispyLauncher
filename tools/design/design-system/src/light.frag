#version 300 es
// One light for every screen. The band, waves, drift and beam are ribbon.frag's, but where the light sits,
// how tall it is and where it is brightest now come from the screen instead of being fixed.
precision highp float;
precision highp sampler2DArray;
uniform vec2 uRes;
uniform float uTime,uSway,uLap;   // clocks, and how far the row has been scrolled
uniform float uY,uH,uBR;          // band: center (0 top, 1 bottom), height, brightness
uniform float uSX,uSP;            // brightest spot: offset from the center in % of width, strength
uniform float uFill;              // how much of the band is lit from the left. 1.2 = all of it
uniform sampler2D uStrip;         // the colors of what is on screen, left to right, x from -50% to 150%
uniform int uN;
uniform vec4 uS[12];              // x, y, size, alpha. % of width
uniform vec4 uT[12];              // kind (0 mark, 1 card), layer, melt, focus
uniform sampler2DArray uArt,uMark;
out vec4 o;
uniform float uSO,uSI,uSW,uWA,uDR,uBM,uAU; // softness, light at the sides, width of the spot, wave, drift, beam, icon glow
uniform float uRI,uBD,uRE;                 // art: wavy edges, color spilling out, how far
const vec2 CARD=vec2(9.8,6.07);

float hash(vec2 p){vec3 q=fract(vec3(p.xyx)*.1031);q+=dot(q,q.yzx+33.33);return fract((q.x+q.y)*q.z);}
vec3 hue(float x){return texture(uStrip,vec2((x+50.)/200.,.5)).rgb;}
float wave(float n){return 6.2831853*n/15.;}
vec3 light(vec2 u){float n=uH/.14,d=(u.x-.5)*100.,s=d/18.6,q=uLap+s;
 float y=u.y-uY-uWA*n*(.075*sin(q*wave(3.)+uSway*.22)+.03*sin(q*wave(5.)-uSway*.31));
 float live=1.+uDR*(.28*sin(q*wave(4.)+uTime*.5)+.2*sin(q*wave(7.)-uTime*.37+y*7.));
 float h=uH*.5*(1.+uDR*.14*sin(q*wave(5.)+uTime*.43));
 float v=exp(-pow(abs(y)/h,mix(9.,1.7,uSO))*.9)+.08*uSO*exp(-abs(y)/(h+.05*n));
 float off=d-uSX;vec2 f=vec2(off/uSW,y*100./13./n);float spot=uSP*1.4*exp(-dot(f,f));
 float lit=mix(.1,1.,smoothstep(uFill+.04,uFill-.04,u.x));
 vec3 c=hue(u.x*100.)*uBR*1.5*max(.1,live)*mix(1.,uSI,smoothstep(.3,2.3,abs(off)/18.6*15./uSW))*(v+spot*(.4+.6*v))*lit;
 vec2 g=u-vec2(.5,-.35);float an=g.x/g.y,up=smoothstep(uY+.02,-.3,u.y);
 float ray=.55+.25*sin(an*23.+uTime*.11)+.2*sin(an*61.-uTime*.17);
 return c+hue(50.+an*(uY+.35)*90.)*uBM*uBR*.5*up*ray*(1.-smoothstep(.25,1.1,abs(an)))*smoothstep(-.35,uY,u.y);}
vec3 tone(vec3 c){float m=max(c.r,max(c.g,c.b))+1e-4;return mix(c*(1.-exp(-m))/m,1.-exp(-c),.35);}
float tap(float l,vec2 p,float b){if(abs(p.x)>.5||abs(p.y)>.5)return 0.;return textureLod(uMark,vec3(p+.5,l),b).r;}

void main(){
 vec2 u=gl_FragCoord.xy/uRes;u.y=1.-u.y;
 vec2 at=vec2(u.x*100.,u.y*100.*uRes.y/uRes.x);
 vec3 c=light(u);
 // first everything that spills light, then everything solid
 for(int i=0;i<uN;i++){vec4 s=uS[i],t=uT[i];if(s.w<.004)continue;vec2 p=(at-s.xy)/s.z;
  if(t.x<.5){p/=12.8;if(abs(p.x)<.5&&abs(p.y)<.5){
    float gw=0.;for(int k=0;k<12;k++){float an=float(k)*2.4,r=.012+.0075*float(k);gw+=tap(t.y,p+r*vec2(cos(an),sin(an)),3.)*(1.-float(k)/13.);}
    gw*=smoothstep(.5,.36,max(abs(p.x),abs(p.y)))/6.5;
    vec3 L=hue(s.x);L/=max(L.r,max(L.g,L.b))+1e-3;c+=L*gw*uAU*.88*s.w;}}
  else{vec2 e=abs(p)-CARD+1.5;float sd=length(max(e,0.))+min(max(e.x,e.y),0.)-1.5,a=max(sd,0.)/uRE;
   if(a<3.)c+=pow(textureLod(uArt,vec3(p/(CARD+9.)*.5+.5,t.y),5.6).rgb,vec3(2.2))*exp(-a*a)*uBD*s.w;}}
 vec3 z=vec3(.0022,.0025,.0035)+tone(c);
 for(int i=0;i<uN;i++){vec4 s=uS[i],t=uT[i];if(s.w<.004)continue;vec2 p=(at-s.xy)/s.z;
  if(t.x<.5){p/=12.8;if(abs(p.x)<.5&&abs(p.y)<.5){
    vec3 L=hue(s.x);L/=max(L.r,max(L.g,L.b))+1e-3;
    z=mix(z,tone((L*2.1+.38+c*.8)*(1.+.5*t.w)),tap(t.y,p,-.6)*s.w);}}
  else{float rip=uRI*(.55*sin(p.x*.62+p.y*.4+uTime*.6+t.y*2.1)+.4*sin(p.y*1.1-p.x*.35-uTime*.45+t.y*1.3)+.95);
   vec2 e=CARD-abs(p)-rip*min(1.,t.z*2.),r=1.5-e;float sd=length(max(r,0.))+min(max(r.x,r.y),0.)-1.5,px=100./uRes.x/s.z;
   vec2 g=smoothstep(vec2(0),vec2(px+t.z*5.5),e);float k=g.x*g.y*smoothstep(0.,px+t.z*1.5,-sd);
   if(k>0.)z=mix(z,pow(textureLod(uArt,vec3(p/CARD*.5+.5,t.y),0.).rgb,vec3(2.2)),k*s.w);}}
 z=pow(clamp(z,0.,1.),vec3(1./2.2));
 float t=floor(fract(uTime)*61.);
 z+=(hash(gl_FragCoord.xy+t)-hash(gl_FragCoord.yx+117.+t))/255.;
 o=vec4(z,1);
}
