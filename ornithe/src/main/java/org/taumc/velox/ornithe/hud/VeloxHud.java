package org.taumc.velox.ornithe.hud;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: retained HUD status bars (-Dvelox.retainedHud, feature
// "retainedhud"). Experimental.

//? if >=1.8 {
/*import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tessellator;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GameGui;
import net.minecraft.client.gui.GuiElement;
import net.minecraft.client.render.Window;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.effect.StatusEffect;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.entity.player.HungerManager;
import org.taumc.velox.VeloxDebugLines;
import org.taumc.velox.VeloxFrontendTuning;
import org.taumc.velox.gui.DrawRecording;
import org.taumc.velox.gui.PanelKey;
import org.taumc.velox.gui.RecordedPanel;
import org.taumc.velox.text.TextCacheStats;

// * The status bars (armor, health, food or mount health, air: {@code GameGui.renderStatusBars}, MCP
//  * {@code GuiIngame.renderPlayerStats}) as a retained panel. Vanilla draws them while the {@code drawTexture} calls are
//  * recorded; later frames replay the recording while every input vanilla reads is unchanged. The inputs include
//  * {@code GameGui.ticks}, so vanilla still runs at least once per client tick (its random jitter is seeded from it).
//  * With {@code -Dvelox.retainedHudBatch=true} (the default) the recorded icons are drawn as one tessellator draw
//  * (vanilla draws one per icon) on every frame, including the frames that record.
//  *
//  * <p>Assumptions (1.8.9, from MCP-era knowledge, not checked against the game here): the method draws only with
//  * {@code drawTexture(IIIIII)} on the icons texture that is bound before it is called; its only side effects are the
//  * health-flash fields (in the key, so vanilla runs whenever they would change), {@code GameGui.random} (reseeded at
//  * its start, and assumed to be used nowhere else) and the profiler sections (skipped on replayed frames).</p>
public final class VeloxHud {
    private static final boolean VERIFY = VeloxFrontendTuning.RETAINED_HUD == VeloxFrontendTuning.CheckedMode.VERIFY;
    private static final boolean BATCH = VeloxFrontendTuning.RETAINED_HUD_BATCH && !VERIFY;
    private static final long MAX_AGE = 1_000_000_000L;
    private static final float UV = 0.00390625F; // 1/256, as vanilla's drawTexture

    private static final RecordedPanel BARS = new RecordedPanel();
    private static final PanelKey KEY = new PanelKey();
    private static final TextCacheStats STATS = TextCacheStats.create("retainedHud");

    static {
        VeloxDebugLines.register(STATS::debugLine);
    }

    private static boolean checking;
    private static boolean deferring;
    private static Object keyCamera;
    private static int keyWidth;
    private static int keyHeight;
    private static int keyStamp;

    private static GameGui sinkGui;
    private static float sinkZ;
    private static BufferBuilder sinkBuilder;

    private static final DrawRecording.Sink SINK = new DrawRecording.Sink() {
        @Override
        public void fill(int x1, int y1, int x2, int y2, int color) {
            GuiElement.fill(x1, y1, x2, y2, color); // not recorded by this panel; here for completeness
        }

        @Override
        public void text(String text, int x, int y, int color) {
            sinkGui.getTextRenderer().draw(text, x, y, color); // not recorded by this panel
        }

        @Override
        public void texture(int x, int y, int u, int v, int width, int height) {
            sinkGui.drawTexture(x, y, u, v, width, height);
        }

        @Override
        public void beginTextures() {
            sinkBuilder = Tessellator.getInstance().getBuilder();
            sinkBuilder.begin(7, DefaultVertexFormat.POSITION_TEX);
        }

        @Override
        public void batchTexture(int x, int y, int u, int v, int width, int height) {
            // The same four vertices, in the same order and with the same float math, as vanilla's drawTexture.
            BufferBuilder b = sinkBuilder;
            float z = sinkZ;
            b.vertex(x, y + height, z).texture((float) u * UV, (float) (v + height) * UV).nextVertex();
            b.vertex(x + width, y + height, z).texture((float) (u + width) * UV, (float) (v + height) * UV).nextVertex();
            b.vertex(x + width, y, z).texture((float) (u + width) * UV, (float) v * UV).nextVertex();
            b.vertex(x, y, z).texture((float) u * UV, (float) v * UV).nextVertex();
        }

        @Override
        public void endTextures() {
            Tessellator.getInstance().end();
            sinkBuilder = null;
        }
    };

    private VeloxHud() {
    }

    // * At the start of {@code renderStatusBars}: true when the bars were drawn from the recording (the caller cancels
    //      * vanilla's method); false when vanilla should run, recording its calls (on a change, or every frame in verify mode).
    public static boolean begin(GameGui gui, Window window, int ticks, int displayHealth, int lastHealth, long lastHealthTime,
                                long lastHealthAnimationTime, float z) {
        checking = false;
        deferring = false;
        Minecraft minecraft = Minecraft.getInstance();
        Entity camera = minecraft.getCamera();

        if (!(camera instanceof PlayerEntity)) {
            BARS.abortRecording(); // vanilla draws nothing and changes nothing
            return false;
        }

        PlayerEntity player = (PlayerEntity) camera;
        HungerManager hunger = player.getHungerManager();
        Entity vehicle = player.vehicle;
        long now = Minecraft.getTime();
        int width = window.getWidth();
        int height = window.getHeight();

        // Every input vanilla's method reads. Both long fields are keyed whole and by vanilla's one-second test, so the
        // frame on which vanilla would update the flash state runs vanilla, whichever field is which.
        PanelKey key = KEY.begin().ref(minecraft.player).ref(vehicle)
                .put(ticks).put(displayHealth).put(lastHealth)
                .put((int) lastHealthTime).put((int) (lastHealthTime >>> 32)).put(now - lastHealthTime > 1000L)
                .put((int) lastHealthAnimationTime).put((int) (lastHealthAnimationTime >>> 32)).put(now - lastHealthAnimationTime > 1000L)
                .put(player.getHealth()).put(player.getMaxHealth()).put(player.getAbsorption()).put(player.getArmorProtection())
                .put(player.hasStatusEffect(StatusEffect.REGENERATION)).put(player.hasStatusEffect(StatusEffect.POISON))
                .put(player.hasStatusEffect(StatusEffect.WITHER)).put(player.hasStatusEffect(StatusEffect.HUNGER))
                .put(hunger.getFoodLevel()).put(hunger.getLastFoodLevel()).put(hunger.getSaturationLevel())
                .put(player.world != null && player.world.getData().isHardcore())
                .put(player.isSubmergedIn(Material.WATER)).put(minecraft.player != null ? minecraft.player.getBreath() : 0);

        if (vehicle instanceof LivingEntity) {
            LivingEntity living = (LivingEntity) vehicle;
            key.put(living.getHealth()).put(living.getMaxHealth());
        }

        int stamp = key.end();
        long nanos = System.nanoTime();
        keyCamera = camera;
        keyWidth = width;
        keyHeight = height;
        keyStamp = stamp;

        if (BARS.canReplay(camera, width, height, stamp, nanos, MAX_AGE)) {
            STATS.hit();

            if (VERIFY) {
                checking = true;
                BARS.beginRecording();
                return false;
            }

            draw(gui, z);
            return true;
        }

        STATS.miss();
        BARS.beginRecording();
        deferring = BATCH;
        return false;
    }

    // At the normal end of vanilla's method.
    public static void end(GameGui gui, float z) {
        if (BARS.recording() == null) {
            return;
        }

        if (checking) {
            checking = false;
            String difference = BARS.finishCheck();
            STATS.check("status bar draw calls", "the same", difference == null ? "the same" : difference);
            return;
        }

        BARS.finishRecording(keyCamera, keyWidth, keyHeight, keyStamp, System.nanoTime());
        keyCamera = null;

        if (deferring) {
            deferring = false;
            draw(gui, z);
        }
    }

    // Wraps {@code drawTexture(IIIIII)} inside the method: records it, and draws it unless the frame's draws are deferred.
    public static void texture(GuiElement gui, int x, int y, int u, int v, int width, int height, Operation<Void> original) {
        DrawRecording recording = BARS.recording();

        if (recording != null) {
            recording.texture(x, y, u, v, width, height);

            if (deferring) {
                return; // drawn as one batch at the end of the method
            }
        }

        original.call(gui, x, y, u, v, width, height);
    }

    private static void draw(GameGui gui, float z) {
        sinkGui = gui;
        sinkZ = z;

        try {
            BARS.cached().replay(SINK, BATCH);
        } finally {
            sinkGui = null;
        }
    }
}
*///?}
