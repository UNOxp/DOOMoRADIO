# Запускайте через F5 отдельно от приёмника, на ESP32-C3.
# Проверяет доступность модулей, OLED и обеих клавиш, ничего не прошивает.
import sys, time, bluetooth
from machine import I2C, Pin, I2S
print(sys.implementation)
bus = I2C(0,sda=Pin(4),scl=Pin(5),freq=400000)
devices=bus.scan()
print('I2C', [hex(a) for a in devices])
print('OLED', 'OK' if 60 in devices or 61 in devices else 'check 3V3/GND/SDA4/SCL5')
left=Pin(0, Pin.IN,Pin.PULL_UP)
right=Pin(1, Pin.IN,Pin.PULL_UP)
print('Press both keys in turn. 1 = pressed, 0 = released')
last=None
for _ in range(300):
    state=(1-left.value(),1-right.value())
    if last!=state:
        print('L',state[0],'R',state[1])
        last=state
    time.sleep_ms(50)
print('Done')
