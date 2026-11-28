package com.floatingcontainers.client;

import java.util.List;

import org.joml.Matrix4f;

import com.floatingcontainers.FloatingWindowEntity;
import com.floatingcontainers.WindowGeometry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

public class FloatingWindowRenderer extends EntityRenderer<FloatingWindowEntity> {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final String[] LABELS = {"Az", "\u2193", "\u2191", "M", "x"};

    public FloatingWindowRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(FloatingWindowEntity entity) {
        return ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    }

    @Override
    public boolean shouldRender(FloatingWindowEntity entity, Frustum frustum, double x, double y, double z) {
        return true; // the entity's hitbox is tiny, but the window is big
    }

    @Override
    public void render(FloatingWindowEntity entity, float entityYaw, float partialTick,
                       PoseStack ps, MultiBufferSource buffer, int packedLight) {
        Minecraft mc = Minecraft.getInstance();
        int rows = entity.getRows();
        float W = WindowGeometry.width();
        float H = WindowGeometry.height(rows);

        int hover = Integer.MIN_VALUE;
        boolean over = false;
        LocalPlayer player = mc.player;
        IsoCompat.Aim aim = null;
        if (player != null) {
            IsoCompat.captureProjection();
            aim = IsoCompat.aim(mc, partialTick);
            if (WindowMover.isMoving(entity)) {
                WindowMover.update(entity, aim, player);
            }
            WindowGeometry.Hit hit = aim.raycast(entity);
            if (hit != null) {
                hover = hit.target();
                over = true;
            }
        }
        // smooth enlargement while the player points at the window
        entity.hoverAnim += ((over ? 1.0f : 0.0f) - entity.hoverAnim) * 0.25f;
        if (Math.abs(entity.hoverAnim - (over ? 1.0f : 0.0f)) < 0.01f) entity.hoverAnim = over ? 1.0f : 0.0f;
        int selected = entity.getSelected();

        ps.pushPose();
        if (entity.clientMovePos != null) {
            // being dragged: shift from where the entity is drawn to where the cursor holds it
            double cx = net.minecraft.util.Mth.lerp(partialTick, entity.xo, entity.getX());
            double cy = net.minecraft.util.Mth.lerp(partialTick, entity.yo, entity.getY());
            double cz = net.minecraft.util.Mth.lerp(partialTick, entity.zo, entity.getZ());
            ps.translate(entity.clientMovePos.x - cx, entity.clientMovePos.y - cy, entity.clientMovePos.z - cz);
        }
        IsoCompat.Billboard billboard = aim != null ? aim.billboard() : null;
        if (billboard != null) {
            // isometric camera: the window always faces the camera
            ps.translate(0.0, IsoCompat.ISO_LIFT, 0.0);
            ps.mulPose(billboard.rotation());
        } else {
            ps.mulPose(Axis.YP.rotationDegrees(entity.getYRot()));
            ps.mulPose(Axis.XP.rotationDegrees(-WindowGeometry.TILT));
        }
        float scale = entity.getRenderScale();
        ps.scale(scale, scale, scale);

        VertexConsumer vc = buffer.getBuffer(RenderType.entityCutoutNoCull(WHITE));

        // frame and background
        rect(ps, vc, -W / 2 - 0.015f, -H / 2 - 0.015f, W / 2 + 0.015f, H / 2 + 0.015f, -0.008f, 0xFF2B2B2B);
        rect(ps, vc, -W / 2, -H / 2, W / 2, H / 2, 0.0f, 0xFFC6C6C6);

        // buttons
        float by = WindowGeometry.buttonY(rows);
        for (int b = 0; b < WindowGeometry.BUTTONS; b++) {
            float bx = WindowGeometry.buttonX(b);
            int color = hover == -(b + 1) ? 0xFFA8A8FF : 0xFF6E6E6E;
            rect(ps, vc, bx - WindowGeometry.BTN / 2, by - 0.07f, bx + WindowGeometry.BTN / 2, by + 0.07f, 0.008f, color);
        }

        // slots
        float half = WindowGeometry.SLOT / 2 - 0.006f;
        for (int i = 0; i < rows * WindowGeometry.COLS; i++) {
            float sx = WindowGeometry.slotX(i);
            float sy = WindowGeometry.slotY(i, rows);
            int color = i == selected ? 0xFF55CC55 : (i == hover ? 0xFFB4B4FF : 0xFF8B8B8B);
            rect(ps, vc, sx - half, sy - half, sx + half, sy + half, 0.008f, color);
        }

        // button labels
        Font font = mc.font;
        for (int b = 0; b < WindowGeometry.BUTTONS; b++) {
            drawText(ps, buffer, font, LABELS[b], WindowGeometry.buttonX(b), by, 0.025f, 0.0085f, true, 0xFFFFFFFF);
        }

        // items and counts
        List<ItemStack> items = entity.clientItems;
        for (int i = 0; i < rows * WindowGeometry.COLS && i < items.size(); i++) {
            ItemStack stack = items.get(i);
            if (stack.isEmpty()) continue;
            float sx = WindowGeometry.slotX(i);
            float sy = WindowGeometry.slotY(i, rows);

            ps.pushPose();
            ps.translate(sx, sy, 0.02f);
            float s = 0.15f;
            ps.scale(s, s, s * 0.2f);
            mc.getItemRenderer().renderStatic(stack, ItemDisplayContext.GUI, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, ps, buffer, entity.level(), i);
            ps.popPose();

            if (stack.getCount() > 1) {
                String txt = Integer.toString(stack.getCount());
                float ts = 0.0075f;
                ps.pushPose();
                ps.translate(sx + WindowGeometry.SLOT / 2 - 0.015f, sy - WindowGeometry.SLOT / 2 + 0.012f, 0.05f);
                ps.scale(ts, -ts, ts);
                font.drawInBatch(txt, -font.width(txt), -8f, 0xFFFFFFFF, true, ps.last().pose(), buffer,
                        Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
                ps.popPose();
            }
        }

        ps.popPose();
    }

    private static void drawText(PoseStack ps, MultiBufferSource buffer, Font font, String text,
                                 float x, float y, float z, float scale, boolean center, int color) {
        ps.pushPose();
        ps.translate(x, y, z);
        ps.scale(scale, -scale, scale);
        float tx = center ? -font.width(text) / 2.0f : 0f;
        font.drawInBatch(text, tx, -4f, color, false, ps.last().pose(), buffer,
                Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        ps.popPose();
    }

    private static void rect(PoseStack ps, VertexConsumer vc, float x0, float y0, float x1, float y1, float z, int argb) {
        PoseStack.Pose pose = ps.last();
        Matrix4f m = pose.pose();
        int a = argb >>> 24 & 255, r = argb >>> 16 & 255, g = argb >>> 8 & 255, b = argb & 255;
        vertex(vc, pose, m, x0, y0, z, r, g, b, a);
        vertex(vc, pose, m, x1, y0, z, r, g, b, a);
        vertex(vc, pose, m, x1, y1, z, r, g, b, a);
        vertex(vc, pose, m, x0, y1, z, r, g, b, a);
    }

    private static void vertex(VertexConsumer vc, PoseStack.Pose pose, Matrix4f m,
                               float x, float y, float z, int r, int g, int b, int a) {
        vc.addVertex(m, x, y, z)
                .setColor(r, g, b, a)
                .setUv(0.5f, 0.5f)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, 0.0f, 0.0f, 1.0f);
    }
}
