
#include <jni.h>
#include <atomic>
#include <memory>
#include <vector>
#include <string>
#include <algorithm>
#include <thread>
#if defined(__linux__)
#include <sys/auxv.h>
#endif
#include "llama.h"

struct Engine {
    llama_model * model;
    llama_context * ctx = nullptr;
    int ctx_capacity = 0;
    std::vector<llama_token> cached_tokens;
    std::atomic<bool> cancelled{false};
    int used=0, capacity=0, omitted=0, reserve=0;
    explicit Engine(llama_model * m): model(m) {}
    void resetCache() {
        cached_tokens.clear();
        if (ctx) llama_memory_clear(llama_get_memory(ctx), false);
    }
    ~Engine() {
        if (ctx) llama_free(ctx);
        llama_model_free(model);
    }
};
static std::string stringOf(JNIEnv *env, jstring value) {
    if (!value) return {};
    const char * c = env->GetStringUTFChars(value,nullptr);
    if (!c) return {};
    std::string s(c);
    env->ReleaseStringUTFChars(value,c);
    return s;
}
static void fail(JNIEnv * env, const char * message) {
    if (!env->ExceptionCheck()) env->ThrowNew(env->FindClass("java/lang/IllegalStateException"),message);
}
static bool aborted(void * v) { return static_cast<Engine *>(v)->cancelled.load(); }

extern "C" JNIEXPORT jstring JNICALL
Java_app_offllm_NativeEngine_cpuInfo(JNIEnv * env, jclass) {
    std::string out = "unknown";
#if defined(__aarch64__)
    out = "aarch64";
#if defined(__linux__)
    unsigned long hw = getauxval(AT_HWCAP);
    unsigned long hw2 = getauxval(AT_HWCAP2);
    if (hw & (1UL << 1)) out += ",asimd";
    if (hw & (1UL << 9)) out += ",fp16";
    if (hw & (1UL << 10)) out += ",asimdhp";
    if (hw & (1UL << 20)) out += ",asimddp";
    if (hw2 & (1UL << 13)) out += ",i8mm";
    if (hw2 & (1UL << 14)) out += ",bf16";
#endif
#elif defined(__arm__)
    out = "arm";
#elif defined(__x86_64__)
    out = "x86_64";
#elif defined(__i386__)
    out = "x86";
#endif
    return env->NewStringUTF(out.c_str());
}
extern "C" JNIEXPORT jlong JNICALL
Java_app_offllm_NativeEngine_open(JNIEnv * env, jclass, jstring filename) {
    static const bool ready=[](){llama_backend_init();return true;}(); (void)ready;
    auto path=stringOf(env,filename);
    llama_model_params mp=llama_model_default_params();
    mp.n_gpu_layers=0;
    auto * model=llama_model_load_from_file(path.c_str(),mp);
    if (!model) { fail(env,"This model could not be loaded. Check that it is a supported GGUF for text generation and that the phone has enough free memory."); return 0; }
    return reinterpret_cast<jlong>(new Engine(model));
}
extern "C" JNIEXPORT void JNICALL
Java_app_offllm_NativeEngine_close(JNIEnv *, jclass, jlong pointer) { delete reinterpret_cast<Engine *>(pointer); }
extern "C" JNIEXPORT void JNICALL
Java_app_offllm_NativeEngine_cancel(JNIEnv *, jclass, jlong pointer) {
    if (auto * e = reinterpret_cast<Engine *>(pointer)) e->cancelled.store(true);
}
extern "C" JNIEXPORT void JNICALL
Java_app_offllm_NativeEngine_resetStop(JNIEnv *, jclass, jlong pointer) {
    if (auto * e = reinterpret_cast<Engine *>(pointer)) e->cancelled.store(false);
}

extern "C" JNIEXPORT jint JNICALL
Java_app_offllm_NativeEngine_contextLimit(JNIEnv *, jclass, jlong pointer) {
    auto * e=reinterpret_cast<Engine *>(pointer);
    if(!e) return 0;
    return llama_model_n_ctx_train(e->model);
}
extern "C" JNIEXPORT jintArray JNICALL
Java_app_offllm_NativeEngine_contextStats(JNIEnv * env,jclass,jlong pointer) {
    auto * e=reinterpret_cast<Engine *>(pointer);
    if(!e)return env->NewIntArray(0);
    jint data[]={e->used,e->capacity,e->omitted,e->reserve};
    auto a=env->NewIntArray(4);
    if(a)env->SetIntArrayRegion(a,0,4,data);
    return a;
}
static std::string bytesOf(JNIEnv *env,jbyteArray bytes){
    if(!bytes) return {};
    std::string ret(static_cast<size_t>(env->GetArrayLength(bytes)),'\0');
    if(!ret.empty()) env->GetByteArrayRegion(bytes,0,static_cast<jsize>(ret.size()),reinterpret_cast<jbyte *>(&ret[0]));
    return ret;
}

extern "C" JNIEXPORT void JNICALL
Java_app_offllm_NativeEngine_generate(JNIEnv * env, jclass, jlong pointer, jobjectArray jroles, jobjectArray jmessages,
                                   jint contextSize, jint outputLimit, jfloat temperature, jobject sink) {
    auto * e = reinterpret_cast<Engine *>(pointer);
    if (!e || !sink) { fail(env,"Load a model first."); return; }
    e->used=e->capacity=e->omitted=e->reserve=0;
    auto * vocab=llama_model_get_vocab(e->model);
    const int count=env->GetArrayLength(jroles);
    if(count<1 || count!=env->GetArrayLength(jmessages)){fail(env,"No prompt to run.");return;}
    std::vector<std::string> roles, messages;
    for (int i=0;i<count;i++){
        auto r=static_cast<jbyteArray>(env->GetObjectArrayElement(jroles,i));
        auto m=static_cast<jbyteArray>(env->GetObjectArrayElement(jmessages,i));
        roles.push_back(bytesOf(env,r)); messages.push_back(bytesOf(env,m));
        env->DeleteLocalRef(r); env->DeleteLocalRef(m);
    }
    auto template_=llama_model_chat_template(e->model,nullptr);
    if (!template_ || !*template_) { fail(env,"This GGUF has no chat template. Import a chat or instruct model.");return; }
    const int trained=llama_model_n_ctx_train(e->model);
    const int ctx=std::min(std::clamp(static_cast<int>(contextSize),1024,16384),trained>0?trained:16384);
    if(ctx<128){fail(env,"This model has too short a context for chat.");return;}
    const int outLimit=std::clamp(static_cast<int>(outputLimit),32,std::min(768,ctx/4));
    e->capacity=ctx;
    e->reserve=outLimit;
    std::vector<llama_token> tokens;
    auto remainingIndex=1;
    for (;;) {
        std::vector<llama_chat_message> turns;
        for (int i=0;i<count;i++) if(i==0 || i>=remainingIndex) turns.push_back({roles[i].c_str(),messages[i].c_str()});
        int n=llama_chat_apply_template(template_,turns.data(),turns.size(),true,nullptr,0);
        if (n<=0){ fail(env,"This model’s chat template is not supported by the current engine.");return; }
        std::vector<char> formatted(static_cast<size_t>(n)+1);
        int wrote=llama_chat_apply_template(template_,turns.data(),turns.size(),true,formatted.data(),formatted.size());
        if (wrote<=0 || wrote>n){ fail(env,"Could not format this prompt.");return; }
        int needed=llama_tokenize(vocab,formatted.data(),wrote,nullptr,0,true,true);
        if (needed<0) needed=-needed;
        if(needed<=0){fail(env,"Could not tokenize this prompt.");return;}
        if (needed<=ctx-outLimit) {
            tokens.resize(needed);
            int used=llama_tokenize(vocab,formatted.data(),wrote,tokens.data(),needed,true,true);
            if(used<=0){fail(env,"Could not tokenize this prompt.");return;}
            tokens.resize(used);
            e->used=used;
            e->omitted=remainingIndex-1;
            break;
        }
        if (remainingIndex>=count-1) {fail(env,"The last message is too long for the selected context. Shorten it or increase the context in Models.");return;}
        remainingIndex=std::min(count-1,remainingIndex+2);
    }
    if (!e->ctx || e->ctx_capacity != ctx) {
        if (e->ctx) {
            llama_free(e->ctx);
            e->ctx = nullptr;
            e->ctx_capacity = 0;
        }
        e->cached_tokens.clear();
        auto cp=llama_context_default_params();
        cp.n_ctx=ctx; cp.n_batch=256; cp.n_ubatch=128;
        cp.n_threads=std::clamp(static_cast<int>(std::thread::hardware_concurrency()),2,4);
        cp.n_threads_batch=cp.n_threads;
        cp.flash_attn_type=LLAMA_FLASH_ATTN_TYPE_AUTO;
        cp.abort_callback=aborted; cp.abort_callback_data=e;
        e->ctx = llama_init_from_model(e->model,cp);
        if(!e->ctx){fail(env,"Not enough memory for this context. Try 1024 tokens or a smaller model.");return;}
        e->ctx_capacity = ctx;
    }
    std::unique_ptr<llama_sampler,decltype(&llama_sampler_free)> sampler(
        llama_sampler_chain_init(llama_sampler_chain_default_params()),llama_sampler_free);
    const float heat = (temperature != temperature) ? .55f : std::clamp(static_cast<float>(temperature), 0.0f, 1.5f);
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_top_k(40));
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_top_p(.90f,1));
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_min_p(.05f,1));
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_temp(heat));
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    const jclass klass=env->GetObjectClass(sink);
    const jmethodID emit=env->GetMethodID(klass,"emit","([B)V");
    if(!emit)return;
    llama_memory_t mem = llama_get_memory(e->ctx);
    size_t common = 0;
    const size_t max_common = tokens.size() > 1 ? tokens.size() - 1 : 0;
    while (common < max_common && common < e->cached_tokens.size() && e->cached_tokens[common] == tokens[common]) {
        common++;
    }
    if (common > 0) {
        if (!llama_memory_seq_rm(mem, 0, static_cast<llama_pos>(common), -1)) {
            llama_memory_clear(mem, false);
            common = 0;
        }
    } else {
        llama_memory_clear(mem, false);
    }
    for (size_t i=common;i<tokens.size() && !e->cancelled.load();i+=256){
        auto chunk=std::min<size_t>(256,tokens.size()-i);
        if(llama_decode(e->ctx,llama_batch_get_one(tokens.data()+i,chunk))!=0){
            e->resetCache();
            if(!e->cancelled.load())fail(env,"Inference stopped during prompt processing.");return;
        }
    }
    if (e->cancelled.load()) {
        e->resetCache();
        return;
    }
    e->cached_tokens = tokens;
    for(int i=0;i<outLimit && !e->cancelled.load();i++){
        llama_token id=llama_sampler_sample(sampler.get(),e->ctx,-1);
        if(llama_vocab_is_eog(vocab,id))break;
        char tiny[256];
        int n=llama_token_to_piece(vocab,id,tiny,sizeof(tiny),0,false);
        std::vector<char> big;
        char * out=tiny;
        if(n<0){big.resize(-n);out=big.data(); n=llama_token_to_piece(vocab,id,out,big.size(),0,false);}
        if(n>0){
            jbyteArray bytes=env->NewByteArray(n);
            if(!bytes){e->resetCache();return;}
            env->SetByteArrayRegion(bytes,0,n,reinterpret_cast<jbyte *>(out));
            env->CallVoidMethod(sink,emit,bytes);
            env->DeleteLocalRef(bytes);
            if(env->ExceptionCheck()){e->resetCache();return;}
        }
        if(llama_decode(e->ctx,llama_batch_get_one(&id,1))!=0){
            e->resetCache();
            if(!e->cancelled.load())fail(env,"Inference stopped during generation.");return;
        }
        e->cached_tokens.push_back(id);
    }
    if (e->cancelled.load()) {
        e->resetCache();
    }
}

