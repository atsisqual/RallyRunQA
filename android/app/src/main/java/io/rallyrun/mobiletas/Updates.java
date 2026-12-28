package io.rallyrun.mobiletas;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import java.io.*;
import java.net.*;
import java.util.Arrays;

public class Updates extends BroadcastReceiver {
 static String base="https://raw.githubusercontent.com/atsisqual/RallyRunQA/main/releases/";
 static InputStream open(String name)throws Exception{
  URLConnection c=new URL(base+name).openConnection();c.setConnectTimeout(10000);c.setReadTimeout(15000);return c.getInputStream();
 }
 static void check(Activity a){
  new Thread(()->{
   try{
    PackageManager pm=a.getPackageManager();
    PackageInfo self=pm.getPackageInfo(a.getPackageName(),64);
    long n;
    try(BufferedReader r=new BufferedReader(new InputStreamReader(open("version.txt")))){n=Long.parseLong(r.readLine());}
    if(n<=self.getLongVersionCode())return;
    File file=new File(a.getCacheDir(),"update.apk");
    try(InputStream in=open("RallyPilot.apk");OutputStream out=new FileOutputStream(file)){
     byte[] b=new byte[8192];int len,total=0;
     while((len=in.read(b))!=-1){total+=len;if(total>10000000)return;out.write(b,0,len);}
    }
    PackageInfo v=pm.getPackageArchiveInfo(file.getPath(),64);
    if(v==null||!self.packageName.equals(v.packageName)||v.getLongVersionCode()!=n||!Arrays.equals(self.signatures,v.signatures))return;
    a.runOnUiThread(()->{
     if(a.isFinishing()||a.isDestroyed())return;
     new AlertDialog.Builder(a).setTitle("Atualização pronta").setMessage("Instalar a versão "+n+"?").setNegativeButton("Depois",null).setPositiveButton("Instalar",(d,i)->{
      if(!pm.canRequestPackageInstalls()){a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+self.packageName)));return;}
      try{
       PackageInstaller pi=pm.getPackageInstaller();
       int id=pi.createSession(new PackageInstaller.SessionParams(1));
       try(PackageInstaller.Session s=pi.openSession(id)){
        try(InputStream in=new FileInputStream(file);OutputStream out=s.openWrite("base.apk",0,file.length())){
         byte[] b=new byte[8192];int len;while((len=in.read(b))!=-1)out.write(b,0,len);s.fsync(out);
        }
        s.commit(PendingIntent.getBroadcast(a,id,new Intent(a,Updates.class),android.os.Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0).getIntentSender());
       }
      }catch(Exception e){android.widget.Toast.makeText(a,"Instalação falhou",1).show();}
     }).show();
    });
   }catch(Exception ignored){}
  }).start();
 }
 public void onReceive(Context c,Intent i){
  if(i.getIntExtra(PackageInstaller.EXTRA_STATUS,1)==-1){
   Intent prompt=i.getParcelableExtra(Intent.EXTRA_INTENT);
   if(prompt!=null)c.startActivity(prompt.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
  }
 }
}
