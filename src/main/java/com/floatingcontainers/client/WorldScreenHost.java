package com.floatingcontainers.client;

import java.util.ArrayDeque;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;

import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * The screen the game actually opens. It draws nothing on the 2D screen: the real screen
 * ({@link #inner}) is drawn into a texture and shown as a panel in the world (see {@link WorldScreens}).
 * All input is converted from "cursor over the panel" to the virtual screen's coordinates and forwarded.
 */
public final class WorldScreenHost extends Screen {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private static final double DEFAULT_DISTANCE = 1.8;
    /** Under this distance the camera counts as first person. */
    private static final double FIRST_PERSON_DISTANCE = 3.0;
    /** How far to the side of the player the panel floats, in GUI units (about half of an inventory + margin). */
    private static final double SIDE_OFFSET_UNITS = 108.0;

    /** True while the real screen is being drawn into the texture. */
    static volatile boolean rendering = false;

    final Screen inner;
    /** Where the panel floats in the world (fixed when the screen opens; it only bobs a little). */
    private final Vec3 baseAnchor;
    private final double autoScale;
    private final long openedAt = Util.getMillis();
    /** Where the panel floats relative to the player, so it follows the player when they walk. */
    private final Vec3 offsetFromPlayer;
    private float partial = 0f;

    boolean failed = false;
    private boolean handedOver = false;
    private double lastGx = -10000, lastGy = -10000;

    public WorldScreenHost(Screen inner) {
        super(inner.getTitle());
        this.inner = inner;

        Minecraft mc = Minecraft.getInstance();
        IsoCompat.Billboard bb = IsoCompat.cameraBillboard(mc);
        Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
        Vec3 look = bb.basis().normal().scale(-1.0);
        Vec3 right = bb.basis().right();
        Vec3 eye = mc.player != null ? mc.player.getEyePosition() : camPos.add(look.scale(DEFAULT_DISTANCE));

        if (eye.distanceTo(camPos) < FIRST_PERSON_DISTANCE) {
            // first person: floats in front of the player's eyes
            this.autoScale = WorldScreens.autoScale(DEFAULT_DISTANCE);
            this.baseAnchor = camPos.add(look.scale(DEFAULT_DISTANCE));
        } else {
            // camera far away (isometric / third person): floats next to the player, at the player's depth,
            // so it is a real object of the world that the terrain and entities can pass in front of
            double depth = Math.max(DEFAULT_DISTANCE, eye.subtract(camPos).dot(look));
            this.autoScale = WorldScreens.autoScale(depth);
            double unit = WorldScreens.PIXEL * this.autoScale;
            this.baseAnchor = eye.add(right.scale(SIDE_OFFSET_UNITS * unit)).add(0.0, 0.2, 0.0);
        }
        this.offsetFromPlayer = mc.player != null ? this.baseAnchor.subtract(mc.player.position()) : null;
    }

    /** Current centre of the panel in the world (with a very slight floating motion). */
    Vec3 anchor() {
        double bob = Math.sin((Util.getMillis() - openedAt) * 0.002) * 0.02;
        Minecraft mc = Minecraft.getInstance();
        Vec3 base = baseAnchor;
        if (mc.player != null && offsetFromPlayer != null) {
            base = mc.player.getPosition(partial).add(offsetFromPlayer);
        }
        return base.add(0.0, bob, 0.0);
    }

    /** 0.85 -> 1 while the panel pops open. */
    private double openScale() {
        double p = Math.min(1.0, (Util.getMillis() - openedAt) / 160.0);
        return 0.85 + 0.15 * (1.0 - (1.0 - p) * (1.0 - p));
    }

    /** World size, in blocks, of one GUI unit of the virtual screen. */
    double worldPixel() {
        return WorldScreens.PIXEL * autoScale * WorldScreens.userScale * openScale();
    }

    private double[] cursor() {
        Minecraft mc = Minecraft.getInstance();
        IsoCompat.Billboard bb = IsoCompat.cameraBillboard(mc);
        return WorldScreens.hit(this, IsoCompat.cursorAim(mc, bb), bb);
    }

    // ---- life cycle --------------------------------------------------------------------------------

    @Override
    protected void init() {
        inner.init(this.minecraft, WorldScreens.VW, WorldScreens.VH);
    }

    @Override
    public void tick() {
        inner.tick();
        updateWalking();
    }

    // ---- walking while the screen is open ----------------------------------------------------------

    /** True when a text box has the keyboard focus (typing must not move the player). */
    private boolean isTyping() {
        GuiEventListener f = inner.getFocused();
        for (int i = 0; i < 4 && f != null; i++) {
            if (f instanceof EditBox box) {
                return box.isFocused();
            }
            if (f instanceof net.minecraft.client.gui.components.events.ContainerEventHandler c) {
                f = c.getFocused();
            } else {
                break;
            }
        }
        return false;
    }

    /**
     * Normally the game stops reading the movement keys while a screen is open. Here the real state of the
     * movement keys is copied to the game every tick, so the player can walk while using a crafting table, a
     * chest and so on. (The server still closes the container if the player gets too far away.)
     */
    private void updateWalking() {
        if (!(inner instanceof AbstractContainerScreen<?>)) return;
        Minecraft mc = Minecraft.getInstance();
        boolean typing = isTyping();
        long window = mc.getWindow().getWindow();
        KeyMapping[] keys = {
                mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight,
                mc.options.keyJump, mc.options.keySprint, mc.options.keyShift};
        for (KeyMapping k : keys) {
            InputConstants.Key key = k.getKey();
            if (key.getType() != InputConstants.Type.KEYSYM) continue;
            boolean down = !typing && InputConstants.isKeyDown(window, key.getValue());
            KeyMapping.set(key, down);
        }
    }

    @Override
    public void removed() {
        updateWalking();
        if (!handedOver) {
            inner.removed();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return inner.isPauseScreen();
    }

    /** Nothing is drawn in 2D. */
    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    // ---- drawing the real screen into the texture ---------------------------------------------------

    void renderOffscreen(float partialTick) {
        if (failed) return;
        Minecraft mc = Minecraft.getInstance();
        this.partial = partialTick;

        double[] p = cursor();
        int mx = p != null ? (int) Math.floor(p[0]) : -10000;
        int my = p != null ? (int) Math.floor(p[1]) : -10000;

        RenderTarget main = mc.getMainRenderTarget();
        Matrix4f savedProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        Integer oldBlur = WorldScreens.disableBlur(mc);
        rendering = true;
        try {
            TextureTarget t = WorldScreens.target();
            t.setClearColor(0f, 0f, 0f, 0f);
            t.clear(Minecraft.ON_OSX);
            t.bindWrite(true);
            RenderSystem.setProjectionMatrix(
                    new Matrix4f().setOrtho(0f, WorldScreens.VW, WorldScreens.VH, 0f, 1000f, 21000f),
                    VertexSorting.ORTHOGRAPHIC_Z);

            GuiGraphics g = new VirtualGuiGraphics(mc, mc.renderBuffers().bufferSource());
            inner.renderWithTooltip(g, mx, my, partialTick);
            g.flush();
        } catch (Throwable ex) {
            failed = true;
            LOGGER.error(
                    "Could not draw a container screen into the world, using the normal screen instead", ex);
        } finally {
            rendering = false;
            RenderSystem.disableScissor();
            WorldScreens.restoreBlur(mc, oldBlur);
            RenderSystem.setProjectionMatrix(savedProjection, VertexSorting.ORTHOGRAPHIC_Z);
            main.bindWrite(true);
        }

        if (failed) {
            // fall back to the normal 2D screen
            mc.execute(() -> {
                handedOver = true;
                WorldScreens.bypassOnce = true;
                mc.setScreen(inner);
            });
        }
    }

    /** GuiGraphics for the virtual screen: its size is ours, and the dark overlay behind menus is skipped. */
    private static final class VirtualGuiGraphics extends GuiGraphics {
        private static final int OVERLAY_FROM = -1072689136;
        private static final int OVERLAY_TO = -804253680;

        VirtualGuiGraphics(Minecraft mc, MultiBufferSource.BufferSource buffers) {
            super(mc, buffers);
        }

        // Clipping rectangles (lists, scroll areas): the game computes them for the real window, but we draw into
        // a smaller texture, so they are recomputed here in the texture's own pixels.
        private final ArrayDeque<int[]> scissors = new ArrayDeque<>();

        @Override
        public void enableScissor(int x1, int y1, int x2, int y2) {
            super.enableScissor(x1, y1, x2, y2);
            int[] r = {x1, y1, x2, y2};
            int[] top = scissors.peek();
            if (top != null) {
                r = new int[] {Math.max(top[0], x1), Math.max(top[1], y1), Math.min(top[2], x2), Math.min(top[3], y2)};
            }
            scissors.push(r);
            applyOwnScissor();
        }

        @Override
        public void disableScissor() {
            super.disableScissor();
            if (!scissors.isEmpty()) scissors.pop();
            applyOwnScissor();
        }

        private void applyOwnScissor() {
            this.flush();
            int[] r = scissors.peek();
            if (r == null) {
                RenderSystem.disableScissor();
                return;
            }
            int ss = WorldScreens.SS;
            int w = Math.max(0, r[2] - r[0]);
            int h = Math.max(0, r[3] - r[1]);
            RenderSystem.enableScissor(r[0] * ss, (WorldScreens.VH - r[3]) * ss, w * ss, h * ss);
        }

        public int guiWidth() {
            return WorldScreens.VW;
        }

        public int guiHeight() {
            return WorldScreens.VH;
        }

        @Override
        public void fillGradient(int x1, int y1, int x2, int y2, int colorFrom, int colorTo) {
            boolean overlay = x1 == 0 && y1 == 0 && x2 >= WorldScreens.VW && y2 >= WorldScreens.VH
                    && colorFrom == OVERLAY_FROM && colorTo == OVERLAY_TO;
            if (!overlay) {
                super.fillGradient(x1, y1, x2, y2, colorFrom, colorTo);
            }
        }
    }

    // ---- input: converted to the virtual screen and forwarded ---------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double[] p = cursor();
        if (p == null) return false;
        lastGx = p[0];
        lastGy = p[1];
        return inner.mouseClicked(p[0], p[1], button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        double[] p = cursor();
        double gx = p != null ? p[0] : lastGx;
        double gy = p != null ? p[1] : lastGy;
        return inner.mouseReleased(gx, gy, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        double[] p = cursor();
        double gx = p != null ? p[0] : lastGx;
        double gy = p != null ? p[1] : lastGy;
        double dx = gx - lastGx;
        double dy = gy - lastGy;
        lastGx = gx;
        lastGy = gy;
        return inner.mouseDragged(gx, gy, button, dx, dy);
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        double[] p = cursor();
        if (p != null) {
            lastGx = p[0];
            lastGy = p[1];
            inner.mouseMoved(p[0], p[1]);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (Screen.hasControlDown()) {
            // Ctrl + wheel: make the panel bigger or smaller
            WorldScreens.userScale = Math.max(0.4, Math.min(3.0, WorldScreens.userScale * (scrollY > 0 ? 1.1 : 1.0 / 1.1)));
            return true;
        }
        double[] p = cursor();
        if (p == null) return false;
        return inner.mouseScrolled(p[0], p[1], scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return inner.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        return inner.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return inner.charTyped(codePoint, modifiers);
    }
}
