from __future__ import annotations

import struct
import tempfile
import unittest
import zlib
from pathlib import Path

from alpha_bleed import bleed_transparent_rgb, decode_rgba_png


def _chunk(kind: bytes, payload: bytes) -> bytes:
    return (
        struct.pack(">I", len(payload))
        + kind
        + payload
        + struct.pack(">I", zlib.crc32(kind + payload) & 0xFFFFFFFF)
    )


def _write_rgba_png(path: Path, width: int, height: int, pixels: bytes) -> None:
    header = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    raw = bytearray()
    stride = width * 4
    for y in range(height):
        raw.append(0)
        raw.extend(pixels[y * stride : (y + 1) * stride])
    path.write_bytes(
        b"\x89PNG\r\n\x1a\n"
        + _chunk(b"IHDR", header)
        + _chunk(b"IDAT", zlib.compress(raw))
        + _chunk(b"IEND", b"")
    )


class AlphaBleedTests(unittest.TestCase):
    def test_bleeds_nearest_edge_rgb_without_changing_alpha_or_far_pixels(self) -> None:
        width = height = 9
        pixels = bytearray()
        for y in range(height):
            for x in range(width):
                if (x, y) == (4, 4):
                    pixels.extend((35, 160, 210, 255))
                elif (x, y) == (5, 4):
                    pixels.extend((255, 0, 255, 96))
                else:
                    pixels.extend((255, 0, 255, 0))

        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "edge.png"
            _write_rgba_png(path, width, height, bytes(pixels))
            changed = bleed_transparent_rgb(path, radius=2)
            decoded = decode_rgba_png(path.read_bytes())

        self.assertGreater(changed, 0)
        self.assertIsNotNone(decoded)
        assert decoded is not None
        _, _, result, _ = decoded

        def pixel(x: int, y: int) -> tuple[int, int, int, int]:
            start = (y * width + x) * 4
            return tuple(result[start : start + 4])  # type: ignore[return-value]

        self.assertEqual(pixel(4, 4), (35, 160, 210, 255))
        self.assertEqual(pixel(5, 4), (35, 160, 210, 96))
        self.assertEqual(pixel(6, 4), (35, 160, 210, 0))
        self.assertEqual(pixel(8, 4), (255, 0, 255, 0))

    def test_ignores_png_formats_it_cannot_safely_rewrite(self) -> None:
        header = struct.pack(">IIBBBBB", 1, 1, 8, 2, 0, 0, 0)
        source = (
            b"\x89PNG\r\n\x1a\n"
            + _chunk(b"IHDR", header)
            + _chunk(b"IDAT", zlib.compress(b"\0\x10\x20\x30"))
            + _chunk(b"IEND", b"")
        )
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "rgb.png"
            path.write_bytes(source)
            self.assertEqual(bleed_transparent_rgb(path), 0)
            self.assertEqual(path.read_bytes(), source)


if __name__ == "__main__":
    unittest.main()
