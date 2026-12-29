package ru.komprom.radio;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.util.*;

public final class Main extends Activity {
    final Handler h=new Handler(Looper.getMainLooper());
    BluetoothLeScanner scanner;
    ScanCallback scan;
    boolean visible,loaded;
    String local="",last="";
    SharedPreferences prefs;
    WebView web;
    static final String BASE="https://appassets.androidplatform.net/ui/";
    static final String START=BASE+"index.html";

    public void onCreate(Bundle b){
        super.onCreate(b);
        prefs=getSharedPreferences("radio",0);
        getWindow().setStatusBarColor(Color.WHITE);
        getWindow().setNavigationBarColor(0xfff6f9ff);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        android.widget.FrameLayout host=new android.widget.FrameLayout(this);
        host.setBackgroundColor(Color.WHITE);
        if(Build.VERSION.SDK_INT>=35)host.setOnApplyWindowInsetsListener((v,insets)->{
            Insets pad=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(pad.left,pad.top,pad.right,pad.bottom);return WindowInsets.CONSUMED;
        });
        web=new WebView(this);
        host.addView(web);setContentView(host);
        WebSettings config=web.getSettings();
        config.setAllowFileAccess(false);
        config.setAllowContentAccess(false);
        config.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        config.setJavaScriptEnabled(true);
        config.setCacheMode(WebSettings.LOAD_NO_CACHE);
        web.setWebViewClient(new WebViewClient(){
            public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}
            public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){
                String url=r.getUrl().toString();
                if(url.startsWith(BASE) && "GET".equals(r.getMethod())){
                    String n=url.substring(BASE.length()),type=null;
                    switch(n){
                        case "index.html":type="text/html";break;
                        case "style.css":type="text/css";break;
                        case "i18n.js":case "app.js":type="application/javascript";break;
                        case "receiver.png":type="image/png";break;
                        case "latin.woff2":case "cyrillic.woff2":type="font/woff2";break;
                    }
                    if(type!=null) try{return new WebResourceResponse(type,
                        type.startsWith("text")||n.equals("app.js")?"UTF-8":null,getAssets().open(n));}
                    catch(Exception ignored){}
                }
                return new WebResourceResponse("text/plain","UTF-8",404,"Unavailable",null,new ByteArrayInputStream(new byte[0]));
            }
            public void onPageFinished(WebView v,String url){
                loaded=START.equals(url);last="";refresh();
            }
        });
        web.addJavascriptInterface(new Controls(),"Device");
        web.loadUrl(START);
    }

    public final class Controls{
        @JavascriptInterface public void action(String a,String text){
            if(a==null || text==null || text.length()>2048)return;
            h.post(()->{
                if(!visible||!loaded||web==null||!START.equals(web.getUrl()))return;
                Radio r=Radio.current;
                switch(a){
                    case "link":connect();break;
                    case "prev":case "next":step(a.equals("next")?1:-1);break;
                    case "volume":
                        if(!text.matches("[0-9]{1,4}"))return;
                        int vol=Math.min(1000,Integer.parseInt(text));
                        if(r!=null)r.setVolume(vol);else prefs.edit().putInt("volume",vol).apply();
                        break;
                    case "ui":
                        if(!Catalog.valid(text))return;
                        prefs.edit().putString("ui",text).apply();
                        if(r!=null&&r.ready)r.notice();
                        break;
                    case "band":
                        if(!Catalog.valid(text)||Radio.band(prefs).equals(text))return;
                        prefs.edit().putString("band",text).apply();
                        if(r!=null){
                            r.station=Radio.selected(prefs);
                            if(r.ready&&r.mode>=0&&r.mode<Radio.MIC)r.tune(r.station);
                        }
                        break;
                    case "choose":
                        if(!text.matches("[0-9]{1,2}"))return;
                        int i=Integer.parseInt(text);
                        if(Catalog.index(Radio.stations(prefs),i)<0)return;
                        if(r!=null&&r.ready&&r.mode==i)r.pause();else choose(i);
                        break;
                    case "remove":
                        prefs.edit().remove("url").apply();
                        if(prefs.getInt(Radio.pick(prefs),-1)==Radio.CUSTOM){
                            prefs.edit().remove(Radio.pick(prefs)).apply();
                            if(r!=null){if(r.mode==Radio.CUSTOM)r.pause();r.station=Radio.selected(prefs);}
                        }
                        break;
                    case "url":
                        Uri u=Uri.parse(text);
                        if(!"https".equals(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null)return;
                        prefs.edit().putString("url",text).apply();choose(Radio.CUSTOM);break;
                    case "play":if(online())r.toggle();break;
                    case "radio":if(online())r.tune(r.station);break;
                    case "file":file(false);break;
                    case "midifile":file(true);break;
                    case "midiplay":
                        if(online()){
                            if(r.mode==Radio.MIDI)r.toggle();
                            else if(!r.midiUri.isEmpty())r.play(Radio.MIDI,r.midiUri);
                            else file(true);
                        }break;
                    case "midistop":if(r!=null&&r.mode==Radio.MIDI)r.pause();break;
                    case "param":
                        String[] kv=text.split("=");
                        if(kv.length!=2||!kv[1].matches("-?[0-9]{1,4}"))return;
                        for(int j=0;j<Radio.params.length;j++)if(Radio.params[j].equals(kv[0])){
                            int v=Integer.parseInt(kv[1]);
                            if(v>=Radio.min[j]&&v<=Radio.max[j])prefs.edit().putInt("fx_"+kv[0],v).apply();
                        }
                        break;
                    case "test":if(online()){if(r.mode==Radio.TEST)r.pause();else r.play(Radio.TEST,"");}break;
                    case "mic":if(online()&&r.mode==Radio.MIC)r.pause();break;
                    case "speak":
                        if(!online())return;
                        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=0)
                            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},2);
                        else r.play(Radio.MIC,"");
                        break;
                    default:return;
                }
                refresh();
            });
        }
    }
    boolean online(){
        Radio r=Radio.current;
        if(r!=null && r.ready)return true;
        Toast.makeText(this,Radio.tr(prefs,"Сначала подключите КОМПРОМ","Алдымен радионы қосыңыз","Connect the radio first"),Toast.LENGTH_SHORT).show();return false;
    }
    void step(int d){
        Radio r=Radio.current;
        if(r!=null&&r.ready)r.step(d);else choose(Catalog.step(Radio.stations(prefs),Radio.selected(prefs),d));
    }
    void choose(int j){
        prefs.edit().putInt(Radio.pick(prefs),j).apply();
        Radio r=Radio.current;if(r!=null){r.station=j;if(r.ready)r.tune(j);}
        refresh();
    }
    void file(boolean midi){
        if(!online())return;
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType(midi?"*/*":"audio/*").addCategory(Intent.CATEGORY_OPENABLE);
        try{startActivityForResult(i,midi?5:4);}catch(Exception e){Toast.makeText(this,Radio.tr(prefs,"Нет приложения для выбора файлов","Файл таңдау мүмкін емес","File picker unavailable"),1).show();}
    }
    public void onActivityResult(int n,int result,Intent i){
        super.onActivityResult(n,result,i);
        if(result!=RESULT_OK)return;
        if(n==3)connect();
        if(n==5&&i!=null&&i.getData()!=null&&online())Radio.current.play(Radio.MIDI,i.getData().toString());
        if(n==4&&i!=null&&i.getData()!=null&&online())Radio.current.play(Radio.FILE,i.getData().toString());
    }
    public void onRequestPermissionsResult(int n,String[] p,int[] g){
        super.onRequestPermissionsResult(n,p,g);
        if(n==1){
            for(int j=0;j<p.length;j++)if(!p[j].equals(Manifest.permission.POST_NOTIFICATIONS)&&g[j]!=0){
                local="Разрешите поиск устройств в настройках Android";return;
            }
            if(p.length>0)connect();
        }else if(n==2&&g.length>0&&g[0]==0&&online()) Radio.current.play(Radio.MIC,"");
    }
    void connect(){
        Radio r=Radio.current;
        if(r!=null){local="";r.close("Отключено");return;}
        if(scan!=null){endScan();local="Поиск остановлен";return;}
        ArrayList<String> ask=new ArrayList<>();
        if(Build.VERSION.SDK_INT>=31){
            for(String p:new String[]{Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT})
                if(checkSelfPermission(p)!=0)ask.add(p);
        }else if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=0)ask.add(Manifest.permission.ACCESS_FINE_LOCATION);
        if(!ask.isEmpty()){
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=0)ask.add(Manifest.permission.POST_NOTIFICATIONS);
            requestPermissions(ask.toArray(new String[0]),1);return;
        }
        try{
            BluetoothAdapter bt=getSystemService(BluetoothManager.class).getAdapter();
            if(bt==null){local="Телефон без Bluetooth";return;}
            if(!bt.isEnabled()){startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE),3);return;}
            scanner=bt.getBluetoothLeScanner();local="Поиск КОМПРОМ…";
            ScanCallback cb=new ScanCallback(){
                public void onScanResult(int type,ScanResult result){
                    if(scan!=this||!visible)return;
                    endScan();local="";Radio.message="Подключаемся…";
                    try{startForegroundService(new Intent(Main.this,Radio.class).putExtra("address",result.getDevice().getAddress()));}
                    catch(Exception e){local="Не удалось подключиться";}
                }
                public void onScanFailed(int code){if(scan==this){endScan();local="Ошибка поиска BLE "+code;}}
            };
            scan=cb;
            scanner.startScan(Collections.singletonList(new ScanFilter.Builder().setServiceUuid(new ParcelUuid(Radio.SERVICE)).build()),
                new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),cb);
            h.postDelayed(()->{if(scan==cb){endScan();local="Плата не найдена. Проверьте питание и Bluetooth"+(Build.VERSION.SDK_INT<31?" и включите геолокацию":"");}},12000);
        }catch(Exception e){endScan();local="Проверьте доступ к Bluetooth";}
    }
    void endScan(){
        ScanCallback c=scan;scan=null;
        if(scanner!=null&&c!=null)try{scanner.stopScan(c);}catch(Exception ignored){}
    }

    void refresh(){
        if(!loaded||web==null||!visible)return;
        Radio r=Radio.current;
        boolean ready=r!=null&&r.ready;
        try{
            JSONObject data=new JSONObject();
            data.put("ready",ready).put("linking",scan!=null||r!=null&&!ready);
            data.put("message",ready?r.status:local.isEmpty()?Radio.message:local);
            data.put("playing",ready&&r.input!=null&&!r.paused).put("mode",ready?r.mode:-1);
            data.put("station",ready?r.station:Radio.selected(prefs));
            data.put("ui",prefs.getString("ui","ru")).put("band",Radio.band(prefs));
            org.json.JSONArray ids=new org.json.JSONArray();
            for(int i:Radio.stations(prefs))ids.put(i);
            data.put("ids",ids);
            JSONObject fx=new JSONObject();
            for(int j=0;j<Radio.params.length;j++)fx.put(Radio.params[j],prefs.getInt("fx_"+Radio.params[j],Radio.initial[j]));
            data.put("fx",fx);
            AudioSource input=ready?r.input:null;
            data.put("midiReady",ready&&!r.midiUri.isEmpty());
            if(input!=null&&input.mode==Radio.MIDI){
                data.put("elapsed",input.elapsed).put("duration",input.duration);
            }
            data.put("volume",ready?r.volume:prefs.getInt("volume",65));
            data.put("url",prefs.getString("url","")).put("level",ready?r.level:0);
            if(ready)data.put("mtu",r.mtu).put("lost",r.lost).put("fill",r.fill)
                .put("stale",SystemClock.elapsedRealtime()-r.lastReport>2500);
            String json=data.toString();
            if(!json.equals(last)){
                last=json;
                web.evaluateJavascript("window.render("+json+")",null);
            }
        }catch(org.json.JSONException ignored){}
    }
    Runnable tick=new Runnable(){public void run(){if(visible){refresh();h.postDelayed(this,120);}}};
    protected void onStart(){super.onStart();visible=true;h.post(tick);}
    protected void onStop(){
        visible=false;h.removeCallbacks(tick);if(scan!=null){endScan();local="Поиск остановлен";}
        Radio r=Radio.current;if(r!=null&&r.mode==Radio.MIC)r.pause();
        super.onStop();
    }

    public void onBackPressed(){
        if(web==null||!loaded){super.onBackPressed();return;}
        web.evaluateJavascript("window.back()",result->{if(!"true".equals(result))finish();});
    }
    protected void onDestroy(){
        h.removeCallbacksAndMessages(null);
        if(web!=null){web.removeJavascriptInterface("Device");web.destroy();web=null;}
        super.onDestroy();
    }
}
