import './style.css';
import {transform} from './utilities.js';
import {memoryBlock} from './memory.js';
import {mountShark} from './shark.js';
import {vaultPrompt,validateDocument,budgetSources,sanitizeCollection} from './vault.js';
import {getIndex,clearIndex} from './vault-index.js';
import {readPack,savePack,deletePack} from './semantic-storage.js';
import {detectDevice,planModel,checkHeader,fmtBytes,countingCorrect,prepareRestore} from './device.js';
import {readModel,saveModel,deleteModel,initialState,readState,writeState,makeBackup} from './storage.js';
import {LocalEngine,engineAssets} from './engine.js';
const app=document.querySelector('#app');
app.innerHTML=`
<div class="shell">
<aside id="sidebar" class="sidebar">
 <div class="brand"><span class="mark">//</span><div><strong>Dæmon.Local</strong><small>ON-DEVICE / WEB</small></div></div>
 <button id="new" class="new-chat"><span>＋</span> New conversation</button>
 <div class="section-label">WORKSPACE</div>
 <button class="nav selected" id="chatNav">Chat <span>↗</span></button><button class="nav" id="vaultNav">Vault <span id="vaultCount">0</span></button><button class="nav" id="notesNav">Private notes <span id="noteCount">0</span></button><button class="nav" id="toolsNav">Utilities <span>⌘</span></button>
 <div class="section-label history-label">CONVERSATIONS <span id="chatCount"></span></div>
 <input id="search" type="search" placeholder="Find a conversation" aria-label="Find a conversation" class="search">
 <div id="history" class="history"></div>
 <div class="sidebar-bottom"><div class="privacy-line"><span class="status-dot"></span> Your data stays here</div><button id="diagnostics" class="nav">Copy diagnostics <span>↗</span></button><button id="wipe" class="nav">Wipe local data <span>×</span></button><button id="backup" class="nav">Export backup <span>↓</span></button><button id="restore" class="nav">Import backup <span>↑</span></button><input type="file" accept=".json,application/json" id="backupFile" hidden></div>
</aside>
<div class="main">
<header class="top"><button id="menu" class="icon mobile" aria-label="Open workspace">☰</button><div class="top-title"><strong id="title">New conversation</strong><span id="connection">LOCAL SESSION</span></div><div class="top-actions"><button id="theme" class="icon" aria-label="Switch theme">◐</button><button id="models" class="pill">Model <span id="modelDot">○</span></button></div></header>
<section id="chatView" class="chat-view">
 <div class="model-strip"><div class="strip-icon">//</div><div><strong id="modelTitle">No model loaded</strong><small id="modelMeta">Import a GGUF to begin.</small></div><button id="modelOpen" class="text-button">Models →</button></div>
 <div id="messages" class="messages" aria-live="polite"></div>
 <div class="composer-zone"><div class="context-line"><span id="contextInfo">LOCAL CONTEXT / —</span><span id="generationInfo">IDLE</span></div><div class="scope-bar"><button id="groundedToggle" class="text-button" type="button" aria-pressed="false">◯ Grounded</button><select id="chatScope" aria-label="Knowledge collection"></select><button id="contextPreview" type="button" class="text-button">Inspect context ↗</button></div>
 <form id="composer" class="composer"><textarea id="prompt" placeholder="Choose a model to start…" aria-label="Message" rows="2" maxlength="24000"></textarea><button id="send" class="send" type="submit" disabled aria-label="Send">↑</button><button id="stop" class="send" type="button" hidden>■</button></form>
 <div id="feedback" class="feedback" role="status" aria-live="polite"></div>
 <div class="foot">NO CLOUD&nbsp; / &nbsp;NO ACCOUNT&nbsp; / &nbsp;JUST THIS BROWSER</div></div>
</section>
<section id="vaultView" class="notes-view vault-view" hidden>
<div class="section-label">VAULT 2.0 / PRIVATE KNOWLEDGE</div><h1>Your own<br>knowledge.</h1><p>Search your files with or without an AI model. Nothing is sent off this device.</p>
<div class="vault-summary"><div><strong id="vaultFiles">0</strong><span>DOCUMENTS</span></div><div><strong id="vaultCollections">0</strong><span>COLLECTIONS</span></div><div><strong id="vaultPassages">—</strong><span>PASSAGES</span></div></div>
<div class="vault-grid"><div class="panel"><div class="section-label">01 / COLLECTION</div><label for="vaultScope">Search scope</label><select id="vaultScope"></select><label for="importCollection">Import into</label><input id="importCollection" class="search" maxlength="48" value="General" placeholder="Collection name"><label class="solid file-label" for="vaultFile">Import document ＋</label><input id="vaultFile" type="file" accept=".txt,.md,.markdown,.pdf,.csv,.json,.jsonl,.log,.yaml,.yml,.xml,.html,.css,.js,.jsx,.ts,.tsx,.py,.kt,.java,.swift,.go,.rs,.c,.cpp,.h,.hpp,.sh,.sql,.toml,.ini" hidden><p class="muted">PDF text · code · CSV · notes. No OCR.</p><button id="sampleVault" class="text-button" type="button">Try a sample workspace →</button></div>
<div class="panel"><div class="section-label">02 / SEARCH MODE</div><strong id="searchMode">Keyword index</strong><p class="muted">Optional MiniLM embeddings boost meaning-based matches. No chat model needed. 128-passage safety limit.</p><label class="outline file-label" for="semanticFiles">Import MiniLM pack ＋</label><input id="semanticFiles" type="file" accept=".onnx,.txt" multiple hidden><button class="outline" id="enableSemantic" hidden>Enable cached embedding model</button><button id="disableSemantic" class="text-button" hidden>Use keyword only</button><button id="removeSemantic" class="text-button" hidden>Remove embedding pack</button><p id="semanticStatus" class="muted" role="status">Choose model_quantized.onnx and vocab.txt together from <a href="https://huggingface.co/Xenova/all-MiniLM-L6-v2/tree/751bff3" target="_blank" rel="noopener noreferrer">the supported model</a>.</p></div></div>
<div class="vault-search"><input id="vaultSearch" class="search" type="search" placeholder="Search passages, not just filenames"><button class="solid" id="vaultSearchButton">Search</button></div><p id="vaultStatus" class="muted" role="status"></p><div id="vaultHits"></div><div class="section-label vault-heading">LIBRARY / YOUR LOCAL FILES</div><div id="vaultList"></div></section><section id="notesView" class="notes-view" hidden><div class="section-label">LOCAL STORAGE / NOTES</div><h1>Things you<br>keep.</h1><p>Search, edit and export notes with or without a model. Mark a note as memory to include it in ordinary chats. Grounded mode excludes personal memory.</p><div class="notes-input"><textarea id="noteText" maxlength="8000" placeholder="Write a private note…"></textarea><button id="addNote" class="solid">Save note</button></div><input id="noteSearch" type="search" placeholder="Search private notes" class="search"><div id="notesList"></div></section>
<section id="toolsView" class="notes-view" hidden><div class="section-label">UTILITIES / ZERO INFERENCE</div><h1>Tools that<br>just work.</h1><p>Deterministic operations. No model, tokens, or server.</p><div class="panel"><label for="utilKind">Operation</label><select id="utilKind"><option value="calc">Calculator</option><option value="json">Format JSON</option><option value="stats">Text statistics</option></select><textarea id="utilInput" class="search" rows="6" placeholder="(42 + 8) / 5"></textarea><button class="solid" id="runTool">Run locally →</button><pre id="utilOutput" aria-live="polite"></pre><button id="copyTool" class="outline">Copy result</button></div></section>
</div>
<aside id="inspector" class="inspector" aria-label="Model and device settings">
 <div class="inspector-top"><div><div class="section-label">LOCAL ENGINE</div><h2>Models.</h2></div><button id="closePanel" class="icon" aria-label="Close model settings">×</button></div>
 <div class="panel"><div class="section-label">01 / THIS DEVICE</div><div id="deviceRows" class="device-rows"><p>Reading browser capabilities…</p></div><p id="deviceAdvice" class="muted">No device is assumed supported just by its name.</p></div>
 <div class="panel"><div class="section-label">02 / MODEL</div><strong id="cachedTitle">No model cached</strong><p id="cachedDetail" class="muted">Choose a local text/Instruct GGUF. Model weights are not bundled.</p><label class="solid file-label" for="gguf">Import GGUF <span>＋</span></label><input id="gguf" type="file" accept=".gguf,application/octet-stream"><button id="loadCached" class="outline" hidden>Load cached model</button><button id="forgetModel" class="text-button" hidden>Remove cached model</button><div id="loadStatus" class="muted" role="status"></div>
 <div class="catalog"><div class="section-label">STARTER / EXTERNAL LINKS</div><a href="https://huggingface.co/bartowski/SmolLM2-135M-Instruct-GGUF" target="_blank" rel="noopener noreferrer">SmolLM2 135M <span>↗</span></a><small>Small baseline · not guaranteed on every browser</small><a href="https://huggingface.co/unsloth/Qwen3.5-2B-GGUF" target="_blank" rel="noopener noreferrer">Qwen3.5 2B <span>↗</span></a><small>Experimental · choose a quantized text GGUF</small></div></div>
 <div class="panel"><div class="section-label">03 / EXECUTION</div><label for="contextSelect">Context budget</label><select id="contextSelect"><option value="512">512 tokens</option><option value="1024">1K tokens</option><option value="2048">2K tokens</option><option value="4096">4K tokens</option></select><label for="backendSelect">Engine preference</label><select id="backendSelect"><option value="auto">Auto · GPU if supported</option><option value="cpu">CPU / WebAssembly</option></select><button id="benchmark" class="outline" disabled>Run local model test</button><p id="benchResult" class="muted">No performance claim before a test.</p></div>
 <div class="panel last-panel"><div class="section-label">04 / OFFLINE</div><p id="cacheStatus" class="muted">Checking offline assets…</p><button id="persist" class="outline">Request persistent storage</button><p class="muted">Browsers may clear storage. Export backups before relying on it.</p></div>
</aside></div>`;
const $=id=>document.getElementById(id);
const engine=new LocalEngine();let state=readState(),profile=null,model=null,cached=false,ready=false,busy=false,generating=false,abort=null,view='chat',liveText='',liveChat=null;
state.docs=Array.isArray(state.docs)?state.docs:[];state.vaultScope=state.vaultScope||'';
let semantic=null,semanticPack=null,vaultBusy=false,latestSources=[];
if(!state.chats.length)state.chats=initialState().chats;
if(!state.chats.some(c=>c.id===state.active))state.active=state.chats[0].id;
const active=()=>state.chats.find(c=>c.id===state.active);
function save(){try{writeState(state)}catch(e){feedback('Browser storage is full or disabled. Export a backup now.','error')}}
function feedback(msg,tone=''){ $('feedback').textContent=msg;$('feedback').className='feedback '+tone; }
function modelStatus(msg,tone=''){ $('loadStatus').textContent=msg;$('loadStatus').className='muted '+tone; }
function setTheme(){document.documentElement.dataset.theme=state.theme==='light'?'light':'dark';$('theme').title=state.theme==='light'?'Switch to dark':'Switch to light';}
function openPanel(){ $('inspector').classList.add('open');document.body.classList.add('panel-open');}
function closePanel(){ $('inspector').classList.remove('open');document.body.classList.remove('panel-open');}
function renderHistory(){
 const query=$('search').value.trim().toLowerCase();$('history').replaceChildren();
 $('chatCount').textContent=state.chats.length;$('noteCount').textContent=state.notes.length;
 for(const c of [...state.chats].reverse().filter(c=>c.title.toLowerCase().includes(query)||c.messages.some(m=>m.content.toLowerCase().includes(query)))){
  const row=document.createElement('div');row.className='history-row'+(c.id===state.active?' current':'');
  const btn=document.createElement('button');btn.textContent=c.title;btn.title=c.title;btn.disabled=generating;btn.onclick=()=>{state.active=c.id;save();showView('chat');document.body.classList.remove('sidebar-open');};
  const del=document.createElement('button');del.className='history-delete';del.textContent='×';del.title='Delete conversation';del.disabled=generating;del.onclick=()=>{if(!confirm('Delete this conversation?'))return;state.chats=state.chats.filter(x=>x!==c);if(!state.chats.length)newChat(false);else if(state.active===c.id)state.active=state.chats[0].id;save();render();};
  row.append(btn,del);$('history').append(row);
 }
}
let disposeShark=null;
function renderMessages(){
 disposeShark?.();disposeShark=null;
 const container=$('messages'),c=active();
 const nearBottom=container.scrollHeight-container.scrollTop-container.clientHeight<130;
 container.replaceChildren();$('title').textContent=c?.title||'New conversation';
 if(!c?.messages.length&&!(liveChat===c?.id&&liveText)){
  const empty=document.createElement('div');empty.className='empty';empty.innerHTML='<canvas class="shark" aria-hidden="true"></canvas><div class="empty-copy"><div class="section-label">PRIVATE BY DESIGN / 01</div><h1>No signal.<br>Still thinking.</h1><p>Bring a model. Start a conversation.<br>Nothing is sent to a server.</p><button class="solid" id="emptyAction">Set up a model&nbsp; ↗</button></div>';
  container.append(empty);if(view==='chat')disposeShark=mountShark(empty.querySelector('canvas'),()=>state.theme);const action=empty.querySelector('button');if(ready){action.textContent='Start a conversation ↗';action.onclick=()=>$('prompt').focus();}else action.onclick=openPanel;return;
 }
 function add(role,content,pending=false,sources=[]){
  const row=document.createElement('article');row.className='message '+role;
  const label=document.createElement('div');label.className='message-label';label.textContent=role==='user'?'YOU':'DÆMON.LOCAL';
  const body=document.createElement('div');body.className='message-text';body.textContent=content||'…';
  row.append(label,body);
  if(role==='assistant'&&!pending){const copy=document.createElement('button');copy.className='text-button copy';copy.textContent='Copy';copy.onclick=async()=>{try{await navigator.clipboard.writeText(content+(sources.length?'\n\n'+sources.map(s=>'[Source '+s.sourceIndex+'] '+s.filename+' — '+s.excerpt).join('\n'):''));copy.textContent='Copied'}catch{feedback('Clipboard unavailable. Select and copy text.')}};row.append(copy);}
  if(sources.length){const refs=document.createElement('div');refs.className='sources';for(const source of sources){const details=document.createElement('details');const summary=document.createElement('summary');summary.textContent='[Source '+source.sourceIndex+'] '+source.filename;const p=document.createElement('p');p.textContent=(source.section?source.section+' — ':'')+source.excerpt;details.append(summary,p);refs.append(details);}row.append(refs);}container.append(row);
 }
 for(const m of c.messages)add(m.role,m.content,false,m.sources||[]);
 if(liveChat===c.id&&generating)add('assistant',liveText,true);
 if(nearBottom||generating)container.scrollTop=container.scrollHeight;
}
function scopes(){return [...new Set(state.docs.map(d=>d.collection||'General'))].sort();}
function renderScope(){
 const names=scopes();if(state.vaultScope&&!names.includes(state.vaultScope))state.vaultScope='';
 for(const id of ['vaultScope','chatScope']){const select=$(id);select.replaceChildren(new Option('All collections',''),...names.map(n=>new Option(n,n)));select.value=state.vaultScope;select.disabled=generating||vaultBusy;}
 $('groundedToggle').setAttribute('aria-pressed',String(!!state.grounded));$('groundedToggle').textContent=(state.grounded?'●':'◯')+' Grounded';$('groundedToggle').disabled=generating;
}
function renderVault(){
 renderScope();$('vaultList').replaceChildren();$('vaultCount').textContent=state.docs.length;$('vaultFiles').textContent=state.docs.length;$('vaultCollections').textContent=scopes().length;
 $('vaultPassages').textContent='…';const snapshot=state.docs;getIndex(snapshot).then(idx=>{if(snapshot===state.docs)$('vaultPassages').textContent=idx.entries.length;}).catch(()=>{$('vaultPassages').textContent='—';});
 for(const d of state.docs.filter(d=>!state.vaultScope||(d.collection||'General')===state.vaultScope)){
 const panel=document.createElement('article');panel.className='panel vault-doc';const title=document.createElement('strong');title.textContent=d.name;const meta=document.createElement('p');meta.className='muted';meta.textContent=(d.collection||'General')+' · '+d.text.length.toLocaleString()+' characters · device only';const excerpt=document.createElement('details');const sum=document.createElement('summary');sum.textContent='Read extracted text';const pre=document.createElement('pre');pre.textContent=d.text;excerpt.append(sum,pre);
 const actions=document.createElement('div');actions.className='doc-actions';const move=document.createElement('button');move.className='text-button';move.textContent='Move';move.disabled=vaultBusy||generating;move.onclick=()=>{const target=prompt('Move into collection',d.collection||'General');if(target===null)return;const old=d.collection;d.collection=sanitizeCollection(target);try{writeState(state);}catch{d.collection=old;$('vaultStatus').textContent='Storage full. Document not moved.';return;}invalidateVault();};
 const del=document.createElement('button');del.className='text-button';del.textContent='Remove';del.disabled=vaultBusy||generating;del.onclick=()=>{if(!confirm('Remove this vault document?'))return;const next={...state,docs:state.docs.filter(x=>x!==d)};try{writeState(next);}catch{$('vaultStatus').textContent='Storage error. Document not removed.';return;}state=next;invalidateVault();};
 actions.append(move,del);panel.append(title,meta,excerpt,actions);$('vaultList').append(panel);
 }
}
function invalidateVault(){latestSources=[];$('vaultHits').replaceChildren();clearIndex().then(()=>renderVault());if(semantic){semantic.index=null;semantic.vectors=null;}renderVault();}
async function rankVault(question,limit=8,scope=state.vaultScope){
 const idx=await getIndex(state.docs);let vectors=null,queryVector=null;
 if(semantic?.session){try{vectors=await semantic.prepare(idx,(i,n)=>{$('semanticStatus').textContent='Embedding '+i+' / '+n+' passages locally…';});queryVector=await semantic.embed(question);$('semanticStatus').textContent='Semantic index ready · '+idx.entries.length+' passages';}catch(e){$('semanticStatus').textContent='Keyword fallback: '+e.message;vectors=null;queryVector=null;}}
 return idx.rank(question,{collection:scope,limit,vectors,queryVector});
}
function showHits(hits,query){
 const root=$('vaultHits');root.replaceChildren();if(!hits.length){const p=document.createElement('p');p.className='muted';p.textContent='No matching evidence. Try a precise term or add a relevant document.';root.append(p);return;}
 for(const [i,hit] of hits.entries()){const panel=document.createElement('article');panel.className='panel vault-hit';const label=document.createElement('div');label.className='section-label';label.textContent='MATCH '+String(i+1).padStart(2,'0')+' · '+(hit.semantic!=null?'HYBRID':'KEYWORD')+' · '+hit.collection;const title=document.createElement('strong');title.textContent=hit.filename+(hit.section?' · '+hit.section:'');const text=document.createElement('p');text.textContent=hit.excerpt;const copy=document.createElement('button');copy.className='text-button';copy.textContent='Copy excerpt';copy.onclick=async()=>{try{await navigator.clipboard.writeText(hit.filename+' · '+hit.section+'\n'+hit.excerpt);copy.textContent='Copied';}catch{copy.textContent='Select text to copy';}};panel.append(label,title,text,copy);root.append(panel);}
 if(ready){const ask=document.createElement('button');ask.className='solid';ask.textContent='Ask model using this collection →';ask.onclick=()=>{state.grounded=true;save();showView('chat');$('prompt').value=query;renderModel();$('prompt').focus();};root.append(ask);}
}
async function searchVault(){const q=$('vaultSearch').value.trim();if(!q||vaultBusy||generating)return;vaultBusy=true;renderScope();$('vaultSearchButton').disabled=true;$('vaultStatus').textContent='Searching local passages…';try{const hits=await rankVault(q);showHits(hits,q);$('vaultStatus').textContent=hits.length+' ranked passages · no generation required';}catch(e){$('vaultStatus').textContent='Search failed: '+e.message;}finally{vaultBusy=false;$('vaultSearchButton').disabled=false;renderScope();}}
function semanticUI(){const active=!!semantic?.session;$('searchMode').textContent=active?'Hybrid search · local MiniLM':'Keyword index';$('enableSemantic').hidden=active||!semanticPack;$('disableSemantic').hidden=!active;$('removeSemantic').hidden=!semanticPack&&!active;}
async function enableSemantic(pack){if(vaultBusy||generating)return;vaultBusy=true;try{const {SemanticEngine}=await import('./semantic.js');if(semantic)await semantic.close();semantic=new SemanticEngine();$('semanticStatus').textContent='Loading optional embedding model locally…';await semantic.open(pack.model,pack.vocab);$('semanticStatus').textContent='Embedding model verified. First search builds the semantic index.';}catch(e){semantic=null;$('semanticStatus').textContent='Semantic mode unavailable: '+e.message;}finally{vaultBusy=false;semanticUI();renderScope();}}
function renderNotes(){
 const q=$('noteSearch').value.trim().toLowerCase();$('notesList').replaceChildren();
 for(const n of state.notes.filter(n=>n.text.toLowerCase().includes(q))){
 const card=document.createElement('article');card.className='note';const area=document.createElement('textarea');area.value=n.text;area.maxLength=8000;area.setAttribute('aria-label','Edit note');
 const saveBtn=document.createElement('button');saveBtn.className='text-button';saveBtn.textContent='Save';saveBtn.onclick=()=>{if(area.value.trim()){n.text=area.value.trim();save();renderNotes();}};
 const del=document.createElement('button');del.className='text-button';del.textContent='Delete';del.onclick=()=>{if(confirm('Delete this note?')){state.notes=state.notes.filter(x=>x!==n);save();render();}};
 const memory=document.createElement('button');memory.className='text-button';memory.textContent=n.remembered?'● Remembered · forget':'◯ Use as memory';memory.onclick=()=>{n.remembered=!n.remembered;save();renderNotes();};card.append(area,saveBtn,memory,del);$('notesList').append(card);
 }
 $('noteCount').textContent=state.notes.length;
}
function renderModel(){
 renderScope();
 $('cachedTitle').textContent=model?model.name:'No model cached';
 $('cachedDetail').textContent=model?fmtBytes(model.bytes)+(cached?' · stored on this browser':' · session only'):'Choose a local text/Instruct GGUF. Model weights are not bundled.';
 $('modelTitle').textContent=ready?model?.name:'No model loaded';
 $('modelMeta').textContent=ready?engine.backend+' · '+engine.info.n_ctx+' context':model?(cached?'Cached locally · load to chat':'Choose load to chat'):'Import a GGUF to begin.';
 $('modelDot').textContent=ready?'●':'○';
 $('loadCached').hidden=!model||ready;$('loadCached').textContent=cached?'Load cached model':'Load session model';$('loadCached').disabled=busy||generating;
 $('forgetModel').hidden=!model;$('forgetModel').disabled=busy||generating;
 $('gguf').disabled=busy||generating;$('benchmark').disabled=!ready||busy||generating;
 $('contextSelect').value=String(state.ctx);$('backendSelect').value=state.mode;
 $('contextSelect').disabled=busy||generating;$('backendSelect').disabled=busy||generating;
 $('prompt').placeholder=ready?'Ask anything…':'Choose a model to start…';$('send').disabled=!ready||busy||generating||!$('prompt').value.trim();$('send').hidden=generating;$('stop').hidden=!generating;
 $('new').disabled=generating;
}
function render(){renderHistory();renderMessages();renderNotes();renderVault();renderModel();}
function newChat(draw=true){const c={id:crypto.randomUUID(),title:'New conversation',messages:[]};state.chats.push(c);state.active=c.id;if(draw){save();showView('chat');}}
function showView(next){view=next;$('chatView').hidden=next!=='chat';$('notesView').hidden=next!=='notes';$('vaultView').hidden=next!=='vault';$('toolsView').hidden=next!=='tools';$('toolsNav').classList.toggle('selected',next==='tools');$('vaultNav').classList.toggle('selected',next==='vault');$('chatNav').classList.toggle('selected',next==='chat');$('notesNav').classList.toggle('selected',next==='notes');render();if(next==='notes')$('title').textContent='Private notes';if(next==='vault')$('title').textContent='Private vault';if(next==='tools')$('title').textContent='Offline utilities';document.body.classList.remove('sidebar-open');}
function renderDevice(){
 if(!profile)return;const lines=[['Runtime',profile.wasm?(profile.multithread?'WASM · multi-thread':'WASM · single-thread'):'Unsupported'],['CPU cores',String(profile.cores)],['GPU',profile.gpu?'WebGPU adapter detected':'Not available'],['RAM',profile.memoryGiB?profile.memoryGiB+' GiB (coarse)':'Not reported'],['Storage',profile.quota?fmtBytes(Math.max(0,profile.quota-profile.usage))+' available':'Unknown']];
 $('deviceRows').replaceChildren(...lines.map(([k,v])=>{const row=document.createElement('div');const a=document.createElement('span');a.textContent=k;const b=document.createElement('strong');b.textContent=v;row.append(a,b);return row;}));
 $('deviceAdvice').textContent=profile.wasm?'Selects the supported local runtime. Memory and model fit still need a measured test.':'This browser cannot run inference. Notes, history and export still work.';
}
async function load(){
 if(!model||busy||generating)return;
 busy=true;renderModel();profile=await detectDevice();renderDevice();
 const plan=planModel(profile,model.bytes,state.ctx,state.mode);
 if(!plan.allowed){busy=false;renderModel();modelStatus(plan.reason,'error');return;}
 ready=false;renderModel();modelStatus(plan.reason);
 try{const result=await engine.load(model.blob,plan,modelStatus);ready=true;renderMessages();modelStatus((result.fellBack?'GPU load failed; using local CPU. ':'')+'Model ready on this browser. '+(cached?'Saved for offline reopening.':'Session only; import again after reopening.'));feedback('Local model loaded.');
 $('contextInfo').textContent='CTX / '+engine.info.n_ctx+' · '+engine.backend.toUpperCase();}
 catch(e){modelStatus('Model could not load: '+(e?.message||String(e)),'error');feedback('Model load failed. Try a smaller Instruct GGUF or context.','error');}
 finally{busy=false;renderModel();}
}
async function importGguf(file){
 if(!file||busy||generating)return;
 let header;try{header=new Uint8Array(await file.slice(0,8).arrayBuffer());}catch(e){modelStatus('Could not read file: '+e.message,'error');return;}
 if(!/\.gguf$/i.test(file.name)||!checkHeader(header)){modelStatus('Not a supported GGUF v2/v3 file.','error');return;}
 if(/-\d{5}-of-\d{5}\.gguf$/i.test(file.name)){modelStatus('Use a single-file GGUF, not one shard.','error');return;}
 profile=await detectDevice();renderDevice();
 const plan=planModel(profile,file.size,state.ctx,state.mode);
 if(!plan.allowed){modelStatus(plan.reason,'error');return;}
 busy=true;renderModel();modelStatus('Saving model in this browser…');
 model={name:file.name,bytes:file.size,blob:file};cached=false;
 try{if(plan.cacheFits){await saveModel(model);cached=true;}else{modelStatus('Storage quota too low; this model is session-only.');}}catch(e){modelStatus('Could not persist model: '+e.message+'; this session can still use it.');$('cachedDetail').title=e.message;}
 busy=false;await load();
}
async function submit(e){
 e.preventDefault();const question=$('prompt').value.trim();if(!ready||busy||generating||!question)return;
 const c=active(),prior=c.messages.slice();latestSources=[];generating=true;liveChat=c.id;liveText='';abort=new AbortController();
 if(!c.messages.length)c.title=question.replace(/\s+/g,' ').slice(0,48);c.messages.push({role:'user',content:question});$('prompt').value='';save();feedback('');render();$('generationInfo').textContent='THINKING…';
 try{const max=Math.min(192,Math.floor(engine.info.n_ctx/4));let sources=budgetSources(await rankVault(question,4),engine.info.n_ctx),prepared;latestSources=sources;if(state.grounded&&!sources.length){c.messages.push({role:'assistant',content:'No matching evidence in the selected collection. No model answer generated. Try a different query or add a relevant document.'});$('generationInfo').textContent='NO EVIDENCE';return;}while(true){try{prepared=await engine.prepare(state.grounded?[]:prior,question,max,vaultPrompt(sources,state.grounded)+memoryBlock(state.notes,engine.info.n_ctx,state.grounded));break;}catch(e){if(!sources.length)throw e;sources.pop();if(state.grounded&&!sources.length)throw Error("No retrieved evidence fits the context window. Increase context or narrow the query.");}}latestSources=sources;
 $('contextInfo').textContent='CTX / ~'+prepared.estimated+' + '+max+' / '+prepared.limit+(prepared.omitted?' · '+prepared.omitted+' older turns omitted':'');
 const output=await engine.generate(prepared.messages,{signal:abort.signal,max,onChunk:t=>{liveText=t;renderMessages();}});
 if(output.text.trim())c.messages.push({role:'assistant',content:output.text,sources});else if(!abort.signal.aborted)feedback('The model returned no text. Try another prompt or model.','error');
 if(output.prompt!=null)$('contextInfo').textContent='CTX / '+output.prompt+' prompt tokens · '+prepared.limit+' limit';
 $('generationInfo').textContent=output.generated!=null?output.generated+' TOKENS':'COMPLETE';if(output.firstMs!=null)feedback('First text '+output.firstMs+' ms'+(output.tps!=null?' · '+output.tps.toFixed(1)+' tok/s':''));
 }catch(e){if(liveText.trim())c.messages.push({role:'assistant',content:liveText});if(!abort.signal.aborted)feedback('Generation failed: '+(e?.message||String(e)),'error');}
 finally{if(abort.signal.aborted){$('generationInfo').textContent='STOPPED';feedback('Generation stopped.');}generating=false;liveChat=null;liveText='';abort=null;save();render();}
}
async function benchmark(){
 if(!ready||busy||generating)return;busy=true;abort=new AbortController();renderModel();$('stop').hidden=false;$('benchResult').textContent='Testing a short counting response locally…';
 let timer=setTimeout(()=>abort?.abort(),90000);
 try{const result=await engine.generate([{role:'user',content:'List numbers 1 to 15 separated by commas. Output only the list.'}],{signal:abort.signal,max:48,temp:0});const correct=countingCorrect(result.text);
 $('benchResult').textContent=(correct?'PASS · exact count':'FAILED sanity check · not verified')+(result.firstMs==null?'':' · first text '+result.firstMs+' ms')+(result.tps==null?'':' · '+result.tps.toFixed(1)+' tok/s')+' · '+result.text.slice(0,140);
 }catch(e){$('benchResult').textContent='Test failed: '+(e?.message||String(e));}finally{clearTimeout(timer);abort=null;busy=false;renderModel();}
}
$('composer').onsubmit=submit;$('prompt').oninput=renderModel;$('prompt').onkeydown=e=>{if(e.key==='Enter'&&!e.shiftKey&&!e.isComposing){e.preventDefault();$('composer').requestSubmit();}};
$('stop').onclick=()=>abort?.abort();$('new').onclick=()=>newChat();$('chatNav').onclick=()=>showView('chat');$('notesNav').onclick=()=>showView('notes');$('toolsNav').onclick=()=>showView('tools');$('runTool').onclick=()=>{try{$('utilOutput').textContent=transform($('utilKind').value,$('utilInput').value);}catch(e){$('utilOutput').textContent='Error: '+e.message;}};$('copyTool').onclick=async()=>{try{await navigator.clipboard.writeText($('utilOutput').textContent);$('copyTool').textContent='Copied';}catch{$('copyTool').textContent='Select result to copy';}};$('vaultNav').onclick=()=>showView('vault');$('vaultSearchButton').onclick=searchVault;$('sampleVault').onclick=()=>{if(vaultBusy||generating)return;if(state.docs.some(d=>d.collection==='Demo'&&d.name==='Network handbook.md')){$('vaultScope').value='Demo';state.vaultScope='Demo';$('vaultSearch').value='connection failure';searchVault();return;}if(state.docs.length>30){$('vaultStatus').textContent='Two document slots required for demo.';return;}const demo=[{id:crypto.randomUUID(),name:'Network handbook.md',collection:'Demo',kind:'text',text:'# Network troubleshooting\nIf a device loses its internet connection, verify Wi-Fi is enabled, restart the router and check the gateway address. Never reset a router before saving its configuration.'},{id:crypto.randomUUID(),name:'Travel notes.txt',collection:'Demo',kind:'text',text:'Pack a water bottle, notebook and charging cable for a day trip.'}];if(state.docs.reduce((n,d)=>n+d.text.length,0)+demo.reduce((n,d)=>n+d.text.length,0)>4000000){$('vaultStatus').textContent='Vault is full.';return;}const next={...state,docs:[...state.docs,...demo],vaultScope:'Demo'};try{writeState(next);state=next;invalidateVault();$('vaultSearch').value='router connection';searchVault();}catch{$('vaultStatus').textContent='Could not save demo.';}};$('vaultSearch').onkeydown=e=>{if(e.key==='Enter'){e.preventDefault();searchVault();}};
function setScope(e){if(generating||vaultBusy)return;state.vaultScope=e.target.value;save();$('vaultHits').replaceChildren();latestSources=[];renderVault();} $('vaultScope').onchange=setScope;$('chatScope').onchange=setScope;
$('groundedToggle').onclick=()=>{state.grounded=!state.grounded;save();renderScope();};$('contextPreview').onclick=()=>{showView('vault');if(latestSources.length)showHits(latestSources,'');const n=state.grounded?0:state.notes.filter(n=>n.remembered).slice(0,4).length;$('vaultStatus').textContent=(latestSources.length?'Most recent retrieved passages. ':'Search or ask a question to inspect its sources. ')+n+' approved memory cards eligible in ordinary chat (bounded, excluded in grounded mode).';};
$('vaultFile').onchange=async e=>{try{const f=e.target.files?.[0];if(!f||vaultBusy||generating)return;vaultBusy=true;$('vaultStatus').textContent='Reading locally…';const d=await validateDocument(f,state.docs,$('importCollection').value,async bytes=>(await import('./pdf.js')).extractPdf(bytes));const next={...state,docs:[...state.docs,d]};try{writeState(next);}catch{throw Error('Not enough browser storage. Document not imported.');}state=next;state.vaultScope=d.collection;invalidateVault();$('vaultStatus').textContent='Imported locally: '+d.name;}catch(err){$('vaultStatus').textContent=err.message;}finally{vaultBusy=false;e.target.value='';renderScope();}};
$('semanticFiles').onchange=async e=>{try{const files=[...e.target.files];if(vaultBusy||generating)return;const m=files.find(x=>x.name==='model_quantized.onnx'),v=files.find(x=>x.name==='vocab.txt');if(!m||!v)throw Error('Select model_quantized.onnx and vocab.txt together.');if(m.size>35_000_000||v.size>500_000)throw Error('Unsupported pack size.');const pack={model:await m.arrayBuffer(),vocab:await v.text()};await enableSemantic(pack);if(semantic?.session){semanticPack=pack;try{await savePack(pack);}catch{$('semanticStatus').textContent='Embedding model loaded for this session; could not cache pack.';}semanticUI();}}catch(err){$('semanticStatus').textContent=err.message;}finally{e.target.value='';}};
$('enableSemantic').onclick=()=>enableSemantic(semanticPack);$('disableSemantic').onclick=async()=>{if(vaultBusy||generating)return;await semantic?.close();semantic=null;semanticUI();$('semanticStatus').textContent='Keyword search enabled.';};$('removeSemantic').onclick=async()=>{if(vaultBusy||generating||!confirm('Remove the optional embedding model?'))return;await semantic?.close();semantic=null;semanticPack=null;try{await deletePack();}catch(e){$('semanticStatus').textContent='Could not remove cached pack: '+e.message;return;}semanticUI();$('semanticStatus').textContent='Embedding pack removed.';};$('search').oninput=renderHistory;$('noteSearch').oninput=renderNotes;
$('menu').onclick=()=>document.body.classList.toggle('sidebar-open');$('theme').onclick=()=>{state.theme=state.theme==='dark'?'light':'dark';setTheme();save();};
$('models').onclick=()=>document.body.classList.contains('panel-open')?closePanel():openPanel();$('modelOpen').onclick=openPanel;$('closePanel').onclick=closePanel;$('gguf').onchange=e=>{const f=e.target.files?.[0];e.target.value='';importGguf(f)};$('loadCached').onclick=load;
$('forgetModel').onclick=async()=>{if(!confirm('Remove the cached model from this browser? Chats and notes remain.'))return;await engine.close();ready=false;try{await deleteModel();model=null;cached=false;modelStatus('Cached model removed.')}catch(e){modelStatus('Could not delete cached model: '+e.message,'error');}renderModel();};
$('contextSelect').onchange=async e=>{state.ctx=Number(e.target.value);save();if(ready){await engine.close();ready=false;renderModel();modelStatus('Context changed. Load the model again.')}};
$('backendSelect').onchange=async e=>{state.mode=e.target.value;save();if(ready){await engine.close();ready=false;renderModel();modelStatus('Preference changed. Load the model again.')}};
$('benchmark').onclick=benchmark;$('addNote').onclick=()=>{const text=$('noteText').value.trim();if(!text)return;state.notes.unshift({id:crypto.randomUUID(),text});$('noteText').value='';save();renderNotes();};
$('diagnostics').onclick=async()=>{try{await navigator.clipboard.writeText(JSON.stringify({version:'web 0.1.0',profile,backend:engine.backend,context:state.ctx,modelBytes:model?.bytes||0,cached,chats:state.chats.length,notes:state.notes.length,documents:state.docs.length},null,2));feedback('Diagnostics copied (no chat or document text).');}catch{feedback('Clipboard unavailable.','error');}};
$('wipe').onclick=async()=>{if(generating||busy||vaultBusy)return;if(!confirm('Permanently delete all local conversations, notes, vault documents and cached model?'))return;busy=true;renderModel();try{await engine.close();await deleteModel();await semantic?.close();semantic=null;semanticPack=null;await deletePack().catch(()=>{});await clearIndex();semanticUI();state=initialState();ready=false;model=null;cached=false;state.active=state.chats[0].id;save();setTheme();showView('chat');modelStatus('Local data wiped.');}catch(e){feedback('Could not wipe all storage: '+e.message,'error');}finally{busy=false;renderModel();}};
$('backup').onclick=()=>{const b=new Blob([JSON.stringify(makeBackup(state),null,2)],{type:'application/json'});const u=URL.createObjectURL(b),a=document.createElement('a');a.href=u;a.download='daemon-local-web-backup.json';a.click();setTimeout(()=>URL.revokeObjectURL(u),3000);};
$('restore').onclick=()=>$('backupFile').click();$('backupFile').onchange=async e=>{
  try{
    const f=e.target.files?.[0];if(!f)return;
    if(generating||busy)throw new Error('Wait for local inference or model setup to finish before restoring.');
    if(f.size>16*1024*1024)throw new Error('Backup exceeds the 16 MiB import limit. Nothing was changed.');
    const data=JSON.parse(await f.text());
    if(generating||busy)throw new Error('Wait for local inference or model setup to finish before restoring.');
    const {state:next,counts}=prepareRestore(state,data);
    if(confirm('Add '+counts.chats+' conversations ('+counts.messages+' messages), '+counts.notes+' notes and '+counts.docs+' documents? All existing data will be kept.')){
      // localStorage.setItem is atomic on quota failure. Never mutate live state until it succeeds.
      try{writeState(next);}catch{throw new Error('Not enough browser storage or storage is disabled. Nothing was restored. Keep your backup.');}
      state=next;invalidateVault();showView('chat');feedback('Backup imported: '+counts.chats+' conversations, '+counts.messages+' messages, '+counts.notes+' notes and '+counts.docs+' documents.');
    }
  }catch(e){showView('chat');feedback(e.message||'Invalid backup; nothing was restored.','error');}
  finally{e.target.value='';}
};
$('persist').onclick=async()=>{try{const ok=await navigator.storage?.persist?.();$('cacheStatus').textContent=ok?'Persistent storage granted by this browser.':'Browser did not grant persistence. Continue exporting backups.';}catch{$('cacheStatus').textContent='Persistent storage unavailable.';}};
function connection(){ $('connection').textContent=navigator.onLine?'LOCAL SESSION':'OFFLINE / LOCAL SESSION'; }addEventListener('online',connection);addEventListener('offline',connection);
async function offlineCheck(){
 if(!('serviceWorker'in navigator)||!import.meta.env.PROD){$('cacheStatus').textContent='Offline app caching is available in the production build on a secure origin.';return;}
 try{await navigator.serviceWorker.register('./sw.js');await navigator.serviceWorker.ready;const hits=await Promise.all(engineAssets.map(u=>caches.match(new URL(u,location.href).href)));$('cacheStatus').textContent=hits.every(Boolean)?'App and both engine binaries cached. Reopen offline after saving a model.':'App registered; engine cache is still being verified.';}catch(e){$('cacheStatus').textContent='Offline app cache could not be prepared: '+e.message;}
}
(async()=>{setTheme();connection();render();profile=await detectDevice();renderDevice();try{model=await readModel()||null;cached=!!model;renderModel();}catch{modelStatus('Model cache unavailable. Import for this session.','error');}try{semanticPack=await readPack();semanticUI();}catch{}offlineCheck();})();
