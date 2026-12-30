"""Reproducible offline acoustic wake-word smoke test (not a physical phone test).

Requires Python vosk (pip install vosk) and FFmpeg with the flite filter.
The official, version-pinned model is fetched once into a temporary directory;
synthetic audio is generated locally. No microphone or user audio is used.
"""
import hashlib
import json
import re
import subprocess
import tempfile
import urllib.request
import wave
import zipfile
from pathlib import Path

from vosk import Model, KaldiRecognizer, SetLogLevel

URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
SHA = "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498"
SIZE = 41205931
GRAMMAR = ["hey nexus", "okay nexus", "hey next", "okay next", "hey next us",
           "okay next us", "hey necks", "okay necks", "hey", "okay", "nexus", "[unk]"]
EXPECTED = {"hey nexus", "okay nexus", "ok nexus"}
PHRASES = {"Hey Nexus": True, "Okay Nexus": True, "Hey next": False,
           "Okay next": False, "Nexus": False, "hello there": False}
VOICES = ("awb", "kal", "kal16", "rms", "slt")


def matches(result):
    text = re.sub(r"\s+", " ", result.get("text", "").strip().lower())
    words = result.get("result", [])
    return (text in EXPECTED and 2 <= len(words) <= 3 and
            all(0.65 <= w.get("conf", 0) <= 1 for w in words))


def main():
    SetLogLevel(-1)
    with tempfile.TemporaryDirectory(prefix="nexus-wake-test-") as tmp:
        root = Path(tmp)
        archive = root / "model.zip"
        urllib.request.urlretrieve(URL, archive)
        assert archive.stat().st_size == SIZE
        assert hashlib.sha256(archive.read_bytes()).hexdigest() == SHA
        # Archive is verified above; still reject traversal.
        with zipfile.ZipFile(archive) as z:
            for file in z.namelist():
                assert (root / file).resolve().is_relative_to(root.resolve())
            z.extractall(root)
        model = Model(str(root / "vosk-model-small-en-us-0.15"))
        positives = found = negatives = rejected = 0
        for voice in VOICES:
            for phrase, positive in PHRASES.items():
                wav = root / "speech.wav"
                subprocess.run([
                    "ffmpeg", "-loglevel", "error", "-f", "lavfi", "-i",
                    f"flite=text='{phrase}':voice={voice}", "-af", "apad=pad_dur=1",
                    "-ar", "16000", "-ac", "1", "-c:a", "pcm_s16le", "-y", str(wav)
                ], check=True)
                decoder = KaldiRecognizer(model, 16000, json.dumps(GRAMMAR))
                decoder.SetWords(True)
                triggered = False
                with wave.open(str(wav), "rb") as stream:
                    while data := stream.readframes(1600):
                        if decoder.AcceptWaveform(data):
                            triggered |= matches(json.loads(decoder.Result()))
                # Runtime triggers on complete endpointed results only. The one
                # second of padded silence above allows normal end-pointing.
                if positive:
                    positives += 1
                    found += triggered
                else:
                    negatives += 1
                    rejected += not triggered
                print(voice, phrase, "PASS" if triggered == positive else "MISS")
        print(f"Wake phrases recognized: {found}/{positives}")
        print(f"Distractors rejected: {rejected}/{negatives}")
        assert found >= 8 and rejected == negatives


if __name__ == "__main__":
    main()
