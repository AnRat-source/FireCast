package link.anrat.firecast;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Optional generic Miracast input backchannel, scoped to the current RTSP peer. */
final class Uibc {
    interface Status { void show(String message); }
    private final String host;
    private final Status status;
    private final ArrayBlockingQueue<byte[]> events = new ArrayBlockingQueue<>(64);
    private volatile boolean enabled, closed, ready;
    private volatile int port;
    private volatile Socket socket;
    private Thread worker;
    Uibc(String host, Status status){this.host=host;this.status=status;}
    boolean hasEndpoint(){return port>0;}
    boolean isEnabled(){return enabled;}
    boolean isReady(){return ready;}
    synchronized void configure(String caps){
        int selected=0; boolean generic=false, touch=false;
        for(String entry:caps.split(";")){
            String[] kv=entry.trim().split("=",2);if(kv.length!=2)continue;
            String key=kv[0].trim(), value=kv[1].trim();
            if(key.equalsIgnoreCase("input_category_list")) generic=contains(value,"GENERIC");
            else if(key.equalsIgnoreCase("generic_cap_list")) touch=contains(value,"SingleTouch")||contains(value,"Mouse");
            else if(key.equalsIgnoreCase("port"))try{selected=Integer.parseInt(value);}catch(NumberFormatException ignored){}
        }
        int next=generic&&touch&&selected>0&&selected<=65535?selected:0;
        if(next!=port){disable();port=next;}
        if(port==0)status.show("DeX did not offer compatible touch input");
    }
    private static boolean contains(String list,String value){for(String item:list.split(","))if(item.trim().equalsIgnoreCase(value))return true;return false;}
    synchronized void enable(){
        if(closed||port==0||enabled)return;
        enabled=true; final int endpoint=port;
        worker=new Thread(()->run(endpoint),"FireCast-UIBC");worker.start();
    }
    private void run(int endpoint){
        Thread self=Thread.currentThread();
        try{
            for(int tries=0;tries<5;tries++){
                Socket s; synchronized(this){if(!enabled||closed||worker!=self)return;socket=s=new Socket();}
                try{
                    s.connect(new InetSocketAddress(host,endpoint),1200);s.setTcpNoDelay(true);
                    synchronized(this){if(worker!=self||!enabled||closed)return;ready=true;}
                    status.show("Touch input connected. Press Back for FireCast controls.");
                    OutputStream out=s.getOutputStream();
                    while(enabled&&!closed&&worker==self){byte[] packet=events.take();out.write(packet);out.flush();}
                    return;
                }catch(IOException failure){synchronized(this){if(worker!=self)return;ready=false;events.clear();}if(tries==4)status.show("Touch connection failed; video remains available");else Thread.sleep(350);}
                finally{try{s.close();}catch(IOException ignored){}}
            }
        }catch(InterruptedException ignored){Thread.currentThread().interrupt();}
        finally{synchronized(this){if(worker==self){ready=false;enabled=false;worker=null;socket=null;events.clear();}}}
    }
    synchronized void disable(){enabled=false;ready=false;events.clear();Thread old=worker;worker=null;Socket s=socket;socket=null;if(s!=null)try{s.close();}catch(IOException ignored){}if(old!=null)old.interrupt();}
    synchronized void close(){closed=true;disable();}
    static byte[] packet(int type,int x,int y){
        // 4-byte common header + 3-byte generic header + 6-byte single-pointer data + one pad byte.
        return new byte[]{0,0,0,14,(byte)type,0,6,1,0,(byte)(x>>>8),(byte)x,(byte)(y>>>8),(byte)y,0};
    }
    synchronized void touch(int type,int x,int y){
        if(!ready)return;
        byte[] data=packet(type,x,y);
        // Keep down/up events ordered; remove a stale move if the connection is temporarily slow.
        if(type==2 && events.remainingCapacity()<8)return;
        if(!events.offer(data)){
            for(byte[] old:events)if(old[4]==2){events.remove(old);break;}
            if(!events.offer(data)){disable();status.show("Touch queue overloaded; reconnect to reset input");}
        }
    }
}
