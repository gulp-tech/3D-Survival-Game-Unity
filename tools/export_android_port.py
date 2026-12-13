#!/usr/bin/env python3
"""Export the Unity scene, item data and source meshes for the Android compatibility port.

The exporter deliberately reads the original Unity scene/prefabs/ScriptableObjects. The Android
client is not a new survival scenario: it reuses the scene placements, source models, item stats,
recipes and build costs from this repository.
"""
from __future__ import annotations

import hashlib
import json
import math
import os
import re
import shutil
import subprocess
import sys
import zlib
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "Assets" / "Survival 3D"
SCENE = ASSETS / "Game.unity"
WEB = ROOT / "android-port" / "web"
OUTPUT = WEB / "public" / "game"
MODEL_DIR = OUTPUT / "models"
TEXTURE_DIR = OUTPUT / "textures"
ICON_DIR = OUTPUT / "icons"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8", errors="replace")


def guid_index() -> dict[str, Path]:
    index: dict[str, Path] = {}
    for meta in (ROOT / "Assets").rglob("*.meta"):
        match = re.search(r"^guid: ([0-9a-f]{32})\s*$", read(meta), re.MULTILINE)
        if match:
            index[match.group(1)] = meta.with_suffix("")
    return index


def split_yaml(text: str) -> list[tuple[str, str, str]]:
    """Return (Unity class id, local file id, block) for Unity's text serialization."""
    out = []
    for block in re.split(r"(?=^--- !u!\d+ &)", text, flags=re.MULTILINE):
        head = re.match(r"^--- !u!(\d+) &(\S+)", block)
        if head:
            out.append((head.group(1), head.group(2), block))
    return out


def scalar(text: str, key: str, default: Any = None) -> Any:
    match = re.search(rf"^\s*{re.escape(key)}:\s*([^\n#]+)", text, re.MULTILINE)
    if not match:
        return default
    value = match.group(1).strip()
    if value in {"", "null", "~"}:
        return default
    try:
        return float(value) if any(c in value.lower() for c in ".e") else int(value)
    except ValueError:
        return value.strip('"\'')


def vector(text: str, key: str, default: tuple[float, ...]) -> tuple[float, ...]:
    match = re.search(rf"^\s*{re.escape(key)}:\s*\{{([^}}]+)\}}", text, re.MULTILINE)
    if not match:
        return default
    values: dict[str, float] = {}
    for part in match.group(1).split(","):
        if ":" in part:
            name, val = part.split(":", 1)
            try:
                values[name.strip()] = float(val.strip())
            except ValueError:
                pass
    axes = "xyzw"
    return tuple(values.get(axis, default[i] if i < len(default) else 0.0) for i, axis in enumerate(axes[:len(default)]))


def yaml_section(text: str, key: str) -> str:
    """Read an indented Unity YAML block, including same-indent list items."""
    lines = text.splitlines()
    for index, line in enumerate(lines):
        match = re.match(r"^(\s*)" + re.escape(key) + r":\s*(?:#.*)?$", line)
        if not match:
            continue
        base_indent = len(match.group(1))
        out: list[str] = []
        for child in lines[index + 1:]:
            if not child.strip():
                out.append(child)
                continue
            indent = len(child) - len(child.lstrip(" "))
            stripped = child.lstrip()
            if indent < base_indent or (indent == base_indent and not stripped.startswith("-")):
                break
            out.append(child)
        return "\n".join(out)
    return ""


def qmul(a: tuple[float, ...], b: tuple[float, ...]) -> tuple[float, float, float, float]:
    ax, ay, az, aw = a
    bx, by, bz, bw = b
    return (
        aw * bx + ax * bw + ay * bz - az * by,
        aw * by - ax * bz + ay * bw + az * bx,
        aw * bz + ax * by - ay * bx + az * bw,
        aw * bw - ax * bx - ay * by - az * bz,
    )


def qrotate(q: tuple[float, ...], v: tuple[float, float, float]) -> tuple[float, float, float]:
    x, y, z, w = q
    vx, vy, vz = v
    tx, ty, tz = 2 * (y * vz - z * vy), 2 * (z * vx - x * vz), 2 * (x * vy - y * vx)
    return (vx + w * tx + y * tz - z * ty,
            vy + w * ty + z * tx - x * tz,
            vz + w * tz + x * ty - y * tx)


def compose(parent: dict[str, Any], local_pos: tuple[float, float, float],
            local_rot: tuple[float, float, float, float], local_scale: tuple[float, float, float]):
    scaled = tuple(local_pos[i] * parent["scale"][i] for i in range(3))
    rotated = qrotate(parent["rotation"], scaled)
    pos = tuple(parent["position"][i] + rotated[i] for i in range(3))
    rot = qmul(parent["rotation"], local_rot)
    scale = tuple(parent["scale"][i] * local_scale[i] for i in range(3))
    return {"position": pos, "rotation": rot, "scale": scale}


def rel(path: Path) -> str:
    return path.relative_to(ROOT).as_posix()


def short_id(path: Path) -> str:
    return hashlib.sha1(rel(path).encode("utf-8")).hexdigest()[:12]


def slug(value: str) -> str:
    value = re.sub(r"[^a-zA-Z0-9]+", "-", value.strip()).strip("-").lower()
    return value or "unknown"


def tga_to_png(source: Path, destination: Path) -> bool:
    """Convert the uncompressed 24/32-bit TGA diffuse maps used by the Unity animal prefabs."""
    raw = source.read_bytes()
    if len(raw) < 18 or raw[2] != 2 or raw[1] != 0:
        return False
    width = int.from_bytes(raw[12:14], "little")
    height = int.from_bytes(raw[14:16], "little")
    bits = raw[16]
    if width <= 0 or height <= 0 or bits not in (24, 32):
        return False
    channels = bits // 8
    offset = 18 + raw[0]
    pixels = raw[offset:offset + width * height * channels]
    if len(pixels) != width * height * channels:
        return False
    top_origin = bool(raw[17] & 0x20)
    right_origin = bool(raw[17] & 0x10)
    rows = []
    row_bytes = width * channels
    for y in range(height):
        source_y = y if top_origin else height - 1 - y
        row = pixels[source_y * row_bytes:(source_y + 1) * row_bytes]
        if right_origin:
            row = b"".join(row[x * channels:(x + 1) * channels] for x in range(width - 1, -1, -1))
        converted = bytearray(row_bytes)
        for x in range(width):
            i = x * channels
            converted[i:i + 3] = bytes((row[i + 2], row[i + 1], row[i]))
            if channels == 4:
                converted[i + 3] = row[i + 3]
        rows.append(b"\x00" + bytes(converted))

    def chunk(kind: bytes, data: bytes) -> bytes:
        payload = kind + data
        return len(data).to_bytes(4, "big") + payload + (zlib.crc32(payload) & 0xffffffff).to_bytes(4, "big")

    import zlib
    color_type = 6 if channels == 4 else 2
    header = width.to_bytes(4, "big") + height.to_bytes(4, "big") + bytes((8, color_type, 0, 0, 0))
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(b"".join(rows), 6)) + chunk(b"IEND", b"")
    destination.write_bytes(png)
    return True


def numeric_color(text: str) -> list[float] | None:
    match = re.search(r"(?:_BaseColor|_Color):\s*\{r:\s*([^,]+),\s*g:\s*([^,]+),\s*b:\s*([^,]+),\s*a:\s*([^}]+)\}", text)
    if not match:
        return None
    try:
        return [float(x.strip()) for x in match.groups()]
    except ValueError:
        return None


class Exporter:
    def __init__(self) -> None:
        self.guids = guid_index()
        self.prefab_cache: dict[str, dict[str, Any]] = {}
        self.models: dict[str, dict[str, Any]] = {}
        self.texture_cache: dict[str, str] = {}
        self.warnings: list[str] = []
        self.fbx_tool = WEB / "node_modules" / "fbx2gltf" / "bin" / "Linux" / "FBX2glTF"
        if not self.fbx_tool.exists():
            raise RuntimeError(f"Missing FBX2glTF converter: {self.fbx_tool}. Run npm ci in {WEB} first.")
        MODEL_DIR.mkdir(parents=True, exist_ok=True)
        TEXTURE_DIR.mkdir(parents=True, exist_ok=True)
        ICON_DIR.mkdir(parents=True, exist_ok=True)

    def lookup(self, guid: str) -> Path | None:
        return self.guids.get(guid)

    def material_info(self, prefab_text: str) -> dict[str, Any]:
        material_paths: list[Path] = []
        # Renderer material arrays are the strongest link between Unity's prefab and the source mesh.
        for match in re.finditer(r"^\s*m_Materials:\s*(?:\n((?:\s+-[^\n]*\n|\s*\{[^\n]*\n)*))?", prefab_text, re.MULTILINE):
            chunk = match.group(1) or ""
            for guid in re.findall(r"guid: ([0-9a-f]{32})", chunk):
                path = self.lookup(guid)
                if path and path.suffix.lower() == ".mat" and path not in material_paths:
                    material_paths.append(path)
        # Prefab variants sometimes keep their renderer array in the source prefab.
        if not material_paths:
            for guid in re.findall(r"guid: ([0-9a-f]{32})", prefab_text):
                path = self.lookup(guid)
                if path and path.suffix.lower() == ".mat" and path not in material_paths:
                    material_paths.append(path)

        chosen: Path | None = None
        texture: str | None = None
        color: list[float] | None = None
        alpha_test = 0.0
        for material in material_paths:
            content = read(material)
            if chosen is None:
                chosen = material
                color = numeric_color(content)
                cutoff = re.search(r"^\s*- _Cutoff:\s*([0-9.eE+-]+)", content, re.MULTILINE)
                alpha_clip = re.search(r"^\s*- _AlphaClip:\s*([01])", content, re.MULTILINE)
                if cutoff and alpha_clip and alpha_clip.group(1) == "1":
                    alpha_test = float(cutoff.group(1))
            # Use the source material's albedo/base map (Unity stores both for some shaders).
            for guid in re.findall(r"m_Texture: \{fileID: \d+, guid: ([0-9a-f]{32})", content):
                image = self.lookup(guid)
                if image and image.suffix.lower() in {".png", ".jpg", ".jpeg", ".tga", ".webp"}:
                    texture = self.copy_texture(image)
                    break
            if texture:
                break
        return {"texture": texture, "color": color, "alphaTest": alpha_test}

    def copy_texture(self, source: Path) -> str:
        key = rel(source)
        if key in self.texture_cache:
            return self.texture_cache[key]
        extension = source.suffix.lower()
        name = f"{short_id(source)}{'.png' if extension == '.tga' else extension}"
        dest = TEXTURE_DIR / name
        if not dest.exists():
            if extension == ".tga":
                if not tga_to_png(source, dest):
                    self.warnings.append(f"Unsupported TGA texture {key}")
                    return ""
            else:
                shutil.copy2(source, dest)
        url = f"textures/{name}"
        self.texture_cache[key] = url
        return url

    def find_model(self, prefab: Path) -> Path | None:
        text = read(prefab)
        candidates: list[Path] = []
        for guid in re.findall(r"guid: ([0-9a-f]{32})", text):
            path = self.lookup(guid)
            if path and path.suffix.lower() in {".fbx", ".obj"} and path not in candidates:
                if "collider" in path.name.lower() or "/colliders/" in path.as_posix().lower():
                    continue
                candidates.append(path)
        if not candidates:
            return None
        # For skinned animal prefabs, the source character mesh can live in Animations/. Other
        # candidates are usually animation clips or collision meshes and were filtered above.
        candidates.sort(key=lambda p: (
            0 if p.suffix.lower() == ".fbx" and ("/mesh" in p.as_posix().lower() or "models/" in p.as_posix().lower()) else 1,
            0 if "animations/animals/" in p.as_posix().lower() or "animations/zombie/models/" in p.as_posix().lower() else 1,
            len(p.parts),
            p.as_posix().lower(),
        ))
        return candidates[0]

    def export_model(self, source: Path | None) -> dict[str, Any] | None:
        if source is None:
            return None
        key = rel(source)
        model_id = short_id(source)
        if model_id in self.models:
            return self.models[model_id]
        if source.suffix.lower() == ".fbx":
            destination = MODEL_DIR / f"{model_id}.glb"
            if not destination.exists():
                command = [str(self.fbx_tool), "--binary", "--compute-normals", "missing",
                           "--input", str(source), "--output", str(destination.with_suffix(""))]
                result = subprocess.run(command, capture_output=True, text=True)
                if result.returncode != 0 or not destination.exists():
                    message = (result.stdout + result.stderr).strip()[-1200:]
                    self.warnings.append(f"FBX export failed for {key}: {message}")
                    return None
                if result.stderr.strip():
                    for line in result.stderr.strip().splitlines():
                        if "Warning" in line or "unsupported" in line.lower():
                            self.warnings.append(f"{key}: {line[:300]}")
            info = {"id": model_id, "src": key, "file": f"models/{model_id}.glb", "format": "glb"}
        else:
            destination = MODEL_DIR / f"{model_id}.obj"
            if not destination.exists():
                shutil.copy2(source, destination)
            materials: list[str] = []
            for mtl_name in re.findall(r"^mtllib\s+(.+)$", read(source), re.MULTILINE):
                mtl = source.parent / mtl_name.strip()
                if mtl.exists():
                    mtl_dest = MODEL_DIR / f"{model_id}.mtl"
                    if not mtl_dest.exists():
                        shutil.copy2(mtl, mtl_dest)
                    materials.append(mtl_dest.name)
                    for texture_name in re.findall(r"^\s*(?:map_Kd|map_d|map_Bump|bump)\s+(.+)$", read(mtl), re.MULTILINE):
                        tex = mtl.parent / texture_name.strip()
                        if tex.exists():
                            copied = MODEL_DIR / f"{model_id}_{tex.name}"
                            if not copied.exists():
                                shutil.copy2(tex, copied)
            info = {"id": model_id, "src": key, "file": f"models/{model_id}.obj", "format": "obj", "mtl": materials[0] if materials else None}
        self.models[model_id] = info
        return info

    def prefab_info(self, prefab: Path) -> dict[str, Any]:
        key = rel(prefab)
        if key in self.prefab_cache:
            return self.prefab_cache[key]
        if not prefab.exists():
            return {"path": key, "model": None, "material": {}}
        text = read(prefab)
        model_path = self.find_model(prefab)
        model = self.export_model(model_path)
        info = {
            "path": key,
            "model": model["id"] if model else None,
            "material": self.material_info(text),
            "modelSource": rel(model_path) if model_path else None,
        }
        self.prefab_cache[key] = info
        return info

    def item_data(self) -> tuple[list[dict[str, Any]], dict[str, dict[str, Any]]]:
        items: list[dict[str, Any]] = []
        by_guid: dict[str, dict[str, Any]] = {}
        item_folder = ASSETS / "Items Recipes"
        for path in sorted(item_folder.glob("*.asset")):
            text = read(path)
            display = str(scalar(text, "displayName", path.stem))
            key = slug(str(scalar(text, "m_Name", path.stem)))
            meta = path.with_suffix(path.suffix + ".meta")
            guid_match = re.search(r"^guid: ([0-9a-f]{32})", read(meta), re.MULTILINE) if meta.exists() else None
            item = {
                "key": key,
                "name": display,
                "description": str(scalar(text, "description", "")),
                "type": int(scalar(text, "type", 0)),
                "maxStack": int(scalar(text, "maxStackamount", 0)),
                "canStack": bool(int(scalar(text, "canStackItem", 0))),
                "consumables": [],
                "icon": None,
                "source": rel(path),
            }
            # Unity enum order: Hunger=0, Thirst=1, Health=2, Sleep=3.
            consumables = yaml_section(text, "consumables")
            for block in re.findall(r"- type:\s*(\d+)\s*\n\s*value:\s*([0-9.eE+-]+)", consumables):
                item["consumables"].append({"type": int(block[0]), "value": float(block[1])})
            icon_match = re.search(r"^\s*icon:\s*\{fileID:\s*\d+,\s*guid:\s*([0-9a-f]{32})", text, re.MULTILINE)
            if icon_match:
                icon_source = self.lookup(icon_match.group(1))
                if icon_source and icon_source.suffix.lower() in {".png", ".jpg", ".jpeg", ".webp"}:
                    item["icon"] = self.copy_icon(icon_source)
            for field in ("dropPrefab", "equipPrefab"):
                match = re.search(rf"^\s*{field}:\s*\{{fileID:\s*\d+,\s*guid:\s*([0-9a-f]{{32}})", text, re.MULTILINE)
                if match:
                    prefab = self.lookup(match.group(1))
                    if prefab and prefab.suffix.lower() == ".prefab":
                        info = self.prefab_info(prefab)
                        item[field] = info["model"]
                        item[field + "Prefab"] = rel(prefab)
                        item[field + "Material"] = info["material"]
                        if field == "equipPrefab":
                            tool = read(prefab)
                            stats: dict[str, Any] = {}
                            for source_key, target_key in (("attackRate", "attackRate"), ("attackdistance", "attackDistance"),
                                                           ("damage", "damage"), ("doesDealDamage", "doesDealDamage"),
                                                           ("doesGatherresources", "doesGatherResources")):
                                value = scalar(tool, source_key)
                                if value is not None:
                                    stats[target_key] = bool(value) if source_key.startswith("does") else value
                            if stats:
                                item["tool"] = stats
            items.append(item)
            if guid_match:
                by_guid[guid_match.group(1)] = item
        return items, by_guid

    def copy_icon(self, source: Path) -> str:
        name = f"{short_id(source)}{source.suffix.lower()}"
        dest = ICON_DIR / name
        if not dest.exists():
            shutil.copy2(source, dest)
        return f"icons/{name}"

    def cost_list(self, text: str, item_guids: dict[str, dict[str, Any]]) -> list[dict[str, Any]]:
        costs: list[dict[str, Any]] = []
        for match in re.finditer(r"- item:\s*\{fileID:\s*\d+,\s*guid:\s*([0-9a-f]{32})[^\n]*\}\s*\n\s*quantity:\s*(\d+)", yaml_section(text, "cost")):
            item = item_guids.get(match.group(1))
            if item:
                costs.append({"item": item["key"], "quantity": int(match.group(2))})
        return costs

    def recipe_data(self, item_guids: dict[str, dict[str, Any]]) -> tuple[list[dict[str, Any]], list[dict[str, Any]]]:
        recipes: list[dict[str, Any]] = []
        for path in sorted((ASSETS / "Crafting Recipes").glob("*.asset")):
            text = read(path)
            target = re.search(r"^\s*itemToCraft:\s*\{fileID:\s*\d+,\s*guid:\s*([0-9a-f]{32})", text, re.MULTILINE)
            item = item_guids.get(target.group(1)) if target else None
            if item:
                recipes.append({"name": str(scalar(text, "m_Name", path.stem)), "item": item["key"],
                                "cost": self.cost_list(text, item_guids), "source": rel(path)})

        buildings: list[dict[str, Any]] = []
        for path in sorted((ASSETS / "Building Recipe").glob("*.asset")):
            text = read(path)
            spawn = re.search(r"^\s*spawnPrefab:\s*\{fileID:\s*\d+,\s*guid:\s*([0-9a-f]{32})", text, re.MULTILINE)
            preview = re.search(r"^\s*previewPrefab:\s*\{fileID:\s*\d+,\s*guid:\s*([0-9a-f]{32})", text, re.MULTILINE)
            spawn_path = self.lookup(spawn.group(1)) if spawn else None
            preview_path = self.lookup(preview.group(1)) if preview else None
            spawn_info = self.prefab_info(spawn_path) if spawn_path and spawn_path.suffix == ".prefab" else None
            preview_info = self.prefab_info(preview_path) if preview_path and preview_path.suffix == ".prefab" else None
            buildings.append({"key": slug(str(scalar(text, "displayName", path.stem))),
                              "name": str(scalar(text, "displayName", path.stem)),
                              "cost": self.cost_list(text, item_guids),
                              "model": spawn_info["model"] if spawn_info else None,
                              "previewModel": preview_info["model"] if preview_info else None,
                              "material": spawn_info["material"] if spawn_info else {},
                              "previewMaterial": preview_info["material"] if preview_info else {},
                              "source": rel(path)})
        return recipes, buildings

    def scene_transforms(self, blocks: list[tuple[str, str, str]]):
        objects: dict[str, str] = {}
        transforms: dict[str, dict[str, Any]] = {}
        game_to_transform: dict[str, str] = {}
        transform_to_game: dict[str, str] = {}
        for class_id, file_id, block in blocks:
            if class_id == "1":
                name = re.search(r"^\s*m_Name:\s*(.*)$", block, re.MULTILINE)
                objects[file_id] = name.group(1).strip() if name else ""
            elif class_id in {"4", "224"}:
                game = re.search(r"^\s*m_GameObject:\s*\{fileID:\s*(\d+)\}", block, re.MULTILINE)
                father = re.search(r"^\s*m_Father:\s*\{fileID:\s*(\d+)\}", block, re.MULTILINE)
                transforms[file_id] = {
                    "position": vector(block, "m_LocalPosition", (0.0, 0.0, 0.0)),
                    "rotation": vector(block, "m_LocalRotation", (0.0, 0.0, 0.0, 1.0)),
                    "scale": vector(block, "m_LocalScale", (1.0, 1.0, 1.0)),
                    "father": father.group(1) if father else "0",
                    "game": game.group(1) if game else None,
                }
                if game:
                    game_to_transform[game.group(1)] = file_id
                    transform_to_game[file_id] = game.group(1)

        memo: dict[str, dict[str, Any]] = {}
        def world(tid: str, visiting: set[str] | None = None):
            if tid in memo:
                return memo[tid]
            if tid not in transforms:
                return {"position": (0.0, 0.0, 0.0), "rotation": (0.0, 0.0, 0.0, 1.0), "scale": (1.0, 1.0, 1.0)}
            visiting = visiting or set()
            if tid in visiting:
                return {"position": (0.0, 0.0, 0.0), "rotation": (0.0, 0.0, 0.0, 1.0), "scale": (1.0, 1.0, 1.0)}
            visiting.add(tid)
            item = transforms[tid]
            parent = world(item["father"], visiting) if item["father"] in transforms else {
                "position": (0.0, 0.0, 0.0), "rotation": (0.0, 0.0, 0.0, 1.0), "scale": (1.0, 1.0, 1.0)}
            result = compose(parent, item["position"], item["rotation"], item["scale"])
            memo[tid] = result
            visiting.remove(tid)
            return result
        return objects, transforms, game_to_transform, transform_to_game, world

    def classify(self, path: Path) -> str:
        p = path.as_posix().lower()
        if "/prefabs/temp/low poly modular terrain pack/terrain_assets/prefabs/islands/" in p:
            return "terrain"
        if "/prefabs/temp/low poly modular terrain pack/terrain_assets/prefabs/mountains/" in p:
            return "terrain"
        if "/prefabs/temp/" in p and "/water/" in p:
            return "water"
        if "/prefabs/resources/trees/" in p:
            return "tree"
        if "/prefabs/resources/stones/" in p:
            return "stone"
        if "/prefabs/resources/irons/" in p:
            return "iron"
        if "/prefabs/resources/cactus" in p:
            return "cactus"
        if "/prefabs/enemies/" in p:
            return "enemy"
        if "/prefabs/items/" in p:
            return "pickup"
        if "/prefabs/buildings/" in p:
            return "building"
        return "decor"

    def script_data(self, prefab: Path, category: str, item_guids: dict[str, dict[str, Any]]) -> dict[str, Any]:
        text = read(prefab)
        data: dict[str, Any] = {}
        if category in {"tree", "stone", "iron", "cactus"}:
            for field in ("itemToGive", "itemtoGive2"):
                match = re.search(rf"^\s*{field}:\s*\{{fileID:\s*\d+,\s*guid:\s*([0-9a-f]{{32}})", text, re.MULTILINE)
                if match and match.group(1) in item_guids:
                    data[field] = item_guids[match.group(1)]["key"]
            for field in ("capacity", "capacityitem1", "capacityitem2", "quantityPerHit"):
                value = scalar(text, field)
                if value is not None:
                    data[field] = int(value)
        if category == "enemy":
            for field in ("health", "walkSpeed", "runSpeed", "detectDistance", "safeDistance",
                          "minWanderDistance", "maxWanderDistance", "minWanderWaitTime",
                          "maxWanderWaitTime", "damage", "attackRate", "attackDistance"):
                value = scalar(text, field)
                if value is not None:
                    data[field] = value
            ai = scalar(text, "aiType")
            if ai is not None:
                data["aiType"] = {0: "passive", 1: "scared", 2: "aggressive"}.get(int(ai), "passive")
            drop_section = yaml_section(text, "dropOnDeath")
            data["drops"] = []
            for match in re.finditer(r"guid:\s*([0-9a-f]{32})", drop_section):
                item = item_guids.get(match.group(1))
                if item:
                    data["drops"].append(item["key"])
        return data

    def scene_data(self, item_guids: dict[str, dict[str, Any]]) -> dict[str, Any]:
        scene_text = read(SCENE)
        blocks = split_yaml(scene_text)
        objects, transforms, game_to_transform, transform_to_game, world = self.scene_transforms(blocks)

        player_pos = (0.0, 0.0, 0.0)
        player_rot = (0.0, 0.0, 0.0, 1.0)
        player_data: dict[str, Any] = {"moveSpeed": 4.8, "jumpForce": 82.0, "minLook": -80.0, "maxLook": 80.0,
                                       "health": 100, "hunger": 400, "thirst": 400, "sleep": 300,
                                       "maxHunger": 600, "maxThirst": 600, "maxSleep": 600,
                                       "hungerDecay": 1, "thirstDecay": 1, "sleepDecay": 1,
                                       "hungerHealthDecay": 2, "thirstHealthDecay": 1}
        player_go = next((go for go, name in objects.items() if name == "Player"), None)
        if player_go and player_go in game_to_transform:
            root = world(game_to_transform[player_go])
            player_pos, player_rot = root["position"], root["rotation"]
        daynight: dict[str, Any] = {"duration": 400.0, "startTime": 0.25}
        day_script_guid = None
        day_meta = ASSETS / "Scripts" / "Environment" / "DayNight.cs.meta"
        if day_meta.exists():
            match = re.search(r"^guid: ([0-9a-f]{32})", read(day_meta), re.MULTILINE)
            day_script_guid = match.group(1) if match else None
        player_script_guid = None
        player_meta = ASSETS / "Scripts" / "Player" / "PlayerController.cs.meta"
        if player_meta.exists():
            match = re.search(r"^guid: ([0-9a-f]{32})", read(player_meta), re.MULTILINE)
            player_script_guid = match.group(1) if match else None
        needs_meta = ASSETS / "Scripts" / "Player" / "PlayerNeeds.cs.meta"
        needs_guid = re.search(r"^guid: ([0-9a-f]{32})", read(needs_meta), re.MULTILINE).group(1) if needs_meta.exists() else None

        for class_id, _, block in blocks:
            if class_id != "114":
                continue
            script = re.search(r"m_Script:\s*\{fileID:\s*\d+,\s*guid:\s*([0-9a-f]{32})", block)
            guid = script.group(1) if script else None
            if guid == day_script_guid:
                daynight = {"duration": float(scalar(block, "fulldayLength", 400.0)),
                            "startTime": float(scalar(block, "startTime", 0.25))}
            elif guid == player_script_guid:
                for field, key in (("moveSpeed", "moveSpeed"), ("jumpForce", "jumpForce"),
                                   ("minLook", "minXLook"), ("maxLook", "maxXLook")):
                    value = scalar(block, key)
                    if value is not None:
                        player_data[field] = float(value)
            elif guid == needs_guid:
                for need, target in (("health", "health"), ("hunger", "hunger"), ("thirst", "thirst"), ("sleep", "sleep")):
                    data = yaml_section(block, need)
                    if data:
                        decay_key = "regenrate" if need == "sleep" else "decayRate"
                        for source_key, suffix in (("startValue", ""), ("maxValue", "Max"), (decay_key, "Decay")):
                            value = scalar(data, source_key)
                            if value is not None:
                                player_data[target + suffix] = float(value)
                player_data["hungerHealthDecay"] = float(scalar(block, "hungerHealthdecay", 2.0))
                player_data["thirstHealthDecay"] = float(scalar(block, "thirstHealthdecay", 1.0))

        instances: list[dict[str, Any]] = []
        for class_id, file_id, block in blocks:
            if class_id != "1001":
                continue
            prefab_guid = re.search(r"m_SourcePrefab:\s*\{fileID:\s*\d+,\s*guid:\s*([0-9a-f]{32})", block)
            parent_match = re.search(r"m_TransformParent:\s*\{fileID:\s*(\d+)\}", block)
            if not prefab_guid or not parent_match:
                continue
            prefab = self.lookup(prefab_guid.group(1))
            if not prefab or prefab.suffix.lower() != ".prefab":
                continue
            kind = self.classify(prefab)
            if kind == "decor" and "/prefabs/ui/" in prefab.as_posix().lower():
                continue
            prefab_data = self.prefab_info(prefab)
            overrides: dict[str, dict[str, float]] = {}
            for match in re.finditer(r"propertyPath:\s*(m_LocalPosition|m_LocalRotation|m_LocalScale)\.([xyzw])\s*\n\s*value:\s*([^\n]+)", block):
                try:
                    overrides.setdefault(match.group(1), {})[match.group(2)] = float(match.group(3).strip())
                except ValueError:
                    pass
            pvals = overrides.get("m_LocalPosition", {})
            rvals = overrides.get("m_LocalRotation", {})
            svals = overrides.get("m_LocalScale", {})
            local_pos = tuple(pvals.get(axis, 0.0) for axis in "xyz")
            local_rot = tuple(rvals.get(axis, default) for axis, default in zip("xyzw", (0.0, 0.0, 0.0, 1.0)))
            local_scale = tuple(svals.get(axis, 1.0) for axis in "xyz")
            parent = world(parent_match.group(1))
            combined = compose(parent, local_pos, local_rot, local_scale)
            # Rebase the original world around the Player's original transform; preserve every scene
            # object's relative placement while making the Android world numerically stable.
            relative_pos = tuple(combined["position"][i] - player_pos[i] for i in range(3))
            name_match = re.search(r"propertyPath:\s*m_Name\s*\n\s*value:\s*([^\n]+)", block)
            display_name = name_match.group(1).strip() if name_match else prefab.stem
            data = self.script_data(prefab, kind, item_guids)
            item_key = None
            if kind == "pickup" and prefab.stem.startswith("Item "):
                item_key = slug(prefab.stem[5:])
            elif kind == "building":
                item_key = slug(prefab.stem)
            instance = {
                "id": str(file_id), "name": display_name, "prefab": rel(prefab), "kind": kind,
                "model": prefab_data["model"], "position": [round(x, 5) for x in relative_pos],
                "rotation": [round(x, 7) for x in combined["rotation"]],
                "scale": [round(x, 5) for x in combined["scale"]],
                "material": prefab_data["material"], "data": data,
            }
            if item_key:
                instance["item"] = item_key
            instances.append(instance)

        # Only include the playable world and its original configured props, not Menu/UI prefab data.
        return {"player": {"position": [0.0, 0.0, 0.0], "rotation": list(player_rot), **player_data},
                "dayNight": daynight, "instances": instances,
                "sourceScene": rel(SCENE), "sourcePlayerPosition": list(player_pos)}

    def run(self) -> None:
        if not SCENE.exists():
            raise RuntimeError(f"Original Unity scene is missing: {SCENE}")
        if OUTPUT.exists():
            shutil.rmtree(OUTPUT)
        MODEL_DIR.mkdir(parents=True, exist_ok=True)
        TEXTURE_DIR.mkdir(parents=True, exist_ok=True)
        ICON_DIR.mkdir(parents=True, exist_ok=True)

        items, item_guids = self.item_data()
        recipes, buildings = self.recipe_data(item_guids)
        scene = self.scene_data(item_guids)

        # Ensure buildable models/previews and item tools are part of the offline Android bundle.
        # item_data() and recipe_data() export those dependencies through prefab_info().
        OUTPUT.mkdir(parents=True, exist_ok=True)
        (OUTPUT / "items.json").write_text(json.dumps(items, ensure_ascii=False, indent=2), encoding="utf-8")
        (OUTPUT / "recipes.json").write_text(json.dumps(recipes, ensure_ascii=False, indent=2), encoding="utf-8")
        (OUTPUT / "buildings.json").write_text(json.dumps(buildings, ensure_ascii=False, indent=2), encoding="utf-8")
        (OUTPUT / "scene.json").write_text(json.dumps(scene, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
        (OUTPUT / "models.json").write_text(json.dumps(self.models, ensure_ascii=False, indent=2), encoding="utf-8")

        counts: dict[str, int] = {}
        for item in scene["instances"]:
            counts[item["kind"]] = counts.get(item["kind"], 0) + 1
        model_bytes = sum(p.stat().st_size for p in MODEL_DIR.glob("*"))
        print(f"Exported source scene: {len(scene['instances'])} prefab placements; "
              f"{len(self.models)} models; item definitions {len(items)}; "
              f"craft recipes {len(recipes)}; building recipes {len(buildings)}")
        print("Scene categories: " + ", ".join(f"{k}={v}" for k, v in sorted(counts.items())))
        print(f"Converted model payload: {model_bytes / 1024 / 1024:.2f} MiB")
        if self.warnings:
            print(f"Exporter notes ({len(self.warnings)}):")
            for warning in self.warnings[:80]:
                print(" - " + warning)
            if len(self.warnings) > 80:
                print(f" - … {len(self.warnings) - 80} more")


if __name__ == "__main__":
    try:
        Exporter().run()
    except Exception as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        raise
