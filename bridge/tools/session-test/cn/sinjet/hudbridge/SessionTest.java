package cn.sinjet.hudbridge;
import android.content.*;
import android.os.*;
import java.util.*;
import java.nio.file.*;

public class SessionTest implements AmapAutoReceiver.StateListener {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("case "+checks);}
    final Context ctx=new Context();
    final ArrayList<byte[]> frames=new ArrayList<>();
    final HudProtocol hud=new HudProtocol(f->{
        int sum=0;
        for(int i=2;i<f.length-1;i++)sum+=f[i]&255;
        if(f.length!=(f[2]&255)+4 || (byte)sum!=f[f.length-1] || f.length>130)throw new AssertionError();
        frames.add(f);
    });
    final AmapAutoReceiver rx=new AmapAutoReceiver(ctx,hud,this);
    boolean nav;
    int samples;
    public void onGuidanceSample(){samples++;}
    public void onNavigationState(boolean value){nav=value;}
    public void onNavigationMessage(String s){}
    static Intent msg(int k){return new Intent(AmapAutoReceiver.ACTION_SEND).putExtra("KEY_TYPE",k);}
    void inject(Intent i){rx.onReceive(ctx,i);}
    byte[] last(int major,int cmd){
        for(int i=frames.size()-1;i>=0;i--){
            byte[] f=frames.get(i);
            if((f[3]&255)==major && (f[4]&255)==cmd)return f;
        }
        return null;
    }
    int count(int cmd){return (int)frames.stream().filter(f->(f[4]&255)==cmd).count();}
    static Intent info(){return msg(10001).putExtra("ICON",2).putExtra("NEXT_ROAD_NAME","中山路")
        .putExtra("SEG_REMAIN_DIS",2500).putExtra("ROUTE_ALL_DIS",10000).putExtra("ROUTE_REMAIN_DIS",8000)
        .putExtra("ROUTE_REMAIN_TIME",620).putExtra("ETA_TEXT","预计 19:33").putExtra("LIMITED_SPEED",80);}
    static Intent lanes(int n,boolean bad){
        StringJoiner j=new StringJoiner(",");
        for(int i=0;i<n;i++) j.add("{drive_way_lane_Back_icon:"+(bad?199:i==n-1?18:0)+"}");
        return msg(13012).putExtra("EXTRA_DRIVE_WAY","{drive_way_enabled:true,drive_way_size:"+n+",drive_way_info:["+j+"]}");
    }
    void idle(){
        rx.start();state(116);inject(lanes(3,false));inject(msg(10001));tmc(8000,1);
        check(!nav && samples==0);
        state(8);check(nav);state(9);check(!nav);
        inject(info());check(!nav && samples==0);
        Handler.advance(3000);inject(info());check(nav && samples==1);
        state(39);check(!nav);rx.stop();
    }
    void run()throws Exception {
        rx.start();rx.onTransportReady();frames.clear();
        inject(msg(10019).putExtra("EXTRA_STATE",8));
        inject(info());check(nav);check(last(1,0)[5]==2);check(last(1,1)[7]==80);
        check(last(1,2)[5]==(byte)8000);check(last(52,49).length==10);
        check(count(226)==0 && count(7)==0);
        inject(info().putExtra("CAMERA_SPEED",60));check(last(1,1)[7]==60);
        inject(info().putExtra("LIMITED_SPEED",-1));check(last(1,1)[7]==0);
        String tmc="{\" tmc_segment_enabled \":true,total_distance:10000,residual_distance:8000,finish_distance:2000,tmc_info:[";
        for(int i=4;i>=1;i--)tmc+="{tmc_segment_number:'"+i+"',tmc_segment_distance:'2000',tmc_status:"+i+"}"+(i==1?"":",");
        tmc+="]}";
        Intent traffic=msg(13011).putExtra("EXTRA_TMC_SEGMENT",tmc);
        inject(traffic);
        byte[] strip=last(52,49);
        check(strip.length==26);
        for(int i=0;i<5;i++)check(strip[i*4+5]==i);
        Files.write(Paths.get("build/strip.frame"),strip);
        Files.write(Paths.get("build/progress.frame"),last(1,2));
        inject(traffic);check(last(52,49)==strip);
        inject(info().putExtra("ROUTE_REMAIN_DIS",7000));check(last(52,49)==strip);
        Handler.advance(26000);check(last(52,49).length==10);
        inject(traffic);check(last(52,49).length==10);
        inject(info());inject(traffic);check(last(52,49).length==26);
        inject(msg(13011).putExtra("EXTRA_TMC_SEGMENT","{tmc_segment_enabled:false}"));
        check(last(52,49).length==26);
        inject(lanes(8,false));check(last(1,17)[5]==6);check(last(1,17)[11]==1);
        check(count(52)==1);Files.write(Paths.get("build/notice.frame"),last(52,52));
        inject(lanes(8,false));check(count(52)==1);
        inject(lanes(3,true));check(last(1,17)[5]==0);check(count(52)==2);
        inject(msg(10016));inject(lanes(3,false));check(last(1,17)[5]==3);
        ctx.prefs.put(BridgePrefs.TOP,5);ctx.prefs.put(BridgePrefs.BOTTOM,true);
        ctx.prefs.put(BridgePrefs.CLOCK,true);ctx.prefs.put(BridgePrefs.ICONS,true);
        rx.reload();check(count(226)==3);check(count(7)==1);check(last(1,0)[5]==41);
        byte[] top=last(1,5);check(new String(top,5,top.length-6,"UTF-8").equals("10分钟 · 19:33到达"));
        rx.onTransportLost();frames.clear();rx.onTransportReady();
        check(last(1,0)[5]==41 && count(226)==3 && count(7)==1 && count(49)==1 && last(1,17)[5]==3);
        inject(msg(12103).putExtra("EXTRA_NAVI_REROUTE_RESULT",true));
        check(nav && last(52,49).length==6 && last(1,226).length==9);
        inject(info());check(last(1,2)!=null);inject(msg(10019).putExtra("EXTRA_STATE",39));
        check(!nav && last(1,0)[5]!=15 && last(52,49).length==6);
        check(!nav && last(1,224)[5]==0);
        frames.clear();inject(traffic);inject(info());inject(lanes(3,false));check(frames.isEmpty());
        inject(msg(10019).putExtra("EXTRA_STATE",8));inject(info());check(nav);
        ctx.prefs.put(BridgePrefs.BOTTOM,false);
        ctx.prefs.put(BridgePrefs.ROUTE,0);
        rx.reload();check(last(52,49).length==6 && last(1,226).length==9);
        frames.clear();inject(info());inject(traffic);check(count(226)==0 && count(49)==0);
        rx.endSession();check(!nav);
        rx.stop();
    }
    void state(int s){inject(msg(10019).putExtra("EXTRA_STATE",s));}
    void tmc(int length,int status){
        inject(msg(13011).putExtra("EXTRA_TMC_SEGMENT","{total_distance:10000,finish_distance:2000,residual_distance:8000,tmc_info:[{tmc_status:"+status+",tmc_segment_distance:"+length+"}]}"));
    }
    int le(int offset){
        byte[] p=last(1,2);
        return (p[offset]&255)+((p[offset+1]&255)<<8)+((p[offset+2]&255)<<16);
    }
    void colors(){
        rx.start();rx.onTransportReady();state(8);inject(info());tmc(8000,1);
        byte[] green=last(52,49);
        check(green.length==14 && green[9]==1);
        Handler.advance(1000);
        inject(info().putExtra("ROUTE_ALL_DIS",10001).putExtra("ROUTE_REMAIN_DIS",7990));
        check(last(52,49)==green && le(5)==7990 && le(9)==10000);
        tmc(7997,1);
        check(last(52,49)==green);
        long expiry=Handler.due;
        Handler.advance(6000);
        inject(msg(13011).putExtra("EXTRA_TMC_SEGMENT","{tmc_segment_enabled:0}"));
        check(last(52,49)==green && Handler.due==expiry);
        tmc(125,1);tmc(8000,0);
        inject(msg(13011).putExtra("EXTRA_TMC_SEGMENT","bad"));
        inject(msg(13011).putExtra("EXTRA_TMC_SEGMENT","{total_distance:12000,residual_distance:8000,tmc_info:[{tmc_status:2,tmc_segment_distance:8000}]}"));
        check(last(52,49)==green && Handler.due==expiry && Handler.timer!=null);
        Handler.advance(18999);
        check(last(52,49)==green);
        Handler.advance(1);
        check(last(52,49).length==10 && le(5)==7990 && le(9)==10001);
        inject(info());tmc(8000,1);tmc(8000,3);
        check(last(52,49)[9]==3);
        inject(info().putExtra("ROUTE_ALL_DIS",12000));
        check(last(52,49).length==10 && le(9)==12000);
        inject(info());tmc(8000,1);
        inject(msg(12103).putExtra("EXTRA_NAVI_REROUTE_RESULT",true));
        check(last(52,49).length==6 && Handler.timer==null);
        inject(info());check(last(52,49).length==10);
        rx.endSession();rx.stop();
    }
    void arrivals() throws Exception {
        rx.start(); rx.onTransportReady();
        for (int stop : new int[]{39,9,11,12}){
            state(8); inject(info()); tmc(8000,1); inject(lanes(4,false));
            frames.clear(); state(stop);
            check(!nav && Handler.timer==null && last(1,224)[5]==0);
            check(last(1,0)==null && last(52,49).length==6);
            check(last(1,17)[5]==0 && last(1,19)[7]==0 && last(1,1)[7]==0);
            Handler.advance(4); state(9); state(39); inject(info());
            check(!nav && last(1,0)==null);
            state(10); inject(info().putExtra("ICON",15).putExtra("SEG_REMAIN_DIS",32));
            check(nav && last(1,0)[5]==15 && last(1,0)[6]==32);
            state(stop); check(!nav && Handler.timer==null);
        }
        state(8); inject(info()); Handler.advance(5100);
        check(nav && last(1,0)[5]==2);
        rx.endSession(); rx.stop();
    }
    public static void main(String[] a)throws Exception{
        new SessionTest().idle();
        new SessionTest().run();
        new SessionTest().colors();
        new SessionTest().arrivals();
        check(Guidance.duration(59,true).equals("<1min"));check(Guidance.duration(60,true).equals("1min"));
        check(Guidance.duration(5100,true).equals("1h25m"));check(Guidance.duration(620,false).equals("10分钟"));
        check(Guidance.arrival("8:15:46",0,0).equals("08:15"));
        check(Guidance.icon(2,2200,false,false)==9 && Guidance.icon(2,2200,true,false)==2);
        check(Guidance.icon(999,0,true,true)==1 && Guidance.icon(17,0,true,true)==99);
        check(Guidance.clean("路".repeat(100)).getBytes("UTF-8").length==120);
        check(Guidance.visibleLanes(new int[]{15,0,0,0,0,0,15},new boolean[7])==null);
        check(RouteStrip.build(1000,800,new int[]{2},new int[]{350})==null);
        check(RouteStrip.build(1000,800,new int[]{10,1},new int[]{200,800}).data.length==8);
        check(RouteStrip.build(1000,800,new int[]{1,2},new int[]{200,800}).data.length==8);
        check(new TrafficParser("{total_distance:400,finish_distance:100,tmc_info:[{tmc_status:2}]}").read()==null);
        Random rnd=new Random(200);
        for(int i=0;i<2000;i++){
            int n=1+rnd.nextInt(360),done=rnd.nextInt(3000),left=0;
            int[] colors=new int[n],dist=new int[n];
            for(int j=0;j<n;j++){colors[j]=rnd.nextInt(6)-1;dist[j]=rnd.nextInt(1000)+1;left+=dist[j];}
            RouteStrip strip=RouteStrip.build(done+left,left,colors,dist);
            check(strip.data.length<=96 && strip.data.length%4==0);
            int sum=0;
            for(int j=0;j<strip.data.length;j+=4)sum+=(strip.data[j+1]&255)+((strip.data[j+2]&255)<<8)+((strip.data[j+3]&255)<<16);
            check(sum==left+done);
            if(i==0)Files.write(Paths.get("build/dense.frame"),strip.data);
        }
        System.out.println(checks+" checks passed, including 2000 synthetic routes");
    }
}
