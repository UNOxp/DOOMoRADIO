package ru.komprom.radio;
import java.io.*;
public class TestSignal {
 public static void main(String[] args)throws Exception{
    ByteArrayOutputStream tx=new ByteArrayOutputStream();
    for(int f:new int[]{8000,16000,22050,32000,44100,48000}){
        Signal s=new Signal(f,p->{
            if(p.length!=164||(p[0]&255)!=254 || (p[3]&255)>100)throw new Error();
            for(int i=4;i<164;i++) if(p[i]<2 || p[i]>62) throw new Error();
            tx.write(p);
        });
        tx.reset();
        for(int i=0;i<6*f;i++)s.sample(8300*Math.sin(i*2*Math.PI*1000/f));
        if(tx.size()!=300*164)throw new Error();
        System.out.println(f+" Hz -> "+(tx.size()/164)+" packets / 6s");
    }
    try(FileOutputStream f=new FileOutputStream(args[0])){tx.writeTo(f);}
    byte[] frame=new byte[2048];frame[0]=(byte)255;frame[1]=(byte)251;frame[2]=(byte)144;
    Signal.MP3 mp3=new Signal.MP3(new ByteArrayInputStream(frame));
    if(mp3.read(new byte[2048])!=417 || mp3.channels!=2 || mp3.rate!=44100) throw new Error("MPEG1");
    if(!mp3.parse(0xfff380c0)||mp3.bytes!=208||mp3.rate!=22050||mp3.channels!=1) throw new Error("MPEG2");
    if(mp3.parse(0xfff11001)||mp3.parse(0x00000000)) throw new Error();
    Signal silent=new Signal(44100,p->{for(int i=4;i<164;i++)if(p[i]!=32)throw new Error();});
    silent.volume=0;
    for(int i=0;i<44100;i++)silent.sample((i%2)*32000);
    System.out.println("MP3 headers + mute OK");
 }
}
