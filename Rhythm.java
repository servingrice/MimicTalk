package jp.local.probe;
import java.util.*;

/** Local send time and conversation phase, never the time inference finishes. */
final class Rhythm {
    static final long MAX=Conversation.DAY;
    enum Period {
        MORNING("朝","5:00〜11:00"), DAY("昼","11:00〜17:00"), NIGHT("晩","17:00〜翌5:00");
        final String label,hours;
        Period(String label,String hours){this.label=label;this.hours=hours;}
        static Period at(long stamp){
            Calendar local=Calendar.getInstance();
            local.setTimeInMillis(stamp);
            int hour=local.get(Calendar.HOUR_OF_DAY);
            return hour<5||hour>=17?NIGHT:hour<11?MORNING:DAY;
        }
    }
    static boolean burst(boolean mine,long gap){return mine&&gap>=0&&gap<=Conversation.BURST;}
    static final class Sample {
        final long sent,read;
        final int length;
        final Period period;
        final boolean opening;
        long reply;
        Sample(long t,long seen,int n,Period period,boolean opening){
            sent=t;length=n;this.period=period;this.opening=opening;
            long d=seen-t;
            read=d>0&&d<=MAX?d:0;
        }
        int rank(Period at,boolean start){
            return (opening==start?0:2)+(period==at?0:1);
        }
    }
    final List<Sample> samples=new ArrayList<>();
    Sample last;
    boolean firstOpening=true;
    Long previous;
    void observe(boolean mine,long stamp,long seen,int len){observe(mine,stamp,seen,len,stamp);}
    void observe(boolean mine,long stamp,long seen,int len,long clock){
        if(mine){
            long gap=previous==null?0:clock-previous;
            boolean opening=previous==null?firstOpening:
                burst(last!=null,gap)?last.opening:gap>=Conversation.BREAK;
            last=new Sample(stamp,seen,len,Period.at(clock),opening);
            samples.add(last);
        }else if(last!=null){
            long d=stamp-last.sent;
            if(d>0&&d<=MAX)last.reply=d;
            last=null;
        }
        previous=clock;
    }
    // Within the best populated group, favor messages of a similar length.
    Sample pick(int length,Period at,boolean opening,boolean reading,Random rng){
        int best=Integer.MAX_VALUE;
        double total=0;
        Sample choice=null;
        for(Sample s:samples){
            if((reading?s.read:s.reply)==0)continue;
            int rank=s.rank(at,opening);
            if(rank>best)continue;
            if(rank<best){best=rank;total=0;}
            double distance=Math.log((length+4.0)/(s.length+4.0));
            double weight=1/(1+distance*distance);
            total+=weight;
            if(rng.nextDouble()*total<weight)choice=s;
        }
        return choice;
    }
    static long estimatedRead(long reply){return Math.max(500,reply/4);}
    long[] plan(long sent,long done,int length,int output,long priorRead,long priorReply,boolean opening,Random rng){
        Period atSend=Period.at(sent);
        Sample response=pick(length,atSend,opening,false,rng);
        Sample opened=pick(length,atSend,opening,true,rng);
        if(response!=null&&response.read>0&&response.read<response.reply&&
            (opened==null||response.rank(atSend,opening)<=opened.rank(atSend,opening)))opened=response;
        long gap=1800+Math.min(30000,output*130)+rng.nextInt(2500);
        long read=opened!=null?opened.read:response!=null?estimatedRead(response.reply):2200+rng.nextInt(4200);
        long reply=response!=null?response.reply:read+gap;
        if(read>=reply)reply=read+gap;
        long at=Math.max(Math.max(done,sent+read),priorRead);
        long spacing=at>=sent+reply?Math.min(reply-read,gap):0;
        long answer=Math.max(Math.max(at+Math.max(900,spacing),sent+reply),priorReply+1200);
        return new long[]{at,answer};
    }
    static final class Stats {
        final List<Long> seen=new ArrayList<>(),replies=new ArrayList<>();
        String readText(boolean imported){
            if(!seen.isEmpty()||!imported||replies.isEmpty())return summary(seen);
            return "推定 "+duration(estimatedRead(median(replies)));
        }
    }
    Stats stats(Period period,boolean opening){
        Stats out=new Stats();
        for(Sample s:samples){
            if(period!=null&&(s.period!=period||s.opening!=opening))continue;
            if(s.read>0)out.seen.add(s.read);
            if(s.reply>0)out.replies.add(s.reply);
        }
        return out;
    }
    static long median(List<Long> values){
        Collections.sort(values);int n=values.size();
        return (values.get(n/2)+values.get((n-1)/2))/2;
    }
    static String duration(long ms){
        if(ms<60000)return String.format(Locale.JAPAN,"%.1f秒",ms/1000.0);
        if(ms>=3600000)return ms/3600000+"時間"+ms/60000%60+"分";
        return ms/60000+"分"+ms/1000%60+"秒";
    }
    static String summary(List<Long> values){
        return values.isEmpty()?"記録なし":duration(median(values))+"（"+values.size()+"件）";
    }
}
