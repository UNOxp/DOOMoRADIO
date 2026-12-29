package ru.komprom.radio;
import java.util.Arrays;
public class TestCatalog {
    public static void main(String[] args){
        if(Catalog.ids("ru",false)[0]!=3||Catalog.ids("kk",false)[0]!=0||Catalog.ids("en",false)[0]!=9)throw new Error();
        for(String lang:new String[]{"ru","kk","en"}){
            for(boolean custom:new boolean[]{false,true}){
                int[] ids=Catalog.ids(lang,custom);
                if((Catalog.index(ids,Catalog.CUSTOM)>=0)!=custom)throw new Error();
                for(int i=0;i<ids.length;i++){
                    int n=Catalog.step(ids,ids[i],1);
                    if(n!=ids[(i+1)%ids.length]||Catalog.step(ids,n,-1)!=ids[i])throw new Error();
                }
                System.out.println(lang+" "+Arrays.toString(ids)+" OK");
            }
        }
    }
}
