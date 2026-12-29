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
        assert sample.size()==150&&sample.get(0).startsWith("おはよう28")&&sample.get(149).startsWith("おはよう177");
        int[] calls={0};
        many.manual=StyleGuide.create(many,sample,false,prompt->{
            calls[0]++;
            if(prompt.length()>1250)return new JapaneseReply.Result(-1,"",0);
            return new JapaneseReply.Result(0,"・落ち着いて相手を気遣い、短い文で話す。\n・承諾・同意は短く、明るい言葉で返す。\n・句点：常に使われる。\n・絵文字：使わない。\n・「不要な会話を引用している」\n・語尾は「だよ",30);
        });
        assert calls[0]>2;
        assert many.manual.length()>=200&&many.manual.length()<=300:many.manual;
        assert many.manual.contains("相手を気遣い")&&many.manual.contains("私")&&many.manual.contains("ユウくん")&&many.manual.contains("100%");
        assert many.manual.contains("承諾・同意")&&!many.manual.contains("常に使われる")&&!many.manual.contains("絵文字：")&&!many.manual.contains("不要な会話")&&!many.manual.contains("語尾は「だよ");
        Persona tiny=new Persona();
        tiny.observe(false,"うん");
        String sparse=StyleGuide.create(tiny,StyleGuide.samples(tiny,Collections.emptyList()),false,
            arg->new JapaneseReply.Result(0,"不明",2));
        assert sparse.length()>=200&&sparse.length()<=300:sparse;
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
        assert JapaneseReply.TEMPERATURE==.8f&&JapaneseReply.LIMIT==120&&JapaneseReply.REPEAT_PENALTY==1.12f&&StyleGuide.TEMPERATURE==.2f;
        System.out.println("PASS 60-second bursts, 2 triggers, profile batches, cosine top-3, bubble timing");
    }
}
