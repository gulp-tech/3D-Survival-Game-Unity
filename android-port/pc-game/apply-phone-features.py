#!/usr/bin/env python3
"""Apply the small Android quality-of-life changes to a clean Mindustry v160.8 checkout."""

from __future__ import annotations

import sys
from pathlib import Path


ENGLISH_STRINGS = {
    "phone.guide.name": "Phone Quick Guide",
    "phone.guide.text": (
        "[accent]Touch controls[]\\n"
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
}

RUSSIAN_STRINGS = {
    "phone.guide.name": "Справка: игра на телефоне",
    "phone.guide.text": (
        "[accent]Управление касанием[]\\n"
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
}


def replace_once(path: Path, old: str, new: str) -> None:
    text = path.read_text(encoding="utf-8")
    count = text.count(old)
    if count != 1:
        raise SystemExit(f"Expected one patch point in {path}, found {count}: {old[:100]!r}")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")


def append_bundle(path: Path, additions: dict[str, str]) -> None:
    text = path.read_text(encoding="utf-8")
    for key in additions:
        if any(line.split("=", 1)[0].strip() == key for line in text.splitlines() if "=" in line):
            raise SystemExit(f"Bundle key already exists in {path}: {key}")

    section = "\n\n# Android phone guide and previous-save recovery.\n"
    section += "\n".join(f"{key} = {value}" for key, value in additions.items())
    path.write_text(text.rstrip() + section + "\n", encoding="utf-8")


def apply(source: Path) -> None:
    settings = source / "core/src/mindustry/ui/dialogs/SettingsMenuDialog.java"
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


def main() -> int:
    if len(sys.argv) != 2:
        print(f"Usage: {Path(sys.argv[0]).name} MINDUSTRY_SOURCE_DIR", file=sys.stderr)
        return 2
    source = Path(sys.argv[1]).resolve()
    if not (source / "core/src/mindustry/io/SaveIO.java").is_file():
        raise SystemExit(f"Not a Mindustry source checkout: {source}")
    apply(source)
    print(f"Applied mobile guide and save recovery changes to {source}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
