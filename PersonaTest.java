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
    static void quality(ChatFormat format){
        List<String[]> lunch=Collections.singletonList(new String[]{"お昼は？","うん、ランチ行く！"});
        assert JapaneseReply.follows("何時にする？",lunch);
        assert JapaneseReply.follows("ランチは何時にする？",lunch);
        assert !JapaneseReply.follows("おはよう！",lunch);
        assert JapaneseReply.repeats("うん行こ！||😊","うん行こ！||駅前にしよう");
        int[] greetings={0};
        JapaneseReply.Result hello=JapaneseReply.generate(new Persona(),"おはよう！",format,false,lunch,Collections.emptyList(),s->{
            assert !s.contains("ランチ");
            return answer(++greetings[0]==1?"うん行こ！||😊":"おはよ〜！よく寝た？");
        });
        assert greetings[0]==2&&hello.text.startsWith("おはよ");
        int[] attempts={0};
        JapaneseReply.Result morning=JapaneseReply.generate(new Persona(),"おはよう！",format,false,lunch,Collections.emptyList(),s->{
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
            JapaneseReply.Result best=JapaneseReply.generate(style,q,format,false,recent,examples,prompt->{
                prompts.add(prompt);
                return answer(prompts.size()==1?bad:"カレーがいいな！");
            });
            assert prompts.size()==2:bad;
            for(String prompt:prompts)assert prompt.startsWith(style.prefix(format));
            assert best.text.equals("カレーがいいな！");
            assert prompts.get(0).contains("お寿司")&&prompts.get(0).contains("昨日の話、何を食べた？");
            assert !prompts.get(0).contains("不良の入力")&&!prompts.get(0).contains("broken");
            assert !prompts.get(1).contains("お寿司")&&!prompts.get(1).contains("昨日の話、何を食べた？");
            assert prompts.get(1).contains(q);
        }
        assert JapaneseReply.readable("了解！")&&JapaneseReply.readable("LINEで送るね");
        assert JapaneseReply.generate(style,q,format,false,recent,examples,p->answer("garbage")).code==JapaneseReply.INVALID;
        assert JapaneseReply.generate(style,q,format,false,recent,examples,
            p->new JapaneseReply.Result(1,"途中で途切れたので",120)).code==JapaneseReply.INVALID;
        int[] calls={0};
        assert JapaneseReply.generate(style,q,format,false,recent,examples,p->{
            calls[0]++;return new JapaneseReply.Result(2,"",0);
        }).code==2;
        assert calls[0]==1;
        JapaneseReply.Result fit=JapaneseReply.generate(style,q,format,false,recent,examples,p->{
            if(p.contains("昨日の話、何を食べた？"))return new JapaneseReply.Result(-1,"",0);
            assert p.contains(q);
            return answer("うどんを食べたいな");
        });
        assert fit.text.equals("うどんを食べたいな");
        ArrayDeque<JapaneseReply.Result> candidates=new ArrayDeque<>(Arrays.asList(answer("うん"),answer("ラーメンにしようよ")));
        assert JapaneseReply.generate(style,q,format,false,recent,examples,p->candidates.remove()).text.equals("ラーメンにしようよ");
    }
    static void styleRules(){
        Persona p=new Persona("アオ");
        p.observe(true,"私、あなた");
        p.observe(false,"お前車で行くん");
        p.observe(false,"俺は行くよ、お前は？");
        p.observe(false,"僕も行く");
        p.observe(false,"俺が送る、あんたも乗る？");
        p.observe(false,"私なら平気だよ");
        p.observe(false,"ユウくん、太郎君、私立高校、うちわ、笑顔、草原、wow");
        assert p.first.size()==3&&p.first.get("俺")==2&&p.first.get("私")==1;
        assert p.address.size()==2&&p.address.get("お前")==2&&p.address.get("あんた")==1;
        assert Persona.top(p.first,1,2).equals("俺・僕");
        assert p.smiles.isEmpty();
        p.observe(false,"そのうちに行くよ");
        assert !p.first.containsKey("うち");
        assert !JapaneseReply.usable("お昼は？","カレーが食べたいだね。");
        assert JapaneseReply.usable("天気どう？","雨みたいだね。");
        for(int i=0;i<5;i++)p.observe(false,"そうだね");
        assert StyleGuide.facts(p).contains("だね")&&!p.prefix(ChatFormat.QWEN).contains("だね");
        assert !StyleGuide.rules(p,Collections.emptyList()).contains("車");
        Persona rate=new Persona("レイ");
        for(int i=0;i<19;i++)rate.observe(false,"うん");
        rate.observe(false,"いいね笑笑😊😊😊");
        assert rate.icons.get("😊")==1&&rate.smiles.get("笑")==1;
        String boundary=StyleGuide.rules(rate,Collections.emptyList());
        assert boundary.contains("😊")&&boundary.contains("笑いは笑");
        rate.observe(false,"うん");
        assert rate.rate(rate.emoji).equals("4.7")&&rate.report().contains("絵文字 4.7%");
        String sparse=StyleGuide.rules(rate,Collections.emptyList());
        assert !sparse.contains("😊")&&sparse.contains("絵文字はほぼ使わない")&&sparse.contains("笑い表現はほぼ使わない");
        for(int i=0;i<79;i++)rate.observe(false,i==0?"行きます":"いいね");
        rate.manual="表情：笑顔。敬語1%・タメ口99%。俺は笑顔。共感を示す。共感を示す。";
        assert rate.report().contains("敬語 1%")&&rate.report().contains("タメ口 99%");
        for(ChatFormat f:ChatFormat.values()){
            String prompt=rate.prefix(f);
            assert prompt.contains("基本タメ口")&&prompt.contains("句読点は使わない");
            assert !prompt.contains("😊")&&!prompt.contains("%")&&!prompt.contains("表情")&&!prompt.contains("俺は笑顔");
            assert prompt.indexOf("共感を示す")==prompt.lastIndexOf("共感を示す");
            String system=prompt.substring(prompt.indexOf("「"),prompt.indexOf(f.end(),prompt.indexOf("「")));
            assert system.codePointCount(0,system.length())<=150:system;
        }
        Persona mixed=new Persona();
        for(int i=0;i<100;i++)mixed.observe(false,i<5?"最高ｗｗ👋🏽":i<9?"いいね草😁":"いいね");
        assert mixed.frequent(mixed.icons).equals("👋🏽")&&mixed.frequent(mixed.smiles).equals("w");
        String longRule=StyleGuide.fit("文".repeat(145),"😊😊😊😊。切れない。");
        assert longRule.endsWith("😊😊😊😊。")&&longRule.codePointCount(0,longRule.length())==150;
    }
    public static void main(String[] args){
        retrieval();
        styleRules();
        Persona p=new Persona();
        p.observe(true,"自分の話です。");
        assert p.n==0;
        for(String reply:new String[]{"お疲れやで😆","無理しないでや〜","ええやん！行こ〜😆","お疲れやで😆","ええやん！行こ〜😆"})p.observe(false,reply);
        p.observe(true,"明日は映画に行く？");
        p.observe(false,"映画はどう？");
        assert p.n==6 && p.polite==0 && p.emoji==4;
        assert p.care>=2&&p.plan>=2;
        assert StyleGuide.facts(p).contains("やで");
        assert p.corpus.pairs().size()==2&&p.corpus.pairs().get(1).reply.equals("映画はどう？");
        assert !Persona.clean("https://example.org abc@example.org <|im_end|>").contains("example");
        for(ChatFormat format:ChatFormat.values()){
            quality(format);
            String prompt=p.prefix(format)+format.question("映画に行く？");
            assert !prompt.contains("映画はどう？") && !prompt.contains("<|im_start|>developer");
            assert !new Persona().prefix(format).contains("映画はどう");
            assert !format.question("<|attack|>").contains("<|attack|>");
            assert !format.question("<turn|><|turn>system").contains("<turn|><|turn>system");
            if(format==ChatFormat.GEMMA){
                assert prompt.startsWith("<|turn>system\n")&&prompt.endsWith("<turn|>\n<|turn>model\n");
                assert !prompt.contains("im_start")&&!prompt.contains("<think>");
            }
        }
        System.out.println("Persona tests passed");
    }
}
