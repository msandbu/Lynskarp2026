# IR Fjernkontroll

Enkel universalfjernkontroll for Android. Ingen innlogging, ingen reklame, ingen nettilgang.
Laget for billige USB-C IR-sendere (f.eks. «Type C USB Infrared Transmitter Adapter»), men bruker også innebygd IR om telefonen har det.

## Installere
1. Last ned `IR-Fjernkontroll.apk` på telefonen.
2. Åpne filen og tillat «installer ukjente apper» når du blir spurt.
3. Sett i dongelen og åpne appen.

## Bruk
- **TV-merke**: velg merke. Da virker knappene direkte.
- **Finn merket mitt**: appen sender Av/På for ett merke om gangen. Trykk STOPP når TV-en reagerer.
- **Egne koder**: for alt annet (varmepumpe, TV-boks, høyttaler …). Lim inn en Pronto Hex-kode, eller NEC/Samsung/Sony-adresse og -kommando, og lagre den som egen knapp.
- **Innstillinger → Signalform**: virker ikke dongelen? Prøv 1 → 2 → 3 → 4.
- **Test**: dongelen lyser i 2 sekunder. Se på den gjennom et mobilkamera, for IR-lys er usynlig for øyet.
- **Dongel-info**: viser USB-ID (VID/PID) og om dongelen er lydbasert.

## Bygge selv
```
sudo apt install android-sdk android-sdk-platform-23 apksigner
./build.sh
```
