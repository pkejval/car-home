# Data z vozidla na K706

Dokumentace vychází z měření přes ADB na konkrétním rádiu a z analýzy jeho systémových APK. Platí pro níže uvedený profil. Dostupnost jednotlivých hodnot závisí na výbavě auta, dekodéru a jeho firmwaru.

## Ověřená konfigurace

| Položka | Hodnota |
| --- | --- |
| Rádio | K706 |
| MCU | `QF03.V01.01.20230315.011021` |
| Nastavený profil | `[Nissan] - [Juke] - [10-14]` |
| Protokol profilu podle konfigurace APK | Raise 2E, `canprovider_raise_2e` |
| Verze připojeného dekodéru | `V1.02.002BYPM` |
| CAN služba | `com.qf.vehicle/.service.VehicleService` z `QF_Canbus.apk`, verze `V1.5-230303.1100` |

Při kontrole byl dekodér aktivní a odpovídal na sériové lince. V zachyceném výřezu logu se objevila odpověď s verzí a krátká zpráva typu `0x14` s payloadem `00`, jejíž význam nebyl ověřen. Telemetrii v tabulce níže se při tomto měření nepodařilo zachytit za provozu auta. Příznaky `KeyGotSpeedDataFromCanbox`, `KeyGotOutTempDataFromCanbox` a `KeyGotAngleDataFromCanbox` měly všechny hodnotu `0`.

## Hodnoty ověřené na rádiu

Tyto údaje poskytuje firmware jednotky přes MCU nebo vlastní systémové rozhraní. Přímý původ na CAN sběrnici auta nebyl ověřen.

| Hodnota | Zdroj | Ověřeno přes ADB | Použití |
| --- | --- | --- | --- |
| Napájecí napětí rádia | Systémová vlastnost `sys.qf.update_battery_power`. Androidový broadcast `com.qf.action.update_battery_power` signalizuje aktualizaci a samotnou hodnotu v extra nenese. | `116`. SystemUI násobí hodnotu `0.1`, tedy **11,6 V**. Běžné Android rozhraní baterie hlásilo `0`. | `CarData.voltage`, zobrazuje `StatusView`. |
| Stav světel | Systémová vlastnost `sys.qf.vehicle.headlight_state`. | `false` | `CarData.headlights` pro noční ztlumení v `Brightness`. |
| Ruční brzda | `Settings.Global`, klíč `qf.vehilce.handbrake`. Překlep je součástí názvu. | `1` | Stavová ikona po ověření změny signálu v autě. |
| Zpátečka | Systémová vlastnost `sys.qf.backcar_state`. | `false` | Stavový údaj. Změnu při zařazení zpátečky je třeba ověřit. |

Dočasná testovací aplikace s běžnými oprávněními na tomto K706 pomocí `getprop` načetla a vykreslila 11,6 V. Car Home čte napětí při otevření a po oznámení změny. U jiných konfigurací ověř dostupnost vlastností z běžného procesu aplikace. Když není k dispozici hodnota QF, stavový řádek použije platné napětí z Android rozhraní baterie.

## Vstupní zprávy, které zná parser Raise pro Juke

Tabulka používá typy **přijímaných zpráv mezi dekodérem a rádiem**. Jde o číslování protokolu Raise 2E. Vycházejí z tříd `NissanDataDefine.Handle` a `NissanDataParser` v balíčku `com.qf.vehicle.band.nissan.parse.rzc`. Podpora ve firmwaru sama o sobě nepotvrzuje, že daný údaj dekodér na tomto autě posílá.

| Typ | Údaje z parseru | Kam v launcheru |
| --- | --- | --- |
| `0x6A` | Okamžitá rychlost, `CarbodyState.mInstantanSpeed` | Hlavní rychloměr |
| `0x68` | Otáčky motoru, `CarbodyState.mEngineSpeed` | Doplňková hodnota v ot/min |
| `0x27` | Dvě hodnoty vzdálenosti, `mDrivingMileage1` a `mCanDriverMileage1` | Ujetá vzdálenost a dojezd po potvrzení významu a měřítka podle přístrojovky |
| `0x28` | Čtyři dveře, kufr a kapota | Jedna ikona nebo krátké upozornění |
| `0x21` | Venkovní teplota, nastavená teplota vlevo a vpravo, ventilátor, směr proudění, A/C, automatika, recirkulace, dual, odmlžování skel | Venkovní teplota a stav klimatizace |
| `0x22`, `0x23` | Zadní a přední parkovací senzory. Parser vrací úrovně pro jednotlivé senzory. | Zobrazení úrovní po ověření pořadí a rozsahu |
| `0x29` | Úhel volantu | Volitelný stav po ověření znaménka a jednotky |
| `0x92` | Tlak a teplota všech čtyř kol, včetně pole pro jednotku tlaku | TPMS po zachycení živých dat |
| `0x20`, `0x40` | Tlačítka a příkazy z volantu | Události pro ovládání launcheru |
| `0x03`–`0x0A`, `0x10`, `0x93` | Stav originálního rádia, přehrávače, hlasitost a audio nastavení | Doplňkové informace podle výbavy |
| `0x95` | Vybraná nastavení auta, např. světla, zamykání a asistenty podle výbavy | Případná diagnostická obrazovka |
| `0x30` | Verze CAN dekodéru | Diagnostika |

V tomto parseru jsem nenašel teplotu chladicí kapaliny, množství paliva ani aktuální zařazený stupeň. Venkovní teplota pochází ze zprávy klimatizace. Zpátečka výše je samostatný stav jednotky.

### Detaily pro čtení payloadu Raise 2E

- Rychlost a otáčky čte parser z prvních dvou bajtů payloadu jako neznaménkovou hodnotu little-endian. Výpočet je `u8(payload[0]) + 256 * u8(payload[1])`. Měřítko zkontroluj proti přístrojovce.
- U typu `0x27` čte parser do `mDrivingMileage1` tři bajty od indexu 1. Do `mCanDriverMileage1` čte dva bajty od indexu 4, násobí hodnotu `0.1` a pak ji ořízne na celé číslo. Význam obou hodnot ověř v autě.
- U typu `0x29` určuje horní bit prvního bajtu směr. Parser vydělí výsledek deseti a omezí ho na −540 až +540. Směr ověř otočením volantu na obě strany.
- Parser používá společnou instanci `CarbodyState` pro několik typů zpráv. Při čtení surových rámců aktualizuj časovou značku jen pro hodnotu přenesenou v daném rámci. Nový vzorek otáček nepotvrzuje stáří poslední rychlosti.

## Jak data připojit do Car Home

### Rychlost v launcheru

Car Home na profilu Juke 2010–2014 poslouchá systémový broadcast `com.qf.vehicle.action.DATA_SHARE`. V poli `extra_DATA_SHARE` očekává záznam o délce 79 bajtů s hlavičkou `2e 02`. Rychlost je neznaménkové big-endian číslo na indexech 7 a 8. Jde o formát broadcastu QF, zatímco původní zpráva Raise `0x6A` používá little-endian. Přijímač vyžaduje, aby odesílatel měl systémové oprávnění `WRITE_SECURE_SETTINGS`.

Firmware vysílá údaje o karoserii, pokud má některý z balíčků v globálním seznamu `KeyAllPackages` aktivní volbu `<balíček>KeyShareCarbodyState`. Na jednotce byl v seznamu `com.qf.backcar`, jehož sdílení rychlosti nebylo zapnuté. Pro Car Home přidej do čárkami odděleného seznamu `cz.carhome` a nastav globální klíč `cz.carhomeKeyShareCarbodyState` na `1`. Zachovej ostatní položky seznamu. Provádí se jednorázově přes ADB, protože běžný launcher nemá oprávnění měnit `Settings.Global`. Postup pro agenta je v [agent-povoleni-rychlosti.md](agent-povoleni-rychlosti.md). Jakmile firmware potvrdí příjem rychlosti nebo dalších jízdních údajů z CAN dekodéru, nastaví `KeyGotSpeedDataFromCanbox`; launcher tento příznak kontroluje.

Kalibrace používá medián 15 dvojic `GPS / CAN` z ustálené jízdy nad 20 km/h. Přijímá jen GPS fixy s deklarovanou přesností rychlosti do 1 m/s a páruje je s CAN hodnotou v časovém odstupu nejvýše 750 ms. Naučený faktor se uloží. Po kalibraci má přednost čerstvá přepočtená CAN hodnota a GPS je záloha. Před kalibrací se zobrazuje GPS a bez ní surová hodnota z auta. Hodnota `vehicleSpeedCorrectionPercent` v `/api/state` je procento, které launcher přičítá k rychlosti z auta. `vehicleSpeed` obsahuje poslední čerstvou hodnotu z auta v km/h.

### Ostatní zdroje a ověřování

1. **Ověř světla.** Car Home čte `sys.qf.vehicle.headlight_state` každých 5 s a v režimu AUTO ztlumí jas. V autě zkontroluj, že po rozsvícení je v `/api/state` `headlights` rovno `true`.
2. **Ověř přístup k Binder službě.** Zkus explicitní `bindService` na `com.qf.vehicle/.service.VehicleService` s akcí `com.qf.vehicle.service.ACTION_CAN_SERVICE`. Manifest službu exportuje. Přístup z běžné aplikace a konkrétní Binder rozhraní ověř na jednotce. Na této jednotce má `Settings.Global.KeyRemoteDemandType` hodnotu `0`, pro kterou analyzovaný firmware vybírá `AidlFeature4App`. Hodnota `1` vybírá `AidlFeature4Sys`. Firmware obsahuje `ICanBusServiceFeature` a `ICanBusServiceCallback` s metodami `onGetPackedData(byte[])` a `onGetSrcData(byte[])`. K registraci obsahuje mimo jiné `addCarbodyStateCallBack`, `addDoorWindowCallBack`, `addAcStateCallBack`, `addRadarStateCallBack`, `addSWCAngleCallBack` a `addCanbusRawDataCallBack`. Při integraci použij přesné rozhraní a formát payloadu z odpovídající verze firmwaru. Ověř také, zda raw callback vrací rámce Raise nebo payload obalený protokolem QF.
3. **Zachyť reálné změny.** Při stání postupně otevři dveře a kufr, přepni světla a změň nastavení klimatizace. Rychlost, otáčky a vzdálenost porovnej se současným údajem přístrojovky. Zachyť počáteční stav i změny. U TPMS ověř jednotku, naplnění všech čtyř kol a chování při výpadku senzoru.
4. **Mapuj potvrzené údaje do aplikace.** Pro rychlost vedle stávající GPS udržuj samostatnou CAN hodnotu a její čas přijetí. Zobraz čerstvý CAN vzorek před GPS a při výpadku přejdi zpět na GPS. Současný `CarData.speed()` používá limit stáří 5 sekund. Ostatní položky dávej do `CarData.extras` až po prvním platném vzorku a používej odpovídající jednotky.
5. **Obnov odběr po odpojení.** Zachyť zánik Binder spojení, zneplatni jeho živé hodnoty a po novém připojení znovu registruj callbacky.

## Příkazy pro ověření

Použij sériové označení z `adb devices`. Na tomto rádiu má formát `IP_RADIA:9876`.

```sh
RADIO='IP_RADIA:9876'
adb -s "$RADIO" shell settings get system can_current_car_mode
adb -s "$RADIO" shell settings get system can_box_version
adb -s "$RADIO" shell settings get system KeyGotSpeedDataFromCanbox
adb -s "$RADIO" shell settings get system KeyGotOutTempDataFromCanbox
adb -s "$RADIO" shell settings get system KeyGotAngleDataFromCanbox
adb -s "$RADIO" shell getprop sys.qf.update_battery_power
adb -s "$RADIO" shell getprop sys.qf.vehicle.headlight_state
adb -s "$RADIO" shell settings get global qf.vehilce.handbrake
adb -s "$RADIO" shell settings get global KeyRemoteDemandType
adb -s "$RADIO" shell getprop sys.qf.backcar_state
adb -s "$RADIO" shell dumpsys activity services com.qf.vehicle
adb -s "$RADIO" shell logcat -s '[VehicleService]:D'
```

V logu sleduj `readdata` pro příjem. Zachycená odpověď s verzí začínala `2e 30 10`, kde `2e` je začátek rámce, `30` typ a `10` délka payloadu v hex. Jedno čtení může obsahovat více rámců a potvrzení `ff`. Pro provozní sběr dat použij službu firmwaru. Přímé čtení stejného sériového portu může konkurovat běžícímu dekodéru.
