#!/usr/bin/env python3
"""Checks on a real Windows that the music program finds a player, its song, cover and time, and can press its buttons.

test.py <classes of the music program> <the test player> <a picture>
"""
import base64
import queue
import subprocess
import sys
import threading
import time

classes, player, picture = sys.argv[1:]
lines = queue.Queue()


def follow(process, name):
    def read():
        for line in process.stdout:
            line = line.rstrip("\r\n")
            print(f"[{time.monotonic() - start:5.1f}] {name}: {line[:100]!r}", flush=True)
            if name == "music":
                lines.put(line.split("\t"))
    threading.Thread(target=read, daemon=True).start()


def wait(kind, fits=lambda words: True, seconds=15):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        try:
            words = lines.get(timeout=0.5)
        except queue.Empty:
            continue
        if words[0] == kind and fits(words):
            return words
    sys.exit(f"No fitting line '{kind}' came")


def order(text):
    print("order:", text, flush=True)
    music.stdin.write(text + "\n")
    music.stdin.flush()


start = time.monotonic()
music = subprocess.Popen(
    ["java", "-Xms4m", "-Xmx40m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-XX:ReservedCodeCacheSize=12m", "--enable-native-access=ALL-UNNAMED", "-cp", classes,
     "io.github.rhenoboy.arete.music.Main"],
    stdin=subprocess.PIPE, stdout=subprocess.PIPE, encoding="utf-8")
follow(music, "music")
wait("none")
songs = subprocess.Popen([player, picture], stdout=subprocess.PIPE, encoding="utf-8", errors="replace")
follow(songs, "player")
try:
    assert wait("song")[1:] == ["Zürich \u2013 日本", "Arete", "Test"]
    cover = base64.b64decode(wait("cover", lambda words: words[1])[1])
    assert len(cover) == 192 * 192 * 3 and len(set(cover)) > 16, "the cover is empty"
    order("pause")
    state = wait("state", lambda words: words[1] == "false")
    assert 45_000 <= int(state[2]) <= 65_000 and state[3:] == ["200000", "true", "false"], state
    order("pause")
    wait("state", lambda words: words[1] == "true")
    order("next")
    assert wait("song")[1] == "Second song"
    assert wait("cover")[1] == "", "the old cover stayed"
    memory = subprocess.run(["powershell", "-NoProfile", "-Command", f"$p = Get-Process -Id {music.pid}; "
                             "'{0:n0} MB private, {1:n2} s of processor' -f ($p.PrivateMemorySize64 / 1MB), $p.CPU"],
                            capture_output=True, text=True).stdout.strip()
    print("The music program uses", memory)
finally:
    songs.kill()
wait("none")
order("stop")
assert music.wait(timeout=10) == 0
print("All good")
