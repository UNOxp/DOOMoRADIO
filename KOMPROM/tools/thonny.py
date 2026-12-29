"""Assemble a standalone MicroPython file for the Thonny editor."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
out=root/'firmware'/'thonny'/'main.py'
out.parent.mkdir(exist_ok=True)
code=['''# КОМПРОМ | ESP32-C3 SuperMini | MicroPython 1.27
# Thonny > MicroPython (ESP32). F5 запускает тест до сброса.
# Для автозапуска сохраните этот файл как /main.py на плате.
# SDA 4, SCL 5, кнопки 0 и 1 на GND, пьезо 10 через цепочку в docs/wiring.md.
# Оставьте GPIO6 и GPIO7 свободными.
# Автосборка из firmware/src. При повторной сборке изменения здесь заменятся.
''']
for name in ['audio.py','screen.py','main.py']:
    source=(root/'firmware'/'src'/name).read_text(encoding='utf8')
    code.append('# --- '+name+' ---')
    code.extend(line for line in source.splitlines() if not line.startswith(('from audio import ','from screen import ')))
    code.append('')
out.write_text('\n'.join(code),encoding='utf8',newline='\n')
print('Standalone Thonny program',out.stat().st_size,'bytes')
