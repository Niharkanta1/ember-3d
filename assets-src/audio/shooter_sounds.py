"""Makes Ember Shooter's music loops and its newer effects (F3-051) from scratch: no samples, nothing downloaded.

Run from the repository root (needs ffmpeg with libvorbis for the music):
    python assets-src/audio/shooter_sounds.py games/ember-shooter/core/assets
Notes that ring past a loop's end are added to its start, so the loops join without a click.
"""
import array
import math
import os
import random
import subprocess
import sys
import wave

RATE = 32000
TAU = 2 * math.pi


def hz(midi):
    return 440.0 * 2 ** ((midi - 69) / 12)


class Loop:
    def __init__(self, bpm, bars):
        self.beat = 60.0 / bpm
        self.beats = bars * 4
        self.n = int(RATE * self.beat * self.beats)
        self.out = array.array('d', bytes(8 * self.n))

    def add(self, at_beat, samples):
        i = int(at_beat * self.beat * RATE) % self.n
        for s in samples:
            self.out[i] += s
            i += 1
            if i == self.n:
                i = 0


def pad(midi, seconds, gain):
    """A soft chord note: two slightly detuned voices with a slow swell."""
    f, n, out = hz(midi), int(RATE * (seconds + 0.8)), []
    for i in range(n):
        t = i / RATE
        env = min(1.0, t / 0.7) * min(1.0, (n - i) / RATE / 0.8)
        a, b = TAU * f * 0.997 * t, TAU * f * 1.003 * t
        out.append(gain * env * (math.sin(a) + math.sin(b) + 0.25 * math.sin(2 * a) + 0.12 * math.sin(3 * b)))
    return out


def pluck(midi, gain, decay=5.0, bright=0.5):
    f, out = hz(midi), []
    for i in range(int(RATE * 5.0 / decay)):
        t = i / RATE
        a = TAU * f * t
        env = min(1.0, t / 0.004) * math.exp(-t * decay)
        out.append(gain * env * (math.sin(a) + bright * math.exp(-t * decay * 2) * (math.sin(2 * a)
                                 + 0.6 * math.sin(3 * a))))
    return out


def bass(midi, seconds, gain, grit=0.4):
    f, n, out = hz(midi), int(RATE * seconds), []
    for i in range(n):
        t = i / RATE
        a = TAU * f * t
        env = min(1.0, t / 0.005) * min(1.0, (n - i) / RATE / 0.03) * math.exp(-t * 2.5)
        s = math.sin(a) + grit * (math.sin(2 * a) + 0.7 * math.sin(3 * a) + 0.5 * math.sin(4 * a))
        out.append(gain * env * math.tanh(1.4 * s))
    return out


def kick(gain):
    out, phase = [], 0.0
    for i in range(int(RATE * 0.28)):
        t = i / RATE
        phase += TAU * (48 + 110 * math.exp(-t * 32)) / RATE
        out.append(gain * math.sin(phase) * math.exp(-t * 13))
    return out


def noise(rng, seconds, decay, gain, low=0.0, tone=0.0):
    """A hit of noise; low 0..1 softens it, tone adds a body of that frequency."""
    out, last, soft = [], 0.0, 0.0
    for i in range(int(RATE * seconds)):
        t = i / RATE
        w = rng.uniform(-1, 1)
        soft += (w - soft) * (1 - low)
        s = soft - (last if low == 0 else 0)
        last = w
        if tone:
            s += 0.8 * math.sin(TAU * tone * t)
        out.append(gain * s * math.exp(-t * decay))
    return out


# chords as (bass, notes); one per bar
AM, F, C, G = (45, (57, 60, 64)), (41, (57, 60, 65)), (48, (55, 60, 64)), (43, (55, 59, 62))
DM, EM = (38, (57, 62, 65)), (40, (55, 59, 64))


def title():
    m = Loop(76, 8)
    for bar, (low, notes) in enumerate([AM, F, C, G, AM, F, DM, EM]):
        for note in notes:
            m.add(bar * 4, pad(note, 4 * m.beat, 0.10))
        m.add(bar * 4, pad(low - 12 + 12, 4 * m.beat, 0.12))
        for k, step in enumerate((0, 1, 2, 1, 0, 2, 1, 2)):
            m.add(bar * 4 + k / 2, pluck(notes[step] + 12, 0.13, 3.0))
    return m


def explore():
    m = Loop(92, 16)
    rng = random.Random(51)
    for bar, (low, notes) in enumerate([AM, AM, F, F, C, G, AM, AM, AM, EM, F, F, DM, EM, AM, AM]):
        for note in notes:
            m.add(bar * 4, pad(note - 12 if note > 60 else note, 4 * m.beat, 0.07))
        for b in (0, 2.5):
            m.add(bar * 4 + b, bass(low, 1.2 * m.beat, 0.20, 0.15))
        for k in range(8):
            if rng.random() < 0.42:
                m.add(bar * 4 + k / 2, pluck(rng.choice(notes) + 12, 0.11, 4.0))
        for b in (1, 3):
            m.add(bar * 4 + b, noise(rng, 0.06, 70, 0.035))
        m.add(bar * 4, kick(0.22))
    return m


def drums(m, rng, bar, hard):
    for b in range(4):
        m.add(bar * 4 + b, kick(0.5 if hard else 0.42))
        m.add(bar * 4 + b + 0.5, noise(rng, 0.05, 80, 0.07))
        if hard:
            m.add(bar * 4 + b + 0.25, noise(rng, 0.04, 100, 0.04))
            m.add(bar * 4 + b + 0.75, noise(rng, 0.04, 100, 0.04))
    for b in (1, 3):
        m.add(bar * 4 + b, noise(rng, 0.18, 22, 0.22, 0.45, 185))
    if bar % 4 == 3:
        for k in range(4):
            m.add(bar * 4 + 3 + k / 4, noise(rng, 0.12, 30, 0.12 + 0.03 * k, 0.45, 160 + 20 * k))


def fight():
    m = Loop(132, 16)
    rng = random.Random(52)
    for bar, (low, notes) in enumerate([AM, AM, F, G, AM, AM, F, EM, DM, DM, AM, AM, F, G, EM, EM]):
        for k in range(8):
            m.add(bar * 4 + k / 2, bass(low - (0 if k % 4 else 12) + (12 if k == 6 else 0), 0.45 * m.beat, 0.24))
        for b in (0, 1.5, 3):
            for note in notes:
                m.add(bar * 4 + b, pluck(note, 0.07, 9.0, 1.0))
        if bar % 2:
            for k, step in enumerate((2, 1, 0, 1)):
                m.add(bar * 4 + 2 + k / 2, pluck(notes[step] + 12, 0.11, 7.0, 0.8))
        drums(m, rng, bar, False)
    return m


def boss():
    m = Loop(144, 16)
    rng = random.Random(53)
    line = [40, 40, 41, 40, 40, 40, 43, 41, 40, 40, 41, 40, 45, 43, 41, 41]   # E with a flat second: the threat
    for bar, low in enumerate(line):
        for k in range(8):
            m.add(bar * 4 + k / 2, bass(low - 12 + (12 if k in (3, 6) else 0), 0.46 * m.beat, 0.28, 0.7))
        for note in (low + 12, low + 19):
            m.add(bar * 4, pad(note, 4 * m.beat, 0.07))
        for k, up in enumerate((24, 25, 24, 31) if bar % 2 else (24, 31, 30, 24)):
            m.add(bar * 4 + k * 0.75, pluck(40 + up, 0.12, 7.0, 1.0))
        drums(m, rng, bar, True)
    return m


def write_wav(path, samples, peak):
    top = max(abs(s) for s in samples) or 1.0
    with wave.open(path, 'wb') as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(array.array('h', (int(s / top * peak * 32767) for s in samples)).tobytes())


def effect(notes, gap, decay, bright=0.5):
    """Plucked notes one after another."""
    out = [0.0] * int(RATE * (gap * len(notes) + 5.0 / decay))
    for k, note in enumerate(notes):
        start = int(k * gap * RATE)
        for i, s in enumerate(pluck(note, 1.0, decay, bright)):
            out[start + i] += s
    return out


def roar():
    rng, phase, soft, out = random.Random(54), 0.0, 0.0, []
    for i in range(int(RATE * 1.1)):
        t = i / RATE
        phase += TAU * (150 * math.exp(-t * 1.6) + 38) * (1 + 0.04 * math.sin(TAU * 23 * t)) / RATE
        soft += (rng.uniform(-1, 1) - soft) * 0.12
        out.append(math.tanh(2.2 * math.sin(phase) + 2.0 * soft) * min(1.0, t / 0.03) * math.exp(-t * 3))
    return out


def main(assets):
    sounds, music = os.path.join(assets, 'sounds'), os.path.join(assets, 'music')
    write_wav(os.path.join(sounds, 'pickup.wav'), effect((81, 88), 0.05, 16), 0.35)
    write_wav(os.path.join(sounds, 'upgrade.wav'), effect((69, 73, 76, 81), 0.08, 7), 0.6)
    write_wav(os.path.join(sounds, 'clear.wav'), effect((64, 69, 76), 0.1, 5), 0.55)
    write_wav(os.path.join(sounds, 'phase.wav'), roar(), 0.95)
    for name, make, peak in (('title', title, 0.35), ('explore', explore, 0.35), ('fight', fight, 0.65),
                             ('boss', boss, 0.6)):
        loop = make()
        raw = os.path.join(music, name + '.wav')
        write_wav(raw, loop.out, peak)
        subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', raw, '-c:a', 'libvorbis', '-q:a', '3',
                        '-map_metadata', '-1', '-fflags', '+bitexact', '-flags:a', '+bitexact',
                        os.path.join(music, name + '.ogg')], check=True)
        os.remove(raw)
        print('%s: %.1f s' % (name, loop.n / RATE))


if __name__ == '__main__':
    main(sys.argv[1])
