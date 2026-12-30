package jp.local.probe;

import java.util.*;
import java.util.regex.*;

/** Written cues only. No attempt to identify a speaker's birthplace or accent from audio. */
final class Dialect {
    static final Map<String,String> region=new LinkedHashMap<>();
    static final Pattern markers;
    static void group(String area,String words){
        for(String s:words.split(" "))region.put(s,area);
    }
    static {
        group("関西","せやねん せやな せやで ほんま おおきに なんでやねん あかん ちゃうねん ええやん ええで やねん やで やんな せえへん してへん いけへん");
        group("九州北部","ばってん よかよ よかばい ばりうま しよっと しとーと やけん とよね しとるばい");
        group("中国地方","じゃけえ じゃけぇ じゃけん じゃろ ぶちうま しとるけぇ じゃのう");
        group("東海","だがね だぎゃあ でらうま だでね しとるがね だらね");
        group("東北","んだべ おばんです だっちゃ んだっちゃ んだず");
        group("北海道","なまら したっけ だべや だべさね しばれる");
        group("四国","やきね やけんね しちゅう ぜよ いかんぜよ");
        group("北陸","やちゃ まいどはや げんて しとるげん");
        group("沖縄","めんそーれ なんくるないさ ちゅらさん はいさい うちなー");
        List<String> words=new ArrayList<>(region.keySet());
        words.sort(Comparator.comparingInt(String::length).reversed());
        markers=Pattern.compile("ほんま|なまら|ばってん|じゃけん|じゃけえ|じゃけぇ|(?:"+String.join("|",words)+")(?=$|[\\s、。！？!?〜ー…笑w|])");
    }
    static Set<String> words(String text){
        Set<String> result=new LinkedHashSet<>();
        Matcher m=markers.matcher(text);
        while(m.find())result.add(m.group());
        return result;
    }
    final Map<String,Integer> counts=new HashMap<>(),areas=new HashMap<>();
    int marked;
    void observe(String text){
        Set<String> found=words(text);
        if(found.isEmpty())return;
        marked++;
        Set<String> distinct=new HashSet<>();
        for(String term:found){
            Persona.add(counts,term);
            if(distinct.add(region.get(term)))Persona.add(areas,region.get(term));
        }
    }
    String detectedRegion(int n){
        if(n<6||marked<3)return "";
        String best=Persona.top(areas,1,1);
        int kinds=0;
        for(String term:counts.keySet())if(best.equals(region.get(term)))kinds++;
        // Multiple independent cues and a clear lead are required.
        int votes=0;for(int value:areas.values())votes+=value;
        if(kinds<2||areas.getOrDefault(best,0)<Math.max(3,(votes*3+3)/4))return "";
        return best;
    }
    boolean useStandard(int n){return detectedRegion(n).isEmpty();}
    String area(int n){
        String best=detectedRegion(n);
        if(best.isEmpty())return "判定保留";
        return best+"系の表現の可能性";
    }
    String report(int n){
        String common=Persona.top(counts,Math.max(2,(n+19)/20),4);
        String strength=n<6||marked<2?"判断材料が少ない":marked*5<n?"弱め":marked*2<n?"中程度":"強め";
        return "地域　"+area(n)+(useStandard(n)?"\n返信の基本　標準語":"")
            +"\n文面での強さ　"+strength+"（"+marked+" / "+n+"通）\nよく使う語句　"+(common.isEmpty()?"なし":common);
    }
    static final class Choice {
        final String term;
        final boolean active;
        Choice(String s,boolean active){term=s;this.active=active;}
        String hint(){
            if(!active)return "";
            return term.isEmpty()?"方言は足さずに自然に。":"合う時だけ「"+term+"」を一度まで。他の方言は足さない。";
        }
        int penalty(String answer){
            if(!active)return 0;
            Matcher m=markers.matcher(answer);
            int n=0;
            while(m.find())if(!m.group().equals(term)||++n>1)return 9;
            return 0;
        }
    }
    Choice choose(Persona p,String input,List<Retrieval.Pair> hits,int recent,int used){
        String leading=detectedRegion(p.n);
        Choice plain=new Choice("",true);
        if(leading.isEmpty())return plain;
        double rate=(double)marked/p.n;
        if((recent+1)*rate-used<.75)return plain;
        Map<String,Integer> context=new HashMap<>();
        for(Retrieval.Pair pair:p.corpus.pairs()){
            if(Conversation.kind(pair.trigger)==Conversation.kind(input))
                for(String word:words(pair.reply))Persona.add(context,word);
        }
        for(Retrieval.Pair pair:hits)for(String word:words(pair.reply))context.merge(word,3,Integer::sum);
        context.keySet().removeIf(w->!leading.equals(region.get(w))||counts.getOrDefault(w,0)<Math.max(2,p.minimum()));
        return new Choice(Persona.top(context,1,1),true);
    }
}
