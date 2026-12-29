"""Interactive installer for ESP32-C3 4 MiB. No port is written automatically."""
import sys, os, hashlib, subprocess, re, time
from pathlib import Path
base=Path(__file__).resolve().parent
os.chdir(base)
try:
    import esptool
    import serial.tools.list_ports
except ImportError:
    print('Установите esptool и повторите запуск')
    print('"'+sys.executable+'" -m pip install "esptool>=4.8,<5"')
    sys.exit(1)
def command(port, *args, show=True):
    a=[sys.executable,'-m','esptool','--chip','esp32c3','--port',port,'--baud','460800']+list(args)
    p=subprocess.run(a,stdout=None if show else subprocess.PIPE,stderr=subprocess.STDOUT,text=True,errors='replace')
    if not show: print(p.stdout)
    if p.returncode:sys.exit('esptool остановлен. Проверьте порт, питание и режим BOOT.')
    return p.stdout or ''

def main():
    image=base/'KOMPROM-C3-4MB-v03.bin'
    if image.stat().st_size!=4194304 or hashlib.sha256(image.read_bytes()).hexdigest()!=(base/'SHA256.txt').read_text('utf-8-sig').split()[0]:
        sys.exit('Образ не прошёл проверку SHA256')
    print('КОМПРОМ v03  /  ESP32-C3 4 МБ  /  MicroPython')
    ports=[p for p in serial.tools.list_ports.comports() if p.vid is not None]
    for dev in ports: print(dev.device,dev.description)
    if not ports:
        sys.exit('Нет последовательных USB-устройств. Подключите плату кабелем данных.')
    if '--list' in sys.argv:return
    s=input('Введите порт своей платы, например COM5, или Enter для выхода > ').strip().upper()
    if s not in [p.device.upper() for p in ports]:sys.exit('Порт не выбран')
    info=command(s,'flash_id',show=False)
    if not re.search(r'flash size\s*:\s*4\s*MB',info,re.I):
        sys.exit('Не подтверждён размер 4 МБ. Запись отменена.')
    if input('Вся память платы будет заменена после резервного копирования. Введите FLASH для продолжения > ').strip()!='FLASH':
        sys.exit('Запись отменена')
    name='backup-'+s+'-'+time.strftime('%Y%m%d-%H%M%S')+'.bin'
    if (base/name).exists():sys.exit('Копия уже существует')
    command(s,'read_flash','0','0x400000',name)
    if (base/name).stat().st_size!=4194304:sys.exit('Неполная копия. Запись отменена')
    print('Резервная копия',name)
    command(s,'--after','no_reset','write_flash','0',image.name)
    command(s,'verify_flash','0',image.name)
    print('Проверено. Нажмите RESET и выберите «Найти радио» в приложении.')
if __name__=='__main__': main()
