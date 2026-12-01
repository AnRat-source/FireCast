package link.anrat.firecast;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import java.io.*;
import java.util.*;
import android.content.*;
import android.graphics.Color;
import android.net.wifi.p2p.*;
import android.view.*;
import android.widget.*;
import java.lang.reflect.Method;

public class MainActivity extends Activity {
    WifiP2pManager manager; WifiP2pManager.Channel channel;
    TextView status; EditText ip; SurfaceView screen; LinearLayout controls; FrameLayout root; int videoWidth=16, videoHeight=9; int touchWidth=1280,touchHeight=720; boolean touching=false; int lastX,lastY; long lastMove;
    volatile Sink sink; boolean registered; boolean connected; boolean surfaceReady;
    final Handler handler=new Handler();
    boolean auto=true, owner=false, lookupPending=false;
    String ownerIp=""; long generation=0;
    final Runnable poll=new Runnable(){public void run(){
        if(!auto || !connected || !owner || manager==null || channel==null)return;
        if(!lookupPending){
            lookupPending=true; final long token=generation;
            manager.requestGroupInfo(channel,group->{
                if(token!=generation)return;
                lookupPending=false;
                if(!auto || !connected || !owner || group==null || !group.isGroupOwner())return;
                if(sink!=null && !sink.closed)return;
                Collection<WifiP2pDevice> clients=group.getClientList();
                if(clients.isEmpty()){note("Wi-Fi Direct group ready. Waiting for DeX to join...");return;}
                String host=findPeer(group,ownerIp);
                if(host!=null){ip.setText(host);startHost(host);}
                else note("DeX joined ("+clients.size()+" peer). Waiting for its local IP on "+group.getInterface()+"...");
            });
        }
        handler.postDelayed(this,500);
    }};
    final int accent=0xffc4a7fa;
    final BroadcastReceiver receiver=new BroadcastReceiver(){ public void onReceive(Context c,Intent i){
        String a=i.getAction();
        if(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION.equals(a)) {
            if(manager!=null) manager.requestConnectionInfo(channel,info->{
                if(!info.groupFormed){if(connected){connected=false;owner=false;cancelPoll();stopSink();note("Peer disconnected. Select FireCast from DeX again.");}return;}
                boolean changed=!connected || owner!=info.isGroupOwner;
                connected=true;owner=info.isGroupOwner;
                ownerIp=info.groupOwnerAddress==null?"":info.groupOwnerAddress.getHostAddress();
                if(!auto)return;
                if(changed){cancelPoll();stopSink();}
                if(owner){handler.removeCallbacks(poll);handler.post(poll);}
                else if(!ownerIp.isEmpty() && (sink==null || sink.closed)){ip.setText(ownerIp);startHost(ownerIp);}
            });
        } else if(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION.equals(a) && i.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE,0)!=WifiP2pManager.WIFI_P2P_STATE_ENABLED) note("Wi-Fi Direct is disabled or unavailable.");
    }};
    @Override public void onCreate(Bundle b){super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root=new FrameLayout(this); root.setBackgroundColor(Color.BLACK);
        screen=new SurfaceView(this);root.addView(screen,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        root.addOnLayoutChangeListener((v,l,t,r,bottom,ol,ot,oright,ob)->fitVideo());
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        screen.getHolder().addCallback(new SurfaceHolder.Callback(){public void surfaceCreated(SurfaceHolder h){surfaceReady=true;if(auto && connected && !owner && !ownerIp.isEmpty())startHost(ownerIp);}public void surfaceChanged(SurfaceHolder h,int f,int w,int z){}public void surfaceDestroyed(SurfaceHolder h){surfaceReady=false;stop();}});
        controls=new LinearLayout(this);controls.setOrientation(1);controls.setPadding(16,12,16,12);controls.setBackgroundColor(0xf51b1823);
        TextView title=new TextView(this);title.setText("FireCast 0.4 / experimental");title.setTextColor(accent);title.setTextSize(20);controls.addView(title);
        status=new TextView(this);status.setTextColor(Color.WHITE);status.setText("Ready. Advertise the tablet, then open Wireless DeX on the phone.");controls.addView(status);
        ip=new EditText(this);ip.setSingleLine(true);ip.setTextColor(Color.WHITE);ip.setHintTextColor(0xffa9a4b3);ip.setHint("Source IP (manual fallback)");controls.addView(ip);
        LinearLayout buttons=new LinearLayout(this); controls.addView(buttons);
        button(buttons,"Advertise",v->advertise());button(buttons,"Connect",v->start());button(buttons,"Stop",v->stop());button(buttons,"Hide",v->controls.setVisibility(View.GONE));
        FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(-1,-2,Gravity.TOP);root.addView(controls,cp);
        screen.setOnTouchListener((v,e)->handleTouch(e));controls.setFocusableInTouchMode(true);setContentView(root);controls.requestFocus();getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        manager=(WifiP2pManager)getSystemService(WIFI_P2P_SERVICE);
        if(manager!=null)channel=manager.initialize(this,getMainLooper(),()->note("Wi-Fi Direct channel lost; reopen FireCast."));
        if(channel==null)note("This Fire OS build does not expose Wi-Fi Direct.");
        IntentFilter f=new IntentFilter();f.addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION);f.addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION);registerReceiver(receiver,f);registered=true;
    }
    void button(LinearLayout row,String text,View.OnClickListener listener){Button b=new Button(this);b.setText(text);b.setTextColor(accent);b.setOnClickListener(listener);row.addView(b,new LinearLayout.LayoutParams(0,-2,1));}
    void note(String s){runOnUiThread(()->status.setText(s));}
    void advertise(){
        if(channel==null){note("No Wi-Fi Direct service.");return;}
        auto=true; if(connected && owner){cancelPoll();handler.post(poll);}else if(connected && !ownerIp.isEmpty() && (sink==null || sink.closed))startHost(ownerIp);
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
    // On older Android, the ARP cache can expose the IPv4 address of an associated P2P client.
    // Only inspect the active P2P interface, never ordinary LAN or cellular peers.
    String findPeer(WifiP2pGroup group,String own){
        String iface=group.getInterface();if(iface==null || iface.isEmpty())return null;
        Set<String> macs=new HashSet<>();
        for(WifiP2pDevice d:group.getClientList())if(d.deviceAddress!=null)macs.add(d.deviceAddress.toLowerCase(Locale.US));
        Set<String> candidates=new LinkedHashSet<>();
        try(BufferedReader r=new BufferedReader(new FileReader("/proc/net/arp"))){
            String line=r.readLine();while((line=r.readLine())!=null){
                String[] a=line.trim().split("\\s+");
                if(a.length<6 || !iface.equals(a[5]) || a[0].equals(own))continue;
                if((Integer.decode(a[2])&2)==0 || a[3].equals("00:00:00:00:00:00"))continue;
                if(macs.contains(a[3].toLowerCase(Locale.US)))return a[0];
                candidates.add(a[0]);
            }
        }catch(Exception e){return null;}
        // Some devices use a different group-interface MAC. Only use an unambiguous single peer.
        return group.getClientList().size()==1 && candidates.size()==1?candidates.iterator().next():null;
    }
    void cancelPoll(){generation++;lookupPending=false;handler.removeCallbacks(poll);}
    void start(){String host=ip.getText().toString().trim();if(host.isEmpty()){note("Select FireCast on your phone first; auto detection is enabled by Advertise.");return;}auto=false;cancelPoll();stopSink();startHost(host);}
    void startHost(String host){
        if(!surfaceReady || (sink!=null && !sink.closed))return;
        stopSink();note("Connecting to DeX at "+host+"...");
        sink=new Sink(host,screen.getHolder().getSurface(),this::note,()->runOnUiThread(()->controls.setVisibility(View.GONE)),(w,h)->runOnUiThread(()->{videoWidth=w;videoHeight=h;touchWidth=w;touchHeight=h;fitVideo();}));sink.start();
    }
    boolean handleTouch(MotionEvent e){
        Sink current=sink; int action=e.getActionMasked();
        if(current==null || !current.input.isReady()){
            touching=false;
            if(action==MotionEvent.ACTION_UP)controls.setVisibility(View.VISIBLE);
            return true;
        }
        // Only forward direct touches on the fitted video surface, not black bars or controls.
        if(action==MotionEvent.ACTION_DOWN){touching=true;lastMove=0;}
        if(!touching)return true;
        int x=Math.max(0,Math.min(touchWidth-1,Math.round(e.getX()*touchWidth/Math.max(1,screen.getWidth()))));
        int y=Math.max(0,Math.min(touchHeight-1,Math.round(e.getY()*touchHeight/Math.max(1,screen.getHeight()))));
        if(action==MotionEvent.ACTION_CANCEL){x=lastX;y=lastY;}
        if(action==MotionEvent.ACTION_DOWN)current.input.touch(0,x,y);
        else if(action==MotionEvent.ACTION_MOVE){if(e.getEventTime()-lastMove>=16){current.input.touch(2,x,y);lastMove=e.getEventTime();}}
        else if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL || (action==MotionEvent.ACTION_POINTER_UP && e.getActionIndex()==0)){current.input.touch(1,x,y);touching=false;}
        lastX=x;lastY=y;return true;
    }
    @Override public void onBackPressed(){if(controls.getVisibility()!=View.VISIBLE){controls.setVisibility(View.VISIBLE);return;}super.onBackPressed();}
    void fitVideo(){
        if(root==null || screen==null || root.getWidth()==0 || root.getHeight()==0)return;
        int w=root.getWidth(), h=root.getHeight();
        int fw=Math.min(w,Math.max(1,Math.round(h*(float)videoWidth/videoHeight)));
        int fh=Math.min(h,Math.max(1,Math.round(w*(float)videoHeight/videoWidth)));
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)screen.getLayoutParams();
        if(lp.width!=fw || lp.height!=fh){lp.width=fw;lp.height=fh;lp.gravity=Gravity.CENTER;screen.setLayoutParams(lp);}
    }
    void stopSink(){touching=false;Sink old=sink;sink=null;if(old!=null)old.close();if(controls!=null)controls.setVisibility(View.VISIBLE);}
    void stop(){auto=false;cancelPoll();stopSink();}
    @Override protected void onDestroy(){stop();if(registered)unregisterReceiver(receiver);super.onDestroy();}
}
