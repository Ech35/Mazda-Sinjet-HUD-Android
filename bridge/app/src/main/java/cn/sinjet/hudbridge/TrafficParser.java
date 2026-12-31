package cn.sinjet.hudbridge;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Iterator;
import java.util.TreeMap;

/** 13011 may contain numeric strings, whitespace around keys, or a JSON array string. */
final class TrafficParser {
    private static JSONObject keys(JSONObject src) throws Exception {
        JSONObject out=new JSONObject();
        for(Iterator<?> it=src.keys();it.hasNext();){
            String key=(String)it.next();
            out.put(key.trim(),src.get(key));
        }
        return out;
    }
    // Explicit disable must be distinguishable from an incomplete packet.
    private final JSONObject root;
    TrafficParser(String raw) throws Exception {
        if(raw==null || raw.isEmpty() || raw.length()>262144)throw new IllegalArgumentException();
        root=keys(new JSONObject(raw));
    }
    boolean disabled(){
        return !root.optBoolean("tmc_segment_enabled",true) || "0".equals(root.optString("tmc_segment_enabled"));
    }
    RouteStrip read() throws Exception {
        if(disabled())return null;
        int total=root.optInt("total_distance",-1),done=root.optInt("finish_distance",-1);
        int left=root.optInt("residual_distance",done>=0 && done<=total?total-done:-1);
        if(!RouteStrip.valid(total,left) || (done>=0 && Math.abs((long)done+left-total)>RouteStrip.tolerance(total)))return null;
        JSONArray a=root.optJSONArray("tmc_info");
        if(a==null)a=new JSONArray(root.optString("tmc_info","[]"));
        int n=a.length();
        if(n<1 || n>RouteStrip.MAX_INPUT || root.optInt("tmc_segment_size",n)!=n)return null;
        TreeMap<Integer,int[]> rows=new TreeMap<>();
        boolean numbered=false;
        for(int i=0;i<n;i++){
            JSONObject obj=keys(a.getJSONObject(i));
            if(i==0)numbered=obj.has("tmc_segment_number");
            if(numbered!=obj.has("tmc_segment_number"))return null;
            int num=numbered?obj.optInt("tmc_segment_number",-1):i;
            int length=obj.optInt("tmc_segment_distance",-1);
            if(num<0 || length<0 || rows.put(num,new int[]{obj.optInt("tmc_status",0),length})!=null)return null;
        }
        int[] colors=new int[n],lengths=new int[n];
        int k=0;
        for(int[] pair:rows.values()){colors[k]=pair[0];lengths[k++]=pair[1];}
        return RouteStrip.build(total,left,colors,lengths);
    }
}
