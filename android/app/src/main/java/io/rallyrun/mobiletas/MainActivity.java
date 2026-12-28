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
 long lost,turnUntil,nextTurn; int warning,errors,held; int session,mask,frames,stale;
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
  status=new TextView(this);status.setTextColor(Color.WHITE);status.setPadding(20,0,4,0);status.setText("2.2 · Toca em Auto na partida");
  bar.setGravity(Gravity.CENTER_VERTICAL);bar.addView(status,new LinearLayout.LayoutParams(0,-2,1));
  start=new Button(this);start.setText("Auto");start.setTextColor(Color.BLACK);start.setBackgroundColor(0xff66eac1);bar.addView(start);
  Button reload=new Button(this);reload.setText("↻");reload.setMinWidth(0);bar.addView(reload,(int)(54*getResources().getDisplayMetrics().density),-2);
  root.addView(bar);w=new WebView(this);root.addView(w,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
  w.getSettings().setJavaScriptEnabled(true);w.getSettings().setDomStorageEnabled(true);w.getSettings().setAllowFileAccess(false);w.getSettings().setAllowContentAccess(false);
  w.setWebChromeClient(new WebChromeClient());
  w.setWebViewClient(new WebViewClient(){
   public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return r.isForMainFrame()&&!allowed(r.getUrl().toString());}
   public void onPageStarted(WebView v,String u,Bitmap b){stop("2.2 · Toca em Auto na partida");}
  });
  w.loadUrl("https://rallyrun.io/");
  reload.setOnClickListener(v->{stop("A carregar");w.reload();});
  start.setOnClickListener(v->{
   if(active){stop("Parado");return;}
   if(!allowed(w.getUrl()))return;
   lost=turnUntil=nextTurn=0;warning=errors=held=0;active=true;frames=stale=0;moved=false;yaw=0;lane=0;begun=still=SystemClock.uptimeMillis();start.setText("Parar");w.setKeepScreenOn(true);w.requestFocus();tick(++session);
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
     if(result!=0){
      img.recycle();press(0);
      if(++errors>=10)stop("Falha de imagem "+result);
      else h.postDelayed(()->tick(id),120);
      return;
     }
     errors=0;
     steer(img,speed);img.recycle();h.postDelayed(()->tick(id),45);
    },h);
   }catch(Exception e){stop("Volta a abrir a pista");}
  });
 }
 double lane;
 int green(Bitmap b,int x,int y){return Color.green(b.getPixel(x,y));}
 // Locate sustained painted stripes, fitting perspective over 25 rows.
 double road(Bitmap b){
  int[][] peaks=new int[25][320];
  for(int j=-12;j<=12;j++)for(int i=5;i<315;i++){
   int v=green(b,i,193+j);
   if(v>183)peaks[j+12][i]=Math.max(0,Math.min(24,v-Math.max(green(b,i-4,193+j),green(b,i+4,193+j))-5));
  }
  double best=0,result=Double.NaN;
  for(int side:new int[]{-1,1})for(int slope=0;slope<=24;slope+=2)
   for(int mid=16;mid<304;mid++){
    double offset=mid-160-side*65;
    if(Math.abs(offset)>90||Math.abs(offset-lane)>43)continue;
    int score=0,hits=0;
    for(int j=-12;j<=12;j++){
     int i=mid+(int)Math.round(j*side*slope*.1);
     if(i<2||i>317)continue;
     int[] row=peaks[j+12];int v=Math.max(row[i],Math.max(row[i-1],row[i+1]));
     if(v>6)hits++;score+=v;
    }
    double rank=score-3*Math.abs(offset-lane)-7*Math.abs(slope-12-side*offset*.17);
    if(hits>=13&&rank>best){best=rank;result=offset;}
   }
  return result;
 }
 void steer(Bitmap b,int speed){
  int red=0;
  for(int j=118;j<166;j+=2)for(int i=48;i<272;i+=2){
   int p=b.getPixel(i,j);
   if(Color.red(p)>170&&Color.green(p)<85&&Color.blue(p)<95)red++;
  }
  warning=red>950?warning+1:0;
  if(warning>=4){stop("Aviso vermelho · reinicia a volta");return;}
  long now=SystemClock.uptimeMillis();
  int ay=-1;
  for(int j=78;j<148;j++)for(int i=156;i<=164;i++){
   int p=b.getPixel(i,j);
   if(Color.red(p)>135&&Color.red(p)-Math.max(Color.green(p),Color.blue(p))>48)ay=j;
  }
  // Measure displacement from the same stroke at its base, including shadow.
  double base=0,far=0;int near=0,count=0,last=160;
  for(int d=5;d<=38&&ay>0;d++){
   int row=ay-d,best=145,bx=-1;
   for(int i=Math.max(2,last-5);i<=Math.min(317,last+5);i++){
    int v=green(b,i,row)+Math.abs(i-last)*4;
    if(v<best){best=v;bx=i;}
   }
   if(bx<0)continue;
   last=bx;
   if(d<=12){base+=bx;near++;}
   if(d>=23){far+=bx;count++;}
  }
  boolean map=near>=3&&count>=3;
  double bend=map?far/count-base/near:0;
  if(Math.abs(bend)<2.5)bend=0;
  // A tiny marker can disappear in the downscaled frame. Follow the
  // centred map stroke if present, without treating its shadow as yaw.
  if(!map){
   int anchor=-1;
   for(int i=157;i<=165;i++){
    int hits=0;
    for(int j=94;j<=103;j++)if(green(b,i,j)<130&&Math.max(green(b,i-7,j),green(b,i+7,j))>165)hits++;
    if(hits>=6){anchor=i;break;}
   }
   if(anchor>=0){
    int cx=anchor,n=0;double sum=0;
    for(int j=93;j>=71;j--){
     int best=150,bx=-1;
     for(int i=cx-4;i<=cx+4;i++){
      int v=green(b,i,j)+Math.abs(i-cx)*5;
      if(v<best){best=v;bx=i;}
     }
     if(bx<0)break;
     cx=bx;if(j<=84){sum+=cx-anchor;n++;}
    }
    if(n>=4){map=true;bend=Math.abs(sum/n)>3?sum/n:0;}
   }
  }
  double offset=road(b);
  boolean line=!Double.isNaN(offset);
  double drift=line?offset-lane:0;
  lane=line?lane+.52*drift:lane*.84;
  stale=map||line?0:stale+1;
  if(stale==0)lost=0;
  else if(lost==0)lost=now;
  if(lost!=0&&now-lost>8500){stop("Sem pista há 8 s · Auto para retomar");return;}
  // Keep the launch straight. Use time-based pulses across different frame rates.
  boolean launch=now-begun<1150&&bend==0&&Math.abs(lane)<28;
  yaw=launch?0:.55*yaw+.45*(bend+.12*lane+.10*Math.max(-20,Math.min(20,drift)));
  int dir=yaw<-2?4:yaw>2?8:0;
  if(dir!=held){held=dir;turnUntil=0;nextTurn=now;}
  double amount=Math.abs(yaw);
  if(dir!=0&&now>=nextTurn){
   turnUntil=now+(amount>8?142:amount>5?90:48);
   nextTurn=now+(amount>8?215:amount>5?245:305);
  }
  int turn=now<turnUntil?dir:0;
  int limit=stale>3?24:Math.abs(bend)>6||Math.abs(lane)>36?31:bend!=0||!line?42:60;
  int pedal=speed<0?(frames%10<3?1:0):speed<limit-2?1:speed>limit+9&&speed>32?2:0;
  press(pedal|turn);frames++;
  status.setText((speed<0?"?":speed+" km/h")+" "+(turn==4?"←":turn==8?"→":"↑")+" "+(map&&bend!=0?"Curva":line?"Faixa":map?"Mapa":"Lento"));
 }
}
