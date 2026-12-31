package cn.sinjet.hudbridge;

import java.util.Arrays;

/** Keep guidance (10001) independent from traffic (13011, normally every six seconds). */
final class RouteSession {
    static final long FRESH_MS=25000L;
    private final HudProtocol hud;
    private byte[] sent;
    private int total,remaining=-1,sentRemaining=-1;
    private long trafficAt=-1,guidanceAt=-1;
    private RouteStrip traffic;
    private String status="等待全程数据";
    private String event;
    RouteSession(HudProtocol hud){this.hud=hud;}
    String status(){return status;}
    String takeEvent(){String result=event;event=null;return result;}

    void reset(boolean clear) {
        if(clear)hud.strip(new byte[0]);
        total=0; remaining=-1; traffic=null; sent=null;
        trafficAt=guidanceAt=-1; sentRemaining=-1;
        status="等待全程数据";
        event=null;
    }
    void discard(String why){
        traffic=null;trafficAt=-1;
        event=why+"，清除旧路况";
    }

    void distance(int length,int left,long now){
        if(length<=0)length=total;
        // Do not turn a partial guidance broadcast into a route change.
        if(left<0 || length<=0 || length>Guidance.MAX_METERS)return;
        if(left>length){
            if(!RouteStrip.similar(length,left))return;
            left=length;
        }
        if(traffic!=null && (!RouteStrip.similar(length,traffic.total)
                || (remaining>=0 && left-remaining>100) || left-traffic.remaining>100)){
            discard("导航里程明显变化 "+total+"/"+remaining+" → "+length+"/"+left);
        }
        total=length;remaining=left;guidanceAt=now;
    }

    // Return true only for a new usable colour sample. Rejected packets must
    // never extend the timer or cancel a pending expiry while the car is stopped.
    boolean traffic(RouteStrip value,long now){
        boolean recent=guidanceAt>=0 && now-guidanceAt<=12000;
        if(value==null)return reject("路况不完整或分段长度不符");
        boolean same=RouteStrip.similar(total,value.total);
        if((same && value.remaining>remaining+100) ||
                (recent && (!same || Math.abs(value.remaining-remaining)>500))){
            return reject("路况与导航不同步 "+value.total+"/"+value.remaining+" 对 "+total+"/"+remaining);
        }
        if(!recent){
            if(!same && traffic!=null)discard("路况全程变化");
            remaining=same?Math.min(remaining,value.remaining):value.remaining;
            total=value.total;
        }
        if(!value.colored)return reject("未收到可用颜色");
        traffic=value;trafficAt=now;
        return true;
    }
    boolean reject(String why){
        event=why+(traffic!=null?"，沿用上次路况":"，暂无可用路况");
        return false;
    }
    void render(int mode,long now,boolean force){
        if(traffic!=null && now-trafficAt>=FRESH_MS)discard("路况已满25秒，回退蓝灰");
        if(mode==0 || !RouteStrip.valid(total,remaining)){
            if(force || sent!=null)hud.strip(new byte[0]);
            sent=null;sentRemaining=-1;
            status=mode==0?"已关闭":"等待全程数据";
            return;
        }
        RouteStrip strip=mode==2 && traffic!=null?traffic:RouteStrip.plain(total,remaining);
        // Keep 01/02's denominator equal to the sum of the 34/31 segments.
        // Only the marker follows new guidance between traffic updates.
        int marker=Math.min(remaining,strip.total);
        boolean changed=force || !Arrays.equals(sent,strip.data);
        if(changed)hud.strip(strip.data);
        if(changed || sentRemaining!=marker)hud.progress(marker,strip.total);
        sent=strip.data;sentRemaining=marker;
        status=(strip.colored?"彩色路况 · "+strip.data.length/4+" 段":"蓝灰进度")+" · "+((strip.total-marker)*100L/strip.total)+"%";
    }
}
