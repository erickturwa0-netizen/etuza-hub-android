#!/usr/bin/env python3
"""Build a compact copy/add patch for ETUZA HUB APKs (ETP1 format)."""
import argparse, gzip, hashlib, struct
from pathlib import Path

BLOCK = 512
STRIDE = 32
WINDOW = 32

def build(base: bytes, target: bytes, output: Path):
    # Index sampled fixed-size blocks from the old APK. Exact block matches
    # are copied; unmatched target ranges are stored as literal additions.
    index = {}
    for off in range(0, max(0, len(base) - BLOCK + 1), STRIDE):
        key = hashlib.blake2s(base[off:off+BLOCK], digest_size=12).digest()
        index.setdefault(key, []).append(off)
        if len(index[key]) > 12:
            index[key].pop()
    ops = []
    pos = 0
    add_start = 0
    def flush_add(end):
        nonlocal add_start
        if end > add_start:
            ops.append((1, target[add_start:end]))
        add_start = end
    while pos + BLOCK <= len(target):
        key = hashlib.blake2s(target[pos:pos+BLOCK], digest_size=12).digest()
        candidates = index.get(key, ())
        best_off, best_len = -1, 0
        for off in candidates:
            length = BLOCK
            limit = min(len(base)-off, len(target)-pos)
            while length < limit and base[off+length] == target[pos+length]:
                length += 1
            if length > best_len:
                best_off, best_len = off, length
        if best_len >= BLOCK:
            flush_add(pos)
            ops.append((0, best_off, best_len))
            pos += best_len
            add_start = pos
        else:
            pos += STRIDE
    flush_add(len(target))
    with output.open("wb") as raw:
        with gzip.GzipFile(fileobj=raw, mode="wb", compresslevel=9, mtime=0) as out:
            out.write(b"ETP1")
            out.write(hashlib.sha256(target).hexdigest().encode("ascii"))
            for op in ops:
                if op[0] == 0:
                    out.write(b"\x00" + struct.pack(">QI", op[1], op[2]))
                else:
                    data = op[1]
                    out.write(b"\x01" + struct.pack(">I", len(data)) + data)
            out.write(b"\xff")
    print(f"Patch {output}: {output.stat().st_size} bytes; full APK {len(target)} bytes")

if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("base"); p.add_argument("target"); p.add_argument("output")
    a = p.parse_args()
    build(Path(a.base).read_bytes(), Path(a.target).read_bytes(), Path(a.output))
