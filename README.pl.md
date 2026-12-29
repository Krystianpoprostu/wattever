<p align="center"><img src="docs/images/pl/banner.png" alt="Wattever: licznik rowerowy z mapą i nawigacją" width="100%"></p>

<p align="center"><a href="README.md">English</a> · Polski</p>

<p align="center">
  <a href="../../releases/latest"><b>Pobierz</b></a> ·
  <a href="docs/Assembly%20guide.pl.pdf"><b>Instrukcja składania</b></a> ·
  <a href="docs/Shopping%20list.pl.pdf"><b>Lista zakupów</b></a> ·
  <a href="software/README.pl.md"><b>Dla programistów</b></a>
</p>

Wattever to licznik na kierownicę z ekranem e-papierowym 3,97", który czytasz w pełnym słońcu. Prowadzi po trasie bez telefonu i internetu, zapisuje jazdę, a aplikacja wysyła ją potem na Stravę. Części kosztują około 345 zł bez dostawy, obudowę drukujesz w 3D.

## Ekrany

<img src="docs/images/pl/screens.png" alt="Cztery ekrany licznika: jazda, mapa, podjazd oraz lista wody i sklepów" width="100%">

Jazda, mapa ze wskazówkami, profil podjazdu oraz najbliższa woda i sklepy. Do tego ekrany z danymi, kompasem i okrążeniami.

## Zjedziesz z trasy? Policzy objazd

<table><tr>
<td width="38%"><img src="docs/images/pl/detour.gif" alt="Animacja: licznik prowadzi objazdem z powrotem na trasę"></td>
<td>

Około 10 sekund po zjechaniu z trasy licznik sam szuka nowej drogi. Najchętniej takiej, która łączy się z trasą dalej, w stronę mety.

- Działa bez telefonu i internetu, na mapie zapisanej w liczniku
- Omija drogi z zakazem dla rowerów i nie prowadzi pod prąd
- Pokazuje strzałki, odległości i nazwy ulic
- Gdy znów skręcisz inaczej, liczy od nowa

Animacja pochodzi z symulatora i prawdziwej mapy Krakowa.

</td></tr></table>

## Co potrafi licznik

| Obszar | Funkcje |
|---|---|
| **Nawigacja** | mapa OpenStreetMap, wskazówki skrętów, objazdy, powrót do startu, droga do wody, sklepu i serwisu |
| **Podjazdy** | profil całej trasy i bieżącego podjazdu, ile zostało do szczytu, nachylenie, tempo wznoszenia |
| **Trening** | tętno ze strefami, kadencja, okrążenia, szacowana moc i kalorie, wyścig z własnym rekordem trasy |
| **Wygoda** | autopauza, przypomnienia o piciu i jedzeniu, polski i angielski, odzyskiwanie jazdy po zaniku zasilania, podsumowanie ostatniej jazdy na uśpionym ekranie |

## Aplikacja na Androida

<img src="docs/images/pl/app.png" alt="Aplikacja Wattever: trasa, ustawianie ekranów licznika i statystyki" width="100%">

- **Trasy:** ze Stravy, z pliku GPX albo narysowane palcem po mapie, z profilem, nawierzchnią i pogodą
- **Układanie tras:** podajesz długość, nawierzchnię i przystanki, a aplikacja układa pętlę albo trasę w jedną stronę; sam wybierasz, czy ruszyć pod wiatr, z wiatrem, czy w ogóle go nie uwzględniać
- **Jedzenie po drodze:** restauracje, kawiarnie i sklepy na mapie i na liście przy każdej trasie; każde z tych miejsc jednym stuknięciem zmienisz w przystanek
- **Wyszukiwarka miejscowości:** trasę zaplanujesz także na drugim końcu Polski
- **Licznik:** dotykasz pola na podglądzie i wybierasz, co ma pokazywać
- **Jazdy:** same trafiają z licznika na telefon i na Stravę, plik FIT możesz też udostępnić
- **Statystyki:** kilometry, rekordy, cel roczny i przypomnienia o serwisie roweru
- **Aktualizacje:** nowy program licznika wgrywasz przez Bluetooth

### Trasa ułożona za Ciebie

Podajesz długość, wybierasz nawierzchnię i naciskasz jeden przycisk. Pętla wraca inną drogą, prowadzi przez przystanki zaznaczone na mapie, a zacząć może pod wiatr albo z wiatrem. Na mapie asfalt to linia ciągła, szuter kreskowana, a drogi gruntowe kropkowana.

<img src="docs/images/pl/route-builder.png" alt="Układanie trasy: ustawienia, asfaltowa pętla wokół Krakowa i jej wersja szutrowa" width="100%">

## Zbuduj własny

<table><tr>
<td width="50%"><img src="renders/4_exploded.png" alt="Licznik rozłożony na części"></td>
<td width="50%"><img src="renders/3_inside.png" alt="Wnętrze licznika bez tylnej pokrywy"></td>
</tr></table>

| Część | Model |
|---|---|
| Procesor | Seeed XIAO ESP32-S3 Plus |
| Ekran | Waveshare 3,97", e-papier 800 × 480 ze sterownikiem Seeed |
| GPS | Sequre M10-182 (u-blox M10) |
| Wysokość | barometr BMP280 |
| Pamięć | karta microSD |
| Bateria | Akyga 2200 mAh |
| Śruby | 10 × M3×8 stożkowe, tylko ten rozmiar |
| Obudowa | 61,6 × 122,8 × 17,9 mm, uchwyt zgodny z Garmin Edge |

1. **Kup części** z [listy zakupów](docs/Shopping%20list.pl.pdf). Są tam ceny i polskie sklepy. Zacznij od ekranu, sterownika i procesora, i sprawdź je na stole.
2. **Wydrukuj obudowę** z plików w [`models/stl`](models/stl). Są już ustawione do druku.
3. **Złóż całość** według [instrukcji](docs/Assembly%20guide.pl.pdf). [Interaktywna instrukcja 3D](docs/assembly-3d.html) pokazuje, jak wchodzi każda część i gdzie przylutować każdy przewód. Pobierz plik i otwórz go w przeglądarce; działa bez internetu, także na telefonie.
4. **Wgraj program** z folderu [`software/firmware`](software/firmware) przez PlatformIO.
5. **Zainstaluj aplikację** z [najnowszego wydania](../../releases/latest) i połącz ją z licznikiem.

## Wypróbuj bez licznika

Symulator uruchamia prawdziwy program licznika w przeglądarce. Udawane są tylko GPS i czujniki. Potrzebny jest Linux z Podmanem.

```sh
software/simulator/run.sh
```

Otwórz http://localhost:8090 i kliknij na przykład „Objazd” albo „Podjazd”.

## Co jest w repozytorium

| Folder | Zawartość |
|---|---|
| [`software`](software) | program licznika, aplikacja, symulator i [opis protokołu](software/PROTOCOL.pl.md) |
| [`models`](models) | obudowa: pliki STL i źródło OpenSCAD |
| [`hardware_test`](hardware_test) | program do sprawdzenia części przed złożeniem |
| [`docs`](docs) | instrukcje PDF i interaktywna instrukcja 3D |

## Licencja

© 2026 Krystianpoprostu. Możesz używać tego projektu, przerabiać go i udostępniać, także komercyjnie. Warunek: podajesz autora, a swoje zmiany udostępniasz na tej samej licencji.

- Oprogramowanie (`software`, `hardware_test`): [GNU GPL 3.0](LICENSE)
- Modele obudowy, instrukcje i grafiki (`models`, `docs`, `renders`): [CC BY-SA 4.0](models/LICENSE)

Materiały innych autorów, wymienione niżej, zachowują własne licencje.

## Źródła

Mapy © autorzy [OpenStreetMap](https://www.openstreetmap.org/copyright) (ODbL). Podgląd tras w aplikacji: [OpenFreeMap](https://openfreemap.org) [© OpenMapTiles](https://www.openmaptiles.org/). Wyszukiwarka miejscowości: [Photon](https://photon.komoot.io). Pogoda, wysokości i zapasowa wyszukiwarka: [Open-Meteo](https://open-meteo.com) (CC BY 4.0). Czcionki Barlow i Gabarito (OFL). Zaczep Garmin to przeróbka modelu z [ControllerCyclingMounts](https://github.com/VoltageSolutions/ControllerCyclingMounts) (CC BY-SA 4.0).

Projekt nie jest powiązany z firmami Garmin i Strava.
