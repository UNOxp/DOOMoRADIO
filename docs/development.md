# Сборка из исходников

[К проекту](../README.md) · [Установка через Thonny](../firmware/thonny/README.md)

## Android

Java, стандартный Android SDK, локальный интерфейс HTML/CSS/JS в WebView. Радио, микрофон и BLE обрабатывает служба Radio. Интерфейс читает только встроенные файлы APK. Код не зависит от внешних папок с макетами или от сети при отрисовке.

Для сборки на Windows установите JDK 17, Android SDK Platform 35 и Build Tools 35.0.0. Укажите JAVA_HOME и ANDROID_HOME. Запускайте команды из корня проекта.

```powershell
.\tools\android.ps1
```

При первой сборке keytool запросит пароль локального хранилища ключей. Ключ остаётся в .build и не публикуется. Для своего ключа передайте параметр -Keys. Скрипт собирает downloads/KOMPROM-v03.apk, выравнивает его и проверяет подпись. На телефоне нельзя обновить установленное приложение сборкой с другим ключом. При смене ключа перед переустановкой сохраните адрес своего потока.

Основные файлы - [Main.java](../android/Main.java), [Radio.java](../android/Radio.java), [обработка звука](../android/Signal.java), [источники](../android/AudioSource.java), [каталог](../android/Catalog.java), [интерфейс](../android/assets/app.js), [переводы](../android/assets/i18n.js). Числа в каталоге задают порядок станций для каждого языка. При добавлении станции согласуйте ID, адрес, подпись и имя в уведомлении.

## MicroPython

Исходники в firmware/src. Самостоятельный скрипт для Thonny генерируется заново следующей командой. Для сборки подойдёт Python 3.12.

```powershell
python tools/thonny.py
```

Для полного образа скачайте [официальный ESP32_GENERIC_C3 1.27.0](https://micropython.org/resources/firmware/ESP32_GENERIC_C3-20251209-v1.27.0.bin) в .build. Создайте эту папку, если собираете только прошивку. Скрипт сверяет базовый образ с ожидаемым SHA-256 и размещает три модуля в LittleFS с адреса 0x200000. Используйте Python без параметра -O.

```powershell
python -m pip install littlefs-python==0.19.2
python tools/pack.py .build/ESP32_GENERIC_C3-20251209-v1.27.0.bin .build/radio.bin
```

В готовом BIN раздел LittleFS содержит три отдельных модуля. В Thonny используется один файл, собранный из тех же исходников. После замены готовых файлов обновите downloads/SHA256.txt. Скрипт flash.py читает хеш BIN из первой строки.

## Проверки без платы

```powershell
New-Item -ItemType Directory -Force .build/tests
javac -encoding UTF-8 --release 8 -d .build/tests android/Signal.java android/Midi.java tests/TestMidi.java android/Catalog.java tests/TestSignal.java tests/TestCatalog.java
java -cp .build/tests ru.komprom.radio.TestCatalog
java -cp .build/tests ru.komprom.radio.TestMidi
java -cp .build/tests ru.komprom.radio.TestSignal .build/packets.bin
python tests/verify.py .build/packets.bin
python tests/verify.py .build/packets.bin --standalone
```

[Синтезатор MIDI](../android/Midi.java) проверяется на тестовом тоне, смене темпа и уровнях 0, 65, 100 и 1000 %. Проверяются переходы по станциям в обе стороны, собственный поток, шесть входных частот, преобразование 48 000 отсчётов, сбои и восстановление очереди, дисплей, короткое и длинное нажатие. Периферия в тестах моделируется.

## Протокол

UUID сервиса aa8d1000-3730-4fb0-929a-2cba0ae7cf44. У характеристик передачи звука и уведомлений первые группы aa8d1001 и aa8d1002 соответственно. Требуется ATT MTU не менее 167.

Телефон передаёт по 50 пакетов в секунду через Write Without Response. В кадре 164 байта. Первые четыре - маркер 254, номер 0..252, ID источника и уровень 0..100. Далее идут 160 моноотсчётов со значениями 0..64. Обратное уведомление содержит команду, размер очереди, счётчик её опустошений и пропущенные пакеты.

Приёмник начинает воспроизведение после накопления шести кадров. Сериализатор I²S выдаёт 64 бита на отсчёт, четыре периода ШИМ. Частота передачи битов 512 кГц, несущая 32 кГц. Базовый буфер рассчитан на 120 мс. Фактическая сквозная задержка не измерялась.

[Android BLE](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions) · [Локальные ресурсы WebView](https://developer.android.com/develop/ui/views/layout/webapps/load-local-content) · [MicroPython Bluetooth](https://docs.micropython.org/en/latest/library/bluetooth.html) · [I²S](https://github.com/micropython/micropython/blob/v1.27.0/ports/esp32/machine_i2s.c)
