# Oprogramowanie licznika

[English](README.md)

- `core/` – cała logika i wygląd licznika (C++), wspólne dla urządzenia i symulatora
- `firmware/` – obsługa sprzętu, PlatformIO, XIAO ESP32-S3 Plus
- `simulator/` – ten sam program na komputerze: `simulator/run.sh`, potem http://localhost:8090. Przyciski na stronie wywołują zdarzenia (podjazd, picie, jedzenie, skręt, rekord i inne), a licznik je pokazuje
- `android/` – aplikacja Wattever; `shared/` to część bez Androida (mapy, GPX, FIT, Strava, protokół)
- `release/` – `wattever.apk` i pliki firmware
- `PROTOCOL.pl.md` – ramki Bluetooth i formaty plików

## Instalacja
1. **Telefon:** skopiuj `release/wattever.apk` i otwórz. Budowanie: `cd android && ./gradlew :app:assembleRelease` (wersja debug przewija się wyraźnie wolniej). Podpis deweloperski.
2. **Licznik:** otwórz `firmware/` w VS Code z PlatformIO i wybierz Upload. Karta microSD musi mieć FAT32.
3. **Parowanie:** w aplikacji zakładka „Licznik” → „Połącz licznik”, potem przepisz kod z ekranu licznika.
4. **Strava:** strava.com/settings/api → utwórz aplikację, Authorization Callback Domain: `localhost`. Client ID i Secret wpisz w telefonie.

## Przyciski
| | krótko | długo |
|---|---|---|
| lewy | poprzedni ekran | nowe okrążenie |
| środkowy | start (najpierw wybór trasy) / pauza | menu; przy wyborze trasy cofa |
| prawy | następny ekran | mapa; na mapie skala |

W menu pierwsza pozycja to „Powrót”.
W pauzie: lewy pyta o zakończenie (prawy potwierdza i zapisuje, lewy wraca), środkowy wznawia, prawy otwiera menu.

## Język
Polski lub angielski. W aplikacji: zakładka „Licznik” → „Język / Language” (zmienia też licznik). W liczniku: menu → „Język / Language” (zmienia tylko licznik). Nowy napis w kodzie: `tr("po polsku", "in English")`.

## Testy
- `simulator/build.sh`, potem `simulator/test.sh KATALOG` (w katalogu `route.bmr` i `maps/`, np. kopia `example/`)
- `cd android && SYM=../simulator/wattever-sim SYM_DANE=../example ./gradlew :shared:test` (ścieżki najlepiej bezwzględne)
- Bez telefonu: `./gradlew :shared:run --args="gpx plik.gpx KATALOG_KARTY"`

## Ograniczenia
- Moc i kalorie są szacowane z prędkości, nachylenia i wagi, bez wiatru. Moc nie trafia do pliku FIT.
- Temperaturę mierzy czujnik w obudowie, więc bywa zawyżona.
- Garmin: klucz osobisty nie pozwala wysyłać jazd, dlatego plik FIT importuje się ręcznie.
- Tętno z zegarka tylko przez Bluetooth; ESP32 nie obsługuje ANT+.

Mapy © autorzy OpenStreetMap (ODbL), dla licznika pobierane przez Overpass API (overpass.private.coffee), do podglądu z OpenFreeMap (© OpenMapTiles). Trasa przykładowa: BRouter. Czcionki: Barlow i Gabarito (OFL).

## Nowe w 1.4 (aplikacja) i 1.1 (licznik)
Licznik: powrót do startu po śladzie, ekran podjazdu włączany sam, wyścig z własnym rekordem trasy, woda, sklepy i serwisy z mapy, strefy tętna, przypomnienia o piciu i jedzeniu.
Aplikacja: rysowanie trasy po drogach, nawierzchnia, pogoda, szacowany czas z własnych jazd, statystyki, serwis roweru, aktualizacja licznika przez Bluetooth.
- Program licznika jest w aplikacji: po zbudowaniu firmware skopiuj `firmware.bin` do `android/app/src/main/assets/`. Wersję podnosi się w `FW_MARK` (`core/src/app.cpp`).
- Pogoda, wiatr i wysokości tras tworzonych w aplikacji: Open-Meteo.com (bez klucza, tylko użytek niekomercyjny). Dostaje przybliżony przebieg trasy albo jej start.
- Wyszukiwarka miejscowości: photon.komoot.io (dane OpenStreetMap), a gdy nie odpowiada, Open-Meteo. Dostają wpisaną nazwę; gdy nosi ją wiele miejsc, Photon dostaje też położenie mapy zaokrąglone do ok. 10 km. Photon blokuje częste zapytania, więc aplikacja pyta dopiero po naciśnięciu lupy, a nie w trakcie pisania.
- Jedzenie przy trasie: z tych samych kafelków z14 OpenFreeMap co drogi (`Places.kt`), do 300 m od trasy.
- Układanie tras: `android/shared/.../RouteBuilder.kt` (szukanie) i `TileRoads.kt` (sieć dróg z kafelków OpenFreeMap). Kafelki nie mówią, które drogi się łączą, więc skrzyżowania wynikają z geometrii. Brakujące kilometry trafiają na długie odcinki, nigdy między przystanki leżące obok siebie.
- Test na prawdziwych serwerach: `NAPRAWDE=/katalog ./gradlew :shared:test`.

## Nowe w 1.5 (aplikacja) i 1.2 (licznik)
- Objazd: około 10 s po zjechaniu z trasy licznik sam szuka drogi, która łączy się z nią dalej. Bez telefonu i internetu. Gdy znów skręcisz inaczej, liczy od nowa. Omija drogi z zakazem dla rowerów i jedzie zgodnie z kierunkiem ulic jednokierunkowych.
- Do wody, sklepu i serwisu prowadzi drogami. Gdy na mapie nie ma drogi, pokazuje kierunek w linii prostej.
- Działa tylko tam, gdzie na karcie jest mapa. Mapy sprzed tej wersji nie mają sieci dróg, więc trasę i okolicę trzeba wysłać na licznik jeszcze raz.
- Kod: `core/src/nav.cpp` (szukanie), `android/shared/.../RoadNetwork.kt` (dane w kafelkach), opis w `PROTOCOL.pl.md`.
