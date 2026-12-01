package link.anrat.firecast;

import android.app.Activity;
import android.os.Bundle;
import android.content.*;
import android.graphics.Color;
import android.net.wifi.p2p.*;
import android.view.*;
import android.widget.*;
import java.lang.reflect.Method;

public class MainActivity extends Activity {
    WifiP2pManager manager; WifiP2pManager.Channel channel;
    TextView status; EditText ip; SurfaceView screen; LinearLayout controls;
    volatile Sink sink; boolean registered; boolean connected; boolean surfaceReady;
    final int accent=0xffc4a7fa;
    final BroadcastReceiver receiver=new BroadcastReceiver(){ public void onReceive(Context c,Intent i){
        String a=i.getAction();
        if(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION.equals(a)) {
            if(manager!=null) manager.requestConnectionInfo(channel,info->{
                if(!info.groupFormed){connected=false; stop(); return;}
                if(connected)return;
                connected=true;
                if(!info.isGroupOwner && info.groupOwnerAddress!=null){ip.setText(info.groupOwnerAddress.getHostAddress()); start();}
                else note("Fire is group owner. Enter the source's Wi-Fi Direct IP manually.");
            });
        } else if(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION.equals(a) && i.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE,0)!=WifiP2pManager.WIFI_P2P_STATE_ENABLED) note("Wi-Fi Direct is disabled or unavailable.");
    }};
    @Override public void onCreate(Bundle b){super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root=new FrameLayout(this); root.setBackgroundColor(Color.BLACK);
        screen=new SurfaceView(this);root.addView(screen,new FrameLayout.LayoutParams(-1,-1));
        screen.getHolder().addCallback(new SurfaceHolder.Callback(){public void surfaceCreated(SurfaceHolder h){surfaceReady=true;}public void surfaceChanged(SurfaceHolder h,int f,int w,int z){}public void surfaceDestroyed(SurfaceHolder h){surfaceReady=false;stop();}});
        controls=new LinearLayout(this);controls.setOrientation(1);controls.setPadding(16,12,16,12);controls.setBackgroundColor(0xf51b1823);
        TextView title=new TextView(this);title.setText("FireCast / experimental");title.setTextColor(accent);title.setTextSize(20);controls.addView(title);
        status=new TextView(this);status.setTextColor(Color.WHITE);status.setText("Ready. Advertise the tablet, then open Wireless DeX on the phone.");controls.addView(status);
        ip=new EditText(this);ip.setSingleLine(true);ip.setTextColor(Color.WHITE);ip.setHintTextColor(0xffa9a4b3);ip.setHint("Source IP (manual fallback)");controls.addView(ip);
        LinearLayout buttons=new LinearLayout(this); controls.addView(buttons);
        button(buttons,"Advertise",v->advertise());button(buttons,"Connect",v->start());button(buttons,"Stop",v->stop());button(buttons,"Hide",v->controls.setVisibility(View.GONE));
        FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(-1,-2,Gravity.TOP);root.addView(controls,cp);
        screen.setOnClickListener(v->controls.setVisibility(View.VISIBLE));setContentView(root);
        manager=(WifiP2pManager)getSystemService(WIFI_P2P_SERVICE);
        if(manager!=null)channel=manager.initialize(this,getMainLooper(),()->note("Wi-Fi Direct channel lost; reopen FireCast."));
        if(channel==null)note("This Fire OS build does not expose Wi-Fi Direct.");
        IntentFilter f=new IntentFilter();f.addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION);f.addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION);registerReceiver(receiver,f);registered=true;
    }
    void button(LinearLayout row,String text,View.OnClickListener listener){Button b=new Button(this);b.setText(text);b.setTextColor(accent);b.setOnClickListener(listener);row.addView(b,new LinearLayout.LayoutParams(0,-2,1));}
    void note(String s){runOnUiThread(()->status.setText(s));}
    void advertise(){
        if(channel==null){note("No Wi-Fi Direct service.");return;}
        try{
            Class<?> c=Class.forName("android.net.wifi.p2p.WifiP2pWfdInfo");Object w=c.getConstructor().newInstance();
            c.getMethod("setWfdEnabled",boolean.class).invoke(w,true);
            c.getMethod("setDeviceType",int.class).invoke(w,1);
            c.getMethod("setSessionAvailable",boolean.class).invoke(w,true);
            c.getMethod("setControlPort",int.class).invoke(w,7236);
            c.getMethod("setMaxThroughput",int.class).invoke(w,50);
            Method m=manager.getClass().getMethod("setWFDInfo",WifiP2pManager.Channel.class,c,WifiP2pManager.ActionListener.class);
            m.invoke(manager,channel,w,new WifiP2pManager.ActionListener(){public void onSuccess(){note("WFD advertised. Searching for DeX source...");manager.discoverPeers(channel,new WifiP2pManager.ActionListener(){public void onSuccess(){}public void onFailure(int n){note("Peer discovery failed: "+n);}});}public void onFailure(int n){note("Fire OS rejected WFD advertisement ("+n+"). Manual IP only.");}});
        }catch(Exception e){note("Cannot advertise on this firmware: "+e.getClass().getSimpleName()+". Manual IP only.");}
    }
    void start(){String host=ip.getText().toString().trim(); if(host.isEmpty()||!surfaceReady){note("Enter a source IP and make sure the display is ready.");return;}stop();sink=new Sink(host,screen.getHolder().getSurface(),this::note,()->runOnUiThread(()->controls.setVisibility(View.GONE)));sink.start();}
    void stop(){Sink old=sink;sink=null;if(old!=null)old.close();if(controls!=null)controls.setVisibility(View.VISIBLE);}
    @Override protected void onDestroy(){stop();if(registered)unregisterReceiver(receiver);super.onDestroy();}
}
