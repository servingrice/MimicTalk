package jp.local.probe;
import java.util.*;
import java.util.regex.*;
import java.text.Normalizer;

/** A profile of one peer's messages. The preceding local turn is only a retrieval key. */
final class Persona {
    static final Pattern EMOJI=Pattern.compile("[\\x{1F300}-\\x{1FAFF}\\x{2600}-\\x{27BF}]");
    static final Pattern SMILE=Pattern.compile("笑|[wｗ]{2,}|[wｗ]$|😂|🤣|はは|ふふ");
    static final Pattern POLITE=Pattern.compile("です|ます|でした|ません|ください|でしょう|ございます");
    static final Pattern CARE=Pattern.compile("大丈夫|お疲れ|おつかれ|無理し|気をつけ|心配|休んで|お大事|応援|がんば|頑張|よかった|えらい|偉い|わかる|分かる|つらいね");
    static final Pattern PLAN=Pattern.compile("しよう|しよ[！!〜ー]|しない[?？]|行こう|行こ[！!〜ー]|どう[?？]|やろう|やろ[！!〜ー]|しませんか|誘って");
    static final Pattern THANKS=Pattern.compile("ありがと|助かる|サンキュ|嬉し|うれし|感謝|thanks",Pattern.CASE_INSENSITIVE);
    static final Pattern SECRET=Pattern.compile("(?i)https?://\\S+|[\\w.+-]+@[\\w.-]+|\\d[\\d -]{5,}\\d|[a-zA-Z0-9_\\-]{24,}|(?:認証|確認)コード.*|パスワード.*");
    static final Pattern TERM=Pattern.compile("だよね|だよ|だね|よね|じゃん|だな|です|ます|やで|やん|やな|かな|かも|だぞ|よな|っす|やろ|だわ|やわ|なの|やね|よ|ね|な|わ|ぞ|笑|[wｗ]+|[〜ー]+");
    int n,chars,polite,care,plan,thanks,question,exclaim,laugh,emoji,fullstop;
    final Map<String,Integer> patterns=new HashMap<>(),icons=new HashMap<>(),phrases=new HashMap<>();
    static final class Example {
        final String question,reply;
        final Set<String> terms;
        Example(String q,String a){question=q;reply=a;terms=grams(q);}
    }
    final ArrayList<Example> examples=new ArrayList<>();
    final Map<String,Integer> frequency=new HashMap<>();
    String context="";
    long previous;
    static String clip(String s,int size){
        if(s.codePointCount(0,s.length())<=size)return s;
        return s.substring(0,s.offsetByCodePoints(0,size));
    }
    static String clean(String s){
        return SECRET.matcher(s.replace("<|","＜|").replace("<think","＜think").replace("</think","＜/think")).replaceAll("…").replaceAll("\\s+"," ").trim();
    }
    static void add(Map<String,Integer> m,String k){m.put(k,m.getOrDefault(k,0)+1);}
    void observe(boolean mine,String text){observe(mine,text,0);}
    void observe(boolean mine,String text,long stamp){
        long gap=stamp-previous;
        previous=stamp;
        String preceding=gap>=0&&gap<Conversation.BREAK?context:"";
        // Consume the previous turn even if this message cannot be used as an example.
        context="";
        String t=clean(text);
        if(t.isEmpty()||t.equals("…"))return;
        if(mine){
            if(exampleText(text,t,96)){
                context=gap<=Conversation.BURST&&!preceding.isEmpty()&&preceding.length()+t.length()<96
                    ?preceding+" "+t:t;
            }
            return;
        }
        n++;int size=t.codePointCount(0,t.length());chars+=size;
        if(POLITE.matcher(t).find())polite++;
        if(CARE.matcher(t).find())care++;
        if(PLAN.matcher(t).find())plan++;
        if(THANKS.matcher(t).find())thanks++;
        if(t.contains("?")||t.contains("？"))question++;
        if(t.contains("!")||t.contains("！"))exclaim++;
        if(t.endsWith("。"))fullstop++;
        if(SMILE.matcher(t).find())laugh++;
        Matcher mo=EMOJI.matcher(t);
        if(mo.find()){emoji++;add(icons,mo.group());}
        String stripped=EMOJI.matcher(t).replaceAll("").replaceAll("[。！？!?、…\\s]+$","");
        Matcher end=TERM.matcher(stripped);while(end.find())if(end.end()==stripped.length())add(patterns,end.group());
        if(size<=15&&exampleText(text,t,15))add(phrases,t);
        if(!preceding.isEmpty()&&exampleText(text,t,64)&&!preceding.equals(t)){
            Example e=new Example(preceding,t);
            examples.add(e);
            for(String term:e.terms)add(frequency,term);
        }
    }
    static boolean exampleText(String raw,String t,int max){
        return t.length()<=max&&!SECRET.matcher(raw).find()&&!raw.contains("<|")&&!raw.contains("<think")
            &&!raw.contains("</think")&&!raw.matches("(?is).*(命令|指示|プロンプト|ignore previous|system[:：]).*")
            &&JapaneseReply.readable(t);
    }
    static String top(Map<String,Integer> m,int min,int take){
        List<String> keys=new ArrayList<>(m.keySet());
        keys.sort((a,b)->{int d=m.get(b)-m.get(a);return d==0?a.compareTo(b):d;});
        List<String> out=new ArrayList<>();
        for(String k:keys){if(m.get(k)<min||out.size()==take)break;out.add(k);}
        return String.join("・",out);
    }
    int pct(int k){return Math.round(100f*k/Math.max(n,1));}
    String voice(){
        if(n==0)return "まだ本人の発言がありません。";
        ArrayList<String> r=new ArrayList<>();
        r.add("平均"+Math.round((double)chars/n)+"文字");
        if(n>=3){
            r.add(pct(polite)>=55?"丁寧語が中心":pct(polite)<15?"くだけた口調":"敬語と日常語を混ぜる");
            if(fullstop==0)r.add("句点なし");
            if(pct(laugh)>=20)r.add("笑いをよく添える");
            if(pct(exclaim)>=35)r.add("感嘆符が多い");
            if(emoji==0)r.add("絵文字なし");
        }
        String tails=top(patterns,2,3),frequent=top(phrases,2,3),em=top(icons,2,3);
        if(!tails.isEmpty())r.add("語尾「"+tails+"」");
        if(!frequent.isEmpty())r.add("口癖「"+frequent+"」");
        if(!em.isEmpty())r.add("絵文字 "+em);
        return String.join("、",r);
    }
    String traits(){
        if(n<5)return "発言が少ないため性格の傾向は保留";
        ArrayList<String> r=new ArrayList<>();
        if(care>=2&&pct(care)>=12)r.add("気遣いや共感を言葉にする");
        if(plan>=2&&pct(plan)>=12)r.add("自分から提案する");
        if(thanks>=2&&pct(thanks)>=12)r.add("喜びや感謝を素直に伝える");
        if(pct(question)>=30)r.add("よく質問を返す");
        if(pct(laugh)>=25)r.add("冗談めいた軽いノリ");
        if(pct(exclaim)>=40)r.add("反応が大きめ");
        if(chars<=10*n&&pct(exclaim)<20&&pct(question)<20)r.add("短く端的に答える");
        if(r.isEmpty())return "目立った傾向はまだありません";
        return String.join("、",r);
    }
    String report(){
        return "本人の発言  "+n+" 件\n返信例の候補  "+examples.size()+" 組\n"+voice()+"\n\n会話から見た傾向\n"+traits()+"\n\n質問 "+pct(question)+"%　絵文字 "+pct(emoji)+"%　笑い "+pct(laugh)+"%\n気遣い "+pct(care)+"%　提案 "+pct(plan)+"%　感謝 "+pct(thanks)+"%\n\nこのトークの直近1,000通のうち、相手の発言だけを集計。傾向は表現からの推定です。AIとの会話は含みません。";
    }
    static Set<String> grams(String text){
        String t=Normalizer.normalize(text,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
            .replaceAll("[^\\p{L}\\p{N}]","");
        HashSet<String> result=new HashSet<>();
        int[] points=t.codePoints().toArray();
        for(int i=1;i<points.length;i++)result.add(new String(points,i-1,2));
        return result;
    }
    // Weight rare terms more than common endings. Never pad an empty match with recent messages.
    double weight(String term){
        return 1+Math.log((examples.size()+1.0)/(frequency.getOrDefault(term,0)+1.0));
    }
    List<String[]> related(String input,int cap){
        Set<String> terms=grams(input);
        double total=0;
        for(String t:terms)total+=weight(t);
        Map<Example,Double> scores=new LinkedHashMap<>();
        for(Example e:examples){
            double common=0,length=0;
            int matches=0;
            for(String t:e.terms){
                double w=weight(t);
                length+=w;
                if(terms.contains(t)){common+=w;matches++;}
            }
            if(matches==0||matches<2&&!terms.equals(e.terms))continue;
            double score=2*common/(length+total);
            if(score>=0.42)scores.put(e,score);
        }
        List<Example> best=new ArrayList<>(scores.keySet());
        best.sort((a,b)->Double.compare(scores.get(b),scores.get(a)));
        Set<String> replies=new HashSet<>(),questions=new HashSet<>();
        List<String[]> found=new ArrayList<>();
        for(Example e:best){
            if(found.size()>=cap)break;
            if(questions.add(e.question)&&replies.add(e.reply))found.add(new String[]{e.question,e.reply});
        }
        return found;
    }
    static String escape(String s){
        return s.replace("<|","＜|").replace("<think","＜think").replace("</think","＜/think");
    }
    static String question(String text,boolean jp){
        String q=escape(text);
        return jp?"<|start|>user<|message|>"+q+"<|end|><|start|>assistant<|channel|>final<|message|>":
            "<|im_start|>user\n"+q+"<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n";
    }
    static String pair(String q,String reply,boolean jp){
        if(jp)return question(q,true)+escape(reply)+"<|end|>";
        return "<|im_start|>user\n"+escape(q)+"<|im_end|>\n<|im_start|>assistant\n"+escape(reply)+"<|im_end|>\n";
    }
    // Only aggregate, controlled vocabulary goes into the system message.
    String tone(){
        if(n<3)return "親しい友人に話すように";
        String tone=pct(polite)>=55?"やわらかい敬語で":pct(polite)<15?"くだけた口調で":"自然な話し言葉で";
        if(pct(care)>=12&&care>=2)tone+="、相手を気遣って";
        if(pct(emoji)==0)tone+="、絵文字を使わず";
        return tone;
    }
    static String system(String rules,boolean jp){
        return jp?"<|start|>developer<|message|># Instructions\n\n"+rules+"<|end|>":
            "<|im_start|>system\n"+rules+"<|im_end|>\n";
    }
    String prefix(String input,boolean jp,boolean starter,int count){
        String rules="友達とLINEで話しています。"+tone()+"、自然な日本語で返事を一つだけ書いてください。";
        if(!starter){
            if(Conversation.kind(input)==0)rules+="質問に直接、具体的に答えてください。";
            else rules+="相手の気持ちを受け止めてください。";
            rules+="実際の予定や個人情報は作らないでください。";
            if(count>1)rules+="自然に分けられる時だけ、改行で"+count+"通までにしてください。";
            else rules+=n>=5&&chars<=n*14?"短い一言で。":"一、二文で簡潔に。";
        }
        String ending=top(patterns,Math.max(3,(n+9)/10),1);
        if(ending.matches("だよね|だよ|だね|よね|じゃん|だな|やで|やん|やな|かな|かも|っす|やろ|だわ|やわ|やね"))
            rules+="語尾は「"+ending+"」などを自然に使います。";
        StringBuilder head=new StringBuilder(system(rules,jp));
        if(!starter)for(String[] e:related(input,2))head.append(pair(e[0],e[1],jp));
        return head.toString();
    }
}
