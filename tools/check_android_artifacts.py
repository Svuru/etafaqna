"""Local compatibility checks for Etafaqna staging APK and AAB files. No network calls."""
import argparse
from hashlib import sha256
from pathlib import Path
import struct
import zipfile


def load_alignments(data):
    if data[:6] != b"\x7fELF\x02\x01":
        raise ValueError("Expected 64-bit little-endian ELF")
    offset = struct.unpack_from("<Q", data, 32)[0]
    size, count = struct.unpack_from("<HH", data, 54)
    if not offset or size < 56 or offset + size * count > len(data):
        raise ValueError("Invalid program header table")
    for number in range(count):
        kind, _, file_offset, address, _, _, _, alignment = struct.unpack_from(
            "<IIQQQQQQ", data, offset + number * size
        )
        if kind == 1:
            if (address - file_offset) % 16384:
                raise ValueError("Incompatible segment offset")
            yield alignment


def check(path):
    digest = sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    print(path.name, digest.hexdigest())
    failures = []
    counts = {}
    with zipfile.ZipFile(path) as archive:
        corrupt = archive.testzip()
        if corrupt:
            raise ValueError("CRC failed for " + corrupt)
        prefix = "base/" if path.suffix.lower() == ".aab" else ""
        for item in archive.infolist():
            if not item.filename.startswith(prefix + "lib/") or not item.filename.endswith(".so"):
                continue
            abi = item.filename.split("/")[-2]
            if abi not in ("arm64-v8a", "x86_64"):
                continue
            counts[abi] = counts.get(abi, 0) + 1
            try:
                segments = list(load_alignments(archive.read(item)))
                if not segments or min(segments) < 16384:
                    failures.append((item.filename, segments))
            except (ValueError, struct.error) as error:
                failures.append((item.filename, str(error)))
    print("CRC OK. 64-bit libraries by ABI", counts)
    for name, reason in failures:
        print("FAIL", name, reason)
    if not counts.get("arm64-v8a") or failures:
        return False
    print("16 KB ELF alignment OK. Also run zipalign on APKs and test on a 16 KB device.")
    return True


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("artifacts", type=Path, nargs="+")
    results = [check(path) for path in parser.parse_args().artifacts]
    raise SystemExit(0 if all(results) else 1)
