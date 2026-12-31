package android.os;
public class Handler{
 public static Runnable timer;
 public static long due;
 public Handler(Looper l){}
 // Only the traffic cache has a deadline. Arrival must clear immediately.
 public void postDelayed(Runnable r,long delay){
  if(timer!=null)throw new AssertionError("unexpected concurrent timer");
  timer=r;due=SystemClock.now+delay;
 }
 public void removeCallbacks(Runnable r){if(timer==r)timer=null;}
 public static void advance(long dt){
  SystemClock.now+=dt;
  if(timer!=null && SystemClock.now>=due){Runnable r=timer;timer=null;r.run();}
 }
 public void removeCallbacksAndMessages(Object o){timer=null;}
}
