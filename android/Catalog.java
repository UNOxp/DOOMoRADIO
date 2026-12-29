package ru.komprom.radio;

import java.util.Arrays;

// Stable IDs. A language selection changes station order, never the audio itself.
final class Catalog {
    static final int CUSTOM=12;
    static final int[] RU={3,4,2,5,6,7,8}, KK={0,1,2}, EN={9,10,11};
    static boolean valid(String code){return "ru".equals(code)||"kk".equals(code)||"en".equals(code);}
    static int[] ids(String code,boolean custom){
        int[] list="kk".equals(code)?KK:"en".equals(code)?EN:RU;
        if(!custom)return list;
        int[] plus=Arrays.copyOf(list,list.length+1);plus[list.length]=CUSTOM;
        return plus;
    }
    static int index(int[] ids,int id){
        for(int i=0;i<ids.length;i++)if(ids[i]==id)return i;
        return -1;
    }
    static int step(int[] ids,int id,int d){
        int i=index(ids,id);
        return ids[i<0?0:(i+d+ids.length)%ids.length];
    }
}
