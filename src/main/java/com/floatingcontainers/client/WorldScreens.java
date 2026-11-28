package com.floatingcontainers.client;

import java.io.IOException;

import com.floatingcontainers.FloatingContainers;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.joml.Matrix4f;

/**
 * Every container screen of the game (inventory, crafting table, furnace, anvil, villagers, modded ones...)
 * is shown as a floating panel in the world that faces the camera, and is used with the mouse cursor.
 *
 * <p>How it works: the real screen is created by the game as usual, but wrapped in a {@link WorldScreenHost}.
 * The real screen is drawn into an off-screen texture, the texture is drawn as a panel in the world, and the
 * mouse/keyboard events are forwarded to the real screen with the cursor converted to the panel's coordinates.
 */
@EventBusSubscriber(modid = FloatingContainers.MODID, value = Dist.CLIENT)
public final class WorldScreens {
    /** Set to false to get the normal 2D screens back. */
    public static final boolean ENABLED = true;

    /** Size of the virtual screen in GUI units (16:9), and the texture resolution multiplier. */
    public static final int VW = 480;
    public static final int VH = 270;
    public static final int SS = 2;
    /** World size of one GUI unit, in blocks, before the automatic and the manual (Ctrl + wheel) scaling. */
    public static final double PIXEL = 0.0075;
    /** Part of the visible height that the virtual screen takes up when it opens. */
    private static final double FIT = 0.7;

    public static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(FloatingContainers.MODID, "world_screen");

    /** Manual size multiplier (Ctrl + mouse wheel over the panel); kept between openings. */
    static double userScale = 1.0;
    /** Set when a screen must be opened the normal way (after a failure). */
    static boolean bypassOnce = false;

    private static TextureTarget target;

    private WorldScreens() {}

    /** The texture the panel is drawn from: it simply points at the colour buffer of our off-screen target. */
    private static final class TargetTexture extends AbstractTexture {
        @Override
        public int getId() {
            return target != null ? target.getColorTextureId() : -1;
        }

        @Override
        public void releaseId() {
            // the id belongs to the render target, never delete it from here
        }

        @Override
        public void load(ResourceManager manager) throws IOException {
            // nothing to load
        }
    }

    static TextureTarget target() {
        if (target == null) {
            target = new TextureTarget(VW * SS, VH * SS, true, Minecraft.ON_OSX);
            target.setClearColor(0f, 0f, 0f, 0f);
            Minecraft.getInstance().getTextureManager().register(TEXTURE, new TargetTexture());
        }
        return target;
    }

    // ------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onOpening(ScreenEvent.Opening event) {
        if (!ENABLED) return;
        Screen next = event.getNewScreen();
        if (bypassOnce) {
            bypassOnce = false;
            return;
        }
        if (next instanceof AbstractContainerScreen<?> acs && Minecraft.getInstance().level != null) {
            event.setNewScreen(new WorldScreenHost(acs));
        }
    }

    /** Draws the real screen into the texture (once per frame, after the world has been drawn). */
    @SubscribeEvent
    public static void onScreenRenderPost(ScreenEvent.Render.Post event) {
        if (event.getScreen() instanceof WorldScreenHost host) {
            host.renderOffscreen(event.getPartialTick());
        }
    }

    /** Draws the panel in the world, facing the camera. */
    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER) return;

        // always remember the world projection: the cursor ray needs it
        IsoCompat.captureProjection();

        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof WorldScreenHost host) || host.failed) return;

        IsoCompat.Billboard bb = IsoCompat.cameraBillboard(mc);
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        ps.translate(host.anchor.x - cam.x, host.anchor.y - cam.y, host.anchor.z - cam.z);
        ps.mulPose(bb.rotation());

        float hw = (float) (VW * host.worldPixel() / 2.0);
        float hh = (float) (VH * host.worldPixel() / 2.0);
        Matrix4f m = ps.last().pose();

        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        RenderType type = RenderType.textSeeThrough(TEXTURE);
        VertexConsumer vc = buffers.getBuffer(type);
        // the texture is upside down: its top row is at v = 1
        vertex(vc, m, -hw, -hh, 0f, 0f);
        vertex(vc, m, hw, -hh, 1f, 0f);
        vertex(vc, m, hw, hh, 1f, 1f);
        vertex(vc, m, -hw, hh, 0f, 1f);
        buffers.endBatch(type);

        ps.popPose();
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, float x, float y, float u, float v) {
        vc.addVertex(m, x, y, 0f).setColor(255, 255, 255, 255).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
    }

    // ------------------------------------------------------------------------------------------------

    /** Where the mouse cursor is on the panel, in GUI units of the virtual screen, or null if it is not over it. */
    static double[] hit(WorldScreenHost host, IsoCompat.Aim aim, IsoCompat.Billboard bb) {
        Vec3 n = bb.basis().normal();
        double den = aim.dir().dot(n);
        if (Math.abs(den) < 1.0E-4) return null;
        double t = host.anchor.subtract(aim.origin()).dot(n) / den;
        if (t < 0) return null;
        Vec3 d = aim.origin().add(aim.dir().scale(t)).subtract(host.anchor);
        double lx = d.dot(bb.basis().right());
        double ly = d.dot(bb.basis().up());

        double hw = VW * host.worldPixel() / 2.0;
        double hh = VH * host.worldPixel() / 2.0;
        if (Math.abs(lx) > hw || Math.abs(ly) > hh) return null;
        return new double[] {(lx + hw) / (2 * hw) * VW, (hh - ly) / (2 * hh) * VH};
    }

    /** Auto scale so the virtual screen takes up a comfortable part of the view, whatever the camera. */
    static double autoScale(double depth) {
        double visible = IsoCompat.visibleWorldHeight(depth);
        if (visible <= 0) return 1.0;
        return FIT * visible / (VH * PIXEL);
    }
}
