package android.os;
import java.util.*;
public class Handler{
 private static final TreeMap<Long,ArrayList<Runnable>> tasks=new TreeMap<>();
 public Handler(Looper l){}
 public void post(Runnable r){postDelayed(r,0);}
 public void postDelayed(Runnable r,long delay){tasks.computeIfAbsent(SystemClock.now+delay,t->new ArrayList<>()).add(r);}
 public void removeCallbacks(Runnable r){for(var q:tasks.values())q.removeIf(x->x==r);}
 public static void advance(long delta){
   long end=SystemClock.now+delta;
   while(!tasks.isEmpty() && tasks.firstKey()<=end){
     var entry=tasks.pollFirstEntry(); SystemClock.now=entry.getKey();
     for(Runnable task:entry.getValue())task.run();
   }
   SystemClock.now=end;
 }
}
