#!/usr/bin/env python3
"""Check that a universal APK carries 16 KiB-ready native libraries for common Android ABIs."""
from __future__ import annotations

import argparse
import re
import struct
import sys
import zipfile
from collections import defaultdict
from pathlib import Path

PAGE_SIZE = 16 * 1024
ABI_MACHINES = {
    "arm64-v8a": (183, 64),  # EM_AARCH64, ELF64
    "armeabi-v7a": (40, 32),  # EM_ARM, ELF32
    "x86": (3, 32),  # EM_386, ELF32
    "x86_64": (62, 64),  # EM_X86_64, ELF64
}
REQUIRED_LIBRARIES = {"libarc.so", "libarc-freetype.so"}
LIBRARY_PATH = re.compile(r"^lib/([^/]+)/([^/]+\.so)$")


class CompatibilityError(ValueError):
    """Raised when an APK is missing a supported ABI or a compatible ELF library."""


def read_load_segments(image: bytes, name: str) -> tuple[int, list[tuple[int, int, int]]]:
    """Return (ELF machine, [(file offset, virtual address, alignment), ...]) for PT_LOAD."""
    if len(image) < 52 or image[:4] != b"\x7fELF":
        raise CompatibilityError(f"{name}: not a valid ELF shared library")

    elf_class, encoding = image[4], image[5]
    if elf_class not in (1, 2) or encoding not in (1, 2):
        raise CompatibilityError(f"{name}: unsupported ELF class or byte order")
    endian = "<" if encoding == 1 else ">"
    machine = struct.unpack_from(endian + "H", image, 18)[0]

    if elf_class == 2:
        if len(image) < 64:
            raise CompatibilityError(f"{name}: truncated ELF64 header")
        phoff = struct.unpack_from(endian + "Q", image, 32)[0]
        phentsize = struct.unpack_from(endian + "H", image, 54)[0]
        phnum = struct.unpack_from(endian + "H", image, 56)[0]
        ph_format = endian + "IIQQQQQQ"
    else:
        phoff = struct.unpack_from(endian + "I", image, 28)[0]
        phentsize = struct.unpack_from(endian + "H", image, 42)[0]
        phnum = struct.unpack_from(endian + "H", image, 44)[0]
        ph_format = endian + "IIIIIIII"

    minimum_header_size = struct.calcsize(ph_format)
    if phentsize < minimum_header_size or phnum == 0:
        raise CompatibilityError(f"{name}: invalid or missing ELF program headers")
    if phoff + phentsize * phnum > len(image):
        raise CompatibilityError(f"{name}: truncated ELF program-header table")

    load_segments: list[tuple[int, int, int]] = []
    for index in range(phnum):
        offset = phoff + index * phentsize
        header = struct.unpack_from(ph_format, image, offset)
        if header[0] != 1:  # PT_LOAD
            continue
        if elf_class == 2:
            file_offset, virtual_address, alignment = header[2], header[3], header[7]
        else:
            file_offset, virtual_address, alignment = header[1], header[2], header[7]
        load_segments.append((file_offset, virtual_address, alignment))

    if not load_segments:
        raise CompatibilityError(f"{name}: ELF contains no PT_LOAD segments")
    return machine, load_segments


def validate_apk(apk_path: Path) -> int:
    if not apk_path.is_file():
        raise CompatibilityError(f"APK not found: {apk_path}")

    libraries: dict[str, list[tuple[str, str]]] = defaultdict(list)
    try:
        with zipfile.ZipFile(apk_path) as apk:
            for entry in apk.namelist():
                match = LIBRARY_PATH.fullmatch(entry)
                if match:
                    libraries[match.group(1)].append((entry, match.group(2)))

            missing_abis = sorted(set(ABI_MACHINES) - set(libraries))
            if missing_abis:
                raise CompatibilityError(
                    "APK is not universal; missing native libraries for: " + ", ".join(missing_abis)
                )

            count = 0
            for abi, (expected_machine, expected_class) in ABI_MACHINES.items():
                abi_libraries = libraries[abi]
                present_names = {name for _, name in abi_libraries}
                missing_libraries = sorted(REQUIRED_LIBRARIES - present_names)
                if missing_libraries:
                    raise CompatibilityError(
                        f"{abi}: missing required native libraries: {', '.join(missing_libraries)}"
                    )

                for entry, filename in abi_libraries:
                    image = apk.read(entry)
                    machine, segments = read_load_segments(image, entry)
                    elf_class = image[4]
                    elf_bits = 64 if elf_class == 2 else 32
                    if (machine, elf_bits) != (expected_machine, expected_class):
                        raise CompatibilityError(
                            f"{entry}: wrong ELF architecture (machine={machine}, class={elf_class})"
                        )
                    for file_offset, virtual_address, alignment in segments:
                        if alignment < PAGE_SIZE or alignment & (alignment - 1):
                            raise CompatibilityError(
                                f"{entry}: PT_LOAD alignment 0x{alignment:x} is below 16 KiB or invalid"
                            )
                        if file_offset % alignment != virtual_address % alignment:
                            raise CompatibilityError(
                                f"{entry}: PT_LOAD file/virtual offsets are not congruent at 0x{alignment:x}"
                            )
                    count += 1
                    minimum_alignment = min(alignment for _, _, alignment in segments)
                    print(f"{abi}/{filename}: PT_LOAD alignment >= 0x{minimum_alignment:x}")
    except zipfile.BadZipFile as error:
        raise CompatibilityError(f"invalid APK/ZIP archive: {error}") from error

    print(f"Validated {count} native libraries across {len(ABI_MACHINES)} Android ABIs.")
    return count


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path, help="APK to check")
    args = parser.parse_args()
    try:
        validate_apk(args.apk)
    except (CompatibilityError, OSError) as error:
        print(f"APK compatibility check failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
