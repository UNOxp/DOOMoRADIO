package ru.komprom.radio;

import java.io.*;

public final class TestMidi {
    static void require(boolean ok){if(!ok)throw new AssertionError();}
    static Midi parse(byte[]... tracks)throws Exception{
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        DataOutputStream b=new DataOutputStream(data);
        b.writeInt(0x4d546864);b.writeInt(6);b.writeShort(tracks.length-1);
        b.writeShort(tracks.length);b.writeShort(96);
        for(byte[] t:tracks){b.writeInt(0x4d54726b);b.writeInt(t.length);b.write(t);}
        return new Midi(new ByteArrayInputStream(data.toByteArray()));
    }
    public static void main(String[] args)throws Exception{
        // Single test tone, note-off via running status, independent tempo track.
        byte[] tone={0,(byte)144,69,100,(byte)129,64,69,0,0,-1,47,0};
        byte[] tempo={96,-1,81,3,3,(byte)208,(byte)144,96,-1,47,0};
        require(parse(tone).duration==1);
        Midi m=parse(tempo,tone);
        require(m.duration==.75);
        for(int shape=0;shape<3;shape++){
            m.rewind();
            for(int i=0;i<3000;i++)m.sample(200,12,8,shape,50);
            require(Math.abs(m.position-.75)<.00001&&m.voices==1&&m.freq[0]==.11);
        }
        try{parse(new byte[]{0,1});throw new AssertionError();}catch(IOException expected){}
        int prev=0;
        for(int v:new int[]{0,65,100,1000}){
            int[] peak={0},packets={0};
            Signal s=new Signal(8000,p->{
                packets[0]++;
                for(int i=4;i<164;i++){
                    require(p[i]>=2&&p[i]<=62);
                    peak[0]=Math.max(peak[0],Math.abs(p[i]-32));
                }
            });
            s.filters(50,3500);s.volume=v;s.automatic=false;
            m.rewind();
            for(int i=0;i<4800;i++)s.sample(m.sample(100,0,4,1,50));
            require(packets[0]==30&&(v==0?peak[0]==0:peak[0]>prev));
            prev=peak[0];
            System.out.println(v+"% peak "+prev);
        }
        System.out.println("MIDI, tempo map, rewind, transpose, waveforms and master gain OK");
    }
}
