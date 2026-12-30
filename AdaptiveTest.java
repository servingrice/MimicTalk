package jp.local.probe;

import java.util.*;

public class AdaptiveTest {
    static void standardJapanese(){
        Persona casual=new Persona(),polite=new Persona();
        for(int i=0;i<10;i++){
            casual.observe(true,"ほんまに行くんやで");
            casual.observe(false,"うん、行くよ");
            polite.observe(false,"楽しみにしています。");
        }
        assert casual.dialect.marked==0&&casual.dialect.report(casual.n).contains("標準語");
        assert StyleGuide.system(casual).contains("基本タメ口");
        assert StyleGuide.system(polite).contains("基本は敬語");
        assert StyleGuide.system(polite).contains("標準語");
        Dialect.Choice voice=casual.dialect.choose(casual,"ほんま？",Collections.emptyList(),8,0);
        assert voice.penalty("ほんまやで")>0&&voice.penalty("本当だよ")==0;
        for(ChatFormat format:ChatFormat.values()){
            for(boolean starter:new boolean[]{false,true}){
                int[] tries={0};
                JapaneseReply.Result result=JapaneseReply.generate(casual,"楽しみだね",format,starter,
                    Collections.emptyList(),Collections.emptyList(),1,prompt->{
                        assert prompt.startsWith(casual.prefix(format))&&prompt.contains("標準語");
                        return new JapaneseReply.Result(0,tries[0]++==0?"楽しみやで":"楽しみだよ",5);
                    });
                assert tries[0]==2&&result.text.equals("楽しみだよ"):result.text;
            }
            int[] calls={0};
            JapaneseReply.Result fallback=JapaneseReply.generate(casual,"行ける？",format,false,
                Collections.emptyList(),Collections.emptyList(),1,prompt->{
                    assert prompt.contains("標準語");
                    return new JapaneseReply.Result(0,++calls[0]<3?"garbage":"行けるよ",5);
                });
            assert calls[0]==3&&fallback.text.equals("行けるよ");
        }
    }
    public static void main(String[] args){
        standardJapanese();
        ComputePolicy light=new ComputePolicy(650000000L,6),large=new ComputePolicy(4500000000L,6);
        assert light.plan(60000,0,20,1).threads<6;
        assert light.plan(60000,0,20,1).rest>0;
        assert light.plan(200,0,10,2).rest==0&&light.plan(-1,0,5,1).threads==6;
        assert large.plan(12000,100,20,1).threads>light.plan(12000,100,20,1).threads;
        light.observe(false,1,1200,6);
        assert light.plan(12000,0,20,1).threads==6;
        assert new ComputePolicy(0,1).plan(60000,0,1,1).threads==1;
        for(int mode=0;mode<3;mode++)for(int mask=0;mask<16;mask++){
            boolean app=(mask&1)!=0,on=(mask&2)!=0,locked=(mask&4)!=0,saver=(mask&8)!=0;
            boolean allow=ComputePolicy.allowed(mode,app,on,locked,saver);
            if(!app||!on||locked)assert allow==(mode==0||mode==1&&!saver);
            else assert allow;
        }
        for(int n:new int[]{20,40,60,80,100}){
            Persona p=new Persona();p.window=ComputePolicy.window(n);
            for(int i=0;i<102;i++){p.observe(true,"質問"+i);p.observe(false,"了解だよ");}
            List<String> rows=StyleGuide.samples(p,p.corpus.pairs());
            assert rows.size()==n&&rows.get(0).startsWith("質問"+(102-n));
        }
        assert ComputePolicy.window(50)==60;
        Persona p=new Persona();
        for(int i=0;i<20;i++){
            p.observe(true,i<5?"いつ行く？":"こんにちは");
            p.observe(false,i<3?"明日やで":i<5?"ほんまに行く":"いいね");
        }
        assert p.dialect.area(p.n).contains("関西")&&p.dialect.marked==5;
        assert p.dialect.report(p.n).contains("5 / 20通");
        assert !StyleGuide.system(p).contains("標準語")&&!p.dialect.report(p.n).contains("標準語");
        assert p.dialect.choose(p,"行ける？",Collections.emptyList(),1,0).term.isEmpty();
        Dialect.Choice suggest=p.dialect.choose(p,"行ける？",Collections.emptyList(),3,0);
        assert !suggest.term.isEmpty();
        assert suggest.penalty(suggest.term+"！"+suggest.term)>0;
        assert p.dialect.choose(p,"こんにちは",Collections.emptyList(),3,0).term.isEmpty();
        assert p.dialect.choose(p,"いつ？",Collections.emptyList(),3,1).term.isEmpty();
        Persona mixed=new Persona();
        for(int i=0;i<10;i++)mixed.observe(false,i%2==0?"ほんまやで":"ばってんよかばい");
        assert mixed.dialect.area(mixed.n).equals("判定保留");
        assert StyleGuide.system(mixed).contains("標準語");
        assert mixed.dialect.choose(mixed,"元気？",Collections.emptyList(),8,0).term.isEmpty();
        Persona single=new Persona();
        for(int i=0;i<10;i++)single.observe(false,"そうなんだな");
        assert single.dialect.marked==0;
        for(int i=0;i<10;i++)single.observe(false,"ほんま");
        assert single.dialect.area(single.n).equals("判定保留");
        Persona unsure=new Persona();
        unsure.observe(true,"ほんまやで");unsure.observe(false,"せやねん");
        assert StyleGuide.system(unsure).contains("標準語");
        assert unsure.dialect.marked==1&&unsure.dialect.area(1).equals("判定保留");
        assert unsure.dialect.choose(unsure,"元気？",Collections.emptyList(),8,0).term.isEmpty();
        assert unsure.inheritedTail().isEmpty();unsure.inherited=true;
        assert unsure.inheritedTail().contains("相手：ほんまやで\n自分：せやねん");
        JapaneseReply.Result labeled=new JapaneseReply.Result(0,"友人：11時です。",6);
        assert JapaneseReply.withoutQuote(labeled,"11:00?").text.equals("11時です。");
        assert !JapaneseReply.readable("大丈夫だよ\n友人：ありがとう");
        List<Retrieval.Pair> prior=Collections.singletonList(new Retrieval.Pair("いつ集まる？","10時に集合やで"));
        assert JapaneseReply.copiedDetail("12:00?","10時に集合やで！","",prior);
        assert !JapaneseReply.copiedDetail("10:00?","10時に集合やで","",prior);
        assert !JapaneseReply.copiedDetail("12:00?","10分待って","",prior);
        JapaneseReply.Result changed=JapaneseReply.generate(unsure,"12:00?",ChatFormat.QWEN,false,
            Collections.emptyList(),prior,1,q->new JapaneseReply.Result(0,q.contains("過去の参考例")?"10時に集合やで":"12時でいいよ",7));
        assert changed.text.equals("12時でいいよ");
        StringBuilder seen=new StringBuilder();
        JapaneseReply.generate(unsure,"そうなの？",ChatFormat.QWEN,false,Collections.emptyList(),Collections.emptyList(),
            prompt->{seen.append(prompt);return new JapaneseReply.Result(0,"うんそうだよ",6);});
        assert seen.toString().contains("引き継いだ履歴");
        System.out.println("PASS pacing, lifecycle policies, learning windows, dialect evidence, standard Japanese and inherited roles");
    }
}
