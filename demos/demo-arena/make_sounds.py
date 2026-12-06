"""Generates demo-arena's small mono sound effects (F3-033) into core/assets/sounds. Run: python make_sounds.py"""
import math
import random
import struct
import wave

RATE = 22050
random.seed(33)


def write(name, samples):
    peak = max(abs(s) for s in samples) or 1.0
    with wave.open('core/assets/sounds/' + name, 'wb') as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(b''.join(struct.pack('<h', int(s / peak * 0.8 * 32767)) for s in samples))


def tone(seconds, f0, f1, decay, noise=0.0, square=False):
    out, phase, low = [], 0.0, 0.0
    n = int(RATE * seconds)
    for i in range(n):
        t = i / RATE
        f = f0 + (f1 - f0) * (i / n)
        phase += 2 * math.pi * f / RATE
        s = math.sin(phase)
        if square:
            s = 1.0 if s > 0 else -1.0
        low += (random.uniform(-1, 1) - low) * 0.3
        out.append((s * (1 - noise) + low * noise) * math.exp(-t * decay))
    return out


write('shot.wav', tone(0.12, 900, 300, 30, noise=0.35, square=True))       # the player's pistol: a short zap
write('enemy-shot.wav', tone(0.25, 320, 520, 12, noise=0.2))              # enemy shots: a rising whoop
write('hit.wav', tone(0.1, 180, 80, 40, noise=0.7))                       # a dull thud
write('death.wav', tone(0.55, 420, 60, 6, noise=0.45, square=True))       # an enemy going down
write('hurt.wav', tone(0.3, 220, 140, 9, noise=0.3, square=True))         # the player being hit
