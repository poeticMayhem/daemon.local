import {Wllama, LoggerWithoutDebug} from '@wllama/wllama';
import wasm from '@wllama/wllama/esm/wasm/wllama.wasm?url';
import compatWasm from '@wllama/wllama-compat/wasm/wllama.wasm?url';
export const engineAssets=[wasm,compatWasm];
export class LocalEngine {
  runner=null; backend=null; info=null;
  async close(){if(this.runner){const old=this.runner;this.runner=null;this.info=null;this.backend=null;try{await old.exit()}catch{}}}
  async load(blob,plan,onStatus=()=>{}){
    await this.close();
    const attempts=plan.gpu?[true,false]:[false];
    let firstError;
    for(const gpu of attempts){
      const runner=new Wllama({default:wasm},{logger:LoggerWithoutDebug,allowOffline:true,suppressNativeLog:true});
      runner.setCompat({wasm:compatWasm});
      try{
        onStatus(gpu?'Loading local WebGPU engine…':'Loading local CPU / WASM engine…');
        await runner.loadModel([blob],{n_ctx:plan.ctx,n_threads:plan.threads,n_gpu_layers:gpu?99:0,n_batch:128,n_ubatch:64,ctx_shift:false,reasoning_budget_tokens:Math.min(128,Math.floor(plan.ctx/4)),warmup:false});
        const info=runner.getLoadedContextInfo();
        if(!info.has_chat&&!runner.getChatTemplate())throw new Error('This GGUF has no usable chat template; choose an Instruct or Chat model.');
        this.runner=runner;this.info=info;this.backend=gpu?'WebGPU requested':'CPU / WASM';
        return {info,backend:this.backend,fellBack:!!firstError};
      }catch(e){firstError=e;try{await runner.exit()}catch{};if(!gpu)throw e;}
    }
    throw firstError;
  }
  async prepare(history,question,reserve,reference=""){
    if(!this.runner)throw new Error('Load a model first.');
    const limit=this.info?.n_ctx||1024;
    const system={role:'system',content:'You are a helpful, concise local assistant. Answer honestly. If you do not know, say so.'+reference};
    const kept=[];let omitted=0;
    const cost=async m=>(await this.runner.tokenize(m.content,{addSpecial:false,parseSpecial:false})).length+12;
    let used=await cost(system)+await cost({content:question})+24;
    if(used+reserve>limit)throw new Error('Prompt is too long for the selected context.');
    // Keep intact recent user/assistant pairs and reserve the latest question.
    const pairs=[];for(let i=0;i+1<history.length;i++){if(history[i].role==='user'&&history[i+1].role==='assistant'){pairs.push([history[i],history[i+1]]);i++;}}
    for(let i=pairs.length-1;i>=0;i--){const p=pairs[i],n=await cost(p[0])+await cost(p[1]);if(used+n+reserve>limit){omitted+=2*(i+1);break;}used+=n;kept.unshift(...p);}
    return {messages:[system,...kept,{role:'user',content:question}],estimated:used,omitted,limit};
  }
  async generate(messages,{signal,max=192,temp=.55,onChunk=()=>{}}={}){
    if(!this.runner)throw new Error('Load a model first.');
    const start=performance.now();let first=null,text='',chunks=0,usage=null,timings=null;
    const stream=await this.runner.createChatCompletion({messages,max_tokens:max,temperature:temp,top_k:40,top_p:.9,stream:true,abortSignal:signal});
    for await(const part of stream){
      if(signal?.aborted)break;
      const delta=part.choices?.[0]?.delta?.content||'';
      if(delta){if(first===null)first=performance.now();chunks++;text+=delta;onChunk(text);}
      if(part.usage)usage=part.usage;
      if(part.timings)timings=part.timings;
    }
    return {text,firstMs:first===null?null:Math.round(first-start),chunks,generated:usage?.completion_tokens??null,prompt:usage?.prompt_tokens??null,tps:timings?.predicted_per_second??null};
  }
}
