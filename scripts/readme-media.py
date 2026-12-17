#!/usr/bin/env python3
"""
Build the README animation clips from the frames ReadmeMoments renders.

  ./gradlew :app:recordRoborazziDebug -Pscreenshots --tests '*ReadmeMoments*'
  python3 scripts/readme-media.py

For each moment it writes, under docs/media/:
  <name>.gif  a small looping crop for inline display (GitHub does not autoplay committed MP4s)
  <name>.mp4  the whole screen, H.264 + AAC, scored with the app's own sounds at the times the app played them
              (app/build/moments/<name>/sounds.csv, recorded from Mochi's sound runtime and the wheel's SoundPool)

Needs ffmpeg and Pillow. Sounds come from the merged debug assets (Mochi's mochi-sound/*.wav) and res/raw (the wheel's
lens click), so run a debug build or the screenshot test first.
"""
import csv
import os
import subprocess
import sys
import tempfile

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FRAMES = os.path.join(ROOT, "app/build/moments")
OUT = os.path.join(ROOT, "docs/media")
MOCHI = os.path.join(ROOT, "app/build/intermediates/assets/debug/mergeDebugAssets/mochi-sound")
RAW = os.path.join(ROOT, "app/src/main/res/raw")
FPS = 25

# name: crop box (x, y, w, h) in 1080 x 2340 screen pixels, GIF width, first/last frame used.
CLIPS = {
    # The wheel's outermost tile slots are cropped off: in the JVM render they can draw a doubled tile.
    "tick-swims-free": dict(crop=(80, 380, 920, 1060), gif_w=640, gif_fps=20),
    "badge-tick": dict(crop=(80, 380, 920, 940), gif_w=640, gif_fps=20),
    "koi-pond": dict(crop=(0, 530, 1080, 250), gif_w=900, gif_fps=20),
    "date-wheel": dict(crop=(80, 390, 920, 510), gif_w=720, gif_fps=25),
    "gooey-sheet": dict(crop=(0, 900, 1080, 1440), gif_w=540, gif_fps=20),
    "the-drop": dict(crop=(0, 250, 1080, 1640), gif_w=480, gif_fps=25),
}


def run(cmd):
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.returncode != 0:
        sys.exit(f"failed: {' '.join(cmd)}\n{r.stderr}")


def sound_file(cue):
    if cue.startswith("lens_tick"):
        return os.path.join(RAW, cue + ".wav")
    return os.path.join(MOCHI, cue + ".wav")


def build(name, spec):
    src = os.path.join(FRAMES, name)
    pattern = os.path.join(src, "f_%04d.png")
    n = len([f for f in os.listdir(src) if f.endswith(".png")])
    seconds = n / FPS
    x, y, w, h = spec["crop"]
    os.makedirs(OUT, exist_ok=True)

    # GIF: crop, two-pass palette, loop forever.
    with tempfile.TemporaryDirectory() as tmp:
        pal = os.path.join(tmp, "pal.png")
        vf = f"fps={spec['gif_fps']},crop={w}:{h}:{x}:{y},scale={spec['gif_w']}:-1:flags=lanczos"
        run(["ffmpeg", "-y", "-v", "error", "-framerate", str(FPS), "-i", pattern,
             "-vf", vf + ",palettegen=max_colors=128:stats_mode=diff", pal])
        run(["ffmpeg", "-y", "-v", "error", "-framerate", str(FPS), "-i", pattern, "-i", pal,
             "-lavfi", vf + "[x];[x][1:v]paletteuse=dither=bayer:bayer_scale=4:diff_mode=rectangle",
             "-loop", "0", os.path.join(OUT, name + ".gif")])

    # MP4: the whole screen at full size, scored with the recorded sounds.
    events = []
    csv_path = os.path.join(src, "sounds.csv")
    if os.path.exists(csv_path):
        with open(csv_path) as f:
            for row in csv.DictReader(f):
                path = sound_file(row["cue"])
                if os.path.exists(path):
                    events.append((int(row["ms"]), float(row["volume"]), float(row["rate"]), path))
    cmd = ["ffmpeg", "-y", "-v", "error", "-framerate", str(FPS), "-i", pattern]
    filters = []
    for i, (ms, vol, rate, path) in enumerate(events):
        cmd += ["-i", path]
        filters.append(
            f"[{i + 1}:a]aresample=48000,asetrate={round(48000 * rate)},aresample=48000,"
            f"volume={min(vol * 4.0, 1.0):.3f},adelay={ms}:all=1[s{i}]"
        )
    # A silent bed the length of the clip, so the audio track always spans the video.
    filters.append(f"anullsrc=r=48000:cl=mono,atrim=0:{seconds:.3f}[bed]")
    mix_in = "[bed]" + "".join(f"[s{i}]" for i in range(len(events)))
    filters.append(f"{mix_in}amix=inputs={len(events) + 1}:normalize=0:duration=first,alimiter=limit=0.89[a]")
    filters.append("[0:v]scale=1080:-2:flags=lanczos,format=yuv420p[v]")
    cmd += ["-filter_complex", ";".join(filters), "-map", "[v]", "-map", "[a]",
            "-c:v", "libx264", "-preset", "veryfast", "-crf", "24", "-r", str(FPS),
            "-c:a", "aac", "-b:a", "96k", "-movflags", "+faststart", "-t", f"{seconds:.3f}",
            os.path.join(OUT, name + ".mp4")]
    run(cmd)
    for ext in ("gif", "mp4"):
        p = os.path.join(OUT, f"{name}.{ext}")
        print(f"{p}: {os.path.getsize(p) / 1e6:.2f} MB, {seconds:.1f} s, {len(events)} sounds")


if __name__ == "__main__":
    names = sys.argv[1:] or list(CLIPS)
    for name in names:
        if os.path.isdir(os.path.join(FRAMES, name)):
            build(name, CLIPS[name])
        else:
            print(f"skip {name}: no frames")
