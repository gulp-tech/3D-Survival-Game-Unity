from __future__ import annotations

import unittest
from pathlib import Path


SOURCE = Path(__file__).with_name("src") / "mindustry" / "graphics" / "FpsMode.java"


class FpsGameplayRegressionTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.source = SOURCE.read_text(encoding="utf-8")

    def test_vertical_look_respects_touch_and_desktop_coordinate_origins(self) -> None:
        self.assertIn("applyLookDelta(Core.input.deltaX(), Core.input.deltaY(), false);", self.source)
        self.assertIn("applyLookDelta(deltaX, deltaY, true);", self.source)
        self.assertIn("float pitchDelta = topLeftOrigin ? -deltaY : deltaY;", self.source)

        sensitivity = 0.13
        initial_pitch = -20.0
        # Touch uses top-left coordinates; Core.input mouse deltas use bottom-left coordinates.
        touch_up_delta = -10
        touch_down_delta = 10
        desktop_up_delta = 10
        desktop_down_delta = -10
        self.assertGreater(initial_pitch - touch_up_delta * sensitivity, initial_pitch)
        self.assertLess(initial_pitch - touch_down_delta * sensitivity, initial_pitch)
        self.assertGreater(initial_pitch + desktop_up_delta * sensitivity, initial_pitch)
        self.assertLess(initial_pitch + desktop_down_delta * sensitivity, initial_pitch)

    def test_mobile_stick_up_moves_forward_and_down_moves_backward(self) -> None:
        # Android/Arc touch Y increases downward. Mindustry world +Y is the camera-forward direction.
        self.assertIn("float y = (moveStartY - screenY) / radius;", self.source)
        self.assertIn("forwardY * moveY", self.source)
        self.assertIn("touchMoveTargetY = y * scale;", self.source)

        start_y = 200.0
        radius = 100.0
        up = (start_y - 180.0) / radius
        down = (start_y - 220.0) / radius
        self.assertGreater(up, 0.0)
        self.assertLess(down, 0.0)

    def test_mobile_stick_has_deadzone_response_and_frame_rate_independent_smoothing(self) -> None:
        self.assertIn("joystickDeadzone = 0.035f", self.source)
        self.assertIn("joystickResponse = 0.82f", self.source)
        self.assertIn("joystickSmoothing = 0.58f", self.source)
        self.assertIn("float radius = Math.max(1f, joystickRadius(Core.graphics.getWidth(), Core.graphics.getHeight()));", self.source)
        self.assertIn("Mathf.pow(normalized, joystickResponse)", self.source)
        self.assertIn("1f - Mathf.pow(1f - joystickSmoothing, Math.max(Time.delta, 0f))", self.source)
        self.assertIn("touchMoveX += (touchMoveTargetX - touchMoveX) * blend;", self.source)
        self.assertIn("touchMoveY += (touchMoveTargetY - touchMoveY) * blend;", self.source)

    def test_player_movement_uses_the_native_unit_movement_mode(self) -> None:
        self.assertIn("unit.movePref(move);", self.source)
        self.assertNotIn("unit.moveAt(move);", self.source)
        self.assertIn("move.scl(unit.speed() * (sprinting ? 1.4f : 1f));", self.source)

    def test_world_and_first_person_characters_are_procedural(self) -> None:
        self.assertIn("drawOreCluster(tile, ore, distanceFade);", self.source)
        self.assertIn("drawBlockModel(sprite.tile);", self.source)
        self.assertIn("drawAstronautModel(sprite.x, sprite.y", self.source)
        self.assertIn("drawRobotModel(sprite.x, sprite.y", self.source)
        self.assertIn("drawFirstPersonBody();", self.source)
        self.assertIn("drawFirstPersonHandsAndWeapon();", self.source)
        self.assertIn("drawViewLimb(", self.source)
        self.assertIn("drawWorldTriangle(", self.source)
        self.assertIn("drawOrientedBox(", self.source)
        self.assertNotIn("drawBillboard(", self.source)

    def test_first_person_hands_and_weapon_do_not_depend_on_sprite_overlays(self) -> None:
        for sprite_symbol in (
            "handsRegion",
            "handsFrames",
            "muzzleFlashFrames",
            "fps-first-person-hands",
            "fps-hands-",
        ):
            self.assertNotIn(sprite_symbol, self.source)
        self.assertIn("gloveColor", self.source)
        self.assertIn("weaponGlowColor", self.source)
        self.assertIn("muzzleGlowColor", self.source)
        self.assertIn("drawViewTriangle(flashX", self.source)

    def test_fire_mine_build_and_touch_pointers_remain_connected(self) -> None:
        self.assertIn("updateMining(unit, mineHeld);", self.source)
        self.assertIn("unit.controlWeapons(true, player.shooting);", self.source)
        self.assertIn("if(buildOnRunPointer) placeSelectedBlock();", self.source)
        self.assertIn("if(!lookDragged && selectedBlock() != null) placeSelectedBlock();", self.source)
        self.assertIn("touchMoveTargetX = x * scale;", self.source)
        self.assertIn("touchMoveTargetY = y * scale;", self.source)
        self.assertIn("firePointer = pointer;", self.source)
        self.assertIn("minePointer = pointer;", self.source)


if __name__ == "__main__":
    unittest.main()
