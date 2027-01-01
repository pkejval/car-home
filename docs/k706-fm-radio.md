# Vestavěné FM rádio na K706

[Referenční APK](../reference/k706/QF_FMRadioExt.apk) pochází ze systémového oddílu testované jednotky K706. Leží mimo zdrojové soubory Android aplikace. Integrace s Car Home má používat FM aplikaci, kterou už firmware obsahuje.

| Položka | Hodnota |
| --- | --- |
| Balíček | `com.android.fmradio.ext` |
| Aktivita | `com.android.fmradio.FmMainActivity` |
| Cesta v jednotce | `/system/priv-app/QF_FMRadioExt/QF_FMRadioExt.apk` |
| SHA-256 | `5490239328423ef4010ce62bf63132eed3b1dc65644b19a2eab5d7d121cc9791` |
| MediaSession | `FmRadioApp` |

## Čtení stavu

FM aplikace vysílá broadcast `com.qf.radio.update_action`. Jeho vysílání bylo vidět v historii broadcastů na jednotce. Níže uvedená pole vycházejí z metody `FmMainActivity.sendFmInfo()`. Při ověření mělo rádio uloženou stanici `9340`, tedy **93,40 MHz** v pásmu FM.

| Extra | Typ | Význam |
| --- | --- | --- |
| `com.qf.radio.update_action_key` | `String` | Frekvence zformátovaná FM aplikací |
| `com.qf.radio.update_action_freq_key` | `int` | Frekvence FM ve setinách MHz |
| `com.qf.radio.update_action_name_key` | `String` | Název stanice, pokud ho aplikace má |
| `com.qf.radio.update_action_band_key` | `int` | Pásmo. Při přímém ladění volí aplikace kód `0` pro FM a `3` pro AM. |
| `com.qf.radio.update_action_preset_key` | `int` | Index předvolby |
| `com.qf.radio.update_action_searching_key` | `boolean` | Probíhá vyhledávání stanice |

Car Home už přes `MediaWatcher` sleduje aktivní Android MediaSession. Na jednotce byla FM session aktivní a hlásila přehrávání. Její metadata byla `null`, takže název a frekvenci je potřeba doplnit z broadcastu. V kartě médií údaje zobrazuj pouze pro aktivní zdroj `com.android.fmradio.ext`. Pokud název chybí, zobraz frekvenci.

## Příkazy FM aplikace

Akce v tabulce zpracovává dynamický přijímač v `FmMainActivity`. Aktivita ho registruje při vytvoření a odregistruje při zničení. Příkazy z Car Home ještě vyžadují test při přepnutí z FM aplikace tlačítkem Domů i po jejím ukončení.

| Akce | Význam |
| --- | --- |
| `/customize/radio/pre`, `/customize/radio/next` | Předchozí nebo další stanice podle logiky vestavěné aplikace |
| `/customize/radio/seek_up`, `/customize/radio/seek_down` | Vyhledání stanice směrem nahoru nebo dolů |
| `ailit.set.radio.frequency` | Přímé naladění. Pro FM pošli `band` typu `String` s hodnotou `fm` a `freq` typu `float` v MHz, například `93.4`. |

Příkazy omez na balíček `com.android.fmradio.ext`. Pokud FM aktivita neběží, otevři její běžnou spouštěcí aktivitu. Služba `FmService` a poskytovatel `com.android.fmradio.ext` mají v manifestu `exported=false`. MediaSession přeposílá události tlačítek médií do vlastního posluchače. Účinek volání `MediaController.skipToNext()` a `skipToPrevious()` vyžaduje ověření.

## Ověření při integraci

1. Poslouchej `com.qf.radio.update_action`, v FM aplikaci přelaď a porovnej frekvenci, název a předvolbu v obou aplikacích.
2. Ověř přeladění z běžného procesu Car Home bez rootu. Pro přímo zadanou frekvenci ověř rozsah podle regionu rádia.
3. Ověř, že karta reaguje na zastavení rádia a na přepnutí na jiný zdroj, například Bluetooth. Po ukončení FM aktivity ověř její opětovné spuštění.

Pro kontrolu z ADB použij adresu z `adb devices`. Na tomto K706 běží ADB přes Wi-Fi na portu `9876`.

```sh
RADIO='IP_RADIA:9876'
adb -s "$RADIO" shell pm path com.android.fmradio.ext
adb -s "$RADIO" shell dumpsys media_session
adb -s "$RADIO" shell dumpsys activity broadcasts | grep -F 'com.qf.radio.update_action'
```

## Proč Car Home nemá vlastní rádio

Car Home měl vlastní obrazovku, která ladila tuner přes `mcu_service`. Na jednotce naladila, ale nehrála. FM aplikace běží jako `android.uid.system`, je podepsaná klíčem výrobce a zvuk pouští s oprávněním `MODIFY_AUDIO_ROUTING`, které běžná aplikace nedostane. Neověřené zůstalo, zda zvuk na tuner nepřepíná i samo MCU. Kód je v historii gitu (commit `8de3176`). Tlačítko rádia v Car Home otevírá FM aplikaci.
