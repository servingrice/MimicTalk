package jp.local.probe;

import java.nio.*;
import java.util.*;

/** The trigger and the answer have distinct roles. Only triggers are embedded. */
final class Retrieval {
    static final long BURST=Conversation.BURST;
    static final int TOP=3;
    static final double MIN_COSINE=0.60;
    static final class Pair {
        final String trigger,reply;
        Pair(String q,String a){trigger=q;reply=a;}
    }
    static final class Turn {
        final boolean mine;
        final StringBuilder text=new StringBuilder();
        long last;
        final List<Long> gaps=new ArrayList<>();
        int count;
        Turn(boolean mine){this.mine=mine;}
        void add(String body,long time){
            if(count++>0){
                text.append("||");
                // Minute-only exports give either 0 or 60s, not measured typing time.
                if(time>last&&(time%60000!=0||last%60000!=0))gaps.add(time-last);
            }
            text.append(body);last=time;
        }
    }
    static final class Corpus {
        final List<Turn> turns=new ArrayList<>();
        void observe(boolean mine,String message,long stamp){
            String s=Persona.clean(message).replace("||","｜ ｜");
            if(s.isEmpty()||s.equals("…")||LineHistory.SKIP.matcher(s).matches())return;
            Turn prev=turns.isEmpty()?null:turns.get(turns.size()-1);
            if(prev==null||prev.mine!=mine||stamp<prev.last||stamp-prev.last>BURST){
                prev=new Turn(mine);turns.add(prev);
            }
            prev.add(s,stamp);
        }
        List<Pair> pairs(){
            List<Pair> result=new ArrayList<>();
            for(int i=1;i<turns.size();i++){
                Turn t=turns.get(i),q=turns.get(i-1);
                if(t.mine||!q.mine)continue;
                String trigger=q.text.toString();
                if(i>=2){
                    Turn older=turns.get(i-2);
                    if(older.mine&&q.last>=older.last&&q.last-older.last<Conversation.BREAK)
                        trigger=older.text+"\n"+trigger;
                }
                result.add(new Pair(trigger,t.text.toString()));
            }
            return result;
        }
    }
    static byte[] serialize(float[] v){
        if(v==null||v.length==0)throw new IllegalArgumentException("Missing embedding");
        ByteBuffer buffer=ByteBuffer.allocate(v.length*4).order(ByteOrder.LITTLE_ENDIAN);
        double norm=0;
        for(float x:v){norm+=(double)x*x;buffer.putFloat(x);}
        if(!Double.isFinite(norm)||norm==0)throw new IllegalArgumentException("Invalid embedding");
        return buffer.array();
    }
    static double cosine(float[] q,byte[] blob){
        if(blob==null||blob.length!=q.length*4)return -1;
        ByteBuffer b=ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN);
        double dot=0,aa=0,bb=0;
        for(float x:q){
            double y=b.getFloat();
            dot+=x*y;aa+=(double)x*x;bb+=y*y;
        }
        double sim=dot/Math.sqrt(aa*bb);
        return Double.isFinite(sim)?Math.min(1,sim):-1;
    }
    static final class Nearest {
        final float[] query;
        final List<Pair> pairs=new ArrayList<>();
        final List<Double> scores=new ArrayList<>();
        Nearest(float[] query){this.query=query;}
        void consider(String trigger,String reply,byte[] vector){
            double score=cosine(query,vector);
            if(score<MIN_COSINE)return;
            int at=0;
            while(at<scores.size()&&scores.get(at)>=score)at++;
            if(at==TOP)return;
            scores.add(at,score);pairs.add(at,new Pair(trigger,reply));
            if(scores.size()>TOP){scores.remove(TOP);pairs.remove(TOP);}
        }
    }
}
