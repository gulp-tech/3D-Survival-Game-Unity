#!/usr/bin/env python3
"""Apply Android, first-person, Aster-9 branding, and online-hosting patches to Mindustry v160.8."""

from __future__ import annotations

import shutil
import sys
from pathlib import Path

from alpha_bleed import bleed_transparent_rgb


PLAYER_ANIMATION_FRAMES = {"walk": 9, "run": 9, "jump": 10, "shoot": 4, "hit": 10}
HANDS_ANIMATION_FRAMES = {"walk": 10, "run": 10, "jump": 10, "shoot": 10, "reload": 9}
MUZZLE_FLASH_FRAMES = 9


ENGLISH_STRINGS = {
    "phone.guide.name": "Phone Quick Guide",
    "phone.guide.text": (
        "[accent]Touch controls[]\\n"
        "• In first-person play, drag the left stick to move and swipe the right side to look. Hold Fire or Mine; holding Run accelerates. Select a block, then tap Build/Run or the world to place it.\\n"
        "• Tap ore or a block to interact. Hold and drag to place conveyor lines.\\n"
        "• Double-tap a friendly unit to control it. Use the Command button to select units, then tap a destination.\\n"
        "• If buttons are too small, open Settings → Graphics → UI Scaling. A restart may be required.\\n\\n"
        "[accent]Saves and backups[]\\n"
        "• Autosave is enabled for the active save by default. Change its interval in Settings → Game → Save Interval.\\n"
        "• Overwriting a slot keeps its previous version. In the save list, tap the undo icon to restore it; the current version becomes the new backup.\\n"
        "• Export an individual save with its export icon, or use Settings → Data → Export for a full backup. Restore a slot from the main menu, not while it is being played.\\n\\n"
        "[accent]Campaign and hints[]\\n"
        "• Start with Ground Zero to learn mining, conveyors, power and defense.\\n"
        "• Enable Hints in Settings → Game. They follow the selected language and include touch-specific instructions."
    ),
    "save.backup.restore": "Restore previous save",
    "save.backup.restore.confirm": (
        "Replace this save with its previous version? The current version will be kept as the new backup."
    ),
    "save.backup.restore.success": "Previous save restored. The current version is now the backup.",
    "save.backup.restore.fail": "Failed to restore the previous save: [accent]{0}",
    "setting.fps-skin.name": "Astronaut suit skin",
    "setting.fps-skin.description": "Choose one of five suit colors before hosting or joining. The selected color is shared through Mindustry's existing player color during connection.",
    "fps.skin.0": "Classic",
    "fps.skin.1": "Arctic",
    "fps.skin.2": "Abyss",
    "fps.skin.3": "Solar",
    "fps.skin.4": "Nova",
    "fps.skin.locked": "Disconnect before changing your multiplayer skin.",
    "fps.hud.run": "RUN",
    "fps.hud.build": "BUILD",
    "fps.hud.mine": "MINE",
    "fps.hud.fire": "FIRE",
    "fps.hud.loading": "Loading Aster-9 first-person view...",
    "fps.hud.respawn": "Respawning...",
    "fps.hud.desktop": "WASD move · Mouse look · Left click fires · Right click mines · Boost key runs/boosts",
    "a9.menu.subtitle": "FRONTIER PROTOCOL · {0}",
    "a9.online": "Online",
    "a9.online.title": "Aster-9 Network",
    "a9.online.summary": "Join a public game or launch an expedition with friends. Choose a map, then host it from your Android device.",
    "a9.online.join": "Browse / join servers",
    "a9.online.create": "Create a server",
    "a9.online.help": "Remote players need your public address. Forward the selected Mindustry port for both TCP and UDP on your router. Carrier-grade NAT or restricted mobile networks need a public VPS/relay; this build does not provide one.",
    "a9.online.disconnect": "Disconnect from the current session before creating another server.",
    "a9.server.create": "Host this map",
    "a9.server.name": "Server name",
    "a9.server.default-name": "Aster-9 Expedition",
    "a9.public-address": "Public address",
    "a9.invite.copy": "Copy invite link",
    "a9.invite.no-address": "Enter your public IP address or domain first. The host must be reachable from the internet.",
}

RUSSIAN_STRINGS = {
    "phone.guide.name": "Справка: игра на телефоне",
    "phone.guide.text": (
        "[accent]Управление касанием[]\\n"
        "• В виде от первого лица ведите левый джойстик для движения и свайпайте правой стороной для обзора. Удерживайте «Огонь» или «Копать»; «Бег» ускоряет. Выберите блок, затем нажмите «Строить»/«Бег» или цель в мире.\\n"
        "• Нажмите на руду или блок, чтобы взаимодействовать. Удерживайте палец и ведите его, чтобы прокладывать конвейеры.\\n"
        "• Дважды коснитесь дружественной боевой единицы, чтобы управлять ею. Нажмите «Командовать», выделите отряд и коснитесь цели.\\n"
        "• Если кнопки мелкие, откройте «Настройки → Графика → Масштаб пользовательского интерфейса». Может потребоваться перезапуск.\\n"
        "• В «Настройки → Игра» доступна фоновая пауза: одиночная игра остановится, когда вы переключитесь в другое приложение.\\n\\n"
        "[accent]Сохранения и резервные копии[]\\n"
        "• Автосохранение включено для активного слота; интервал меняется в «Настройки → Игра → Интервал автосохранения».\\n"
        "• При перезаписи слота сохраняется предыдущая версия. В списке сохранений нажмите значок со стрелкой, чтобы восстановить её. Текущая версия останется новой резервной копией. Восстановление доступно из меню, не во время игры в этот слот.\\n"
        "• Для отдельного файла используйте значок экспорта рядом с сохранением. Полную копию данных можно сделать через «Настройки → Игровые данные → Экспорт».\\n\\n"
        "[accent]Кампания и подсказки[]\\n"
        "• Начните с сектора «Отправная точка»: там показаны добыча, конвейеры, энергия и оборона.\\n"
        "• Включите «Подсказки» в «Настройки → Игра». Они отображаются на выбранном языке и объясняют жесты для телефона."
    ),
    "save.backup.restore": "Восстановить предыдущую копию",
    "save.backup.restore.confirm": (
        "Заменить это сохранение предыдущей версией? Текущая версия останется новой резервной копией."
    ),
    "save.backup.restore.success": "Предыдущая версия восстановлена. Текущая версия сохранена как резервная копия.",
    "save.backup.restore.fail": "Не удалось восстановить предыдущую копию: [accent]{0}",
    "setting.fps-skin.name": "Костюм космонавта",
    "setting.fps-skin.description": "Выберите один из пяти цветов костюма до создания или подключения к сетевой игре. Цвет передаётся через стандартное поле игрока Mindustry.",
    "fps.skin.0": "Классический",
    "fps.skin.1": "Арктика",
    "fps.skin.2": "Бездна",
    "fps.skin.3": "Солярный",
    "fps.skin.4": "Нова",
    "fps.skin.locked": "Отключитесь от сетевой игры, чтобы сменить скин.",
    "fps.hud.run": "БЕГ",
    "fps.hud.build": "СТРОИТЬ",
    "fps.hud.mine": "КОПАТЬ",
    "fps.hud.fire": "ОГОНЬ",
    "fps.hud.loading": "Загрузка вида от первого лица...",
    "fps.hud.respawn": "Возрождение...",
    "fps.hud.desktop": "WASD — движение · Мышь — обзор · ЛКМ — огонь · ПКМ — добыча · клавиша ускорения — бег/ускорение",
    "a9.menu.subtitle": "ПРОТОКОЛ ФРОНТИРА · {0}",
    "a9.online": "Сетевая игра",
    "a9.online.title": "Сеть «Астер-9»",
    "a9.online.summary": "Подключайтесь к открытым серверам или создайте экспедицию с друзьями. Выберите карту и запустите сервер прямо на Android.",
    "a9.online.join": "Найти / добавить сервер",
    "a9.online.create": "Создать сервер",
    "a9.online.help": "Для входа игроков из другого дома укажите внешний IP-адрес или домен и настройте проброс игрового порта по TCP и UDP на роутере. При CGNAT или запрете входящих подключений мобильным оператором понадобится VPS/relay; в этой сборке такого сервиса пока нет.",
    "a9.online.disconnect": "Перед созданием сервера отключитесь от текущей сетевой игры.",
    "a9.server.create": "Создать сервер на этой карте",
    "a9.server.name": "Название сервера",
    "a9.server.default-name": "Экспедиция «Астер-9»",
    "a9.public-address": "Внешний адрес",
    "a9.invite.copy": "Скопировать приглашение",
    "a9.invite.no-address": "Сначала укажите внешний IP-адрес или домен. Сервер должен быть доступен из интернета.",
}


def replace_once(path: Path, old: str, new: str) -> None:
    text = path.read_text(encoding="utf-8")
    count = text.count(old)
    if count != 1:
        raise SystemExit(f"Expected one patch point in {path}, found {count}: {old[:100]!r}")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")


def copy_prepared_frames(
    prepared_root: Path,
    sprite_dir: Path,
    group: str,
    action: str,
    count: int,
    sprite_prefix: str,
) -> None:
    for index in range(1, count + 1):
        asset = prepared_root / group / action / f"frame-{index:02d}.png"
        if not asset.is_file():
            raise SystemExit(f"Missing selected/cleaned animation frame: {asset}")
        destination = sprite_dir / f"{sprite_prefix}-{index:02d}.png"
        shutil.copyfile(asset, destination)
        bleed_transparent_rgb(destination)


def append_bundle(path: Path, additions: dict[str, str]) -> None:
    text = path.read_text(encoding="utf-8")
    for key in additions:
        if any(line.split("=", 1)[0].strip() == key for line in text.splitlines() if "=" in line):
            raise SystemExit(f"Bundle key already exists in {path}: {key}")

    section = "\n\n# Android guide, save recovery and first-person gameplay.\n"
    section += "\n".join(f"{key} = {value}" for key, value in additions.items())
    path.write_text(text.rstrip() + section + "\n", encoding="utf-8")


def replace_between(path: Path, start: str, end: str, replacement: str) -> None:
    text = path.read_text(encoding="utf-8")
    if text.count(start) != 1 or text.count(end) != 1:
        raise SystemExit(f"Expected one source region in {path}: {start!r} .. {end!r}")
    start_index = text.index(start)
    end_index = text.index(end, start_index)
    if end_index <= start_index:
        raise SystemExit(f"Invalid source region in {path}: {start!r} .. {end!r}")
    path.write_text(text[:start_index] + replacement + text[end_index:], encoding="utf-8")


def apply_fps(source: Path) -> None:
    port = Path(__file__).resolve().parent
    sprite_dir = source / "core/assets-raw/sprites"
    sprite_dir.mkdir(parents=True, exist_ok=True)

    for index in range(5):
        asset = port / "assets" / f"fps-astronaut-{index}.png"
        if not asset.is_file():
            raise SystemExit(f"Missing one of the five astronaut skins: {asset}")
        destination = sprite_dir / asset.name
        shutil.copyfile(asset, destination)
        bleed_transparent_rgb(destination)

    hands = port / "assets" / "fps-first-person-hands.png"
    if not hands.is_file():
        raise SystemExit(f"Missing first-person hands texture: {hands}")
    hands_destination = sprite_dir / hands.name
    shutil.copyfile(hands, hands_destination)
    bleed_transparent_rgb(hands_destination)

    prepared = port / "assets/prepared"
    for action, count in PLAYER_ANIMATION_FRAMES.items():
        copy_prepared_frames(prepared, sprite_dir, "online-player", action, count, f"fps-online-player-{action}")
    for action, count in HANDS_ANIMATION_FRAMES.items():
        copy_prepared_frames(prepared, sprite_dir, "first-person", action, count, f"fps-hands-{action}")
    copy_prepared_frames(prepared, sprite_dir, "first-person", "muzzle-flash", MUZZLE_FLASH_FRAMES, "fps-muzzle-flash")

    fps_source = port / "src/mindustry/graphics/FpsMode.java"
    if not fps_source.is_file():
        raise SystemExit(f"Missing first-person mode source: {fps_source}")
    shutil.copyfile(fps_source, source / "core/src/mindustry/graphics/FpsMode.java")

    renderer = source / "core/src/mindustry/core/Renderer.java"
    replace_once(
        renderer,
        '            if(renderer.pixelate){\n'
        '                pixelator.drawPixelate();\n'
        '            }else{\n'
        '                draw();\n'
        '            }\n',
        '            if(renderer.pixelate && !(FpsMode.active() && state.isGame())){\n'
        '                pixelator.drawPixelate();\n'
        '            }else{\n'
        '                draw();\n'
        '            }\n',
    )
    replace_once(
        renderer,
        '        if(Float.isNaN(camera.position.x) || Float.isNaN(camera.position.y)){\n'
        '            camera.position.set(player);\n'
        '        }\n\n'
        '        graphics.clear(clearColor);\n',
        '        if(Float.isNaN(camera.position.x) || Float.isNaN(camera.position.y)){\n'
        '            camera.position.set(player);\n'
        '        }\n\n'
        '        if(FpsMode.active() && state.isGame()){\n'
        '            FpsMode.render();\n'
        '            Events.fire(Trigger.postDraw);\n'
        '            return;\n'
        '        }\n\n'
        '        graphics.clear(clearColor);\n',
    )
    replace_once(
        renderer,
        '    public void dispose(){\n'
        '        Events.fire(new DisposeEvent());\n',
        '    public void dispose(){\n'
        '        FpsMode.dispose();\n'
        '        Events.fire(new DisposeEvent());\n',
    )

    ui = source / "core/src/mindustry/core/UI.java"
    replace_once(
        ui,
        '        Core.scene.act();\n'
        '        Core.scene.draw();\n',
        '        Core.scene.act();\n'
        '        Core.scene.draw();\n'
        '        if(FpsMode.active() && state.isGame()){\n'
        '            FpsMode.drawOverlay();\n'
        '        }\n',
    )

    input_handler = source / "core/src/mindustry/input/InputHandler.java"
    replace_once(
        input_handler,
        '    public void remove(){\n'
        '        Core.input.removeProcessor(this);\n',
        '    public void remove(){\n'
        '        FpsMode.removeInput();\n'
        '        Core.input.removeProcessor(this);\n',
    )
    replace_once(
        input_handler,
        '        Core.input.getInputProcessors().remove(i -> i instanceof InputHandler || (i instanceof GestureDetector && ((GestureDetector)i).getListener() instanceof InputHandler));\n'
        '        Core.input.addProcessor(detector = new GestureDetector(20, 0.5f, 0.3f, 0.15f, this));\n',
        '        Core.input.getInputProcessors().remove(i -> i instanceof InputHandler || (i instanceof GestureDetector && ((GestureDetector)i).getListener() instanceof InputHandler));\n'
        '        FpsMode.installInput();\n'
        '        Core.input.addProcessor(detector = new GestureDetector(20, 0.5f, 0.3f, 0.15f, this));\n',
    )

    desktop = source / "core/src/mindustry/input/DesktopInput.java"
    replace_once(
        desktop,
        '    protected void updateMovement(Unit unit){\n'
        '        boolean omni = unit.type.omniMovement;\n',
        '    protected void updateMovement(Unit unit){\n'
        '        if(FpsMode.updateMovement(unit)) return;\n'
        '        boolean omni = unit.type.omniMovement;\n',
    )

    mobile = source / "core/src/mindustry/input/MobileInput.java"
    replace_once(
        mobile,
        '    protected void updateMovement(Unit unit){\n'
        '        Rect rect = Tmp.r3;\n',
        '    protected void updateMovement(Unit unit){\n'
        '        if(FpsMode.updateMovement(unit)) return;\n'
        '        Rect rect = Tmp.r3;\n',
    )
    replace_once(
        mobile,
        '            }).width(155f).height(48f).margin(12f).checked(b -> queueCommandMode).visible(() -> commandMode).row();\n'
        '\n'
        '            t.button("@command", Icon.units, Styles.clearTogglet, () -> {\n',
        '            }).width(155f).height(48f).margin(12f).checked(b -> queueCommandMode).visible(() -> !FpsMode.active() && commandMode).row();\n'
        '\n'
        '            t.button("@command", Icon.units, Styles.clearTogglet, () -> {\n',
    )
    replace_once(
        mobile,
        '            }).width(155f).height(48f).margin(12f).checked(b -> commandMode).visible(() -> !control.input.logicHideHud).row();\n',
        '            }).width(155f).height(48f).margin(12f).checked(b -> commandMode).visible(() -> !FpsMode.active() && !control.input.logicHideHud).row();\n',
    )

    control = source / "core/src/mindustry/core/Control.java"
    replace_once(
        control,
        'import mindustry.gen.*;\n',
        'import mindustry.gen.*;\n'
        'import mindustry.graphics.FpsMode;\n',
    )
    replace_once(
        control,
        '        player.color.set(Core.settings.getInt("color-0"));\n\n'
        '        if(mobile){\n',
        '        player.color.set(Core.settings.getInt("color-0"));\n'
        '        FpsMode.playerCreated();\n\n'
        '        if(mobile){\n',
    )

    net_client = source / "core/src/mindustry/core/NetClient.java"
    replace_once(
        net_client,
        'import mindustry.gen.*;\n',
        'import mindustry.gen.*;\n'
        'import mindustry.graphics.FpsMode;\n',
    )
    replace_once(
        net_client,
        '            player.color.set(Core.settings.getInt("color-0"));\n\n'
        '            if(quiet) return;\n',
        '            player.color.set(Core.settings.getInt("color-0"));\n'
        '            FpsMode.playerCreated();\n\n'
        '            if(quiet) return;\n',
    )
    replace_once(
        net_client,
        '            var c = new ConnectPacket();\n',
        '            FpsMode.prepareConnection();\n'
        '            var c = new ConnectPacket();\n',
    )


def apply_branding(source: Path) -> None:
    port = Path(__file__).resolve().parent
    assets = port / "assets"
    sprites = source / "core/assets-raw/sprites"
    (sprites / "ui").mkdir(parents=True, exist_ok=True)
    shutil.copyfile(assets / "aster9-menu-space.png", sprites / "aster9-menu-space.png")
    shutil.copyfile(assets / "aster9-logo.png", sprites / "ui/logo.png")

    icon = source / "android/res/drawable-nodpi/aster9_icon.png"
    icon.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(assets / "aster9-app-icon.png", icon)

    app_strings = source / "android/res/values/strings.xml"
    replace_once(
        app_strings,
        '<string name="app_name">Mindustry</string>',
        '<string name="app_name">Aster-9: Frontier Preview</string>',
    )

    manifest = source / "android/AndroidManifest.xml"
    replace_once(
        manifest,
        '            android:icon="@mipmap/ic_launcher"\n'
        '            android:roundIcon="@mipmap/ic_launcher_round"',
        '            android:icon="@drawable/aster9_icon"\n'
        '            android:roundIcon="@drawable/aster9_icon"',
    )
    replace_once(
        manifest,
        '                <data android:scheme="mindustry"/>',
        '                <data android:scheme="mindustry"/>\n'
        '                <data android:scheme="aster9"/>',
    )

    launcher = source / "android/src/mindustry/android/AndroidLauncher.java"
    replace_once(
        launcher,
        '                if("mindustry".equalsIgnoreCase(scheme)){ //open a server URL',
        '                if("mindustry".equalsIgnoreCase(scheme) || "aster9".equalsIgnoreCase(scheme)){ //open a server URL',
    )

    renderer = source / "core/src/mindustry/graphics/MenuRenderer.java"
    replace_once(
        renderer,
        '    public MenuRenderer(){\n'
        '        Time.mark();\n'
        '        generate();\n'
        '        cache();\n'
        '        Log.debug("Time to generate menu: @", Time.elapsed());\n'
        '    }\n',
        '    public MenuRenderer(){\n'
        '    }\n',
    )
    replace_between(
        renderer,
        '    public void render(){\n',
        '    private void drawFlyers(){\n',
        '    public void render(){\n'
        '        float screenWidth = Core.graphics.getWidth();\n'
        '        float screenHeight = Core.graphics.getHeight();\n'
        '        if(Core.atlas.has("aster9-menu-space")){\n'
        '            TextureRegion background = Core.atlas.find("aster9-menu-space");\n'
        '            float scale = Math.max(screenWidth / background.width, screenHeight / background.height);\n'
        '            Draw.color();\n'
        '            Draw.rect(background, screenWidth / 2f, screenHeight / 2f, background.width * scale, background.height * scale);\n'
        '        }else{\n'
        '            Draw.color(Color.valueOf("071020"));\n'
        '            Fill.crect(0f, 0f, screenWidth, screenHeight);\n'
        '        }\n'
        '        Draw.color(0f, 0f, 0f, 0.18f);\n'
        '        Fill.crect(0f, 0f, screenWidth, screenHeight);\n'
        '        Draw.color();\n'
        '    }\n\n',
    )
    replace_once(
        renderer,
        '    public void dispose(){\n'
        '        batch.dispose();\n'
        '        shadows.dispose();\n'
        '    }\n',
        '    public void dispose(){\n'
        '        if(batch != null) batch.dispose();\n'
        '        if(shadows != null) shadows.dispose();\n'
        '    }\n',
    )

    menu = source / "core/src/mindustry/ui/fragments/MenuFragment.java"
    replace_once(
        menu,
        '        String versionText = ((Version.build == -1) ? "[#fc8140aa]" : "[#ffffffba]") + Version.combined();',
        '        String versionText = ((Version.build == -1) ? "[#fc8140aa]" : "[#ffffffba]") + Core.bundle.format("a9.menu.subtitle", Version.combined());',
    )
    replace_once(
        menu,
        '            join = new MobileButton(Icon.add, "@joingame", () -> checkPlay(ui.join::show)),',
        '            join = new MobileButton(Icon.host, "@a9.online", ui.asterOnline::show),',
    )
    replace_once(
        menu,
        '                        new MenuButton("@joingame", Icon.add, () -> checkPlay(ui.join::show)),',
        '                        new MenuButton("@a9.online", Icon.host, ui.asterOnline::show),',
    )


def apply_online(source: Path) -> None:
    port = Path(__file__).resolve().parent
    online_source = port / "src/mindustry/ui/dialogs/AsterOnlineDialog.java"
    if not online_source.is_file():
        raise SystemExit(f"Missing Aster-9 online dialog source: {online_source}")
    shutil.copyfile(online_source, source / "core/src/mindustry/ui/dialogs/AsterOnlineDialog.java")

    ui = source / "core/src/mindustry/core/UI.java"
    replace_once(
        ui,
        '    public JoinDialog join;\n'
        '    public HostDialog host;',
        '    public JoinDialog join;\n'
        '    public AsterOnlineDialog asterOnline;\n'
        '    public HostDialog host;',
    )
    replace_once(
        ui,
        '        join = new JoinDialog();\n'
        '        discord = new DiscordDialog();',
        '        join = new JoinDialog();\n'
        '        asterOnline = new AsterOnlineDialog();\n'
        '        discord = new DiscordDialog();',
    )

    map_play = source / "core/src/mindustry/ui/dialogs/MapPlayDialog.java"
    replace_once(
        map_play,
        '        buttons.button("@play", Icon.play, () -> {\n'
        '            if(playListener != null) playListener.run();\n'
        '            control.playMap(map, rules, playtesting);\n'
        '            hide();\n'
        '            ui.custom.hide();\n'
        '        }).size(210f, 64f);',
        '        if(ui.asterOnline.createMode()){\n'
        '            buttons.button("@a9.server.create", Icon.host, () -> {\n'
        '                if(playListener != null) playListener.run();\n'
        '                ui.asterOnline.hostSelectedMap();\n'
        '                control.playMap(map, rules, playtesting);\n'
        '                hide();\n'
        '                ui.custom.hide();\n'
        '            }).size(Math.min(320f, Core.graphics.getWidth() / Scl.scl(1f) - 40f), 64f);\n'
        '        }else{\n'
        '            buttons.button("@play", Icon.play, () -> {\n'
        '                if(playListener != null) playListener.run();\n'
        '                control.playMap(map, rules, playtesting);\n'
        '                hide();\n'
        '                ui.custom.hide();\n'
        '            }).size(210f, 64f);\n'
        '        }',
    )

    host = source / "core/src/mindustry/ui/dialogs/HostDialog.java"
    replace_once(
        host,
        '        cont.table(t -> {\n'
        '            t.add("@name").padRight(10);',
        '        cont.table(t -> {\n'
        '            t.add("@a9.server.name").padRight(10);\n'
        '            t.field(Core.settings.getString("a9-server-name", Core.bundle.get("a9.server.default-name")), text -> {\n'
        '                Core.settings.put("a9-server-name", text);\n'
        '            }).grow().pad(8).get().setMaxLength(40);\n'
        '        }).width(w).height(70f).pad(4).colspan(3);\n'
        '        cont.row();\n\n'
        '        cont.table(t -> {\n'
        '            t.add("@name").padRight(10);',
    )
    replace_once(
        host,
        '        }).width(w).height(70f).pad(4).colspan(3);\n\n'
        '        cont.row();\n\n'
        '        cont.add().width(65f);\n\n'
        '        cont.button("@host", () -> {',
        '        }).width(w).height(70f).pad(4).colspan(3);\n\n'
        '        cont.row();\n'
        '        cont.add().width(65f);\n'
        '        cont.table(t -> {\n'
        '            t.add("@a9.public-address").padRight(10f);\n'
        '            t.field(Core.settings.getString("a9-public-address", ""), text -> Core.settings.put("a9-public-address", text))\n'
        '                .grow().pad(8f).maxTextLength(150).get();\n'
        '        }).width(w).height(70f).pad(4f);\n'
        '        cont.button(Icon.copy, () -> {\n'
        '            String address = Core.settings.getString("a9-public-address", "").trim();\n'
        '            if(address.isEmpty()){\n'
        '                ui.showInfo("@a9.invite.no-address");\n'
        '                return;\n'
        '            }\n'
        '            if(address.startsWith("aster9://")) address = address.substring("aster9://".length());\n'
        '            if(!address.contains(":")) address += ":" + Core.settings.getInt("port", port);\n'
        '            Core.app.setClipboardText("aster9://" + address);\n'
        '            ui.showInfo("@copied");\n'
        '        }).size(65f, 70f).padLeft(6f).tooltip("@a9.invite.copy");\n\n'
        '        cont.row();\n\n'
        '        cont.add().width(65f);\n\n'
        '        cont.button("@host", () -> {',
    )

    network_io = source / "core/src/mindustry/net/NetworkIO.java"
    replace_once(
        network_io,
        '        String name = (headless ? Config.serverName.string() : player.name);',
        '        String name = headless ? Config.serverName.string() : Core.settings.getString("a9-server-name", Core.bundle.get("a9.server.default-name"));\n'
        '        if(name.trim().isEmpty()) name = headless ? Config.serverName.string() : player.name;',
    )


def apply(source: Path) -> None:
    settings = source / "core/src/mindustry/ui/dialogs/SettingsMenuDialog.java"
    replace_once(
        settings,
        'import mindustry.game.EventType.*;\n',
        'import mindustry.game.EventType.*;\n'
        'import mindustry.graphics.FpsMode;\n',
    )
    replace_once(
        settings,
        '        if(!mobile){\n'
        '            game.checkPref("backgroundpause", true);\n'
        '            game.checkPref("buildautopause", false);\n'
        '            game.checkPref("distinctcontrolgroups", true);\n'
        '        }\n',
        '        game.checkPref("backgroundpause", true);\n'
        '        if(!mobile){\n'
        '            game.checkPref("buildautopause", false);\n'
        '            game.checkPref("distinctcontrolgroups", true);\n'
        '        }\n',
    )
    replace_once(
        settings,
        '        addSettings();\n'
        '    }\n\n'
        '    String getLogs(){\n',
        '        addSettings();\n\n'
        '        if(mobile){\n'
        '            addCategory(Core.bundle.get("phone.guide.name"), Icon.book, table -> {\n'
        '                table.top().left();\n'
        '                table.add(Core.bundle.get("phone.guide.text"))\n'
        '                    .width(Math.min(Core.graphics.getWidth() / 1.2f / Scl.scl(1f), 620f))\n'
        '                    .wrap().left().pad(12f);\n'
        '            });\n'
        '        }\n'
        '    }\n\n'
        '    String getLogs(){\n',
    )

    replace_once(
        settings,
        '        game.sliderPref("saveinterval", 60, 10, 5 * 120, 10, i -> Core.bundle.format("setting.seconds", i));\n\n'
        '        if(mobile){\n',
        '        game.sliderPref("saveinterval", 60, 10, 5 * 120, 10, i -> Core.bundle.format("setting.seconds", i));\n'
        '        game.pref(new SettingsTable.Setting("fps-skin"){\n'
        '            @Override\n'
        '            public void add(SettingsTable table){\n'
        '                Label skinTitle = table.add(title).left().padTop(7f).get();\n'
        '                addDesc(skinTitle);\n'
        '                table.row();\n'
        '                table.table(skins -> {\n'
        '                    float buttonWidth = Math.max(72f, Math.min(130f, Core.graphics.getWidth() / 5f));\n'
        '                    skins.defaults().size(buttonWidth, 50f).pad(3f);\n'
        '                    for(int i = 0; i < FpsMode.skinCount(); i++){\n'
        '                        int skin = i;\n'
        '                        var button = skins.button(Core.bundle.get("fps.skin." + skin), Styles.flatTogglet, () -> FpsMode.selectSkin(skin))\n'
        '                            .checked(b -> FpsMode.selectedSkin() == skin)\n'
        '                            .disabled(b -> net.active())\n'
        '                            .get();\n'
        '                        button.getLabel().setColor(FpsMode.skinColor(skin));\n'
        '                        if(skin % 3 == 2) skins.row();\n'
        '                    }\n'
        '                }).growX().left();\n'
        '                table.row();\n'
        '                if(net.active()){\n'
        '                    table.add(Core.bundle.get("fps.skin.locked")).wrap().left().row();\n'
        '                }\n'
        '            }\n'
        '        });\n\n'
        '        if(mobile){\n',
    )

    save_io = source / "core/src/mindustry/io/SaveIO.java"
    replace_once(
        save_io,
        '    public static Fi backupFileFor(Fi file){\n'
        '        return file.sibling(file.name() + "-backup." + file.extension());\n'
        '    }\n\n'
        '    public static void write(Fi file, SaveOptions options){\n',
        '    public static Fi backupFileFor(Fi file){\n'
        '        return file.sibling(file.name() + "-backup." + file.extension());\n'
        '    }\n\n'
        '    /** Restores the last overwritten version and preserves the current file as the new backup. */\n'
        '    public static void restoreBackup(Fi file){\n'
        '        Fi backup = backupFileFor(file);\n'
        '        if(!isSaveFileValid(backup)){\n'
        '            throw new IllegalArgumentException("No valid backup file for " + file.name());\n'
        '        }\n\n'
        '        Fi temporary = file.sibling(file.name() + "-backup-restore-tmp");\n'
        '        if(temporary.exists()){\n'
        '            throw new IllegalStateException(\"A temporary save recovery file already exists: \" + temporary.name());\n'
        '        }\n'
        '        boolean currentMoved = false, backupMoved = false;\n'
        '        try{\n'
        '            if(file.exists()){\n'
        '                file.moveTo(temporary);\n'
        '                currentMoved = true;\n'
        '            }\n'
        '            backup.moveTo(file);\n'
        '            backupMoved = true;\n'
        '            if(currentMoved){\n'
        '                temporary.moveTo(backup);\n'
        '                currentMoved = false;\n'
        '            }\n'
        '        }catch(Throwable error){\n'
        '            try{\n'
        '                if(backupMoved && file.exists()){\n'
        '                    file.moveTo(backup);\n'
        '                }\n'
        '                if(currentMoved && temporary.exists()){\n'
        '                    temporary.moveTo(file);\n'
        '                }\n'
        '            }catch(Throwable rollback){\n'
        '                error.addSuppressed(rollback);\n'
        '            }\n'
        '            throw new RuntimeException("Failed to restore backup for " + file, error);\n'
        '        }\n'
        '    }\n\n'
        '    public static void write(Fi file, SaveOptions options){\n',
    )

    saves = source / "core/src/mindustry/game/Saves.java"
    replace_once(
        saves,
        '    public void load(){\n'
        '        saves.clear();\n',
        '    private void recoverInterruptedBackupRestores(){\n'
        '        String suffix = "-backup-restore-tmp";\n'
        '        Seq<Fi> pending = new Seq<>();\n'
        '        saveDirectory.walk(file -> {\n'
        '            if(file.name().endsWith(suffix)){\n'
        '                pending.add(file);\n'
        '            }\n'
        '        });\n'
        '        for(Fi temporary : pending){\n'
        '            Fi original = temporary.sibling(temporary.name().substring(0, temporary.name().length() - suffix.length()));\n'
        '            Fi backup = SaveIO.backupFileFor(original);\n'
        '            try{\n'
        '                if(!original.exists()){\n'
        '                    temporary.moveTo(original);\n'
        '                    Log.warn("Recovered an interrupted save restore: " + original.name());\n'
        '                }else if(!backup.exists()){\n'
        '                    original.moveTo(backup);\n'
        '                    temporary.moveTo(original);\n'
        '                    Log.warn("Recovered an interrupted save restore: " + original.name());\n'
        '                }else{\n'
        '                    Log.err("Found an interrupted save restore with both save files present; leaving it untouched: " + temporary.name());\n'
        '                }\n'
        '            }catch(Throwable error){\n'
        '                Log.err("Failed to recover interrupted save restore for " + original.name(), error);\n'
        '            }\n'
        '        }\n'
        '    }\n\n'
        '    public void load(){\n'
        '        recoverInterruptedBackupRestores();\n'
        '        saves.clear();\n',
    )

    replace_once(
        saves,
        '        public void delete(){\n'
        '            if(SaveIO.backupFileFor(file).exists()){\n',
        '        public boolean hasBackup(){\n'
        '            return SaveIO.backupFileFor(file).exists();\n'
        '        }\n\n'
        '        public void restoreBackup(){\n'
        '            if(!hasBackup()) throw new IllegalStateException("No backup exists for " + file.name());\n'
        '            if(state.isGame() && isBeingPlayed()) throw new IllegalStateException("Cannot restore the active save.");\n'
        '            SaveIO.restoreBackup(file);\n'
        '            meta = SaveIO.getMeta(file);\n'
        '            if(Core.assets.isLoaded(loadPreviewFile().path())) Core.assets.unload(loadPreviewFile().path());\n'
        '            if(previewFile().exists()) previewFile().delete();\n'
        '            requestedPreview = false;\n'
        '        }\n\n'
        '        public void delete(){\n'
        '            if(SaveIO.backupFileFor(file).exists()){\n',
    )

    load_dialog = source / "core/src/mindustry/ui/dialogs/LoadDialog.java"
    replace_once(
        load_dialog,
        '                meta.labelWrap(color + slot.getDate());\n'
        '                meta.row();\n'
        '            }).left().growX().width(260f);\n',
        '                meta.labelWrap(color + slot.getDate());\n'
        '                meta.row();\n'
        '                if(slot.hasBackup()){\n'
        '                    meta.button("@save.backup.restore", Icon.undo, () -> restoreBackup(slot))\n'
        '                        .disabled(b -> state.isGame() && slot.isBeingPlayed())\n'
        '                        .fillX().height(42f).padTop(6f);\n'
        '                    meta.row();\n'
        '                }\n'
        '            }).left().growX().width(260f);\n',
    )
    replace_once(
        load_dialog,
        '    public void runLoadSave(SaveSlot slot){\n',
        '    void restoreBackup(SaveSlot slot){\n'
        '        ui.showConfirm("@save.backup.restore", "@save.backup.restore.confirm", () -> {\n'
        '            try{\n'
        '                slot.restoreBackup();\n'
        '                rebuild();\n'
        '                ui.showInfo("@save.backup.restore.success");\n'
        '            }catch(Throwable error){\n'
        '                Log.err(error);\n'
        '                ui.showException("@save.backup.restore.fail", error);\n'
        '            }\n'
        '        });\n'
        '    }\n\n'
        '    public void runLoadSave(SaveSlot slot){\n',
    )

    bundles = source / "core/assets/bundles"
    append_bundle(bundles / "bundle.properties", ENGLISH_STRINGS)
    append_bundle(bundles / "bundle_ru.properties", RUSSIAN_STRINGS)
    apply_fps(source)
    apply_branding(source)
    apply_online(source)


def main() -> int:
    if len(sys.argv) != 2:
        print(f"Usage: {Path(sys.argv[0]).name} MINDUSTRY_SOURCE_DIR", file=sys.stderr)
        return 2
    source = Path(sys.argv[1]).resolve()
    if not (source / "core/src/mindustry/io/SaveIO.java").is_file():
        raise SystemExit(f"Not a Mindustry source checkout: {source}")
    apply(source)
    print(f"Applied Android, save-recovery, FPS, Aster-9 branding, and online-hosting features to {source}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
