"""Read-only desktop sanity check of the analyzer's feature heuristics.

Requires miniaudio. Android uses MediaCodec, so this is not a device decoder test.
Usage: python tests/analyze_local.py PATH_TO_MUSIC
"""
import math
import pathlib
import sys
import miniaudio


def inspect(path):
    rate = 8000
    pcm = miniaudio.decode_file(str(path), nchannels=1, sample_rate=rate)
    low = mid = prev_l = prev_m = prev_h = 0.0
    al = 1 - math.exp(-2 * math.pi * 180 / rate)
    am = 1 - math.exp(-2 * math.pi * 2200 / rate)
    frames, onsets = [], []
    l = m = h = 0.0
    count = 0
    for raw in pcm.samples:
        x = raw / 32768
        low += al * (x - low)
        mid += am * (x - mid)
        l += low * low
        m += (mid - low) ** 2
        h += (x - mid) ** 2
        count += 1
        if count == rate // 20:
            a, b, c = math.sqrt(l / count), math.sqrt(m / count), math.sqrt(h / count)
            frames.append(math.sqrt(a*a + b*b + c*c))
            onsets.append(max(0, a-prev_l) + max(0, b-prev_m) + max(0, c-prev_h))
            prev_l, prev_m, prev_h = a, b, c
            l = m = h = 0.0
            count = 0
    mean = sum(onsets) / len(onsets)
    centered = [v-mean for v in onsets]
    def corr(lag):
        a = sum(v*v for v in centered[lag:])
        b = sum(v*v for v in centered[:-lag])
        return sum(centered[i]*centered[i-lag] for i in range(lag, len(centered))) / math.sqrt(a*b) if a*b > 1e-16 else 0
    scores = {k: corr(k)+.5*corr(2*k)+.25*corr(3*k)-.12*abs(math.log2((1200/k)/115))
              for k in range(7, 21)}
    lag = max(scores, key=scores.get)
    refined = lag
    if 7 < lag < 20:
        a, b, c = scores[lag-1], scores[lag], scores[lag+1]
        den = a-2*b+c
        if abs(den) > 1e-9:
            refined += max(-.5, min(.5, .5*(a-c)/den))
    bpm = 1200 / refined
    width = 4 * 240 / bpm
    sections = [sum(frames[i:i+max(1, int(width*20))])/len(frames[i:i+max(1, int(width*20))])
                for i in range(0, len(frames), max(1, int(width*20)))]
    flat = len(sections) < 2 or max(sections) < .0001 or (max(sections)-min(sections))/max(sections) < .18
    return round(bpm, 1), len(sections), "flat" if flat else "variable"


if __name__ == "__main__":
    root = pathlib.Path(sys.argv[1])
    files = sorted(p for p in root.rglob("*") if p.suffix.lower() in {".mp3", ".wav", ".flac", ".m4a"})
    failures = 0
    for path in files:
        try:
            print(path.name, *inspect(path), sep=" | ", flush=True)
        except Exception as exc:
            failures += 1
            print(path.name, "FAILED", str(exc), sep=" | ", flush=True)
    print(f"Checked {len(files)} files, {failures} failures")
    sys.exit(bool(failures or not files))
