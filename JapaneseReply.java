package jp.local.probe;

import java.util.*;
import java.util.regex.Pattern;

/** Local chat only. Do not feed rejected completions into the next prompt. */
final class JapaneseReply {
    static final int INVALID=-3;
    static final Pattern KANA=Pattern.compile("[ぁ-ゖァ-ヺ]");
    static final Pattern SHORT=Pattern.compile("^(了解|大丈夫|感謝|同感|賛成|最高|本当|当然|明日|今日|今夜|週末|無理|残念|何時|何分|何処|何|[0-9０-９]{1,2}時([0-9０-９]{1,2}分)?)[。？！!?〜笑w]*$");
    static final Pattern META=Pattern.compile("(?i)<\\||</?think|\\uFFFD|(?:^|\\n)\\s*(?:AI|user|assistant|system|自分|相手|返信例?|回答|質問例?)\\s*[:：]|返信本文|相手の発言|チャットの返信|言語モデル|プロンプト");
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
    static boolean usable(String q,String answer){
        if(!readable(answer)||Persona.SECRET.matcher(answer).find())return false;
        String a=normalized(answer);
        String input=normalized(q);
        if(input.length()>=3&&a.equals(input)&&Conversation.kind(q)==0)return false;
        if(input.length()>=7&&a.contains(input)&&a.length()>=input.length()*1.5)return false;
        return !answer.matches("(?s).*[、,:：・（「]$");
    }

    // Keep context for elliptical follow-ups. A self-contained change of subject
    // must not turn the last assistant message into an unrelated reply template.
    static final Pattern REFERENCE=Pattern.compile("^(?:それ|その|そこ|あれ|あの件|さっき|じゃあ|じゃ、|なら|あとで|続き|どうして|どうする|なんで|いつ|何時|どこ|どっち|ほかに|他に|もう少し|もっと詳しく)");
    static boolean follows(String input,List<String[]> history){
        if(history.isEmpty())return false;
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
        return a.equals(b)||Math.min(a.length(),b.length())>=4&&(a.contains(b)||b.contains(a));
    }

    // History consists only of displayed AI turns, not samples from the peer.
    static Result generate(Persona style,String input,boolean jp,boolean starter,int count,
                           List<String[]> history,Decoder decoder){
        StringBuilder past=new StringBuilder();
        String last="";
        List<String[]> clean=new ArrayList<>();
        if(!starter)for(String[] turn:history)if(usable(turn[0],turn[1]))clean.add(turn);
        if(follows(input,clean))for(String[] turn:clean){
            past.append(Persona.pair(tail(turn[0],240),turn[1],jp));
            last=turn[1];
        }
        String head=style.prefix(input,jp,starter,count);
        String turn=Persona.question(input,jp);
        Result first=decoder.decode(head+past+turn);
        if(first.code==-1&&past.length()!=0)first=decoder.decode(head+turn);
        if(first.code==2||first.code<-1)return first;

        boolean good=valid(first,input);
        boolean question=Conversation.kind(input)==0;
        boolean weak=good&&(repeats(first.text,last)
            ||first.text.length()>52||first.text.contains("**")||echo(input,first.text)
            ||question&&(first.text.length()<6||Conversation.kind(first.text)==0));
        if(good&&!weak)return first;

        // A different prompt is essential with greedy decoding. Keep the latest message,
        // without the problematic examples, prior completions, or a failed draft.
        String retry=starter?"日本語で、友人に短く話しかけてください。":
            "友人から届いた次のメッセージに、"+style.tone()+"、日本語の一文で返事をしてください。"
            +(question?"聞かれた内容に直接答えてください。":"")+"説明は不要です。";
        String compact=Persona.system(retry,jp);
        Result second=decoder.decode(compact+Persona.question(tail(input,400),jp));
        if(second.code==-1)second=decoder.decode(compact+Persona.question(tail(input,180),jp));
        if(second.code==2)return second;
        if(valid(second,input)&&(!good||score(input,second.text,last)>score(input,first.text,last)))return second;
        if(good)return first;
        if(second.code<0)return second;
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
        if(echo(input,answer)||answer.contains("**")||answer.length()>52)score-=2;
        if(repeats(answer,last))score-=3;
        if(Conversation.kind(input)==0&&Conversation.kind(answer)!=0)score+=2;
        if(!Collections.disjoint(Persona.grams(input),Persona.grams(answer)))score++;
        return score;
    }
}
