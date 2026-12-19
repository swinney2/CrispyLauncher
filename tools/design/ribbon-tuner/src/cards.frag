#version 300 es
// CrispyLauncher game card ribbon. Same light as ribbon.frag, but every card brings three colors
// of its own art, and the cards melt into the light instead of ending in a border.
// Draw one full-screen triangle with this. It dithers itself.
precision highp float;
precision highp sampler2DArray;
uniform vec2 uRes;        // view size in pixels
uniform float uCount;     // number of cards in the row
uniform float uWrap;      // 1 when the row loops (count >= 5), else 0
uniform float uPos;       // centered card index, fractional while sliding. Cards use this
uniform float uLight;     // same, but trailing slightly behind. The light uses this
uniform float uTime;      // seconds, wrapped at 628.3185307 (200 * pi)
uniform float uSway;      // sum of dt * DR, wrapped at 628.3185307
uniform float uRowY;      // card row center, 0 = top, 1 = bottom
uniform float uX[5];      // center offset of slots 0..4, in % of view width
uniform float uK[5];      // scale of slots 0..4
uniform vec3 uCard;       // half width, half height, corner radius of the center card, % of view width
uniform sampler2D uPalette;   // 3 texels per card, its colors from left to right, linear light
uniform sampler2DArray uArt;  // one layer per card, sRGB values, mipmapped, trilinear
uniform sampler2DArray uSoft; // the same art, small and strongly blurred, linear light
out vec4 o;

const float H=.15,SO=1.,BR=.45,CO=.78,SP=.35,SI=.65,WA=.4,DR=.45,BM=.15,IC=.75;
const float OF=0.,LV=.4;  // ribbon above or below the cards, and how far dark and bright art is evened out
const float SZ=1.,ME=.45,MS=.45,RI=.45,RF=.5,RS=.5,VI=0.,OL=0.;  // size, melt of the focused and side cards, ripple: depth, waves, speed, vignette, outline
const float BD=.45,RE=.45,LO=0.,SH=0.,AB=1.,SB=1.,SS=1.,BK=.5,LF=0.;  // bleed, its reach, light on the art, shadow, art: focused, side, side color, background, lift
const float SG=.236;      // color blending, as a gaussian width in cards
const vec3 Y=vec3(.2126,.7152,.0722);

float hash(vec2 p){vec3 q=fract(vec3(p.xyx)*.1031);q+=dot(q,q.yzx+33.33);return fract((q.x+q.y)*q.z);}
float slot(float d){float a=abs(d),s=0.;for(int i=0;i<4;i++)if(a>=uX[i])s=float(i)+(a-uX[i])/(uX[i+1]-uX[i]);return s*sign(d);}
int wrapIdx(float m,float n){return int(uWrap>.5?mod(m+.5,n):clamp(m+.5,0.,n-.5));}
// a whole number of waves per lap, so the loop has no seam
float wave(float n){return 6.2831853*max(1.,floor(n*uCount/15.+.5))/uCount;}
// the three colors of a card sit a third of a card apart, so the light follows the art from left to right
vec3 hue(float q){float t=q*3.+1.,n=floor(t+.5),w=0.;vec3 c=vec3(0);
 for(int k=-5;k<=5;k++){float m=n+float(k),e=(t-m)/3.,g=exp(-e*e/(2.*SG*SG));c+=texelFetch(uPalette,ivec2(wrapIdx(m,uCount*3.),0),0).rgb*g;w+=g;}
 c/=w;c*=mix(1.,.2/max(dot(c,Y),.03),LV);c=max(vec3(0),mix(vec3(dot(c,Y)),c,CO*1.15));
 return uWrap>.5?c:c*smoothstep(1.5,.4,max(-q,q-(uCount-1.)));}
vec3 light(vec2 u){float PL=uRowY+OF,d=(u.x-.5)*100.,s=slot(d),q=uLight+s;
 float y=u.y-PL-WA*(.075*sin(q*wave(3.)+uSway*.22)+.03*sin(q*wave(5.)-uSway*.31));
 float live=1.+DR*(.28*sin(q*wave(4.)+uTime*.5)+.2*sin(q*wave(7.)-uTime*.37+y*7.));
 float h=H*.5*(1.+DR*.14*sin(q*wave(5.)+uTime*.43)),p=mix(9.,1.7,SO);
 float v=exp(-pow(abs(y)/h,p)*.9)+.08*SO*exp(-abs(y)/(h+.05));
 vec2 f=vec2(d/15.,y*100./13.);float spot=SP*1.4*exp(-dot(f,f));
 vec3 c=hue(q)*BR*1.5*max(.1,live)*mix(1.,SI,smoothstep(.3,2.3,abs(s)))*(v+spot*(.4+.6*v));
 vec2 g=u-vec2(.5,-.35);float an=g.x/g.y,up=smoothstep(PL+.02,-.3,u.y);
 float ray=.55+.25*sin(an*23.+uTime*.11)+.2*sin(an*61.-uTime*.17);
 return c+hue(uLight+slot(an*(PL+.35)*100.)*.9)*BM*BR*.5*up*ray*(1.-smoothstep(.25,1.1,abs(an)))*smoothstep(-.35,PL,u.y);}
vec3 tone(vec3 c){float m=max(c.r,max(c.g,c.b))+1e-4;return mix(c*(1.-exp(-m))/m,1.-exp(-c),.35);}
vec3 soft(float m,vec2 uv){return texture(uSoft,vec3(uv,float(wrapIdx(m,uCount)))).rgb;}

// one card at this pixel: its colors spilling out in rgb, and how solid its art is in a.
// extra is its shadow and its outline
vec4 card(float m,float d,float yy,out vec3 art,out vec2 extra){
 float s=m-uPos,a=abs(s),near=max(0.,1.-a);art=vec3(0);extra=vec2(0);
 if(a>=3.||(uWrap<.5&&(m<0.||m>=uCount)))return vec4(0);
 int i=min(3,int(a));float f=a-float(i),k=mix(uK[i],uK[i+1],f)*SZ,cx=sign(s)*mix(uX[i],uX[i+1],f);
 float fade=mix(1.,IC,min(1.,a*.5))*min(1.,3.-a);
 vec2 p=vec2(d-cx,yy+LF*8.*near)/k;
 // fill the card without stretching, whatever its shape
 vec2 size=vec2(textureSize(uArt,0).xy),fit=vec2(size.y/size.x*uCard.x/uCard.y,1.);fit/=max(1.,fit.x);fit.y=min(1.,uCard.y/uCard.x*size.x/size.y);
 vec2 uv=p/uCard.xy*.5*fit+.5;
 // the waves travel along the edges. They only cut inward, so the art is never stretched
 float id=mod(m,uCount),fr=RF*2.,melt=mix(MS,ME,near);
 // speeds in whole hundredths, so nothing jumps when uTime wraps
 float v1=floor(RS*120.+.5)*.01,v2=floor(RS*90.+.5)*.01;
 float rip=RI*(.55*sin((p.x*.62+p.y*.4)*fr+uTime*v1+id*2.1)+.4*sin((p.y*1.1-p.x*.35)*fr-uTime*v2+id*1.3)+.95);
 vec2 e=uCard.xy-abs(p)-rip,r=uCard.z-e;
 float sd=length(max(r,0.))+min(max(r.x,r.y),0.)-uCard.z,px=100./uRes.x/k;
 vec2 edge=smoothstep(vec2(0),vec2(px+melt*5.5),e);
 float solid=edge.x*edge.y*smoothstep(0.,px+melt*1.5,-sd);
 float away=max(sd,0.)/(1.2+RE*4.5);
 vec3 spill=soft(m,clamp(uv,.15,.85))*exp(-away*away)*BD*1.1*fade;
 float lod=log2(size.x*fit.x*px/(2.*uCard.x));
 art=pow(textureLod(uArt,vec3(clamp(uv,0.,1.),float(wrapIdx(m,uCount))),lod).rgb,vec3(2.2));
 art=mix(vec3(dot(art,Y)),art,mix(SS,1.,near))*mix(SB,AB,near);
 vec2 oval=p/uCard.xy*vec2(.8,.9);art*=1.-VI*smoothstep(.15,1.1,dot(oval,oval));
 extra=vec2(SH*exp(-max(sd,0.)*max(sd,0.)/9.)*fade,OL*near*smoothstep(.1+px,.1,abs(sd)));
 return vec4(spill,solid*fade);}

void main(){
 vec2 u=gl_FragCoord.xy/uRes;u.y=1.-u.y;
 float d=(u.x-.5)*100.,yy=(u.y-uRowY)*100.*uRes.y/uRes.x;
 vec3 c=light(u);
 // a faint, blurred copy of the art far behind
 float b=floor(uPos);
 c+=mix(soft(b,u),soft(b+1.,u),uPos-b)*BK*.12*smoothstep(1.15,.35,u.y);
 // nearest card last, so it lies on top
 float n=floor(uPos+slot(d)+.5),s=n-uPos,g=s<0.?-1.:1.;
 vec3 m=abs(s)<=.5?vec3(n-1.,n+1.,n):vec3(n+g,n,n-g),a0,a1,a2;
 vec2 x0,x1,x2;
 vec4 k0=card(m.x,d,yy,a0,x0),k1=card(m.y,d,yy,a1,x1),k2=card(m.z,d,yy,a2,x2);
 c*=(1.-x0.x)*(1.-x1.x)*(1.-x2.x);
 c+=k0.rgb+k1.rgb+k2.rgb;
 vec3 lit=tone(c),z=vec3(.0022,.0025,.0035)+lit;lit*=LO;
 z=mix(z,a0+lit,k0.a);z=mix(z,a1+lit,k1.a);z=mix(z,a2+lit,k2.a);z=mix(z,vec3(1),max(x0.y,max(x1.y,x2.y)));
 z=pow(clamp(z,0.,1.),vec3(1./2.2));
 float t=floor(fract(uTime)*61.);
 z+=(hash(gl_FragCoord.xy+t)-hash(gl_FragCoord.yx+117.+t))/255.;
 o=vec4(z,1);
}
