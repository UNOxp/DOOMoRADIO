# KOMPROM v1. Raw frames contain 160 amplitude indices, 0..64.
# 16 kHz x stereo x 16 bits. Each 8 kHz sample occupies four PWM cycles.
import struct

N = 160
SIZE = 164

def pattern(level):
    widths = [(level + i) // 4 for i in (0, 2, 1, 3)]
    # Center pulses to keep the carrier above the voice band.
    return struct.pack('<HHHH', *[((1 << n) - 1) << ((16 - n) // 2) for n in widths])

LUT = [pattern(i) for i in range(65)] + [pattern(32)] * 191
QUIET = bytes(8 * N)
WORK = [None] * N

def expand(frame):
    w, lut = WORK, LUT
    for i in range(N):
        w[i] = lut[frame[4+i]]
    return b''.join(w)

class Buffer:
    def __init__(self):
        self.reset()

    def reset(self):
        self.frames = []
        self.tail = b''
        self.expected = -1
        self.lost = 0
        self.active = False
        self.gaps = 0

    def feed(self, data):
        data = self.tail + data
        p = 0
        while p + SIZE <= len(data):
            if data[p] != 254:
                p += 1
                continue
            f = data[p:p+SIZE]
            if f.find(b'\xfe', 1) >= 0 or f[3] > 100:
                p += 1
                continue
            p += SIZE
            if self.expected >= 0:
                self.lost = min(255, self.lost + (f[1] - self.expected) % 253)
            self.expected = (f[1]+1) % 253
            if len(self.frames) >= 13:
                self.frames.pop(0)
                self.lost = min(self.lost+1, 255)
            self.frames.append(f)
        self.tail = data[p:]

    def take(self):
        if not self.active and len(self.frames) >= 6:
            self.active = True
        if self.active and not self.frames:
            self.active = False
            self.gaps = min(self.gaps+1,255)
        if self.active:
            return self.frames.pop(0)
