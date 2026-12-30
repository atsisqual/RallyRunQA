package io.rallyrun.mobiletas;
import android.app.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import android.net.Uri;
import java.util.*;

public class MainActivity extends Activity {
 WebView w;
 Button start;
 TextView status;
 Handler h=new Handler(Looper.getMainLooper());
 long lost,turnUntil,nextTurn; int warning,errors,held; volatile int session; int mask,frames,stale;
 long begun,down,still;
 boolean active,moved;
 double yaw;
 float[] x={.85f,.6f,.13f,.36f},y={.85f,.85f,.85f,.85f};
 boolean allowed(String u){return u!=null && "https://rallyrun.io".equals(Uri.parse(u).getScheme()+"://"+Uri.parse(u).getAuthority());}
 protected void onCreate(Bundle b){
  super.onCreate(b);
  LinearLayout root=new LinearLayout(this),bar=new LinearLayout(this);
  root.setOrientation(1);root.setBackgroundColor(0xff141922);
  root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
  status=new TextView(this);status.setTextColor(Color.WHITE);status.setPadding(20,0,4,0);status.setText("3 · Auto na grelha");
  bar.setGravity(Gravity.CENTER_VERTICAL);bar.addView(status,new LinearLayout.LayoutParams(0,-2,1));
  start=new Button(this);start.setText("Auto");start.setTextColor(Color.BLACK);start.setBackgroundColor(0xff66eac1);bar.addView(start);
  Button reload=new Button(this);reload.setText("↻");reload.setMinWidth(0);bar.addView(reload,(int)(54*getResources().getDisplayMetrics().density),-2);
  root.addView(bar);w=new WebView(this);root.addView(w,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
  w.getSettings().setJavaScriptEnabled(true);w.getSettings().setDomStorageEnabled(true);w.getSettings().setAllowFileAccess(false);w.getSettings().setAllowContentAccess(false);
  w.setWebChromeClient(new WebChromeClient());
  w.setWebViewClient(new WebViewClient(){
   public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return r.isForMainFrame()&&!allowed(r.getUrl().toString());}
   public void onPageStarted(WebView v,String u,Bitmap b){stop("3 · Auto na grelha");}
  });
  w.loadUrl("https://rallyrun.io/");
  reload.setOnClickListener(v->{stop("A carregar");w.reload();});
  start.setOnClickListener(v->{
   if(active){stop("Parado");return;}
   if(!allowed(w.getUrl()))return;
   lost=turnUntil=nextTurn=0;warning=errors=held=0;active=true;frames=stale=0;moved=false;yaw=0;lane=0;begun=still=SystemClock.uptimeMillis();start.setText("Parar");w.setKeepScreenOn(true);w.requestFocus();loadLap(++session);
  });
  Updates.check(this);
 }
 void stop(String s){active=false;session++;press(0);w.setKeepScreenOn(false);status.setText(s);start.setText("Auto");}
 protected void onPause(){stop("Em pausa");super.onPause();}
 void press(int next){
  for(int phase=0;phase<2;phase++)for(int k=0;k<4;k++){
   int bit=1<<k;
   boolean add=(next&bit)!=0;
   if(((mask^next)&bit)==0||add!=(phase==1))continue;
   long now=SystemClock.uptimeMillis();
   if(mask==0)down=now;
   int all=mask|bit,n=Integer.bitCount(all),j=0,index=0;
   MotionEvent.PointerProperties[] p=new MotionEvent.PointerProperties[n];
   MotionEvent.PointerCoords[] c=new MotionEvent.PointerCoords[n];
   for(int a=0;a<4;a++)if((all&(1<<a))!=0){
    if(k==a)index=j;
    p[j]=new MotionEvent.PointerProperties();p[j].id=a;p[j].toolType=1;
    c[j]=new MotionEvent.PointerCoords();c[j].x=x[a]*w.getWidth();c[j].y=y[a]*w.getHeight();c[j].pressure=1;c[j].size=.05f;j++;
   }
   int action=n==1?(add?0:1):((add?5:6)|(index<<8));
   MotionEvent e=MotionEvent.obtain(down,now,action,n,p,c,0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
   w.dispatchTouchEvent(e);e.recycle();mask^=bit;
  }
 }

 int[] lap;
 int last;
 String driver;
 org.json.JSONObject get(String path)throws Exception{
  java.net.HttpURLConnection c=(java.net.HttpURLConnection)new java.net.URL("https://rallyrun.io/api/"+path).openConnection();
  c.setConnectTimeout(6000);c.setReadTimeout(6000);
  try(Scanner s=new Scanner(c.getInputStream(),"UTF-8")){return new org.json.JSONObject(s.useDelimiter("\\A").next());}
  finally{c.disconnect();}
 }
 void loadLap(int id){
  status.setText("A procurar volta digital…");
  new Thread(()->{
   try{
    org.json.JSONObject hist=get("board?history=1");
    String day=hist.getString("today");
    org.json.JSONObject stage=hist.getJSONArray("days").getJSONObject(0);
    if(!stage.getString("day").equals(day))throw new Exception();
    String q="?day="+day+"&course="+Uri.encode(stage.getString("course"));
    org.json.JSONArray board=get("board"+q).getJSONArray("entries");
    for(int j=0;j<Math.min(30,board.length())&&session==id;j++){
     org.json.JSONObject row=board.getJSONObject(j);
     if("pad".equals(row.optString("device")))continue;
     org.json.JSONObject g=get("ghost"+q+"&id="+Uri.encode(row.getString("id")));
     String s=g.getString("inputs");
     if(!s.matches("[0-9a-f][0-9a-z]{1,3}(\\.[0-9a-f][0-9a-z]{1,3})*"))continue;
     int n=g.getInt("ticks");
     if(n<1||n>57600||n!=row.getInt("ticks"))continue;
     int[] a=new int[n];int k=0;
     for(String part:s.split("\\.")){
      int end=k+Integer.parseInt(part.substring(1),36);
      if(end>n||end<=k)break;
      Arrays.fill(a,k,end,Character.digit(part.charAt(0),16));k=end;
     }
     if(k!=n)continue;
     String name=row.optString("name");
     h.post(()->{if(session==id){lap=a;driver=name;last=-1;begun=still=SystemClock.uptimeMillis();tick(id);}});
     return;
    }
    throw new Exception();
   }catch(Exception e){h.post(()->{if(session==id)stop("Sem replay digital disponível");});}
  }).start();
 }
 double lane;
 void tick(int id){
  if(session!=id)return;
  w.evaluateJavascript("(()=>{let t=document.querySelector('#timer');if(!t)return null;return [t.textContent,...[1,2,4,8].map(i=>{let b=[...document.querySelectorAll('[data-input]')].find(e=>+e.dataset.input===i&&e.offsetWidth&&e.offsetHeight);if(!b)return null;let r=b.getBoundingClientRect();return [(r.x+r.width/2)/innerWidth,(r.y+r.height/2)/innerHeight]})]})()",value->{
   if(session!=id)return;
   try{
    org.json.JSONArray a=new org.json.JSONArray(value);
    String[] t=a.getString(0).trim().split("[:.,]");
    if(t.length!=3)throw new Exception();
    int frame=(int)Math.round((Integer.parseInt(t[0])*60+Integer.parseInt(t[1])+Double.parseDouble("0."+t[2]))*60);
    if(frame>=lap.length){stop("Fim dos comandos");return;}
    if(frame<last||last<0&&frame!=0){stop("Reinicia na grelha");return;}
    if(last<0)for(int j=0;j<4;j++){
     org.json.JSONArray r=a.getJSONArray(j+1);
     x[j]=(float)r.getDouble(0);y[j]=(float)r.getDouble(1);
     if(!(x[j]>0&&x[j]<1&&y[j]>0&&y[j]<1))throw new Exception();
    }
    long now=SystemClock.uptimeMillis();
    if(frame!=last)still=now;
    if(now-still> (frame==0?10000:1000)){stop("Cronómetro parado");return;}
    if(frame!=last){press(lap[frame]);last=frame;status.setText(driver+" · "+a.getString(0));}
    w.postOnAnimation(()->tick(id));
   }catch(Exception e){stop("Ativa os botões na grelha");}
  });
 }
}
