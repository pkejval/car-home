# Pro agenta: povolit Car Home čtení rychlosti z auta

Úkol pro agenta s přístupem k `adb` na počítači ve stejné síti jako jednotka K706. Firmware posílá údaje o voze jen aplikacím, které jsou v globálním seznamu `KeyAllPackages`. Běžná aplikace tam zapsat nemůže, proto se to dělá jednou přes ADB. Podrobnosti jsou v [k706-canbus.md](k706-canbus.md).

## Pravidla

- IP adresu jednotky si vyžádej od uživatele. Neprohledávej síť a adresu neukládej do repozitáře.
- Před každým zápisem uživateli ukaž přesné příkazy i současnou hodnotu a počkej na výslovný souhlas.
- Měň jen dva klíče uvedené níže. Nic nemaž, nevypínej a neinstaluj.
- Stávající položky v `KeyAllPackages` musí zůstat.
- Když se výstup liší od očekávání, nic nezapisuj a zeptej se.

## 1. Připojení a kontrola (jen čtení)

```sh
adb connect IP_JEDNOTKY:9876
adb -s IP_JEDNOTKY:9876 shell pm list packages cz.carhome
adb -s IP_JEDNOTKY:9876 shell settings get global KeyAllPackages
adb -s IP_JEDNOTKY:9876 shell settings get global cz.carhomeKeyShareCarbodyState
```

- Jednotka může při prvním připojení zobrazit dotaz na povolení ladění. Potvrdí ho uživatel.
- `pm list packages` musí vypsat `package:cz.carhome`.
- Současné hodnoty si zapiš do odpovědi, jsou potřeba pro vrácení změn.
- Pokud je `cz.carhome` v seznamu a druhý klíč je `1`, je hotovo. Přejdi na ověření.

## 2. Zápis (po souhlasu)

`STARA_HODNOTA` je výpis `KeyAllPackages` z kroku 1. Připoj k ní `,cz.carhome`. Pokud krok 1 vypsal `null` nebo prázdný řádek, zapiš jen `cz.carhome`. Pokud už tam `cz.carhome` je, první příkaz vynech.

```sh
adb -s IP_JEDNOTKY:9876 shell settings put global KeyAllPackages "'STARA_HODNOTA,cz.carhome'"
adb -s IP_JEDNOTKY:9876 shell settings put global cz.carhomeKeyShareCarbodyState 1
```

Potom obě hodnoty znovu přečti příkazy z kroku 1.

## 3. Ověření

1. Uživatel otevře Car Home (nebo restartuje jednotku) a kousek popojede.
2. Během jízdy spusť `curl -H "X-Car-Home: 1" http://IP_JEDNOTKY:8080/api/state`. Bez hlavičky server odpoví chybou. `vehicleSpeed` má obsahovat rychlost z auta. Spolujezdec nebo agent čte hodnoty, řidič nic neovládá.
3. Po 15 ustálených měřeních nad 20 km/h se vyplní `vehicleSpeedCorrectionPercent`. Od té chvíle má rychloměr jako hlavní zdroj CAN přepočtený podle GPS.

Když `vehicleSpeed` za jízdy zůstane prázdné, restartuj se souhlasem uživatele jednotku a zkus to znovu. Pokud nepomůže ani to, zapiš, co vrací `settings get global KeyGotSpeedDataFromCanbox`, a v `adb logcat` hledej `com.qf.vehicle`. Nic dalšího neměň.

## Sběr dat pro další údaje (jen čtení)

Car Home zatím umí z auta jen rychlost. Ve stejné odpovědi je i `vehicleRecord`, celý 79bajtový záznam v hexu. Rozložení ostatních údajů neznáme. Pro jeho zjištění ulož několik odpovědí a ke každé zapiš, co ukazovala přístrojovka (otáčky, dveře, světla, tlaky v pneumatikách). Záznam chodí jen při otevřené hlavní obrazovce Car Home.

`tunerReports` obsahuje posledních 60 zpráv tuneru (`sekundy od startu` a bajty v hexu), `headlights` stav světel, jak ho Car Home vidí.

## Vrácení změn

Zapiš zpět hodnoty z kroku 1. Klíč, který předtím neexistoval (`null`), smaž:

```sh
adb -s IP_JEDNOTKY:9876 shell settings put global KeyAllPackages "'STARA_HODNOTA'"
adb -s IP_JEDNOTKY:9876 shell settings delete global cz.carhomeKeyShareCarbodyState
```

Na konci se odpoj: `adb disconnect IP_JEDNOTKY:9876`.
