package android.content;
public class Intent {
 java.util.Map<String,Object> m=new java.util.HashMap<>();
 String a;
 public Intent(String s){a=s;}
 public String getAction(){return a;}
 public boolean hasExtra(String k){return m.containsKey(k);}
 public Intent putExtra(String k,Object v){m.put(k,v);return this;}
 public int getIntExtra(String k,int d){return m.get(k) instanceof Integer?(int)m.get(k):d;}
 public boolean getBooleanExtra(String k,boolean d){return m.get(k) instanceof Boolean?(boolean)m.get(k):d;}
 public String getStringExtra(String k){return (String)m.get(k);}
}
