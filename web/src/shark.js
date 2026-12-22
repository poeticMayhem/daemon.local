// Mobile SharkField/Simulation adaptation; Blorple MIT, see THIRD_PARTY_NOTICES.md.
const clamp=(x,a,b)=>Math.min(b,Math.max(a,x)), TAU=Math.PI*2;
const RAMP=".,:;~!/|(){}[]?1750dSX%968W#@", BAYER=[0,8,2,10,12,4,14,6,3,11,1,9,15,7,13,5];
function rng(seed){return ()=>{let t=seed=(seed+0x6D2B79F5)|0;t=Math.imul(t^(t>>>15),t|1);t^=t+Math.imul(t^(t>>>7),t|61);return ((t^(t>>>14))>>>0)/4294967296;}}
function tri(x,y,...v){let minD=Infinity,neg=false,pos=false;for(let i=0;i<6;i+=2){let ax=v[i],ay=v[i+1],ex=v[(i+2)%6]-ax,ey=v[(i+3)%6]-ay,dx=x-ax,dy=y-ay,t=clamp((dx*ex+dy*ey)/(ex*ex+ey*ey),0,1),cross=ex*dy-ey*dx;neg||=cross<0;pos||=cross>0;minD=Math.min(minD,Math.hypot(dx-t*ex,dy-t*ey));}return neg&&pos?minD:-minD;}
function sdf(u,v){let p=clamp((u+.94)/1.92,0,1),half=p<.27?(p/.27)**.56*.24:.24*Math.max(0,1-(p-.27)/.73)**1.35+.034,d=Math.abs(v)-half;
 if(u<-.94)d=Math.hypot(u+.94,Math.max(0,Math.abs(v)-.02))-.02;
 if(u>.98)d=Math.hypot(u-.98,Math.max(0,Math.abs(v)-.03))-.03;
 return Math.min(d,tri(u,v,-.42,.13,.08,.72,.11,.10),tri(u,v,-.42,-.13,.08,-.72,.11,-.10),tri(u,v,.22,.07,.46,.30,.48,.05),tri(u,v,.22,-.07,.46,-.30,.48,-.05),tri(u,v,.85,.02,1.28,.36,1.08,0),tri(u,v,.87,-.02,1.18,-.24,1.05,0));}
export function sampleShark(){const rand=rng(505),pts=[];for(let i=0;i<130000&&pts.length<1280;i++){let u=-1+rand()*2.34,v=(rand()*2-1)*.75,d=sdf(u,v);if(d<=.013)pts.push([u,v,clamp((-d+.02)/.2,.42,1.28)]);}return pts;}
const points=sampleShark();
export function mountShark(canvas,theme){
 const c=canvas.getContext('2d');if(!c)return ()=>{};let w=0,h=0,x=0,y=0,heading=-2.85,turn=0,speed=32,phase=0,time=0,frame=0,last=0,goal=null,wander=0,burst=0,ripples=[],bubbles=[],field=new Float32Array(0),cols=0,rows=0,cell=7;
 const random=rng(5058),reduced=matchMedia('(prefers-reduced-motion: reduce)');
 function size(){let b=canvas.getBoundingClientRect(),nw=b.width,nh=b.height;if(nw<1||nh<1)return false;if(nw!==w||nh!==h){const dpr=Math.min(devicePixelRatio||1,2);x=w?x*nw/w:nw*.54;y=h?y*nh/h:nh*.43;w=nw;h=nh;canvas.width=Math.round(w*dpr);canvas.height=Math.round(h*dpr);c.setTransform(dpr,0,0,dpr,0,0);cell=w<260?5.7:7.5;cols=Math.ceil(w/cell);rows=Math.ceil(h/cell);field=new Float32Array(cols*rows);}return true;}
 function draw(dt){if(!size())return;const light=theme()==='light',scale=Math.min(w,h)*.32,pad=Math.min(w,h)*.23;
 time+=dt;burst=Math.max(0,burst-dt);wander-=dt;if(!goal||wander<0||Math.hypot(goal.x-x,goal.y-y)<23){goal={x:pad+random()*Math.max(1,w-pad*2),y:pad+random()*Math.max(1,h-pad*2)};wander=4+random()*4;}
 let desired=burst>0?heading:Math.atan2(goal.y-y,goal.x-x),sx=Math.cos(desired),sy=Math.sin(desired);if(x<pad)sx+=(pad-x)/pad*2.5;if(x>w-pad)sx-=(x-w+pad)/pad*2.5;if(y<pad)sy+=(pad-y)/pad*2.5;if(y>h-pad)sy-=(y-h+pad)/pad*2.5;
 let err=Math.atan2(sy,sx)-heading;err=Math.atan2(Math.sin(err),Math.cos(err));turn+=(clamp(err*3.2,-3.5,3.5)-turn)*(1-Math.exp(-7*dt));heading+=turn*dt;speed+=((burst>0?130:34+Math.sin(time*.7)*8)-speed)*(1-Math.exp(-3.5*dt));phase+=dt*(3.2+speed/60*3.2);x=clamp(x+Math.cos(heading)*speed*dt,12,w-12);y=clamp(y+Math.sin(heading)*speed*dt,12,h-12);
 c.clearRect(0,0,w,h);c.fillStyle=light?'#101010':'#e9e9e9';c.globalAlpha=.10;for(let i=0;i<70;i++){let px=((i*113.31)%w+time*(i%3-1)*1.2+w)%w,py=((i*69.73)%h+Math.sin(time*.4+i)*2+h)%h;c.fillRect(px,py,1,1);}
 field.fill(0);let a=heading+Math.PI,ca=Math.cos(a),sa=Math.sin(a);
 for(const [u,v,weight] of points){let bend=Math.sin(phase-u*2.9)*(.015+clamp((u+.96)/2.28,0,1)**1.8*.25)-turn*.13*u*u,lv=v+bend,gx=Math.floor((x+(u*ca-lv*sa)*scale)/cell),gy=Math.floor((y+(u*sa+lv*ca)*scale)/cell);if(gx<1||gx>=cols-1||gy<1||gy>=rows-1)continue;let j=gy*cols+gx;field[j]+=weight*.62;for(let k of [-1,1,-cols,cols])field[j+k]+=weight*.14;}
 c.font=cell*1.28+'px ui-monospace, monospace';c.textAlign='center';c.textBaseline='middle';
 for(let r=0;r<rows;r++)for(let col=0;col<cols;col++){let raw=field[r*cols+col];if(raw<.09)continue;let d=clamp(raw/1.32,0,1),px=(col+.5)*cell,py=(r+.5)*cell;c.globalAlpha=(d>.48?.88:.30+d*.65);c.fillStyle=light?'#202020':d>.76?'#f9f9f9':d>.48?'#bcbcbc':'#888888';if(light&&d>.52&&d>(BAYER[(r&3)*4+(col&3)]+.5)/16){let s=cell*(.42+d*.5);c.fillRect(px-s/2,py-s/2,s,s);}else c.fillText(RAMP[Math.min(RAMP.length-1,Math.floor(d*RAMP.length))],px,py);}
 c.fillStyle=light?'#444':'#ddd';for(let rp of ripples){rp.life-=dt*.95;rp.r+=(rp.max-rp.r)*(1-Math.exp(-4.2*dt));c.globalAlpha=Math.max(0,rp.life)*.5;for(let j=0;j<16;j++){let a=j/16*TAU+rp.r*.02;c.fillText(j%2?'o':'·',rp.x+Math.cos(a)*rp.r,rp.y+Math.sin(a)*rp.r);}}ripples=ripples.filter(r=>r.life>0);
 for(let b of bubbles){b.life-=dt*.8;b.x+=b.vx*dt;b.y+=b.vy*dt;c.globalAlpha=Math.max(0,b.life)*.6;c.fillText('·o°'[b.i%3],b.x,b.y);}bubbles=bubbles.filter(b=>b.life>0);c.globalAlpha=1;
 }
 function tick(t){frame=requestAnimationFrame(tick);if(document.hidden||reduced.matches||!canvas.isConnected){last=t;return;}if(t-last<33)return;draw(Math.min((t-last)/1000,.06));last=t;}
 function tap(e){if(reduced.matches)return;const r=canvas.getBoundingClientRect(),tx=e.clientX-r.left,ty=e.clientY-r.top,near=Math.hypot(tx-x,ty-y)<40;ripples.push({x:tx,y:ty,r:6,max:near?95:68,life:1});if(near){heading=Math.atan2(y-ty,x-tx);burst=.85;speed=140;for(let i=0;i<9;i++){let a=heading+Math.PI+(random()-.5)*1.25,s=20+random()*40;bubbles.push({x,y,vx:Math.cos(a)*s,vy:Math.sin(a)*s,life:1,i});}}else{goal={x:tx,y:ty};wander=3.2;speed=76;}}
 function repaint(){draw(0);}const ro=new ResizeObserver(repaint);ro.observe(canvas);reduced.addEventListener('change',repaint);canvas.addEventListener('pointerdown',tap);draw(0);frame=requestAnimationFrame(tick);
 return ()=>{cancelAnimationFrame(frame);ro.disconnect();canvas.removeEventListener('pointerdown',tap);reduced.removeEventListener('change',repaint);};
}
