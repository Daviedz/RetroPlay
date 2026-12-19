# RetroPlay

An Android music player with a classic late-90s desktop-player layout, written in Kotlin and Jetpack Compose. It has six switchable skins:

- **Classic Pixel**: a dark slate face, a black/green LCD, bevelled square buttons and a red-yellow-green spectrum analyser.
- **Chrome 2K**: brushed silver, a blue LCD, round transport buttons and a menu bar.
- **Graphite**: a mid-2000s dark modular look: gunmetal-grey bevelled windows, a near-black LCD with cool white text, silver buttons and sliders (volume, balance and seek bars all silver, silver spectrum peaks), and an orange accent.
- **RetroVinyl**: a full-screen turntable. The album cover is the record label and turns while the music plays; a curved chrome tonearm swings onto the record and moves inward as the song goes on. The tonearm is also a seek bar: drag it by the headshell or the tube and drop it on the record to play from there (a bubble shows the time), or lift it back to its rest to pause. Navy background with the blurred cover behind it, see-through round controls, a gold accent. Songs without a cover and radio stations get a printed label (title and artist, or station name, around the edge). The playlist, equalizer (large sliders with colour per band, presets in a card), audio output, lyrics, library, search and menu open as full-screen see-through pages over the blurred player. Its home-screen widget is a small turntable with the song and round buttons. Record style (from the menu, or long-press the record): black, the cover blurred, one of 12 colours, or your own photo as a picture disc; the grooves stay on all of them. Its playlist shows each song's cover.
- **RetroReel**: a full-screen reel-to-reel tape deck in two looks, **Silver** (brushed metal, piano-key transport, two lit VU meters) and **Night** (dark navy with a cyan glow, glass keys, a neon spectrum). Both hubs show the album cover; the tape winds from the left reel to the right one as the song plays (the reels turn anticlockwise, the emptier one faster) past a guide roller, the head and the capstan. Seek by turning a reel with your finger or pulling the tape between the rollers (a bubble shows the time). Reel style (from the menu, or hold a reel): plain, the cover blurred, one of 12 colours, or your own photo, kept apart from RetroVinyl's record style. Controls: shuffle, previous, play, next, repeat; in portrait a ☰ key next to them folds out Library, Playlist, Equalizer, Lyrics, Skins and Menu. Landscape uses a wider deck so the reels fill the height. Its home-screen widget (shared with RetroCassette) shows the reels with the tape and head, the file type, rate and quality, the song and the controls, in each skin's colours.
- **RetroCassette**: a cassette that plays your song, in two looks: **Clear Shell** (a see-through cassette on a light desk: both tape packs show and the tape runs round guide rollers in the bottom corners; the cover is the label sticker with the song handwritten beside it; silver piano keys and a green-to-red LED meter on a silver panel) and **Mixtape** (a tilted yellow cassette over the blurred cover, a handwritten label with the cover as a photo sticker, round pastel buttons and a pastel spectrum). The left pack empties and the right one fills as the song plays and the hubs turn. Turn a hub with your finger to seek (a bubble shows the time); swipe the cassette left or right for the next or previous song. Same controls, volume and ☰ menu as RetroReel.

All skins are original artwork drawn in code. They borrow the style of the era but contain no copied skin graphics or logos.

## Screenshots
<p>
  <img src="screenshots/retroplay-main.jpg" alt="RetroPlay in portrait: main window, album art, equalizer and playlist stacked (Classic Pixel skin)" height="420">
  &nbsp;
  <img src="screenshots/retroplay-landscape.jpg" alt="RetroPlay in landscape, full screen (Classic Pixel skin): main window and playlist on the left, equalizer and album art on the right" height="420">
</p>

Portrait (left) and landscape full screen (right).

<p>
  <img src="screenshots/retroplay-vinyl.jpg" alt="RetroPlay RetroVinyl skin in portrait: a turntable with the album cover as the record label and a curved tonearm on the record, song details, spectrum, see-through round controls and the PL / EQ / AUDIO OUT / LYRICS / SKIN buttons" height="420">
  &nbsp;
  <img src="screenshots/retroplay-vinyl-landscape.jpg" alt="RetroPlay RetroVinyl skin in landscape, full screen: the turntable on the left, song details, controls, volume and spectrum on the right" height="420">
</p>

The RetroVinyl skin in portrait (left) and landscape (right).

## Download
Get the latest signed APK from the [Releases page](https://github.com/Daviedz/RetroPlay/releases/latest). Once it's installed, RetroPlay tells you about new versions and can install them itself (see **Updates** below).

## Features
- **Main window**: time display (tap it to switch between elapsed and remaining; it blinks while paused), a scrolling title, kbps / kHz / mono-stereo readouts, the file format (FLAC, MP3, AAC, ALAC, WAV, AIFF, OGG, OPUS …), a spectrum or oscilloscope visualizer (tap it to change mode), volume, balance, seek bar, Prev / Play / Pause / Stop / Next / Eject, Shuffle and Repeat.
- **Landscape and tablets**: turn the phone or tablet sideways and the windows sit side by side: the main window with the playlist under it on the left, the equalizer with a large album cover under it on the right. Works in all three skins; portrait keeps the stacked windows.
- **Full screen** (Options → Full screen: Off / On): hides the status and navigation bars in portrait and landscape so the player fills the screen, the strip beside the camera hole too (the top window's title moves aside so the hole doesn't cover it). Swipe from the edge to see the bars for a moment.
- **Default music player**: RetroPlay can be set as the phone's default music app, and audio files from a file manager, downloads or chat apps can be opened with it. The file is added to the playlist and plays at once.
- **Equalizer**: the GEQ / PEQ button switches between two equalizers. Both have a preamp, an on/off switch, a curve preview and their own presets, and RESET and PRESETS act on the one shown.
  - **Graphic (GEQ)**: 10 sliders (60 Hz–16 kHz) and 11 presets.
  - **Parametric (PEQ)**: 6 bands on a frequency graph. Drag a numbered point (sideways = frequency, up / down = gain), or pick a band with 1–6 and set its frequency, gain and Q (width: higher = narrower). Each band can be a peak, low shelf, high shelf, low cut or high cut, or switched off. 8 presets (bass / treble shelves, V-shape, warm, vocal presence, de-harsh, rumble cut).
  - On Android 9 and newer the curve is applied through a 32-band equalizer, so it follows the curve closely. On older phones it's fitted onto however many bands the phone's built-in equalizer has.
- **Audio output / USB DAC** (Options → Audio output): plug in a USB DAC (USB-C or through an OTG adapter) and choose a mode. The Options entry also shows the connected DAC's sample rates and bit depths and what the phone offers for it.
  - **Normal (Android mixer)**: the usual Android output.
  - **USB DAC: original sample rate**: the DAC is switched to each song's own sample rate, so Android doesn't resample it. Volume, balance and the equalizer still work. If the DAC doesn't take 88.2 or 176.4 kHz, RetroPlay converts those songs to 44.1 kHz itself (exact 2:1 / 4:1, flat to 20 kHz).
  - **USB DAC: bit-perfect**: the song's samples reach the DAC unchanged (no resampling, mixing, volume or effects). Needs Android 14 or newer, and a phone that offers bit-perfect for that DAC. The equalizer and balance are off in this mode and loudness is set on the DAC, so start with its volume low. The visualizer still works.
  - **Plug-in detection**: plugging the DAC in switches the song that's playing to it at once, at the same spot; unplugging pauses the music so it doesn't carry on out loud from the phone speaker. With "Use the USB DAC when plugged in" (on by default), a DAC plugged in while the output is Normal switches it to the last USB mode you used.
  - USB modes need Android 14 or newer. Internet radio always uses the normal output.
- **Song search** (playlist MISC → Search…): find songs on the phone by title or by artist, then play the results or add them to the playlist.
- **Fidelity**: every song gets a badge with its quality class (Hi-Res Lossless above 16-bit or 48 kHz, Lossless, High Quality at 256 kbps or more, Standard, Low, Live stream). It sits under the album name in the Album Art window, or under the seek bar in RetroVinyl. Tap it for the Audio Fidelity page: a score out of 100 for the song and the path it takes (bit-perfect, original rate, resampled, Android mixer, Bluetooth), then Track info, Decoder, Resampler, DSP and Output device. Android does not report everything to apps (its resampler quality, the Bluetooth codec), and the page says so.
- **Lyrics**: the LYRICS button on the album art window (or View → Lyrics) shows the current song's lyrics full screen. They come from the free lrclib.net database; synced lyrics scroll along with the music.
- **Playlist**: tap a row to select it and double-tap to play it. The buttons work as follows:
  - ADD picks files or scans the device library.
  - REM removes, crops or clears.
  - SEL selects all, none or inverts the selection.
  - MISC sorts, randomizes or reverses.
  - OPTS switches skins.
  
  - Long-press a song (or select several, then long-press one) to create a new saved playlist from them or add them to an existing one. SEL → "Add selected to playlist…" does the same.

  It also shows the elapsed time over the playlist's total time.
- **Active indicators**: the transport button for the current state (Play / Pause / Stop) lights up green.
- **Album art window**: shows the current track's cover. Tap the cover to browse other albums by their art.
- **Media Library (ML button)**:
  - Albums: a grid of covers. Open an album to play it, shuffle it or add it to the playlist.
  - Folders: every music folder on the phone. "Play a folder…" also opens SD cards, USB drives and Downloads.
  - Lists: save the current playlist under a name, then load, add or delete saved playlists.
  - Radio: popular stations for your country and the world, plus search, favorites (★) and custom stream URLs. Stations come from the free radio-browser.info directory. They appear in the playlist marked LIVE.
- **Phone-volume sync**: VOL is the phone's media volume. The hardware keys move the slider, and the slider moves the phone volume.
- **Lock screen and background playback**: a media session plus a media-style notification put Prev / Play-Pause / Next / Stop, the cover art and a seek bar on the lock screen. They also make Bluetooth and headset buttons work.
  - With Options → "Show player on lock screen", the RetroPlay window itself can appear over the lock screen.
  - Playback pauses when headphones are unplugged.
- **Home-screen widget**: a resizable widget, 4×2 cells by default. The display is Small or Medium; tap the widget's ≡ or use Options to switch. Small hides the EQ / PL / ART / ML row so the widget fits in 2 rows. The widget is laid out like the main window. It follows the selected skin.
  - It has the LCD with a live clock and spectrum, the track title (long titles slide through in pieces), and kbps / kHz / stereo readouts.
  - All transport buttons work, and the active one lights green. SHUF and repeat also work.
  - Tap anywhere on the VOL, BAL or seek bars to jump to that point.
  - EQ turns the equalizer on or off. ART swaps the spectrum for the album cover. PL and ML open the app. Eject opens the file picker.
  - The widget redraws twice a second only while music plays, the screen is on and the app itself isn't open.
- **Layout**: the playlist window stretches to fill the remaining screen height, so its buttons stay visible.
- **Updates**: Options → "Check for updates…" looks for a new release on GitHub and installs it inside the app. About twice a day, even with the app closed, RetroPlay also checks by itself and posts a notification (once per release); tap it to open the app and install. Android asks once for permission to install apps from RetroPlay.
- **Share debug log** (Options): sends RetroPlay's own recent log and a short state summary through the share sheet, for bug reports.
- **Saved settings**: the playlist, skin, EQ, volume and the other settings are kept between launches.

## Build
1. Open the `RetroPlay` folder in Android Studio (Ladybug 2024.2 or newer).
2. Let Gradle sync. It uses AGP 8.7, Kotlin 2.0.21, Gradle 8.9 and a Compose BOM from 2024.10.
3. Run on a device with Android 8.0 (API 26) or newer.
4. To get an APK, use Build → Build App Bundle(s) / APK(s) → Build APK(s).

## Permissions
- **Music / audio files**: needed only for "Scan device music". Files picked with ADD don't need it.
- **Record audio**: Android requires it before an app can use its audio Visualizer. Nothing is recorded. If you deny it, the visualizer stays off.
- **Notifications**: used for the playback controls and the update notification.
- **Internet**: used for radio, lyrics and update checks.
- **Install unknown apps**: asked for only when you install an update from inside RetroPlay.

## Code map
- `player/AudioEngine.kt` wraps MediaPlayer together with the equalizer (DynamicsProcessing, or the platform Equalizer on older phones) and Visualizer effects, all on one fixed audio session.
- `player/UsbAudio.kt` finds the USB DAC and picks its mode with the Android 14 mixer-attributes API (`setPreferredMixerAttributes`, bit-perfect or default behaviour).
- `player/PcmEngine.kt` is the USB DAC player (bit-perfect, or with RetroPlay's own EQ for songs above 48 kHz): MediaExtractor + MediaCodec decode to exact PCM written to an AudioTrack routed to the DAC, with its own FFT for the visualizer.
- `player/FlacReader.kt` finds the frames of FLAC files above 16 bits for Android's FLAC decoder (Android's own extractor gives apps only 16 bits); `player/FirEq.kt` is the FFT equalizer and the low-pass for the 88.2 / 176.4 → 44.1 kHz conversion.
- `player/ParamEq.kt` holds the parametric EQ bands, presets and maths (RBJ Audio EQ Cookbook filters).
- `player/MediaLibrary.kt` scans the phone's music and reads each song's kbps / kHz / channels / format.
- `player/Lyrics.kt` fetches lyrics from lrclib.net; `player/Updater.kt` checks GitHub Releases and installs updates.
- `player/PlayerController.kt` holds all player state and Winamp-style transport logic, plus the playlist and persistence code.
- `PlaybackService.kt` is the foreground service and its notification.
- `ui/Skin.kt` has the skins' colours and fonts. Add another skin here (square bevelled skins reuse the Classic layout via `isClassic`; the home-screen widget's drawables are `res/drawable/widget_*_<skin>.xml`).
- `ui/Widgets.kt` holds the bevels, buttons, sliders, LCD, marquee, visualizer and menus.
- `ui/MainWindows.kt` lays out the main window for each skin.
- `ui/EqWindow.kt` is the equalizer window (graphic sliders and the parametric graph); `ui/PlaylistWindow.kt` is the playlist window.
- `ui/SearchDialog.kt` and `ui/LyricsOverlay.kt` are the song search window and the lyrics view.

## Releases
Pushing a tag `vX.Y.Z` makes the GitHub Actions workflow (`.github/workflows/release.yml`) build a signed APK and publish it as a release, which the in-app update check then finds.

## What's new
- **1.17.2**: Skin card: hold the middle of the player (the record, a reel, the cassette, or the album art / visualiser in Classic Pixel, Chrome 2K and Graphite) to open a card with a picture of every skin; swipe left / right and tap to switch. RetroVinyl: swipe the record left for the next song, right for the previous one. Record style / Reel style are now in the ☰ menu only.
- **1.17.1**: Home-screen widget for RetroReel and RetroCassette: the reels with the tape and head (or the cassette) turning while it plays, the file type, rate and quality (standard / lossless / hi-res) beside it, the song above the controls; the background and keys follow each skin (Silver, Night, Clear Shell, Mixtape).
- **1.17.0**: New RetroCassette skin in two looks, Clear Shell and Mixtape: the tape winds from the left pack to the right one, turn a hub to seek, swipe the cassette to change song. RetroReel: the seek bar is now a volume slider; the head now carries the elapsed-time counter (white) and the tape bends round its face, then runs between the capstan and the pinch roller (landscape: head and capstan moved to match).
- **1.16.0**: New RetroReel skin (reel-to-reel tape deck) in two looks, Silver and Night: album cover on both hubs, reels that wind the tape left to right as the song plays, seek by turning a reel or pulling the tape, Reel style (plain / cover blur / colour / your photo), auto-ranging VU meters (Silver) or a neon spectrum (Night), shuffle / previous / play / next / repeat with a ☰ fold-out menu that also switches skins.
- **1.15.3**: RetroVinyl: new chrome tonearm (polished tube, brushed bearing, grooved counterweight, silver headshell with a slotted grille and finger lift). Drag the tonearm to seek: drop it on the record to play from that point (also starts a paused or stopped song), or lift it back to its rest to pause.
- **1.15.2**: USB DAC: 24-bit FLAC now really reaches the DAC in 24 bits (Android's FLAC extractor gave apps only 16; RetroPlay now reads the FLAC frames itself, checked bit-exact against each file's MD5). 88.2 and 176.4 kHz songs no longer stutter on DACs that don't take those rates: RetroPlay converts them to 44.1 kHz itself. Bigger buffer for hi-res songs (1 s), and the audio log is also kept in a file (Android/data/com.retroplay.player/files/audio-log.txt).
- **1.15.0**: RetroVinyl record styles: black, cover blur, 12 colours, or your own photo filling the whole record (picture disc), grooves kept; long-press the record to change it. The RetroVinyl playlist shows covers instead of song lengths. USB DAC: songs above 48 kHz no longer stutter with the equalizer on (RetroPlay now applies the EQ and balance itself for them), .
- **1.14.0**: Fidelity badge for every song (Hi-Res, Lossless, High Quality, Standard, Low, Live stream): under the album name in the Album Art window, under the seek bar in RetroVinyl. Tap it for the Audio Fidelity page: a 0-100 score card plus track info, decoder, resampler, DSP and output device (including the USB DAC's abilities). Internet radio now shows its format too. The empty visualizer no longer shows a striped band.
- **1.13.1**: RetroVinyl: the tonearm lands on the outer groove at once when a song starts (it lagged at the record's edge before) and follows the song from there.
- **1.13.0**: new RetroVinyl skin (turntable, portrait and landscape, full-screen see-through pages, its own widget). Full screen is now Off / On and covers portrait too, the camera strip included, in every skin. The Audio output and Help texts scroll.
- **1.12.3**: RetroPlay can be set as the default music player, and audio files can be opened with it ("Open with RetroPlay" plays the file at once).
- **1.12.2**: Landscape full screen also uses the strip beside the camera hole, so the windows fill the whole screen.
- **1.12.1**: Full screen (Options > Full screen: Off / In landscape / Always) hides the status and navigation bars; swipe from the edge to see them for a moment.
- **1.12.0**: Landscape layout for phones and tablets: main window with the playlist under it on the left, equalizer with a big album cover under it on the right (all three skins).
- **1.11.3**: USB DAC plug-in detection: plugging in switches to the DAC at once, unplugging pauses; optional automatic switch from Normal to the last USB mode.
- **1.11.2**: USB DAC modes are matched however the phone describes them (channel index masks, 32-bit float); the status says whether the phone offers bit-perfect at all; Share debug log includes the DAC's modes and RetroPlay's own audio log.
- **1.11.1**: file format shown on the main window (FLAC, MP3, AAC, ALAC, WAV …).
- **1.11.0**: USB DAC output modes (original sample rate and bit-perfect, Android 14+); parametric equalizer with a GEQ / PEQ switch; the equalizer now uses a 32-band DynamicsProcessing curve on Android 9+.
- **1.9.15**: Graphite seek and balance bars and spectrum peaks in silver.
- **1.9.14**: new Graphite skin.
- **1.9.13**: background update check with a notification.
- **1.9.12**: long-press songs to make a new saved playlist or add them to one.
- **1.9.3–1.9.11**: song search, lyrics view and LYRICS button, gradient seek bar, Share debug log, home-screen widget fixes.
- **1.9**: in-app updates from GitHub Releases.
- **1.8**: green / red balance bar, live-radio seek sweep, widget updates.
