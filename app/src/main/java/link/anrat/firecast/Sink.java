package link.anrat.firecast;

import android.view.Surface;
import android.media.*;
import java.net.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Experimental WFD RTSP client and RTP/MP2T H.264 receiver. */
final class Sink extends Thread {
    interface Log {void set(String s);}
    interface VideoSize {void set(int w,int h);}
    final VideoSize size;
    final String host;final Surface surface;final Log log;final Runnable playing;
    volatile boolean closed;volatile Socket tcp;volatile DatagramSocket udp,rtcp;volatile Thread video;
    final Uibc input; int uibcSeq=-1; boolean sourceOff=false;
    int seq=1;String session="",url;int setupSeq=-1,playSeq=-1;OutputStream out;InputStream in;
    Sink(String h,Surface s,Log l,Runnable p,VideoSize v){host=h;surface=s;log=l;playing=p;size=v;input=new Uibc(h,l::set);url="rtsp://"+h+"/wfd1.0/streamid=0";}
    public void close(){closed=true;input.close();try{if(tcp!=null)tcp.close();}catch(Exception e){}if(udp!=null)udp.close();if(rtcp!=null)rtcp.close();}
    @Override public void run(){try{
        udp=new DatagramSocket(19000);rtcp=new DatagramSocket(19001);udp.setReceiveBufferSize(512*1024);udp.setSoTimeout(1000);
        long deadline=System.nanoTime()+15000000000L;
        while(!closed){
            tcp=new Socket();
            try{tcp.connect(new InetSocketAddress(host,7236),1200);break;}
            catch(IOException e){try{tcp.close();}catch(IOException ignored){}if(closed)return;if(System.nanoTime()>=deadline)throw e;Thread.sleep(300);}
        }
        if(closed)return;tcp.setSoTimeout(30000);out=tcp.getOutputStream();in=new BufferedInputStream(tcp.getInputStream());
        log.set("RTSP connected; negotiating video...");video=new Thread(()->receive());video.start();
        while(!closed){String first=line();if(first==null)break;if(first.isEmpty())continue;
            Map<String,String> headers=new HashMap<>();String x;while((x=line())!=null&&!x.isEmpty()){int i=x.indexOf(':');if(i>0)headers.put(x.substring(0,i).toLowerCase(Locale.US),x.substring(i+1).trim());}
            int length=Integer.parseInt(get(headers,"content-length","0"));if(length<0||length>65536)throw new IOException("Invalid RTSP body length");byte[] b=new byte[length];for(int i=0;i<length;){int n=in.read(b,i,length-i);if(n<0)throw new EOFException();i+=n;}
            String body=new String(b,StandardCharsets.US_ASCII);String cseq=get(headers,"cseq","0");
            if(first.startsWith("RTSP/")){int n=Integer.parseInt(cseq);if(n==uibcSeq){if(first.startsWith("RTSP/1.0 200")){if(!sourceOff)input.enable();}else log.set("DeX declined touch input; video still works");continue;}if(!first.startsWith("RTSP/1.0 200"))throw new IOException(first);
                if(n==setupSeq){session=get(headers,"session","").split(";")[0];if(session.isEmpty())throw new IOException("Missing RTSP session");playSeq=request("PLAY",url,"Session: "+session+"\r\n");}
                else if(n==playSeq){log.set("Streaming; waiting for audio packets");playing.run();if(input.hasEndpoint() && !input.isEnabled() && !sourceOff)uibcSeq=requestBody("SET_PARAMETER",url,"Session: "+session+"\r\n","wfd_uibc_setting: enable\r\n");}continue;}
            String method=first.split(" ")[0];
            if(method.equals("OPTIONS")){reply(cseq,"Public: org.wfa.wfd1.0, GET_PARAMETER, SET_PARAMETER\r\n","");request("OPTIONS","*","Require: org.wfa.wfd1.0\r\n");}
            else if(method.equals("GET_PARAMETER")){StringBuilder caps=new StringBuilder();for(String key:body.split("\r?\n")){String k=key.trim();switch(k){
                case "wfd_video_formats":caps.append(k+": 28 00 01 01 00000021 00000000 00000000 00 0000 0000 00 none none\r\n");break;
                case "wfd_audio_codecs":caps.append(k+": LPCM 00000002 00\r\n");break;
                case "wfd_client_rtp_ports":caps.append(k+": RTP/AVP/UDP;unicast 19000 0 mode=play\r\n");break;
                case "wfd_uibc_capability":caps.append(k+": input_category_list=GENERIC;generic_cap_list=Mouse, SingleTouch;hidc_cap_list=none;port=none\r\n");break;
                case "wfd_content_protection":case "wfd_display_edid":case "wfd_coupled_sink":case "wfd_3d_video_formats":case "wfd_connector_type":if(!k.isEmpty())caps.append(k+": none\r\n");break;
                default:break;
            }}reply(cseq,"",caps.toString());}
            else if(method.equals("SET_PARAMETER")){reply(cseq,"","");for(String p:body.split("\r?\n")){if(p.startsWith("wfd_uibc_capability:"))input.configure(p.substring(p.indexOf(':')+1).trim());
                if(p.startsWith("wfd_uibc_setting:")){String setting=p.substring(p.indexOf(':')+1).trim();if("enable".equalsIgnoreCase(setting)){sourceOff=false;input.enable();}else if("disable".equalsIgnoreCase(setting)){sourceOff=true;input.disable();}}
                if(p.startsWith("wfd_presentation_URL:")){String u=p.substring(p.indexOf(':')+1).trim().split(" ")[0];if(u.startsWith("rtsp://"))url=u;}
                if(p.contains("wfd_trigger_method: SETUP"))setupSeq=request("SETUP",url,"Transport: RTP/AVP/UDP;unicast;client_port=19000-19001\r\n");
                if(p.contains("wfd_trigger_method: TEARDOWN")){request("TEARDOWN",url,"Session: "+session+"\r\n");close();}
                if(p.contains("wfd_trigger_method: PAUSE"))request("PAUSE",url,"Session: "+session+"\r\n");
                if(p.contains("wfd_trigger_method: PLAY"))request("PLAY",url,"Session: "+session+"\r\n");
            }}else reply(cseq,"","");
        }
    }catch(Exception e){if(!closed)log.set("Connection ended: "+e.getMessage());}finally{close();}}
    static String get(Map<String,String> m,String k,String fallback){String v=m.get(k);return v==null?fallback:v;}
    String line()throws IOException{ByteArrayOutputStream b=new ByteArrayOutputStream();int v;while((v=in.read())!=-1){if(v==10)break;if(v!=13)b.write(v);if(b.size()>8192)throw new IOException("RTSP header too long");}return v==-1&&b.size()==0?null:b.toString("US-ASCII");}
    void send(String text)throws IOException{out.write(text.getBytes(StandardCharsets.US_ASCII));out.flush();}
    void reply(String c,String h,String b)throws IOException{send("RTSP/1.0 200 OK\r\nCSeq: "+c+"\r\n"+h+(b.isEmpty()?"":"Content-Type: text/parameters\r\nContent-Length: "+b.length()+"\r\n")+"\r\n"+b);}
    int request(String m,String u,String h)throws IOException{int n=seq++;send(m+" "+u+" RTSP/1.0\r\nCSeq: "+n+"\r\n"+h+"\r\n");return n;}
    int requestBody(String m,String u,String h,String b)throws IOException{int n=seq++;send(m+" "+u+" RTSP/1.0\r\nCSeq: "+n+"\r\n"+h+"Content-Type: text/parameters\r\nContent-Length: "+b.length()+"\r\n\r\n"+b);return n;}
    void receive(){TsDecoder d=null;try{d=new TsDecoder(surface,size,log);byte[] buf=new byte[65536];DatagramPacket p=new DatagramPacket(buf,buf.length);
        while(!closed){try{p.setLength(buf.length);udp.receive(p);}catch(SocketTimeoutException e){continue;}
            int n=p.getLength();if(n<12||(buf[0]&0xc0)!=0x80)continue;int off=12+(buf[0]&15)*4;if((buf[0]&16)!=0){if(off+4>n)continue;off+=4+4*((buf[off+2]&255)*256+(buf[off+3]&255));}if(off>n)continue;int end=n;if((buf[0]&32)!=0)end-=buf[n-1]&255;
            for(int i=off;i+188<=end;i+=188)d.packet(buf,i);
        }
    }catch(Exception e){if(!closed)log.set("Video error: "+e.getMessage());}finally{if(d!=null)d.release();}}
    // Separate bounded audio worker: slow speakers must not block the video/RTP thread.
    static final class PcmPlayer extends Thread {
        final java.util.concurrent.ArrayBlockingQueue<short[]> queue=new java.util.concurrent.ArrayBlockingQueue<>(12);
        volatile boolean running=true;
        void offer(short[] pcm){if(running && !queue.offer(pcm)){queue.poll();queue.offer(pcm);}}
        void shutdown(){running=false;interrupt();queue.clear();}
        @Override public void run(){AudioTrack track=null;try{
            while(running){short[] pcm=queue.take();
                if(track==null){int min=AudioTrack.getMinBufferSize(48000,AudioFormat.CHANNEL_OUT_STEREO,AudioFormat.ENCODING_PCM_16BIT);
                    if(min<=0)break;
                    track=new AudioTrack(AudioManager.STREAM_MUSIC,48000,AudioFormat.CHANNEL_OUT_STEREO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min,15360),AudioTrack.MODE_STREAM);
                    if(track.getState()!=AudioTrack.STATE_INITIALIZED)break;track.play();}
                int off=0;while(running&&off<pcm.length){int n=track.write(pcm,off,pcm.length-off);if(n<=0)break;off+=n;}
            }
        }catch(Exception e){android.util.Log.w("FireCast","Audio output failed",e);}finally{running=false;if(track!=null){try{track.stop();}catch(Exception ignored){}try{track.release();}catch(Exception ignored){}}}}
    }
    static final class TsDecoder {
        MediaCodec codec;int pmt=-1,vid=-1,aud=-1; final VideoSize size; final Log log; final PcmPlayer audio=new PcmPlayer(); final ByteArrayOutputStream audioPes=new ByteArrayOutputStream(); boolean audioStarted=false; int audioCC=-1;ByteArrayOutputStream pes=new ByteArrayOutputStream();long start=System.nanoTime();boolean started;
        TsDecoder(Surface s,VideoSize v,Log l)throws IOException{size=v;log=l;codec=MediaCodec.createDecoderByType("video/avc");MediaFormat f=MediaFormat.createVideoFormat("video/avc",1280,720);codec.configure(f,s,null,0);codec.setVideoScalingMode(MediaCodec.VIDEO_SCALING_MODE_SCALE_TO_FIT);codec.start();audio.start();}
        int u(byte[] b,int p){return b[p]&255;}
        void packet(byte[] b,int o){if(u(b,o)!=0x47||(u(b,o+1)&128)!=0)return;int end=o+188,pid=((u(b,o+1)&31)<<8)|u(b,o+2),flags=(u(b,o+3)>>4)&3,p=o+4;boolean first=(u(b,o+1)&64)!=0;if(flags==0||flags==2)return;if(flags==3){p+=1+u(b,p);if(p>=end)return;}
            if((pid==0||pid==pmt)&&first){p+=1+u(b,p);if(p+12>end)return;int len=((u(b,p+1)&15)<<8)|u(b,p+2);int limit=Math.min(end,p+3+len-4);
                if(pid==0&&u(b,p)==0){for(int j=p+8;j+4<=limit;j+=4)if(u(b,j)!=0||u(b,j+1)!=0){pmt=((u(b,j+2)&31)<<8)|u(b,j+3);break;}}
                else if(pid==pmt&&u(b,p)==2){int j=p+12+(((u(b,p+10)&15)<<8)|u(b,p+11));while(j+5<=limit){int type=u(b,j), stream=((u(b,j+1)&31)<<8)|u(b,j+2);if(type==0x1b)vid=stream;else if(type==0x83 && aud!=stream){aud=stream;audioStarted=false;audioCC=-1;audioPes.reset();log.set("Stereo LPCM audio detected");}j+=5+(((u(b,j+3)&15)<<8)|u(b,j+4));}}return;}
            if(pid==aud){
                int cc=u(b,o+3)&15;
                if(audioCC==cc)return;
                if(audioCC>=0 && cc!=((audioCC+1)&15)){audioPes.reset();audioStarted=false;}
                audioCC=cc;
                if(first){flushAudio();audioStarted=true;}
                if(!audioStarted)return;
                if(audioPes.size()+end-p>65542){audioPes.reset();audioStarted=false;return;}
                audioPes.write(b,p,end-p);
                byte[] header=audioPes.toByteArray();
                if(header.length>=6){int declared=(u(header,4)<<8)|u(header,5);if(declared>0 && header.length>=declared+6){flushAudio();audioStarted=false;}}
                return;
            }
            if(pid!=vid)return;if(first){flush();started=true;}if(!started)return;if(pes.size()+end-p>2*1024*1024){pes.reset();started=false;return;}pes.write(b,p,end-p);
        }
        void flush(){if(pes.size()==0)return;byte[] a=pes.toByteArray();pes.reset();if(a.length<9||a[0]!=0||a[1]!=0||a[2]!=1)return;int off=9+u(a,8);if(off>=a.length)return;int len=a.length-off;int declared=(u(a,4)<<8)|u(a,5);if(declared!=0)len=Math.min(len,6+declared-off);if(len<=0)return;
            drain();int x;
            x=codec.dequeueInputBuffer(10000);if(x<0)return;ByteBuffer input=codec.getInputBuffer(x);if(input==null||input.capacity()<len){codec.queueInputBuffer(x,0,0,0,0);return;}input.clear();input.put(a,off,len);codec.queueInputBuffer(x,0,len,(System.nanoTime()-start)/1000,0);
            drain();
        }
        void drain(){
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            while(true){int x=codec.dequeueOutputBuffer(info,0);
                if(x==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){MediaFormat f=codec.getOutputFormat();int w=f.getInteger(MediaFormat.KEY_WIDTH),h=f.getInteger(MediaFormat.KEY_HEIGHT);
                    if(f.containsKey("crop-left")&&f.containsKey("crop-right"))w=f.getInteger("crop-right")-f.getInteger("crop-left")+1;
                    if(f.containsKey("crop-top")&&f.containsKey("crop-bottom"))h=f.getInteger("crop-bottom")-f.getInteger("crop-top")+1;
                    if(w>0&&h>0)size.set(w,h);
                }else if(x==MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED)continue;
                else if(x>=0)codec.releaseOutputBuffer(x,true);else break;
            }
        }
        void flushAudio(){
            byte[] a=audioPes.toByteArray();audioPes.reset();
            if(a.length<13 || a[0]!=0 || a[1]!=0 || a[2]!=1 || u(a,3)!=0xbd)return;
            int off=9+u(a,8)+4; // PES optional header plus WFD LPCM private header
            int declared=(u(a,4)<<8)|u(a,5), end=declared>0?6+declared:a.length;
            if(end>a.length||off>=end)return;
            int count=((end-off)/4)*2; if(count<=0)return;
            short[] pcm=new short[count];
            for(int i=0;i<count;i++)pcm[i]=(short)((u(a,off+i*2)<<8)|u(a,off+i*2+1));
            audio.offer(pcm);
        }
        void release(){audio.shutdown();try{codec.stop();}catch(Exception e){}try{codec.release();}catch(Exception e){}}
    }
}
