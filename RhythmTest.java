package jp.local.probe;
import java.util.*;
class RhythmTest{
    static long time(int hour,int minute){
        Calendar c=Calendar.getInstance();c.clear();
        c.set(2026,Calendar.JUNE,2,hour,minute);
        return c.getTimeInMillis();
    }
    static void periods(){
        assert Rhythm.Period.at(time(4,59))==Rhythm.Period.NIGHT;
        assert Rhythm.Period.at(time(5,0))==Rhythm.Period.MORNING;
        assert Rhythm.Period.at(time(10,59))==Rhythm.Period.MORNING;
        assert Rhythm.Period.at(time(11,0))==Rhythm.Period.DAY;
        assert Rhythm.Period.at(time(16,59))==Rhythm.Period.DAY;
        assert Rhythm.Period.at(time(17,0))==Rhythm.Period.NIGHT;
        Rhythm r=new Rhythm();Random rng=new Random(42);
        int n=0;
        for(int hour:new int[]{7,12,20})for(int minute:new int[]{0,10}){
            long t=time(hour,minute);
            n++;
            r.observe(true,t,t+1000*n,8);
            r.observe(false,t+10000*n,0,8);
        }
        n=0;
        for(int hour:new int[]{7,12,20})for(boolean opening:new boolean[]{true,false}){
            n++;
            long t=time(hour,15);
            Rhythm.Stats group=r.stats(Rhythm.Period.at(t),opening);
            assert group.seen.equals(List.of(n*1000L))&&group.replies.equals(List.of(n*10000L));
            for(int trial=0;trial<20;trial++){
                long[] plan=r.plan(t,t,10,10,0,0,opening,rng);
                assert plan[0]-t==n*1000&&plan[1]-t==n*10000;
            }
        }
        assert Rhythm.median(r.stats(null,false).seen)==3500;
        Rhythm line=new Rhythm();
        long t=time(10,59);
        line.observe(false,t-Conversation.BREAK,0,1);
        line.observe(true,t,0,3);
        line.observe(true,t+60000,0,4);
        line.observe(false,t+72000,0,5);
        assert line.stats(Rhythm.Period.MORNING,true).replies.isEmpty();
        Rhythm.Stats day=line.stats(Rhythm.Period.DAY,true);
        assert day.replies.equals(List.of(12000L))&&day.seen.isEmpty();
        assert day.readText(true).equals("推定 3.0秒")&&day.readText(false).equals("記録なし");
        line.observe(true,t+72000+Conversation.BREAK-1,0,1);
        assert !line.last.opening;
        Rhythm sparse=new Rhythm();
        sparse.observe(true,time(8,0),0,2);sparse.observe(false,time(8,1),0,2);
        sparse.observe(false,time(12,0),0,2);sparse.observe(true,time(12,1),0,2);
        sparse.observe(false,time(12,3),0,2);
        long query=time(12,5);
        assert sparse.plan(query,query,1,1,0,0,true,rng)[1]==query+60000;
        assert sparse.stats(Rhythm.Period.DAY,true).replies.isEmpty();
        assert sparse.stats(Rhythm.Period.NIGHT,false).seen.isEmpty();
    }
    public static void main(String[] args){
        TimeZone original=TimeZone.getDefault();
        try{
            for(String zone:new String[]{"Asia/Tokyo","America/New_York"}){
                TimeZone.setDefault(TimeZone.getTimeZone(zone));periods();
            }
        }finally{TimeZone.setDefault(original);}
        Random rng=new Random(123);
        long t=1000000000;
        Rhythm r=new Rhythm();
        long[] initial=r.plan(t,t+500,4,8,0,0,true,rng);
        assert initial[0]>t+500&&initial[1]>initial[0];
        r.observe(true,t,t+3000,7);
        r.observe(false,t+11000,0,4);
        r.observe(false,t+14000,0,9);
        long[] pair=r.plan(t,t+500,7,1,0,0,true,rng);
        assert pair[0]==t+3000&&pair[1]==t+11000;
        long[] slow=r.plan(t,t+16000,7,1,0,0,true,rng);
        assert slow[0]>=t+16000&&slow[1]>slow[0];
        long[] later=r.plan(t+10,t+510,7,1,slow[0],slow[1],true,rng);
        assert later[0]>=slow[0]&&later[1]>slow[1];
        Rhythm old=new Rhythm();
        old.observe(true,t,0,1);old.observe(true,t+1000,0,1);old.observe(false,t+9000,0,2);
        assert old.samples.get(0).reply==0&&old.samples.get(1).reply==8000;
        assert old.plan(t,t+10,2,2,0,0,true,rng)[1]==t+8000;
        old.observe(true,t,t-1,1);old.observe(false,t+86400001L,0,2);
        assert old.samples.get(2).read==0&&old.samples.get(2).reply==0;
        for(int i=0;i<1000;i++){
            long end=t+rng.nextInt(40000);
            long[] p=r.plan(t,end,4,6,0,0,true,rng);
            assert p[0]>=end&&p[1]>p[0];
        }
        System.out.println("PASS six timing groups, phase, local boundaries, medians, LINE estimates, fallback, cold start, observed pair, burst, late generation, ordering, outliers, 1000 trials");
    }
}
