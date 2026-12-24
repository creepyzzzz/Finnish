#!/usr/bin/env python3
"""Generates the Day Melody notes (v0.28.0): eight pitched water-drop tones in C major pentatonic,
G4..C6, written to app/src/main/res/raw/melody_0.ogg .. melody_7.ogg (needs numpy + ffmpeg with libvorbis).

Each note: a short upward pitch glide at the onset (the "plip" of a drop meeting water), a sine body with a
soft octave and a faint glassy partial (2.76x), 3 ms attack and an exponential decay, 0.75 s long."""
import os, subprocess, wave
import numpy as np

SR = 44100
NOTES = [392.00, 440.00, 523.25, 587.33, 659.26, 783.99, 880.00, 1046.50]  # G4 A4 C5 D5 E5 G5 A5 C6
OUT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res", "raw")

def note(f):
    n = int(SR * 0.75)
    t = np.arange(n) / SR
    glide = 0.80 + 0.20 * (1 - np.exp(-t / 0.012))           # starts 20% flat, settles in ~30 ms
    phase = 2 * np.pi * np.cumsum(f * glide) / SR
    body = np.sin(phase) * np.exp(-t / 0.20)
    octave = 0.16 * np.sin(2 * phase) * np.exp(-t / 0.09)
    glass = 0.05 * np.sin(2.76 * phase) * np.exp(-t / 0.05)
    s = body + octave + glass
    attack = np.clip(t / 0.003, 0, 1)
    tail = np.clip((t[-1] - t) / 0.08, 0, 1)                   # no click at the end
    s *= attack * tail
    s /= np.max(np.abs(s))
    return (s * 0.85 * 32767).astype(np.int16)

os.makedirs(OUT, exist_ok=True)
for i, f in enumerate(NOTES):
    wav = f"/tmp/melody_{i}.wav"
    with wave.open(wav, "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes(note(f).tobytes())
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-c:a", "libvorbis", "-q:a", "5",
                    os.path.join(OUT, f"melody_{i}.ogg")], check=True)
print("ok")
