# BåtRadar – AIS-kart, radar og VHF-radio med RTL-SDR på Android

Android-app som bruker en **RTL-SDR Blog V3** (eller annen RTL2832U-pinne) koblet til mobilen
for å **se båter** (AIS) på kart og radarskjerm, og **lytte på maritim VHF** (kanal 16 m.fl.).

**Last ned:** [`BaatRadar.apk`](BaatRadar.apk)

## Funksjoner
- **Kart** (OpenStreetMap) med alle båter, fargekodet etter type, med retning, fartsvektor, spor og navn.
- **Radar**: nord-opp-radarskjerm med deg i sentrum, sveip, avstandsringer (0,5–64 nm) og 6-minutters fartsvektorer.
- **Liste** over alle båter med søk, sortert etter avstand. Trykk for detaljer (navn, kallesignal, IMO,
  type, flagg, fart, kurs, destinasjon, størrelse, dypgang, avstand/retning) og lenke til MarineTraffic.
- **Radio**: lytt på maritim VHF (kanal 16, 6, 8, 10, 12, 13, 14, 9, 11, 67–77 …) eller valgfri frekvens,
  med squelch, lydstyrke og **skanning** som stopper når noen snakker.
- **Nødvarsel**: varsler og blinker ved AIS-SART, MOB og EPIRB.
- **NMEA over UDP**: send !AIVDM videre til OpenCPN, Navionics eller andre apper.
- Støtter også **rtl_tcp over nettverk**, f.eks. en Raspberry Pi med antenne på taket.
- Dekoder AIS-meldingstypene 1, 2, 3, 4, 5, 9, 18, 19, 21, 24 og 27 på begge kanaler (161,975 og 162,025 MHz) samtidig.

## Slik bruker du den
1. Installer `BaatRadar.apk`. Du må tillate «Installer ukjente apper» for nettleseren eller filbehandleren.
2. Installer den gratis appen **«Rtl-sdr driver»** (Martin Marinov) fra Google Play. Den håndterer USB-tilgangen.
3. Koble RTL-SDR V3 til mobilen med en **USB OTG-adapter**.
4. Åpne BåtRadar, trykk **▶ Start** og godta USB-tilgang.
5. Antenne: bruk dipolen fra RTL-SDR-settet, loddrett, ca. **46 cm per arm**. Sett den så høyt som mulig.

**Tips:** Får du få meldinger, prøv en annen forsterkning (gain) under *Innst.*. 40–50 dB passer ofte.
Én SDR kan bare gjøre én ting om gangen: når du lytter på radio, er AIS satt på pause.

## Bygge selv
Krever Ubuntu/Debian med `android-sdk-platform-23 android-sdk-build-tools dalvik-exchange openjdk`:
```
./build.sh
```
Selvtest av AIS-dekoderen og FM-demodulatoren (syntetiske signaler):
```
javac -d /tmp/t app/src/no/baatradar/{SampleSink,Dsp,DecimFir,HdlcDecoder,AisDemodulator,AisParser,Vessel,VesselStore,NmeaEncoder,ShipInfo,NfmDemodulator,MarineChannels}.java test/AisSelfTest.java
java -cp /tmp/t no.baatradar.AisSelfTest
```
`baatradar.keystore` (passord `baatradar`) er en privat signeringsnøkkel. Den ligger i repoet slik at oppdateringer
kan installeres oppå forrige versjon.

## Juridisk
Det er lov å lytte på maritim VHF og AIS, men innholdet i samtaler er underlagt taushetsplikt (ekomloven).
Appen sender ingenting på radio. Kartdata © OpenStreetMap-bidragsytere.
