package jp.local.probe;
import java.util.*;
public class ConversationTest{
    public static void main(String[] args){
        Random r=new Random(10);
        long t=1700000000000L;
        Conversation f=new Conversation();
        double base=f.stopChance("了解",1);
        assert f.nextStart(t,r)>=t+Conversation.DAY;
        for(int i=0;i<30;i++){
            f.observe(false,"おはよう",t);f.observe(false,"ねえ",t+2400);f.observe(false,"起きた？",t+6400);
            f.observe(true,"起きた",t+12000);f.observe(true,"了解",t+16000);
            t+=Conversation.DAY;
        }
        assert f.sessions==29&&f.starts.size()==29&&f.runs[3]==30;
        assert f.stopChance("了解",1)>base&&f.stopChance("もう寝る？",10)==0;
        assert f.collect()==5800;
        int triples=0;
        for(int i=0;i<500;i++){
            if(f.count(r)==3)triples++;
            long d=f.interval(r);
            assert d==2400||d==4000;
            long next=f.nextStart(t,r);
            assert next>=t+Conversation.BREAK&&Math.abs(next-t-Conversation.DAY)<1200000;
        }
        assert triples>400;
        assert Conversation.split("そうだね！明日どう？朝なら空いてる",3).size()==3;
        assert Conversation.split("おはよう",3).size()==1;
        assert Conversation.split("まず\\n次\\n最後".replace("\\n","\n"),2).size()==2;
        Conversation g=new Conversation();
        for(int i=0;i<30;i++){
            g.observe(true,"了解",t);
            g.observe(false,"よろしく",t+4000);t+=Conversation.DAY;
        }
        assert g.stopChance("了解",1)<base&&g.starts.isEmpty();
        FollowUp time=FollowUp.plan("週末集まろう","いいね||何時に集合する？",false);
        assert time!=null&&time.select("1").contains("時間")&&time.select("２").contains("時間");
        assert time.select("0").isEmpty()&&time.select("1\n急いで").isEmpty();
        for(ChatFormat format:ChatFormat.values()){
            String prompt=time.prompt(format,"週末集まろう","何時に集合する？");
            assert prompt.contains("週末集まろう")&&prompt.contains("何時に集合する？")&&prompt.contains("送らない");
        }
        assert FollowUp.plan("明日14時に待ち合わせよう","どこで集合する？",false).first.contains("場所");
        assert FollowUp.plan("来週のお店、予約しよう","何人分予約しますか？",true).first.contains("人数");
        assert FollowUp.plan("レストラン予約しよう","予約してもいい？",false).first.contains("予約");
        assert FollowUp.plan("チケット取ろう","何枚いる？",false).first.contains("枚数");
        assert FollowUp.plan("書類の提出お願い","いつまでに提出する？",false).first.contains("期限");
        assert FollowUp.plan("明日までに提出お願い","いつまで？",false)==null;
        assert FollowUp.plan("集合日を決めよう","何日にする？",false).first.contains("会う日");
        for(String q:new String[]{"おはよう","暇？","ありがとう","また今度集まろう","集合はあとで連絡する",
                "集合は何時でもいい","今から集合しよ","明日は集合しなくていいよ","集合は10時ね","返信不要、明日集合ね"}){
            assert FollowUp.plan(q,"何時に集合する？",false)==null:q;
        }
        for(String a:new String[]{"いいね","楽しみ？","何時に寝る？","何時にする？||やっぱりまた今度","どこで会う？おやすみ",
                "何時にしようかな？","場所は決まったら教えて","映画好き？","何時にする？||返事いらないよ"}){
            assert FollowUp.plan("明日会おう",a,false)==null:a;
        }
        assert FollowUp.plan("予約は3人でお願い","何人分？",false)==null;
        assert FollowUp.plan("駅で待ち合わせしよ","どこで？",false)==null;
        System.out.println("PASS selective follow-ups, veto, wording and closed conversations");
        System.out.println("PASS session starts, learned endings, questions, burst counts, gaps and segmentation");
    }
}
