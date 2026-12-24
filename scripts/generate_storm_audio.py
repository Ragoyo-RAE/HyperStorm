#!/usr/bin/env python3
"""Generate original, deterministic HyperStorm weather audio assets.

Uses only Python's standard library plus ffmpeg/libvorbis. Generated OGG files
are placed in Gradle's build directory, not committed as binary source files.
"""
import math
import os
import random
import shutil
import struct
import subprocess
import sys
import tempfile
import wave
from array import array

RATE = 22050
TAU = math.tau


def clamp(value, low=-1.0, high=1.0):
    return max(low, min(high, value))


def noise_buffer(seconds, seed):
    rng = random.Random(seed)
    return array("f", (rng.uniform(-1.0, 1.0) for _ in range(int(RATE * seconds))))


def lowpass(source, cutoff):
    alpha = 1.0 - math.exp(-TAU * cutoff / RATE)
    output = array("f")
    previous = 0.0
    for sample in source:
        previous += alpha * (sample - previous)
        output.append(previous)
    return output


def highpass(source, cutoff):
    low = lowpass(source, cutoff)
    return array("f", (sample - filtered for sample, filtered in zip(source, low)))


def gust_envelope(length, seed, base=0.38, swing=0.62):
    rng = random.Random(seed)
    points = [rng.uniform(0.2, 1.0) for _ in range(24)]
    output = array("f")
    span = length / (len(points) - 1)
    for index in range(length):
        point = min(len(points) - 2, int(index / span))
        fraction = (index - point * span) / span
        smooth = fraction * fraction * (3.0 - 2.0 * fraction)
        value = points[point] * (1.0 - smooth) + points[point + 1] * smooth
        output.append(base + swing * value)
    return output


def crossfade_loop(samples, fade_seconds=1.0):
    count = min(int(RATE * fade_seconds), len(samples) // 3)
    if count <= 0:
        return samples
    for index in range(count):
        mix = (index / count) ** 1.15
        samples[index] = samples[-count + index] * (1.0 - mix) + samples[index] * mix
    del samples[-count:]
    return samples


def normalize(samples, peak=0.82):
    maximum = max(abs(value) for value in samples) or 1.0
    scale = peak / maximum
    return array("f", (clamp(value * scale) for value in samples))


def write_ogg(name, samples, output_dir):
    samples = normalize(samples)
    os.makedirs(output_dir, exist_ok=True)
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as handle:
        wav_path = handle.name
    ogg_path = os.path.join(output_dir, name + ".ogg")
    try:
        with wave.open(wav_path, "wb") as wav_file:
            wav_file.setnchannels(1)
            wav_file.setsampwidth(2)
            wav_file.setframerate(RATE)
            frames = bytearray()
            for value in samples:
                frames.extend(struct.pack("<h", int(clamp(value) * 32767)))
            wav_file.writeframes(frames)
        subprocess.run([
            "ffmpeg", "-y", "-loglevel", "error", "-i", wav_path,
            "-c:a", "libvorbis", "-q:a", "3", ogg_path
        ], check=True)
        if os.path.getsize(ogg_path) < 1024:
            raise RuntimeError("Generated audio asset is unexpectedly small: " + name)
    finally:
        if os.path.exists(wav_path):
            os.remove(wav_path)


def make_wind():
    seconds = 10.0
    raw = noise_buffer(seconds, 101)
    low = lowpass(raw, 150)
    mid = lowpass(highpass(raw, 170), 1200)
    hiss = highpass(raw, 1600)
    envelope = gust_envelope(len(raw), 102, 0.30, 0.70)
    result = array("f")
    for index, time in enumerate(i / RATE for i in range(len(raw))):
        rumble = 0.08 * math.sin(TAU * (39.0 + 5.0 * math.sin(TAU * time / 7.5)) * time)
        result.append((0.63 * low[index] + 0.30 * mid[index] + 0.11 * hiss[index] + rumble) * envelope[index])
    return crossfade_loop(result, 1.2)


def make_rain():
    seconds = 10.0
    raw = noise_buffer(seconds, 201)
    high = highpass(raw, 550)
    bright = lowpass(high, 9500)
    low = lowpass(raw, 420)
    envelope = gust_envelope(len(raw), 202, 0.55, 0.38)
    result = array("f", ((0.78 * bright[index] + 0.12 * low[index]) * envelope[index]
                         for index in range(len(raw))))
    rng = random.Random(203)
    for _ in range(220):
        start = rng.randrange(0, len(result) - 1400)
        frequency = rng.uniform(850.0, 4200.0)
        amplitude = rng.uniform(0.035, 0.12)
        decay = rng.uniform(17.0, 48.0)
        phase = rng.uniform(0.0, TAU)
        for offset in range(1400):
            time = offset / RATE
            result[start + offset] += amplitude * math.exp(-decay * time) * math.sin(TAU * frequency * time + phase)
    return crossfade_loop(result, 1.0)


def make_tornado():
    seconds = 10.0
    raw = noise_buffer(seconds, 301)
    low = lowpass(raw, 260)
    mid = lowpass(highpass(raw, 260), 1700)
    grit = highpass(raw, 1900)
    result = array("f")
    for index in range(len(raw)):
        time = index / RATE
        modulation = 0.64 + 0.22 * math.sin(TAU * 0.19 * time) + 0.14 * math.sin(TAU * 0.43 * time + 1.1)
        sweep = 105.0 + 42.0 * math.sin(TAU * 0.075 * time) + 18.0 * math.sin(TAU * 0.21 * time)
        turbulent_tone = 0.20 * math.sin(TAU * sweep * time) + 0.09 * math.sin(TAU * sweep * 1.51 * time)
        result.append((0.78 * low[index] + 0.34 * mid[index] + 0.09 * grit[index] + turbulent_tone) * modulation)
    return crossfade_loop(result, 1.0)


def make_distant_thunder():
    seconds = 6.5
    raw = noise_buffer(seconds, 401)
    low = lowpass(raw, 210)
    mid = lowpass(highpass(raw, 210), 720)
    result = array("f")
    centers = ((0.65, 0.55, 0.62), (2.2, 0.82, 0.82), (4.2, 0.55, 1.05), (5.5, 0.25, 0.8))
    for index in range(len(raw)):
        time = index / RATE
        envelope = sum(amplitude * math.exp(-0.5 * ((time - center) / width) ** 2)
                       for center, amplitude, width in centers)
        envelope *= min(1.0, time / 0.20)
        result.append((0.82 * low[index] + 0.18 * mid[index]) * envelope)
    return result


def make_thunder_crack():
    seconds = 4.2
    raw = noise_buffer(seconds, 501)
    low = lowpass(raw, 185)
    bright = highpass(raw, 140)
    result = array("f")
    for index in range(len(raw)):
        time = index / RATE
        tail = math.exp(-time * 1.65)
        snap = math.exp(-0.5 * (time / 0.012) ** 2)
        echo = 0.38 * math.exp(-0.5 * ((time - 0.085) / 0.027) ** 2)
        secondary = 0.20 * math.exp(-0.5 * ((time - 0.31) / 0.060) ** 2)
        result.append((0.56 * bright[index] * tail + 0.70 * low[index] * math.exp(-time * 0.72))
                      * (0.35 + snap + echo + secondary))
    return result


def make_warning_siren():
    seconds = 8.0
    result = array("f")
    phase = 0.0
    for index in range(int(RATE * seconds)):
        time = index / RATE
        frequency = 790.0 + 185.0 * math.sin(TAU * time / 4.0)
        phase += TAU * frequency / RATE
        rotor = 0.91 + 0.09 * math.sin(TAU * 5.2 * time)
        tone = math.sin(phase) + 0.34 * math.sin(2.0 * phase + 0.15) + 0.13 * math.sin(3.0 * phase + 0.4)
        result.append((tone * rotor) * 0.78)
    return result


def main():
    if len(sys.argv) != 2:
        raise SystemExit("Usage: generate_storm_audio.py <output-directory>")
    if shutil.which("ffmpeg") is None:
        raise SystemExit("ffmpeg is required to encode the HyperStorm OGG sound assets.")
    output_dir = os.path.join(sys.argv[1], "assets", "hyperstorm", "sounds")
    assets = (
        ("storm_wind", make_wind),
        ("heavy_rain", make_rain),
        ("tornado_roar", make_tornado),
        ("distant_thunder", make_distant_thunder),
        ("thunder_crack", make_thunder_crack),
        ("warning_siren", make_warning_siren),
    )
    for name, generator in assets:
        write_ogg(name, generator(), output_dir)
        print("Generated", name + ".ogg")


if __name__ == "__main__":
    main()
