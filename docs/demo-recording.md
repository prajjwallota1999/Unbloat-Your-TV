# Demo recording recipe

How the launcher demo video was produced, kept here so the same motion can be
re-recorded without re-deriving it. Scripts live in `tools/demo/`.

## The motion (exact order and timing)

This is the sequence that was recorded. Timings are the ones used in
`tools/demo/sequence.sh`; they are what makes the edit points line up.

1. **Kapil app** — open, hold 2 s, BACK to home.
2. **Tiles** — DOWN into the tile row, then LEFT×3 to the first tile, then
   RIGHT once per tile at 1 s each until the **ADD** tile is reached, then a
   sudden LEFT×5 back to the start of the row.
3. **MENU** — DOWN, OK. The panel opens focused on **All apps**.
   - All apps: OK, 1.5 s, HOME.
   - Settings: DOWN, OK, 1.5 s, UP+DOWN, OK, wait for the settings window, 1 s, HOME.
   - Screensaver Picker: DOWN, OK, 1.5 s, UP+DOWN+DOWN, OK, wait for the
     picker window, 1 s, HOME.
4. **Eddy dream** — set `screen_off_timeout` to 4000, wait for
   `mWakefulness=Dreaming`, then hold for the whole 8 s clip, wake, HOME,
   restore `screen_off_timeout` to 65000.
5. **About** — UP×2, RIGHT, OK. Stay 23 s so the voiceover finishes exactly
   once, BACK, then 2 s on home and stop.

## Input rules (important)

- **Directions** go through `sendevent /dev/input/event4` — instant, no
  delivery latency. Codes: UP 103, DOWN 108, LEFT 105, RIGHT 106.
- **OK / BACK / HOME** must go through `input keyevent` (23 / 4 / 3).
  `sendevent` codes for these do not trigger the launcher's handlers.
- `input keyevent` costs ~2 s of delivery time. Video time ≈ tap time + ~2.7 s.
- **Leaving a launched option uses HOME, not BACK.** BACK leaves a stale
  focus state in the menu.
- Run the device sequence in the **foreground** of `adb shell`. Backgrounding
  it let two instances interleave and produced a scrambled take.

## Capture

1080p capture on this TV tops out around 24 fps; 720p reaches ~52–57 fps.
Native 720p is therefore the only route to real 60 fps motion.

```sh
adb shell screenrecord --time-limit 180 --size 1280x720 --bit-rate 30M /sdcard/raw.mp4
```

Start the recorder, wait 2 s, confirm `screenrecord` is in `ps -A`, then run
the sequence script. Stop with `pkill -INT screenrecord` and wait ~4 s before
pulling the file.

## Post-processing

1. **Composite Eddy.** The dream layer is hardware-composited, so the capture
   shows black. Overlay `eddy_tv.mp4` (1920×1080, 30 fps, 8.000 s) onto the
   measured black window.
2. **Cut the launch ring.** The launcher's app-open circle reveal shows up as a
   ring. Cut it out rather than masking: the ring sat at 50.45–50.85 s, so the
   cut was 50.38 → 51.12 s.
3. **Add the voiceover** with `adelay` at the About timestamp, then `apad`.
4. **Encode** at 60 fps:

```sh
ffmpeg -i in.mp4 -c:v libx264 -preset medium -crf 17 -pix_fmt yuv420p \
  -profile:v high -level 4.0 -x264-params aq-mode=3 -r 60 -g 120 \
  -c:a aac -b:a 160k -movflags +faststart out.mp4
```

5. **1080p variant** is an upscale of the 720p60 master:
   `scale=1920:1080:flags=lanczos,setsar=1`.

## Known limits

- The 1080p capture is capped at ~24 fps by the encoder; 720p60 is the honest
  smooth master.
- Fine text and the home gradient are smeared by the hardware encoder. Mild
  `hqdn3d`+`unsharp` gains little; `cas` amplifies blocking. No sharpening is
  applied to the delivered files.
- Always restore `screen_off_timeout` to 65000 afterwards.
