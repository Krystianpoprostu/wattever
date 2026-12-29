# Wattever software

[Polski](README.pl.md)

- `core/`: core, all device logic and screens (C++), shared by the device and the simulator
- `firmware/`: hardware support, PlatformIO, XIAO ESP32-S3 Plus
- `simulator/`: the same program on a computer. Run `simulator/run.sh`, then open http://localhost:8090. Buttons on the page trigger events (climb, drink, eat, turn, record and others) and the device shows them
- `android/`: the Wattever app. `shared/` is the part without Android (maps, GPX, FIT, Strava, protocol)
- `release/`: ready-to-use `wattever.apk` and firmware files
- `PROTOCOL.md`: Bluetooth frames and file formats

## Installation
1. **Phone:** copy `release/wattever.apk` and open it. To build it: `cd android && ./gradlew :app:assembleRelease` (the debug build scrolls noticeably slower). Signed with a developer key.
2. **Device:** open `firmware/` in VS Code with PlatformIO and choose Upload. The microSD card must be FAT32.
3. **Pairing:** in the app, open the Computer tab and connect the bike computer, then enter the code shown on its screen.
4. **Strava:** go to strava.com/settings/api and create an application with Authorization Callback Domain `localhost`. Enter the Client ID and Secret on your phone.

## Buttons
| | short press | long press |
|---|---|---|
| left | previous screen | new lap |
| middle | start (choose a route first) / pause | menu; goes back when choosing a route |
| right | next screen | map; on the map, changes the scale |

The first menu item is Back.
When paused: left asks whether to finish (right confirms and saves, left goes back), middle resumes, right opens the menu.

## Language
English or Polish. In the app: Computer tab → "Język / Language" (also changes the device). On the device: menu → "Język / Language" (changes only the device). To add text in code: `tr("po polsku", "in English")`.

## Tests
- `simulator/build.sh`, then `simulator/test.sh FOLDER` (the folder needs `route.bmr` and `maps/`, for example a copy of `example/`)
- `cd android && SYM=../simulator/wattever-sim SYM_DANE=../example ./gradlew :shared:test` (absolute paths work best)
- Without a phone: `./gradlew :shared:run --args="gpx file.gpx CARD_FOLDER"`
- Against real servers: `NAPRAWDE=/folder ./gradlew :shared:test`

## Limitations
- Power and calories are estimated from speed, grade and weight, without wind. Power is not written to the FIT file.
- Temperature is measured inside the case, so it can read high.
- Garmin: a personal key cannot upload rides, so the FIT file is imported by hand.
- Heart rate from a watch works only over Bluetooth. The ESP32 does not support ANT+.

## Detours
- About 10 s after you leave the route, the device looks for a road that rejoins it further on, without a phone or internet. If you turn off again, it recalculates. It avoids roads closed to bikes and follows one-way streets.
- It guides you to water, shops and bike shops along roads. If the map has no road, it shows the direction in a straight line.
- This only works where the card has a map. Maps made before app 1.5 and firmware 1.2 have no road network, so the route and local map must be sent to the device again.
- Code: `core/src/nav.cpp` (search), `android/shared/.../RoadNetwork.kt` (tile data).

## Notes
- The firmware is bundled in the app. After building it, copy `firmware.bin` to `android/app/src/main/assets/`. The version is set in `FW_MARK` (`core/src/app.cpp`).
- Weather, wind and elevation for routes made in the app: Open-Meteo.com (no key, non-commercial use only). It receives the approximate course of the route, or its start.
- Town search: photon.komoot.io (OpenStreetMap data), then Open-Meteo if it doesn't answer. They receive the typed name; when several places share it, Photon also gets the map position rounded to about 10 km. Photon blocks frequent requests, so the app asks only when you press search, never while typing.
- Food along the route: from the same OpenFreeMap z14 tiles as the roads (`Places.kt`), up to 300 m from the route.
- Route builder: `android/shared/.../RouteBuilder.kt` (search) and `TileRoads.kt` (road network from OpenFreeMap tiles). The tiles don't say which roads connect, so junctions are worked out from the geometry. Missing kilometres go into the long legs, never between stops that are next to each other.

Maps © OpenStreetMap contributors (ODbL). Sample route: BRouter. Fonts: Barlow and Gabarito (OFL).
