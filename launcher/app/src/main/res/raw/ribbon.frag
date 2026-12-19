#version 300 es
// CrispyLauncher light ribbon. Matt's chosen settings are baked in below.
// Draw one full-screen triangle with this. It draws everything behind the text:
// dark background, projector beam, ribbon, icon glow and icon lines. It dithers itself.
precision highp float;
uniform vec2 uRes;        // view size in pixels
uniform float uCount;     // number of tiles in the row, 1..16
uniform float uWrap;      // 1 when the row loops (count >= 5), else 0
uniform float uPos;       // centered tile index, fractional while sliding. Icons use this
uniform float uLight;     // same, but trailing slightly behind. The light uses this
uniform float uTime;      // seconds, wrapped at 628.3185307 (200 * pi)
uniform float uSway;      // sum of dt * RibbonMath.SWAY_PER_SECOND, wrapped at 628.3185307
uniform float uRowY;      // icon row center, 0 = top, 1 = bottom
uniform float uX[5];      // center offset of slots 0..4, in % of view width
uniform float uK[5];      // scale of slots 0..4
uniform vec3 uColor[16];  // tile colors, linear light: pow(srgb, 2.2)
uniform sampler2D uAtlas; // 4x4 cells, icon mask in red, mipmapped, trilinear
out vec4 o;

const float H=.11,SO=1.,BR=.47,CO=1.05,SP=.77,SI=.37,WA=.25,DR=0.,AU=.75,BM=.23,IC=.52;
const float SG=.53;       // color blending, as a gaussian width
const float SW=11.;       // width of the light on the selection, in % of view width
const float ICON=10.668;  // 24-grid icon box in % of view width
const vec3 Y=vec3(.2126,.7152,.0722);

float hash(vec2 p){vec3 q=fract(vec3(p.xyx)*.1031);q+=dot(q,q.yzx+33.33);return fract((q.x+q.y)*q.z);}
float slot(float d){float a=abs(d),s=0.;for(int i=0;i<4;i++)if(a>=uX[i])s=float(i)+(a-uX[i])/(uX[i+1]-uX[i]);return s*sign(d);}
int wrapIdx(float m){return int(uWrap>.5?mod(m+.5,uCount):clamp(m+.5,0.,uCount-.5));}
// a whole number of waves per lap, so the loop has no seam
float wave(float n){return 6.2831853*max(1.,floor(n*uCount/15.+.5))/uCount;}
vec3 hue(float q){float n=floor(q+.5),w=0.;vec3 c=vec3(0);
 for(int k=-1;k<=1;k++){float m=n+float(k),e=q-m,g=exp(-e*e/(2.*SG*SG));c+=uColor[wrapIdx(m)]*g;w+=g;}
 c/=w;c*=mix(1.,.2/max(dot(c,Y),.03),.4);c=max(vec3(0),mix(vec3(dot(c,Y)),c,CO*1.15));
 // short rows don't loop, so the light fades out past the ends
 return uWrap>.5?c:c*smoothstep(1.5,.4,max(-q,q-(uCount-1.)));}
vec3 light(vec2 u){float n=H/.14,PL=uRowY,d=(u.x-.5)*100.,s=d/18.6,q=uLight+s;
 float y=u.y-PL-WA*n*(.075*sin(q*wave(3.)+uSway*.22)+.03*sin(q*wave(5.)-uSway*.31));
 float live=1.+DR*(.28*sin(q*wave(4.)+uTime*.5)+.2*sin(q*wave(7.)-uTime*.37+y*7.));
 float h=H*.5*(1.+DR*.14*sin(q*wave(5.)+uTime*.43)),p=mix(9.,1.7,SO);
 float v=exp(-pow(abs(y)/h,p)*.9)+.08*SO*exp(-abs(y)/(h+.05*n));
 vec2 f=vec2(d/SW,y*100./13./n);float spot=SP*1.4*exp(-dot(f,f));
 vec3 c=hue(uLight+slot(d))*BR*1.5*max(.1,live)*mix(1.,SI,smoothstep(.3,2.3,abs(s)*15./SW))*(v+spot*(.4+.6*v));
 vec2 g=u-vec2(.5,-.35);float an=g.x/g.y,up=smoothstep(PL+.02,-.3,u.y);
 float ray=.55+.25*sin(an*23.+uTime*.11)+.2*sin(an*61.-uTime*.17);
 return c+hue(uLight+slot(an*(PL+.35)*90.))*BM*BR*.5*up*ray*(1.-smoothstep(.25,1.1,abs(an)))*smoothstep(-.35,PL,u.y);}
vec3 tone(vec3 c){float m=max(c.r,max(c.g,c.b))+1e-4;return mix(c*(1.-exp(-m))/m,1.-exp(-c),.35);}
float tap(vec2 cell,vec2 p,float l){if(abs(p.x)>.5||abs(p.y)>.5)return 0.;return textureLod(uAtlas,(cell+p+.5)/4.,l).r;}

void main(){
 vec2 u=gl_FragCoord.xy/uRes;u.y=1.-u.y;
 float d=(u.x-.5)*100.,yy=(u.y-uRowY)*100.*uRes.y/uRes.x;
 vec3 c=light(u);
 vec3 ink=vec3(0);float coverage=0.;
 float n=floor(uPos+slot(d)+.5),s=n-uPos,a=abs(s);
 if(a<3.&&(uWrap>.5||(n>=0.&&n<uCount))){
  int i=min(3,int(a));float f=min(1.,a-float(i)),k=mix(uK[i],uK[i+1],f),cx=sign(s)*mix(uX[i],uX[i+1],f);
  vec2 p=vec2(d-cx,yy+.816*k)/(ICON*1.2*k);int j=wrapIdx(n);vec2 cell=vec2(j%4,j/4);
  if(abs(p.x)<.5&&abs(p.y)<.5){
   float fade=mix(1.,IC,min(1.,a*.5))*min(1.,3.-a);
   // soft glow around the lines
   float gw=0.;for(int t=0;t<12;t++){float an=float(t)*2.4,r=.012+.0075*float(t);gw+=tap(cell,p+r*vec2(cos(an),sin(an)),3.5)*(1.-float(t)/13.);}
   gw*=smoothstep(.5,.36,max(abs(p.x),abs(p.y)))/6.5;
   vec3 L=hue(uLight+slot(d));L/=max(L.r,max(L.g,L.b))+1e-3;
   c+=L*gw*AU*.88*fade;
   // the lines themselves, lit by the light behind them
   ink=tone((L*2.1+.38+c*.8)*(1.+.5*max(0.,1.-a)));
   coverage=tap(cell,p,-.6)*fade;
  }}
 vec3 z=vec3(.0022,.0025,.0035)+tone(c);z=pow(clamp(mix(z,ink,coverage),0.,1.),vec3(1./2.2));
 float t=floor(fract(uTime)*61.);
 z+=(hash(gl_FragCoord.xy+t)-hash(gl_FragCoord.yx+117.+t))/255.;
 o=vec4(z,1);
}
