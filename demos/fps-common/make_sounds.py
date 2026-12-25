"""Makes the shooters' sounds (F3-163, F3-164): noise, knocks and hums, nothing recorded. Run it with Python and numpy, such as
Blender's:  blender --background --python demos/fps-common/make_sounds.py
"""
import wave
from pathlib import Path

import numpy as np

OUT = Path(__file__).parent / "core/assets/sounds"
RATE = 32000
RND = np.random.default_rng(163)


def t(seconds):
    return np.arange(int(seconds * RATE)) / RATE


def noise(seconds, low=20.0, high=12000.0):
    n = int(seconds * RATE)
    f = np.fft.rfft(RND.standard_normal(n))
    hz = np.fft.rfftfreq(n, 1 / RATE)
    f *= 1 / (1 + (low / np.maximum(hz, 1)) ** 4) / (1 + (hz / high) ** 4)
    out = np.fft.irfft(f, n)
    return out / np.abs(out).max()


def fall(seconds, half, attack=0.0005):
    x = t(seconds)
    return 0.5 ** (x / half) * np.minimum(1, x / attack)


def knock(seconds, tones, half):
    x = t(seconds)
    return sum(a * np.sin(2 * np.pi * hz * x + i) * 0.5 ** (x / (half / (1 + i * .4))) for i, (hz, a) in enumerate(tones))


def at(length, *parts):
    out = np.zeros(int(length * RATE))
    for start, sound in parts:
        i = int(start * RATE)
        n = min(len(sound), len(out) - i)
        out[i:i + n] += sound[:n]
    return out


def echo(sound, seconds, strength, half):
    tail = noise(seconds, 80, 2500) * fall(seconds, half, 0.02) * strength
    wet = np.fft.irfft(np.fft.rfft(sound, len(sound) + len(tail)) * np.fft.rfft(tail, len(sound) + len(tail)))
    out = np.pad(sound, (0, len(tail))) + wet / max(1e-9, np.abs(wet).max()) * strength * np.abs(sound).max()
    return out


def shot(body, crack, boom, seconds=0.35):
    x = t(seconds)
    thump = np.sin(2 * np.pi * (body * x + 40 * 0.03 * (1 - np.exp(-x / 0.03)))) * fall(seconds, 0.035)
    return np.tanh((noise(seconds, 300, 9000) * fall(seconds, crack) * 1.6 + thump * boom
                    + noise(seconds, 60, 900) * fall(seconds, crack * 4) * 0.9) * 1.8)


def save(name, sound, loud=0.9):
    sound = sound / np.abs(sound).max() * loud
    sound[-200:] *= np.linspace(1, 0, 200)
    OUT.mkdir(parents=True, exist_ok=True)
    with wave.open(str(OUT / (name + ".wav")), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes((sound * 32767).astype("<i2").tobytes())


def click(pitch, strength=1.0):
    return (noise(0.05, 900, 9000) * fall(0.05, 0.004) + knock(0.05, ((pitch, .5), (pitch * 2.3, .3)), 0.008)) * strength


def main():
    save("rifle", echo(shot(95, 0.018, 1.0), 0.7, 0.25, 0.12))
    save("pistol", echo(shot(130, 0.014, 0.8, 0.25), 0.5, 0.2, 0.09), 0.8)
    save("marksman", echo(shot(65, 0.03, 1.4, 0.5), 1.3, 0.35, 0.25))
    save("enemy-rifle", echo(shot(110, 0.022, 0.9), 0.8, 0.4, 0.15), 0.75)
    save("heavy", echo(shot(55, 0.028, 1.5, 0.4), 0.9, 0.35, 0.18))
    save("mag-out", at(0.35, (0.0, click(1400)), (0.09, noise(0.16, 700, 5000) * fall(0.16, 0.05, 0.03) * .35)), 0.4)
    save("mag-in", at(0.35, (0.0, noise(0.12, 700, 5000) * fall(0.12, 0.05, 0.04) * .3), (0.12, click(700, 1.4)),
                      (0.13, knock(0.1, ((260, .8),), 0.02))), 0.5)
    save("bolt", at(0.4, (0.0, click(1800)), (0.03, noise(0.12, 900, 7000) * fall(0.12, 0.06, 0.02) * .3), (0.19, click(1100, 1.5)),
                    (0.195, knock(0.12, ((420, .6),), 0.02))), 0.5)
    save("empty", click(2100), 0.35)
    save("case", at(0.5, *[(s, knock(0.12, ((5200, .5), (7900, .4), (3100, .2)), 0.012) * a)
                           for s, a in ((0, 1), (.09, .6), (.15, .4), (.19, .25), (.22, .15))]), 0.25)
    save("hit-metal", knock(0.35, ((900, .6), (1730, .5), (2900, .4), (4100, .2)), 0.05) + np.pad(click(1500), (0, int(.35 * RATE) - len(click(1500)))), 0.5)
    save("hit-body", noise(0.15, 60, 900) * fall(0.15, 0.025), 0.6)
    save("hurt", at(0.3, (0, noise(0.25, 50, 600) * fall(0.25, 0.05)), (0, knock(0.25, ((90, 1), (140, .4)), 0.06))), 0.7)
    save("blast", echo(np.tanh((noise(1.2, 25, 1600) * fall(1.2, 0.14) * 2 + knock(1.2, ((42, 1.5), (61, .7)), 0.2)) * 1.6), 1.6, 0.4, 0.3), 0.95)
    for i in range(3):
        save(f"step-{i + 1}", at(0.22, (0, noise(0.09, 120, 1500 + 500 * i) * fall(0.09, 0.014)),
                                 (0.05 + i * .008, noise(0.1, 700, 4500) * fall(0.1, 0.02) * .25)), 0.3)
    save("throw", noise(0.25, 300, 2500) * np.sin(np.pi * np.minimum(1, t(0.25) / 0.25)) ** 2, 0.25)
    save("pin", click(3200), 0.3)
    save("bounce", knock(0.15, ((620, .7), (1500, .4)), 0.02) + noise(0.15, 300, 3000) * fall(0.15, 0.008), 0.4)
    save("gate", (noise(3.2, 40, 900) * 0.5 + np.sign(np.sin(2 * np.pi * 48 * t(3.2))) * 0.25
                  + noise(3.2, 900, 4000) * 0.12 * (np.sin(2 * np.pi * 7 * t(3.2)) > .4)) * np.minimum(1, (3.2 - t(3.2)) / .3)
         * np.minimum(1, t(3.2) / .2), 0.55)
    save("switch", at(0.3, (0, click(500, 1.5)), (0.1, click(800))), 0.5)
    save("saved", at(0.7, (0, knock(0.6, ((660, .5),), .12)), (0.12, knock(0.55, ((990, .5),), .14))), 0.3)
    hum = sum(np.sin(2 * np.pi * hz * t(8) + i) * a for i, (hz, a) in enumerate(((50, .5), (100, .35), (150, .1), (75, .12))))
    wind = noise(8, 60, 500) * (0.6 + 0.4 * np.sin(2 * np.pi * t(8) / 8))
    sound = (hum * 0.12 + wind * 0.5)
    fade = np.linspace(0, 1, RATE)   # its end goes over into its beginning
    sound[:RATE] = sound[:RATE] * fade + sound[-RATE:] * (1 - fade)
    save("air", sound[:-RATE], 0.3)


main()
