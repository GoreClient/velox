package org.taumc.velox.ornithe;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: the consent screen for writing Windows' GPU preference
// (-Dvelox.gpuPreferenceWriter=true). Nothing is written unless the player presses "Set it". Front end: not compiled
// here; names checked against Feather 1.8.9 with tools/velox-platform-check.

//? if >=1.8 {
/*import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.taumc.velox.platform.GpuPreference;

import java.util.ArrayList;
import java.util.List;

public class VeloxGpuPreferenceScreen extends Screen {
    private static final int SET = 0;
    private static final int NOT_NOW = 1;
    private static final int NEVER = 2;
    private static final int DONE = 3;
    private static final int WHITE = 0xFFFFFF;
    private static final int GREY = 0xA0A0A0;

    private final Screen parent;
    private final java.io.File gameDir;
    private boolean pressedSet;

    public VeloxGpuPreferenceScreen(Screen parent, java.io.File gameDir) {
        this.parent = parent;
        this.gameDir = gameDir;
    }

    @Override
    public void init() {
        this.buttons.clear();
        int x = this.width / 2 - 155;
        int y = this.height - 52;

        if (!this.pressedSet) {
            this.buttons.add(new ButtonWidget(SET, x, y, 150, 20, "Set it (changes a Windows setting)"));
            this.buttons.add(new ButtonWidget(NOT_NOW, x + 160, y, 150, 20, "Not now"));
            this.buttons.add(new ButtonWidget(NEVER, this.width / 2 - 75, y + 24, 150, 20, "Don't ask again"));
        } else {
            ButtonWidget done = new ButtonWidget(DONE, this.width / 2 - 75, y + 24, 150, 20, "Done");
            done.active = GpuPreference.status() != GpuPreference.Status.WRITING;
            this.buttons.add(done);
        }
    }

    @Override
    public void buttonClicked(ButtonWidget button) {
        if (button.id == SET) {
            this.pressedSet = true;
            GpuPreference.acceptAndWrite();
            this.init();
        } else if (button.id == NOT_NOW) {
            GpuPreference.decline(this.gameDir.toPath(), false);
            this.minecraft.openScreen(this.parent);
        } else if (button.id == NEVER) {
            GpuPreference.decline(this.gameDir.toPath(), true);
            this.minecraft.openScreen(this.parent);
        } else if (button.id == DONE) {
            this.minecraft.openScreen(this.parent);
        }
    }

    @Override
    public void tick() {
        if (this.pressedSet) {
            for (Object b : this.buttons) {
                ButtonWidget button = (ButtonWidget) b;

                if (button.id == DONE) {
                    button.active = GpuPreference.status() != GpuPreference.Status.WRITING;
                }
            }
        }
    }

    @Override
    public void render(int mouseX, int mouseY, float tickDelta) {
        this.renderBackground();
        this.drawCenteredString(this.textRenderer, "Velox: use the faster GPU?", this.width / 2, 16, WHITE);

        List<String> lines = new ArrayList<>();

        for (String paragraph : GpuPreference.promptText()) {
            for (Object line : this.textRenderer.split(paragraph, this.width - 40)) {
                lines.add((String) line);
            }

            lines.add("");
        }

        if (this.pressedSet) {
            lines.add(statusLine());
        }

        int y = 36;

        for (String line : lines) {
            if (y > this.height - 62) {
                break;
            }

            this.drawCenteredString(this.textRenderer, line, this.width / 2, y, line.startsWith("Java: ") ? GREY : WHITE);
            y += 10;
        }

        super.render(mouseX, mouseY, tickDelta);
    }

    private static String statusLine() {
        switch (GpuPreference.status()) {
            case WRITING:
                return "Writing...";
            case WRITTEN:
                return "Done: " + GpuPreference.statusDetail() + ".";
            case FAILED:
                return "Couldn't write it (" + GpuPreference.statusDetail() + "). Nothing was changed.";
            default:
                return "";
        }
    }
}
*///?}
