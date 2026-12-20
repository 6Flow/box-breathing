# Box Breathing+ for Linux and Windows

The phone app's breathing box for the desktop: the same drift-free clock, sounds, eight presets and
session log (streak, 14-day chart, feel and heart rate, CSV export), with a tray icon that brings a
daily reminder and an optional "Open at login". Space starts or pauses, R resets.

Not in the desktop version: spoken cues (there is no system speech engine to rely on) and vibration.

## Install

From the repository's **Actions** tab, open the latest **Desktop apps** run and download:

- **box-breathing-plus-linux-deb**: unzip, then `sudo apt install ./box-breathing-plus_*.deb`
  (Debian, Ubuntu, AV Linux, MX and the like). It appears in the menu under Utilities.
- **box-breathing-plus-windows-exe**: unzip and run the installer (no administrator rights needed).

Each package carries its own Java, so nothing else is needed. Sessions are kept in
`~/.local/share/box-breathing-plus` on Linux and `%APPDATA%\Box Breathing+` on Windows.

## Build it yourself

With a JDK (17 or later): `./build.sh` compiles, runs the checks and makes
`build/box-breathing-plus.jar` (run it with `java -jar`).

Box Breathing is by Cosmos Lab (MIT License); this port is 6Flow's, built with Claude by Anthropic.
