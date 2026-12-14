#!/usr/bin/env python3
"""Check that Arc helpers, FPS, and Aster-9 online UI classes are in APK DEX."""

from __future__ import annotations

import re
import struct
import sys
import zipfile
from pathlib import Path

REQUIRED_CLASSES = {
    "Larc/util/Java16Buffers;",
    "Larc/util/UnsafeBuffers;",
    "Lmindustry/graphics/FpsMode;",
    "Lmindustry/ui/dialogs/AsterOnlineDialog;",
}


def read_uleb128(data: bytes, offset: int) -> tuple[int, int]:
    value = 0
    shift = 0
    while True:
        if offset >= len(data) or shift >= 35:
            raise ValueError("Malformed ULEB128 value in DEX string table")
        byte = data[offset]
        offset += 1
        value |= (byte & 0x7F) << shift
        if byte < 0x80:
            return value, offset
        shift += 7


def class_descriptors(dex: bytes) -> set[str]:
    """Read type descriptors for class definitions (not merely DEX references)."""
    if not dex.startswith(b"dex\n"):
        return set()
    if len(dex) < 112:
        raise ValueError("Truncated DEX header")

    string_count, string_offset = struct.unpack_from("<II", dex, 56)
    type_count, type_offset = struct.unpack_from("<II", dex, 64)
    class_count, class_offset = struct.unpack_from("<II", dex, 96)

    if string_offset + string_count * 4 > len(dex):
        raise ValueError("String table extends beyond DEX file")
    if type_offset + type_count * 4 > len(dex):
        raise ValueError("Type table extends beyond DEX file")
    if class_offset + class_count * 32 > len(dex):
        raise ValueError("Class definition table extends beyond DEX file")

    strings: list[str] = []
    for index in range(string_count):
        data_offset = struct.unpack_from("<I", dex, string_offset + index * 4)[0]
        _, data_offset = read_uleb128(dex, data_offset)  # UTF-16 length
        terminator = dex.find(b"\0", data_offset)
        if terminator < 0:
            raise ValueError("Unterminated string in DEX string table")
        strings.append(dex[data_offset:terminator].decode("utf-8", errors="replace"))

    types: list[str] = []
    for index in range(type_count):
        descriptor_index = struct.unpack_from("<I", dex, type_offset + index * 4)[0]
        if descriptor_index >= len(strings):
            raise ValueError("Invalid descriptor index in DEX type table")
        types.append(strings[descriptor_index])

    defined: set[str] = set()
    for index in range(class_count):
        type_index = struct.unpack_from("<I", dex, class_offset + index * 32)[0]
        if type_index >= len(types):
            raise ValueError("Invalid type index in DEX class definitions")
        defined.add(types[type_index])
    return defined


def main() -> int:
    if len(sys.argv) != 2:
        print(f"Usage: {Path(sys.argv[0]).name} APK", file=sys.stderr)
        return 2

    apk_path = Path(sys.argv[1])
    with zipfile.ZipFile(apk_path) as apk:
        dex_files = sorted(
            name
            for name in apk.namelist()
            if re.fullmatch(r"classes(?:[0-9]+)?\.dex", name)
        )
        if not dex_files:
            raise SystemExit(f"No DEX files found in {apk_path}")

        defined: set[str] = set()
        for name in dex_files:
            defined.update(class_descriptors(apk.read(name)))

    missing = sorted(REQUIRED_CLASSES - defined)
    if missing:
        print(
            "APK DEX is missing required class definitions: " + ", ".join(missing),
            file=sys.stderr,
        )
        return 1

    print("Verified Arc helper class definitions in DEX: " + ", ".join(sorted(REQUIRED_CLASSES)))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
