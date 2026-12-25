precision highp float;uniform vec2 s;uniform float t,A;uniform vec4 B[10];uniform float n,edge,side,skin,face,heat;uniform vec4 dy;uniform vec3 col;
vec2 loc(vec2 p){return side<1.5?p:side<2.5?vec2(s.x-p.x,p.y):side<3.5?vec2(s.y-p.y,p.x):p.yx;}
float smin(float a,float b,float k){float w=k*.36;return min(a,b)-w*log(1.+exp(-abs(a-b)/w));}
vec2 ctr(){vec2 b=B[0].xy;return side<1.5?b:side<2.5?vec2(s.x-b.x,b.y):side<3.5?vec2(b.y,s.y-b.x):b.yx;}
float star(vec2 p,float r){float w=.6283185,g=abs(mod(atan(p.x,p.y)+w,2.*w)-w);vec2 q=length(p)*vec2(cos(g),sin(g)),o=vec2(r,0.),e=.52*r*vec2(cos(w),sin(w))-o;q-=o;return length(q-e*clamp(dot(q,e)/dot(e,e),0.,1.))*(q.x*e.y-q.y*e.x>0.?1.:-1.);}
float D(vec2 p){vec2 L=s,P=p;float K=skin>7.5?9.:26.;if(side<1.5){}else if(side<2.5)p.x=s.x-p.x;else{p=side<3.5?vec2(s.y-p.y,p.x):p.yx;L=s.yx;}float d=9e3;for(int i=0;i<10;i++){if(float(i)>=n)break;vec4 b=B[i];if(b.z<=.3)continue;vec2 q=p-b.xy;q.x/=b.w;d=smin(d,(length(q)-b.z)*min(b.w,1.),K);}if((skin>9.5&&skin<10.5||skin>10.5&&dy.x>5.5)&&B[0].z>.3){vec2 q=P-ctr();q.y=-q.y;q/=vec2(2.-B[0].w,B[0].w);d=min(d,star(q,B[0].z*1.35)-B[0].z*.24);}if(skin>10.5&&dy.x>2.5&&dy.x<3.5&&B[0].z>.3){vec2 q=(P-ctr())/B[0].z;q.x=abs(q.x);vec2 a=vec2(.52,-.52),v=vec2(.22,-.80);float h=clamp(dot(q-a,v)/dot(v,v),0.,1.);d=smin(d,(length(q-a-v*h)-mix(.36,.07,h))*B[0].z,6.);}if(skin>7.5)return d;
  float e=L.x+edge-p.x;return smin(d,e,58.);}
float hgt(vec2 p){float d=-D(p);float w=30.;float k=clamp(d/w,0.,1.);return w*.95*sqrt(max(0.,1.-(1.-k)*(1.-k)));}
vec3 env(vec3 r){float y=r.y;vec3 c=mix(vec3(.16,.17,.20),vec3(.66,.68,.73),smoothstep(-.8,.9,y));
  c+=vec3(.95,.97,1.)*smoothstep(.30,.58,y+.25*r.x)*smoothstep(1.05,.74,y);c+=vec3(1.)*exp(-pow((r.x+.60)/.13,2.))*smoothstep(-.6,.1,y)*.75;
  c+=vec3(.92,.82,.72)*exp(-pow((r.x-.72)/.18,2.))*.45;c+=vec3(.82,.77,.74)*smoothstep(-.35,-.85,y)*.6;c*=mix(.50,1.,smoothstep(0.,.18,abs(y+.08+.06*r.x)));return c;}
void main(){vec2 p=vec2(gl_FragCoord.x,A-gl_FragCoord.y)*(s.y/A);float d=D(p),px=s.y/A;
  float sh=exp(-max(D(p-vec2(-3.,9.)),0.)*.10)*.26;if(d>px*1.5&&sh<.004){gl_FragColor=vec4(0.);return;}
  vec2 e=vec2(1.,0.);float w=.9;vec2 g=vec2(hgt(p+e.xy)-hgt(p-e.xy),hgt(p+e.yx)-hgt(p-e.yx))*.5;g+=.05*vec2(sin(p.y*.07+t*1.7),cos(p.x*.08-t*1.4));
  vec3 N=normalize(vec3(-g.x,g.y,1.));vec3 r=reflect(vec3(0.,0.,-1.),N);vec3 c=env(r);c+=pow(1.-N.z,3.)*.25;c=mix(vec3(.84,.85,.88),c,.78);
  float m=smoothstep(px,-px,d);
  float al=1.,li=clamp(dot(N,normalize(vec3(-.45,.75,.7))),0.,1.),sp=pow(clamp(dot(N,normalize(vec3(-.32,.55,1.3))),0.,1.),46.);
  if(skin>.5&&skin<1.5){float q=dot(N.xy,vec2(.8,.6))*2.6+N.z*2.;vec3 ir=.5+.5*cos(6.283*(q*.35+vec3(0.,.33,.67)));c=mix(vec3(.80,.75,.75),vec3(1.,.975,.95),li)+(ir-.5)*.15*(1.2-N.z)+sp*.8+pow(1.-N.z,3.)*.12;}
  else if(skin>1.5&&skin<2.5){c=vec3(.025,.025,.035)+env(r)*vec3(.20,.21,.27)+sp*.9+pow(1.-N.z,2.5)*vec3(.22,.20,.34);}
  else if(skin>3.5&&skin<4.5){float q=(1.-N.z)*2.4+dot(N.xy,vec2(.5,.8))*.55+.12*sin(t*.7+p.x*.03);vec3 ir=.5+.5*cos(6.283*(q+vec3(0.,.33,.67)));float f=pow(1.-N.z,1.6);c=mix(vec3(1.),ir,.55)+sp*1.2;c=mix(c,ir*.95,smoothstep(.25,.9,f)*.6);al=clamp(.26+f*.8+sp*.9,0.,.95);}
  else if(skin>4.5&&skin<5.5){float f=1.-N.z;c=mix(vec3(1.,.70,.20),vec3(.74,.33,.04),f*.9)+vec3(.35,.24,.06)*pow(clamp(dot(N,normalize(vec3(.35,-.7,.7))),0.,1.),3.)+sp*1.1+pow(f,3.)*.15;al=.90;}
  else if(skin>7.5){vec2 u=(p-ctr())/max(B[0].z,1.);vec3 lo=skin<8.5?vec3(.72,.81,.95):skin<9.5?vec3(.78,.74,.93):vec3(.97,.70,.28),hi=skin<9.5?vec3(1.):vec3(1.,.93,.58);if(skin>10.5){lo=col*vec3(.70,.70,.78);hi=mix(col,vec3(1.),.50);}c=mix(lo,hi,.12+.88*li)+sp*.10;if(skin>8.5&&skin<9.5)al=.94;
    float z=px/max(B[0].z,1.)*1.3,x=abs(u.x);c=mix(c,vec3(1.,.60,.64),.55*smoothstep(1.,.2,length((vec2(x,u.y)-vec2(.55,.20))/vec2(.17,.11))));
    float bl=max(.12,smoothstep(0.,.05,abs(fract(t*.23)-.5))),ey=length((vec2(x,u.y)-vec2(.31,0.))/vec2(1.,1.45*bl))-.10,ha=abs(length(vec2(x-.31,u.y-.06))-.11)-.028;ha=max(ha,u.y-.04);
    float mo=abs(length(vec2(u.x,u.y-.17))-.075)-.022;mo=max(mo,.17-u.y);float ek=skin>10.5?dy.y:0.,mk=skin>10.5?dy.z:0.;if(ek>1.5)ey=max(ey,.55*(.31-x)-u.y-.05);
    if(mk>.5&&mk<1.5){mo=abs(length(vec2(abs(u.x)-.062,u.y-.17))-.06)-.02;mo=max(mo,.17-u.y);}else if(mk>1.5)mo=abs(length(vec2(u.x,u.y-.22))-.045)-.02;
    if(face>2.5){mo=length((vec2(u.x,u.y-.24))/vec2(.8,1.))-.075;ey=length(vec2(x-.31,u.y))-.125;}
    float sq=abs(abs(u.y)-(x-.22)*.62)-.024;sq=max(sq,abs(x-.31)-.09);float eye=face>1.5&&face<2.5?sq:face>.5&&face<1.5||ek>.5&&ek<1.5&&face<.5?ha:ey;float k=min(eye,mo);c=mix(c,vec3(.20,.17,.23),smoothstep(z,-z,k));
    if((face<.5&&!(ek>.5&&ek<1.5))||face>2.5)c=mix(c,vec3(1.),smoothstep(z,-z,length(vec2(x-.345+.07*step(u.x,0.),u.y+.05))-.032)*step(.6,bl));}
  else if(skin>6.5){float g=fract(sin(dot(floor(loc(p)*1.4),vec2(12.99,78.23)))*43758.55);c=mix(vec3(.70,.78,.90),vec3(1.),.2+.8*li)-.05*g;c+=step(.985,g)*pow(.5+.5*sin(t*3.+g*900.),6.)*.6;}
  else if(skin>2.5){bool dog=skin>5.;c=(dog?mix(vec3(.62,.63,.68),vec3(.97,.97,.99),.2+.8*li):mix(vec3(.79,.74,.71),vec3(1.,.985,.965),.25+.75*li))+sp*.05;vec2 l=loc(p);float R=B[0].z,k=length((l-B[0].xy-vec2(R*.12,0.))/vec2(.86,1.12))-R*.47;for(int i=1;i<5;i++)k=min(k,length((l-B[i].xy)/vec2(1.12,.9))-B[i].z*.56);
    float a=smoothstep(1.1,-1.1,k);c=mix(c,(dog?mix(vec3(.12,.11,.13),vec3(.36,.33,.36),li):mix(vec3(.80,.50,.52),vec3(1.,.73,.73),li))+sp*.35,a);}
  c=mix(c,c*vec3(1.05,.66,.64)+vec3(.12,0.,.015),heat*.75);m*=al;gl_FragColor=vec4(min(c,1.)*m,m+sh*(1.-m)*al);}