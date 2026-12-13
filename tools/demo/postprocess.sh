#!/bin/bash
# Post-process a raw take into the delivered demo files.
#   ./postprocess.sh raw.mp4 eddy_tv.mp4
# Steps: composite Eddy over the black dream window, cut the launch ring,
# add the About voiceover once, encode 60 fps, then make the 1080p upscale.
# See docs/demo-recording.md for how the timings below were measured.
set -eu
RAW="${1:?usage: postprocess.sh raw.mp4 eddy_tv.mp4}"
EDDY="${2:?usage: postprocess.sh raw.mp4 eddy_tv.mp4}"
VOICE="$(cd "$(dirname "$0")/../.." && pwd)/app/src/main/res/raw/about_voice.ogg"

# Measured on the take that was delivered. Re-measure if the sequence changes.
EDDY_AT=78.70      # dream black window starts here
VOICE_AT=94660     # ms, About voiceover start
RING_A=50.38       # launch-ring cut, in -> out
RING_B=51.12
DUR=122.83         # final duration

ENC=(-c:v libx264 -preset medium -crf 17 -pix_fmt yuv420p -profile:v high
     -level 4.0 -x264-params aq-mode=3 -r 60 -g 120
     -c:a aac -b:a 160k -movflags +faststart)

# 1) composite Eddy, add voice, cut the ring, encode 720p60
ffmpeg -y -v error -i "$RAW" -i "$EDDY" -i "$VOICE" -filter_complex "\
[0:v]trim=0:${RING_A},setpts=PTS-STARTPTS[p1];\
[0:v]trim=${RING_B},setpts=PTS-STARTPTS[p2];\
[p1][p2]concat=n=2:v=1:a=0,fps=60[base];\
[1:v]scale=1280:720,setsar=1,trim=0:8,setpts=PTS-STARTPTS+${EDDY_AT}/TB[ed];\
[base][ed]overlay=0:0:eof_action=pass:repeatlast=0[v];\
[2:a]adelay=${VOICE_AT}:all=1,apad[a]" \
  -map "[v]" -map "[a]" "${ENC[@]}" -t "$DUR" demo_720p60.mp4

# 2) 1080p variant: upscale of the 720p60 master
ffmpeg -y -v error -i demo_720p60.mp4 \
  -vf "scale=1920:1080:flags=lanczos,setsar=1" \
  -c:v libx264 -preset medium -crf 17 -pix_fmt yuv420p -profile:v high -level 4.2 \
  -x264-params aq-mode=3 -r 60 -g 120 -c:a copy -movflags +faststart \
  demo_1080p60_upscaled.mp4

ls -l demo_720p60.mp4 demo_1080p60_upscaled.mp4
