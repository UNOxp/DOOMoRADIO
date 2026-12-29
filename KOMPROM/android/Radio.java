package ru.komprom.radio;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.bluetooth.*;
import java.util.*;
import java.util.concurrent.*;

public final class Radio extends Service {
    static final UUID SERVICE=uuid(0),RX=uuid(1),TX=uuid(2);
    static final UUID CCC=UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    static UUID uuid(int n){return UUID.fromString("aa8d100"+n+"-3730-4fb0-929a-2cba0ae7cf44");}
    static final int MIC=16,TEST=17,FILE=18,MIDI=19,CUSTOM=Catalog.CUSTOM;
    static final String[] titles={"Қазақ радиосы","Шалқар","Classic","Радио NS","Lux FM","Маяк","Вести FM","Радио России","Радио Культура","NPR","WNYC","WBEZ","Мой поток"};
    static final String[] streams={
        "https://radio-streams.kaztrk.kz/qazradio/qazradio/icecast.audio",
        "https://radio-streams.kaztrk.kz/shalqar/shalqar/icecast.audio",
        "https://radio-streams.kaztrk.kz/classic/classic/icecast.audio",
        "https://icecast.ns.kz/radions",
        "https://icecast.luxfm.kz/luxfm",
        "https://icecast-vgtrk.cdnvideo.ru/mayakfm_mp3_128kbps",
        "https://icecast-vgtrk.cdnvideo.ru/vestifm_mp3_128kbps",
        "https://icecast-vgtrk.cdnvideo.ru/rrzonam_mp3_128kbps",
        "https://icecast-vgtrk.cdnvideo.ru/kulturafm_mp3_128kbps",
        "https://npr-ice.streamguys1.com/live.mp3",
        "https://fm939.wnyc.org/wnycfm",
        "https://stream.wbez.org/wbez128.mp3"
    };
    static String band(SharedPreferences p){return p.getString("band","ru");}
    static String pick(SharedPreferences p){return "pick_"+band(p);}
    static int[] stations(SharedPreferences p){return Catalog.ids(band(p),!p.getString("url","").isEmpty());}
    static int selected(SharedPreferences p){
        int[] ids=stations(p);int id=p.getInt(pick(p),ids[0]);
        return Catalog.index(ids,id)<0?ids[0]:id;
    }
    static String tr(SharedPreferences p,String ru,String kk,String en){
        String l=p.getString("ui","ru");
        return l.equals("kk")?kk:l.equals("en")?en:ru;
    }
    String tr(String ru,String kk,String en){return tr(prefs,ru,kk,en);}
    static volatile Radio current;
    static volatile String message="Приёмник не подключён";
    final Handler ui=new Handler(Looper.getMainLooper());
    final Semaphore gate=new Semaphore(1);
    volatile BluetoothGatt g;
    volatile BluetoothGattCharacteristic rx;
    volatile boolean ready;
    volatile int volume,station,mode=-1,level,mtu,fill,gaps,lost;
    volatile String status="Ожидание";
    volatile AudioSource input;
    String midiUri="";
    volatile boolean paused;
    static final String[] params={"low","high","auto","trim","speed","shift","voices","shape","duty","loop","mtrim"};
    static final int[] initial={230,3050,1,100,100,0,4,1,50,0,100};
    static final int[] min={50,1200,0,0,25,-24,1,0,10,0,0};
    static final int[] max={1000,3600,1,200,250,24,8,2,90,1,200};
    volatile long lastReport;
    volatile int generation;
    PowerManager.WakeLock lock;
    SharedPreferences prefs;
    int serial;
    String addr;

    public IBinder onBind(Intent i){return null;}
    public void onCreate(){
        super.onCreate();
        prefs=getSharedPreferences("radio",0);
        volume=prefs.getInt("volume",65);station=selected(prefs);
        lock=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"komprom:stream");
        lock.setReferenceCounted(false);
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel("ble",tr("Микрорадио","Шағын радио","Micro radio"),NotificationManager.IMPORTANCE_LOW));
    }
    void notice(){
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,Main.class),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,Radio.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
        Notification n=new Notification.Builder(this,"ble").setSmallIcon(R.drawable.ic_status)
            .setContentTitle("КОМПРОМ").setContentText(mode==MIC?tr("Передача с микрофона","Микрофон қосулы","Microphone on"):
                mode==MIDI?"MIDI":mode==FILE?tr("Звуковой файл","Аудиофайл","Audio file"):
                mode==TEST?tr("Проверка пьезо","Пьезоны тексеру","Piezo test"):
                mode<0?tr("Приёмник на связи","Радио қосылды","Receiver connected"):
                station==CUSTOM?tr("Мой поток","Менің ағыным","My stream"):titles[station])
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open)
            .addAction(new Notification.Action.Builder(null,tr("Отключить","Ажырату","Disconnect"),stop).build()).build();
        if(Build.VERSION.SDK_INT>=30)
            startForeground(11,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE |
                (mode==MIC?ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE:0));
        else startForeground(11,n);
    }
    public int onStartCommand(Intent i,int flags,int id){
        if(i==null || "stop".equals(i.getAction())) {close("Отключено");return START_NOT_STICKY;}
        if(g!=null) return START_NOT_STICKY;
        current=this;
        message="Подключаемся…";
        try {
            notice();
            addr=i.getStringExtra("address");
            BluetoothDevice d=getSystemService(BluetoothManager.class).getAdapter().getRemoteDevice(addr);
            g=d.connectGatt(this,false,callback,BluetoothDevice.TRANSPORT_LE);
            if(g==null)throw new IllegalStateException();
            ui.postDelayed(()->{if(!ready && current==this)close("Истекло ожидание BLE. Повторите подключение");},17000);
        }catch(Exception e){close("Не удалось открыть Bluetooth");}
        return START_NOT_STICKY;
    }
    void close(String why){
        message=why;ready=false;
        pause();current=null;
        BluetoothGatt old=g;g=null;
        if(old!=null)try{old.disconnect();old.close();}catch(Exception ignored){}
        stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
    }
    public void onDestroy(){
        if(current==this)close("Соединение закрыто");
        super.onDestroy();
    }
    void fail(BluetoothGatt c,String why){ui.post(()->{if(c==g)close(why);});}
    final BluetoothGattCallback callback=new BluetoothGattCallback(){
        public void onConnectionStateChange(BluetoothGatt c,int st,int state){
            if(st!=0 || state==BluetoothProfile.STATE_DISCONNECTED){fail(c,"Связь потеряна. Подключитесь заново");return;}
            if(state==BluetoothProfile.STATE_CONNECTED) ui.post(()->{
                if(c!=g)return;
                try{
                    c.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH);
                    if(!c.requestMtu(247)) fail(c,"Не удалось согласовать MTU");
                } catch(Exception e){fail(c,"Нет доступа к Bluetooth");}
            });
        }
        public void onMtuChanged(BluetoothGatt c,int m,int st){
            if(c!=g || mtu!=0)return;
            if(st!=0 || m<167){fail(c,"MTU меньше 167. Перезапустите Bluetooth");return;}
            mtu=m;
            if(!c.discoverServices()) fail(c,"Нет списка сервисов");
        }
        public void onServicesDiscovered(BluetoothGatt c,int st){
            if(c!=g)return;
            try{
                BluetoothGattService s=c.getService(SERVICE);
                rx=s.getCharacteristic(RX);
                BluetoothGattCharacteristic tx=s.getCharacteristic(TX);
                if(st!=0 || rx==null || !c.setCharacteristicNotification(tx,true)) throw new Exception();
                BluetoothGattDescriptor d=tx.getDescriptor(CCC);
                d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                if(!c.writeDescriptor(d))throw new Exception();
            } catch(Exception e){fail(c,"Нужна прошивка КОМПРОМ v01");}
        }
        public void onDescriptorWrite(BluetoothGatt c,BluetoothGattDescriptor d,int st){
            if(st!=0){fail(c,"Не удалось подключить клавиши");return;}
            ui.post(()->{
                if(c==g){ready=true;message="Подключено";status="Выберите источник";lastReport=SystemClock.elapsedRealtime();}
            });
        }
        public void onCharacteristicChanged(BluetoothGatt c,BluetoothGattCharacteristic ch){
            if(c!=g || !TX.equals(ch.getUuid()))return;
            byte[] b=ch.getValue();if(b==null||b.length!=4)return;
            int cmd=b[0]&255; fill=b[1]&255;gaps=b[2]&255;lost=b[3]&255;lastReport=SystemClock.elapsedRealtime();
            ui.post(()->{
                if(c!=g || !ready)return;
                if(cmd==1 || cmd==2) step(cmd==1?-1:1);
                else if(cmd==3) toggle();
                else if(cmd==4 || cmd==5) setVolume(volume+(cmd==4?-1:1)*((volume>100||volume==100&&cmd==5)?25:5));
            });
        }
        public void onCharacteristicWrite(BluetoothGatt c,BluetoothGattCharacteristic ch,int st){
            if(c!=g)return;
            if(st!=0)fail(c,"Ошибка передачи BLE "+st);
            gate.release();
        }
    };
    void setVolume(int v){
        volume=Math.min(1000,Math.max(0,v));prefs.edit().putInt("volume",volume).apply();
    }
    void step(int d){
        tune(Catalog.step(stations(prefs),station,d));
    }
    void tune(int s){
        station=s;prefs.edit().putInt(pick(prefs),s).apply();
        play(s,s==CUSTOM?prefs.getString("url",""):streams[s]);
    }
    void toggle(){if(mode==MIDI&&input!=null){paused=!paused;return;}if(input!=null)pause();else tune(station);}
    void pause(){
        generation++;paused=false;
        AudioSource a=input;input=null;
        if(a!=null)a.cancel();
        if(lock.isHeld())lock.release();
        status="Пауза";level=0;mode=-1;
        if(ready)notice();
    }
    void play(int m,String url){
        if(!ready)return;
        pause();mode=m;if(m==MIDI)midiUri=url;
        try{notice();}catch(Exception e){pause();status="Нет разрешения на источник";return;}
        lock.acquire();
        final int gen=generation;
        status="Буферизация…";
        AudioSource a=new AudioSource(this,m,url);
        input=a;
        a.start();
        new Thread(()->sendAudio(a,gen),"Komprom BLE").start();
    }
    void sendAudio(AudioSource a,int gen){
        String problem=null;
        try{
            long next=0;
            while(gen==generation && ready){
                if(paused&&a.mode==MIDI){level=0;status="Пауза";next=0;Thread.sleep(30);continue;}
                byte[] p=a.out.poll(220,TimeUnit.MILLISECONDS);
                if(p==null){
                    if(a.done && a.out.isEmpty()) break;
                    if(gen==generation){level=0;status="Буферизация…";}
                    next=0;continue;
                }
                long now=System.nanoTime();
                if(next<now-60000000L)next=now;
                if(next>now)TimeUnit.NANOSECONDS.sleep(next-now);
                if(!gate.tryAcquire(1300,TimeUnit.MILLISECONDS))throw new Exception("BLE не отвечает. Подключитесь заново");
                if(gen!=generation || !ready){gate.release();return;}
                p[1]=(byte)serial;serial=(serial+1)%253;p[2]=(byte)a.mode;
                boolean sent=false;
                try{
                    rx.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
                    rx.setValue(p);
                    for(int t=0;t<4 && !sent;t++){
                        sent=g.writeCharacteristic(rx);
                        if(!sent)Thread.sleep(4);
                    }
                }finally{if(!sent)gate.release();}
                if(!sent)throw new Exception("Передача прервана");
                level=p[3]&255;
                status=a.mode==MIDI?"MIDI":a.mode==MIC?"Микрофон включён":a.mode==TEST?"Проверка пьезо":a.mode==FILE?"Звуковой файл":"В эфире";
                next+=20000000L;
            }
            problem=a.error;
        }catch(Exception e){problem=e.getMessage();}
        final String msg=problem;
        ui.post(()->{
            if(gen!=generation)return;
            pause();status=msg==null?"Завершено":msg;
        });
    }
}
