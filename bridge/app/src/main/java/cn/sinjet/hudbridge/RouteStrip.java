package cn.sinjet.hudbridge;

import java.util.Arrays;

/** Distances are metres in start-to-destination order. The HUD paints bottom-up.
 * Cap to 24 runs (102 bytes including the BLE envelope). If a route is very dense,
 * sample equal-distance bins and preserve the worst known congestion in each bin.
 */
final class RouteStrip {
    static final int MAX_RUNS=24;
    static final int MAX_INPUT=2048;
    final int total, remaining;
    final byte[] data;
    final boolean colored;
    private RouteStrip(int total,int remaining,byte[] data,boolean colored) {
        this.total=total;this.remaining=remaining;this.data=data;this.colored=colored;
    }
    static boolean valid(int total,int remaining){
        return total>0 && total<=Guidance.MAX_METERS && remaining>=0 && remaining<=total;
    }
    // Allow rounding between broadcasts, bounded on short and very long trips.
    static int tolerance(int total){return Math.max(5,Math.min(30,total/500));}
    static boolean similar(int a,int b){
        return a>0 && b>0 && Math.abs((long)a-b)<=tolerance(Math.min(a,b));
    }
    static RouteStrip plain(int total,int remaining){
        if(!valid(total,remaining))return null;
        return new RouteStrip(total,remaining,new byte[]{0,(byte)total,(byte)(total>>8),(byte)(total>>16)},false);
    }
    // AMap variants send either the remaining span or the entire route with a
    // completed prefix (status 10). Never stretch an inconsistent partial list.
    static RouteStrip build(int total,int remaining,int[] colors,int[] lengths){
        if(!valid(total,remaining) || colors.length==0 || colors.length>MAX_INPUT ||
                colors.length!=lengths.length || remaining==0)return null;
        int n=lengths.length,done=total-remaining;
        long sum=0, gray=0;
        boolean started=false;
        for(int i=0;i<n;i++){
            if(lengths[i]<0 || lengths[i]>total+tolerance(total))return null;
            sum+=lengths[i];
            if(colors[i]==10){
                if(started)return null;
                gray+=lengths[i];
            }else if(lengths[i]>0) started=true;
        }
        int tolerance=Math.min(100,Math.max(tolerance(total),n));
        if(!started || (gray>0 && Math.abs(gray-done)>tolerance))return null;
        boolean full=gray>0 || Math.abs(sum-total)<Math.abs(sum-remaining);
        int span=full?total:remaining;
        if(sum<=0 || Math.abs(sum-span)>tolerance || Math.abs(sum-span)*100>span*2L)return null;
        int[] ends=new int[n+1],states=new int[n+1];
        int runs=0,base=full?0:done;
        if(base>0)ends[runs++]=base;
        long walked=0;
        for(int i=0;i<n;i++){
            walked+=lengths[i];
            int end=base+(int)((walked*span+sum/2)/sum);
            int color=colors[i]>=1 && colors[i]<=4?colors[i]:0;
            if(end==0 || (runs>0 && end==ends[runs-1]))continue;
            if(runs>0 && states[runs-1]==color)ends[runs-1]=end;
            else {states[runs]=color;ends[runs++]=end;}
        }
        boolean colored=false;
        byte[] packed=new byte[MAX_RUNS*4];
        int index=0,prev=0,ptr=0;
        int count=Math.min(runs,MAX_RUNS);
        for(int i=0;i<count;i++){
            int end=runs<=MAX_RUNS?ends[i]:(int)((long)total*(i+1)/count);
            int color=states[ptr];
            while(ptr<runs-1 && ends[ptr]<end)color=Math.max(color,states[++ptr]);
            while(ptr<runs-1 && ends[ptr]<=end)ptr++;
            if(end<=prev)continue;
            colored|=color>0;
            int length=end-prev;
            if(index>0 && packed[index-4]==color){
                index-=4;
                length+= (packed[index+1]&255)|((packed[index+2]&255)<<8)|((packed[index+3]&255)<<16);
            }
            packed[index++]=(byte)color;
            packed[index++]=(byte)length;
            packed[index++]=(byte)(length>>8);
            packed[index++]=(byte)(length>>16);
            prev=end;
        }
        if(prev!=total || !colored)return plain(total,remaining);
        return new RouteStrip(total,remaining,Arrays.copyOf(packed,index),true);
    }
}
