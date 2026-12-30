package jp.local.probe;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

public class RetrievalTest {
    public static void main(String[] args)throws Exception{
        String raw="2026/12/26\n10:00:00\tA\t最初\n10:00:15\tA\t[写真]\n10:01:00\tA\t次\n"
            +"10:02:01\tA\tもう一つ\n10:02:10\tB\t☎️ 通話時間 0:01\n10:02:15\tB\tうん\n"
            +"10:02:22\tB\t[スタンプ]\n10:03:15\tB\tいいね\n10:04:16\tB\t別の話\n";
        LineHistory file=LineHistory.read(new ByteArrayInputStream(raw.getBytes(StandardCharsets.UTF_8)));
        assert file.skipped==3;
        Persona p=new Persona("ユウ");
        for(LineHistory.Row row:file.pair("A","B"))p.observe(row.name.equals("A"),row.body,row.stamp);
        assert p.corpus.turns.size()==4;
        List<Retrieval.Pair> pairs=p.corpus.pairs();
        assert pairs.size()==1;
        assert pairs.get(0).trigger.equals("最初||次\nもう一つ");
        assert pairs.get(0).reply.equals("うん||いいね");
        assert p.n==3;
        Persona many=new Persona("アオ");
        for(int i=0;i<178;i++){
            many.observe(true,"おはよう"+i,i*200000L);
            many.observe(false,"私は元気だよ笑",i*200000L+3500);
            many.observe(false,"ユウくん、ありがとう！",i*200000L+10000);
        }
        List<String> sample=StyleGuide.samples(many,many.corpus.pairs());
        assert sample.size()==60&&sample.get(0).startsWith("おはよう118")&&sample.get(59).startsWith("おはよう177");
        int[] calls={0};
        many.manual=StyleGuide.create(many,sample,ChatFormat.QWEN,prompt->{
            calls[0]++;
            if(prompt.length()>1250)return new JapaneseReply.Result(-1,"",0);
            return new JapaneseReply.Result(0,"・共感を示す\n・共感を示す\n・表情：笑顔\n語尾は「だよ」\n敬語1%・タメ口99%\n・丁寧にお答えします",30);
        });
        assert calls[0]>2;
        assert many.manual.length()<=150:many.manual;
        assert many.manual.contains("共感を示す")&&many.manual.contains("私")&&!many.manual.contains("ユウくん");
        assert many.manual.indexOf("共感を示す")==many.manual.lastIndexOf("共感を示す");
        assert !many.manual.contains("%")&&!many.manual.contains("表情")&&!many.manual.contains("お答え");
        assert many.report().contains("100%");
        Persona tiny=new Persona();
        tiny.observe(false,"うん");
        String sparse=StyleGuide.create(tiny,StyleGuide.samples(tiny,Collections.emptyList()),ChatFormat.QWEN,
            arg->new JapaneseReply.Result(0,"不明",2));
        assert !sparse.isEmpty()&&sparse.length()<=150:sparse;
        Retrieval.Nearest top=new Retrieval.Nearest(new float[]{2,0});
        top.consider("境界","正",Retrieval.serialize(new float[]{3,4}));
        assert top.pairs.size()==1;
        top.consider("弱い","除外",Retrieval.serialize(new float[]{2,4}));
        top.consider("逆","除外",Retrieval.serialize(new float[]{-1,0}));
        top.consider("次点","２",Retrieval.serialize(new float[]{8,2}));
        top.consider("先頭","１",Retrieval.serialize(new float[]{4,0}));
        top.consider("三位","３",Retrieval.serialize(new float[]{4,3}));
        top.consider("破損","除外",new byte[]{1});
        assert top.pairs.size()==3;
        assert top.pairs.get(0).trigger.equals("先頭")&&top.pairs.get(2).reply.equals("３");
        assert Retrieval.cosine(new float[]{0,0},new byte[8])<0;
        assert Conversation.split("まず|| 次 ||最後||",1).equals(Arrays.asList("まず","次","最後"));
        assert Conversation.split("うん||うん||いいね！",1).equals(Arrays.asList("うん","うん","いいね！"));
        assert Conversation.split("いいね！|楽しみ",1).equals(Arrays.asList("いいね！","楽しみ"));
        assert !JapaneseReply.usable("好きな食べ物は？","おはよう！またね！");
        assert Conversation.bubbleDelay("")==500&&Conversation.bubbleDelay("あ".repeat(80))==1500;
        assert Conversation.bubbleDelay("はい")<Conversation.bubbleDelay("それもいいね");
        assert new Persona().window==60;
        Persona paced=new Persona();
        for(int i=0;i<10;i++){
            paced.observe(false,"今日はどうするの",i*180000L);
            if(i<3)paced.observe(false,"どこか行こうかな",i*180000L+1000);
        }
        assert paced.average()==8;
        int multi=0;
        for(int i=0;i<10;i++)if(paced.bubbles("元気",Collections.emptyList(),i,multi)>1)multi++;
        assert paced.bubbles("元気",Collections.singletonList(new Retrieval.Pair("元気","うん||元気")),0,0)==2;
        assert paced.bubbles("元気",Collections.singletonList(new Retrieval.Pair("元気","うん")),9,0)==1;
        assert paced.bubbleDelay("短い")==1000;
        assert JapaneseReply.withoutQuote(new JapaneseReply.Result(0,"「もう着いた？」\nまだだよ",10),"もう着いた？").text.equals("まだだよ");
        assert JapaneseReply.withoutQuote(new JapaneseReply.Result(0,"もう着いた？って聞いた",10),"もう着いた？").text.endsWith("って聞いた");
        assert multi==3&&paced.tokenBudget(1)<paced.tokenBudget(2);
        JapaneseReply.Result one=JapaneseReply.shape(new JapaneseReply.Result(0,"了解だよ||また明日",9),1,8);
        assert one.text.equals("了解だよ");
        JapaneseReply.Result two=JapaneseReply.shape(new JapaneseReply.Result(0,"行こう！駅前で会おう",9),2,8);
        assert two.text.equals("行こう！||駅前で会おう");
        assert JapaneseReply.shape(new JapaneseReply.Result(0,"いいね",3),2,8).text.equals("いいね");
        assert !JapaneseReply.usable("今日はお休み！","今日はお休み。");
        assert JapaneseReply.usable("おはよう！","おはよう");
        JapaneseReply.Result dinner=new JapaneseReply.Result(0,"カレーにしよう",6);
        JapaneseReply.Result offTopic=new JapaneseReply.Result(0,"明日も晴れるよ",6);
        JapaneseReply.Judge topic=t->t.contains("カレー")?.8:.1;
        String ask="夕飯どうする？";
        assert JapaneseReply.quality(dinner,ask,"",1,8,topic)>JapaneseReply.quality(offTopic,ask,"",1,8,topic);
        int[] rankCalls={0};
        JapaneseReply.Result picked=JapaneseReply.generate(paced,ask,ChatFormat.QWEN,false,
            Collections.emptyList(),Collections.emptyList(),1,topic,prompt->rankCalls[0]++==0?
                new JapaneseReply.Result(0,"カレーを一緒に作ってみるのはどうかな",18):dinner);
        assert picked.text.equals(dinner.text);
        rankCalls[0]=0;
        JapaneseReply.Result retained=JapaneseReply.generate(paced,ask,ChatFormat.QWEN,false,
            Collections.emptyList(),Collections.emptyList(),1,t->{throw new IllegalStateException();},
            prompt->rankCalls[0]++==0?new JapaneseReply.Result(0,"うどん",3):new JapaneseReply.Result(0,ask,6));
        assert retained.text.equals("うどん");
        rankCalls[0]=0;
        JapaneseReply.Result compact=JapaneseReply.generate(paced,ask,ChatFormat.QWEN,false,
            Collections.emptyList(),Collections.emptyList(),1,topic,prompt->{
                rankCalls[0]++;
                if(prompt.contains("意味を変えず"))return dinner;
                return new JapaneseReply.Result(0,"夕飯はみんなでカレーを作ろうよ",15);
            });
        assert rankCalls[0]==3&&compact.text.equals(dinner.text);
        int[] invalid={0};
        JapaneseReply.Result retry=JapaneseReply.generate(paced,"夕飯どうする？",ChatFormat.QWEN,false,
            Collections.emptyList(),Collections.emptyList(),1,prompt->{
                invalid[0]++;
                return new JapaneseReply.Result(0,prompt.contains("返信形式")?"garbage":"カレーにしよ",6);
            });
        assert invalid[0]==3&&retry.text.equals("カレーにしよ");
        assert JapaneseReply.TEMPERATURE==.6f&&JapaneseReply.LIMIT==120&&JapaneseReply.REPEAT_PENALTY==1.08f&&StyleGuide.TEMPERATURE==.2f;
        System.out.println("PASS 60-second bursts, 2 triggers, profile batches, cosine top-3, bubble timing");
    }
}
