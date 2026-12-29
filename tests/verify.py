import sys, math, gc, uuid, types, time, runpy, struct
from pathlib import Path
root=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(root/'firmware'/'src'))
from audio import *
stream=Path(sys.argv[1]).read_bytes()
assert len(stream)==300*SIZE
for i in range(65):
    assert sum(v.bit_count() for v in LUT[i])==i
    assert max(x.bit_count() for x in struct.unpack('<HHHH',LUT[i]))-min(x.bit_count() for x in struct.unpack('<HHHH',LUT[i]))<=1
q=Buffer()
a=[]
for n in range(300):
    p=stream[n*SIZE:(n+1)*SIZE]
    q.feed(p[:53])
    q.feed(p[53:])
    b=q.take()
    if b: a.append(b)
while q.frames:a.append(q.take())
assert b''.join(a)==stream and q.lost==0
raw=b''.join(expand(f) for f in a)
samples=[sum(v.bit_count() for v in raw[i:i+8])-32 for i in range(0,len(raw),8)]
assert len(samples)==48000 and len(raw)*8/6==512000
up=sum(x<=0 and y>0 for x,y in zip(samples,samples[1:]))
assert 5998<=up<=6002
q.reset()
q.feed(stream[:SIZE*6])
assert q.take()
while q.frames:q.take()
assert q.take()==None and q.gaps==1
q.feed(b'bad-header'+stream[7*SIZE:14*SIZE])
assert q.lost==1 and q.take()[1]==7
q.feed(stream[14*SIZE:48*SIZE])
assert len(q.frames)<=13
print('TX -> receiver, all 65 levels, 48000 samples, 512 kbit/s I2S, 1 kHz signal, wrap 252->0, loss, refill and overflow OK')

# Simulate peripherals and BLE subscription for the unmodified main.py.
now=0
pins={}
writes=[]
oled=[]
events=[]
class End(Exception):pass
class Pin:
    IN,OUT,PULL_UP=0,1,2
    def __init__(self,id,*a,**k):self.id=id;pins[id]=1
    def value(self):return pins[self.id]
class I2C:
    def __init__(self,i,sda,scl,freq):assert (sda.id,scl.id)==(4,5)
    def scan(self):return [60]
    def writeto(self,a,b):assert a==60;oled.append(len(b))
class I2S:
    TX=STEREO=1
    def __init__(self,i,sck,ws,sd,mode,bits,format,rate,ibuf):
        assert (sck.id,ws.id,sd.id,rate,bits)==(6,7,10,16000,16)
    def write(self,x):
        global now
        assert len(x)==1280;writes.append(x);now+=20
    def deinit(self):pass
class FB:
    def __init__(self,*a):self.p=set()
    def pixel(self,x,y,c=None):
        assert 0<=x<128 and 0<=y<32
        if c is None:return (x,y) in self.p
        if c:self.p.add((x,y))
        else:self.p.discard((x,y))
    def fill(self,c):self.p.clear()
    def fill_rect(self,x,y,w,h,c):
        for i in range(x,x+w):
            for j in range(y,y+h):self.pixel(i,j,c)
    def vline(self,x,y,h,c):self.fill_rect(x,y,1,h,c)
    def line(self,x,y,u,v,c):
        n=max(abs(u-x),abs(v-y),1)
        for i in range(n+1):self.pixel(round(x+(u-x)*i/n),round(y+(v-y)*i/n),c)
    def __getattr__(self,k):return lambda *a:None
class BLE:
    def active(self,v):pass
    def config(self,gap_name,mtu):assert gap_name=='KOMPROM' and mtu>=167
    def gatts_register_services(self,s):
        svc,chars=s[0]
        assert len(chars)==2 and str(uuid.UUID(bytes_le=svc[::-1][3::-1]+svc[::-1][5:3:-1]+svc[::-1][7:5:-1]+svc[::-1][8:]))=='aa8d1000-3730-4fb0-929a-2cba0ae7cf44'
        return ((11,12),)
    def gatts_set_buffer(self,h,size,app):assert h==11 and size>=164 and app
    def irq(self,f):self.cb=f
    def gap_advertise(self,i,adv_data):
        assert len(adv_data)==30
        if writes:raise End()
        self.cb(1,(55,));self.n=0
    def gatts_read(self,h):
        if not hasattr(self,'n'):return b''
        if now>=1550:self.cb(2,(55,));return b''
        pins[0]=int(not (220<=now<350))
        target=now//20
        p=stream[self.n*164:target*164];self.n=target
        return p
    def gatts_notify(self,c,h,data):events.append(data)
def wait(ms):
    global now
    now+=ms
    if now>3000:raise AssertionError()
time.ticks_ms=lambda:now
time.ticks_add=lambda a,b:a+b
time.ticks_diff=lambda a,b:a-b
time.sleep_ms=wait
gc.mem_free=lambda:50000
sys.modules['bluetooth']=types.SimpleNamespace(BLE=BLE,UUID=lambda s:uuid.UUID(s).bytes[::-1],FLAG_WRITE_NO_RESPONSE=4,FLAG_WRITE=8,FLAG_NOTIFY=16)
sys.modules['framebuf']=types.SimpleNamespace(FrameBuffer=FB,MONO_VLSB=0)
sys.modules['machine']=types.SimpleNamespace(Pin=Pin,I2S=I2S,I2C=I2C)
try:runpy.run_path(str(root/('firmware/thonny/main.py' if '--standalone' in sys.argv else 'firmware/src/main.py')))
except End:pass
assert len(writes)>60 and 513 in oled and any(e[0]==1 for e in events)
src=(root/('firmware/thonny/main.py' if '--standalone' in sys.argv else 'firmware/src/main.py')).read_text('utf-8')
exec(src.split('def radio():')[0])
def check_steps(seq,expected):
    global now
    pins[0]=pins[1]=1;now=0
    k=Keys(); got=[]
    for v,duration in seq:
        pins[0]=int(not v&1);pins[1]=int(not v&2)
        for t in range(0,duration,10):
            now+=10
            c=k.poll(now)
            if c:got.append(c)
    assert got==expected,(got,expected)
check_steps([(1,10),(0,100),(1,90),(0,100),(2,90),(0,100)],[1,2])
check_steps([(3,700),(1,200),(0,100)],[3])
check_steps([(1,640),(0,100),(2,640),(0,100)],[4,5])
print('Mock HAL, connection + disconnect, display, debounce, both keys, long press OK')

ch=Chord()
assert [ch.poll(*v) for v in [(10,3,3),(100,0,0),(250,3,3),(350,0,0),(900,0,0)]]==[0,0,6,0,0]
assert [ch.poll(*v) for v in [(1000,3,3),(1100,0,0),(1500,0,0)]]==[0,0,3]
s=Screen()
s.show(20,0)
for state in (1,2,0):
    frames=set()
    for i in range(8):
        s.show(20,state)
        frames.add(frozenset(s.fb.p))
    assert len(frames)==8 and s.phase==0
g=Maze()
g.draw(s,600)
g.move(3,80)
assert not g.started
g.move(0,10)
g.move(1,10)
assert g.started and not g.armed
g.move(0,10)
for i in range(16):
    g.move(0,80)
    g.draw(s,i*80)
assert len(g.foes)==5 and g.hp==6
assert not g.clear(5.5,1.5)
g.foes=[[2,1.5,3]]
g.angle=math.pi
for i in range(100):g.move(0,80)
assert g.hp==0
g.draw(s,0)
g=Maze()
g.started=True
g.move(0,10)
for key in [1,2]:
    for i in range(40):
        g.move(key,80)
        g.draw(s,i*80)
for angle,steps in [(0,25),(1,25),(2,25),(1,25),(0,50),(-1,50),(0,50),(1,75)]:
    g.angle=angle*math.pi/2
    for i in range(24):g.move(0,80)
    for i in range(steps):
        g.move(3,50)
        assert not g.wall(g.x,g.y)
assert g.hp>0
g.angle=-math.pi/2
for i in range(35):g.move(0,80)
assert g.won, g.foes
g.draw(s,0)
print('Sand frames, double press, turn, walls, title, auto fire, damage and victory OK')
