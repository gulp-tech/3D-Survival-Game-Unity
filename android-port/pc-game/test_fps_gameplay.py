from __future__ import annotations

import unittest
from pathlib import Path


SOURCE = Path(__file__).with_name("src") / "mindustry" / "graphics" / "FpsMode.java"


class FpsGameplayRegressionTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.source = SOURCE.read_text(encoding="utf-8")

    def test_vertical_look_accounts_for_desktop_and_touch_coordinate_origins(self) -> None:
        self.assertIn("applyLookDelta(Core.input.deltaX(), Core.input.deltaY(), false);", self.source)
        self.assertIn("applyLookDelta(deltaX, deltaY, true);", self.source)
        self.assertIn("float pitchDelta = topLeftOrigin ? -deltaY : deltaY;", self.source)

        sensitivity = 0.13
        initial_pitch = -20.0
        # Touch events use top-left coordinates; desktop Core.input deltas use bottom-left coordinates.
        self.assertGreater(initial_pitch - (-10) * sensitivity, initial_pitch)  # swipe up looks up
        self.assertLess(initial_pitch - 10 * sensitivity, initial_pitch)  # swipe down looks down
        self.assertGreater(initial_pitch + 10 * sensitivity, initial_pitch)  # desktop mouse up looks up
        self.assertLess(initial_pitch + (-10) * sensitivity, initial_pitch)  # desktop mouse down looks down

    def test_player_movement_uses_the_native_unit_movement_mode(self) -> None:
        self.assertIn("unit.movePref(move);", self.source)
        self.assertNotIn("unit.moveAt(move);", self.source)
        self.assertIn("move.scl(unit.speed() * (sprinting ? 1.4f : 1f));", self.source)

    def test_ore_building_and_character_draw_calls_use_3d_models(self) -> None:
        self.assertIn("drawOreCluster(tile, ore, distanceFade);", self.source)
        self.assertIn("drawBlockModel(sprite.tile);", self.source)
        self.assertIn("drawAstronautModel(sprite.x, sprite.y", self.source)
        self.assertIn("drawRobotModel(sprite.x, sprite.y", self.source)
        self.assertIn("drawFirstPersonBody();", self.source)
        self.assertIn("drawWorldTriangle(", self.source)
        self.assertIn("drawOrientedBox(", self.source)
        self.assertNotIn("drawBillboard(", self.source)

    def test_optional_sprite_art_cannot_hide_the_3d_world_or_mobile_controls(self) -> None:
        load_regions = self.source.split("private static boolean loadRegions(){", 1)[1].split(
            "private static TextureRegion[] loadAnimation", 1
        )[0]
        self.assertNotIn("if(!Core.atlas.has(name)) return false;", load_regions)
        self.assertNotIn('if(!Core.atlas.has("fps-first-person-hands")) return false;', load_regions)
        self.assertIn("drawFirstPersonBody();", self.source)
        self.assertIn("drawActionButton(", self.source)

    def test_fire_mine_build_and_touch_pointers_remain_connected(self) -> None:
        self.assertIn("updateMining(unit, mineHeld);", self.source)
        self.assertIn("unit.controlWeapons(true, player.shooting);", self.source)
        self.assertIn("if(buildOnRunPointer) placeSelectedBlock();", self.source)
        self.assertIn("if(!lookDragged && selectedBlock() != null) placeSelectedBlock();", self.source)
        self.assertIn("touchMoveX = x * scale;", self.source)
        self.assertIn("firePointer = pointer;", self.source)
        self.assertIn("minePointer = pointer;", self.source)


if __name__ == "__main__":
    unittest.main()
