"""Makes the platformer demos' sounds (F3-070) into core/assets/sounds. Run: python make_sounds.py"""
import math
import random
import struct
import wave
from pathlib import Path

SOUNDS = Path(__file__).parent / "core" / "assets" / "sounds"
RATE = 22050
LOUDEST = 0.8


def tone(seconds, start_hertz, end_hertz, decay, noise=0.0):
    """A tone that slides from one pitch to another and fades; noise from 0 to 1 is mixed in."""
    samples, phase, low = [], 0.0, 0.0
    count = int(RATE * seconds)
    for i in range(count):
        hertz = start_hertz + (end_hertz - start_hertz) * i / count
        phase += 2 * math.pi * hertz / RATE
        low += (random.uniform(-1, 1) - low) * 0.3
        fade = math.exp(-i / RATE * decay) * min(1.0, (count - i) / 200)
        samples.append((math.sin(phase) * (1 - noise) + low * noise) * fade)
    return samples


def melody(*notes):
    """Notes of (hertz, seconds), one after the other."""
    return [sample for hertz, seconds in notes for sample in tone(seconds, hertz, hertz, 5)]


def write(name, samples, volume=1.0):
    peak = max(abs(s) for s in samples)
    with wave.open(str(SOUNDS / (name + ".wav")), "wb") as file:
        file.setnchannels(1)
        file.setsampwidth(2)
        file.setframerate(RATE)
        file.writeframes(b"".join(struct.pack("<h", int(s / peak * LOUDEST * volume * 32767)) for s in samples))


if __name__ == "__main__":
    random.seed(70)
    SOUNDS.mkdir(parents=True, exist_ok=True)
    write("step", tone(0.07, 140, 90, 60, noise=0.8), 0.25)
    write("jump", tone(0.18, 300, 620, 12, noise=0.05), 0.5)
    write("land", tone(0.14, 130, 60, 30, noise=0.6), 0.6)
    write("coin", melody((988, 0.07), (1319, 0.22)), 0.6)
    write("hurt", tone(0.35, 420, 110, 7, noise=0.25))
    write("checkpoint", melody((523, 0.1), (659, 0.1), (784, 0.3)), 0.8)
    write("spring", tone(0.4, 180, 900, 6), 0.8)
    write("call", melody((440, 0.08), (554, 0.16)), 0.7)
    write("goal", melody((523, 0.13), (659, 0.13), (784, 0.13), (1047, 0.5)))
    write("crystal", melody((784, 0.09), (988, 0.09), (1175, 0.09), (1568, 0.35)), 0.7)
