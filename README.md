# Cartshelf

A free Android app to browse game files console by console and download them straight into the folders your
emulators use. It is built for handhelds such as the RG Rotate (square screen, D-pad) and works just as well on phones
and tablets, upright or sideways, with touch or a controller. Android 7.0 or newer.

The app **ships no catalog**: it contains no titles, links or identifiers. What you can browse comes from **addons**
that you add yourself: small JSON files that point to public Internet Archive items, folders on a website, or lists of
files. You are responsible for the addons you add and for what you download.

## Features

- Categories → consoles → files, with filters (region, language, format, collection) and select all
- Search that forgives accents, punctuation, word order and small typos, in one console or across all of them offline
- Language filters that understand `(Italy)`, `(It)`, `(En,Fr,It)`, `[T-Ita]`, `ITA` and GoodTools codes
- Offline search index built in the background, with the screen off, resuming after interruptions
- Large zips that hold a whole console are listed game by game, so you download only what you pick
- Multi-disc games get a `.m3u` playlist next to their discs, so the emulator shows one entry and swaps discs
- "One game per title" keeps the best version for your language and region; quick switches hide betas, demos, hacks and pirate dumps
- Multi-disc games are one entry in the list, and download together
- Box art from the libretro-thumbnails project, with the same name fallbacks RetroArch uses (can be turned off)
- Controller shortcuts: L1/R1 jump by letter, X search, Y select all, Start download, Select filters
- The download queue survives restarts; a notice appears when a new version is out on GitHub
- "Download later" list that can start by itself on Wi-Fi while charging, or at night
- One library folder with a sub-folder per console, named for ES-DE / ArkOS / ROCKNIX, Batocera / Knulli, or in full
- Files already in the folder are marked, and can be hidden
- Parallel downloads that continue with the screen off, pause and resume, optional ZIP extraction, MD5 check
- Big files are fetched over 4 connections at once (up to several times faster on the Internet Archive); it falls back to one connection when a server or folder cannot do it, and can be turned off
- Internet Archive account for items that require it: email and password, or the S3 keys for accounts that sign in with Google; stored encrypted on the device
- No tracking, no analytics, https only

## Getting started

1. Download `cartshelf-<version>.apk` from the [Releases](https://github.com/DanieleKun/Cartshelf/releases) page
   and install it (Android asks to allow installs from your browser or file manager the first time).
2. The first start walks you through the library folder, the folder layout of your frontend and the first addon.
3. Add an addon under **Addons**: paste its address, or pick a downloaded `.addon.json` with **Add from file**.
   The reference addon, the specification and the guide to write your own are in
   [Addon-Archive-Fetcher](https://github.com/DanieleKun/Addon-Archive-Fetcher).
4. Pick a category and a console, select files and press **Download**, or **Later** to download them another time.

## Building

Requirements: JDK 17 and the Android SDK (compile SDK 36).

```
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

Debug builds also accept `http://` addon addresses for `localhost`, `127.0.0.1` and `10.0.2.2` (emulator), which is
handy while writing an addon. Release builds accept `https://` only.

## Releasing

See [docs/RELEASING.md](docs/RELEASING.md).

## License

MIT, see [LICENSE](LICENSE).

Titles use the Space Grotesk font, © The Space Grotesk Project Authors, under the SIL Open Font License 1.1
([docs/licenses/SpaceGrotesk-OFL.txt](docs/licenses/SpaceGrotesk-OFL.txt)).
