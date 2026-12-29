# KOMPROM • ESP32-C3 SuperMini 4 MiB • MicroPython 1.27
import bluetooth
import math
import gc
import time
import machine
from machine import Pin, I2S
from time import ticks_ms, ticks_diff
from audio import Buffer, expand, QUIET
from screen import Screen

SERVICE = bluetooth.UUID('aa8d1000-3730-4fb0-929a-2cba0ae7cf44')
RX = bluetooth.UUID('aa8d1001-3730-4fb0-929a-2cba0ae7cf44')
TX = bluetooth.UUID('aa8d1002-3730-4fb0-929a-2cba0ae7cf44')
ADV = b'\x02\x01\x06\x11\x07' + bytes(SERVICE) + b'\x08\x09KOMPROM'
left = Pin(0,Pin.IN,Pin.PULL_UP)
right = Pin(1,Pin.IN,Pin.PULL_UP)
Pin(10,Pin.OUT,value=0)

class Keys:
    def __init__(self):
        self.raw = self.stable = 0
        self.t = self.start = ticks_ms()
        self.long = False
        self.used = False

    def poll(self, now):
        v = (1-left.value()) | ((1-right.value())<<1)
        if v != self.raw:
            self.raw = v
            self.t = now
        if self.stable != v and ticks_diff(now,self.t) >= 32:
            old = self.stable
            self.stable = v
            if not old:
                self.used = self.long = False
                self.start = now
            if self.used:
                return 0
            if v == 3:
                self.used = True
                return 3
            if old and not self.long:
                return old
        if self.stable in (1,2) and not self.used and ticks_diff(now,self.start) >= (180 if self.long else 520):
            self.long = True
            self.start = now
            return self.stable + 3
        return 0

class Chord:
    def __init__(self):
        self.pending = self.up = None

    def poll(self, now, key, stable):
        if self.pending is not None:
            if stable == 0 and self.up is None:
                self.up = now
            if self.up is not None and ticks_diff(now,self.up) > 380:
                self.pending = self.up = None
                if key == 3:
                    self.pending = now
                return 3
        if key == 3:
            if self.up is not None:
                self.pending = self.up = None
                return 6
            self.pending = now
            return 0
        return key


class Maze:
    # Wide playfield, separate status window.
    grid = ('11111111111',
            '10001000001',
            '11101011101',
            '10001010101',
            '10111010101',
            '10000010001',
            '10111011101',
            '10001000001',
            '11111111111')

    def __init__(self):
        self.x = self.y = 1.5
        self.angle = 0
        self.armed = False
        self.won = self.started = False
        self.hp = 6
        self.cool = self.flash = self.hurt = self.ai = 0
        self.depth = [0]*40
        self.foes = [[3.5,1.5,3],[1.5,4.5,3],[4.5,5.5,4],
                     [5.5,1.5,3],[8.5,1.5,4],[9.5,6.5,5]]

    def clear(self,x,y):
        a,b=x-self.x,y-self.y
        n=int(max(abs(a),abs(b))*10)+1
        for i in range(1,n):
            if self.wall(self.x+a*i/n,self.y+b*i/n):
                return False
        return True

    def fight(self,ms):
        self.cool=max(0,self.cool-ms)
        self.flash=max(0,self.flash-ms)
        self.hurt=max(0,self.hurt-ms)
        self.ai+=ms
        if self.ai<65:
            return
        dt=self.ai*.001
        self.ai=0
        dx,dy=math.cos(self.angle),math.sin(self.angle)
        best=6
        target=None
        for enemy in self.foes:
            x,y,hp=enemy
            a,b=x-self.x,y-self.y
            dist=math.sqrt(a*a+b*b)
            if dist>5 or not self.clear(x,y):
                continue
            forward=a*dx+b*dy
            if forward>0 and dist<best and abs(b*dx-a*dy)<min(.34,forward*.29):
                best,target=dist,enemy
            if dist>.63:
                step=dt*.43/dist
                enemy[0]-=a*step
                enemy[1]-=b*step
            elif not self.hurt:
                self.hp-=1
                self.hurt=1100
                if not self.hp:
                    return
        if target and not self.cool:
            self.cool=330
            self.flash=155
            target[2]-=1
            if not target[2]:
                self.foes.remove(target)
                self.won=not self.foes

    mask=('100000001','110000011','111111111','011111110','010111010',
          '011010110','001111100','010101010','100010001')

    def monsters(self,f,dx,dy,now):
        visible=[]
        for x,y,hp in self.foes:
            a,b=x-self.x,y-self.y
            z=a*dx+b*dy
            side=b*dx-a*dy
            if z>.15 and abs(side)<z*.75+.36:
                visible.append((z,side))
        visible.sort(reverse=True)
        for z,side in visible:
            size=min(23,max(7,int(19/z)))
            x0=int(40+side/(.02*z))-size//2
            y0=16-size//2+((now>>8)&1)
            for i in range(max(0,x0-1),min(80,x0+size+1)):
                if self.depth[i//2]<z:
                    continue
                f.vline(i,y0-1,size+2,0)
                if x0<=i<x0+size:
                    col=(i-x0)*8//(size-1)
                    for j in range(size):
                        if self.mask[j*8//(size-1)][col]=='1':
                            f.pixel(i,y0+j,1)
        f.fill_rect(36,26,8,6,0)
        f.fill_rect(38,27,4,5,1)
        f.vline(40,28,4,0)
        if self.flash:
            for x in (35,40,45):
                f.line(40,26,x,20 if x==40 else 22,1)
            f.fill_rect(38,23,5,2,1)
        if self.hurt>850:
            f.rect(0,0,80,32,1)

    def wall(self,x,y):
        return self.grid[int(y)][int(x)] == '1'

    def move(self,key,ms):
        if not key:
            self.armed = True
        if not self.armed:
            return
        if not self.started:
            if key:
                self.started=True
                self.armed=False
            return
        if self.won or not self.hp:
            return
        dt = min(ms,100)*.001
        if key in (1,2):
            self.angle = (self.angle + (1 if key==2 else -1)*dt*2.25) % 6.2831853
        elif key == 3:
            dx,dy = math.cos(self.angle),math.sin(self.angle)
            if not self.wall(self.x+dx*.26,self.y):
                self.x += dx*dt*1.6
            if not self.wall(self.x,self.y+dy*.26):
                self.y += dy*dt*1.6
        self.fight(min(ms,100))

    def draw(self,screen,now):
        f = screen.fb
        f.fill(0)
        dx,dy = math.cos(self.angle),math.sin(self.angle)
        # Compact 5x7 lettering fits the clear area of the right window.
        for i,glyph in enumerate(((30,17,17,17,17,17,30),(14,17,17,17,17,17,14),
                                  (14,17,17,17,17,17,14),(17,27,21,21,17,17,17))):
            for j,bits in enumerate(glyph):
                for bit in range(5):
                    if bits & (16>>bit):
                        f.pixel(100+i*6+bit,3+j,1)
        hp='+'+str((self.hp*100+3)//6)
        digits=(31599,11415,29671,29647,23497,31183,31215,29257,31727,31695)
        for i,c in enumerate(hp):
            bits=1488 if c=='+' else digits[int(c)]
            for j in range(15):
                if bits & (16384>>j):
                    f.pixel(112-len(hp)*2+i*4+j%3,21+j//3,1)
        for i in range(self.hp):
            f.fill_rect(100+i*4,27,3,2,1)
        if not self.started:
            f.text('DOOM',24,13,1)
            for j,row in enumerate(self.mask):
                for i,c in enumerate(row):
                    if c=='1':
                        f.pixel(108+i,11+j,1)
            if now&512:
                f.line(36,24,40,27,1)
                f.line(40,27,44,24,1)
        else:
            f.text(str(len(self.foes)),108,11,1)
        if not self.started:
            screen.flush()
            return
        if self.won or not self.hp:
            f.text('WIN' if self.won else 'END',28,12,1)
        else:
            for col in range(40):
                offset = (col-19.5)*.04
                a,b = dx-dy*offset,dy+dx*offset
                ix,iy = int(self.x),int(self.y)
                sx,sy = (1 if a>0 else -1),(1 if b>0 else -1)
                ux,uy = 1/max(.00001,abs(a)),1/max(.00001,abs(b))
                tx = (ix+1-self.x if a>0 else self.x-ix)*ux
                ty = (iy+1-self.y if b>0 else self.y-iy)*uy
                while True:
                    side = tx<ty
                    if side:
                        d=tx
                        tx+=ux
                        ix+=sx
                    else:
                        d=ty
                        ty+=uy
                        iy+=sy
                    if self.grid[iy][ix]=='1':
                        break
                self.depth[col]=d
                h = min(16,int(10/max(.01,d)))
                px = col*2
                if col%6!=0:
                    f.fill_rect(px,16-h,2 if side else 1,2*h,1)
                else:
                    f.pixel(px,16-h,1)
                    f.pixel(px,15+h,1)
                if (col+2)%5==0:
                    f.pixel(px,28,1)
            self.monsters(f,dx,dy,now)
        screen.flush()


def radio():
    gc.collect()
    ble = bluetooth.BLE()
    ble.active(True)
    ble.config(gap_name='KOMPROM', mtu=247)
    ((rx,tx),) = ble.gatts_register_services(((SERVICE,((RX,bluetooth.FLAG_WRITE_NO_RESPONSE | bluetooth.FLAG_WRITE),(TX,bluetooth.FLAG_NOTIFY))),))
    ble.gatts_set_buffer(rx,3280,True)
    link = [None,0]
    def irq(event,data):
        if event == 1:
            link[0] = data[0]
            link[1] += 1
        elif event == 2 and data[0] == link[0]:
            link[0] = None
            link[1] += 1
    ble.irq(irq)
    keys = Keys()
    chord = Chord()
    game = None
    moved = ticks_ms()
    q = Buffer()
    try:
        oled = Screen()
    except Exception as exc:
        print('OLED unavailable',exc)
        oled = None
    gc.collect()
    # Hardware serializer only. GPIO6 and 7 are clocks, leave them unwired.
    bus = I2S(0,sck=Pin(6),ws=Pin(7),sd=Pin(10),mode=I2S.TX,bits=16,
              format=I2S.STEREO,rate=16000,ibuf=4096)
    print('KOMPROM • BLE • 8 kHz • GPIO10',gc.mem_free())
    last_gen = -1
    redraw = report = ticks_ms()
    level = 0
    drain = 0
    last_rx = ticks_ms()
    try:
        while True:
            now = ticks_ms()
            con,gen = link
            if gen != last_gen:
                last_gen = gen
                q.reset()
                level = 0
                if con is None:
                    ble.gatts_read(rx)
                    ble.gap_advertise(100000,adv_data=ADV)
                redraw = time.ticks_add(now,-200)
            if con is not None:
                data = ble.gatts_read(rx)
                if data:
                    q.feed(data)
                    last_rx = now
                elif ticks_diff(now,last_rx)>340 and (q.frames or q.tail):
                    q.reset()
            action = chord.poll(now,keys.poll(now),keys.stable)
            if action == 6:
                if oled:
                    game = Maze() if game is None else None
                    oled.last = None
                    oled.phase = 0
                    redraw = time.ticks_add(now,-200)
                action = 0
            if game is not None:
                game.move(keys.stable if not keys.used or keys.stable==3 else 0,ticks_diff(now,moved))
                action = 0
            moved = now
            if con is not None and (action or ticks_diff(now,report)>=500):
                try:
                    ble.gatts_notify(con,tx,bytes((action,len(q.frames),q.gaps,q.lost)))
                    report = now
                except OSError:
                    pass
            packet = q.take()
            if packet is not None:
                level = max(packet[3],level-5)
                bus.write(expand(packet))
                drain = 4
            elif drain:
                bus.write(QUIET)
                drain -= 1
            else:
                level = 0
                time.sleep_ms(4)
            if ticks_diff(now,redraw)>=(84 if game or (oled and oled.phase) else 125):
                redraw = now
                if oled:
                    try:
                        if game:
                            game.draw(oled,now)
                        else:
                            oled.show(level,2 if packet else (1 if con is not None else 0))
                    except OSError:
                        oled = game = None
                if gc.mem_free()<24000:
                    gc.collect()
    finally:
        bus.deinit()
        Pin(10,Pin.OUT,value=0)
        ble.active(False)

if not (left.value()==right.value()==0):
    radio()
else:
    print('KOMPROM maintenance mode')
