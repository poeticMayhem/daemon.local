import fs from 'node:fs/promises';
import path from 'node:path';
import {createHash} from 'node:crypto';
const root='dist';
for(const dir of ['standard_fonts','cmaps'])await fs.cp('node_modules/pdfjs-dist/'+dir,path.join(root,'pdf-res',dir),{recursive:true});
async function walk(d){const out=[];for(const e of await fs.readdir(d,{withFileTypes:true})){const p=path.join(d,e.name);if(e.isDirectory())out.push(...await walk(p));else if(!e.name.endsWith('.map')&&e.name!=='sw.js')out.push(p);} return out.sort();}
const files=await walk(root);const hash=createHash('sha256');for(const f of files)hash.update(await fs.readFile(f));const version=hash.digest('hex').slice(0,16);const assets=files.map(f=>'./'+path.relative(root,f).split(path.sep).join('/'));
const sw=`const NAME='daemon-local-web-${version}';const ASSETS=${JSON.stringify(assets)};
self.addEventListener('install',e=>e.waitUntil(caches.open(NAME).then(c=>c.addAll(ASSETS)).then(()=>self.skipWaiting())));
self.addEventListener('activate',e=>e.waitUntil(caches.keys().then(keys=>Promise.all(keys.filter(k=>k.startsWith('daemon-local-web-')&&k!==NAME).map(k=>caches.delete(k)))).then(()=>self.clients.claim())));
self.addEventListener('fetch',e=>{const u=new URL(e.request.url);if(u.origin!==self.location.origin||e.request.method!=='GET')return;
e.respondWith(caches.open(NAME).then(async c=>{if(e.request.mode==='navigate'){const shell=await c.match('./index.html');if(shell)return shell;}
const hit=await c.match(e.request);if(hit)return hit;return fetch(e.request); }));});
`;await fs.writeFile(path.join(root,'sw.js'),sw);console.log('Offline precache:',assets.length,'files',version);
