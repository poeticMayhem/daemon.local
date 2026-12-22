import {vocabulary,encode,meanPool} from './wordpiece.js';
import * as ort from 'onnxruntime-web/wasm';
import wasmUrl from 'onnxruntime-web/ort-wasm-simd-threaded.wasm?url';
import moduleUrl from 'onnxruntime-web/ort-wasm-simd-threaded.mjs?url';
ort.env.wasm.wasmPaths={wasm:wasmUrl,mjs:moduleUrl};
ort.env.wasm.numThreads=1;
const MAX_PASSAGES=128;
const MODEL_SHA='afdb6f1a0e45b715d0bb9b11772f032c399babd23bfc31fed1c170afc848bdb1',VOCAB_SHA='07eced375cec144d27c900241f3e339478dec958f92fddbc551f295c992038a3';
async function digest(bytes){return [...new Uint8Array(await crypto.subtle.digest('SHA-256',bytes))].map(v=>v.toString(16).padStart(2,'0')).join('');}

export class SemanticEngine{
 session=null;vocab=null;index=null;vectors=null;
 async open(model,vocabText){if(model.byteLength>35_000_000)throw Error('Use the 23 MB quantized MiniLM model, not a full precision graph.');if(await digest(model)!==MODEL_SHA||await digest(new TextEncoder().encode(vocabText))!==VOCAB_SHA)throw Error('Pack does not match the pinned MiniLM files.');const vocab=vocabulary(vocabText);await this.close();const session=await ort.InferenceSession.create(new Uint8Array(model),{executionProviders:['wasm'],graphOptimizationLevel:'all'});this.session=session;this.vocab=vocab;try{const test=await this.embed('Local semantic search');if(test.length!==384||!test.every(Number.isFinite))throw Error('Expected a 384-dimensional MiniLM output.');}catch(e){await this.close();throw e;}}
 async embed(text){if(!this.session)throw Error('Load the optional embedding model first.');const ids=encode(text,this.vocab),n=ids.length,mask=Array(n).fill(1),toTensor=v=>new ort.Tensor('int64',BigInt64Array.from(v,BigInt),[1,n]);const ctx={input_ids:toTensor(ids),attention_mask:toTensor(mask)};if(this.session.inputNames.includes('token_type_ids'))ctx.token_type_ids=toTensor(Array(n).fill(0));const result=await this.session.run(ctx);try{const tensor=result.last_hidden_state||Object.values(result)[0];if(tensor.dims.length!==3||tensor.dims[2]!==384)throw Error('Incompatible MiniLM graph.');return meanPool(tensor.data,n,384,mask);}finally{for(const tensor of Object.values(result))tensor.dispose();for(const tensor of Object.values(ctx))tensor.dispose();}}
 async prepare(index,onProgress){if(this.index===index&&this.vectors)return this.vectors;if(index.entries.length>MAX_PASSAGES)throw Error('Semantic mode supports up to 128 passages on this device. Keyword search is still available.');const vectors=[];for(let i=0;i<index.entries.length;i++){vectors.push(await this.embed(index.entries[i].excerpt));onProgress?.(i+1,index.entries.length);await new Promise(r=>setTimeout(r,0));}this.index=index;this.vectors=vectors;return vectors;}
 async close(){if(this.session)await this.session.release();this.session=null;this.vocab=null;this.index=null;this.vectors=null;}
}
