#!/usr/bin/env python3
"""Verify that the packed atlas contains every required Aster-9 FPS sprite."""

from __future__ import annotations

import sys
from pathlib import Path


PLAYER_FRAMES = {"walk": 9, "run": 9, "jump": 10, "shoot": 4, "hit": 10}
HANDS_FRAMES = {"walk": 10, "run": 10, "jump": 10, "shoot": 10, "reload": 9}
FLASH_FRAMES = 9


def required_names() -> set[str]:
    names = {"aster9-menu-space", "fps-first-person-hands"}
    names.update(f"fps-astronaut-{index}" for index in range(5))
    for action, count in PLAYER_FRAMES.items():
        names.update(f"fps-online-player-{action}-{index:02d}" for index in range(1, count + 1))
    for action, count in HANDS_FRAMES.items():
        names.update(f"fps-hands-{action}-{index:02d}" for index in range(1, count + 1))
    names.update(f"fps-muzzle-flash-{index:02d}" for index in range(1, FLASH_FRAMES + 1))
    return names


def main() -> int:
    if len(sys.argv) != 2:
        print(f"Usage: {Path(sys.argv[0]).name} SPRITES_AATLS", file=sys.stderr)
        return 2

    atlas_path = Path(sys.argv[1])
    data = atlas_path.read_bytes()
    missing = sorted(name for name in required_names() if name.encode("ascii") not in data)
    if missing:
        print(f"Atlas {atlas_path} is missing {len(missing)} required Aster-9 sprites:", file=sys.stderr)
        print("\n".join(f"  {name}" for name in missing), file=sys.stderr)
        return 1

    print(f"Verified {len(required_names())} Aster-9 gameplay sprites in {atlas_path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
