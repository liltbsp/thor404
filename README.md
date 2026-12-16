# THOR-404 v0.8.4

An SP-404-style sampler for the AYN Thor. Pads go on the bottom touchscreen, the editor goes on the top screen, and every stick, trigger and button does something.

## New in v0.8.13

**BRAKR rebuilt around your break.**

- **Load any break file.** LOAD › BROWSE FILES opens the file browser, and TO BRAKR (or X) loads any WAV or MP3 straight in. Silence before the first hit is trimmed. Pads and the starter breaks still load too.
- **Counted the jungle way.** BRAKR counts the bars so the break's snares land on beats 2 and 4. Then it speeds the break up to your tempo, so a 136 BPM break goes up about 4 semitones at 170. KEEP PITCH (SOUND tab) holds the original pitch instead.
- **New patterns: real edits of your break.** All 80 patterns (22 jungle, 21 intelligent, 22 DnB, 15 breakcore) are now cut from the break's own slices, so its ghost notes, hats and swing come through:
  - beat flips and three-eighth cuts;
  - snare pushes and half-time rolls;
  - reversed snares and pitched fills.

  Where a pattern asks for a kick or a snare, it uses the break's own hit nearest that spot. PATTERN with AMOUNT now re-cuts whole beats (swaps, eighth repeats, stutters, ghosts, pitch, fills) instead of swapping in single sounds.
- **Seamless joins.** Slices crossfade into each other, so the straight pattern plays your break back exactly. The old click and dip at every 16th are gone.
- **Edit any step's slice.** The lanes show each slice of the break by what it is (kick, snare or hat), with its number. The STEP tab has a SLICE knob for choosing which slice plays on that step.

## New in v0.8.12

**BRAKR KIT mode: chop your own sounds.** Switch BRAKR from BREAK to KIT (top-right of the top screen) and there's no break to slice. Instead you get eight slots: KICK, SNARE, HAT, GHOST, KICK 2, SNARE 2, HAT 2 and OPEN HAT.

- **Choosing sounds:** tap a slot to pick its sound from any pad, a slice of the loaded break, or the built-in Thor drums.
- **Arranging the chop:** you arrange it with all the same tools: the 80 patterns, PATTERN and FX, the lanes, the STEP tab, the performance pads, SOUND, TO PAD and TO KIT.
- **Empty slots:** KICK 2, SNARE 2 and HAT 2 fall back to the main sound, OPEN HAT falls back to HAT, and GHOST falls back to a quiet SNARE.
- **First switch to KIT:** the kit is filled from the markers you set on the break. If no break is loaded, it's filled with Thor drums.

**Set what every marker is.** In BREAK mode, tap any marker on the break to hear it and choose what it is: KICK, SNARE, HAT, OPEN HAT, GHOST or NOT A HIT. **OPEN HAT** is a new sound type in its own right: it shows on the HAT lane as O and is on the STEP tab, and PATTERN can drop it in.

## New in v0.8.11

**VSTS tab.** The menu has a new **VSTS** tile that holds every instrument: NOVA SYNTH, HI-SCORE, FORECAST, BRAKR and DIG. They're also in the page drawer, marked VST.

**FORECAST: a live-weather synth.** Type any city, or pick one from PLACES, and the city's current weather becomes the patch. Each part of the weather drives part of the sound, and the screen shows what each reading is doing:

- **Temperature:** brightness and the wavetable position.
- **Humidity:** reverb, chorus and the length of the tails.
- **Wind and gusts:** a wind layer you can hear, plus wobble and detune.
- **Wind direction:** the interval of osc B.
- **Rain:** a crackle layer of droplets, plus echoes.
- **Cloud:** darker tone and slower attack.
- **Pressure:** sub weight and the filter envelope.
- **Sky (clear, fog, rain, snow, thunder):** which wavetables are used and how much drive.
- **Day or night:** osc B's octave.

The weather updates every 10 minutes and the sound morphs to it slowly.

- **FREEZE** holds the current weather. While it's frozen, you can drag any reading to make up your own weather.
- **Favorite places:** tap the star to save the city you're on. Favorites sit at the top of PLACES and load straight away, with no search. Tap the star again to remove one.
- **SAVE PRESET** stores the weather with DEPTH, TEXTURE and octave. Saving with a name you've already used overwrites that preset. **PRESETS** lists them newest first and recalls the weather exactly as it was saved, frozen.
- **DEPTH** sets how far the weather pushes the sound, and **TEXTURE** sets how loud the wind and rain layers are.
- **MAKE SYNTH** puts the sound on the cursor pad.

Weather data comes from [Open-Meteo](https://open-meteo.com) (free, no account), so FORECAST needs an internet connection to fetch new weather.

**BRAKR: a break chopper for jungle and drum n bass.** LOAD a break from any pad, or from one of 8 starter breaks made on the Thor. BRAKR cuts it on the 16th grid, snaps the cuts to the real hits, and sorts the slices into kicks, snares and hats. You can tap any slice to hear it or to correct what it is.

- **Patterns:** 80 chop patterns: 22 jungle, 21 intelligent, 22 drum n bass and 15 breakcore. They include rolls, ghost notes, reversed and pitched snares, and slice-order edits.
- **PATTERN, AMOUNT and FX:** PATTERN rolls a new chop from the current genre, and the AMOUNT slider sets how wild it gets. FX scatters stutters, reverses, stretches and tape stops across the loop.
- **Lanes:** the KICK, SNARE, HAT, BREAK and FX lanes are editable. Tap a cell to place a hit.
- **STEP tab:** edit any step's hit, pitch, gate, reverse, repeats and FX.
- **Performance pads:** hold STUTTER, REVERSE, STRETCH or TAPE STOP while it plays. It stays in time with the sequencer.
- **SOUND tab:** a sample-rate fader from 44.1 down to 4 kHz (with an SP 26 kHz preset), plus filter, drive, bit crush, reverb and pitch. REPITCH speeds the break up the jungle way (pitch rises with tempo), or KEEP PITCH leaves it alone.
- **TO PAD** bounces the 2-bar loop, with the effects, onto the cursor pad.
- **TO KIT** puts the slices the chop uses onto the current bank's pads and writes the chop into the sequencer.

**Send pads to HI-SCORE.** The pads page's FN screen has a new **TO HS** tool. Tap a pad and its audio goes into a HI-SCORE sample slot. Tap TO HS again to switch between slot A and slot B. It goes to the HI-SCORE pad you last had open, or to the HI-SCORE sound you're building if you haven't put one on a pad yet.

**Overwrite save for projects.** THOR-404 now remembers which saved project you're working on. That's the one you loaded, or the one you last saved as, and it's still remembered after the app restarts.

- **SAVE PJ** (Y on the projects tab, or the menu tile) now asks whether to **OVERWRITE** that project with what you have now, **SAVE AS NEW** to keep it and save a new copy, or **CANCEL**.
- If the session has never been saved, SAVE PJ saves a new project the same way it always has.
- **SAVE & NEW** saves over your current project before it clears the session, so you don't end up with a duplicate.
- Renaming a project keeps it linked, and NEW PROJECT unlinks it.

## New in v0.8.10

**CUTOFF BANK mode.** The CUTOFF button now cycles through three settings: OFF, then CUT ALL, then CUT BANK.

- **CUT ALL** works the way CUTOFF did in v0.8.9: any pad hit cuts whatever pad is still playing.
- **CUT BANK** only lets pads cut pads in their own bank. A pads cut A pads, B pads cut B pads, and so on. A loop on bank B keeps playing while you play chops on bank A.

In both modes, hitting the same pad again restarts it from the top, and hits on the same step still play together. The setting saves with the project. Projects saved with CUTOFF on in v0.8.9 open in CUT ALL.

## New in v0.8.9

**SWING fixed, and a SWING knob.** Swing was only doing half of what it said: 62% sounded like 56%. It now works like an MPC. SWING% is the share of each 8th note that the first 16th gets, so 50% is straight, about 66% is a triplet feel, and 75% puts the off-beat 16th half a step late. The range now goes up to 80% for extra-heavy grooves.

The panel on the right of the sequencer's top screen has a SWING knob. Drag it up or down to change swing 1% at a time, or tap it to jump through 54/58/62/66/70/75%. The readout says STRAIGHT, LIGHT SHUFFLE, SHUFFLE, TRIPLET or HEAVY, and undo covers it.

**CUTOFF.** CUTOFF is an on/off switch, and you'll find it in the footer of the pads page and on the sequencer's bottom screen. When it's on:

- every pad hit cuts off the pad that's still playing, in any bank;
- hitting the same pad again cuts it and restarts it from the top of the chop;
- hits that land on the same sequencer step all play, so a kick and a hat on one step don't cut each other.

CUTOFF saves with the project, and the sequencer panel shows whether it's on.

## New in v0.8.8

**SWING knob and CUTOFF pads** (both reworked in v0.8.9, see above).

## New in v0.8.7

**HI-SCORE: a video-game lead synth + sampler.** It's a new page (MENU > HI-SCORE, or the page drawer). MAKE SYNTH puts the sound on the cursor pad, and from there it plays from pads, the piano roll and the sequencer, and saves with the project.

- **Oscillators:** two chip oscillators. Each can be PULSE (12.5–50% duty), 4-bit TRI, SAW (with 4-bit grit), LFSR NOISE (white or metallic) or a 32-step morphing TABLE. Each has octave, fine tune, level and unison.
- **Sample slots:** two one-shot layers, A and B, that play pitched with the keys. Tap a slot's name to pick from the 50-sound starter pack or any pad that holds audio. Each slot has PITCH, START, MIX and REVERSE.
- **Starter pack:** 50 sounds made on the Thor in six groups: bells, chip blips, vox, plucks, stabs and FX. They're also saved as WAVs in `Packs/HI-SCORE STARTER PACK`, so any pad can load them.
- **CRAFT:** six macro knobs: GLIDE, VIBRATO (chip-style, fades in), SPARKLE, CRUSH (bit and rate crush), SPACE and DRIVE.
- **CHORD LOCK:** each white key from C4 plays one of 8 chord slots. Edit a slot on the CHORDS tab by tapping keys, or use −1 / +1 / INVERT / +OCT. Six quick progressions (SAD BOY, PLUGG, JRPG TOWN, BOSS, DREAM, VICTORY) set all 8 slots at once.
- **WATERFALL arp:** arp notes keep ringing for RING steps, so they pile up into a wash. SWING and LATCH are on the ARP tab.
- **41 presets** in 8 groups: LEAD, PLUGG, ARP, BELL, PAD, BASS, CHIP and FX. Tap the preset name to choose one from a scroll wheel, or use X / Y to step through.

**ORBIT style.** SETTINGS > STYLE now has ORBIT, the circle-based take on Flat Y2K: pill buttons, round panels, orbit rings in the background and round stickers (planets, targets, eclipses). It works with all seven colour themes.

**DIG:**
- **REROLL** finds a new chop for the selected pad from the same record. It keeps the same length and kind, stays on the beat, and won't overlap the other pads. SHIFT+X does the same.
- **Pad modes:** the first button on the play row now cycles ONE-SHOT, GATE and CUT. In CUT mode, hitting a pad stops whatever the other pads are playing.

**Sequencer:** empty steps are tinted every other beat (each group of 4 steps), with a lighter tint every other bar, so beats and bars stand out on both screens.

## New in v0.8.6

**DIG gets its audio again.** YouTube started refusing DIG's own audio fetcher ("YOUTUBE WOULDN'T GIVE THE AUDIO"), so DIG now tries several places for each record, in this order:

1. **YouTube, through NewPipe Extractor.** This is the library the NewPipe app uses, and its team keeps it working as YouTube changes.
2. **YouTube, through DIG's old fetcher**, in case it still works for a video.
3. **archive.org**, for full tracks. It is best for older records.
4. **A 30-second iTunes preview.**
5. **A 30-second Deezer preview.**

- The NOW panel shows where the audio came from, for example `VIA YOUTUBE` or `VIA ITUNES PREVIEW · 30 S`.
- If nothing works for four records in a row, the error lists what each source said, for example `YT BOT CHECK · IA NONE · ITUNES NONE`. That makes the next fix quicker.
- **License:** NewPipe Extractor is GPL-3.0, so THOR-404 is now GPL-3.0 too (it was MIT).
- THOR-404 now needs Android 13 or newer, which is what the Thor runs.
- **COUNTRY and STYLE are scroll wheels now.** Tap either one, then drag or fling the list and tap the middle row or **PICK**. Tapping another row rolls the wheel to it. On the controller, D-pad ▲▼ steps, L1 / R1 jump 5, A picks and B closes.

## New in v0.8.5

**DIG: crate digging.** A new page (MENU > DIG, or the page drawer) pulls a random record from Discogs, splits it into stems on the Thor and chops it on the beat, ready to keep.

- **Where to dig:** pick a country, a style, a range of years, and how famous the record should be (hits ↔ obscure). **NEXT RECORD** (or X) digs up another one.
- **Discogs token:** DIG needs a free personal token. On discogs.com sign in, open **Settings > Developers** (`discogs.com/settings/developers`) and tap **Generate new token**. Copy it, then in THOR-404 open **DIG > SETUP > PASTE TOKEN**.
- **The audio** comes from the YouTube video linked to the record on Discogs. YouTube sometimes refuses. DIG then tries up to four records before it gives up and says so. **SETUP > DIG FROM > MY FILES** digs through your own Packs, Recordings and music folders instead.
- **Stems:** drums, bass and music are split on the Thor. Vocals are optional, under **SETUP > VOCALS**:
  - **OFF:** no vocal stem, quickest.
  - **QUICK:** takes seconds. It uses the stereo picture, so it can't split mono records.
  - **HQ:** a neural vocal splitter (MDX-Net Kim Vocal 2). It is much cleaner but takes a few minutes per record, and needs a one-time 67 MB download (**GET HQ MODEL**).
- **7 chops:** five loops (1, 2 or 4 bars), a break and a wild card, found from the record's tempo and key. Tap one on the waveform or the pads to hear it. M / S mutes or solos a stem.
- **Tempo and key:** chops lock to the project tempo. **TEMPO** cycles ½× / 2×. **KEY LOCK** off plays them like vinyl, with the pitch following the speed. **PITCH −/+** moves them a semitone.
- **Keep:** **KEEP > bank** puts the chops on pads 1-7 and 16 bars of each stem on pads 9-12 (undo works). **WAV OUT** saves them to `Packs/DIG artist - title`. **CRATE** (R1) lists the records from this session.
- **Clearance:** nothing is cleared. Clearing a sample before you release it is up to you.
- The app now asks for internet access (Discogs, YouTube and the model download only).

## New in v0.8.4

**This is the first public release.** THOR-404 is now on GitHub at `github.com/liltbsp/thor404`, and Obtainium can keep it updated. Version numbers restart here: 0.8.4 has everything from the earlier private builds (the 1.x numbers below), up to and including 1.8.5.

- **Install with Obtainium:** tap **Add App** and paste `https://github.com/liltbsp/thor404`. Each new version shows up as an update.
- **Signing:** releases are signed with the THOR-404 release key. A copy you installed from Android Studio has a different signature, so uninstall it once before the first Obtainium install.
- **Before you uninstall:** copy `Projects`, `Packs` and `Recordings` out of `Android/data/com.merchdept.thor404/files`, because uninstalling deletes that folder. Copy them back afterwards.
- **What's included:**
  - NOVA wavetable synth with 80 presets.
  - Undo / redo for the whole project.
  - NEW PROJECT, and SELECT + ◀ to open the page drawer.
  - Custom background pictures.
  - The playlist and the pattern sequencer.
  - Mixer, EQ, dynamics and limiter.
  - Four styles (Minimal, Chrome Y2K, Flat Y2K, Liquid Glass) and seven colour themes.
  - Button mode, stem split and the sample editor.

## New in v1.8.5

- **NEW PROJECT** (Menu > NEW PROJECT, or NEW PJ on the PROJECTS tab in Files). It asks first:
  - **SAVE & NEW:** saves the current session as a new project, then starts fresh.
  - **NEW WITHOUT SAVING:** starts fresh right away. Undo brings the old session back.
  - **CANCEL** (or B).
  - **A fresh session has:**
    - The default kit on bank A, with banks B-J empty.
    - Empty patterns, pattern sequencer and playlist.
    - The mixer reset, 92 BPM, C major.
  - **What stays:** theme, style, background pictures and button setup.
- **SELECT + ◀ opens the page drawer** from any page (hold SELECT, tap D-pad left). The drawer works with the controller:
  - ▲▼ picks a page.
  - A or ▶ opens it.
  - B, ◀ or SELECT closes it.

  SELECT on its own still opens the mode menu, now when you let go of it. Shift+SELECT still opens Files.
- **Version:** the APK builds as `thor404_v1.8.5.apk`.

## New in v1.8.4

- **Undo / redo for the whole project.** The arrows sit at the top right of the status bar, which is always visible:
  - **What it covers:**
    - Sequencer and piano-roll notes, pattern length, swing and half time.
    - The pattern sequencer and the playlist (clips, moves, resizes, track routing and mutes).
    - Mixer settings: faders, pan, sends, mute and solo, inserts and their settings, EQ, compressor and limiter.
    - Pads: loading, deleting, sample edits, pitch, gain, mode, keys and mute.
    - NOVA synth patches and knob moves.
    - Tempo and key.
  - **How steps work:**
    - A step is recorded when a gesture ends, so a knob drag or fader move is one step, not hundreds.
    - Undo shows what it undid (for example "UNDO · PATTERN 3", "UNDO · MIXER", "UNDO · SYNTH A06").
    - It keeps up to 100 steps. Making a new change after undoing clears the redo steps.
  - **Controller:** EXTRA 2 (Z / 2 / F2) is now project undo, and **Shift + EXTRA 2** redoes. A separate REDO function can be given to any extra button in Settings > EXTRA BUTTONS.
  - **Keyboard:** Ctrl+Z undoes, and Ctrl+Shift+Z or Ctrl+Y redoes.
  - **Memory:** samples you have replaced stay in memory so undo can bring them back, up to about 190 MB. Past that, the oldest steps are dropped.
  - **Loading a project** starts a fresh history.
  - **Not included:** themes, styles, background pictures and other settings.
  - The per-pad UNDO buttons in Sample Edit and Files still work as before.
- The "IN:" last-button readout moved from the status bar to the Settings page.
- **Version:** the APK builds as `thor404_v1.8.4.apk`.

## New in v1.8.3

- **Custom background pictures** (Settings > BACKGROUND, or the BACKGROUND tab on the bottom screen in Settings):
  - **Your own pictures:** choose a picture for the **top screen** and a separate one for the **bottom screen** from the system picture picker (gallery, downloads, any folder). CHANGE swaps a picture and REMOVE takes it off.
  - **ON BOTH:** OFF (each screen uses its own picture) · TOP PICTURE (the top picture on both screens) · BOTTOM PICTURE (the bottom picture on both). The picture is cropped to fit each screen's shape.
  - **FIT:** FILL (crop to fill the screen) · FIT (the whole picture, with the style background around it) · STRETCH.
  - **DIM:** darkens the picture behind the interface so text stays readable. On light Flat palettes it lightens it instead.
  - **PANELS:** SOLID · 80% · 60% · 40%. This sets how much of the picture shows through panels and pads.
  - **Styles:**
    - **Minimal and Flat:** panels turn translucent.
    - **Chrome:** panels become tinted LCD glass in a thin chrome rim.
    - **Liquid Glass:** stays frosted.
  - **Storage:** pictures are copied into the app, so you can move or delete the originals. Camera photos come in the right way up.
  - Settings are remembered between sessions. Flat stickers are hidden while a picture is showing.
- **Version:** the APK builds as `thor404_v1.8.3.apk`.

## New in v1.8.2

- **NOVA SYNTH page** (Menu > NOVA SYNTH or the page drawer). It is a wavetable synthesizer in the spirit of Serum, and any pad can become one.
  - **Engine:**
    - **Oscillators:** two morphing wavetable oscillators with 12 tables (BASIC, PWM, SAW STACK, VOWEL, DIGITAL, ORGAN, FM, GROWL, BELL, SYNC, SOFT, METAL), 8 frames each, band-limited so they don't alias. Each has up to 7-voice unison detune with stereo spread.
    - **Sub and noise:** a sine sub oscillator and a noise source.
    - **Filter:** LP 12 / LP 24 / band / high, with drive, envelope amount and key tracking.
    - **Envelopes:** an amp envelope and a mod envelope. The mod envelope drives wavetable position, pitch and cutoff.
    - **LFOs:** two LFOs (sine, triangle, saw, square, sample & hold), free or synced to the BPM. Each goes to WT POS, CUTOFF, PITCH, AMP or PAN.
    - **Voice:** glide and mono / legato, with 12-voice polyphony per pad.
    - **Arp and chords:** an arpeggiator (up, down, up/down, random; 1/8 to 1/32; 1-3 octaves; gate; LATCH) and chord memory (MAJ, MIN, 7ths, SUS, POWER, MIN9, STACK).
    - **FX rack:** distortion, chorus, ping-pong delay (dotted 1/8 at the song tempo) and reverb.
  - **80 presets** in 9 categories:
    - **LEAD (14):** supersaw, hyper lead, sync scream, acid, portamento and more.
    - **BASS (12):** reese, growl, wobble, 303, FM, neuro, rubber and more.
    - **SUB (6):** pure sub, 808 sub (with pitch drop), 808 distorted, slide sub and more.
    - **ARP (10):** trance, bell, chip, random, synthwave, 1/32 rush and more.
    - **CHORD (8):** house stab, super chord, lo-fi chord, trance stack and more.
    - **PAD (10):** warm pad, vowel pad, saw strings, shimmer, dark drone and more.
    - **PLUCK (8):** pop pluck, kalimba, marimba, harp, future pluck and more.
    - **KEYS (6):** e-piano, organ, clav, vibes, toy piano, soft keys.
    - **FX (6):** riser, downlifter, laser zap, noise sweep, siren, robot talk.
  - **Top screen (touch):**
    - Pages: OSC · FILTER · MOD · FX / ARP. Each page has knobs with live displays: a 3D wavetable view, the filter response curve, both envelopes and animated LFOs.
    - Drag a knob up or down to turn it. Double tap a knob to reset it to its default.
    - Drag across a wavetable to morph it. Drag on the filter curve to set cutoff (left / right) and resonance (up / down).
    - `<` and `>` step through all 80 presets.
  - **Bottom screen:**
    - Category tabs and the preset list. Tapping a preset plays a short preview.
    - A two-octave keyboard (multi-touch, slide between keys) with OCT − / +, HOLD and LATCH.
    - Footer: **MAKE SYNTH** puts the sound on the cursor pad. INIT starts from a blank patch, and PANIC stops everything.
  - **Synth pads:**
    - **Playing:** they play from the pad grid (held while pressed), the piano roll, button mode and the sequencer (note lengths are honoured, arps follow the BPM).
    - **Labels:** they show "SYNTH" on the pad grid.
    - **Mixer:** they play through their bank's mixer channel like any pad.
    - **Saving:** the full patch is saved with the project.
    - **Pitch:** bass and sub presets put the pad an octave down so pad hits land in the low end.
    - **Undo:** EXTRA 2 brings back the pad's previous sound.
  - **Controller:** D-pad ◀▶ picks a knob and ▲▼ turns it (Shift for fine). Either stick turns the selected knob. R1 changes page (Shift+R1 goes back). A plays C4. X and Y step through presets. B goes back.
- **Menu and page drawer** have a NOVA SYNTH entry.
- **Version:** the APK builds as `thor404_v1.8.2.apk`.

## New in v1.8.1

- **PLAYLIST page** (Shift+X three times, the page drawer, or Menu > PLAYLIST). An FL Studio style arrangement with 12 tracks of clips.
  - **Clip types:**
    - **Pattern clips** play a pattern. If the clip is longer than the pattern, the pattern repeats.
    - **Pad clips** play a pad's sample (its start to end region).
    - **File clips** play an audio file straight from your Packs, Recordings or device folders.
  - **Top screen (touch):**
    - Tap a lane to drop the current brush.
    - Drag a clip to move it in time or to another track, and drag its right edge to resize it.
    - Drag empty space to scroll and pinch to zoom.
    - Tap the ruler to set where playback starts.
    - Tap a track name to choose which mixer channel (A–J) its audio plays through, and tap M to mute the track.
    - Chips: PLAYLIST ON/OFF · DRAW/ERASE · SNAP (bar, beat, step) · FOLLOW · LOOP.
  - **Bottom screen:**
    - **PATTERNS:** the 32-pattern palette.
    - **PADS:** every bank. Tapping a pad previews it.
    - **FILES:** a themed file list. Tapping a file previews it and makes it the brush.
    - **CLIP:** the selected clip's controls: delete, duplicate, mute, nudge, length, track, trim, and EDIT (opens the pattern in the sequencer or the pad in Sample Edit).
  - **Controller:** D-pad moves a cursor (Shift moves the selected clip), A places or selects, X deletes, Y duplicates, the right stick scrolls and the left stick zooms.
  - **Playback:** when the playlist is ON, Start plays the arrangement, and it loops if LOOP is on. Pattern hits and audio clips are sample-accurate, and starting playback in the middle of an audio clip picks it up mid-way. Stopping fades playlist audio out.
  - The playlist is saved with the project. File clips remember the file's location and reload it.
  - Playlist and Pattern Seq take turns: turning one on turns the other off.
- **Bottom screen stretches to fit** the display instead of leaving empty borders. To change it: Settings > BOTTOM SCREEN > STRETCH or KEEP SHAPE.
- **Version numbers** now count 1.8.1, 1.8.2 and so on. The APK builds as `thor404_v1.8.1.apk`.

## New in v1.7

- **FLAT Y2K style** (Settings > STYLE): late-90s / early-2000s vector graphic design.
  - **Fields and panels:** flat colour fields with white panels and thick dark keylines.
  - **Shapes:** chamfered corners (top-left and bottom-right cut), with hard "sticker" shadows under anything lit.
  - **Type:** techno display type (Audiowide) and a clean grotesk for labels (Space Grotesk).
  - **Palettes:** each colour theme has its own light flat palette here: grey + safety orange (AMBER), pale lavender, monochrome print (WHITE), pink, cyan + grey (AQUA), pale blue line work (COBALT), and coral + maroon (RED).
  - **Stickers:** graphic pieces (circuit track, marching chevrons, dot capsules, hazard stripes, corporate small print) are placed only in empty space, so they never sit behind the interface. Barcode ticks and a halftone patch sit at the screen edges.
  - **WAVE:** becomes flat bands with keylines.
- **RED colour theme** (tail-light red on black) for every style. It's at its best with Chrome Y2K.
- **Chrome Y2K:** the tribal metal emblems were removed for a cleaner chassis.

## New in v1.6

- **CHROME Y2K style** (Settings > STYLE). Cold, hard, polished metal in the spirit of early-2000s media-player skins. It is deliberately the opposite of Liquid Glass: nothing is see-through.
  - **The body:** a bright chrome chassis with vertical bands of light, fine brushing, a cold sky reflection drifting across, and a thick chrome frame with corner screws around each screen.
  - **Panels and pads:** dark LCD screens set into chrome bezels. Their contents keep your colour theme.
  - **Buttons:** chrome pills with engraved dark labels. When on, they light up as **tail-light lenses**: saturated, lit from inside, with fine ribs and a hot highlight.
  - **Knobs and controls:** fader caps, XY dots and EQ nodes are chrome balls or jewel lenses.
  - **Type:** headings are chrome-plated wide type (Michroma). Labels use a tech face (Rajdhani). Numbers stay on the LCD with a backlight glow.
  - **Readability:** text that sits on bare chrome is automatically engraved in dark ink.
  - Visualizers play on a big dark screen set into the chrome.
- New bundled fonts: Michroma and Rajdhani, plus Audiowide and Space Grotesk in v1.7 (all SIL Open Font License, see `app/src/main/assets/OFL-*.txt`).

## New in v1.5

- **LIQUID GLASS style** (Settings > STYLE, or tap a style chip at the top of Settings):
  - **Backgrounds:** deep gradients lit from above, with soft glowing light ribbons drifting slowly behind both screens and floating bokeh.
  - **Panels:** smoked, frosted glass with a soft sheen and lit rims, so the glow shows through.
  - **Active controls:** glossy gel with a halo.
  - **Text:** light sans type, and big readouts glow.
  - **Pads:** send out a ripple when you hit them.
  - The style works with every colour theme, and the choice is saved.
- **Two new colour themes:** **AQUA** (cyan on deep teal) and **COBALT** (ice blue on deep blue-violet). There are six now. The WHITE theme turns navy blue in Liquid Glass.
- **WAVE visualizer** replaces PULSE in Perform. Glowing light ribbons ride the music:
  - The bass swells the wide back ribbon and the bright main one.
  - The mids and highs drive thinner shimmering strands.
  - The drift follows the tempo.
  - Every pad hit or transient sends a ripple and a spark along the wave.
  - It works in both styles.
- **Style row:** Settings has a STYLE row (◀▶ or A to change it). All four styles are built.

## New in v1.4

- **Pattern sequencer** (its own page: Shift+X twice, the page drawer, or PTN SEQ on the sequencer). Chain patterns into a song on a timeline.
  - **Top screen:**
    - Drag to scroll, pinch to zoom, tap a part to select it, tap **+** to add one.
    - Each part shows a mini preview of its pattern, and a playhead follows the song.
    - Below the timeline is a close-up of the selected part.
  - **Bottom screen:**
    - All 32 patterns as a palette: tap one to make it the "brush".
    - **ADD · INSERT · REPLACE**, **◀ MOVE · MOVE ▶ · DUP · DELETE**, and **ZOOM / CLEAR ALL**.
    - Footer: **SONG · FOLLOW · EDIT PTN · PLAY HERE · BACK**. PLAY HERE starts the song from the selected part.
  - **Controller:** D-pad ◀▶ picks a part, ▲▼ changes the brush, A adds after, Y inserts before, X deletes, Shift+◀▶ moves the part, right stick scrolls, left stick zooms.
- **Smooth scrolling step sequencer:**
  - The top-screen grid scrolls continuously instead of jumping a page at a time.
  - Drag or fling it, pinch to show 8–64 steps, or tap the overview strip to jump.
  - **FOLLOW** keeps the moving playhead in view.
  - The bottom pads show whichever bar is in view.
- **Mixer redesign:**
  - **Top screen** is volume only: 13 touch faders with meters and gain-reduction bars.
    - Drag with as many fingers as you like, and double-tap a fader for 0 dB.
    - Tap a channel name to select it. Small M / S buttons sit under each fader.
  - **Bottom screen** has pages for the selected channel:
    - **FX:** insert cards with touch XY pads, sends, and delay/reverb return settings.
    - **EQ:** a 6-band parametric EQ (low cut, 4 bands that can be bell/shelf/notch, high cut) with a live analyzer. Drag the numbered nodes to shape it.
    - **DYN:** a compressor with transfer curve, gain-reduction history, CLEAN/PUNCH/GLUE/SMASH styles, threshold, ratio, attack, release, knee, makeup (auto) and mix.
    - **LIMIT:** a look-ahead master limiter with a scrolling gain-reduction display and TRANSPARENT/PUNCHY/AGGRESSIVE styles, plus gain, ceiling, release and look-ahead.
    - **INFO:** pan, sends, peak meter and a summary of the strip.
  - These are modelled on how pro mixing plug-ins (FabFilter-style EQ, compressor and limiter) look and work. The DSP is original and the names are generic.
  - Every channel, including the delay and reverb returns, has its own EQ and compressor.
  - The limiter keeps the master under its ceiling (−0.3 dB by default). It replaces the old soft clip and adds 1.5 ms of look-ahead, which you can set to 0.
- **Tempo pop-up:** tap the BPM in the status bar on any page.
  - Top screen: the big BPM, which you can drag to scrub, ±0.1 / ±1 / ±10 buttons, TAP, and HALF TIME.
  - Bottom screen: presets **60, 70, 80 … 150**, HALF TIME, TAP, ±1, METRO, CANCEL and DONE.
  - **Half time** plays the sequencer, tempo-synced effects and metronome at half speed. It's saved with the project and shown as **½T** in the status bar.
- **Style setting:** Settings has a STYLE switch with the current look as **MINIMAL** (Liquid Glass arrived in v1.5).

## New in v1.3

- **More mixer FX:** every bank channel now has **two** effect slots, and MASTER has **three**, which process the whole mix before the stick FX. Tap an FX box on a channel strip to pick its effect. On the controller, **Shift+D-pad ▲▼** picks the slot, **X** picks its effect, and **Shift + left stick** sets its X / Y. The pad screen footer reads **< PAGE · PAGE > · FX SLOT · PICK FX · DLY TIME · BACK**.
- **Page drawer moved to the left edge:** swipe right from the left side of the top screen. A tap on the edge that isn't a swipe still reaches the page.
- **Name your saves:** after saving a project or a pack, a pop-up asks for a name. Type it on the themed keyboard on the bottom screen, or use the controller (D-pad + A types, X deletes, Y adds a space, Start saves, B keeps the automatic name). A USB or Bluetooth keyboard works too. If the name is taken, a number is added.
- **Button mode:** the **BTN MODE** toggle sits in the status bar on every page, just left of the IN readout. When it's on, the controller plays pads:

  | D-pad | Face buttons |
  | --- | --- |
  | ◀ = pad 1 · ▲ = pad 2 | X = pad 3 · Y = pad 4 |
  | ▼ = pad 5 · ▶ = pad 6 | A = pad 7 · B = pad 8 |

  Hold **L2** for pads 9–16. **Shift + any button** still does its usual Shift job. Select, Start, R1, R2, L3 and R3 keep working. With button mode on, the pads show which button plays them. You can also put the toggle on an extra button: Settings > Extra buttons > BUTTON MODE.
- **Visuals are easy to find:** Perform's top screen now has tabs for **BANK · SPECTRUM · TAPE · SCOPE · PULSE · HISTORY**. Tap a tab, swipe left/right on the top screen, press VIS on the pads, or use an extra button (NEXT VISUAL). The name pops up big when you switch. There are two new visuals: **PULSE**, where pads burst and ring as they play, and **HISTORY**, a scrolling overview of the master with bar lines.
- **Page toast moved left** so it doesn't cover the IN readout or the button toggle. It opens with an overshoot, a glow ring, two flashes and a light sweep.

## New in v1.2

- **Page drawer:** swipe in from the edge of the top screen (the left edge since v1.3; look for the thin amber handle) to open a list of every page. Tap one to go there, or press B / Select to close it.
- **Settings page** (Menu > SETTINGS, or the drawer):
  - four themes: **AMBER** (the classic), **LAVENDER** on black, **WHITE** on black, and **PINK** on magenta. Your choice is saved.
  - also holds mic monitor and level, extra-button setup, swap screens, tap tempo and the metronome
- **48-effect library**, laid out in six categories like the SP-404MKII:
  - **FILTER/MOD:** Filter+Drive, Super Filter, Isolator, Step Filter, Stopper, Chorus, Ensemble Chorus, Flanger, Phaser, Wah, Slicer, Tremolo/Pan, Chromatic PS, Ring Mod
  - **DELAY/SPACE:** Sync Delay, Tape Echo, Time Ctrl Delay, Echo Space, Afterimage, Reverb, Big Reverb, Big Delay, Cloud Delay
  - **LO-FI/VINYL:** Vinyl Sim 1, Vinyl Sim 2, Cassette Sim, Lo-Fi, Warm Saturator, Crusher, Resonator, Hyper Reso, Downer, Wave, Whirl
  - **DYN/EQ:** Equalizer, Compressor
  - **GLITCH:** Looper, Scatter, Back Spin, DJ Delay, plus the original Stutter, Tape Stop, Scratch and Delay Throw
  - **VOCAL/INPUT:** Auto Pitch, Vocoder, Harmony, Guitar Amp
- **Changing effects is quick:**
  - **Shift+L3 / Shift+R3** anywhere opens a picker for FX1 / FX2
  - the FX page shows category tabs, the effect grid, and an XY pad for live tweaking
  - each mixer channel can take any library effect as its insert
- **Mic input channel:** turn on MIC MON to hear the mic through its own effect (Auto Pitch, Vocoder, Harmony, Guitar Amp, or any other) at its own level. Recording while monitoring captures the processed signal. Vocoder and Harmony follow the key set in Piano Roll.
- **Longer patterns:** up to **16 bars (256 steps)**. LENGTH steps through 1 → 2 → 4 → 8 → 16 bars, BAR − / BAR + adds or removes one bar at a time, and **< BAR x/y >** flips between bars. The top screen shows which bar you're on.
- **Page toast:** the name of the new page now slides into the right end of the status bar with a quick flash and a draining underline, instead of a box in the middle of the screen.

**About the effect names:** Roland's own effect names (Ko-Da-Ma, Zan-Zou, JUNO, SX, 303/404 VinylSim, SBF, DJFX and so on) are trademarks, so a public GitHub release uses descriptive names: ECHO SPACE, AFTERIMAGE, ENSEMBLE CHORUS, BIG REVERB / BIG DELAY, VINYL SIM 1 / 2, STEP FILTER, LOOPER / DJ DELAY, WAVE (Ha-Dou) and WHIRL (To-Gu-Ro). They are original takes on the idea, not copies of Roland's algorithms.

## New in v1.1

- Amber Teenage Engineering / Serato look, with tone-tinted waveforms
- touch waveform editor on the bottom screen
- Shift map (hold L1)
- FN pad page and learnable extra buttons
- touch on the top screen
- global UNDO
- MIT license and a GitHub Actions release pipeline

A full button diagram for every page is on the design canvas (Controls page).

## Build and install

Same as before. In Android Studio: **File → Open** this folder, let Gradle sync, plug in the Thor (USB debugging on), and press **Run ▶**. Or run `./gradlew assembleDebug`; the APK is at `app/build/outputs/apk/debug/thor404_v0.8.4.apk`. For a release build use **Build → Generate Signed App Bundle / APK** or `./gradlew assembleRelease`, which writes `app/build/outputs/apk/release/thor404_v0.8.4.apk`. The name comes from `versionName` in `app/build.gradle.kts`.

## Getting around

| Control | Anywhere |
| --- | --- |
| **Select** | Mode menu (Perform, Sample Edit, Sequencer, Piano Roll, Mixer, FX, Stems, Files, Visual, Metronome, Save, Settings) |
| **Swipe from the left edge (top screen)** | Page drawer |
| **BTN MODE (status bar)** | Button mode: D-pad and face buttons play pads |
| **Shift+L3 / Shift+R3** | Pick the FX1 / FX2 effect |
| **Hold L1** | Shift, and after half a second the Shift map for this page |
| **EXTRA 1 / 2** | FN pad page / Undo (reassign in MENU > SETUP) |
| **Shift+Select** | File browser |
| **Start** | Play / stop the sequencer |
| **Shift+Start** | Arm live recording (starts playback) |
| **Shift+A / B / X / Y** | Jump to Perform / Mixer / Sequencer / Sample Edit |
| **L1** | Shift (double-tap to lock) |
| **R1** | Roll (L2 sets the rate) · **Shift+R1** Hold |
| **R2** | Lo-fi crusher on the master |
| **B** | Back to Perform from any editor |

## Perform

| Control | Action |
| --- | --- |
| Touch pads | Play (velocity follows L2) |
| A | Play the cursor pad |
| X (hold) / Y (hold) | Sample the mic / resample the master into the cursor pad |
| D-pad left / right | Bank · with Shift: previous / next pattern |
| D-pad up / down | Move the cursor pad · with Shift: BPM ±1 |
| Left / right stick | FX1 / FX2; click L3/R3 to latch · Shift+L3/R3 to pick a different effect |
| Shift + tap pad | Quantized hit (lands on the next step while playing) |
| Shift + L2 held + tap pad | Mute / unmute that pad |
| Shift + R2 held + tap pad | Arm delete, then A to delete (B cancels) |
| Pad screen | REC, RSMP, HOLD, ROLL, VIS (next visual), FN (MUTE / DELETE / QUANT / COPY / UNMUTE) |
| Top screen | Visual tabs: BANK, SPECTRUM, TAPE, SCOPE, WAVE, HISTORY. Tap a tab or swipe left/right |

## Sample Edit (Shift+Y)

- **Bottom screen (touch):** pinch to zoom, drag to scroll, drag the S / E / L handles, tap to place the cursor. PLAY mode plays the slice you tap. There's an overview strip, marker cards, and the buttons PLAY · SLICE+ · AUTO 16 · > BANK · UNDO.
- **Top screen:** whole-sample overview (tap it to jump), big readouts, and the tools as touch buttons:
  - **AUTO 16:** slice at the strongest hits
  - **GRID 16:** even slices
  - **CLEAR SLICES**
  - **SLICES > BANK:** send the slices to the next bank as 16 pads
  - **NORMALIZE, REVERSE, FADE IN/OUT:** apply to the start–end region
  - **CROP:** crop to start–end
  - **FIT TO BARS:** time-stretch the region to the nearest 1/4–16 bars at the current BPM, without changing pitch
  - **MODE:** one-shot, gate or loop
  - **PITCH ±, GAIN ±**
  - **KEYS:** make the pad chromatic
  - **UNDO**
- **Controller:**
  - left stick moves the selected marker · L3 next marker
  - right stick X scrolls, Y zooms · R3 zoom to fit
  - D-pad ◀▶ nudges the marker (Shift ×10) · ▲▼ picks a tool
  - A runs the tool · X (hold) auditions · Y adds a slice at the cursor · B back

## Sequencer (Shift+X)

- 32 patterns of up to 16 bars (256 steps), with 16 lanes. The top grid scrolls smoothly (drag, fling, pinch, FOLLOW), one per pad of the current bank. Hits from other banks keep playing.
- **A:** toggle the step at the cursor · **right stick / D-pad:** move the cursor · **X:** live record · **Y:** copy this bar to the next (adds a bar if needed)
- **Per-step settings ("locks"):** use left stick X to pick VELOCITY, PITCH, CHANCE, NUDGE (timing) or LENGTH, and left stick Y to change it. Steps with settings show a dot.
- **Pad screen:** 16 step buttons for the cursor lane, **< BAR x/y >** to flip between bars, **BAR − / BAR +**, then LENGTH (1/2/4/8/16 bars), SWING (50–80%), COPY PG, CLEAR (tap twice), SONG+ (add this pattern to the song), SONG (song mode on/off), METRO.
- **Changing pattern:** Shift+D-pad left/right. While playing, the change waits for the end of the current pattern.

## Piano Roll

- Plays the cursor pad as an instrument (it switches to KEYS automatically). A pad's original pitch is shown as C4.
- **Right stick / D-pad:** move in time and pitch (Shift: jump an octave or four steps) · **A:** add or delete a note · **X:** delete · **Y:** scale lock
- **Left stick:** X sets note length, Y sets velocity
- **Pad screen:** a 4×4 grid of notes locked to the scale, with OCT ±, SCALE (8 scales), ROOT, CHORD (triads), LOCK and CLR PAD. Arm Shift+Start while playing to record what you play.

## Mixer (Shift+B)

- **Top screen:** touch faders for banks A–J, DELAY, REVERB and MASTER. Drag to set the level and double-tap for 0 dB. Tap a name to select the channel. M / S sit underneath.
- **Bottom screen pages:** FX · EQ · DYN · LIMIT · INFO (see "New in v1.4"). Footer: ◀ CH · CH ▶ · MUTE · SOLO · BACK.
- **Signal flow:**
  - **Banks:** inserts > EQ > compressor > fader > sends.
  - **Returns:** EQ > compressor > fader.
  - **Master:** master FX > stick FX > lo-fi > EQ > compressor > fader > limiter.
- **Controller:**
  - **D-pad:** ◀▶ channel, ▲▼ level. Shift+◀▶ changes page, Shift+▲▼ picks the FX slot (or the EQ band).
  - **Face buttons:** A mute, Y solo. X picks an effect on the FX page, picks the next band on EQ, and turns the compressor on/off on DYN and the limiter on/off on LIMIT.
  - **Left stick:** level/pan. Shift + left stick sets the FX slot's X/Y.
  - **Right stick:** sends on FX/INFO, the band's freq/gain on EQ, threshold/ratio on DYN, and ceiling/gain on LIMIT.

## FX

- **Targets:** FX1 (left stick), FX2 (right stick), and INPUT (the mic channel). Tap a target card, or press **Y**, to choose which one you're editing.
- **Category tabs** along the top, the effect grid below them. **D-pad** moves (Shift+◀▶ changes category), **A** assigns the effect, **X** latches, **B** goes back.
- The **XY pad** on the bottom screen plays the selected effect by touch. Footer: FX1 · FX2 · INPUT · LATCH · MIC MON · BACK.
- Each effect shows what its X and Y axes do. Delays and reverbs are sends, so their tails ring out after you let go. Glitch effects record a short buffer and can be latched.

## Stems

- Splits the cursor pad's start–end region into **DRUMS, BASS, MELODIC** and **ORIGINAL**, on pads 1–4 of the next bank.
- **X:** split · **A:** play all four together · tap a stem (or **Y**) to mute it
- It uses classic harmonic/percussive separation, not AI, so vocals stay in MELODIC. A minute of audio takes a few seconds; set start/end in Sample Edit to split just a section.

## Files (Shift+Select)

Same as v0.3. Tabs for Packs, Recordings, Projects and Device. Tap a pad to load the selected sample, CHOP slices it across a bank, and PACK> loads a folder onto a bank. Formats: WAV/MP3/FLAC/OGG/M4A, up to 10 minutes per sample.

## Saving

Everything autosaves when you leave the app and comes back on the next launch. **Menu → SAVE**, or Y in the Projects tab, saves a new project and then asks you to name it. Projects store every pad (sample, markers, slices, mode, pitch, gain, keys, mute), all patterns, the song, swing, BPM, the key, the mixer, the inserts and every FX choice. Older v1.0 and v1.1 projects load fine, and their effects map to the nearest new ones. The theme is a device setting, so it isn't stored in projects. Files live in `Android/data/com.merchdept.thor404/files/`.

## Releases and Obtainium

The code lives at **github.com/liltbsp/thor404**. Every push to `main` builds the APK on GitHub Actions. Each new `versionName` becomes a GitHub Release (`v0.8.4`, `v0.8.5` …) with `thor404_v<version>.apk` attached and that version's "New in" notes from this README. Pushing again without a version bump replaces the APK on the existing release.

- **Obtainium:** tap **Add App** and paste `https://github.com/liltbsp/thor404`. Obtainium checks `/releases/latest` and offers each new version as an update.
- **Signing:** releases are signed with the THOR-404 release key, kept in the repository secrets `THOR_KEYSTORE_BASE64`, `THOR_KEYSTORE_PASSWORD`, `THOR_KEY_ALIAS` and `THOR_KEY_PASSWORD`. Keep the backup copy of the `.jks` file and its passwords somewhere safe. Without the same key, Android won't install an update over the app.
- **First switch:** builds you installed from Android Studio are signed with your debug key, so the first Obtainium install needs an uninstall. **Uninstalling deletes the app's folder** (`Android/data/com.merchdept.thor404`). Copy `Projects`, `Packs` and `Recordings` out of it first, then copy them back afterwards.
- **No secrets** (for example in a fork): builds still run and their APK is under **Actions → the run → Artifacts**, but no release is published.

## Not yet

AI vocal separation, stereo samples (everything is mono for now), MIDI in/out, and a C++/Oboe engine for even lower latency.
