# Protocol and file formats

[Polski](PROTOCOL.pl.md)

Numbers are little-endian. One frame is one write (phone → device) or one notification (device → phone).
Bluetooth LE: service `8f1d0001-6c1b-4a52-9d6e-52b1c0a7e510`, write `…0002…`, notifications `…0003…`. Pairing with the code shown on the screen is required.
Simulator: TCP, each frame is preceded by its length as u16.

| Phone → device | Contents | Response |
|---|---|---|
| 01 HELLO | u8 version, u32 UTC, i16 time zone (min), i32 lat, i32 lon (1e-7; 0x7fffffff = none) | 81: u8 version, u8 SD card, version text |
| 02 LIST | folder `/rides`, `/routes`, `/maps` | many 82: u32 size, name; then 83: u32 count |
| 03 GET | u32 offset, path | 84: u32 size; 85: u32 position, data; 86: u32 CRC32 |
| 04 PUT | u32 size, u32 CRC32, path | 87; at the end 89: u8 result (0 = OK) |
| 05 DATA | u32 position, bytes | every 4 KB 88: u32 received; 8C: u32 "go back to" |
| 06 DELETE | path | 8A: u8 result |
| 09 SELECT | route name (empty = no route) | 8B: u8 result |
| 0A MESSAGE | text for the screen | – |
| 0B FLASH | firmware saved earlier as `/firmware.bin` | 8D: u8 result (0 = flashing and restarting, 1 bad file, 2 no file, 6 ride in progress, 7 battery below 20%) |

8F: u8 command, u8 error (1 bad contents, 2 no file, 3 SD card, 4 unknown, 5 bad checksum).
90 STATUS, every second: u8 state (0 ready, 1 riding, 2 paused, 3 auto-paused, 4 saved), u8 battery, u8 satellites, u8 position, u16 cm/s, u32 m, u32 s, u16 m climbed, u8 heart rate, u8 cadence, route name.
The phone can access only `/rides/*.fit` (read, delete), `/routes/*.bmr`, `/maps/*/*.bmt` and `/config.txt`, and it can write `/firmware.bin`.
The firmware version is stored in the file itself, after the text `WATTEVER-FW:`. After flashing, the new firmware must run for 20 s; otherwise the bootloader returns to the previous one.

**BMR1 route:** `BMR1`, u32 points, u16 turns, u8+name, f32 length; points: i32 lat, i32 lon, i16 elevation×5 (0x7fff = none); turns: u32 point, i8 angle/2, u8+street.

**BMT1 map** (`/maps/x/y.bmt`, z13 tile): `BMT1`, u32 x, u32 y, u16 names, u32 features; names u8+UTF-8; feature: u8 type, u16 name (0xffff = none), u16 points, zigzag-varint deltas, 4096 units per side.
Types: 0 main road, 1 secondary, 2 local, 3 path, 4 railway, 5 stream, 6 river, 7 forest, 8 water, 9 and 10 place names, 11 drinking water, 12 shop, 13 bike shop (the name may be empty). The device skips unknown types.

**GRF1 road network** (at the end of a tile, used for detours): `GRF1`, u32 nodes, zigzag dx, dy (0–4096, deltas); u32 edges, each: zigzag node A (delta from the previous A), zigzag node B − A, u16 name, u8 cost × 16 (higher means a worse road), u8 directions (1 = A to B, 2 = B to A), zigzag number of intermediate points and their deltas. File footer: u32 section start, `GRF1`. A node on the edge has the same position in the neighbouring tile, which is how roads connect. Roads closed to bikes and disconnected fragments are left out. A tile without this section works as before, but without detours.

**BMG1 record** (`/ghosts/ROUTE.bmr.gho`, device only): `BMG1`, f32 route length, u32 count, f32 ride time every 50 m, counted from metre 200.
