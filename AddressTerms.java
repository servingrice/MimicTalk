package jp.local.probe;

import java.util.*;
import java.util.regex.*;

/** Only matched vocabulary entries, never an arbitrary span of a message, become names. */
final class AddressTerms {
    static final List<String> FIRST=Arrays.asList("俺","僕","私","うち","自分","おれ","ぼく","わたし","わたくし","あたし","ボク","オレ","ウチ","ワイ");
    static final List<String> SECOND=Arrays.asList("お前","あんた","君","あなた","おまえ","オマエ","きみ","キミ");
    static final List<String> HONOR=Arrays.asList("さん","くん","ちゃん","っち");
    static final String JP="[\\p{IsHiragana}\\p{IsKatakana}\\p{IsHan}ー々]";
    static final Pattern NICK=Pattern.compile("("+JP+"{2,5}?)(?:ちゃん|くん|さん|っち)");
    static final Pattern WORD=Pattern.compile("[\\p{L}\\p{M}\\p{N}ー々]{1,10}");
    static boolean allowed(String word){
        return WORD.matcher(word).matches()&&!Persona.SECRET.matcher(word).find();
    }
    static boolean validEdit(String value){
        if(value.isEmpty())return true;
        String[] parts=value.split("・",-1);
        return parts.length<=2&&Arrays.stream(parts).allMatch(AddressTerms::allowed)
            &&(parts.length==1||!parts[0].equals(parts[1]));
    }
    static boolean left(String text,int pos){
        return pos==0||!Character.isLetterOrDigit(text.codePointBefore(pos))
            ||"はがとにをもでのねよらけどてし".indexOf(text.charAt(pos-1))>=0;
    }
    static boolean right(String text,int end,boolean vocative){
        if(end==text.length()||!Character.isLetterOrDigit(text.codePointAt(end)))return true;
        if("はがをにへとでのもならかだやってよねじゃ".indexOf(text.charAt(end))>=0)return true;
        return vocative&&Character.UnicodeScript.of(text.codePointAt(end))==Character.UnicodeScript.HAN;
    }
    // 「行くん？」 ends with the same two kana as the honorific.
    static final Pattern NON_NAME=Pattern.compile(
        ".*[行聞着書歩動働置続届付向泣開起引弾咲焼解描巻抜吹空]くん|"
        +"お疲れさん|おつかれさん|たくさん|たっくさん|こっち|そっち|あっち|どっち");
    static final Pattern LEAD=Pattern.compile("^(?:今日|明日|昨日|あと|また|でも|それ|この|あの|その|もう|じゃあ|お前|あんた|あなた|俺|私|僕)(?:は|も|の|が)?");
    static void collect(Map<String,Integer> counts,String text){
        Matcher m=NICK.matcher(text);
        while(m.find()){
            String base=m.group(1);
            if(!left(text,m.start())||!right(text,m.end(),true))continue;
            if(NON_NAME.matcher(m.group()).matches())continue;
            Matcher lead=LEAD.matcher(base);
            int offset=lead.find()?lead.end():0;
            if(base.codePointCount(offset,base.length())<2||!left(text,m.start()+offset))continue;
            Persona.add(counts,m.group().substring(offset));
        }
    }
    static Set<String> frequent(Map<String,Integer> a,Map<String,Integer> b){
        Set<String> out=new TreeSet<>();
        for(Map<String,Integer> counts:Arrays.asList(a,b))
            for(String key:counts.keySet())if(a.getOrDefault(key,0)+b.getOrDefault(key,0)>=5)out.add(key);
        return out;
    }
    static Set<String> names(String display){
        Set<String> result=new HashSet<>();
        for(String part:display.split("[^\\p{L}\\p{M}\\p{N}ー々]+")){
            if(!allowed(part))continue;
            result.add(part);
            if(HONOR.stream().noneMatch(part::endsWith))
                for(String suffix:HONOR)if(allowed(part+suffix))result.add(part+suffix);
        }
        return result;
    }
    final Map<Character,List<String>> byStart=new HashMap<>();
    final Set<String> self=new HashSet<>(FIRST);
    AddressTerms(String target,String user,Collection<String> nicknames){
        Set<String> mine=names(target),other=names(user);
        Set<String> shared=new HashSet<>(mine);
        shared.retainAll(other);
        mine.removeAll(shared);other.removeAll(shared);
        mine.removeAll(SECOND);other.removeAll(FIRST);
        self.addAll(mine);
        Set<String> words=new HashSet<>(SECOND);
        words.addAll(self);words.addAll(other);words.addAll(nicknames);
        for(String word:words)if(allowed(word))
            byStart.computeIfAbsent(word.charAt(0),x->new ArrayList<>()).add(word);
        for(List<String> group:byStart.values())group.sort(Comparator.comparingInt(String::length).reversed());
    }
    void count(String text,Map<String,Integer> first,Map<String,Integer> second){
        for(int i=0;i<text.length();){
            int next=i+Character.charCount(text.codePointAt(i));
            List<String> options=byStart.get(text.charAt(i));
            if(options!=null&&left(text,i))for(String word:options){
                if(!text.startsWith(word,i))continue;
                if(word.equals("うち")&&i>=2&&text.startsWith("その",i-2))continue;
                int end=i+word.length();
                if(!right(text,end,!self.contains(word)&&word.length()>1))continue;
                Persona.add(self.contains(word)?first:second,word);
                next=end;break;
            }
            i=next;
        }
    }
}
