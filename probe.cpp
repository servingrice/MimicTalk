#include "paging.h"
#include "ggml-cpu.h"
#include <jni.h>
#include <memory>
#include <atomic>
#include <sys/stat.h>
#include <sched.h>
#include <mutex>
#include <condition_variable>
#include <chrono>
using namespace std;
// Lab owns a single serial inference worker for both models. Never wait
// inside ggml's abort callback: other pool members would spin at its barrier.
namespace {
    mutex gate;
    condition_variable changed;
    atomic<bool> blocked{false}, stopped{false};
    void signal(atomic<bool>& flag,bool value){
        {lock_guard<mutex> guard(gate);flag=value;}
        changed.notify_all();
    }
    bool permit(int rest=0){
        unique_lock<mutex> lock(gate);
        if(rest>0)changed.wait_for(lock,chrono::milliseconds(rest),[]{return blocked||stopped;});
        changed.wait(lock,[]{return !blocked||stopped;});
        return !stopped;
    }
    constexpr int RETRY=-9;
}
struct Engine {
    llama_model *model=nullptr;
    llama_context *ctx=nullptr;
    ggml_threadpool_t pool=nullptr;
    atomic<bool> interrupted{false};
    Paging paging;
    vector<llama_token> cached;
    bool jp=false,gemma=false; int threads=6; cpu_set_t originalMask{}; bool pinned=false;
    ~Engine(){
        if(ctx){llama_detach_threadpool(ctx);llama_free(ctx);}
        if(pool)ggml_threadpool_free(pool);
        // ggml pins the calling thread too. Restore before the next model creates workers.
        if(pinned)sched_setaffinity(0,sizeof(originalMask),&originalMask);
        if(model)llama_model_free(model);
    }
    void reset(){
        cached.clear();llama_memory_clear(llama_get_memory(ctx),false);
    }
    int append(llama_token* p,int n){
        if(llama_decode(ctx,llama_batch_get_one(p,n))){
            reset();return stopped?2:interrupted?RETRY:-2;
        }
        cached.insert(cached.end(),p,p+n);
        return 0;
    }
};
#define API(ret,name) extern "C" JNIEXPORT ret JNICALL Java_jp_local_probe_Lab_##name
API(void,release)(JNIEnv*,jobject,jlong ptr){delete (Engine*)ptr;}
API(void,stopRun)(JNIEnv*,jobject,jlong ptr){signal(stopped,true);}
API(void,resetRun)(JNIEnv*,jobject,jlong ptr){signal(stopped,false);}
API(void,pauseCompute)(JNIEnv*,jobject,jboolean pause){signal(blocked,pause);}
// Only called while idle or on the serial inference worker.
API(jboolean,healthy)(JNIEnv*,jobject,jlong ptr){
    auto e=(Engine*)ptr;
    return e && e->model && e->ctx && llama_get_model(e->ctx)==e->model && llama_n_ctx(e->ctx)>0;
}
API(jint,threads)(JNIEnv*,jobject,jlong ptr){return ((Engine*)ptr)->threads;}
API(jboolean,isJP)(JNIEnv*,jobject,jlong ptr){return ((Engine*)ptr)->jp;}
API(jboolean,isGemma)(JNIEnv*,jobject,jlong ptr){return ((Engine*)ptr)->gemma;}
API(jlong,load)(JNIEnv*,jobject,jint fd,jboolean embedding){
    try {
        static bool init=[](){llama_backend_init();return true;}();
        char magic[4];struct stat st{};
        if(fstat(fd,&st)||st.st_size<100000000||st.st_size>5400000000LL||
           pread(fd,magic,4,0)!=4 || string(magic,4)!="GGUF")return 0;
        unique_ptr<FILE,decltype(&fclose)> file(fdopen(dup(fd),"rb"),fclose);
        if(!file)return 0;
        auto e=make_unique<Engine>();
        auto p=llama_model_default_params();
        p.n_gpu_layers=0;p.use_mmap=true;
        p.use_extra_bufts=st.st_size<1900000000;
        e->model=llama_model_load_from_file_ptr(file.get(),p);
        if(!e->model)return 0;
        auto v=llama_model_get_vocab(e->model);
        char arch[64]={};llama_model_meta_val_str(e->model,"general.architecture",arch,sizeof(arch));
        e->jp=string(arch)=="llama"&&llama_vocab_n_tokens(v)==196608&&
              string(llama_vocab_get_text(v,10))=="<|start|>";
        e->gemma=string(arch)=="gemma4";
        if(!e->jp && !e->gemma && string(arch)!="qwen3")return 0;
        char family[128]={};
        llama_model_meta_val_str(e->model,"general.basename",family,sizeof(family));
        if(embedding!=(string(family)=="qwen3-embedding"))return 0;
        auto c=llama_context_default_params();
        c.n_ctx=e->jp?1024:2048;c.n_batch=128;c.n_ubatch=128;
        if(embedding){
            c.embeddings=true;
            c.pooling_type=LLAMA_POOLING_TYPE_LAST;
            c.n_ctx=c.n_batch=c.n_ubatch=512;
        }
        int cores=sysconf(_SC_NPROCESSORS_ONLN); e->threads=std::max(1,std::min(6,cores-2)); c.n_threads=c.n_threads_batch=e->threads;c.flash_attn_type=LLAMA_FLASH_ATTN_TYPE_ENABLED;
        // Limit the KV working set when a large, memory-mapped model shares RAM with Android.
        if(!embedding&&!e->gemma&&st.st_size>3000000000LL)c.type_k=c.type_v=GGML_TYPE_Q8_0;
        if(e->jp||(!embedding&&st.st_size>3500000000LL)){
            // On large GGUFs, prefetch the next layers and retain the hot tail.
            e->paging.init(e->model);c.cb_eval=Paging::eval;c.cb_eval_user_data=&e->paging;
        }
        c.abort_callback=[](void* p){
            if(blocked){((Engine*)p)->interrupted=true;return true;}
            return stopped.load();
        };
        c.abort_callback_data=e.get();
        e->ctx=llama_init_from_model(e->model,c);
        if(!e->ctx)return 0;
        auto tp=ggml_threadpool_params_default(e->threads);
        // Keep worker threads alive across decode calls. Let Android schedule if constrained.
        cpu_set_t mask;CPU_ZERO(&mask);
        if(!embedding&&sched_getaffinity(0,sizeof(mask),&mask)==0){
            bool ok=true;for(int i=2;i<8;i++)ok&=CPU_ISSET(i,&mask);
            if(ok && e->threads==6){e->originalMask=mask;e->pinned=true;for(int i=2;i<8;i++)tp.cpumask[i]=true;tp.strict_cpu=true;}
        }
        tp.poll=0; // Sleep rather than spin between paced tokens.
        e->pool=ggml_threadpool_new(&tp);
        if(e->pool)llama_attach_threadpool(e->ctx,e->pool,nullptr);
        return (jlong)e.release();
    } catch(...){return 0;}
}
// Separate context: a lookup must never invalidate the chat model's prefix cache.
API(jfloatArray,embed)(JNIEnv* j,jobject,jlong ptr,jbyteArray input){
    auto e=(Engine*)ptr;
    if(!e)return nullptr;
    try{
        string text(j->GetArrayLength(input),0);
        j->GetByteArrayRegion(input,0,text.size(),(jbyte*)text.data());
        const auto vocab=llama_model_get_vocab(e->model);
        vector<llama_token> tokens(text.size()+8);
        int n=llama_tokenize(vocab,text.data(),text.size(),tokens.data(),tokens.size(),true,false);
        if(n<=0)return nullptr;
        if(tokens[n-1]!=llama_vocab_eos(vocab))tokens[n++]=llama_vocab_eos(vocab);
        const int length=min(n,(int)llama_n_ctx(e->ctx));
        for(;;){
            if(!permit())return nullptr;
            e->interrupted=false;
            e->reset();
            if(!llama_decode(e->ctx,llama_batch_get_one(tokens.data()+n-length,length)))break;
            if(!e->interrupted||stopped)return nullptr;
        }
        const float* values=llama_get_embeddings_seq(e->ctx,0);
        if(!values)return nullptr;
        int dim=llama_model_n_embd_out(e->model);
        auto result=j->NewFloatArray(dim);
        if(result)j->SetFloatArrayRegion(result,0,dim,values);
        return result;
    }catch(...){return nullptr;}
}
static jint attempt(JNIEnv* j,jobject self,jlong ptr,jbyteArray input,jint limit,jboolean fresh,jfloat temperature,jfloat penalty){
    auto e=(Engine*)ptr;
    try{
        auto v=llama_model_get_vocab(e->model);
        auto ctx=e->ctx;
        auto cls=j->GetObjectClass(self);
        auto emit=j->GetMethodID(cls,"emit","([BI)V");
        auto pace=j->GetMethodID(cls,"beforeBatch","(II)I");
        auto measure=j->GetMethodID(cls,"batchDone","(ZIJI)V");
        if(!emit||!pace||!measure)return -2;
        e->interrupted=false;
        auto compute=[&](llama_token* data,int len,int pending,int generated)->int{
            if(!permit())return 2;
            int spec=j->CallIntMethod(self,pace,pending,generated);
            if(j->ExceptionCheck())return -2;
            if(!permit(spec>>8))return 2;
            int workers=std::clamp(spec&255,1,e->threads);
            llama_set_n_threads(ctx,workers,workers);
            auto start=chrono::steady_clock::now();
            int result=e->append(data,len);
            auto ms=chrono::duration_cast<chrono::milliseconds>(chrono::steady_clock::now()-start).count();
            if(!result)j->CallVoidMethod(self,measure,(jboolean)(pending>0),len,(jlong)ms,workers);
            return result;
        };
        string text(j->GetArrayLength(input),0);
        j->GetByteArrayRegion(input,0,text.size(),(jbyte*)text.data());
        int cap=llama_n_ctx(ctx);
        vector<llama_token> tok(cap);
        int n=llama_tokenize(v,text.data(),text.size(),tok.data(),cap,true,true);
        if(n<=0 || n+limit>cap)return -1;
        // Keep only the exact token prefix; re-evaluate at least one token for fresh logits.
        int same=0;
        if(!fresh)while(same<n-1&&same<(int)e->cached.size()&&tok[same]==e->cached[same])same++;
        if(!same||!llama_memory_seq_rm(llama_get_memory(ctx),0,same,-1)){
            e->reset();same=0;
        }else e->cached.resize(same);
        for(int i=same;i<n;i+=128){
            if(!permit())return 2;
            int rc=compute(tok.data()+i,min(128,n-i),n-i,0);if(rc)return rc;
        }
        // Only penalize repetitions within this answer. Do not penalize words in the
        // user's message or in examples, which may be needed to answer the question.
        unique_ptr<llama_sampler,decltype(&llama_sampler_free)> sampler(
            llama_sampler_chain_init(llama_sampler_chain_default_params()),llama_sampler_free);
        if(temperature>0){
            llama_sampler_chain_add(sampler.get(),llama_sampler_init_top_k(40));
            if(penalty!=1.0f)llama_sampler_chain_add(sampler.get(),llama_sampler_init_penalties(limit,penalty,0,0));
            llama_sampler_chain_add(sampler.get(),llama_sampler_init_top_p(0.9f,1));
            llama_sampler_chain_add(sampler.get(),llama_sampler_init_temp(temperature));
            llama_sampler_chain_add(sampler.get(),llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
        }else llama_sampler_chain_add(sampler.get(),llama_sampler_init_greedy());
        string reply;
        for(int i=1;i<=limit;i++){
            if(!permit())return 2;
            auto t=llama_sampler_sample(sampler.get(),ctx,-1);
            if(llama_vocab_is_eog(v,t)||(e->jp&&(t==11||t==10||t==9||t==13)))return 0;
            char piece[4096];
            int len=llama_token_to_piece(v,t,piece,sizeof(piece),0,false);
            if(len<0)return -2;
            reply.append(piece,len);
            auto out=j->NewByteArray(reply.size());
            if(!out)return -2;
            j->SetByteArrayRegion(out,0,reply.size(),(const jbyte*)reply.data());
            j->CallVoidMethod(self,emit,out,i);
            j->DeleteLocalRef(out);
            if(j->ExceptionCheck())return -2;
            if(i<limit){int rc=compute(&t,1,0,i);if(rc)return rc;}
        }
        return 1;
    }catch(...){e->reset();return -2;}
}

API(jint,run)(JNIEnv* j,jobject self,jlong ptr,jbyteArray input,jint limit,jboolean fresh,jfloat temperature,jfloat penalty){
    // If paused during a graph, discard its partial KV state. Only the
    // interrupted decode is retried, not the entire job or its DB writes.
    while(permit()){
        if(j->PushLocalFrame(8)<0)return -2;
        int rc=attempt(j,self,ptr,input,limit,fresh,temperature,penalty);
        j->PopLocalFrame(nullptr);
        if(rc!=RETRY||j->ExceptionCheck())return rc;
        auto cls=j->GetObjectClass(self);
        auto reset=j->GetMethodID(cls,"restartDecode","()V");
        j->DeleteLocalRef(cls);
        if(!reset)return -2;
        j->CallVoidMethod(self,reset);
        if(j->ExceptionCheck())return -2;
    }
    return 2;
}
