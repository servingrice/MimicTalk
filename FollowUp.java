package jp.local.probe;

import java.util.regex.Pattern;

/** One outstanding decision in a concrete plan, never a generic inactivity ping. */
final class FollowUp {
    static final long WAIT=2*60*60*1000L, GRACE=60*60*1000L;
    private static final Pattern CLOSED=Pattern.compile(
        "また今度|いつか|そのうち|今度|その内|機会があ|よかったら|できたら|もしよけれ|あとで|後で|また連絡|連絡する|決まったら|わかったら|分かったら|考えとく|保留|任せ|まかせ|どこでも|いつでも|何時でも|どっちでも|なんでも|何でも|"
        +"(?:返事|返信|返答|連絡)(?:は|が)?(?:不要|いら|要ら|しなく|なし)|急がな|気にしな|キャンセル|中止|やめ|行けな|行かない|無理|なくていい|なくてもいい|解決|決定|確定|予約済|予約した|終わった|昨日|この前|だった|っけ|かな[？?]?$");
    private static final Pattern SHORT_LIVED=Pattern.compile(
        "今から|今すぐ|今日|今夜|もうすぐ|もう着|急い|至急|待ってる|[0-9０-９一二三四五六七八九十]+(?:分|時間)後");
    private static final Pattern HOUR=Pattern.compile("[0-9０-９一二三四五六七八九十]+(?:時|[:：][0-9０-９])|正午|昼過ぎ");
    private static final Pattern FUTURE=Pattern.compile("明日|あした|明後日|週末|来週|来月");
    private static final Pattern MEET=Pattern.compile("待ち合わせ|待合せ|集合|集ま|合流|迎え|会おう|会う|会える|待ち合わ");
    private static final Pattern BOOK=Pattern.compile("予約|チケット|申し込|申込|席を取|席取");
    private static final Pattern HANDOFF=Pattern.compile("提出|入稿|納品|返却|受け渡し");
    private static final Pattern DEADLINE=Pattern.compile("締切|締め切り|期限|いつまで");
    private static final Pattern QUESTION=Pattern.compile("[？?]$|教えて(?:ね|ください)?[。！!]*$|ますか[。]*$");
    private static final Pattern CLOCK=Pattern.compile("何時|何じ|時間.{0,5}(?:どうする|教えて|決め|いつ|希望)");
    private static final Pattern PLACE=Pattern.compile("どこ|何口|どの駅|場所.{0,5}(?:どうする|教えて|決め|希望)");
    private static final Pattern SIZE=Pattern.compile("何人|何名|人数.{0,5}(?:教えて|どうする)");
    private static final Pattern APPROVAL=Pattern.compile("(?:予約|申し込|チケット|席).{0,9}(?:して|取って|とって|んで)(?:も)?(?:いい|大丈夫|良い|ええ)");
    final String first,second;
    private FollowUp(String first,String second){this.first=first;this.second=second;}
    static FollowUp plan(String input,String reply,boolean polite){
        String user=input.replaceAll("[\\s　]+",""),answer=reply.replaceAll("[\\s　]+","");
        String both=user+"\n"+answer;
        if(user.isEmpty()||Conversation.BYE.matcher(both).find()||CLOSED.matcher(both).find()
                ||SHORT_LIVED.matcher(both).find()||user.matches(".*(?:またね|お任せ|済み|とっくに|決めた|もういい|ありがと).*"))return null;
        String[] parts=answer.split("[|｜。！!]+");
        if(parts.length==0)return null;
        String last=parts[parts.length-1].replaceFirst("^.*[？?](?=.+)","");
        if(!QUESTION.matcher(last).find())return null;
        boolean meet=MEET.matcher(user).find(),book=BOOK.matcher(user).find(),handoff=HANDOFF.matcher(user).find();
        if(!meet&&!book&&!handoff||HOUR.matcher(both).find()&&!FUTURE.matcher(both).find())return null;
        if(last.matches(".*(寝|起き|食べ|好き|知って|だった|だろ|かな|覚えて|いつも|普段|仕事|バイト).*"))return null;
        String topic;
        if(handoff&&DEADLINE.matcher(last).find()&&!user.matches(".*(まで|期限|締切|締め切り|[0-9０-９]+日).*")){
            topic="期限";
        }else if(book&&APPROVAL.matcher(last).find()){
            if(user.matches(".*(お願い|してほしい|していい|取って|頼む).*"))return null;
            String action=user.contains("チケット")?"チケットの手配":user.contains("申")?"申し込み":"予約";
            return polite?new FollowUp(action+"を進めてもいいですか？",action+"の件、ご都合いかがですか？"):
                new FollowUp(action+"進めてもいい？",action+"の件どうしよっか？");
        }else if(book&&SIZE.matcher(last).find()&&!user.matches(".*[0-9０-９一二三四五六七八九十]+[人名].*")){
            topic="人数";
        }else if(book&&last.contains("何枚")&&!user.contains("枚")){
            topic="枚数";
        }else if(meet&&last.matches(".*(?:何日|何曜日|いつにする|いつにします|日程.{0,4}教えて).*")
                &&!FUTURE.matcher(user).find()&&!user.matches(".*(曜|[0-9０-９]+日).*")){
            topic="会う日";
        }else if(CLOCK.matcher(last).find()&&!HOUR.matcher(user).find()){
            if(!meet&&!user.contains("予約"))return null;
            topic=user.contains("迎え")?"迎えの時間":meet?"待ち合わせの時間":"予約の時間";
        }else if(meet&&PLACE.matcher(last).find()&&!user.matches(".*(駅|口|前|公園|店|学校|自宅)(で|に|が|集合|待ち合わせ).*")){
            topic=user.contains("迎え")?"迎えに行く場所":"待ち合わせ場所";
        }else return null;
        if(topic.equals("期限"))return polite?new FollowUp("期限を教えていただけますか？","いつまでか、わかりましたら教えてください"):
            new FollowUp("期限だけ教えてもらえる？","いつまでか、わかったら教えてね");
        return polite?new FollowUp(topic+"はどうしましょうか？",topic+"、わかりましたら教えてください"):
            new FollowUp(topic+"どうしよっか？",topic+"、わかったら教えてね");
    }
    // The model may veto both alternatives. Never send arbitrary generated facts or instructions.
    String prompt(ChatFormat format,String input,String answer){
        return format.system("会話の最後に未決の確認があり、相手の回答がないと具体的な予定を進められない場合だけ、自然な追伸を選ぶ。雑談・解決済み・判断に迷う場合は0。数字一文字だけ出力。")
            +format.question("相手「"+input+"」\n自分「"+answer+"」\nこの後2時間返事がない場合\n0 送らない\n1 "+first+"\n2 "+second);
    }
    String select(String output){
        switch(output.trim()){
            case "1":case "１":return first;
            case "2":case "２":return second;
            default:return "";
        }
    }
}
