package ru.komprom.radio;

import android.content.Context;
import android.media.*;
import android.net.Uri;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.util.concurrent.*;

final class AudioSource extends Thread {
    final Radio r;
    final int mode;
    final String address;
    final BlockingQueue<byte[]> out=new ArrayBlockingQueue<>(24);
    volatile HttpURLConnection http;
    volatile boolean done;
    volatile int elapsed,duration;
    int param(int i){return r.prefs.getInt("fx_"+Radio.params[i],Radio.initial[i]);}
    void settings(Signal dsp){
        dsp.volume=r.volume;
        boolean midi=mode==Radio.MIDI;
        dsp.automatic=!midi&&param(2)==1;
        dsp.trim=param(midi?10:3)*.01;
        if(midi)dsp.filters(50,3500);else dsp.filters(param(0),param(1));
    }
    volatile String error;
    AudioSource(Radio radio,int mode,String address){
        super("Komprom source");this.r=radio;this.mode=mode;this.address=address;
    }
    void cancel(){
        interrupt();
        HttpURLConnection h=http;
        if(h!=null) new Thread(h::disconnect,"Close stream").start();
    }
    Signal convert(int hz){
        Signal[] ref=new Signal[1];
        ref[0]=new Signal(hz,p->{
            if(isInterrupted()) throw new InterruptedException();
            if(mode==Radio.MIC && out.size()>5) out.poll();
            out.put(p);
            settings(ref[0]);
        });
        settings(ref[0]);
        return ref[0];
    }
    public void run(){
        try{
            if(mode==Radio.MIC) mic();
            else if(mode==Radio.TEST) test();
            else if(mode==Radio.MIDI)midi();
            else decode();
        } catch(Exception e){
            error=mode==Radio.MIDI?"Не удалось открыть MIDI":e.getMessage();
            if(error==null || error.length()>95) error="Источник недоступен. Проверьте поток или разрешение";
        } finally{done=true;}
    }
    void midi() throws Exception {
        Midi song;
        try(InputStream in=r.getContentResolver().openInputStream(Uri.parse(address))){
            song=new Midi(in);
        }
        duration=(int)Math.ceil(song.duration);
        Signal dsp=convert(8000);
        while(!isInterrupted()){
            if(r.paused||out.size()>=4){Thread.sleep(5);continue;}
            int speed=param(4),shift=param(5),voices=param(6),shape=param(7),duty=param(8);
            boolean loop=param(9)==1;
            for(int i=0;i<160;i++){
                if(song.position>=song.duration){
                    if(loop)song.rewind();
                    else {while(dsp.used>0)dsp.sample(0);for(int pad=0;pad<960;pad++)dsp.sample(0);return;}
                }
                dsp.sample(song.sample(speed,shift,voices,shape,duty));
            }
            elapsed=(int)song.position;
        }
    }
    void test() throws Exception {
        Signal dsp=convert(8000);
        // Short logarithmic calibration sweep. No music or stored audio.
        double phase=0;
        for(int n=0;n<16000;n++){
            phase+=2*Math.PI*440*Math.pow(6.8,n/16000.0)/8000;
            dsp.volume=r.volume;
            dsp.sample(7500*Math.sin(phase)*Math.min(1,Math.min(n,16000-n)/240.0));
        }
    }
    void mic() throws Exception{
        int rate=16000;
        int mask=AudioFormat.CHANNEL_IN_MONO, fmt=AudioFormat.ENCODING_PCM_16BIT;
        AudioRecord rec=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,rate,mask,fmt,
            Math.max(4096,AudioRecord.getMinBufferSize(rate,mask,fmt)*2));
        try{
            if(rec.getState()!=AudioRecord.STATE_INITIALIZED) throw new IOException("Нет доступа к микрофону");
            short[] b=new short[320];
            Signal dsp=convert(rate);
            rec.startRecording();
            while(!isInterrupted()){
                int n=rec.read(b,0,b.length);
                if(n<=0) throw new IOException("Микрофон занят");
                dsp.volume=r.volume;
                for(int j=0;j<n;j++) dsp.sample(b[j]);
            }
        }finally{rec.release();}
    }

    void decode() throws Exception {
        MediaExtractor file=null;
        MediaCodec codec=null;
        InputStream stream=null;
        Signal.MP3 mp3=null;
        byte[] frame=new byte[2048];
        int frameSize=0;
        MediaFormat format=null;
        try {
            if(mode==Radio.FILE){
                file=new MediaExtractor();
                file.setDataSource(r,Uri.parse(address),null);
                for(int j=0;j<file.getTrackCount();j++){
                    MediaFormat t=file.getTrackFormat(j);
                    if(t.getString(MediaFormat.KEY_MIME).startsWith("audio/")){
                        format=t;file.selectTrack(j);break;
                    }
                }
                if(format==null) throw new IOException("Звуковая дорожка не найдена");
            }else{
                http=(HttpURLConnection)new URL(address).openConnection();
                http.setConnectTimeout(8000);http.setReadTimeout(7000);
                http.setRequestProperty("Icy-MetaData","0");
                http.setRequestProperty("Accept-Encoding","identity");
                http.setRequestProperty("User-Agent","Komprom/1.0 Android");
                int code=http.getResponseCode();
                if(code!=200) throw new IOException("Станция вернула HTTP "+code);
                if(http.getHeaderFieldInt("icy-metaint",0)>0) throw new IOException("Станция требует ICY. Выберите другой поток");
                stream=new BufferedInputStream(http.getInputStream(),8192);
                mp3=new Signal.MP3(stream);
                frameSize=mp3.read(frame);
                format=MediaFormat.createAudioFormat("audio/mpeg",mp3.rate,mp3.channels);
                format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,4096);
            }
            String mime=format.getString(MediaFormat.KEY_MIME);
            boolean raw="audio/raw".equals(mime);
            int hz=format.getInteger(MediaFormat.KEY_SAMPLE_RATE),ch=format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            Signal dsp=convert(hz);
            if(raw){
                if(format.containsKey(MediaFormat.KEY_PCM_ENCODING) && format.getInteger(MediaFormat.KEY_PCM_ENCODING)!=2)
                    throw new IOException("Для WAV выберите PCM 16 бит");
                ByteBuffer b=ByteBuffer.allocateDirect(262144).order(ByteOrder.LITTLE_ENDIAN);
                while(!isInterrupted()){
                    b.clear();int n=file.readSampleData(b,0);if(n<0)break;
                    b.position(0);b.limit(n);pcm(b,dsp,ch);file.advance();
                }
                return;
            }
            codec=MediaCodec.createDecoderByType(mime);
            codec.configure(format,null,null,0);codec.start();
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            boolean eos=false;
            long sample=0;
            while(!isInterrupted()){
                if(!eos){
                    int k=codec.dequeueInputBuffer(3000);
                    if(k>=0){
                        ByteBuffer b=codec.getInputBuffer(k);b.clear();
                        long pts;int len;
                        if(file!=null){
                            pts=file.getSampleTime();len=file.readSampleData(b,0);
                            if(len<0){len=0;pts=0;eos=true;}else file.advance();
                        }else{
                            len=frameSize==0?mp3.read(frame):frameSize;frameSize=0;
                            b.put(frame,0,len);pts=sample*1000000L/mp3.rate;sample+=mp3.samples;
                        }
                        codec.queueInputBuffer(k,0,len,pts,eos?MediaCodec.BUFFER_FLAG_END_OF_STREAM:0);
                    }
                }
                int k=codec.dequeueOutputBuffer(info,3000);
                if(k==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    MediaFormat f=codec.getOutputFormat();
                    ch=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    int rate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    if(dsp.rate!=rate) dsp=convert(rate);
                    if(f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING)!=2)
                        throw new IOException("Декодер не поддерживает PCM 16 бит");
                }else if(k>=0){
                    if(info.size>0){
                        ByteBuffer b=codec.getOutputBuffer(k).order(ByteOrder.LITTLE_ENDIAN);
                        b.position(info.offset);b.limit(info.offset+info.size);
                        pcm(b,dsp,ch);
                    }
                    codec.releaseOutputBuffer(k,false);
                    if((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)break;
                }
            }
        } finally {
            if(codec!=null) codec.release();
            if(file!=null) file.release();
            if(stream!=null) try{stream.close();}catch(Exception ignored){}
            if(http!=null) http.disconnect();
        }
    }
    void pcm(ByteBuffer b,Signal dsp,int ch) throws Exception{
        if(ch<1 || ch>8) throw new IOException("Неподдерживаемое число каналов");
        dsp.volume=r.volume;
        while(b.remaining()>=ch*2){
            int total=0;
            for(int i=0;i<ch;i++) total+=b.getShort();
            dsp.sample((double)total/ch);
        }
    }
}
