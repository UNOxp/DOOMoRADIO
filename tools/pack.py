"""Build a 4 MiB C3 flash image and remount its LittleFS to verify every file."""
import sys,struct,subprocess,hashlib
from pathlib import Path
root=Path(__file__).resolve().parent.parent
import argparse
args=argparse.ArgumentParser()
args.add_argument('base',type=Path,help='ESP32_GENERIC_C3-20251209-v1.27.0.bin')
args.add_argument('output',type=Path)
opts=args.parse_args()
import littlefs
base=opts.base.read_bytes()
assert hashlib.sha256(base).hexdigest()=='41388c500efaed40ca912e4917421f3fc44a99b708dcb4f68f0892df0425ecf4'
assert base[0]==0xe9 and base[0x10000]==0xe9 and struct.unpack_from('<H',base,12)[0]==5
end=0
for i in range(0x8000,0x9000,32):
    magic,typ,sub,addr,size,name,flags=struct.unpack_from('<HBBII16sI',base,i)
    if magic!=0x50aa: break
    end=max(end,addr+size)
assert end==0x200000 and len(base)<end
config=dict(block_size=4096,block_count=512,read_size=32,prog_size=32,cache_size=128,lookahead_size=32,disk_version=0x00020000)
fs=littlefs.LittleFS(**config)
files={p:(root/'firmware'/'src'/p).read_bytes() for p in ('audio.py','main.py','screen.py')}
for name,src in files.items():
    compile(src,name,'exec')
    with fs.open(name,'wb') as f: f.write(src)
fs.unmount()
output=opts.output
output.write_bytes(base.ljust(end,b'\xff')+bytes(fs.context.buffer))
image=output.read_bytes()
assert len(image)==4194304
ctx=littlefs.UserContext(buffer=bytearray(image[end:]))
verify=littlefs.LittleFS(context=ctx,mount=False,**config)
verify.mount()
for n,d in files.items():
    with verify.open(n,'rb') as f: assert f.read()==d
verify.unmount()
print(output.name,len(image),hashlib.sha256(image).hexdigest(),list(files))
