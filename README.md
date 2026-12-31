# Car Home

Lehký launcher pro Android hlavní jednotku do auta (Nissan Juke 1.5 dCi 2015, jednotka řady QS, Android 14, 1280×720, 4 GB RAM). Čistá Java bez závislostí, APK má stovky kB.

## Obrazovka

- **uprostřed** obří číslo rychlosti (z CANu kalibrovaná podle GPS, jinak GPS) s tenkým pruhem, který se s rychlostí rozsvěcuje ze žluté přes oranžovou do červené; pod ním žlutá karta s přehrávaným médiem (rádio, YouTube Music, Spotify, Bluetooth…), obalem alba a tlačítky předchozí / play-pause / další
- **vlevo** až 5 připnutých aplikací a žlutý čtverec všech aplikací (podržením aplikace v seznamu ji připnete nebo odepnete; pořadí se mění podržením žlutého tlačítka všech aplikací, u ikon se objeví šipky, ✓ režim ukončí)
- **vpravo** hodiny, datum, počasí a teplota z [Open-Meteo](https://open-meteo.com/) (podle GPS, bez API klíče)
- styl podle Juke: černá, syté žluté plochy a dva žluté „bumerangové“ pruhy s černými proužky

## Paměť

Jakmile jiná aplikace zabere obrazovku (mapy, YouTube Music…), launcher uvolní bitmapu pozadí, ikony, GPS i časovač počasí. Zůstane jen webový server a sledování médií (pár kB).

## Jas den / noc

Jas celé jednotky (i map ve fullscreenu) řídí třída `Brightness`, běží dokud žije proces, ne jen když je vidět launcher. V režimu **Auto** platí nejtmavší z:

- **výška slunce** nad obzorem podle polohy z GPS (nebo uložené polohy): plynulý přechod od −6° (noc) do +6° (den), tedy zhruba hodinu kolem soumraku a svítání
- **noční režim jednotky**, který většina jednotek přepíná s rozsvícením světel (vodič osvětlení)
- `CarData.headlights`, které nastaví čtečka CAN, až bude

Režim **Den** a **Noc** vše přepíše; volí se na webu spolu s minimálním jasem v noci (výchozí 15 %). Systémový jas lze měnit až po povolení „Změna nastavení systému“ (odkaz je v seznamu aplikací); bez něj se ztmaví jen launcher.

## Povolení na jednotce

1. **Přístup k oznámením** pro Car Home (jinak Android nevydá název skladby): klepněte na kartu média na domovské obrazovce.
2. **Poloha** pro GPS rychlost a počasí (vyžádá se při prvním spuštění).
3. **Instalace neznámých aplikací** pro Car Home (jen pro aktualizace z webu): odkaz je v seznamu aplikací.
4. Nastavit Car Home jako výchozí domovskou aplikaci.

## Ovládání přes Wi-Fi

Adresa je IP jednotky v síti (zjistíte ji v nastavení Wi-Fi jednotky nebo v routeru), port 8080, např. `http://192.168.1.20:8080`. Stránka ovládá média, spouští aplikace, nastavuje polohu pro počasí a jas a aktualizuje aplikaci. Bez přihlášení: kdo je ve stejné Wi-Fi, může jednotku ovládat, proto ji nepouštějte do cizích sítí. Rozhraní `/api/*` přesto odmítne požadavky, které by mohla podstrčit webová stránka otevřená v telefonu (vyžaduje hlavičku `X-Car-Home` a adresu s IP číslem). Instalace aplikace vždy čeká na potvrzení na displeji a přijme jen APK podepsané stejným klíčem.

## Data z auta (CAN)

Na K706 ukazuje Car Home napájecí napětí vedle Wi-Fi. Rychlost bere primárně z CANBUSu, přepočtenou koeficientem naučeným z GPS (auto ukazuje víc, než jede). Dokud se koeficient nenaučí, zobrazuje GPS. [Dokumentace CANBUS pro K706 a Nissan Juke](docs/k706-canbus.md) popisuje ověřené zdroje, formát dat a nastavení sdílení rychlosti.

## Vestavěné FM rádio

[Dokumentace FM rádia na K706](docs/k706-fm-radio.md) popisuje čtení frekvence a názvu stanice, příkazy ladění a odkazuje na referenční APK z jednotky.

## Build a vydání

Push do `main` spustí `.github/workflows/release.yml`, pokud obsahuje i jiné soubory než Markdown. Workflow sestaví podepsané APK, nastaví `versionCode` na číslo běhu a zveřejní ho v [Releases](https://github.com/pkejval/car-home/releases) jako `car-home-<versionCode>.apk`. Aplikace se aktualizuje z webového ovládání („Aktualizovat z GitHubu“) nebo nahráním APK. Stejně jako u tv-kiosek musí mít repozitář secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`; aktualizace se nainstaluje jen přes APK podepsané stejným klíčem.

Lokální ladění: JDK 17+, Android SDK (platforma 36) a Gradle 9.3.1, `gradle assembleDebug`, potom `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

## Automatické aktualizace

Launcher si sám kontroluje GitHub Releases zhruba po 6 hodinách (systémová úloha, běží jen když je síť, jinak nestojí nic). Novější verzi stáhne a nainstaluje; po povolení „instalace z neznámých zdrojů“ pro Car Home. První aktualizaci je nutné potvrdit na displeji, od Androidu 12 další už systém potvrzení nevyžaduje, protože Car Home je instalátorem sám sebe.
