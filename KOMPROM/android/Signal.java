package ru.komprom.radio;

import java.io.*;
import java.util.Arrays;

// No Android dependencies. Streaming resampler, limiter and packet format.
final class Signal {
    interface Sink { void put(byte[] pcm) throws Exception; }
    final Sink sink;
    final int rate;
    int phase,used,seq;
    int volume=65,source;
    double x0,hp,x1,x2,y1,y2,v1,v2,w1,w2,last,env=3000,err;
    double b0,b1,b2,a1,a2,rc;
    final double[] samples=new double[160];
    Signal(int hz,Sink sink) {
        if(hz<8000 || hz>192000) throw new IllegalArgumentException("Частота за пределами диапазона");
        rate=hz; this.sink=sink;
        filters(230,3050);
    }
    int low,high;
    boolean automatic=true;
    double trim=1;
    void filters(int lo,int hi){
        if(low==lo&&high==hi)return;
        low=lo;high=hi;
        int hz=rate;
        rc=Math.exp(-2*Math.PI*lo/hz);
        double f=2*Math.PI*hi/hz, c=Math.cos(f), alpha=Math.sin(f)/Math.sqrt(2);
        b0=(1-c)*.5/(1+alpha); b1=2*b0; b2=b0; a1=-2*c/(1+alpha); a2=(1-alpha)/(1+alpha);
    }
    void sample(double x) throws Exception {
        hp=rc*(hp+x-x0); x0=x;
        double y=b0*hp+b1*x1+b2*x2-a1*y1-a2*y2;
        x2=x1;x1=hp;y2=y1;y1=y;
        double w=b0*y+b1*v1+b2*v2-a1*w1-a2*w2;
        v2=v1;v1=y;w2=w1;w1=w;
        phase+=8000;
        if(phase>=rate){
            phase-=rate;
            samples[used++]=w+(last-w)*phase/8000.0;
            if(used==160){ emit(); used=0; }
        }
        last=w;
    }
    void emit() throws Exception {
        double rms=0;
        for(double x:samples) rms+=x*x;
        rms=Math.sqrt(rms/160);
        env=Math.max(rms,env*.946);
        double gain=volume*.01*trim*(automatic?Math.min(.0045,15.0/Math.max(1,env)):.0015);
        byte[] packet=new byte[164];
        packet[0]=(byte)254;packet[1]=(byte)seq;seq=(seq+1)%253;
        packet[2]=(byte)source;packet[3]=(byte)Math.min(100,Math.round(rms*gain*5.6));
        for(int i=0;i<160;i++){
            double a=samples[i]*gain;
            double s=32+a/(1+Math.abs(a)/42)+err*.74;
            int q=volume==0||trim==0?32:Math.max(2,Math.min(62,(int)Math.round(s)));
            err=Math.max(-.5,Math.min(.5,s-q));
            packet[i+4]=(byte)q;
        }
        sink.put(packet);
    }

    static final class MP3 {
        final InputStream in;
        int rate,channels,bytes,samples;
        static final int[] R={44100,48000,32000};
        static final int[] K={0,32,40,48,56,64,80,96,112,128,160,192,224,256,320};
        static final int[] L={0,8,16,24,32,40,48,56,64,80,96,112,128,144,160};
        MP3(InputStream s){in=s;}
        boolean parse(int h){
            int ver=(h>>>19)&3, idx=(h>>>12)&15, sr=(h>>>10)&3;
            if((h&0xffe60000)!=0xffe20000 || ver==1 || idx==0 || idx==15 || sr==3) return false;
            rate=R[sr]/(ver==3?1:ver==2?2:4);
            channels=((h>>>6)&3)==3?1:2;
            samples=ver==3?1152:576;
            bytes=(ver==3?144000*K[idx]:72000*L[idx])/rate+((h>>>9)&1);
            return bytes>4 && bytes<=2048;
        }
        int read(byte[] buf) throws IOException {
            int h=0;
            for(int i=0;i<65536;i++){
                int b=in.read();
                if(b<0) throw new EOFException("Станция завершила эфир");
                h=(h<<8)|b;
                if(!parse(h)) continue;
                for(int k=0;k<4;k++) buf[k]=(byte)(h>>>(24-8*k));
                int p=4;
                while(p<bytes){
                    int n=in.read(buf,p,bytes-p);
                    if(n<0) throw new EOFException("Поток прерван");
                    p+=n;
                }
                return bytes;
            }
            throw new IOException("Нужен прямой MP3-поток");
        }
    }
}
