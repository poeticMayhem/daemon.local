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
// Backups must restore all valid records, or fail before changing the workspace.
const validRecord=x=>x!==null&&typeof x==='object'&&!Array.isArray(x);
function requireField(ok,message){if(!ok)throw new Error('Backup not restored: '+message);}
function safeSource(s,docIds){
  requireField(validRecord(s)&&Number.isInteger(s.sourceIndex)&&s.sourceIndex>0&&typeof s.filename==='string'&&typeof s.excerpt==='string','invalid source citation.');
  requireField(s.section==null||typeof s.section==='string','invalid source section.');
  return {sourceIndex:s.sourceIndex,filename:s.filename,section:s.section??'',excerpt:s.excerpt,
    ...(typeof s.documentId==='string'?{documentId:docIds.get(s.documentId)||s.documentId}:{}),
    ...(Number.isInteger(s.chunkIndex)?{chunkIndex:s.chunkIndex}:{})};
}
export function cleanMessages(list,docIds=new Map()){
  requireField(Array.isArray(list),'missing messages.');
  return list.map(m=>{
    requireField(validRecord(m)&&['user','assistant'].includes(m.role)&&typeof m.content==='string','invalid message.');
    requireField(m.sources===undefined||Array.isArray(m.sources),'invalid message sources.');
    return {role:m.role,content:m.content,...(m.sources===undefined?{}:{sources:m.sources.map(s=>safeSource(s,docIds))})};
  });
}
export function cleanBackup(data) {
  requireField(validRecord(data)&&data.format==='daemon.local.web.v1'&&Array.isArray(data.chats)&&Array.isArray(data.notes)&&(data.docs===undefined||Array.isArray(data.docs)),'not a Dæmon.Local web backup.');
  const docIds=new Map(),docs=(data.docs||[]).map(d=>{
    requireField(validRecord(d)&&typeof d.name==='string'&&typeof d.text==='string'&&d.text.trim()&&!d.text.includes('\0')&&d.text.length<=2000000,'invalid vault document.');
    const id=crypto.randomUUID();if(typeof d.id==='string')docIds.set(d.id,id);
    return {id,name:d.name,text:d.text,collection:typeof d.collection==="string"?d.collection.slice(0,48):"General",kind:d.kind==="pdf"?"pdf":"text"};
  });
  const chats=data.chats.map(c=>{
    requireField(validRecord(c)&&typeof c.title==='string','invalid conversation title.');
    return {id:crypto.randomUUID(),title:c.title,messages:cleanMessages(c.messages,docIds)};
  });
  const notes=data.notes.map(n=>{
    requireField(validRecord(n)&&typeof n.text==='string'&&n.text.trim(),'invalid note.');
    return {id:crypto.randomUUID(),text:n.text,remembered:n.remembered===true};
  });
  return {chats,notes,docs};
}
export function prepareRestore(state,backup){
  const imported=cleanBackup(backup),docs=[...(state.docs||[]),...imported.docs];
  requireField(docs.length<=32,'the combined vault exceeds 32 documents. Remove documents or restore into an empty workspace.');
  requireField(docs.reduce((n,d)=>n+d.text.length,0)<=4000000,'the combined vault exceeds 4 million characters.');
  return {state:{...state,chats:[...state.chats,...imported.chats],notes:[...state.notes,...imported.notes],docs},
    counts:{chats:imported.chats.length,notes:imported.notes.length,docs:imported.docs.length,messages:imported.chats.reduce((n,c)=>n+c.messages.length,0)}};
}
