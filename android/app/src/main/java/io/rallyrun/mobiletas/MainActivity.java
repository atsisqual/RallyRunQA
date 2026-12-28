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
 int session,mask,frames,stale;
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
  status=new TextView(this);status.setTextColor(Color.WHITE);status.setPadding(20,0,4,0);status.setText("Entra na pista e toca em Auto");
  bar.setGravity(Gravity.CENTER_VERTICAL);bar.addView(status,new LinearLayout.LayoutParams(0,-2,1));
  start=new Button(this);start.setText("Auto");start.setTextColor(Color.BLACK);start.setBackgroundColor(0xff66eac1);bar.addView(start);
  Button reload=new Button(this);reload.setText("↻");reload.setMinWidth(0);bar.addView(reload,(int)(54*getResources().getDisplayMetrics().density),-2);
  root.addView(bar);w=new WebView(this);root.addView(w,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
  w.getSettings().setJavaScriptEnabled(true);w.getSettings().setDomStorageEnabled(true);w.getSettings().setAllowFileAccess(false);w.getSettings().setAllowContentAccess(false);
  w.setWebChromeClient(new WebChromeClient());
  w.setWebViewClient(new WebViewClient(){
   public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return r.isForMainFrame()&&!allowed(r.getUrl().toString());}
   public void onPageStarted(WebView v,String u,Bitmap b){stop("Entra na pista e toca em Auto");}
  });
  w.loadUrl("https://rallyrun.io/");
  reload.setOnClickListener(v->{stop("A carregar");w.reload();});
  start.setOnClickListener(v->{
   if(active){stop("Parado");return;}
   if(!allowed(w.getUrl()))return;
   active=true;frames=stale=0;moved=false;yaw=0;begun=still=SystemClock.uptimeMillis();start.setText("Parar");w.setKeepScreenOn(true);w.requestFocus();tick(++session);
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
 void tick(int id){
  if(session!=id)return;
  w.evaluateJavascript("(()=>{let t=document.body.innerText, s=t.match(/([0-9]{1,3})[ ]*\\s*km\\s*\\/\\s*h/i);return [/race again|post my time|publicar o meu tempo|correr novamente/i.test(t),s?+s[1]:-1,...Array.from(document.querySelectorAll('button, [role=button],div,span')).filter(e=>e.childElementCount<3&&/^(acelera.*|gas|throttle|accelerate|freio|brake|travar|travão)$/i.test(e.textContent.trim())).map(e=>{let r=e.getBoundingClientRect();return [/^(gas|throttle|acel)/i.test(e.textContent.trim())?0:1,(r.x+r.width/2)/innerWidth,(r.y+r.height/2)/innerHeight]})]})()",value->{
   if(session!=id)return;
   try{
    org.json.JSONArray a=new org.json.JSONArray(value);
    if(a.getBoolean(0)&&moved){stop("Resultados detetados");return;}
    int speed=a.getInt(1);
    if(frames==0)for(int j=2;j<a.length();j++){
     org.json.JSONArray r=a.getJSONArray(j);int k=r.getInt(0);float u=(float)r.getDouble(1),v=(float)r.getDouble(2);
     if(u>.48&&u<1&&v>.58&&v<1){x[k]=u;y[k]=v;}
    }
    long now=SystemClock.uptimeMillis();
    if(speed>0){moved=true;still=now;}
    if(now-still>11000&&speed==0){stop("0 km/h · verifica os pedais");return;}
    if(now-begun>240000){stop("Tempo esgotado");return;}
    int[] pos=new int[2];w.getLocationInWindow(pos);
    Bitmap img=Bitmap.createBitmap(320,400,Bitmap.Config.ARGB_8888);
    PixelCopy.request(getWindow(),new Rect(pos[0],pos[1],pos[0]+w.getWidth(),pos[1]+w.getHeight()),img,result->{
     if(session!=id)return;
     if(result!=0){stop("Imagem indisponível");return;}
     steer(img,speed);img.recycle();h.postDelayed(()->tick(id),70);
    },h);
   }catch(Exception e){stop("Volta a abrir a pista");}
  });
 }
 void steer(Bitmap b,int speed){
  // Track the dark route immediately above the red position marker.
  int ax=160,ay=-1;
  for(int j=84;j<151;j++)for(int i=152;i<=168;i++){
   int p=b.getPixel(i,j);
   if(Color.red(p)>165&&Color.green(p)<115&&Color.blue(p)<115){ay=j;ax=i;}
  }
  double err=0;int count=0,last=ax;
  if(ay>0)for(int j=ay-5;j>ay-39;j--){
   int best=150,bx=-1;
   for(int i=last-5;i<=last+5&&i<319;i++){
    if(i<1)continue;
    int p=b.getPixel(i,j),v=Color.green(p)+Math.abs(i-last)*6;
    if(v<best){best=v;bx=i;}
   }
   if(bx<0)continue;
   last=bx;err+=(last-160);count++;
  }
  if(count<5){
   stale++;err=0;count=0;
   for(int j=168;j<202;j+=4){
    int best=25,center=-1;
    for(int i=95;i<226;i++){
     int score=Color.green(b.getPixel(i,j))-(Color.green(b.getPixel(i-6,j))+Color.green(b.getPixel(i+6,j)))/2-Math.abs(i-160)/5;
     if(score>best){best=score;center=i;}
    }
    if(center>=0){err+=(center-160)*.32;count++;}
   }
   if(count>=3)stale=0;
  }else stale=0;
  if(stale>50){stop("Sem referência · retoma na reta");return;}
  yaw=.62*yaw+.38*err/Math.max(1,count);
  int dir=yaw<-2?4:yaw>2?8:0;
  int limit=stale>4?20:Math.abs(yaw)>6?32:dir==0?72:48;
  int pedal=speed<0?(frames%10<5?1:0):speed<limit?1:speed>limit+12?2:0;
  press(pedal|(frames%5<3||Math.abs(yaw)>7?dir:0));frames++;
  status.setText((speed<0?"Sem leitura":speed+" km/h")+"  "+(dir==4?"←":dir==8?"→":"↑")+"  "+(pedal==1?"Gás":pedal==2?"Travão":"Livre"));
 }
}
