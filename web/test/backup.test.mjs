import test from 'node:test';
import assert from 'node:assert/strict';
import {prepareRestore} from '../src/device.js';
import {makeBackup} from '../src/storage.js';

test('own backup round-trips every valid chat, message, note and citation',()=>{
  const fixture={chats:Array.from({length:101},(_,i)=>({id:'chat'+i,title:'Conversation '+i,messages:Array.from({length:i===0?102:1},(_,j)=>({role:j%2?'assistant':'user',content:'Message '+j}))})),
  notes:Array.from({length:201},(_,i)=>({id:'note'+i,text:'Note '+i})),docs:[{id:'d',name:'reference.md',text:'Reference'}]};
  fixture.chats[0].messages[1].sources=[{sourceIndex:1,documentId:'d',filename:'reference.md',section:'Section',chunkIndex:0,excerpt:'Reference'}];
  const {state,counts}=prepareRestore({chats:[],notes:[],docs:[]},JSON.parse(JSON.stringify(makeBackup(fixture))));
  assert.deepEqual(counts,{chats:101,messages:202,notes:201,docs:1});
  assert.equal(state.chats[0].messages[0].content,'Message 0');
  assert.equal(state.chats.at(-1).title,'Conversation 100');
  assert.equal(state.notes.at(-1).text,'Note 200');
  const citation=state.chats[0].messages[1].sources[0];
  assert.equal(citation.documentId,state.docs[0].id);assert.equal(citation.excerpt,'Reference');assert.equal(citation.chunkIndex,0);
});

test('merge past vault capacity rejects entire restore without changing existing state',()=>{
  const state={chats:[{id:'old',title:'Old',messages:[]}],notes:[],docs:Array.from({length:32},(_,i)=>({id:'d'+i,name:'old.txt',text:'old'}))};
  const before=JSON.stringify(state);
  assert.throws(()=>prepareRestore(state,{format:'daemon.local.web.v1',chats:[{title:'New',messages:[]}],notes:[],docs:[{id:'new',name:'new.txt',text:'new'}]}),/32 documents/);
  assert.equal(JSON.stringify(state),before);
});
test('large valid assistant message is not truncated on import',()=>{
  const content='x'.repeat(25000);const r=prepareRestore({chats:[],notes:[],docs:[]},{format:'daemon.local.web.v1',chats:[{title:'Test',messages:[{role:'assistant',content}]}],notes:[]});
  assert.equal(r.state.chats[0].messages[0].content,content);
});
