package jp.local.probe;
import java.util.*;
import java.util.regex.*;
import java.text.Normalizer;

/** A profile of one peer's messages. The preceding local turn is only a retrieval key. */
final class Persona {
    int window=ComputePolicy.window(0);
    final Dialect dialect=new Dialect();
    static final String PICTO="[\\x{1F300}-\\x{1F3FA}\\x{1F400}-\\x{1FAFF}\\x{2600}-\\x{27BF}]\\uFE0F?[\\x{1F3FB}-\\x{1F3FF}]?";
    static final Pattern EMOJI=Pattern.compile(PICTO+"(?:\\u200D"+PICTO+")*");
    static final Pattern LAUGH=Pattern.compile("(?:笑|草|(?<![a-zA-Z])[wｗ]+)(?=[笑草wｗ！!？?。〜ー…）)\\s]|"+PICTO+"|$)|ははは+|ふふ+");
    static final Pattern POLITE=Pattern.compile("です|ます|でした|ません|ください|でしょう|ございます");
    static final Pattern CARE=Pattern.compile("大丈夫|お疲れ|おつかれ|無理し|気をつけ|心配|休んで|お大事|応援|がんば|頑張|よかった|えらい|偉い|わかる|分かる|つらいね");
    static final Pattern PLAN=Pattern.compile("しよう|しよ[！!〜ー]|しない[?？]|行こう|行こ[！!〜ー]|どう[?？]|やろう|やろ[！!〜ー]|しませんか|誘って");
    static final Pattern THANKS=Pattern.compile("ありがと|助かる|サンキュ|嬉し|うれし|感謝|thanks",Pattern.CASE_INSENSITIVE);
    static final Pattern SECRET=Pattern.compile("(?i)https?://\\S+|[\\w.+-]+@[\\w.-]+|\\d[\\d -]{5,}\\d|[a-zA-Z0-9_\\-]{24,}|(?:認証|確認)コード.*|パスワード.*");
    static final Pattern TERM=Pattern.compile("だよね|だよ|だね|よね|じゃん|だな|です|ます|やで|やん|やな|かな|かも|だぞ|よな|っす|やろ|だわ|やわ|なの|やね|よ|ね|な|わ|ぞ|[〜ー]+");
    int n,chars,polite,care,plan,thanks,question,exclaim,laugh,emoji,fullstop;
    final Map<String,Integer> patterns=new HashMap<>(),icons=new HashMap<>(),phrases=new HashMap<>();
    final Retrieval.Corpus corpus=new Retrieval.Corpus();
    final Map<String,Integer> first=new HashMap<>(),address=new HashMap<>(),smiles=new HashMap<>();
    final String name;
    String source="",manual="",signature="",failure="",progress="";
    int samples,hits=-1,commas;
    boolean inherited;
    String inheritedTail(){
        if(!inherited)return "";
        StringBuilder text=new StringBuilder();
        List<Retrieval.Turn> turns=corpus.turns;
        for(int i=Math.max(0,turns.size()-6);i<turns.size();i++){
            Retrieval.Turn t=turns.get(i);
            text.append(t.mine?"相手：":"自分：").append(JapaneseReply.tail(t.text.toString(),70)).append('\n');
        }
        return "【引き継いだ履歴・参考のみ】\n"+text+"【今回の発言】\n";
    }
    Persona(){this("相手");}
    final AddressTerms terms;
    static final class Overrides {
        final String first,second;
        Overrides(String a,String b){first=a;second=b;}
    }
    volatile Overrides edits=new Overrides("","");
    Persona(String target){this(target,"",Collections.emptySet());}
    Persona(String target,String user,Collection<String> nicknames){
        name=clip(clean(target),32);
        terms=new AddressTerms(target.equals("相手")?"":target,user,nicknames);
    }
    String autoFirst(){return top(first,1,2);}
    String autoSecond(){return top(address,1,2);}
    String firstPerson(){return edits.first.isEmpty()?autoFirst():edits.first;}
    String secondPerson(){return edits.second.isEmpty()?autoSecond():edits.second;}
    String guide(){return StyleGuide.rules(this,Arrays.asList(manual.split("。")));}
    static String clip(String s,int size){
        if(s.codePointCount(0,s.length())<=size)return s;
        return s.substring(0,s.offsetByCodePoints(0,size));
    }
    static String clean(String s){
        return SECRET.matcher(ChatFormat.escape(s)).replaceAll("…").replaceAll("\\s+"," ").trim();
    }
    static void add(Map<String,Integer> m,String k){m.put(k,m.getOrDefault(k,0)+1);}
    int minimum(){return Math.max(1,(n+19)/20);}
    String frequent(Map<String,Integer> values){return top(values,minimum(),2);}
    void observe(boolean mine,String text){observe(mine,text,0);}
    void observe(boolean mine,String text,long stamp){
        corpus.observe(mine,text,stamp);
        if(mine||LineHistory.SKIP.matcher(text.trim()).matches())return;
        String t=clean(text);
        if(t.isEmpty()||t.equals("…"))return;
        terms.count(t,first,address);dialect.observe(t);
        if(t.contains("、"))commas++;
        Set<String> seen=new HashSet<>();
        Matcher smilesInText=LAUGH.matcher(t);
        while(smilesInText.find()){
            String key=smilesInText.group();
            if(key.startsWith("w")||key.startsWith("ｗ"))key="w";
            else if(key.startsWith("は"))key="ははは";
            else if(key.startsWith("ふ"))key="ふふ";
            if(seen.add(key))add(smiles,key);
        }
        if(!seen.isEmpty())laugh++;
        n++;int size=t.codePointCount(0,t.length());chars+=size;
        if(POLITE.matcher(t).find())polite++;
        if(CARE.matcher(t).find())care++;
        if(PLAN.matcher(t).find())plan++;
        if(THANKS.matcher(t).find())thanks++;
        if(t.contains("?")||t.contains("？"))question++;
        if(t.contains("!")||t.contains("！"))exclaim++;
        if(t.endsWith("。"))fullstop++;
        seen.clear();
        Matcher mo=EMOJI.matcher(t);
        while(mo.find())if(seen.add(mo.group()))add(icons,mo.group());
        if(!seen.isEmpty())emoji++;
        String stripped=EMOJI.matcher(t).replaceAll("").replaceAll("[。！？!?、…\\s]+$","");
        Matcher end=TERM.matcher(stripped);while(end.find())if(end.end()==stripped.length())add(patterns,end.group());
        if(size<=15&&!EMOJI.matcher(t).find()&&!LAUGH.matcher(t).find()&&JapaneseReply.readable(t))add(phrases,t);
    }
    static String top(Map<String,Integer> m,int min,int take){
        List<String> keys=new ArrayList<>(m.keySet());
        keys.sort((a,b)->{int d=m.get(b)-m.get(a);return d==0?a.compareTo(b):d;});
        List<String> out=new ArrayList<>();
        for(String k:keys){if(m.get(k)<min||out.size()==take)break;out.add(k);}
        return String.join("・",out);
    }
    int pct(int k){return Math.round(100f*k/Math.max(n,1));}
    // Display a fractional rate without rounding a value below the cutoff up to 5%.
    String rate(int count){
        int tenths=count*1000/Math.max(1,n);
        return tenths%10==0?Integer.toString(tenths/10):tenths/10+"."+tenths%10;
    }
    int average(){return n==0?16:Math.max(1,Math.round((float)chars/n));}
    // Prefer actual responses to similar prompts. With sparse evidence, use
    // the observed burst rate and how often a second bubble actually arrived.
    int bubbles(String input,List<Retrieval.Pair> hits,int replies,int delivered){
        int total=0;
        List<Integer> bursts=new ArrayList<>();
        for(Retrieval.Turn t:corpus.turns)if(!t.mine){
            total++;
            if(t.count>1)bursts.add(Math.min(3,t.count));
        }
        if(bursts.isEmpty())return 1;
        if(!hits.isEmpty()){
            int multi=0,three=0;
            for(Retrieval.Pair pair:hits){
                int n=pair.reply.split("\\|\\|").length;
                if(n>=2)multi++;
                if(n>=3)three++;
            }
            if(multi*2!=hits.size())return multi*2<hits.size()?1:three*2>hits.size()?3:2;
        }
        double rate=(double)bursts.size()/total;
        int same=0,split=0;
        for(Retrieval.Pair pair:corpus.pairs())if(Conversation.kind(pair.trigger)==Conversation.kind(input)){
            same++;if(pair.reply.contains("||"))split++;
        }
        double likelihood=(split+4*rate)/(same+4);
        double due=(replies+1)*rate-delivered;
        if(rate<1&&due+Math.max(0,likelihood-rate)<1)return 1;
        return bursts.get(delivered%bursts.size());
    }
    long bubbleDelay(String text){
        List<Long> gaps=new ArrayList<>();
        for(Retrieval.Turn t:corpus.turns)if(!t.mine)gaps.addAll(t.gaps);
        if(gaps.isEmpty())return Conversation.bubbleDelay(text);
        Collections.sort(gaps);
        return Math.max(500L,Math.min(60000L,(gaps.get((gaps.size()-1)/2)+gaps.get(gaps.size()/2))/2));
    }
    int tokenBudget(int count){return Math.min(JapaneseReply.LIMIT,Math.max(32,average()*2+16)*count);}
    String report(){
        String result="本人の発言  "+n+" 件\n会話ペア  "+corpus.pairs().size()+" 組"+(hits<0?"":"　直近の検索 "+hits+" 件");
        if(n==0)return result;
        result+="\n\n"+(manual.isEmpty()?progress:"口調マニュアル（"+samples+"件から作成）\n"+guide());
        return result+"\n\n履歴の集計\n"+StyleGuide.facts(this)
            +"\n質問 "+pct(question)+"%　絵文字 "+rate(emoji)+"%　笑い "+rate(laugh)+"%\n気遣い "+pct(care)+"%　提案 "+pct(plan)+"%　感謝 "+pct(thanks)+"%"
            +"\n\n直近"+window+"通のうち相手の発言を集計。絵文字と笑い表現は5%以上の発言に現れるものだけを口調に反映します。AIとの会話は含みません。";
    }
    static Set<String> grams(String text){
        String t=Normalizer.normalize(text,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
            .replaceAll("[^\\p{L}\\p{N}]","");
        HashSet<String> result=new HashSet<>();
        int[] points=t.codePoints().toArray();
        for(int i=1;i<points.length;i++)result.add(new String(points,i-1,2));
        return result;
    }
    String prefix(ChatFormat format){
        return format.system(StyleGuide.system(this));
    }
}
