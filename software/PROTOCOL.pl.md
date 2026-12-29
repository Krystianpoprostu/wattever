# Protokół i formaty plików

Liczby są little-endian. Jedna ramka to jeden zapis (telefon → licznik) lub jedno powiadomienie (licznik → telefon).
Bluetooth LE: usługa `8f1d0001-6c1b-4a52-9d6e-52b1c0a7e510`, zapis `…0002…`, powiadomienia `…0003…`. Wymagane parowanie kodem z ekranu.
Symulator: TCP, każda ramka poprzedzona długością u16.

| Telefon → licznik | Treść | Odpowiedź |
|---|---|---|
| 01 HELLO | u8 wersja, u32 UTC, i16 strefa (min), i32 lat, i32 lon (1e-7; 0x7fffffff = brak) | 81: u8 wersja, u8 karta SD, tekst wersji |
| 02 LISTA | katalog `/rides`, `/routes`, `/maps` | wiele 82: u32 rozmiar, nazwa; potem 83: u32 liczba |
| 03 POBIERZ | u32 od, ścieżka | 84: u32 rozmiar; 85: u32 pozycja, dane; 86: u32 CRC32 |
| 04 ZAPISZ | u32 rozmiar, u32 CRC32, ścieżka | 87; na końcu 89: u8 wynik (0 = dobrze) |
| 05 DANE | u32 pozycja, bajty | co 4 KB 88: u32 odebrane; 8C: u32 „cofnij się do” |
| 06 USUŃ | ścieżka | 8A: u8 wynik |
| 09 WYBIERZ | nazwa trasy (pusta = bez trasy) | 8B: u8 wynik |
| 0A NAPIS | tekst na ekran | – |
| 0B WGRAJ | program zapisany wcześniej jako `/firmware.bin` | 8D: u8 wynik (0 = wgrywa i uruchamia się ponownie, 1 zły plik, 2 brak pliku, 6 trwa jazda, 7 bateria poniżej 20%) |

8F: u8 polecenie, u8 błąd (1 zła treść, 2 brak pliku, 3 karta SD, 4 nieznane, 5 zła suma).
90 STAN, co sekundę: u8 stan (0 gotowy, 1 jazda, 2 pauza, 3 autopauza, 4 zapisana), u8 bateria, u8 satelity, u8 pozycja, u16 cm/s, u32 m, u32 s, u16 m w górę, u8 tętno, u8 kadencja, nazwa trasy.
Telefon ma dostęp tylko do `/rides/*.fit` (odczyt, usuwanie), `/routes/*.bmr`, `/maps/*/*.bmt` i `/config.txt` oraz może zapisać `/firmware.bin`.
Wersję programu widać w samym pliku, po napisie `WATTEVER-FW:`. Po wgraniu nowy program musi działać 20 s; inaczej bootloader wraca do poprzedniego.

**Trasa BMR1:** `BMR1`, u32 punkty, u16 skręty, u8+nazwa, f32 długość; punkty: i32 lat, i32 lon, i16 wysokość×5 (0x7fff = brak); skręty: u32 punkt, i8 kąt/2, u8+ulica.
**Mapa BMT1** (`/maps/x/y.bmt`, kafelek z13): `BMT1`, u32 x, u32 y, u16 nazwy, u32 obiekty; nazwy u8+UTF-8; obiekt: u8 typ, u16 nazwa (0xffff = brak), u16 punkty, przyrosty zigzag-varint, 4096 jednostek na bok.
Typy: 0 główna, 1 drugorzędna, 2 lokalna, 3 ścieżka, 4 kolej, 5 strumień, 6 rzeka, 7 las, 8 woda, 9 i 10 nazwy miejsc, 11 woda pitna, 12 sklep, 13 serwis rowerowy (nazwa może być pusta). Nieznane typy licznik pomija.
**Sieć dróg GRF1** (na końcu kafelka, do liczenia objazdów): `GRF1`, u32 węzły, zigzag dx, dy (0–4096, przyrosty); u32 odcinki, każdy: zigzag węzeł A (przyrost od poprzedniego A), zigzag węzeł B − A, u16 nazwa, u8 koszt × 16 (im gorsza droga, tym więcej), u8 kierunki (1 = od A do B, 2 = od B do A), zigzag liczba punktów pośrednich i ich przyrosty. Stopka pliku: u32 początek sekcji, `GRF1`. Węzeł na brzegu ma w sąsiednim kafelku to samo położenie i tak łączą się drogi. Dróg z zakazem dla rowerów i odciętych kawałków nie ma. Kafelek bez tej sekcji działa jak dawniej, tylko bez objazdów.
**Rekord BMG1** (`/ghosts/TRASA.bmr.gho`, tylko na liczniku): `BMG1`, f32 długość trasy, u32 liczba, f32 czas jazdy co 50 m, liczony od 200. metra.
