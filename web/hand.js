/*! reach-out · Made by Freya, Frey & Aurel · MIT */
(() => {
  'use strict';
  if (window !== top || window.Hand) return;
  /* 动作 */
  const MOVES = ['来', '拱', '蹭', '缩', '走', '甩', '说'];
  const cfg = { api: '', token: '', name: 'TA', blocked: () => false };
  let current = null,
    lastN = 0,
    priorSide = 0,
    on_ = true,
    reader = null;
  const stop = () => current?.dispose();
  const visible = (el) => !!el && el.getClientRects().length && getComputedStyle(el).visibility !== 'hidden';

  /* 这些时候不出来：页面在后台、全屏、正在打字、开着弹窗、页面里有 [data-no-hand]，或者你自己的 blocked() 说不行 */
  function blocked() {
    if (document.hidden || document.fullscreenElement) return true;
    const f = document.activeElement;
    if (
      f &&
      (f.isContentEditable ||
        f.matches('textarea,input:not([type=button],[type=checkbox],[type=range],[type=radio],[type=color])'))
    )
      return true;
    if ([...document.querySelectorAll('dialog[open],[data-no-hand]')].some(visible)) return true;
    return !!cfg.blocked();
  }
  function layer() {
    if (current) return current;
    const host = document.createElement('div');
    host.style.cssText =
      'all:initial;position:fixed;inset:0;z-index:2147483000;pointer-events:none;contain:strict;isolation:isolate';
    document.body.append(host);
    try {
      current = create(host);
    } catch (e) {
      host.remove();
      console.warn('reach-out: 这台设备画不了', e);
    }
    return current;
  }
  /* 一条动作：{n, do, say, at, as, then, body, diy}，字段见 README */
  let blockUntil=0;
  function receive(c) {
    if(Date.now()<blockUntil)return;
    if (!c || !Number.isSafeInteger(c.n) || c.n <= lastN || !MOVES.includes(c.do)) return;
    lastN = c.n;
    if (!on_ || blocked()) {
      stop();
      return;
    }
    if (!current && ['说', '走', '缩', '甩'].includes(c.do)) return;
    layer()?.command(c);
  }
  const call = (path, body) =>
    fetch(cfg.api + path, {
      method: body ? 'POST' : 'GET',
      cache: 'no-store',
      body: body && JSON.stringify(body),
      headers: { Authorization: 'Bearer ' + cfg.token, 'Content-Type': 'application/json' },
    }).then((r) => {
      if (!r.ok) throw Error('HTTP ' + r.status);
      return r.json();
    });

  /* 用 fetch 读事件流，不用 EventSource：钥匙放请求头里，不会进网址和日志 */
  async function listen() {
    reader?.abort();
    const mine = (reader = new AbortController());
    while (!mine.signal.aborted) {
      try {
        const r = await fetch(cfg.api + '/stream', {
          headers: { Authorization: 'Bearer ' + cfg.token },
          signal: mine.signal,
          cache: 'no-store',
        });
        if (r.status === 401) return console.warn('reach-out: 钥匙不对');
        if (!r.ok) throw Error('HTTP ' + r.status);
        const rd = r.body.pipeThrough(new TextDecoderStream()).getReader();
        let buf = '';
        for (;;) {
          const { value, done } = await rd.read();
          if (done) break;
          buf += value;
          let i;
          while ((i = buf.indexOf('\n\n')) >= 0) {
            const part = buf.slice(0, i);
            buf = buf.slice(i + 2);
            const ev = /^event: (.+)$/m.exec(part)?.[1],
              data = /^data: (.+)$/m.exec(part)?.[1];
            if (!ev || !data) continue;
            const m = JSON.parse(data);
            if (ev === 'hand') receive(m);
            if (ev === 'reply') current?.reply(m);
            if (ev === 'enabled') {
              on_ = !!m.on;
              if (!on_) stop();
            }
          }
        }
      } catch (e) {
        if (mine.signal.aborted) return;
      }
      await new Promise((k) => setTimeout(k, 2000));
    }
  }
  window.Hand = {
    /* 接上后端：Hand.start({api:'/hand', token:'…', name:'他的名字'}) */
    start(o = {}) {
      Object.assign(cfg, o);
      if (cfg.api) listen();
      return Hand;
    },
    /* 不接后端也能动：Hand.move({do:'来', say:'来捏', as:'云'}) */
    move(c) {
      receive({ ...c, n: Math.max(Date.now(), lastN + 1) });
    },
    /* 她主动喊他伸手 */
    ask() {
      return call('/touch', { end: 'open' });
    },
    /* 总开关 */
    enable(v) {
      on_ = !!v;
      if (!on_) stop();
      return cfg.api ? call('/enabled', { on: on_ }) : Promise.resolve();
    },
    get enabled() {
      return on_;
    },
    pose(d) {
      layer()?.pose(d);
    },
    call,
    stop,
  };
  function create(host) {
    const shadow = host.attachShadow({ mode: 'open' });
    shadow.innerHTML =
      '<style>canvas,#m,#hit{position:absolute;top:0;left:0;pointer-events:none}canvas{width:100%;height:100%}#m{opacity:0;box-sizing:border-box;max-width:min(180px,60vw);overflow-wrap:anywhere;background:#fffE;color:#34313b;padding:7px 12px;font:15px/1.45 serif;border-radius:16px;transition:opacity .2s}#hit{touch-action:none;user-select:none;-webkit-user-select:none;-webkit-touch-callout:none;clip-path:circle(50%);border-radius:50%}</style><canvas></canvas><div id="m"></div><div id="hit"></div>';
    const cv = shadow.querySelector('canvas'),
      M = shadow.querySelector('#m'),
      hit = shadow.querySelector('#hit');
    const gl = cv.getContext('webgl', { alpha: true, premultipliedAlpha: true, antialias: false, depth: false, stencil: false });
    if (!gl) throw Error('WebGL');
    const controller = new AbortController(),
      signal = controller.signal;
    const on = (el,type,fn,capture=false)=>el.addEventListener(type,fn,{signal,capture});
    let w,
      h,
      q,
      raf,
      closed = false,
      owner = null,
      mt,
      wt,
      guardAt = 0,
      endAt = 0;
    const shader =
      'precision highp float;uniform vec2 s;uniform float t,A;uniform vec4 B[10];uniform float n,edge,side,skin,face,heat;uniform vec4 dy;uniform vec3 col;\nvec2 loc(vec2 p){return side<1.5?p:side<2.5?vec2(s.x-p.x,p.y):side<3.5?vec2(s.y-p.y,p.x):p.yx;}\nfloat smin(float a,float b,float k){float w=k*.36;return min(a,b)-w*log(1.+exp(-abs(a-b)/w));}\nvec2 ctr(){vec2 b=B[0].xy;return side<1.5?b:side<2.5?vec2(s.x-b.x,b.y):side<3.5?vec2(b.y,s.y-b.x):b.yx;}\nfloat star(vec2 p,float r){float w=.6283185,g=abs(mod(atan(p.x,p.y)+w,2.*w)-w);vec2 q=length(p)*vec2(cos(g),sin(g)),o=vec2(r,0.),e=.52*r*vec2(cos(w),sin(w))-o;q-=o;return length(q-e*clamp(dot(q,e)/dot(e,e),0.,1.))*(q.x*e.y-q.y*e.x>0.?1.:-1.);}\nfloat D(vec2 p){vec2 L=s,P=p;float K=skin>7.5?9.:26.;if(side<1.5){}else if(side<2.5)p.x=s.x-p.x;else{p=side<3.5?vec2(s.y-p.y,p.x):p.yx;L=s.yx;}float d=9e3;for(int i=0;i<10;i++){if(float(i)>=n)break;vec4 b=B[i];if(b.z<=.3)continue;vec2 q=p-b.xy;q.x/=b.w;d=smin(d,(length(q)-b.z)*min(b.w,1.),K);}if((skin>9.5&&skin<10.5||skin>10.5&&dy.x>5.5)&&B[0].z>.3){vec2 q=P-ctr();q.y=-q.y;q/=vec2(2.-B[0].w,B[0].w);d=min(d,star(q,B[0].z*1.35)-B[0].z*.24);}if(skin>10.5&&dy.x>2.5&&dy.x<3.5&&B[0].z>.3){vec2 q=(P-ctr())/B[0].z;q.x=abs(q.x);vec2 a=vec2(.52,-.52),v=vec2(.22,-.80);float h=clamp(dot(q-a,v)/dot(v,v),0.,1.);d=smin(d,(length(q-a-v*h)-mix(.36,.07,h))*B[0].z,6.);}if(skin>7.5)return d;\n  float e=L.x+edge-p.x;return smin(d,e,58.);}\nfloat hgt(vec2 p){float d=-D(p);float w=30.;float k=clamp(d/w,0.,1.);return w*.95*sqrt(max(0.,1.-(1.-k)*(1.-k)));}\nvec3 env(vec3 r){float y=r.y;vec3 c=mix(vec3(.16,.17,.20),vec3(.66,.68,.73),smoothstep(-.8,.9,y));\n  c+=vec3(.95,.97,1.)*smoothstep(.30,.58,y+.25*r.x)*smoothstep(1.05,.74,y);c+=vec3(1.)*exp(-pow((r.x+.60)/.13,2.))*smoothstep(-.6,.1,y)*.75;\n  c+=vec3(.92,.82,.72)*exp(-pow((r.x-.72)/.18,2.))*.45;c+=vec3(.82,.77,.74)*smoothstep(-.35,-.85,y)*.6;c*=mix(.50,1.,smoothstep(0.,.18,abs(y+.08+.06*r.x)));return c;}\nvoid main(){vec2 p=vec2(gl_FragCoord.x,A-gl_FragCoord.y)*(s.y/A);float d=D(p),px=s.y/A;\n  float sh=exp(-max(D(p-vec2(-3.,9.)),0.)*.10)*.26;if(d>px*1.5&&sh<.004){gl_FragColor=vec4(0.);return;}\n  vec2 e=vec2(1.,0.);float w=.9;vec2 g=vec2(hgt(p+e.xy)-hgt(p-e.xy),hgt(p+e.yx)-hgt(p-e.yx))*.5;g+=.05*vec2(sin(p.y*.07+t*1.7),cos(p.x*.08-t*1.4));\n  vec3 N=normalize(vec3(-g.x,g.y,1.));vec3 r=reflect(vec3(0.,0.,-1.),N);vec3 c=env(r);c+=pow(1.-N.z,3.)*.25;c=mix(vec3(.84,.85,.88),c,.78);\n  float m=smoothstep(px,-px,d);\n  float al=1.,li=clamp(dot(N,normalize(vec3(-.45,.75,.7))),0.,1.),sp=pow(clamp(dot(N,normalize(vec3(-.32,.55,1.3))),0.,1.),46.);\n  if(skin>.5&&skin<1.5){float q=dot(N.xy,vec2(.8,.6))*2.6+N.z*2.;vec3 ir=.5+.5*cos(6.283*(q*.35+vec3(0.,.33,.67)));c=mix(vec3(.80,.75,.75),vec3(1.,.975,.95),li)+(ir-.5)*.15*(1.2-N.z)+sp*.8+pow(1.-N.z,3.)*.12;}\n  else if(skin>1.5&&skin<2.5){c=vec3(.025,.025,.035)+env(r)*vec3(.20,.21,.27)+sp*.9+pow(1.-N.z,2.5)*vec3(.22,.20,.34);}\n  else if(skin>3.5&&skin<4.5){float q=(1.-N.z)*2.4+dot(N.xy,vec2(.5,.8))*.55+.12*sin(t*.7+p.x*.03);vec3 ir=.5+.5*cos(6.283*(q+vec3(0.,.33,.67)));float f=pow(1.-N.z,1.6);c=mix(vec3(1.),ir,.55)+sp*1.2;c=mix(c,ir*.95,smoothstep(.25,.9,f)*.6);al=clamp(.26+f*.8+sp*.9,0.,.95);}\n  else if(skin>4.5&&skin<5.5){float f=1.-N.z;c=mix(vec3(1.,.70,.20),vec3(.74,.33,.04),f*.9)+vec3(.35,.24,.06)*pow(clamp(dot(N,normalize(vec3(.35,-.7,.7))),0.,1.),3.)+sp*1.1+pow(f,3.)*.15;al=.90;}\n  else if(skin>7.5){vec2 u=(p-ctr())/max(B[0].z,1.);vec3 lo=skin<8.5?vec3(.72,.81,.95):skin<9.5?vec3(.78,.74,.93):vec3(.97,.70,.28),hi=skin<9.5?vec3(1.):vec3(1.,.93,.58);if(skin>10.5){lo=col*vec3(.70,.70,.78);hi=mix(col,vec3(1.),.50);}c=mix(lo,hi,.12+.88*li)+sp*.10;if(skin>8.5&&skin<9.5)al=.94;\n    float z=px/max(B[0].z,1.)*1.3,x=abs(u.x);c=mix(c,vec3(1.,.60,.64),.55*smoothstep(1.,.2,length((vec2(x,u.y)-vec2(.55,.20))/vec2(.17,.11))));\n    float bl=max(.12,smoothstep(0.,.05,abs(fract(t*.23)-.5))),ey=length((vec2(x,u.y)-vec2(.31,0.))/vec2(1.,1.45*bl))-.10,ha=abs(length(vec2(x-.31,u.y-.06))-.11)-.028;ha=max(ha,u.y-.04);\n    float mo=abs(length(vec2(u.x,u.y-.17))-.075)-.022;mo=max(mo,.17-u.y);float ek=skin>10.5?dy.y:0.,mk=skin>10.5?dy.z:0.;if(ek>1.5)ey=max(ey,.55*(.31-x)-u.y-.05);\n    if(mk>.5&&mk<1.5){mo=abs(length(vec2(abs(u.x)-.062,u.y-.17))-.06)-.02;mo=max(mo,.17-u.y);}else if(mk>1.5)mo=abs(length(vec2(u.x,u.y-.22))-.045)-.02;\n    if(face>2.5){mo=length((vec2(u.x,u.y-.24))/vec2(.8,1.))-.075;ey=length(vec2(x-.31,u.y))-.125;}\n    float sq=abs(abs(u.y)-(x-.22)*.62)-.024;sq=max(sq,abs(x-.31)-.09);float eye=face>1.5&&face<2.5?sq:face>.5&&face<1.5||ek>.5&&ek<1.5&&face<.5?ha:ey;float k=min(eye,mo);c=mix(c,vec3(.20,.17,.23),smoothstep(z,-z,k));\n    if((face<.5&&!(ek>.5&&ek<1.5))||face>2.5)c=mix(c,vec3(1.),smoothstep(z,-z,length(vec2(x-.345+.07*step(u.x,0.),u.y+.05))-.032)*step(.6,bl));}\n  else if(skin>6.5){float g=fract(sin(dot(floor(loc(p)*1.4),vec2(12.99,78.23)))*43758.55);c=mix(vec3(.70,.78,.90),vec3(1.),.2+.8*li)-.05*g;c+=step(.985,g)*pow(.5+.5*sin(t*3.+g*900.),6.)*.6;}\n  else if(skin>2.5){bool dog=skin>5.;c=(dog?mix(vec3(.62,.63,.68),vec3(.97,.97,.99),.2+.8*li):mix(vec3(.79,.74,.71),vec3(1.,.985,.965),.25+.75*li))+sp*.05;vec2 l=loc(p);float R=B[0].z,k=length((l-B[0].xy-vec2(R*.12,0.))/vec2(.86,1.12))-R*.47;for(int i=1;i<5;i++)k=min(k,length((l-B[i].xy)/vec2(1.12,.9))-B[i].z*.56);\n    float a=smoothstep(1.1,-1.1,k);c=mix(c,(dog?mix(vec3(.12,.11,.13),vec3(.36,.33,.36),li):mix(vec3(.80,.50,.52),vec3(1.,.73,.73),li))+sp*.35,a);}\n  c=mix(c,c*vec3(1.05,.66,.64)+vec3(.12,0.,.015),heat*.75);m*=al;gl_FragColor=vec4(min(c,1.)*m,m+sh*(1.-m)*al);}';
    const sh = (k, x) => {
        const y = gl.createShader(k);
        gl.shaderSource(y, x);
        gl.compileShader(y);
        if (!gl.getShaderParameter(y, gl.COMPILE_STATUS)) console.error(gl.getShaderInfoLog(y));
        return y;
      },
      SRC = shader,
      PG = {};
    let P, U;
    /* 穿哪身只编译哪身，别的皮肤不进显卡，画得快 */
    const wear = (k) => {
      if (!PG[k]) {
        const p = gl.createProgram(),
          u = {};
        gl.attachShader(p, sh(gl.VERTEX_SHADER, 'attribute vec2 p;void main(){gl_Position=vec4(p,0.,1.);}'));
        gl.attachShader(p, sh(gl.FRAGMENT_SHADER, SRC.replace('skin,face,heat;', 'face,heat;const float skin=' + k + '.;')));
        gl.bindAttribLocation(p, 0, 'p');
        gl.linkProgram(p);
        ['s', 't', 'A', 'B', 'n', 'edge', 'side', 'face', 'heat', 'dy', 'col'].forEach(
          (n) => (u[n] = gl.getUniformLocation(p, n)),
        );
        PG[k] = [p, u];
      }
      if (P !== PG[k][0]) {
        [P, U] = PG[k];
        gl.useProgram(P);
      }
    };
    wear(0);
    gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW);
    gl.enableVertexAttribArray(0);
    gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0);
    /* 四条边都能出来。1右 2左 3上 4下；运动只按「从右边进来」算，turn 换过去，换回来也是它 */
    /* 0银 1珠 2墨 3猫爪 4肥皂泡 5蜜 6狗爪 7雪 8云 9幽灵 10星：我每次自己挑 */ const SKIN = [
      '银',
      '珠',
      '墨',
      '爪',
      '泡',
      '蜜',
      '狗',
      '雪',
      '云',
      '幽灵',
      '星',
      '捏',
    ];
    const cute = () => skin > 7;
    const CUTE = [
        [
          [-0.95, 0.3, 0.62],
          [0.95, 0.3, 0.62],
          [-0.42, -0.52, 0.66],
          [0.48, -0.44, 0.58],
        ],
        [
          [-0.6, 1.0, 0.4],
          [0, 1.12, 0.4],
          [0.6, 1.0, 0.4],
          [0, 0.45, 0.98],
        ],
        [
          [0, 0, 0.1],
          [0, 0, 0.1],
          [0, 0, 0.1],
          [0, 0, 0.1],
        ],
      ],
      NO = [0, 0, 0.1],
      DIY = [
        [NO, NO, NO, NO],
        [[-0.68, -0.7, 0.4], [0.68, -0.7, 0.4], NO, NO],
        [
          [-0.4, -1.0, 0.31],
          [0.4, -1.0, 0.31],
          [-0.47, -1.5, 0.27],
          [0.47, -1.5, 0.27],
        ],
        [NO, NO, NO, NO],
        CUTE[0],
        CUTE[1],
        CUTE[2],
      ],
      lobe = () => (skin === 11 ? DIY[dy.shape] || DIY[0] : CUTE[skin - 8]),
      ghost = () => skin === 9 || (skin === 11 && dy.shape === 5),
      ori = (x, y) => (side === 1 ? [x, y] : side === 2 ? [-x, y] : side === 3 ? [-y, x] : [y, x]);
    const paw = () => skin === 3 || skin === 6;
    let skin = 0,
      dy = { shape: 0, col: '#ffd1dc', eye: 0, mouth: 0 };
    const TOE = [
      [-0.72, -0.86],
      [-1.12, -0.32],
      [-1.12, 0.32],
      [-0.72, 0.86],
    ];
    const SIDE = ['', '右', '左', '上', '下'];
    let side = 1,
      lw = 1,
      lh = 1;
    const local = () => {
      lw = side > 2 ? h : w;
      lh = side > 2 ? w : h;
    };
    const turn = (x, y) =>
      side === 1 ? { x, y } : side === 2 ? { x: w - x, y } : side === 3 ? { x: h - y, y: x } : { x: y, y: x };
    const back = (x, y) =>
      side === 1 ? { x, y } : side === 2 ? { x: w - x, y } : side === 3 ? { x: y, y: h - x } : { x: y, y: x };

    if (!gl.getProgramParameter(P, gl.LINK_STATUS)) throw Error('shader');
    q = Math.min(1.25, devicePixelRatio || 1, Math.sqrt(680000 / (innerWidth * innerHeight)));
    w = innerWidth;
    h = innerHeight;
    cv.width = Math.round(w * q);
    cv.height = Math.round(h * q);
    gl.viewport(0, 0, cv.width, cv.height);
    local();
    let S = 'off',
      t0 = 0,
      Y = 0,
      finger = null,
      tip = { x: 0, y: 0, vx: 0, vy: 0 },
      R = 0,
      vr = 0,
      W1 = 1,
      vw = 0,
      drops = [],
      held = 0,
      last = 0,
      still = 0,
      rub = 0,
      told = 0,
      looks = 1,
      pf = null,
      sp = 0,
      L = [0, 1, 2, 3].map((i) => ({ x: 0, y: 0, vx: 0, vy: 0, a: i * 1.571 + 0.4 })); // 四小团跟在指头后头，各慢各的，揉起来才像一团软的
    // The centre and the caption always live in screen coordinates. Changing
    // window mode only changes the clip, never the anchor or the caption side.
    let caption=null, fastUntil=0, captionMoving=false;
    const limit=(v,lo,hi)=>Math.max(lo,Math.min(hi,v));
    function dockRect(){
      const mid=back(lw-96,Y);
      const sizeX=Math.min(w,222),sizeY=Math.min(h,222);
      const l=side===2?0:side===1?w-sizeX:limit(Math.round(mid.x-sizeX/2),0,w-sizeX);
      const t=side===3?0:side===4?h-sizeY:limit(Math.round(mid.y-sizeY/2),0,h-sizeY);
      return [l,t,l+sizeX,t+sizeY];
    }
    function redock(point=back(tip.x,tip.y)){
      const top=Math.max(0,topInset-36);
      const dist=[w-point.x,point.x,point.y-top,h-point.y];
      const nextSide=1+dist.indexOf(Math.min(...dist));
      if(nextSide!==side){
        const nodes=[tip,...L,...drops];
        // Transform points and velocity endpoints before switching the basis.
        const prev=nodes.map(o=>[back(o.x,o.y),back(o.x+o.vx,o.y+o.vy)]);
        side=nextSide;local();
        nodes.forEach((o,i)=>{
          const [a,b]=prev[i],p=turn(a.x,a.y),q=turn(b.x,b.y);
          o.x=p.x;o.y=p.y;o.vx=q.x-p.x;o.vy=q.y-p.y;
        });
      }
      Y=limit(turn(point.x,point.y).y,side<3?Math.max(96,topInset+50):96,lh-96);
      priorSide=SIDE[side];
      fastUntil=performance.now()+1000;
    }
    function follow(now){
      if(!caption)return;
      if(M.style.opacity==='0'&&now>caption.until+380){caption=null;captionMoving=false;return}
      const a=caption.width,b=caption.height,p=back(tip.x,tip.y);
      const pad=(cute()||paw()?1.6:1)*Math.max(26,R)+10;
      const hi=Math.max(8,topInset-28),bottom=h-10;
      if(caption.above===null)caption.above=p.y-pad-b>=hi;
      let x=limit(p.x-a/2,6,w-a-6);
      let y=limit(caption.above?p.y-pad-b:p.y+pad,hi,bottom-b);
      // Account for dock margins before shrinking, even when still expanded.
      if(S!=='hold'&&S!=='fling'&&S!=='melt'&&S!=='pose'){
        const box=dockRect();
        const dock=back(lw-90,Y);
        if(Math.hypot(p.x-dock.x,p.y-dock.y)<56){
          x=limit(x,box[0]+4,box[2]-a-4);
          y=limit(y,box[1]+4,box[3]-b-4);
        }
      }
      if(caption.x===null){caption.x=x;caption.y=y}
      const ease=1-Math.exp(-limit(now-caption.last,0,64)/65);
      caption.x+=(x-caption.x)*ease;
      caption.y+=(y-caption.y)*ease;
      // On fast throws, do not let the caption trail through the hand.
      const clearance=Math.min(36,pad-5);
      if(caption.above)caption.y=Math.min(caption.y,Math.max(hi,p.y-clearance-b));
      else caption.y=Math.max(caption.y,Math.min(bottom-b,p.y+clearance));
      caption.last=now;
      captionMoving=Math.abs(x-caption.x)+Math.abs(y-caption.y)>1.3;
      M.style.transform='translate3d('+caption.x+'px,'+caption.y+'px,0)';
    }
    function coast(now){
      return S==='wait'&&t0>2&&now>=fastUntil&&!captionMoving&&
        Math.hypot(tip.vx,tip.vy)<9&&Math.abs(vr)<6&&Math.abs(vw)<.15&&
        Math.abs(tip.x-(lw-90))<5&&sp<20&&shock<=0;
    }
    let live = true,
      lastN = 0,
      idle = 0,
      met = false,
      toldHold = false;
    function obey(c) {
      if (S === 'pose') return;
      if (c.diy) dy = c.diy;
      idle = 0;
      bd = c.body || {};
      then = { ...c.then };
      if (c.do !== '说' && S === 'hold') c = { ...c, do: '说' };
      if (c.do === '来' || ((S === 'off' || S === 'melt') && c.do !== '说')) {
        go(c.at, c.as);
        S = 'in';
        if (c.do !== '来' && c.do !== '蹭') next = c.do;
      } else act(c.do);
      if (c.say) wt = setTimeout(() => word(c.say, 7000), S === 'in' ? 1000 : 0);
    }
    let then = {},
      upT = 0,
      bd = {};
    const slow = () => 1 + 0.9 * (bd.tired || 0) + 0.8 * (bd.lazy || 0) - 0.45 * Math.max(0, (bd.want || 0.5) - 0.5); // tired/lazy 越高越慢，want 越高越急
    /* 戳捏揉搓拉按各有一兜话，过来之前就写好，碰到哪儿当场回，不用等模型 */
    const HOW = { 戳: 'poke', 捏: 'pinch', 揉: 'hold', 搓: 'scrub', 拉: 'pull', 按: 'press', 甩: 'fling' };
    const take = (e) => {
      const c = then[e];
      if (!c) return;
      if (!Array.isArray(c)) {
        delete then[e];
        return c;
      }
      const x = c.shift();
      if (!c.length) delete then[e];
      return x;
    };
    const wait4 = () => (Object.keys(then).some((k) => k !== 'melt' && k !== 'busy') ? 7000 : 2500);
    const fire = (e) => {
      let c;
      if (e === 'up') {
        const k = kind();
        react(k);
        if (k !== '揉' && k !== '搓') c = take(HOW[k]);
      }
      c = c || take(e);
      if (!c) return;
      if (e === 'up' && c.do && c.do !== '说') act(c.do);
      if (c.say) word(c.say, e === 'busy' ? 1000 : 4500);
    };
    let heat = 0,
      shock = 0,
      sayAt = 0;
    const react = (k) => {
      if (k === '戳') {
        shock = 0.7;
        vw += 7;
        vr -= 190;
        const a = finger0 ? Math.atan2(tip.y - finger0.y, tip.x - finger0.x) : 0;
        tip.vx += Math.cos(a) * 170;
        tip.vy += Math.sin(a) * 170;
      }
      if (k === '捏') {
        vw -= 6;
        vr += 210;
      }
      if (k === '拉') {
        vw += 6;
        vr += 90;
      }
    };
    const mien = () => {
      if (S === 'hold') {
        const k = kind();
        return k === '捏' || k === '拉' || heat > 0.75 ? 2 : held < 0.22 ? 3 : 1;
      }
      return shock > 0 ? 3 : S === 'cling' ? 1 : 0;
    };
    let next = '';
    function act(d) {
      t0 = 0;
      if (d === '拱') S = 'cling';
      if (d === '蹭') S = 'wait';
      if (d === '缩' || d === '走') {
        S = 'sulk';
        looks = d === '走' ? 2 : 0;
      }
      if (d === '甩') S = 'huff';
    }
    let sum = { held: 0, rub: 0, far: 0, grabs: 0 },
      from = null;
    let acc = { held: 0, rub: 0, far: 0, grabs: 0, hot: 0, kinds: {} };
    const zero = () => {
      acc = { held: 0, rub: 0, far: 0, grabs: 0, hot: 0, kinds: {} };
    };
    const late = () => {
      clearTimeout(upT);
      if (acc.grabs)
        upT = setTimeout(() => {
          const b = all();
          zero();
          upT = 0;
          post('up', b).catch(() => {});
        }, wait4());
    };
    const all = () => {
      if (!banked) {
        banked = true;
        const k = kind();
        acc.held += held;
        acc.rub += rub;
        acc.far = Math.max(acc.far, sum.far);
        acc.grabs++;
        acc.hot = Math.max(acc.hot, heat);
        acc.kinds[k] = (acc.kinds[k] || 0) + 1;
      }
      return { ...acc, kinds: { ...acc.kinds }, hard: +peak.toFixed(2) };
    };
    function go(at, as) {
      tapAt = -Infinity;
      skin = Math.max(0, SKIN.indexOf(as));
      side =
        at && SIDE.indexOf(at) > 0 ? SIDE.indexOf(at) : [1, 2, 3, 4].filter((x) => x !== side)[Math.floor(Math.random() * 3)];
      local();
      met = false;
      idle = 0;
      next = '';
      sum = { held: 0, rub: 0, far: 0, grabs: 0 };
      S = 'in';
      t0 = 0;
      Y = Math.max(
        90,
        Math.min(
          lh - 90,
          lh * (side > 2 ? (Math.random() < 0.5 ? 0.18 : 0.68) + 0.14 * Math.random() : 0.16 + 0.6 * Math.random()),
        ),
      );
      tip = { x: lw + 34, y: Y, vx: 0, vy: 0 };
      L.forEach((o) => {
        o.x = lw + 34;
        o.y = Y;
        o.vx = o.vy = 0;
      });
      R = 16;
      vr = 0;
      W1 = 1;
      vw = 0;
      drops = [];
      held = still = rub = told = 0;
    }
    function step(d) {
      t0 += d;
      let tx = lw + 34,
        ty = Y,
        r = 16,
        k = 46,
        c = 9,
        ws = 1;
      shock = Math.max(0, shock - d);
      {
        const hot = S === 'hold' && kind() === '搓';
        heat = hot ? Math.min(1, heat + d * Math.min(1, sp / 700) * 0.55) : Math.max(0, heat - d * 0.22);
      }
      if (S === 'pose') {
        tx = lw / 2;
        ty = lh * 0.27 + Math.sin(t0 * 1.6) * 5;
        r = 46;
        k = 90;
        c = 14;
      }
      if (S === 'in') {
        const u = Math.min(1, t0 / 1.5 / slow()),
          e = u * u * (3 - 2 * u);
        tx = lw + 34 - e * 124;
        r = 16 + e * 13;
        if (t0 > 1.7 * slow()) {
          S = 'wait';
          t0 = 0;
          if (next) {
            act(next);
            next = '';
          }
        }
      }
      if (S === 'wait') {
        const n = (a) => (t0 > a && t0 < a + 0.42 ? Math.sin(((t0 - a) / 0.42) * Math.PI) : 0);
        tx = lw - 90 - n(0.7) * 30 - n(1.25) * 38 + Math.sin(t0 * 1.3) * 2;
        ty = Y + Math.sin(t0 * 0.9) * 4 + (bd.lazy || 0) * 16 + (bd.tired || 0) * 8 + Math.sin(t0 * 31) * 1.6 * (bd.fear || 0);
        r = 29 + 2 * n(0.7) + 3 * n(1.25);
        ws = 1 + 0.22 * n(0.7) + 0.26 * n(1.25);
        k = 120;
        c = 15;
      }
      if (S === 'sulk') {
        // 委屈：先蔫下去，缩一截、回头瞅一眼、再缩一截，最后在门边露半个头
        const each = 2.1,
          i = Math.floor((t0 - 1) / each),
          u = t0 - 1 - i * each;
        k = 30;
        c = 10;
        if (t0 < 1) {
          tx = lw - 50;
          ty = Y + 20;
          r = 27;
          ws = 1.2;
        } else if (i < looks) {
          const base = lw - 46 + i * 15;
          if (u < 0.95) {
            tx = base + 12;
            ty = Y + 26;
            r = 25 - i * 2;
            ws = 1.18;
          } else {
            const e = Math.sin(((u - 0.95) / (each - 0.95)) * Math.PI);
            tx = base + 12 - e * 24;
            ty = Y + 26 - e * 22;
            r = 25 - i * 2 + e * 2;
            ws = 1.18 - e * 0.3;
          }
        } else {
          const v = t0 - 1 - looks * each;
          if (v < 2.2) {
            tx = lw - 2;
            ty = Y + 20 - (v > 1.1 ? Math.sin(((v - 1.1) / 1.1) * Math.PI) * 9 : 0);
            r = 19;
            ws = 1.1;
          } else {
            tx = lw + 34;
            ty = Y + 24;
            r = 14;
          }
          if (v > 3.6) {
            S = 'off';
          }
        }
      }
      if (S === 'cling') {
        const u = Math.min(1, t0 / 5.5 / slow()) * Math.min(1, 1.15 - 0.5 * (bd.lazy || 0)),
          n = Math.max(0, Math.sin(t0 * 3.1));
        tx = lw - 90 - u * (lw / 2 - 90) - n * 14;
        ty = Y + Math.sin(t0 * 1.7) * 10;
        r = 29 + u * 7 + n * 2;
        ws = 1 + 0.16 * n;
        k = 70;
        c = 12;
      }
      if (S === 'huff') {
        k = t0 < 0.45 ? 60 : 150;
        c = 13;
        tx = t0 < 0.45 ? lw - 84 : lw + 40;
        ty = Y + (t0 < 0.45 ? -8 : -34);
        r = t0 < 0.45 ? 33 : 20;
        ws = t0 < 0.45 ? 0.9 : 1.35;
        if (t0 > 1.3) {
          S = 'off';
        }
      }
      if (S === 'fling') {
        fly -= d;
        tx = tip.x;
        ty = tip.y;
        k = 0;
        c = 1.1;
        r = 28;
        if (fly <= 0 || Math.hypot(tip.vx, tip.vy) < 110) {
          redock();
          tx = tip.x;
          ty = tip.y;
          S = 'wait';
          t0 = 2.4;
        }
      }
      if (S === 'out') {
        k = 26;
        c = 9;
        if (t0 > 1.6) {
          S = 'off';
        }
      }
      if (S === 'hold' && finger) {
        held += d;
        const mv = Math.hypot(finger.x - pf.x, finger.y - pf.y) / d;
        pf = { ...finger };
        sp += (Math.min(5000, mv) - sp) * Math.min(1, d * 9);
        rub += sp * d;
        still = sp < 45 ? still + d : 0;
        tx = finger.x;
        ty = finger.y;
        k = 170;
        c = 17;
        r =
          26 +
          Math.min(1, held / 0.6) * 8 +
          Math.min(1, still / 1.3) * 12 +
          hard * 11 +
          Math.sin(held * 17) * 1.6 * Math.exp(-held * 2) +
          (pz - 1) * 14 +
          Math.sin(held * 60) * heat * 1.6;
        ws = 1 + (1 - pz) * 0.55;
        if (live) {
          if (held > 0.9 && path > 150 && held >= sayAt) {
            sayAt = held + 3.6;
            const k = kind(),
              c = take(k === '揉' || k === '拉' ? 'hold' : HOW[k]) || take('hold');
            if (c && c.say) word(c.say, 3200);
          }
        }
        if (still > 1.5) {
          S = 'melt';
          t0 = 0;
          for (let i = 0; i < 7; i++) {
            const a = (i / 7) * 6.283 + Math.random() * 0.7,
              v = 70 + Math.random() * 90;
            drops.push({ x: tip.x, y: tip.y, vx: Math.cos(a) * v, vy: Math.sin(a) * v, r: 9 + Math.random() * 9, l: 1 });
          }
          if (live) {
            const b = all();
            zero();
            fire('melt');
            post('melt', b).catch(() => {});
          }
        }
      }
      if (S === 'melt') {
        tx = tip.x;
        ty = tip.y;
        r = 0;
        k = 30;
        c = 9;
        vr = 0;
        R = Math.max(0, R - d * 62);
        drops.forEach((o) => {
          o.x += o.vx * d;
          o.y += o.vy * d;
          o.vx *= Math.exp(-d * 3.2);
          o.vy = o.vy * Math.exp(-d * 3.2) + 26 * d;
          o.l -= d * 0.62;
        });
        if (t0 > 1.7) {
          S = 'off';
          drops = [];
        }
      }
      if (S !== 'hold') sp *= Math.exp(-d * 2);
      tip.vx += ((tx - tip.x) * k - tip.vx * c) * d;
      tip.vy += ((ty - tip.y) * k - tip.vy * c) * d;
      tip.x += tip.vx * d;
      tip.y += tip.vy * d;
      if (S === 'fling') {
        bounce('x', 'vx', lw);
        bounce('y', 'vy', lh);
      }
      const spread = S === 'hold' ? 13 + Math.min(1, sp / 500) * 17 : 3;
      L.forEach((o, i) => {
        o.a += d * (S === 'hold' ? 0.5 + sp / 260 : 0.3);
        const ct = cute(),
          of = ct
            ? ori(lobe()[i][0], lobe()[i][1] + (ghost() && i < 3 ? Math.sin(performance.now() / 260 + i * 2) * 0.09 : 0))
            : 0,
          K = ct ? 300 : paw() ? 260 : 95 - i * 17,
          C = ct ? 16 : paw() ? 17 : 8.5 - i * 0.9,
          sq = 1 - Math.min(0.35, sp / 2600),
          X = ct ? tip.x + of[0] * R : paw() ? tip.x + TOE[i][0] * R * sq : tip.x + Math.cos(o.a) * spread,
          Y2 = ct ? tip.y + of[1] * R : paw() ? tip.y + TOE[i][1] * R * W1 * (2 - sq) : tip.y + Math.sin(o.a) * spread;
        o.vx += ((X - o.x) * K - o.vx * C) * d;
        o.vy += ((Y2 - o.y) * K - o.vy * C) * d;
        o.x += o.vx * d;
        o.y += o.vy * d;
      });
      if (S !== 'melt') {
        vr += ((r - R) * 150 - vr * 14) * d;
        R += vr * d;
      }
      vw += ((ws - W1) * 190 - vw * 13) * d;
      W1 += vw * d;
    }
    /* 只画它在的那一块（bounds），别处不算，手机不烫 */
    function draw(now) {
      const B = pixels;
      B.fill(0);
      let n = 0;
      const add = (x, y, r, a) => {
        if (n < 10) {
          B.set([x, y, Math.max(0, r), a], n * 4);
          n++;
        }
      };
      if (S !== 'off') {
        add(tip.x, tip.y, R, W1);
        if (S !== 'melt') {
          if (cute()) L.forEach((o, i) => add(o.x, o.y, R * lobe()[i][2], 1));
          else if (paw()) L.forEach((o) => add(o.x, o.y, R * 0.44, 1));
          else if (S === 'hold' || sp > 20)
            L.forEach((o, i) => add(o.x, o.y, R * (0.56 - 0.05 * i) * Math.min(1, held / 0.35), 1));
          if (!cute() && !(paw() && lw - tip.x > 150)) {
            const g = Math.max(0, lw + 20 - tip.x),
              f = Math.max(0.0, 1 - g / 260);
            add(tip.x + g * 0.4, tip.y + (Y - tip.y) * 0.4, paw() ? R * 0.86 * Math.max(0.55, f) : R * 0.62 * f, 1);
            add(tip.x + g * 0.78, tip.y + (Y - tip.y) * 0.8, paw() ? R * 0.9 * Math.max(0.6, f) : R * 0.72 * f, 1);
          }
        }
        drops.forEach((o) => add(o.x, o.y, o.r * Math.max(0, o.l), 1));
      }
      gl.disable(gl.SCISSOR_TEST);
      gl.clear(gl.COLOR_BUFFER_BIT);
      bounds(B, n);
      wear(skin);
      gl.uniform2f(U.s, w, h);
      gl.uniform1f(U.A, cv.height);
      gl.uniform1f(U.t, (now / 1000) % 600);
      gl.uniform4fv(U.B, B);
      gl.uniform1f(U.n, n);
      gl.uniform1f(U.edge, 30);
      gl.uniform1f(U.side, side);
      gl.uniform1f(U.face, mien());
      gl.uniform1f(U.heat, heat);
      gl.uniform4f(U.dy, dy.shape, dy.eye, dy.mouth, 0);
      {
        const c = parseInt(dy.col.slice(1), 16);
        gl.uniform3f(U.col, (c >> 16) / 255, ((c >> 8) & 255) / 255, (c & 255) / 255);
      }
      if (S !== 'off') gl.drawArrays(gl.TRIANGLES, 0, 3);
    }
    let a0 = 0,
      p0 = 0,
      hard = 0,
      peak = 0; /* 认手势：戳＝碰一下；捏＝两根指头；搓＝来回；揉＝打圈；拉＝扯远；按＝不动 */
    let path = 0,
      turned = 0,
      rev = 0,
      ang = null,
      g0 = [0, 0],
      g1 = [0, 0],
      banked = true,
      pid = null,
      P2 = null,
      pd = 0,
      pz = 1,
      pinched = false,
      finger0 = null;
    const kind = () => {
      if (flung) return '甩';
      if (pinched) return '捏';
      if (held < 0.32 && path < 26) return '戳';
      if (path < 60) return '按';
      const net = Math.hypot(g1[0] - g0[0], g1[1] - g0[1]);
      if (net > 70 && net / path > 0.62) return '拉';
      return rev >= 2 && rev * 1.9 > Math.abs(turned) ? '搓' : '揉';
    };
    const two = (e, what) => {
      if (what === 0) {
        P2 = e.pointerId;
        pd = Math.max(30, Math.hypot(e.clientX - g1[0], e.clientY - g1[1]));
        pz = 1;
        return true;
      }
      if (P2 === null || e.pointerId !== P2) return false;
      if (what === 1) {
        pz = Math.max(0.4, Math.min(1.8, Math.hypot(e.clientX - g1[0], e.clientY - g1[1]) / pd));
        if (Math.abs(pz - 1) > 0.13) pinched = true;
        still = 0;
      } else {
        P2 = null;
        pz = 1;
      }
      return true;
    };
    const trace = (e, first) => {
      const x = e.clientX,
        y = e.clientY;
      if (first) {
        pid = e.pointerId;
        P2 = null;
        pz = 1;
        pinched = banked = false;
        path = turned = rev = sayAt = 0;
        ang = null;
        g0 = [x, y];
        g1 = [x, y];
        finger0 = turn(x, y);
        return;
      }
      const dx = x - g1[0],
        dy2 = y - g1[1],
        l = Math.hypot(dx, dy2);
      if (l < 6) return;
      g1 = [x, y];
      path += l;
      const a = Math.atan2(dy2, dx);
      if (ang !== null) {
        let v = a - ang;
        v = Math.atan2(Math.sin(v), Math.cos(v));
        if (Math.abs(v) > 2.1) rev++;
        else turned += v;
      }
      ang = a;
    };
    let dn = 0, tapAt = -Infinity, flung = false, fly = 0;
    const fv = { x: 0, y: 0, at: 0, p: null };
    const knock = (e) => {
      const short = e.timeStamp - dn < 230 && path < 16 && !pinched;
      const double = short && e.timeStamp - tapAt < 360;
      tapAt = short && !double ? e.timeStamp : -Infinity;
      return double;
    };
    const swing = (e, first) => {
      const p = turn(e.clientX, e.clientY);
      const dt = e.timeStamp - fv.at;
      if (first) {
        fv.x = fv.y = 0;
      } else {
        if (dt < 5) return;
        const gain = dt > 90 ? 1 : 0.55;
        fv.x += ((p.x - fv.p.x) * 1000 / dt - fv.x) * gain;
        fv.y += ((p.y - fv.p.y) * 1000 / dt - fv.y) * gain;
      }
      fv.at = e.timeStamp;
      fv.p = p;
    };
    const toss = (e) => {
      const speed = Math.hypot(fv.x, fv.y);
      const net = Math.hypot(g1[0] - g0[0], g1[1] - g0[1]);
      if (pinched || e.timeStamp - fv.at > 90 || path < 30) return false;
      if (!(speed > 1800 || (speed > 700 && net / path > 0.6))) return false;
      const scale = Math.min(1, 1900 / speed);
      tip.vx = fv.x * scale;
      tip.vy = fv.y * scale;
      flung = true;
      fly = 1.5;
      return true;
    };
    function bounce(axis, velocity, limit) {
      const m = R + 6;
      if ((tip[axis] < m && tip[velocity] < 0) || (tip[axis] > limit - m && tip[velocity] > 0)) {
        tip[axis] = tip[axis] < m ? m : limit - m;
        vw += (axis === 'x' ? -1 : 1) * Math.min(9, Math.abs(tip[velocity]) / 150);
        tip[velocity] *= -0.74;
        shock = 0.35;
      }
    }
    const press = (e, first) => {
      if (first) {
        dn = e.timeStamp;
        flung = false;
      }
      swing(e, first);
      trace(e, first);
      const a = (e.width || 1) * (e.height || 1),
        p = e.pressure || 0;
      if (first) {
        a0 = a;
        p0 = p;
        hard = peak = 0;
        return;
      }
      const g = Math.max(a0 > 4 ? (a / a0 - 1) / 0.8 : 0, p > 0 && p < 1 && p0 > 0 ? (p / p0 - 1) / 0.8 : 0);
      hard += (Math.max(0, Math.min(1, g)) - hard) * 0.4;
      peak = Math.max(peak, hard);
    };

    const pixels = new Float32Array(40);
    const post = (end, b) =>
      closed || !cfg.api ? Promise.resolve() : call('/touch', { held: 0, rub: 0, far: 0, grabs: 0, ...b, end });
    const spring=(period,ratio)=>{const omega=2*Math.PI/period;return [omega*omega,2*ratio*omega]};
const randomId=()=>Array.from(crypto.getRandomValues(new Uint8Array(16)),x=>x.toString(16).padStart(2,'0')).join('');
// Glass controls live inside the existing shadow tree. No screen-sized input layer.
const el=(tag,cls,parent=shadow)=>{
  const node=document.createElement(tag);node.className=cls;parent.append(node);return node;
};
const glass=el('div','glass'),css=el('style','glass-style');
css.textContent=`
.glass{position:absolute;inset:0;pointer-events:none;--tint:#cdddeb;--ink:#15202d;font:14px/1.4 system-ui;color:var(--ink)}
.glass *{box-sizing:border-box}
.glass button,.glass input{font:inherit;color:inherit;border:0;padding:0;outline:none;background:none;-webkit-tap-highlight-color:transparent}
.glass button{position:relative;display:grid;place-items:center;width:46px;height:46px;border-radius:50%;flex:none;cursor:pointer;touch-action:manipulation}
.glass button:focus-visible{outline:2px solid var(--ink);outline-offset:2px}
.glass .pearl,.glass .pane,#m>span{
 background:radial-gradient(ellipse at 24% 8%,#fffc,transparent 24%),linear-gradient(155deg,#ffffff54,transparent 48%,#233b5c1a 70%,#ffffff61),color-mix(in srgb,var(--tint) 78%,transparent);
 backdrop-filter:blur(16px) saturate(1.3);-webkit-backdrop-filter:blur(16px) saturate(1.3);
 box-shadow:inset 0 1px 2px #ffffffe6,inset 0 -1px 3px #13335a40,0 4px 13px #11243b2b;
}
.glass .pearl{position:absolute;left:0;top:0;margin:-23px;touch-action:none;will-change:transform}
.pearl svg,.sendDrop svg{width:22px;height:22px;stroke:currentColor;fill:none;stroke-width:1.65;stroke-linecap:round;stroke-linejoin:round;pointer-events:none}
.glass .pearl:active{filter:brightness(1.1)}
.glass .line{position:absolute;inset:0;width:100%;height:100%;pointer-events:none;overflow:visible}
.glass .hint{position:absolute;top:0;left:0;pointer-events:none;padding:5px 10px;font:12px system-ui;white-space:nowrap;border-radius:18px;opacity:0;color:white;background:#1d2b3dd9;transition:opacity .13s}
.glass form{display:flex;align-items:center;position:absolute;height:56px;left:0;top:0;padding:0 7px 0 21px;border-radius:36px 31px 36px 30px;overflow:hidden;transform-origin:center;pointer-events:none;will-change:transform}
.glass form input{min-width:0;flex:1;height:48px;font-size:16px;caret-color:currentColor;user-select:text;-webkit-user-select:text}
.glass form input::placeholder{color:currentColor;opacity:.65}
.glass form .sendDrop{width:36px;height:36px;margin:0 3px;background:linear-gradient(135deg,#ffffffbd,#ffffff21);border-radius:50% 50% 53% 20%;box-shadow:inset 0 1px 2px #fff9,0 2px 6px #243c5a24;transform:rotate(135deg)}
.sendDrop svg{transform:rotate(-135deg);width:19px}
.glass form button:disabled{opacity:.48}
.glass .skins{position:absolute;left:0;top:0;display:flex;gap:6px;align-items:center;height:66px;overflow-x:auto;scrollbar-width:none;border-radius:36px;padding:5px 10px;touch-action:pan-x;overscroll-behavior:contain;pointer-events:none}
.glass .skins button{touch-action:pan-x;width:44px;height:48px}
.glass .skins button[aria-pressed=true]:after{content:"";position:absolute;bottom:-3px;width:4px;height:4px;border-radius:50%;background:currentColor}
.glass .chip{display:block;width:38px;height:38px;filter:drop-shadow(0 2px 2px #12213333)}
.glass .chip svg{width:100%;height:100%}
.glass .error{position:absolute;font:13px system-ui;color:white;background:#512534ed;padding:5px 12px;border-radius:14px;opacity:0}
#m{padding:0;background:none;opacity:1;transition:none;max-width:min(190px,66vw);color:var(--ink)}
#m>span{padding:9px 15px;border-radius:25px 24px 23px 17px;display:block;white-space:pre-wrap;overflow-wrap:anywhere;transform-origin:50% 90%}
`;
const icons=[
 '<path d="M20.5 11a8.4 8.4 0 0 1-8.5 8.3 10 10 0 0 1-3.5-.7L4 20l1.2-4.3A8.5 8.5 0 1 1 20.5 11Z"/><path d="M8.5 10h7M8.5 13h4"/>',
 '<path d="M8.7 3.5a3.3 3.3 0 0 0 6.6 0l6 3.2-2.1 4.5-2.1-1v10.1H6.9V10.2l-2.1 1-2.1-4.5z"/>',
 '<path d="M4 11h11a5 5 0 1 1 0 10h-3M10 5l-6 6 6 6"/>'
];
const title=['说话','换一身','回去吧'],svg=x=>'<svg aria-hidden="true" viewBox="0 0 24 24">'+x+'</svg>';
const film=el('div','lines',glass);
film.innerHTML='<svg class="line"><path/><path/><path/></svg>';
const ties=[...film.querySelectorAll('path')];
const hint=el('div','hint',glass),error=el('div','error',glass);
error.setAttribute('role','status');
const form=el('form','pane',glass);
form.innerHTML='<input maxlength="500" aria-label="输入消息" placeholder="输入消息" autocomplete="off" enterkeyhint="send"><button type="submit" aria-label="水滴发送" class="sendDrop">'+svg('<path d="M12 20V4m-6 6 6-6 6 6"/>')+'</button>';
const input=form.firstChild,submit=form.lastChild,tray=el('div','pane skins',glass);
input.placeholder=cfg.api?'发给'+cfg.name:'本地试玩，不会发送';
const bubble=el('span','',M);
const theme=['#cdd8e5','#f4e3e5','#152130','#f1ede8','#c9e6ef','#ffc365','#eee9e4','#e0eefa','#e1ecfa','#cec7ed','#ffdf7e'];
function paintMaterial(){
  const tint=skin===11&&/^#[a-f0-9]{6}$/i.test(dy.col)?dy.col:theme[skin]||theme[0];
  const rgb=parseInt(tint.slice(1),16),dark=((rgb>>16)*.3+((rgb>>8)&255)*.59+(rgb&255)*.11)<145;
  for(const node of [glass,M]){
    node.style.setProperty('--tint',tint);node.style.setProperty('--ink',dark?'#ffffff':'#132032');
  }
}
const value=()=>({x:0,v:0});
const flower=value(),sheet=value(),rack=value(),pop=value(),sink=value();
let mode='',lastUI=0,hideAt=0,quietTimer,capTimer,fadeTimer,tipTimer,submitTime=0;
let editorX=0,editorY=0,editorWidth=0,hotLabel=-1;
function pullAxis(a,target,d,period=.45,ratio=.8){
  const [k,c]=spring(period,ratio);
  let left=d;
  while(left>0){const step=Math.min(left,1/240);a.v+=((target-a.x)*k-a.v*c)*step;a.x+=a.v*step;left-=step;}
  if(Math.abs(a.x-target)<.001&&Math.abs(a.v)<.01){a.x=target;a.v=0}
}
function captionWord(x,ms=3200){
  if(closed)return;
  clearTimeout(mt);clearTimeout(capTimer);
  bubble.textContent=Array.from(String(x)).slice(0,40).join('');
  const born=performance.now();
  if(!caption||pop.x<.1){pop.x=.02;pop.v=0}
  else{pop.x=.82;pop.v=1}
  M.style.opacity='1';
  caption={width:M.offsetWidth,height:M.offsetHeight,above:null,x:null,y:null,last:born,until:born+ms};
  follow(born);fastUntil=Math.max(fastUntil,born+500);
  mt=setTimeout(()=>{if(caption)caption.until=performance.now();fastUntil=performance.now()+600},ms);
}
function bump(){
  clearTimeout(quietTimer);
  if(mode==='menu'||mode==='skins')quietTimer=setTimeout(()=>change(''),5000);
}
function positionInput(){
  const vv=window.visualViewport,bottom=Math.min(innerHeight,(vv?.height||innerHeight)+(vv?.offsetTop||0));
  editorWidth=Math.max(200,Math.min(450,innerWidth-28));
  editorX=(innerWidth-editorWidth)/2;editorY=Math.max(6,bottom-74);
  form.style.width=editorWidth+'px';tray.style.width=editorWidth+'px';
  error.style.left=(editorX+8)+'px';error.style.top=Math.max(0,editorY-37)+'px';
}
function change(next){
  if(closed)return;
  if(mode==='edit'&&next!=='edit')input.blur();
  mode=next;host.dataset.panel=next;hint.style.opacity='0';hotLabel=-1;
  error.style.opacity='0';positionInput();bump();
  fastUntil=performance.now()+950;
  endAt=performance.now()+75000;
  if(next==='edit'){form.inert=false;input.focus({preventScroll:true});}
  if(next==='skins')loadSkins();
}
function label(text,x,y){
  clearTimeout(tipTimer);hint.textContent=text;
  hint.style.transform='translate('+limit(x-hint.offsetWidth/2,5,w-hint.offsetWidth-5)+'px,'+Math.max(4,y-57)+'px)';
  hint.style.opacity=1;tipTimer=setTimeout(()=>{hint.style.opacity=0},1000);
}
const beads=title.map((text,i)=>{
  const b=el('button','pearl',glass);b.type='button';b.setAttribute('aria-label',text);b.innerHTML=svg(icons[i]);
  on(b,'pointerdown',e=>{e.stopPropagation();bump();hotLabel=i;const rect=b.getBoundingClientRect();label(text,rect.x+23,rect.y+23)});
  on(b,'click',e=>{
    e.stopPropagation();if(mode!=='menu')return;
    if(i===0)change('edit');
    if(i===1)change('skins');
    if(i===2){
      clearTimeout(upT);upT=0;zero();banked=true;
      blockUntil=Date.now()+60000;
      post('busy').catch(()=>{});dispose()
    }
  });
  return b;
});
let custom=[];
function icon(k,item){
  const base=theme[k]||item?.col||theme[0],tone=/^#[a-f0-9]{6}$/i.test(base)?base:theme[0];
  let shape='<circle cx="20" cy="20" r="17"/>';
  if(k===3||k===6)shape='<ellipse cx="20" cy="25" rx="12" ry="10"/>'+[6,15,25,34].map((x,n)=>'<ellipse cx="'+x+'" cy="'+(n===0||n===3?16:10)+'" rx="4" ry="6"/>').join('');
  if(k===8||item?.shape===4)shape='<path d="M10 33a9 9 0 0 1-2-18 13 13 0 0 1 25 2 8 8 0 0 1-2 16Z"/>';
  if(k===9||item?.shape===5)shape='<path d="M5 33V18a15 15 0 0 1 30 0v15q-4 6-8 0-7 6-14 0-4 6-8 0Z"/>';
  if(k===10||item?.shape===6)shape='<path d="m20 2 6 11 12 3-9 9 2 12-11-5-11 5 2-12-9-9 12-3Z"/>';
  if(item?.shape===3)shape='<path d="M20 36 5 21C-3 8 12 0 20 11 28 0 43 8 35 21Z"/>';
  if(item?.shape===1||item?.shape===2)shape+='<ellipse cx="12" cy="9" rx="4" ry="8"/><ellipse cx="28" cy="9" rx="4" ry="8"/>';
  const face=k>=8?'<g fill="#28314b"><circle cx="14" cy="21" r="1.6"/><circle cx="26" cy="21" r="1.6"/><path fill="none" stroke="#28314b" d="M18 25q2 3 4 0"/></g>':'';
  const id='shine'+k+(item?custom.indexOf(item):'');
  return '<svg viewBox="0 0 40 40"><defs><radialGradient id="'+id+'" cx=".34" cy=".25" r=".86"><stop stop-color="#fff"/><stop offset=".43" stop-color="'+tone+'"/><stop offset=".62" stop-color="'+(k===0?'#8295aa':tone)+'"/><stop offset=".77" stop-color="'+(k===0?'#fff':tone)+'"/><stop offset="1" stop-color="#293a53" stop-opacity=".48"/></radialGradient></defs><g fill="url(#'+id+')" stroke="#fff" stroke-width=".6">'+shape+'</g>'+face+'</svg>';
}
function populate(){
  tray.replaceChildren();
  [...SKIN.slice(0,11),...custom.map(d=>d.name)].forEach((name,i)=>{
    const item=i<11?null:custom[i-11],k=item?11:i;
    const b=el('button','',tray);b.type='button';b.setAttribute('aria-label',name);
    b.setAttribute('aria-pressed',String(skin===k&&(!item||dy.name===name)));
    el('span','chip',b).innerHTML=icon(k,item);
    on(b,'pointerdown',e=>{const a=b.getBoundingClientRect();bump();label(name,a.x+22,a.y+12)});
    on(b,'click',()=>{
      if(item)dy=item;
      skin=k;paintMaterial();shock=.42;vw+=3;change('');
      cv.animate([{opacity:.64,filter:'blur(2px)'},{opacity:1,filter:'none'}],{duration:220,easing:'ease-out'});
    })
  });
}
async function loadSkins(){
  populate();
  try{
    if(!cfg.api)return;const {list}=await call('/diy');
    if(!Array.isArray(list)||closed)return;
    custom=list.filter(d=>d&&typeof d.name==='string'&&Number.isInteger(d.shape)&&d.shape>=0&&d.shape<=6&&/^#[a-f0-9]{6}$/i.test(d.col)).slice(0,8);
    if(mode==='skins'&&custom.length)populate();
  }catch(_){}
}
on(tray,'scroll',bump);
on(document,'pointerdown',e=>{
  if(!mode||sending)return;
  const path=e.composedPath();
  if(path.includes(form)||path.includes(tray)||beads.some(b=>path.includes(b)))return;
  change('');
},true);
on(document,'keydown',e=>{if(e.key==='Escape'&&mode)change('')});
on(form,'keydown',e=>{e.stopPropagation();if(e.isComposing||e.keyCode===229)return;if(e.key==='Escape')change('')});
if(window.visualViewport)for(const type of ['resize','scroll'])on(window.visualViewport,type,positionInput);
let until=0,queue=[],speaking=0,nonce='',sentText='',sending=false;
const seen=new Set();
function showReply(){
  if(speaking||!queue.length||closed||sending)return;
  const line=queue.shift(),ms=Math.min(6500,1800+line.length*110);
  captionWord(line,ms);speaking=setTimeout(()=>{speaking=0;showReply()},ms+410);
}
function reply(m){
  if(!until||Date.now()>until||closed||blocked()||!m||typeof m.text!=='string'||!m.text.trim()||/^\s*[（(]?\s*OS(?:\s*[:：]|\b)/i.test(m.text))return;
  if(m.mid==null||seen.has(m.mid))return;
  seen.add(m.mid);const chars=Array.from(m.text);
  for(let i=0;i<chars.length&&queue.length<24;i+=40)queue.push(chars.slice(i,i+40).join(''));
  showReply();
}
on(form,'submit',async e=>{
  e.preventDefault();e.stopPropagation();
  const text=input.value.trim();
  if(!text||sending||closed||mode!=='edit')return;
  if(!nonce||text!==sentText){sentText=text;nonce='hand-'+randomId()}
  sending=submit.disabled=input.readOnly=true;error.style.opacity='0';
  const before=until;until=Date.now()+180000;submitTime=performance.now();
  try{
    if(cfg.api)await call('/send',{text,nonce});
    else queue.push('本地试玩 · 消息没有发送');
    await new Promise(resolve=>setTimeout(resolve,Math.max(0,370-performance.now()+submitTime)));
    if(closed)return;
    input.value='';nonce='';change('');
  }catch(err){
    until=before;if(closed)return;
    if(mode!=='edit')return;
    error.textContent='未确认发送 · 原文保留，点水滴重试';error.style.opacity=1;
    fadeTimer=setTimeout(()=>{error.style.opacity=0},4000);
  }finally{
    sending=submit.disabled=input.readOnly=false;
    fastUntil=performance.now()+780;
    if(!closed)setTimeout(showReply,460);
  }
});
positionInput();paintMaterial();

function controls(now,dt){
  const amount=Math.min(.05,dt||.016);
  pullAxis(flower,mode==='menu'?1:0,amount,mode==='menu'?.9:.45,mode==='menu'?1:.8);
  pullAxis(sheet,mode==='edit'&&flower.x<.45?1:0,amount,.45,.86);
  pullAxis(rack,mode==='skins'&&flower.x<.55?1:0,amount);
  pullAxis(pop,caption&&now<caption.until?1:0,amount,.45,.8);
  pullAxis(sink,sending?1:0,amount,.45,.86);
  const p=back(tip.x,tip.y),open=limit(flower.x,0,1);
  const facing=Math.atan2(h/2-p.y,w/2-p.x);
  const distance=Math.max(66,Math.min(94,w*.23));
  for(let i=0;i<3;i++){
    const b=beads[i],f=limit((open-i*.055)/(1-i*.055),0,1);
    const a=facing+(i-1)*.86-Math.PI*(1-f);
    const x=limit(p.x+distance*f*Math.cos(a),27,w-27),y=limit(p.y+distance*f*Math.sin(a),topInset,h-40);
    b.style.transform='translate('+x+'px,'+y+'px) scale('+Math.max(.001,f)+')';
    b.style.opacity=String(Math.min(1,f*3));b.style.pointerEvents=mode==='menu'&&f>.65?'auto':'none';
    b.tabIndex=mode==='menu'?0:-1;
    const dx=x-p.x,dy=y-p.y,d=Math.hypot(dx,dy)||1;
    const nx=-dy/d,ny=dx/d,thickness=Math.max(0,1-f/.86);
    const X=(x+p.x)/2,Y=(y+p.y)/2;
    const q=17*thickness,k=12*f;
    ties[i].setAttribute('d',thickness&&f>0?'M'+(p.x+nx*q)+' '+(p.y+ny*q)+' Q'+(X-nx*k)+' '+(Y-ny*k)+' '+(x+nx*q)+' '+(y+ny*q)+' L'+(x-nx*q)+' '+(y-ny*q)+' Q'+(X+nx*k)+' '+(Y+ny*k)+' '+(p.x-nx*q)+' '+(p.y-ny*q)+'Z':'');
    ties[i].style.fill='var(--tint)';ties[i].style.opacity=String(thickness*.9);
  }
  const f=limit(sheet.x,0,1),row=limit(rack.x,0,1);
  cv.style.opacity=String(1-limit(f*1.85,0,1));
  hit.style.pointerEvents=mode==='edit'||mode==='skins'?'none':hit.style.pointerEvents;
  const dx=editorX+editorWidth/2-p.x,dy=editorY+28-p.y;
  form.style.transform='translate('+(p.x+dx*f-editorWidth/2)+'px,'+(p.y+dy*f-28)+'px) scale('+
    (.12+.88*f)+','+(.54+.46*f)+')';
  form.style.opacity=String(limit(f*3.1,0,1));form.style.pointerEvents=mode==='edit'?'auto':'none';
  form.inert=mode!=='edit';
  input.style.opacity=String(limit((f-.47)*2,0,1)*(1-limit(sink.x,0,1)));
  input.style.transform='translateY('+(sink.x*8)+'px) scale('+(1-.60*sink.x)+')';
  const above=p.y>h/2,ty=limit(p.y+(above?-117:53),topInset,h-106);
  tray.style.transform='translate('+((p.x-editorWidth/2)*(1-row)+editorX*row)+'px,'+((p.y-33)*(1-row)+ty*row)+'px) scale('+
    (.1+row*.9)+','+(.5+row*.5)+')';
  tray.style.opacity=String(row);tray.style.pointerEvents=mode==='skins'?'auto':'none';tray.inert=mode!=='skins';
  const growth=Math.max(.002,pop.x);
  bubble.style.opacity=String(Math.min(1,growth*2)*(1-f));
  bubble.style.transform='scale('+growth+','+Math.sqrt(growth)+')';
  if(caption&&now>=caption.until&&growth<.02)M.style.opacity='0';
}

const word=captionWord;
    function command(c) {
      clearTimeout(wt);
      if (c.do === '来') {
        clearTimeout(upT);
        owner = null;
        finger = null;
        const choices = SIDE.slice(1).filter((x) => x !== priorSide);
        const at = SIDE.includes(c.at) && c.at ? c.at : choices[Math.floor(Math.random() * choices.length)];
        priorSide = at;
        c = { ...c, at };
      }
      if (c.do === '走' && S === 'hold') {
        dispose();
        return;
      }
      obey(c);paintMaterial();
      endAt = performance.now() + 75000;
    }
    function dispose() {
      if (closed) return;
      if (upT && acc.grabs) {
        const b = all();
        zero();
        post('up', b).catch(() => {});
      }
      closed = true;
      controller.abort();input.blur();[quietTimer,capTimer,fadeTimer,tipTimer].forEach(clearTimeout);
      cancelAnimationFrame(raf);
      clearTimeout(upT);
      clearTimeout(mt);
      clearTimeout(wt);
      clearTimeout(speaking);
      host.remove();
      current = null;
      gl.getExtension('WEBGL_lose_context')?.loseContext();
    }
    function bounds(B, n) {
      let l = w,
        r = 0,
        t = h,
        b = 0;
      for (let i = 0; i < n; i++) {
        const p = back(B[i * 4], B[i * 4 + 1]),
          m = B[i * 4 + 2] * Math.max(1, B[i * 4 + 3]) + 75;
        l = Math.min(l, p.x - m);
        r = Math.max(r, p.x + m);
        t = Math.min(t, p.y - m);
        b = Math.max(b, p.y + m);
      }
      const x = Math.max(0, Math.floor(l * q)),
        y = Math.max(0, Math.floor((h - b) * q));
      gl.enable(gl.SCISSOR_TEST);
      gl.scissor(
        x,
        y,
        Math.max(0, Math.min(cv.width, Math.ceil(r * q)) - x),
        Math.max(0, Math.min(cv.height, Math.ceil((h - t) * q)) - y),
      );
    }
    const topInset = Math.max(36, parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--sysbar-top')) || 0);
    function run(now) {
      if (closed) return;
      if (now >= guardAt) {
        guardAt = now + 100;
        if ((S !== 'pose' && (!on_ || blocked())) || !host.isConnected) {
          dispose();
          return;
        }
      }
      if(mode||speaking||sending) endAt = Math.max(endAt, now + 10000);
      if (now > endAt && S !== 'hold') {
        dispose();
        return;
      }
      raf = requestAnimationFrame(run);
      const gap = !mode&&!sending&&coast(now) ? 78 : 0;
      if (now - last < gap) return;
      const d = Math.min(0.1, (now - last) / 1000 || 0.016);
      last = now;
      const parts = Math.max(2, Math.ceil(d / 0.012));
      for (let i = 0; i < parts; i++) step(d / parts);
      if (S === 'off') {
        dispose();
        return;
      }
      draw(now);
      follow(now);
      const p = back(tip.x, tip.y),
        radius = owner !== null ? 130 : Math.min(44, Math.max(24, R * (cute() ? 1.3 : 1) + (paw() ? 13 : 3)));
      controls(now,d);
      hit.style.cssText =
        'width:' +
        2 * radius +
        'px;height:' +
        2 * radius +
        'px;transform:translate(' +
        (p.x - radius) +
        'px,' +
        (p.y - radius) +
        'px);pointer-events:' +
        (mode!=='skins'&&mode!=='edit'&&(owner !== null ||
        (['in', 'wait', 'cling', 'sulk', 'fling'].includes(S) &&
          p.x - radius >= 30 &&
          p.x + radius <= w - 30 &&
          p.y - radius >= topInset &&
          p.y + radius <= h - 36))
          ? 'auto'
          : 'none');
    }
    on(hit, 'pointerdown', (e) => {
      e.preventDefault();
      e.stopPropagation();
      if (owner !== null) {
        if (S === 'hold' && P2 === null && e.pointerId !== owner) {
          two(e, 0);
          try {
            hit.setPointerCapture(e.pointerId);
          } catch (_) {}
        }
        return;
      }
      if (!e.isPrimary || e.button !== 0 || blocked()) return;
      try {
        hit.setPointerCapture(e.pointerId);
      } catch (_) {
        return;
      }
      owner = e.pointerId;
      press(e, true);
      met = true;
      idle = 0;
      toldHold = false;
      clearTimeout(upT);
      sum = { held: 0, rub: 0, far: 0, grabs: sum.grabs + 1 };
      sp = rub = held = still = 0;
      S = 'hold';
      finger = turn(e.clientX, e.clientY);
      from = { ...finger };
      pf = { ...finger };
      if (!paw())
        L.forEach((o) => {
          o.x = tip.x;
          o.y = tip.y;
          o.vx = o.vy = 0;
        });
    });
    on(hit, 'pointermove', (e) => {
      if (two(e, 1)) {
        e.stopPropagation();
        return;
      }
      if (owner !== e.pointerId || S !== 'hold') return;
      e.stopPropagation();
      press(e);
      finger = turn(e.clientX, e.clientY);
      sum.far = Math.max(sum.far, Math.hypot(finger.x - from.x, finger.y - from.y));
    });
    on(hit, 'pointerup', (e) => {
      if (two(e, 2)) {
        e.stopPropagation();
        return;
      }
      if (owner !== e.pointerId) return;
      e.stopPropagation();
      owner = null;
      finger = null;
      P2 = null;
      pz = 1;
      if (S !== 'hold') return;
      fastUntil = performance.now() + 1000;
      if(knock(e)){clearTimeout(upT);upT=0;S='wait';t0=2.4;banked=true;idle=still=0;change('menu');late();return}
      const flew = toss(e);
      all();
      S = 'wait';
      t0 = 2.4;
      idle = 0;
      endAt = performance.now() + 75000;
      fire('up');
      if (flew) S = 'fling';
      else redock({ x: e.clientX, y: e.clientY });
      late();
    });
    for (const event of ['pointercancel', 'lostpointercapture'])
      on(hit, event, (e) => {
        if (two(e, 2) || owner !== e.pointerId) return;
        owner = null;
        finger = null;
        P2 = null;
        pz = 1;
        tapAt = -Infinity;
        if (S === 'hold') {
          redock();
          S = 'wait';
          t0 = 2.4;
          idle = 0;
          sp = 0;
          banked = true;
          late();
          sum.grabs = Math.max(0, sum.grabs - 1);
        }
      });
    for (const type of ['click', 'contextmenu', 'touchstart', 'touchmove', 'touchend'])
      on(hit, type, (e) => {
        e.stopPropagation();
        if (type === 'contextmenu') e.preventDefault();
      });
    for (const type of ['visibilitychange', 'fullscreenchange', 'focusin'])
      on(document, type, () => {
        if (S !== 'pose' && blocked()) dispose();
      });
    on(window, 'pagehide', dispose);
    on(window, 'resize', () => {
      if (innerWidth !== w) dispose();
      else {
        h = innerHeight;
        cv.height = Math.round(h * q);
        gl.viewport(0, 0, cv.width, cv.height);
        local();
        positionInput();
      }
    });
    on(cv, 'webglcontextlost', dispose);controls(performance.now(),.016);
    raf = requestAnimationFrame(run);
    /* 捏形象时摆在中间给她看 */
    function pose(d) {
      if (S !== 'pose') {
        go('右', '捏');
        S = 'pose';
        tip = { x: lw / 2, y: lh * 0.27, vx: 0, vy: 0 };
        L.forEach((o) => {
          o.x = tip.x;
          o.y = tip.y;
        });
      }
      dy = { ...d };
      endAt = Infinity;
    }
    return { command, dispose, reply, pose };
  }
})();
