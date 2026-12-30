package jp.local.probe;

/** Per-loaded-model cost estimates. All durations are in milliseconds. */
final class ComputePolicy {
    static final int ALWAYS=0, EXCEPT_SAVER=1, FOREGROUND=2;
    static final String[] MODES={"常にオン","省電力モード時のみオフ","常にオフ"};
    static boolean allowed(int mode,boolean visible,boolean interactive,boolean locked,boolean saver){
        return (visible&&interactive&&!locked)||mode==ALWAYS||mode==EXCEPT_SAVER&&!saver;
    }
    static final int[] WINDOWS={100,80,60,40,20};
    static int window(int value){
        for(int n:WINDOWS)if(n==value)return n;
        return 60;
    }
    static final class Pace {
        final int threads,rest;
        Pace(int threads,int rest){this.threads=threads;this.rest=rest;}
    }
    private final int cores;
    private double promptMs,tokenMs;
    ComputePolicy(long bytes,int threads){
        cores=Math.max(1,threads);
        double gb=Math.max(.5,bytes/1e9);
        tokenMs=Math.max(45,gb*70)*6/cores;
        promptMs=tokenMs*.16;
    }
    void observe(boolean prompt,int units,long elapsed,int workers){
        if(units<=0||elapsed<=0)return;
        // Time spent waiting at the gate is excluded. Adapt quickly to a slower device.
        double cost=elapsed*Math.sqrt((double)workers/cores)/units;
        if(prompt)promptMs=blend(promptMs,cost);else tokenMs=blend(tokenMs,cost);
    }
    private double blend(double old,double cost){return old+(cost-old)*(cost>old?.55:.16);}
    Pace plan(long remaining,int prompt,int output,int attempt){
        // Reserve time for the semantic judge, possible retry and delivery.
        double budget=(remaining-650)*(attempt==1?.48:attempt==2?.65:.90);
        double work=promptMs*prompt+tokenMs*Math.max(1,output);
        if(budget<=work*1.35)return new Pace(cores,0);
        double slack=budget/work;
        int workers=Math.max(1,(int)Math.ceil(cores*1.25/slack));
        double interval=(budget-promptMs*prompt*cores/workers)/Math.max(1,output);
        int rest=prompt>0?0:(int)Math.min(300,Math.max(0,interval-tokenMs*cores/workers));
        return new Pace(workers,rest);
    }
}
