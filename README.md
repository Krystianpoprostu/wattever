<p align="center"><img src="docs/images/banner.png" alt="Wattever: a bike computer with maps and navigation" width="100%"></p>

<p align="center">English · <a href="README.pl.md">Polski</a></p>

<p align="center">
  <a href="../../releases/latest"><b>Download</b></a> ·
  <a href="docs/Assembly%20guide.pdf"><b>Assembly guide</b></a> ·
  <a href="docs/Shopping%20list.pdf"><b>Shopping list</b></a> ·
  <a href="software/README.md"><b>For developers</b></a>
</p>

Wattever is a handlebar bike computer with a 3.97" e-paper screen that stays readable in full sun. It guides you along a route without a phone or internet and records your ride, which the app then uploads to Strava. Parts cost about 345 PLN (around €80) plus shipping, and you 3D print the case.

## Screens

<img src="docs/images/screens.png" alt="Four device screens: ride, map, climb, and a list of water and shops" width="100%">

Ride data, an uncluttered map with turn directions, the climb profile, and the nearest water and shops. There are also data, compass and lap screens. While you ride, the map shows only what you need; shops, water and more street names appear when you stop.

## Off route? It finds a new way

<table><tr>
<td width="38%"><img src="docs/images/detour.gif" alt="Animation: the device guides the rider along a detour back to the route"></td>
<td>

About 10 seconds after you leave the route, the device looks for a new way by itself. It prefers roads that rejoin the route further on, towards the finish.

- Works without a phone or internet, using the map stored on the device
- Avoids roads closed to bikes and follows one-way streets
- Shows arrows, distances and street names
- Recalculates if you turn off again

The animation comes from the simulator and uses a real map of Kraków, Poland.

</td></tr></table>

## What the device does

| Area | Features |
|---|---|
| **Navigation** | OpenStreetMap maps, turn directions, detours, back to start, guidance to water, shops and bike shops |
| **Climbs** | profile of the whole route and the current climb, distance to the top, grade, climb rate |
| **Training** | heart rate with zones, cadence, laps, estimated power and calories, racing your own best time |
| **Everyday use** | auto pause, drink and eat reminders, English and Polish, ride recovery after power loss, last ride summary on the sleep screen |

## Android app

<img src="docs/images/app.png" alt="The Wattever app: a route, device screen setup and statistics" width="100%">

- **Routes:** from Strava, from a GPX file, or drawn on the map, with elevation profile, surface and weather
- **Route builder:** enter a distance, pick a surface and add stops, and the app builds a loop or a one-way route; you choose whether to start into the wind, with it, or ignore it
- **Food along the way:** restaurants, cafés and shops on the map and in a list for each route, with one tap to make any of them a stop
- **Town search:** find any town and plan a ride there, even on the other side of the country
- **Computer:** tap a field on the preview and choose what it shows
- **Rides:** transferred to your phone and uploaded to Strava automatically; you can also share the FIT file
- **Statistics:** distance, records, a yearly goal and bike service reminders
- **Updates:** install new device firmware over Bluetooth

The app is available in English and Polish.

### Routes built for you

Enter a distance, pick a surface and tap one button. The loop comes back a different way, passes through the stops you mark on the map, and can start into the wind or with it. On the map, paved sections are a solid line, gravel is dashed and dirt is dotted.

<img src="docs/images/route-builder.png" alt="Building a route: settings, a paved loop around Kraków and a gravel version" width="100%">

## Build your own

<table><tr>
<td width="50%"><img src="renders/4_exploded.png" alt="Exploded view of the device"></td>
<td width="50%"><img src="renders/3_inside.png" alt="Inside of the device with the back cover removed"></td>
</tr></table>

| Part | Model |
|---|---|
| Processor | Seeed XIAO ESP32-S3 Plus |
| Screen | Waveshare 3.97" e-paper, 800 × 480, with a Seeed driver board |
| GPS | Sequre M10-182 (u-blox M10) |
| Altitude | BMP280 barometer |
| Storage | microSD card |
| Battery | Akyga 2200 mAh |
| Screws | 10 × M3×8 countersunk, the only size used |
| Case | 61.6 × 122.8 × 17.9 mm, fits Garmin Edge mounts |

1. **Buy the parts** on the [shopping list](docs/Shopping%20list.pdf). It links to Polish shops, but the part names let you search anywhere. Start with the screen, driver board and processor, and test them on your desk.
2. **Print the case** using the files in [`models/stl`](models/stl). They are already oriented for printing.
3. **Put it together** with the [assembly guide](docs/Assembly%20guide.pdf). The [interactive 3D guide](docs/assembly-3d.html) shows how each part goes in and where to solder every wire. Download the file and open it in a browser; it works offline, on a phone too.
4. **Flash the firmware** from [`software/firmware`](software/firmware) with PlatformIO.
5. **Install the app** from the [latest release](../../releases/latest) and connect it to the device.

## Try it without the hardware

The simulator runs the real device firmware logic in your browser. Only GPS and sensors are simulated. You need Linux with Podman.

```sh
software/simulator/run.sh
```

Open http://localhost:8090 and click an event, for example „Objazd” (detour) or „Podjazd” (climb). The simulator page is in Polish; you can switch the device itself to English in its menu, under „Język / Language”.

## What's in the repository

Code comments are in Polish.

| Folder | Contents |
|---|---|
| [`software`](software) | software: firmware, app, simulator and the [protocol description](software/PROTOCOL.md) |
| [`models`](models) | case models: STL files and OpenSCAD source |
| [`hardware_test`](hardware_test) | a program for testing the parts before assembly |
| [`docs`](docs) | PDF guides and the interactive 3D guide |

## Licence

© 2026 Krystianpoprostu. You may use, change and share this project, also commercially, as long as you credit it and share your changes under the same licence.

- Software (`software`, `hardware_test`): [GNU GPL 3.0](LICENSE)
- Case models, guides and pictures (`models`, `docs`, `renders`): [CC BY-SA 4.0](models/LICENSE)

Third-party material listed below keeps its own licence.

## Sources

Maps © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors (ODbL). Route previews: [OpenFreeMap](https://openfreemap.org) [© OpenMapTiles](https://www.openmaptiles.org/). Town search: [Photon](https://photon.komoot.io). Weather, elevation and backup search: [Open-Meteo](https://open-meteo.com) (CC BY 4.0). Barlow and Gabarito fonts (OFL). The Garmin mount is adapted from [ControllerCyclingMounts](https://github.com/VoltageSolutions/ControllerCyclingMounts) (CC BY-SA 4.0).

This project is not affiliated with Garmin or Strava.
