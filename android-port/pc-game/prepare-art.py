#!/usr/bin/env python3
"""Prepare the selected Aster-9 animation frames for the Mindustry texture atlas.

Requires ImageMagick's `convert` executable. Source renders are optional build inputs;
only the compact, cleaned `assets/prepared/` output is needed by the Android workflow.
"""

from __future__ import annotations

import argparse
import shutil
import struct
import subprocess
from pathlib import Path


PORT = Path(__file__).resolve().parent
DEFAULT_CHARACTER_SOURCE = PORT / "assets/characters/online-player"
DEFAULT_HANDS_SOURCE = PORT / "assets/animations/first-person"
DEFAULT_FLASH_SOURCE = PORT / "assets/effects/muzzle-flash"
OUTPUT = PORT / "assets/prepared"

PLAYER_ACTIONS = {
    "walk": 9,  # Frame 10 in the source is a duplicate of frame 01.
    "run": 9,   # Frame 10 in the source is a duplicate of frame 01.
    "jump": 10,
    "shoot": 4,
    "hit": 10,
}
HANDS_ACTIONS = ("walk", "run", "jump", "shoot")
HANDS_FRAME_COUNT = 10
RELOAD_FRAME_COUNT = 9  # The tenth source image duplicates the idle pose.
FLASH_FRAME_COUNT = 9


def convert(source: Path, output: Path, *arguments: str) -> None:
    output.parent.mkdir(parents=True, exist_ok=True)
    command = ["convert", str(source), *arguments, f"PNG32:{output}"]
    try:
        subprocess.run(command, check=True, stdout=subprocess.DEVNULL)
    except FileNotFoundError as error:
        raise SystemExit("ImageMagick is required: could not find `convert`.") from error
    except subprocess.CalledProcessError as error:
        raise SystemExit(f"Image preparation failed for {source}") from error


def source_frame(directory: Path, index: int) -> Path:
    return directory / f"frame-{index:02d}.png"


def require_frames(directory: Path, count: int) -> list[Path]:
    frames = [source_frame(directory, index) for index in range(1, count + 1)]
    missing = [path for path in frames if not path.is_file()]
    if missing:
        raise SystemExit("Missing source frame(s): " + ", ".join(str(path) for path in missing))
    return frames


def prepare_player_art(source_root: Path) -> None:
    for action, count in PLAYER_ACTIONS.items():
        for index, source in enumerate(require_frames(source_root / action, count), start=1):
            destination = OUTPUT / "online-player" / action / f"frame-{index:02d}.png"
            # Remove the magenta key globally (some generated poses contain small
            # disconnected key-colored patches) and retain common framing so foot
            # placement and jump height remain consistent.
            convert(
                source,
                destination,
                "-alpha", "set",
                "-fuzz", "25%",
                "-transparent", "#ff00ff",
                "-resize", "128x192!",
                "-channel", "A",
                "-fx", "if((r>0.38)&&(b>0.38)&&(g<0.68*min(r,b)),0,u.a)",
                "+channel",
                "-strip",
            )


def prepare_hands_art(source_root: Path) -> None:
    for action in HANDS_ACTIONS:
        for index, source in enumerate(require_frames(source_root / action, HANDS_FRAME_COUNT), start=1):
            destination = OUTPUT / "first-person" / action / f"frame-{index:02d}.png"
            # These source frames already have alpha and share a stable canvas.
            convert(source, destination, "-resize", "960x274!", "-strip")

    reload_root = source_root / "reload"
    for index, source in enumerate(require_frames(reload_root, RELOAD_FRAME_COUNT), start=1):
        destination = OUTPUT / "first-person" / "reload" / f"frame-{index:02d}.png"
        # The generated reload poses have mixed canvas sizes and a magenta key.
        # Normalize them to one transparent canvas after globally removing it.
        convert(
            source,
            destination,
            "-alpha", "set",
            "-fuzz", "25%",
            "-transparent", "#ff00ff",
            "-trim", "+repage",
            "-resize", "960x274",
            "-gravity", "center",
            "-background", "none",
            "-extent", "960x274",
            "-strip",
        )


def prepare_flash_art(source_root: Path) -> None:
    for index, source in enumerate(require_frames(source_root, FLASH_FRAME_COUNT), start=1):
        destination = OUTPUT / "first-person" / "muzzle-flash" / f"frame-{index:02d}.png"
        # Keep every flash on its original square canvas so intensity grows and
        # dissipates at the same scale instead of each trimmed frame being enlarged.
        convert(
            source,
            destination,
            "-alpha", "set",
            "-fuzz", "25%",
            "-transparent", "#ff00ff",
            "-resize", "128x128!",
            "-strip",
        )


def png_info(path: Path) -> tuple[int, int, int]:
    with path.open("rb") as image:
        if image.read(8) != b"\x89PNG\r\n\x1a\n":
            raise ValueError(f"Not a PNG file: {path}")
        chunk_length = struct.unpack(">I", image.read(4))[0]
        if image.read(4) != b"IHDR" or chunk_length != 13:
            raise ValueError(f"Malformed PNG header: {path}")
        width, height, bit_depth, color_type, _, _, _ = struct.unpack(">IIBBBBB", image.read(13))
    return width, height, color_type


def validate_output() -> int:
    expected: list[tuple[Path, int, int]] = []
    for action, count in PLAYER_ACTIONS.items():
        expected.extend((OUTPUT / "online-player" / action / f"frame-{i:02d}.png", 128, 192) for i in range(1, count + 1))
    for action in HANDS_ACTIONS:
        expected.extend((OUTPUT / "first-person" / action / f"frame-{i:02d}.png", 960, 274) for i in range(1, HANDS_FRAME_COUNT + 1))
    expected.extend((OUTPUT / "first-person" / "reload" / f"frame-{i:02d}.png", 960, 274) for i in range(1, RELOAD_FRAME_COUNT + 1))
    expected.extend((OUTPUT / "first-person" / "muzzle-flash" / f"frame-{i:02d}.png", 128, 128) for i in range(1, FLASH_FRAME_COUNT + 1))

    missing = [path for path, _, _ in expected if not path.is_file()]
    if missing:
        print("Missing prepared animation art:", *(str(path) for path in missing), sep="\n  ")
        return 1

    invalid: list[str] = []
    for path, expected_width, expected_height in expected:
        try:
            width, height, color_type = png_info(path)
        except ValueError as error:
            invalid.append(str(error))
            continue
        if (width, height) != (expected_width, expected_height) or color_type not in (4, 6):
            invalid.append(f"{path}: expected {expected_width}x{expected_height} with alpha, got {width}x{height}, color type {color_type}")
    if invalid:
        print("Invalid prepared animation art:", *(invalid), sep="\n  ")
        return 1

    print(f"Validated {len(expected)} alpha-enabled animation/effect frames in {OUTPUT}")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--characters", type=Path, default=DEFAULT_CHARACTER_SOURCE)
    parser.add_argument("--first-person", type=Path, default=DEFAULT_HANDS_SOURCE)
    parser.add_argument("--muzzle-flash", type=Path, default=DEFAULT_FLASH_SOURCE)
    parser.add_argument("--validate-only", action="store_true")
    args = parser.parse_args()

    if args.validate_only:
        return validate_output()

    convert_path = shutil.which("convert")
    if convert_path is None:
        raise SystemExit("ImageMagick is required: could not find `convert`.")

    prepare_player_art(args.characters)
    prepare_hands_art(args.first_person)
    prepare_flash_art(args.muzzle_flash)
    return validate_output()


if __name__ == "__main__":
    raise SystemExit(main())
