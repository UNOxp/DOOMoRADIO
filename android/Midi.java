package ru.komprom.radio;

import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;

// Standard MIDI files, synchronous tracks with ticks per quarter note.
final class Midi {
    static final class Event {
        long tick;
        int type,key,value;
        double time;
        Event(long t,int type,int key,int value){
            tick=t;this.type=type;this.key=key;this.value=value;
        }
    }
    final ArrayList<Event> events=new ArrayList<>();
    double duration,position;
    int cursor;
    final int[] held=new int[2048];
    final long[] order=new long[2048];
    long counter;
    final int[] keys=new int[8];
    final double[] phase=new double[8],freq=new double[8],amp=new double[8];
    int voices,shift=99;
    static void check(boolean ok)throws IOException{if(!ok)throw new IOException("MIDI");}
    static int var(ByteBuffer b)throws IOException{
        int n=0;
        for(int i=0;i<4;i++){
            int c=b.get()&255;n=n*128+(c&127);
            if(c<128)return n;
        }
        throw new IOException("MIDI");
    }
    Midi(InputStream in)throws IOException{
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        byte[] part=new byte[8192];
        int n;
        while((n=in.read(part))!=-1){check(buf.size()+n<=2097152);buf.write(part,0,n);}
        ByteBuffer b=ByteBuffer.wrap(buf.toByteArray());
        check(b.getInt()==0x4d546864 && b.getInt()==6);
        int fmt=b.getShort(),tracks=b.getShort(),ppq=b.getShort();
        check((fmt==0&&tracks==1||fmt==1&&tracks>0&&tracks<=128)&&ppq>0);
        long end=0;
        boolean notes=false;
        for(int tr=0;tr<tracks;tr++){
            check(b.getInt()==0x4d54726b);
            int size=b.getInt();check(size>=0&&size<=b.remaining());
            ByteBuffer t=b.slice();t.limit(size);b.position(b.position()+size);
            int running=0;
            long tick=0;
            while(t.hasRemaining()){
                tick+=var(t);end=Math.max(end,tick);
                int s=t.get()&255;
                if(s<128){check(running!=0);s=running;t.position(t.position()-1);}
                running=s<240?s:0;
                if(s==255||s==240||s==247){
                    int tag=s==255?t.get()&255:-1,len=var(t);
                    check(len<=t.remaining());
                    if(tag==81){
                        check(len==3);
                        int tempo=((t.get()&255)<<16)|(t.getShort()&65535);
                        check(tempo>0);events.add(new Event(tick,0,0,tempo));
                    }else t.position(t.position()+len);
                    if(tag==47)break;
                }else{
                    check(s<240);
                    int op=s>>4,k=t.get()&255,v=op==12||op==13?0:t.get()&255;
                    check(k<128&&v<128);
                    if(op==8||op==9){
                        events.add(new Event(tick,1,(s&15)*128+k,op==8?0:v));
                        notes|=op==9&&v>0;
                    }else if(op==11&&(k==120||k==123))events.add(new Event(tick,2,(s&15)*128,0));
                }
                check(events.size()<=100000);
            }
        }
        check(notes);
        events.sort((a,c)->Long.compare(a.tick,c.tick));
        double seconds=0,dt=.5/ppq;
        long tick=0;
        for(Event e:events){
            seconds+=(e.tick-tick)*dt;tick=e.tick;e.time=seconds;
            if(e.type==0)dt=e.value/1000000.0/ppq;
        }
        duration=seconds+(end-tick)*dt;
        check(duration>0&&duration<=7200);
    }
    void rewind(){
        position=0;cursor=0;counter=0;voices=0;shift=99;
        Arrays.fill(held,0);Arrays.fill(phase,0);
    }
    void update(int transpose,int limit){
        boolean changed=transpose!=shift||limit!=previous;
        while(cursor<events.size()&&events.get(cursor).time<=position){
            Event e=events.get(cursor++);
            if(e.type==1){held[e.key]=e.value;order[e.key]=++counter;changed=true;}
            if(e.type==2){Arrays.fill(held,e.key,e.key+128,0);changed=true;}
        }
        if(!changed)return;
        shift=transpose;previous=limit;
        // Keep the latest notes. Restore held notes when a newer one ends.
        voices=0;
        for(int k=0;k<held.length;k++){
            if(held[k]==0)continue;
            int i=voices;
            while(i>0&&order[keys[i-1]]<order[k]){
                if(i<limit)keys[i]=keys[i-1];
                i--;
            }
            if(i<limit){keys[i]=k;voices=Math.min(limit,voices+1);}
        }
        for(int i=0;i<voices;i++){
            int k=keys[i];
            double hz=440*Math.pow(2,((k%128)+shift-69)/12.0);
            while(hz>3300)hz*=.5;
            freq[i]=hz/8000;amp[i]=held[k]*90.0/Math.sqrt(voices);
        }
    }
    int previous;
    double sample(int speed,int transpose,int limit,int shape,int duty){
        update(transpose,limit);
        double sum=0;
        for(int i=0;i<voices;i++){
            double p=phase[i]+freq[i];if(p>=1)p--;
            phase[i]=p;
            double wave=shape==0?Math.sin(2*Math.PI*p):shape==1?1-4*Math.abs(p-.5):(p<duty*.01?1:-1);
            sum+=amp[i]*wave;
        }
        position+=speed/800000.0;
        return sum;
    }
}
