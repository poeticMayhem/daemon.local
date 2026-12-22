export const MiB=1024*1024;
export async function detectDevice(nav=globalThis.navigator, env=globalThis) {
  const cores=Number(nav?.hardwareConcurrency)||1;
  const memoryGiB=Number(nav?.deviceMemory)||null;
  let gpu=false;
  try {gpu=!!(await nav?.gpu?.requestAdapter?.());} catch {}
  let estimate={};try{estimate=await nav?.storage?.estimate?.()||{};}catch{}
  const wasm=typeof env.WebAssembly==='object' && typeof env.Worker==='function';
  const multithread=!!env.crossOriginIsolated && typeof env.SharedArrayBuffer==='function' && cores>1;
  return {cores,memoryGiB,gpu,wasm,multithread,threads:multithread?Math.max(1,Math.min(4,Math.floor(cores/2))):1,
    quota:Number(estimate.quota)||null,usage:Number(estimate.usage)||0,online:nav?.onLine!==false};
}
export function planModel(profile,bytes,requested=2048,mode='auto') {
  const safeContexts=[512,1024,2048,4096];
  const ctx=safeContexts.includes(requested)?requested:2048;
  const threads=profile.multithread?Math.max(1,Math.min(4,profile.threads||1)):1;
  const gpu=mode!=='cpu'&&profile.gpu;
  if(!profile.wasm)return {allowed:false,reason:'This browser cannot run the local WebAssembly engine.',threads,ctx,gpu};
  if(!Number.isSafeInteger(bytes)||bytes<24)return {allowed:false,reason:'Choose a valid GGUF file.',threads,ctx,gpu};
  if(bytes>3.5*1024**3)return {allowed:false,reason:'This sprint limits imports to 3.5 GiB. Choose a smaller, quantized model.',threads,ctx,gpu};
  const memory=profile.memoryGiB?profile.memoryGiB*1024**3:null;
  // deviceMemory is coarse total RAM, not a measurement of currently free RAM.
  const estimate=bytes*1.35+Math.max(256*MiB,ctx*128*1024);
  if(memory&&estimate>memory*.65)return {allowed:false,reason:'Estimated footprint exceeds the conservative browser RAM budget. Use a smaller model or context.',threads,ctx,gpu,estimate};
  if(!memory&&bytes>1.6*1024**3)return {allowed:false,reason:'RAM is not reported by this browser. Use a smaller model until this device is qualified.',threads,ctx,gpu,estimate};
  return {allowed:true,reason:memory?'Estimate only; confirm fit with a local load and test.':'RAM not reported; model support must be confirmed by a local test.',
    threads,ctx,gpu,estimate,cacheFits:!profile.quota||profile.quota-profile.usage>bytes+32*MiB};
}
export function checkHeader(bytes) {return bytes.length>=8&&bytes[0]===71&&bytes[1]===71&&bytes[2]===85&&bytes[3]===70&&[2,3].includes(new DataView(bytes.buffer,bytes.byteOffset,bytes.byteLength).getUint32(4,true));}
export const fmtBytes=n=>n>=1024**3?(n/1024**3).toFixed(2)+' GiB':Math.round(n/MiB)+' MiB';
export function countingCorrect(s){return String(s).trim().split(',').map(x=>x.trim()).join(',')===Array.from({length:15},(_,i)=>i+1).join(',');}
export function cleanMessages(list){return Array.isArray(list)?list.filter(x=>x&&['user','assistant'].includes(x.role)&&typeof x.content==='string').slice(-100).map(x=>({role:x.role,content:x.content.slice(0,24000),...(Array.isArray(x.sources)?{sources:x.sources.slice(0,4).filter(s=>s&&typeof s.filename==="string"&&typeof s.excerpt==="string").map(s=>({sourceIndex:Number(s.sourceIndex)||1,filename:s.filename.slice(0,160),section:String(s.section||"").slice(0,120),excerpt:s.excerpt.slice(0,2600)}))}:{})})):[];}
export function cleanBackup(data) {
  if(!data||data.format!=='daemon.local.web.v1'||!Array.isArray(data.chats)||!Array.isArray(data.notes))throw new Error('Not a Dæmon.Local web backup.');
  const chats=data.chats.slice(0,100).map(c=>({id:crypto.randomUUID(),title:String(c?.title||'New chat').slice(0,80),messages:cleanMessages(c?.messages)}));
  const notes=data.notes.slice(0,200).map(n=>({id:crypto.randomUUID(),text:String(n?.text||'').slice(0,8000)})).filter(n=>n.text.trim());
  let total=0;const docs=(Array.isArray(data.docs)?data.docs:[]).slice(0,32).filter(d=>d&&typeof d.name==="string"&&typeof d.text==="string"&&/\.(txt|md|markdown)$/i.test(d.name)&&d.text.trim()&&!d.text.includes("\0")&&d.text.length<=2000000).filter(d=>(total+=d.text.length)<=4000000).map(d=>({id:crypto.randomUUID(),name:d.name.slice(0,160),text:d.text}));
  return {chats,notes,docs};
}
