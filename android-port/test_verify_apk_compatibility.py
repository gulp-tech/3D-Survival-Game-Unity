import struct
import tempfile
import unittest
import zipfile
from pathlib import Path

from verify_apk_compatibility import CompatibilityError, read_load_segments, validate_apk


MACHINE_BY_ABI = {
    "arm64-v8a": (183, 64),
    "armeabi-v7a": (40, 32),
    "x86": (3, 32),
    "x86_64": (62, 64),
}


def fake_elf(machine: int, bits: int, alignment: int) -> bytes:
    elf_class = 2 if bits == 64 else 1
    header_size = 64 if bits == 64 else 52
    ph_format = "<IIQQQQQQ" if bits == 64 else "<IIIIIIII"
    ph_size = struct.calcsize(ph_format)
    phoff = header_size
    image = bytearray(phoff + ph_size)
    image[:4] = b"\x7fELF"
    image[4] = elf_class
    image[5] = 1  # little endian
    struct.pack_into("<H", image, 18, machine)

    if bits == 64:
        struct.pack_into("<Q", image, 32, phoff)
        struct.pack_into("<H", image, 54, ph_size)
        struct.pack_into("<H", image, 56, 1)
        program_header = (1, 5, 0, 0, 0, 0, 0, alignment)
    else:
        struct.pack_into("<I", image, 28, phoff)
        struct.pack_into("<H", image, 42, ph_size)
        struct.pack_into("<H", image, 44, 1)
        program_header = (1, 0, 0, 0, 0, 0, 5, alignment)

    struct.pack_into(ph_format, image, phoff, *program_header)
    return bytes(image)


class ApkCompatibilityTests(unittest.TestCase):
    def test_reads_elf64_and_elf32_load_alignment(self):
        for machine, bits in ((183, 64), (40, 32)):
            with self.subTest(bits=bits):
                parsed_machine, segments = read_load_segments(fake_elf(machine, bits, 0x4000), "fixture.so")
                self.assertEqual(machine, parsed_machine)
                self.assertEqual([(0, 0, 0x4000)], segments)

    def test_accepts_universal_apk_with_all_supported_abis(self):
        with tempfile.TemporaryDirectory() as temp_dir:
            apk_path = Path(temp_dir) / "universal.apk"
            with zipfile.ZipFile(apk_path, "w", compression=zipfile.ZIP_STORED) as apk:
                for abi, (machine, bits) in MACHINE_BY_ABI.items():
                    for library in ("libarc.so", "libarc-freetype.so"):
                        apk.writestr(f"lib/{abi}/{library}", fake_elf(machine, bits, 0x4000))

            self.assertEqual(8, validate_apk(apk_path))

    def test_rejects_4k_library_alignment(self):
        with tempfile.TemporaryDirectory() as temp_dir:
            apk_path = Path(temp_dir) / "bad-alignment.apk"
            with zipfile.ZipFile(apk_path, "w", compression=zipfile.ZIP_STORED) as apk:
                for abi, (machine, bits) in MACHINE_BY_ABI.items():
                    alignment = 0x1000 if abi == "arm64-v8a" else 0x4000
                    for library in ("libarc.so", "libarc-freetype.so"):
                        apk.writestr(f"lib/{abi}/{library}", fake_elf(machine, bits, alignment))

            with self.assertRaisesRegex(CompatibilityError, "below 16 KiB"):
                validate_apk(apk_path)

    def test_rejects_missing_abi(self):
        with tempfile.TemporaryDirectory() as temp_dir:
            apk_path = Path(temp_dir) / "arm-only.apk"
            with zipfile.ZipFile(apk_path, "w", compression=zipfile.ZIP_STORED) as apk:
                for library in ("libarc.so", "libarc-freetype.so"):
                    apk.writestr(f"lib/arm64-v8a/{library}", fake_elf(183, 64, 0x4000))

            with self.assertRaisesRegex(CompatibilityError, "not universal"):
                validate_apk(apk_path)


if __name__ == "__main__":
    unittest.main()
