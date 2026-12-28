#!/usr/bin/env python3
"""The song of «Il tuo 2026» (28/12, Luca: «Usa una musica fatta da te»): written here note by note, so it is ours and needs
no licence. Dark synth in D minor, 96 beats a minute, 40 bars that start again without a seam: every tail goes round to the
beginning.

    python3 tools/make_recap_song.py song.wav     (numpy and scipy)
    ffmpeg -i song.wav -af loudnorm=I=-20:TP=-3:LRA=9 -ar 44100 -c:a libmp3lame -b:a 112k anno-synth.mp3

Quiet in the file itself: an iPhone does not let a page turn the volume down.
"""
import sys
import wave

import numpy as np
from scipy.signal import butter, sosfilt

RATE = 44100
STEP = 60 / 96 / 4
BARS = 40
LONG = int(round(BARS * 16 * STEP * RATE))
CHANCE = np.random.default_rng(2026)

# One chord a bar, eight bars: root of the bass, then the notes of the pad.
CHORDS = [
    (38, (50, 57, 60, 65)), (38, (50, 57, 60, 64)), (34, (50, 53, 58, 65)), (34, (50, 53, 57, 65)),
    (43, (50, 55, 58, 62)), (43, (50, 55, 57, 62)), (45, (49, 52, 57, 64)), (45, (49, 55, 57, 64)),
]
# The melody, over eight bars: step, note, length in steps.
MELODY = [
    (0, 69, 10), (12, 72, 4), (16, 76, 12), (28, 74, 4), (32, 77, 14), (48, 74, 8), (56, 72, 8),
    (64, 70, 10), (76, 74, 4), (80, 69, 14), (96, 73, 12), (108, 76, 4), (112, 81, 8), (120, 79, 8),
]


def hertz(note):
    return 440 * 2 ** ((note - 69) / 12)


def low(sound, cut, order=2):
    return sosfilt(butter(order, min(cut, 18000), "low", fs=RATE, output="sos"), sound)


def high(sound, cut, order=2):
    return sosfilt(butter(order, cut, "high", fs=RATE, output="sos"), sound)


def saw(freq, count, detune=0.0):
    """A sawtooth with its corners rounded (PolyBLEP), or it whistles."""
    step = freq * 2 ** (detune / 1200) / RATE
    phase = (CHANCE.random() + np.arange(count) * step) % 1
    out = 2 * phase - 1
    first, last = phase < step, phase > 1 - step
    near = phase[first] / step
    out[first] -= 2 * near - near * near - 1
    near = (phase[last] - 1) / step
    out[last] -= near * near + 2 * near + 1
    return out


def shape(count, attack, release):
    """Up in `attack` seconds, held, down in the last `release`."""
    out = np.ones(count)
    up, down = min(count, int(attack * RATE)), min(count, int(release * RATE))
    out[:up] *= np.linspace(0, 1, up) ** 2
    out[count - down:] *= np.linspace(1, 0, down) ** 2
    return out


class Track:
    """Two channels that go round: what passes the end is heard at the beginning."""

    def __init__(self):
        self.sound = np.zeros((2, LONG))

    def add(self, step, sound, gain, pan=0.0):
        at = (int(round(step * STEP * RATE)) + np.arange(len(sound))) % LONG
        self.sound[0, at] += sound * gain * np.sqrt((1 - pan) / 2)
        self.sound[1, at] += sound * gain * np.sqrt((1 + pan) / 2)

    def echo(self, steps, gain, times=4):
        dry = self.sound.copy()
        for n in range(1, times + 1):
            late = np.roll(dry, int(round(n * steps * STEP * RATE)), axis=1)
            self.sound += (late[::-1] if n % 2 else late) * gain ** n
        return self


def room(sound, seconds, cut):
    """A large dark room: noise that dies away, one for each ear."""
    count = int(seconds * RATE)
    out = np.zeros_like(sound)
    for ear in (0, 1):
        tail = low(CHANCE.standard_normal(count), cut) * np.exp(-6.9 * np.arange(count) / count)
        tail[: int(0.02 * RATE)] = 0
        tail /= np.sqrt(np.sum(tail ** 2))
        out[ear] = np.fft.irfft(np.fft.rfft(sound[ear]) * np.fft.rfft(tail, LONG), LONG)
    return out


def bars(*ranges):
    return [bar for first, last in ranges for bar in range(first, last)]


def pad():
    track = Track()
    count = int(17.5 * STEP * RATE)
    for bar in range(BARS):
        for i, note in enumerate(CHORDS[bar % 8][1]):
            for detune, pan in ((-9, -0.7), (0, 0), (8, 0.7)):
                sound = low(saw(hertz(note), count, detune), 1500 if 4 <= bar < 36 else 800)
                track.add(bar * 16, sound * shape(count, 0.35, 0.4), 0.10, pan * (1 if i % 2 else -1))
    return track.sound


def bass():
    track = Track()
    count = int(0.95 * STEP * RATE)
    fall = np.exp(-np.arange(count) / RATE / 0.07)
    for bar in bars((4, 28), (30, 38)):
        root = CHORDS[bar % 8][0]
        for step in range(16):
            note = root + (12 if step % 4 == 3 else 0)
            raw = 0.6 * saw(hertz(note), count) + 0.6 * saw(hertz(note), count, 11)
            sound = low(raw, 220) * 0.9 + low(raw, 1100) * fall * 0.7
            sound += 0.7 * np.sin(2 * np.pi * hertz(root) * np.arange(count) / RATE)
            track.add(bar * 16 + step, np.tanh(1.4 * sound) * shape(count, 0.003, 0.03), 0.5 if step % 4 else 0.36)
    return track.sound


def arpeggio():
    track = Track()
    count = int(1.6 * STEP * RATE)
    order = (0, 2, 1, 3, 2, 0, 3, 1)
    for bar in bars((0, 4), (8, 40)):
        notes = CHORDS[bar % 8][1]
        opened = 1400 if bar < 4 or bar >= 36 else 4000
        for step in range(16):
            note = notes[order[step % 8]] + (24 if step % 8 == 6 else 12)
            sound = low(saw(hertz(note), count) - saw(hertz(note), count, 4), opened)
            track.add(bar * 16 + step, sound * np.exp(-np.arange(count) / RATE / 0.09) * shape(count, 0.002, 0.02),
                      0.17 if step % 4 else 0.22, 0.5 if step % 2 else -0.5)
    return track.echo(3, 0.45).sound


def lead():
    track = Track()
    for first in (16, 24, 30):
        for step, note, length in MELODY:
            if first == 24 and step >= 64 or first == 30 and step >= 128:
                continue
            count = int(length * STEP * RATE)
            t = np.arange(count) / RATE
            swing = 0.12 * np.sin(2 * np.pi * 5.2 * t) * np.clip((t - 0.25) / 0.4, 0, 1)
            turn = 2 * np.pi * np.cumsum(hertz(note + swing)) / RATE
            sound = sum(np.sin(k * turn) / k for k in range(1, 9)) + 0.5 * sum(np.sin(k * turn * 1.004) / k for k in range(1, 7))
            track.add(first * 16 + step, low(sound, 2300) * shape(count, 0.03, 0.12), 0.17)
    return track.echo(6, 0.38, 3).sound


def drums():
    kick, others = Track(), Track()
    count = int(0.32 * RATE)
    t = np.arange(count) / RATE
    thump = np.sin(2 * np.pi * (46 * t + 115 * 0.035 * (1 - np.exp(-t / 0.035)))) * np.exp(-t / 0.13) * shape(count, 0.001, 0.05)
    count = int(0.26 * RATE)
    t = np.arange(count) / RATE
    noise = high(low(CHANCE.standard_normal(count), 6500), 900)
    snare = (0.5 * noise + 0.8 * np.sin(2 * np.pi * 185 * t) * np.exp(-t / 0.06)) * np.where(t < 0.17, 1, np.exp(-(t - 0.17) / 0.018)) * np.exp(-t / 0.16)
    count = int(0.05 * RATE)
    hat = high(CHANCE.standard_normal(count), 7500, 4) * np.exp(-np.arange(count) / RATE / 0.014)
    beats = []
    for bar in bars((8, 24), (30, 38)):
        for step in range(16):
            at = bar * 16 + step
            if step % 4 == 0:
                kick.add(at, thump, 0.95)
                beats.append(at)
            if step in (4, 12):
                others.add(at, snare, 0.42)
            if step % 2 == 0:
                others.add(at, hat, 0.22 if step % 4 else 0.11, 0.25)
    # Who plays under the kick steps aside for it.
    aside = np.ones(LONG)
    count = int(4 * STEP * RATE)
    dip = 1 - 0.6 * np.exp(-np.arange(count) / RATE / 0.11)
    for at in beats:
        aside[(int(round(at * STEP * RATE)) + np.arange(count)) % LONG] = dip
    return kick.sound, others.sound, aside


def song():
    kick, others, aside = drums()
    pads, basses, arps, leads = pad(), bass(), arpeggio(), lead()
    pads = np.stack([high(ear, 140) for ear in pads])
    wet = room(0.55 * pads + 0.5 * arps + 0.7 * leads + 0.35 * others, 2.6, 6500)
    mix = (0.8 * pads + 0.85 * basses + 0.75 * arps + wet * 0.8) * aside + leads * 0.85 + kick + others
    mix = np.tanh(0.9 * mix / np.percentile(np.abs(mix), 99.8))
    return 0.8 * mix / np.max(np.abs(mix))


if __name__ == "__main__":
    with wave.open(sys.argv[1], "wb") as out:
        out.setnchannels(2)
        out.setsampwidth(2)
        out.setframerate(RATE)
        out.writeframes((song().T * 32767).astype("<i2").tobytes())
