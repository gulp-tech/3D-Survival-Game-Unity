package mindustry.ui.dialogs;

import arc.*;
import arc.scene.ui.layout.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.*;

import static mindustry.Vars.*;

/** Online entry point for the Aster-9 Android build. Hosts still use Mindustry's native TCP/UDP game protocol. */
public class AsterOnlineDialog extends BaseDialog{
    private boolean createMode;
    private boolean hostNextWorldLoad;

    public AsterOnlineDialog(){
        super("@a9.online.title");
        addCloseButton();

        cont.top().margin(12f);
        cont.add(Core.bundle.get("a9.online.summary"))
            .width(Math.min(500f, Core.graphics.getWidth() / Scl.scl(1f) * 0.86f))
            .wrap().center().pad(10f).row();

        cont.button("@a9.online.join", Icon.add, () -> {
            hide();
            ui.join.show();
        }).width(300f).height(60f).pad(6f).row();

        cont.button("@a9.online.create", Icon.host, this::createServer).width(300f).height(60f).pad(6f).row();

        cont.add(Core.bundle.get("a9.online.help"))
            .width(Math.min(500f, Core.graphics.getWidth() / Scl.scl(1f) * 0.86f))
            .wrap().color(Pal.lightishGray).pad(10f);

        Events.on(WorldLoadEvent.class, event -> {
            if(!hostNextWorldLoad) return;
            hostNextWorldLoad = false;
            Core.app.post(() -> {
                if(state.isGame() && !net.active()){
                    ui.host.show();
                }
            });
        });
    }

    private void createServer(){
        if(net.active()){
            ui.showInfo("@a9.online.disconnect");
            return;
        }
        if(mods.hasContentErrors()){
            ui.showInfo("@mod.noerrorplay");
            return;
        }

        createMode = true;
        hide();
        ui.custom.show();
    }

    public boolean createMode(){
        return createMode;
    }

    public void cancelCreateMode(){
        createMode = false;
    }

    public void hostSelectedMap(){
        createMode = false;
        hostNextWorldLoad = true;
    }
}
