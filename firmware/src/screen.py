# SSD1306 128x32. The scale itself is on the printed overlay.
import framebuf
import math
from machine import Pin, I2C

class Screen:
    def __init__(self):
        self.bus = I2C(0, sda=Pin(4), scl=Pin(5), freq=400000)
        found = self.bus.scan()
        self.addr = 0x3c if 0x3c in found else 0x3d
        self.cmd(bytes((0xae,0xd5,0x80,0xa8,31,0xd3,0,0x40,0x8d,0x14,0x20,0,
                        0xa1,0xc8,0xda,2,0x81,0x88,0xd9,0xf1,0xdb,0x30,0xa4,0xa6,0xaf)))
        self.data = bytearray(513)
        self.data[0] = 64
        self.fb = framebuf.FrameBuffer(memoryview(self.data)[1:],128,32,framebuf.MONO_VLSB)
        self.last = None
        self.phase = 0
        self.grains = []

    def cmd(self, b):
        self.bus.writeto(self.addr,b'\x00'+b)

    def show(self, level, status):
        k = int(min(100,level))
        if self.last == (k,status) and not self.phase:
            return
        change = self.last and self.last[1] != status
        if change:
            self.grains = self.points()
            self.phase = 1
        self.last = (k,status)
        f = self.fb
        f.fill(0)
        # Mechanical pivot of v08 is x=40.3 y=27.0.
        a = (k*.94 - 47) * math.pi / 180
        x,y = round(40+25*math.sin(a)),round(27-25*math.cos(a))
        for i in (-1,0,1):
            f.line(40+i,27,x,y,1)
        f.fill_rect(38,25,5,5,1)
        if status == 2:
            for i in range(3):
                f.line(104+i,5+i,122-i,16,1)
                f.line(104+i,26-i,122-i,16,1)
                f.vline(104+i,5+i,22-2*i,1)
        elif status == 1:
            f.fill_rect(105,6,4,20,1)
            f.fill_rect(115,6,4,20,1)
        else:
            for i in (0,1):
                f.vline(111+i,4,24,1)
                f.line(111+i,4,119+i,11,1)
                f.line(119+i,11,104+i,22,1)
                f.line(111+i,27,119+i,20,1)
                f.line(119+i,20,104+i,9,1)
        if self.phase:
            if change:
                self.target = self.points()
            self.sand()
        self.flush()

    def points(self):
        return [(x,y) for y in range(32) for x in range(96,128) if self.fb.pixel(x,y)]

    def sand(self):
        f = self.fb
        t = self.phase
        if t == 8 or not self.grains or not self.target:
            self.phase = 0
            return
        f.fill_rect(96,0,32,32,0)
        a,b = self.grains,self.target
        n = max(len(a),len(b))
        for i in range(n):
            x,y = a[i*len(a)//n]
            u,v = b[i*len(b)//n]
            h = min(t,8-t)
            px = (x*(8-t)+u*t+((i*17)%19-9)*h)//8
            py = (y*(8-t)+v*t+((i*7)%23+5)*h)//8
            f.pixel(min(127,max(96,px)),min(31,py),1)
        self.phase += 1

    def flush(self):
        self.cmd(b'\x21\x00\x7f\x22\x00\x03')
        self.bus.writeto(self.addr,self.data)
