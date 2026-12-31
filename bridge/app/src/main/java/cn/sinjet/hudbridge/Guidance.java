package cn.sinjet.hudbridge;

import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure conversion rules. Keep AMap icon IDs separate from CarPlay action IDs. */
final class Guidance {
    static final int MAX_METERS=0xFFFFFF;
    private static final Pattern TIME=Pattern.compile("(?<![0-9])([01]?[0-9]|2[0-3])[:：]([0-5][0-9])(?![0-9])");
    private static final String[] ACTION={"","","左转","右转","左前方","右前方","左后方","右后方",
            "掉头","直行","途经点","进入环岛","驶出环岛","服务区","收费站","目的地","隧道","进入环岛","驶出环岛","右掉头","沿路行驶"};
    static int icon(int raw,int distance,boolean realTurn,boolean expanded) {
        if (!realTurn && distance>=2000) return expanded?43:9;
        if (expanded) {
            // New-generation theme bank. Original landmarks and roundabouts stay native.
            switch(raw) {
                case 2:return 41; case 3:return 42;
                case 4:case 65:return 56; case 5:case 66:return 57;
                case 6:return 54; case 7:return 55;
                case 8:return 44; case 9:return 43;
                case 17:return 99; case 18:return 100; case 19:return 59;
                case 20:return 40;
                default:break;
            }
        }
        if (raw>0 && raw<=16) return raw;
        switch(raw) {
            case 17:return 11; case 18:return 12;
            case 19:return 8; case 20:return 9;
            case 65:return 4; case 66:return 5;
            default:return 1; // legacy neutral marker, never invent a turn
        }
    }
    static boolean mapped(int v){return (v>=0 && v<=48) || v==54 || v==55 || v==61 || v==62;}
    // Never fabricate a straight arrow for unknown lanes. Only crop if every
    // recommended lane fits in one contiguous six-position window.
    static int[] visibleLanes(int[] raw,boolean[] advised){
        if(raw.length==0 || raw.length!=advised.length)return null;
        boolean explicit=false;
        for(boolean a:advised)explicit|=a;
        int first=-1,last=-1;
        for(int i=0;i<raw.length;i++){
            int v=raw[i];
            if(!mapped(v))return null;
            if(explicit?advised[i]:(v>=15 && v<=48)||v==61||v==62){
                if(first<0)first=i;
                last=i;
            }
        }
        if(raw.length<=6)return raw;
        if(first<0 || last-first>=6)return null;
        int start=Math.max(0,Math.min(raw.length-6,(first+last-5)/2));
        return java.util.Arrays.copyOfRange(raw,start,start+6);
    }

    static int validLimit(int v) {return v>0 && v<=200?v:0;}
    static String arrival(String eta,int sec,long now) {
        Matcher m=TIME.matcher(eta==null?"":eta);
        if(m.find()) return (m.group(1).length()==1?"0":"")+m.group(1)+":"+m.group(2);
        if(sec<0)return "";
        Calendar c=Calendar.getInstance();
        c.setTimeInMillis(now+sec*1000L);
        return String.format(Locale.ROOT,"%02d:%02d",c.get(Calendar.HOUR_OF_DAY),c.get(Calendar.MINUTE));
    }
    static String duration(int seconds,boolean compact) {
        if(seconds<0)return "";
        if(seconds<60)return compact?"<1min":"不足1分钟";
        int min=seconds/60;
        if(min<60)return min+(compact?"min":"分钟");
        return min/60+(compact?"h":"小时")+(min%60==0?"":min%60+(compact?"m":"分"));
    }
    static String distance(int meters,boolean compact) {
        if(meters<0)return "";
        if(meters<1000)return meters+(compact?"m":"米");
        int tenths=(meters+50)/100;
        return tenths/10+(tenths%10==0?"":"."+tenths%10)+(compact?"km":"公里");
    }
    static String clean(String raw) {
        if(raw==null)return "";
        StringBuilder sb=new StringBuilder();
        int bytes=0;
        for(int i=0;i<raw.length() && bytes<120;i++){
            char ch=raw.charAt(i);
            if(ch<32||ch==127||Character.isSurrogate(ch))continue;
            bytes+=ch<128?1:ch<2048?2:3;
            if(bytes<=120)sb.append(ch);
        }
        return sb.toString().trim();
    }
    static String top(int mode,int raw,String next,String current,int rem,int sec,String eta) {
        String road=!next.isEmpty()?"前方："+next:current.isEmpty()?"":"当前："+current;
        String duration=duration(sec,false),result="";
        switch(mode){
            case 1:if(!current.isEmpty())result="当前："+current;break;
            case 2:if(rem>=0)result="剩余"+distance(rem,false);break;
            case 3:if(sec>=0)result="剩余"+duration;break;
            case 4:if(!eta.isEmpty())result=eta+"到达";break;
            case 5:
                result=duration+(!duration.isEmpty()&&!eta.isEmpty()?" · ":"")+(!eta.isEmpty()?eta+"到达":"");
                break;
            case 6:if(rem>=0&&sec>=0)result=distance(rem,true)+" · "+duration(sec,true);break;
            case 7:
                String action=raw>=0&&raw<ACTION.length?ACTION[raw]:raw==65?"左前方":raw==66?"右前方":"";
                if(!action.isEmpty())result=action+(next.isEmpty()?"":"："+next);
                break;
            default:break;
        }
        return clean(result.isEmpty()?road:result);
    }
}
