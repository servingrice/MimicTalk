package jp.local.probe;

/** Text-only templates. llama_tokenize adds the BOS from the GGUF when needed. */
enum ChatFormat {
    QWEN, LLM_JP, GEMMA;
    String system(String rules){
        String s=escape(rules);
        switch(this){
            case GEMMA:return "<|turn>system\n"+s+"<turn|>\n";
            case LLM_JP:return "<|start|>developer<|message|># Instructions\n\n"+s+"<|end|>";
            default:return "<|im_start|>system\n"+s+"<|im_end|>\n";
        }
    }
    private String start(String s){
        switch(this){
            case GEMMA:return "<|turn>user\n"+escape(s)+"<turn|>\n<|turn>model\n";
            case LLM_JP:return "<|start|>user<|message|>"+escape(s)+"<|end|><|start|>assistant<|channel|>final<|message|>";
            default:return "<|im_start|>user\n"+escape(s)+"<|im_end|>\n<|im_start|>assistant\n";
        }
    }
    String question(String s){
        return start(s)+(this==QWEN?"<think>\n\n</think>\n\n":"");
    }
    String end(){
        return this==GEMMA?"<turn|>\n":this==LLM_JP?"<|end|>":"<|im_end|>\n";
    }
    String pair(String q,String reply){return start(q)+escape(reply)+end();}
    static String escape(String s){
        return s.replace("<|","＜|").replace("|>","|＞").replace("<think","＜think").replace("</think","＜/think")
            .replace("<bos>","＜bos＞").replace("<eos>","＜eos＞").replace("<pad>","＜pad＞");
    }
}
