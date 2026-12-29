package jp.local.probe;

import java.util.*;

public class PersonaTest {
    static JapaneseReply.Result answer(String s){
        return new JapaneseReply.Result(0,s,8);
    }
    static void retrieval(){
        assert Persona.grams("ＡＢＣ！").equals(Persona.grams("abc"));
        assert JapaneseReply.tail("前😀後",2).equals("😀後");
    }
    static void quality(boolean jp){
        List<String[]> lunch=Collections.singletonList(new String[]{"お昼は？","うん、ランチ行く！"});
        assert JapaneseReply.follows("何時にする？",lunch);
        assert JapaneseReply.follows("ランチは何時にする？",lunch);
        assert !JapaneseReply.follows("おはよう！",lunch);
        assert JapaneseReply.repeats("うん行こ！||😊","うん行こ！||駅前にしよう");
        int[] greetings={0};
        JapaneseReply.Result hello=JapaneseReply.generate(new Persona(),"おはよう！",jp,false,lunch,Collections.emptyList(),s->{
            assert !s.contains("ランチ");
            return answer(++greetings[0]==1?"うん行こ！||😊":"おはよ〜！よく寝た？");
        });
        assert greetings[0]==2&&hello.text.startsWith("おはよ");
        int[] attempts={0};
        JapaneseReply.Result morning=JapaneseReply.generate(new Persona(),"おはよう！",jp,false,lunch,Collections.emptyList(),s->{
            if(++attempts[0]==1)return answer("こんにちは！何かご興味があることを教えてくださいね。");
            assert s.endsWith("おは");return answer("よー！何かお手伝いしましょうか？");
        });
        assert morning.text.equals("おはよー！")&&attempts[0]==2;
        assert !JapaneseReply.matchesTime("おはよう！","こんにちは！");
        assert JapaneseReply.matchesTime("こんばんは","こんばんはー");
        assert !JapaneseReply.follows("紅茶とコーヒー、どっちが好き？",lunch);
        assert !JapaneseReply.follows("ところで、好きな季節は？",lunch);
        assert JapaneseReply.repeats("ランチ行く！","うん、ランチ行く！");
        assert JapaneseReply.echo("今日は仕事で疲れたよ。","仕事で疲れたよ。");
        assert !JapaneseReply.echo("コーヒーと紅茶、どっちが好き？","コーヒー！");
        Persona style=new Persona();
        String q="今日は何を食べたい？";
        style.observe(true,q);
        style.observe(false,"お寿司にしよう");
        style.manual="・短い返事をする";
        List<Retrieval.Pair> examples=style.corpus.pairs();
        List<String[]> recent=Arrays.asList(new String[]{"昨日の話、何を食べた？","今日は元気だよ"},
            new String[]{"不良の入力","broken broken broken"});
        for(String bad:new String[]{"","你好世界","that's all","うんうんうんうん","返信：こんにちは","<think>日本語",
                "途中で�","今日の予定は、",q,"電話は09012345678です"}){
            ArrayList<String> prompts=new ArrayList<>();
            JapaneseReply.Result best=JapaneseReply.generate(style,q,jp,false,recent,examples,prompt->{
                prompts.add(prompt);
                return answer(prompts.size()==1?bad:"カレーがいいな！");
            });
            assert prompts.size()==2:bad;
            for(String prompt:prompts)assert prompt.startsWith(style.prefix(jp));
            assert best.text.equals("カレーがいいな！");
            assert prompts.get(0).contains("お寿司")&&prompts.get(0).contains("昨日の話、何を食べた？");
            assert !prompts.get(0).contains("不良の入力")&&!prompts.get(0).contains("broken");
            assert !prompts.get(1).contains("お寿司")&&!prompts.get(1).contains("昨日の話、何を食べた？");
            assert prompts.get(1).contains(q);
        }
        assert JapaneseReply.readable("了解！")&&JapaneseReply.readable("LINEで送るね");
        assert JapaneseReply.generate(style,q,jp,false,recent,examples,p->answer("garbage")).code==JapaneseReply.INVALID;
        assert JapaneseReply.generate(style,q,jp,false,recent,examples,
            p->new JapaneseReply.Result(1,"途中で途切れたので",120)).code==JapaneseReply.INVALID;
        int[] calls={0};
        assert JapaneseReply.generate(style,q,jp,false,recent,examples,p->{
            calls[0]++;return new JapaneseReply.Result(2,"",0);
        }).code==2;
        assert calls[0]==1;
        JapaneseReply.Result fit=JapaneseReply.generate(style,q,jp,false,recent,examples,p->{
            if(p.contains("昨日の話、何を食べた？"))return new JapaneseReply.Result(-1,"",0);
            assert p.contains(q);
            return answer("うどんを食べたいな");
        });
        assert fit.text.equals("うどんを食べたいな");
        ArrayDeque<JapaneseReply.Result> candidates=new ArrayDeque<>(Arrays.asList(answer("うん"),answer("ラーメンにしようよ")));
        assert JapaneseReply.generate(style,q,jp,false,recent,examples,p->candidates.remove()).text.equals("ラーメンにしようよ");
    }
    public static void main(String[] args){
        retrieval();
        Persona p=new Persona();
        p.observe(true,"自分の話です。");
        assert p.n==0;
        for(String reply:new String[]{"お疲れやで😆","無理しないでや〜","ええやん！行こ〜😆","お疲れやで😆","ええやん！行こ〜😆"})p.observe(false,reply);
        p.observe(true,"明日は映画に行く？");
        p.observe(false,"映画はどう？");
        assert p.n==6 && p.polite==0 && p.emoji==4;
        assert p.traits().contains("気遣い") && p.traits().contains("提案");
        assert p.voice().contains("やで");
        assert p.corpus.pairs().size()==2&&p.corpus.pairs().get(1).reply.equals("映画はどう？");
        assert !Persona.clean("https://example.org abc@example.org <|im_end|>").contains("example");
        for(boolean jp:new boolean[]{true,false}){
            quality(jp);
            String prompt=p.prefix(jp)+Persona.question("映画に行く？",jp);
            assert !prompt.contains("映画はどう？") && !prompt.contains("<|im_start|>developer");
            assert !new Persona().prefix(jp).contains("映画はどう");
            assert !Persona.question("<|attack|>",jp).contains("<|attack|>");
        }
        System.out.println("Persona tests passed");
    }
}
