package jp.local.probe;

import java.util.*;
import java.util.regex.Pattern;

/** Local chat only. Do not feed rejected completions into the next prompt. */
final class JapaneseReply {
    static final int INVALID=-3, LIMIT=120;
    static final float TEMPERATURE=.6f, REPEAT_PENALTY=1.08f;
    static final Pattern KANA=Pattern.compile("[ぁ-ゖァ-ヺ]");
    static final Pattern SHORT=Pattern.compile("^(了解|大丈夫|感謝|同感|賛成|最高|本当|当然|明日|今日|今夜|週末|無理|残念|何時|何分|何処|何|[0-9０-９]{1,2}時([0-9０-９]{1,2}分)?)[。？！!?〜笑w]*$");
    static final Pattern META=Pattern.compile("(?i)<\\||</?think|\\uFFFD|(?:^|\\n)\\s*(?:AI|user|assistant|system|自分|相手|友人|返信例?|回答|質問例?)\\s*[:：]|返信本文|相手の発言|チャットの返信|言語モデル|プロンプト");
    static final Pattern LOOP=Pattern.compile("(.{2,20})\\1{2,}|(.{7,40})\\2|([ぁ-ゖァ-ヺ一-龯])\\3{5,}",Pattern.DOTALL);
    static boolean readable(String s){
        if(s.isEmpty()||META.matcher(s).find()||LOOP.matcher(s).find())return false;
        if(SHORT.matcher(s).matches())return true;
        if(!KANA.matcher(s).find())return false;
        int japanese=0,other=0;
        for(int i=0;i<s.length();){
            int c=s.codePointAt(i);i+=Character.charCount(c);
            if(!Character.isLetter(c))continue;
            Character.UnicodeScript script=Character.UnicodeScript.of(c);
            if(script==Character.UnicodeScript.HIRAGANA||script==Character.UnicodeScript.KATAKANA||
               script==Character.UnicodeScript.HAN)japanese++;
            else if(c!='ー')other++;
        }
        return japanese>=2&&other<=Math.max(5,japanese);
    }
    static String tail(String s,int limit){
        return s.codePointCount(0,s.length())<=limit?s:s.substring(s.offsetByCodePoints(s.length(),-limit));
    }
    static final class Result {
        final int code,tokens;
        final String text;
        Result(int code,String text,int tokens){
            this.code=code;this.text=text.trim();this.tokens=tokens;
        }
    }
    interface Decoder { Result decode(String prompt); }

    static String normalized(String s){
        return s.replaceAll("[\\s\\p{P}　]+","").toLowerCase(Locale.ROOT);
    }
    static final Pattern GREETING=Pattern.compile("おはよ|こんにちは|こんばんは|おやすみ|またね|バイバイ|さよなら");
    static final Pattern HELLO=Pattern.compile("^(?:おは(?:よ[うーっ]?|っす)?|こんにちは|こんばんは)[！!。〜ーっ笑w\\s]*$");
    static final Pattern SERVICE=Pattern.compile("何か(?:ご興味|お手伝い|お困り|ご質問|お役に)|お手伝いしましょうか|ご用件|お気軽に(?:お|ご)|どのようなご|お問い合わせください");
    static String opening(String input){
        String s=input.trim();
        if(!HELLO.matcher(s).matches())return "";
        return s.startsWith("お")?"おは":s.startsWith("こんに")?"こんに":"こんばん";
    }
    static boolean matchesTime(String input,String answer){
        String start=opening(input);
        if(answer.contains(start))return true;
        return start.equals("おは")&&answer.matches("(?s).*(おっは|はよ|オハ|眠い|起き|朝|早い).*");
    }
    // On retry, prefill the first syllables of a greeting in the assistant turn.
    // The model still chooses the ending and any subsequent bubbles.
    static Result greet(String start,Result r){
        if(start.isEmpty()||r.code!=0&&r.code!=1||r.text.isEmpty())return r;
        String s=r.text.startsWith(start)?r.text:start+r.text;
        if(s.length()>32||SERVICE.matcher(s).find()){
            int end=0;
            while(end<s.length()&&"！!。？?\\n".indexOf(s.charAt(end))<0)end++;
            if(end<s.length()&&end>=3)s=s.substring(0,end+1).trim();
        }
        return new Result(r.code,s,r.tokens);
    }
    static final Pattern BROKEN_END=Pattern.compile("(?:食べ|飲み|行き|会い|帰り|見|やり|し)たいだ(?:よ|ね)");
    static boolean usable(String q,String answer){
        if(!readable(answer)||BROKEN_END.matcher(answer).find()||SERVICE.matcher(answer).find()||Persona.SECRET.matcher(answer).find())return false;
        if(Conversation.kind(q)==0&&!GREETING.matcher(q).find()&&GREETING.matcher(answer).find())return false;
        String a=normalized(answer);
        String input=normalized(q);
        if(input.length()>=3&&a.equals(input)&&!HELLO.matcher(q.trim()).matches())return false;
        if(input.length()>=7&&a.contains(input)&&a.length()>=input.length()*1.5)return false;
        return !answer.matches("(?s).*[、,:：・（「]$");
    }

    // Keep context for elliptical follow-ups. A self-contained change of subject
    // must not turn the last assistant message into an unrelated reply template.
    static final Pattern REFERENCE=Pattern.compile("^(?:それ|その|そこ|あれ|あの件|さっき|じゃあ|じゃ、|なら|あとで|続き|どうして|どうする|なんで|いつ|何時|どこ|どっち|ほかに|他に|もう少し|もっと詳しく)");
    static boolean follows(String input,List<String[]> history){
        if(history.isEmpty()||HELLO.matcher(input.trim()).matches())return false;
        String t=input.trim();
        if(t.matches("(?s)^(ところで|話変わる|話は変わる|別件|そういえば).*"))return false;
        if(normalized(t).length()<=5||REFERENCE.matcher(t).find()||Conversation.kind(t)==2)return true;
        Set<String> topic=Persona.grams(t);
        for(String[] turn:history){
            Set<String> common=Persona.grams(turn[0]+"。"+turn[1]);
            common.retainAll(topic);
            if(common.size()>=2||common.stream().anyMatch(w->w.matches(".*[一-龯ァ-ヺ].*")))return true;
        }
        return false;
    }
    static boolean repeats(String answer,String last){
        if(last.isEmpty())return false;
        String a=normalized(answer),b=normalized(last);
        if(a.equals(b)||Math.min(a.length(),b.length())>=4&&(a.contains(b)||b.contains(a)))return true;
        String first=normalized(answer.split("\\|\\|",2)[0]);
        return first.length()>=4&&first.equals(normalized(last.split("\\|\\|",2)[0]));
    }

    // Only the prefix is constant. The exact token cache in probe.cpp also reuses
    // any unchanged turns that happen to follow it.
    interface Judge { double affinity(String text); }
    static double quality(Result r,String input,String last,int count,int target,Judge judge){
        if(!valid(r,input))return Double.NEGATIVE_INFINITY;
        double similarity=0;
        try{
            double value=judge.affinity(r.text);
            if(Double.isFinite(value))similarity=value;
        }catch(IllegalStateException unavailable){
            // Optional ranking must not discard a valid reply on encoder failure.
        }
        return 16*similarity+score(input,r.text,last)
            -distance(r.text,count,target)*6.0/Math.max(4,target)
            -(echo(input,r.text)?10:0);
    }
    static Result generate(Persona style,String input,ChatFormat format,boolean starter,
                           List<String[]> history,List<Retrieval.Pair> hits,Decoder decoder){
        return generate(style,input,format,starter,history,hits,0,decoder);
    }
    static int length(String s){return s.codePointCount(0,s.length());}
    // Remove only a standalone copy at the start, before selecting bubbles.
    // Never turn a truncated answer into a completed one or relax validation.
    static Result withoutQuote(Result r,String input){
        // Small models sometimes echo the speaker label from a retry instruction.
        if(r.text.startsWith("友人：")||r.text.startsWith("友人:"))
            r=new Result(r.code,r.text.substring(3),r.tokens);
        String key=normalized(input);
        if(r.code<0||r.code==2||key.length()<4||!normalized(r.text).startsWith(key))return r;
        String text=r.text;
        for(int i=0;i<text.length();i++){
            if("。！？!?」』\n|｜".indexOf(text.charAt(i))<0)continue;
            if(!normalized(text.substring(0,i)).equals(key))continue;
            String tail=text.substring(i).replaceFirst("^[。！？!?」』\\s|｜]+","").trim();
            if(tail.matches("^(って|という|と言|と聞|ですか|だと).*"))return r;
            if(!tail.isEmpty()&&usable(input,tail)&&!echo(input,tail))return new Result(r.code,tail,r.tokens);
        }
        return r;
    }
    // If a new time or quantity is given, don't copy a different one verbatim
    // from an old example. The retry omits the examples and the imported tail.
    static final Pattern NUMBER=Pattern.compile("[0-9０-９]+");
    static boolean copiedDetail(String input,String answer,String inherited,List<Retrieval.Pair> hits){
        if(!NUMBER.matcher(input).find())return false;
        for(String part:answer.split("\\|\\|")){
            String text=normalized(part);
            if(text.length()<4)continue;
            java.util.regex.Matcher m=NUMBER.matcher(part);
            while(m.find())if(!input.contains(m.group())){
                if(normalized(inherited).contains(text))return true;
                for(Retrieval.Pair hit:hits)if(normalized(hit.reply).contains(text))return true;
            }
        }
        return false;
    }
    static Result shape(Result r,int count,int target){
        if(count==0||r.code<0||r.code==2)return r;
        List<String> parts=new ArrayList<>();
        int cap=Math.max(6,(target*3+1)/2);
        for(String raw:r.text.split("(?:\\|\\||｜｜|\\r?\\n)+")){
            String text=raw.trim();
            if(text.isEmpty())continue;
            if(length(text)>cap||count>1){
                for(String sentence:text.split("(?<=[。!?！？])(?=[^。!?！？])")){
                    if(!sentence.trim().isEmpty())parts.add(sentence.trim());
                }
            }else parts.add(text);
        }
        if(parts.isEmpty())return r;
        if(parts.size()<count&&length(parts.get(0))>target){
            String[] clauses=parts.get(0).split("(?<=、|けど|だよね|だよ|だね)(?=.{3})",2);
            if(clauses.length==2&&length(clauses[0])>=3){
                parts.set(0,clauses[0].replaceFirst("、$",""));
                parts.add(1,clauses[1]);
            }
        }
        boolean complete=parts.size()>count;
        if(complete)parts=parts.subList(0,count);
        return new Result(complete?0:r.code,String.join("||",parts),r.tokens);
    }
    static int distance(String text,int count,int target){
        if(count==0)return 0;
        String[] parts=text.split("\\|\\|");
        int d=Math.abs(parts.length-count)*target;
        for(String part:parts)d+=Math.abs(length(part)-target);
        return d;
    }
    static Result generate(Persona style,String input,ChatFormat format,boolean starter,
                           List<String[]> history,List<Retrieval.Pair> hits,int count,Decoder decoder){
        return generate(style,input,format,starter,history,hits,count,null,decoder);
    }
    static Result generate(Persona style,String input,ChatFormat format,boolean starter,
                           List<String[]> history,List<Retrieval.Pair> hits,int count,Judge judge,Decoder decoder){
        return generate(style,input,format,starter,history,hits,count,judge,
            style.dialect.choose(style,input,hits,0,0),decoder);
    }
    static Result generate(Persona style,String input,ChatFormat format,boolean starter,
                           List<String[]> history,List<Retrieval.Pair> hits,int count,Judge judge,
                           Dialect.Choice dialect,Decoder decoder){
        String head=style.prefix(format);
        String voice=dialect.hint();
        if(!voice.isEmpty())voice+="\n";
        int target=style.average();
        String size=count==0?"":"【返信形式】"+(count==1?"一言だけ。分割しない。":count+"通に分け、間を||で区切る。")
            +"\n";
        List<String> examples=new ArrayList<>();
        if(!starter)for(Retrieval.Pair ex:hits){
            if(examples.size()==Retrieval.TOP)break;
            examples.add(format.pair("【過去の参考例】"+tail(ex.trigger,100),Persona.clip(ex.reply,120)));
        }
        String last="";
        List<String[]> clean=new ArrayList<>();
        if(!starter)for(String[] turn:history)if(usable(turn[0],turn[1]))clean.add(turn);
        List<String> past=new ArrayList<>();
        boolean hello=!starter&&HELLO.matcher(input.trim()).matches();
        boolean follow=follows(input,clean);
        // A standalone greeting starts a fresh exchange, even inside the 45-minute window.
        if(!hello)for(String[] turn:clean){
            past.add(format.pair((follow?"":"【前の話題】")+tail(turn[0],240),turn[1]));
            last=turn[1];
        }
        String inherited=!starter&&history.size()<4?style.inheritedTail():"";
        String current=input;
        Result first;
        while(true){
            first=decoder.decode(head+String.join("",examples)+String.join("",past)+format.question(size+voice+inherited+current));
            if(first.code!=-1)break;
            if(!inherited.isEmpty())inherited="";
            else if(!past.isEmpty())past.remove(0);
            else if(!examples.isEmpty())examples.remove(examples.size()-1);
            else if(current.codePointCount(0,current.length())>400)current=tail(current,400);
            else break;
        }
        if(first.code==2||first.code<-1)return first;

        first=shape(withoutQuote(first,input),count,target);
        if(copiedDetail(input,first.text,inherited,hits))first=new Result(0,"",0);
        boolean good=valid(first,input);
        boolean question=Conversation.kind(input)==0;
        boolean weak=good&&(dialect.penalty(first.text)>0||count>0&&(first.text.split("\\|\\|").length!=count||distance(first.text,count,target)>target/2)
            ||repeats(first.text,last)||hello&&(!matchesTime(input,first.text)||first.text.length()>32)
            ||first.text.length()>52||first.text.contains("**")||echo(input,first.text)
            ||question&&(first.text.length()<Math.min(6,target/2)||Conversation.kind(first.text)==0));
        boolean rank=judge!=null&&!hello&&!starter&&count>0;
        if(good&&!weak&&(!rank||distance(first.text,count,target)<=1))return first;

        // Retry without noisy evidence while retaining the same role and manual.
        String hint=starter?"新しい話題で自然な一言だけ。":"次の文に日本語で一言だけ答えて。挨拶や呼びかけは不要。\n";
        if(hello)hint="友人からの挨拶です。同じ時間帯の挨拶を自然に返してください。\n";
        if(count>0)hint=size+(hello?hint:echo(input,first.text)?"元の発言を引用せず相手に返事をする。\n":"短く自然な日本語で返す。\n");
        String start=hello?opening(input):"";
        if(!hello&&echo(input,first.text)){
            // Repeating a whole statement is not a response. Ask for a reaction
            // without reproducing the data or inventing a commitment.
            hint="友人からのメッセージに、受け取った側として短く反応して。元の文や数字は復唱しない。\n友人：";
        }
        if(rank&&good&&!echo(input,first.text)){
            hint=(question?"聞かれたことに直接答えて。":"友人の話の内容にひと言リアクションして。")
                +"復唱せず、"+target+"文字以内の短い返事"+(count>1?"を"+count+"通、||で区切って":"だけ")+"。\n友人：";
        }
        hint=voice+hint;
        Result second=greet(start,decoder.decode(head+format.question(hint+tail(input,400))+start));
        if(second.code==-1)second=decoder.decode(head+format.question(hint+tail(input,180)));
        if(second.code==2)return second;
        second=shape(withoutQuote(second,input),count,target);
        if(rank&&(good||valid(second,input))){
            double a=quality(first,input,last,count,target,judge)-dialect.penalty(first.text);
            double b=quality(second,input,last,count,target,judge)-dialect.penalty(second.text);
            Result best=b>a?second:first;
            if(dialect.penalty(best.text)==0&&distance(best.text,count,target)<=target/3&&!echo(input,best.text))return best;
            String brief="「"+tail(input,240)+"」への返信。話題に合う短い日本語で、"
                +(count>1?count+"通を||で分けて、各":"一言だけ")+target+"文字程度。説明なし。";
            if(length(best.text)>target*count&&!echo(input,best.text)){
                brief="次の返事を意味を変えずに短くして。"+(count>1?"各"+target+"文字以内、区切りは||。":target+"文字以内。")
                    +"短くした文だけ書いて。\n"+best.text;
            }else if(echo(input,best.text)){
                brief="「"+tail(input,240)+"」に短く反応して。復唱せず、相づちだけ。";
            }
            Result extra=shape(withoutQuote(decoder.decode(head+format.question(voice+brief)),input),count,target);
            if(extra.code==2)return extra;
            return quality(extra,input,last,count,target,judge)-dialect.penalty(extra.text)>Math.max(a,b)?extra:best;
        }
        if(valid(second,input)&&(!good||score(input,second.text,last)-dialect.penalty(second.text)-distance(second.text,count,target)>
            score(input,first.text,last)-dialect.penalty(first.text)-distance(first.text,count,target)))return second;
        if(good)return first;
        if(second.code<0)return second;
        // A small model may echo the formatting instructions. Retry with just
        // the original message before giving up, retaining the same persona.
        if(count>0){
            boolean copied=echo(input,first.text)||echo(input,second.text);
            String request=copied?"次は友達から届いた文です。繰り返さず、受け取った側の返事だけを一言書いて。\n「"+tail(input,240)+"」":tail(input,240);
            if(copied&&Conversation.kind(input)!=0)
                request="「"+tail(input,240)+"」に対する短い相づちを一つ。返事だけ。予定を勝手に決めない。";
            Result plain=shape(withoutQuote(decoder.decode(head+format.question(request)),input),count,target);
            if(plain.code==2||valid(plain,input))return plain;
        }
        return new Result(INVALID,"",0);
    }
    static boolean valid(Result r,String q){
        return (r.code==0||r.code==1&&r.text.matches("(?s).*[。！？!?]$"))&&r.tokens>0&&usable(q,r.text);
    }
    static boolean echo(String input,String answer){
        String q=normalized(input);
        String a=normalized(answer);
        return q.length()>=5&&(a.contains(q)||a.length()>=5&&a.length()*3>=q.length()*2&&q.contains(a));
    }
    static int score(String input,String answer,String last){
        int score=answer.length()>=6?1:0;
        if(HELLO.matcher(input.trim()).matches()&&matchesTime(input,answer))score+=5;
        if(echo(input,answer)||answer.contains("**")||answer.length()>52)score-=2;
        if(repeats(answer,last))score-=3;
        if(Conversation.kind(input)==0&&Conversation.kind(answer)!=0)score+=2;
        if(!Collections.disjoint(Persona.grams(input),Persona.grams(answer)))score++;
        return score;
    }
}
