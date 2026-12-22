const STATE_KEY='daemon.local.web.state.v1';
const CACHE='daemon-local-model-v1';
const FOLDER='daemon-local-model-v1';
const META='model.json';
const url=(name)=>new URL('./__daemon_local_model__/'+encodeURIComponent(name),location.href).href;
async function opfsFolder(create=false){if(!navigator.storage?.getDirectory)throw Error('OPFS unavailable');const root=await navigator.storage.getDirectory();return root.getDirectoryHandle(FOLDER,{create});}
async function readOpfs(){
 const folder=await opfsFolder();const meta=JSON.parse(await (await (await folder.getFileHandle(META)).getFile()).text());const blob=await (await folder.getFileHandle(meta.id)).getFile();
 if(blob.size!==meta.bytes)throw Error('Cached model incomplete');return {...meta,blob};
}
async function writeOpfs(model){
 const folder=await opfsFolder(true);let prior;try{prior=JSON.parse(await (await (await folder.getFileHandle(META)).getFile()).text())}catch{}
 const id=crypto.randomUUID()+'.gguf';
 try{
  const file=await folder.getFileHandle(id,{create:true});const target=await file.createWritable();try{for(let offset=0;offset<model.bytes;offset+=8*1024*1024){const block=await model.blob.slice(offset,offset+8*1024*1024).arrayBuffer();await target.write(block);}await target.close();}catch(e){await target.abort().catch(()=>{});throw e;}
  const saved=await file.getFile();if(saved.size!==model.bytes)throw Error('Incomplete file write');
  const meta={id,name:model.name,bytes:model.bytes};const mf=await folder.getFileHandle(META,{create:true});const writer=await mf.createWritable();await writer.write(JSON.stringify(meta));await writer.close();
  if(prior?.id&&prior.id!==id)try{await folder.removeEntry(prior.id)}catch{}
 }catch(e){try{await folder.removeEntry(id)}catch{}throw e}
}
async function readCache(){
 const cache=await caches.open(CACHE),resp=await cache.match(url(META));if(!resp)return null;
 const meta=await resp.json();const stored=await cache.match(url(meta.id));if(!stored)throw Error('Cached model missing');
 const blob=await stored.blob();if(blob.size!==meta.bytes)throw Error('Cached model incomplete');return {...meta,blob};
}
async function writeCache(model){
 const cache=await caches.open(CACHE);let prior;try{prior=await (await cache.match(url(META)))?.json()}catch{}
 const id=crypto.randomUUID()+'.gguf';const meta={id,name:model.name,bytes:model.bytes};
 try{await cache.put(url(id),new Response(model.blob.stream(),{headers:{'Content-Type':'application/octet-stream','Content-Length':String(model.bytes)}}));
 const check=await cache.match(url(id));if(!check)throw Error('Model cache missing');
 await cache.put(url(META),new Response(JSON.stringify(meta),{headers:{'Content-Type':'application/json'}}));
 if(prior?.id&&prior.id!==id)await cache.delete(url(prior.id));
 }catch(e){await cache.delete(url(id)).catch(()=>{});throw e;}
}
const DB='daemon-local-model-chunks-v1';
function dbOpen(){return new Promise((resolve,reject)=>{const r=indexedDB.open(DB,1);r.onupgradeneeded=()=>r.result.createObjectStore('parts');r.onsuccess=()=>resolve(r.result);r.onerror=()=>reject(r.error);});}
async function dbRead(db,key){return new Promise((resolve,reject)=>{const r=db.transaction('parts').objectStore('parts').get(key);r.onsuccess=()=>resolve(r.result);r.onerror=()=>reject(r.error);});}
async function dbPut(db,key,value){return new Promise((resolve,reject)=>{const tx=db.transaction('parts','readwrite');tx.objectStore('parts').put(value,key);tx.oncomplete=()=>resolve();tx.onerror=()=>reject(tx.error);tx.onabort=()=>reject(tx.error||Error('Storage transaction aborted'));});}
async function dbClear(db,keys){return new Promise((resolve,reject)=>{const tx=db.transaction('parts','readwrite'),store=tx.objectStore('parts');if(keys)for(const k of keys)store.delete(k);else store.clear();tx.oncomplete=()=>resolve();tx.onerror=()=>reject(tx.error);tx.onabort=()=>reject(tx.error||Error('Storage transaction aborted'));});}
async function readChunks(){const db=await dbOpen();try{const meta=await dbRead(db,META);if(!meta)return null;const parts=[];for(let i=0;i<meta.count;i++){const part=await dbRead(db,meta.id+':'+i);if(!(part instanceof ArrayBuffer))throw Error('Missing model block');parts.push(part);}const blob=new Blob(parts);if(blob.size!==meta.bytes)throw Error('Incomplete model cache');return {...meta,blob};}finally{db.close();}}
async function writeChunks(model){const db=await dbOpen();const id=crypto.randomUUID(),keys=[];try{const prior=await dbRead(db,META);for(let offset=0;offset<model.bytes;offset+=8*1024*1024){const key=id+':'+keys.length;const block=await model.blob.slice(offset,offset+8*1024*1024).arrayBuffer();await dbPut(db,key,block);keys.push(key);}await dbPut(db,META,{id,count:keys.length,name:model.name,bytes:model.bytes});if(prior)await dbClear(db,Array.from({length:prior.count},(_,i)=>prior.id+':'+i)).catch(()=>{});}catch(e){await dbClear(db,keys).catch(()=>{});throw e;}finally{db.close();}}
async function clearChunks(){const db=await dbOpen();try{await dbClear(db)}finally{db.close()}}
async function clearOpfs(){try{const root=await navigator.storage.getDirectory();await root.removeEntry(FOLDER,{recursive:true});}catch(e){if(e?.name!=='NotFoundError'&&navigator.storage?.getDirectory)throw e;}}
export async function readModel(){for(const read of [readOpfs,readChunks,readCache])try{const model=await read();if(model)return model;}catch{}return null;}
export async function saveModel(model){
 let errors=[];for(const [write,clear,name] of [[writeOpfs,[clearChunks,()=>caches.delete(CACHE)],'OPFS'],[writeChunks,[clearOpfs,()=>caches.delete(CACHE)],'IndexedDB chunks'],[writeCache,[clearOpfs,clearChunks],'Cache Storage']]){try{await write(model);for(const del of clear)await del().catch(()=>{});return name;}catch(e){errors.push(name+': '+(e.message||e.name));}}throw Error(errors.join('; '));
}
export async function deleteModel(){const failures=[];for(const clear of [clearOpfs,clearChunks,()=>caches.delete(CACHE)])try{await clear()}catch(e){failures.push(e);}if(failures.length)throw failures[0];}
export const initialState=()=>({chats:[{id:crypto.randomUUID(),title:'New chat',messages:[]}],notes:[],docs:[],active:null,theme:'dark',ctx:2048,mode:'auto',vaultScope:'',grounded:false});
export function readState(){try{const s=JSON.parse(localStorage.getItem(STATE_KEY)||'null');if(s&&Array.isArray(s.chats)&&Array.isArray(s.notes))return {...initialState(),...s};}catch{}return initialState();}
export function writeState(state){localStorage.setItem(STATE_KEY,JSON.stringify(state));}
export function makeBackup(state){return {format:'daemon.local.web.v1',date:new Date().toISOString(),chats:state.chats,notes:state.notes,docs:state.docs};}
