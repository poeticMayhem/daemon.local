const DB='daemon-semantic-pack-v1';
function open(){return new Promise((resolve,reject)=>{const r=indexedDB.open(DB,1);r.onupgradeneeded=()=>r.result.createObjectStore('pack');r.onsuccess=()=>resolve(r.result);r.onerror=()=>reject(r.error);});}
async function op(mode,fn){const db=await open();try{return await new Promise((resolve,reject)=>{const t=db.transaction('pack',mode),r=fn(t.objectStore('pack'));t.oncomplete=()=>resolve(r.result);t.onerror=()=>reject(t.error);t.onabort=()=>reject(t.error||Error('Storage aborted'));});}finally{db.close();}}
export const readPack=()=>op('readonly',s=>s.get('minilm'));
export const savePack=pack=>op('readwrite',s=>s.put(pack,'minilm'));
export const deletePack=()=>op('readwrite',s=>s.delete('minilm'));
