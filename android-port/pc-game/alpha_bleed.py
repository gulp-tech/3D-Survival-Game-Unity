#!/usr/bin/env python3
"""Extend edge RGB colors into transparent PNG pixels to avoid colored sampling fringes."""

from __future__ import annotations

import struct
import zlib
from collections import deque
from pathlib import Path


PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"


def _paeth(left: int, above: int, upper_left: int) -> int:
    predictor = left + above - upper_left
    distance_left = abs(predictor - left)
    distance_above = abs(predictor - above)
    distance_upper_left = abs(predictor - upper_left)
    if distance_left <= distance_above and distance_left <= distance_upper_left:
        return left
    if distance_above <= distance_upper_left:
        return above
    return upper_left


def decode_rgba_png(data: bytes) -> tuple[int, int, bytes, list[tuple[bytes, bytes]]] | None:
    """Decode a non-interlaced 8-bit RGBA PNG and retain its non-IDAT chunks."""
    if not data.startswith(PNG_SIGNATURE):
        return None

    chunks: list[tuple[bytes, bytes]] = []
    compressed = bytearray()
    offset = len(PNG_SIGNATURE)
    header: bytes | None = None
    while offset + 12 <= len(data):
        length = struct.unpack_from(">I", data, offset)[0]
        kind = data[offset + 4 : offset + 8]
        start = offset + 8
        end = start + length
        if end + 4 > len(data):
            raise ValueError("Truncated PNG chunk")
        payload = data[start:end]
        offset = end + 4
        if kind == b"IHDR":
            header = payload
        elif kind == b"IDAT":
            compressed.extend(payload)
        elif kind != b"IEND":
            chunks.append((kind, payload))
        elif kind == b"IEND":
            break

    if header is None or len(header) != 13:
        raise ValueError("PNG has no valid IHDR chunk")
    width, height, bit_depth, color_type, compression, filtering, interlace = struct.unpack(">IIBBBBB", header)
    if bit_depth != 8 or color_type != 6 or compression != 0 or filtering != 0 or interlace != 0:
        return None

    stride = width * 4
    filtered = zlib.decompress(compressed)
    if len(filtered) != height * (stride + 1):
        raise ValueError("Unexpected decompressed PNG size")

    pixels = bytearray(width * height * 4)
    previous = bytearray(stride)
    cursor = 0
    for y in range(height):
        filter_type = filtered[cursor]
        cursor += 1
        row = bytearray(filtered[cursor : cursor + stride])
        cursor += stride
        if filter_type == 1:
            for x in range(stride):
                row[x] = (row[x] + (row[x - 4] if x >= 4 else 0)) & 0xFF
        elif filter_type == 2:
            for x in range(stride):
                row[x] = (row[x] + previous[x]) & 0xFF
        elif filter_type == 3:
            for x in range(stride):
                left = row[x - 4] if x >= 4 else 0
                row[x] = (row[x] + ((left + previous[x]) // 2)) & 0xFF
        elif filter_type == 4:
            for x in range(stride):
                left = row[x - 4] if x >= 4 else 0
                upper_left = previous[x - 4] if x >= 4 else 0
                row[x] = (row[x] + _paeth(left, previous[x], upper_left)) & 0xFF
        elif filter_type != 0:
            raise ValueError(f"Unsupported PNG filter {filter_type}")
        start = y * stride
        pixels[start : start + stride] = row
        previous = row

    return width, height, bytes(pixels), chunks


def _chunk(kind: bytes, payload: bytes) -> bytes:
    return (
        struct.pack(">I", len(payload))
        + kind
        + payload
        + struct.pack(">I", zlib.crc32(kind + payload) & 0xFFFFFFFF)
    )


def bleed_transparent_rgb(path: Path, radius: int = 3) -> int:
    """Copy nearby opaque edge colors into transparent RGB, preserving every alpha value.

    GPUs interpolate RGB and alpha separately when sampling atlas textures. Generated PNGs
    often leave magenta key colors in alpha-zero pixels; those colors can leak into visible
    edges after bilinear filtering. A short, bounded nearest-edge bleed removes that fringe
    without filling transparent gaps or changing the visible silhouette.
    """
    data = path.read_bytes()
    decoded = decode_rgba_png(data)
    if decoded is None:
        return 0
    width, height, raw_pixels, ancillary_chunks = decoded
    pixels = bytearray(raw_pixels)
    pixel_count = width * height
    alpha = bytearray(pixels[index + 3] for index in range(0, len(pixels), 4))
    distance = bytearray([255]) * pixel_count
    queue: deque[int] = deque()

    # Start only at fully opaque pixels adjacent to an edge; the bounded flood fill stays
    # close to the silhouette and cannot color the transparent center between the arms.
    for y in range(height):
        row_start = y * width
        for x in range(width):
            index = row_start + x
            if alpha[index] != 255:
                continue
            has_transparent_neighbor = False
            for dy in (-1, 0, 1):
                ny = y + dy
                if ny < 0 or ny >= height:
                    continue
                for dx in (-1, 0, 1):
                    if dx == 0 and dy == 0:
                        continue
                    nx = x + dx
                    if 0 <= nx < width and alpha[ny * width + nx] < 255:
                        has_transparent_neighbor = True
                        break
                if has_transparent_neighbor:
                    break
            if has_transparent_neighbor:
                distance[index] = 0
                queue.append(index)

    changed = 0
    while queue:
        source = queue.popleft()
        next_distance = distance[source] + 1
        if next_distance > radius:
            continue
        x, y = source % width, source // width
        source_offset = source * 4
        source_rgb = pixels[source_offset : source_offset + 3]
        for dy in (-1, 0, 1):
            ny = y + dy
            if ny < 0 or ny >= height:
                continue
            for dx in (-1, 0, 1):
                nx = x + dx
                if (dx == 0 and dy == 0) or nx < 0 or nx >= width:
                    continue
                target = ny * width + nx
                if alpha[target] == 255 or distance[target] != 255:
                    continue
                distance[target] = next_distance
                target_offset = target * 4
                pixels[target_offset : target_offset + 3] = source_rgb
                queue.append(target)
                changed += 1

    if changed == 0:
        return 0

    width, height, bit_depth, color_type, compression, filtering, interlace = struct.unpack_from(">IIBBBBB", data, 16)
    header = struct.pack(">IIBBBBB", width, height, bit_depth, color_type, compression, filtering, interlace)
    stride = width * 4
    scanlines = bytearray()
    for y in range(height):
        scanlines.append(0)
        scanlines.extend(pixels[y * stride : (y + 1) * stride])

    output = bytearray(PNG_SIGNATURE)
    output.extend(_chunk(b"IHDR", header))
    for kind, payload in ancillary_chunks:
        output.extend(_chunk(kind, payload))
    output.extend(_chunk(b"IDAT", zlib.compress(scanlines, 9)))
    output.extend(_chunk(b"IEND", b""))
    path.write_bytes(output)
    return changed
