package com.floatingcontainers.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.floatingcontainers.FloatingWindowEntity;
import com.floatingcontainers.WindowGeometry;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

/**
 * Compatibility with "Dungeons Perspective" (mod id {@code dungeons_iso}, isometric camera).
 *
 * <p>In isometric mode two things stop working with the original code:
 * <ul>
 *   <li>the camera is far from the player (and usually orthographic), so a window that is built for the
 *       player's eyes looks skewed. Here the window is turned to face the camera instead;</li>
 *   <li>the player no longer aims with the screen centre: the mouse cursor is free. Here the aiming ray
 *       goes from the camera through the cursor.</li>
 * </ul>
 * The other mod is only read by reflection, so it is NOT needed to compile or to run: without it
 * everything behaves exactly like before.
 */
public final class IsoCompat {
    public static final String ISO_MODID = "dungeons_iso";
    private static final String ISO_MOD_CLASS = "com.cleannrooster.dungeons_iso.mod.Mod";

    /** Normal reach for the vanilla first-person ray. */
    private static final double VANILLA_REACH = 5.0;
    /** The isometric camera is far away from the player, so its rays have to be long. */
    private static final double ISO_REACH = 300.0;

    private static boolean resolved = false;
    private static boolean modLoaded = false;
    private static Field enabledField = null;
    private static Field noMouseField = null;
    private static Method getZoomMethod = null;

    /** The camera-facing window is lifted this many blocks so the ground does not cut its lower rows. */
    public static final double ISO_LIFT = 0.7;

    // Projection matrix seen while the world was drawn (updated by the renderer every frame).
    private static boolean projValid = false;
    private static boolean projOrtho = false;
    private static float projM00 = 0f;
    private static float projM11 = 0f;

    private IsoCompat() {}

    /** The window is turned to face the camera: panel axes (for picking) and the matching rotation (for drawing). */
    public record Billboard(WindowGeometry.Basis basis, Quaternionf rotation) {}

    /** A ray from where the player aims. {@code billboard} is null when the classic window layout is used. */
    public record Aim(Vec3 origin, Vec3 dir, double maxDist, Billboard billboard) {
        public WindowGeometry.Basis basisFor(FloatingWindowEntity w) {
            return billboard != null ? billboard.basis() : WindowGeometry.fixedBasis(w.getYRot());
        }

        /** What this ray hits on the given window, or null. */
        public WindowGeometry.Hit raycast(FloatingWindowEntity w) {
            Vec3 center = billboard != null ? w.anchor().add(0.0, ISO_LIFT, 0.0) : w.anchor();
            return WindowGeometry.raycast(w, origin, dir, maxDist, basisFor(w), center);
        }
    }

    // ------------------------------------------------------------------------------------------------

    /** True while the isometric mod is installed AND its view is switched on. */
    public static boolean isActive() {
        if (!resolved) {
            resolved = true;
            try {
                modLoaded = ModList.get() != null && ModList.get().isLoaded(ISO_MODID);
                if (modLoaded) {
                    Class<?> c = Class.forName(ISO_MOD_CLASS, true, IsoCompat.class.getClassLoader());
                    enabledField = c.getField("enabled");
                    try {
                        getZoomMethod = c.getMethod("getZoom");
                    } catch (Throwable ignored) {
                        getZoomMethod = null;
                    }
                    try {
                        noMouseField = c.getField("noMouse");
                    } catch (Throwable ignored) {
                        noMouseField = null;
                    }
                }
            } catch (Throwable t) {
                enabledField = null; // mod found but we cannot read its switch: assume it is on
            }
        }
        if (!modLoaded) return false;
        if (enabledField == null) return true;
        try {
            return enabledField.getBoolean(null);
        } catch (Throwable t) {
            return true;
        }
    }

    private static boolean isNoMouse() {
        if (noMouseField == null) return false;
        try {
            return noMouseField.getBoolean(null);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Called by the renderer while the world is drawn, so the click code knows the real projection. */
    public static void captureProjection() {
        try {
            Matrix4f p = RenderSystem.getProjectionMatrix();
            projM00 = p.m00();
            projM11 = p.m11();
            projOrtho = Math.abs(p.m33()) > 0.5f; // orthographic matrices have m33 = 1, perspective ones 0
            projValid = projM00 != 0f && projM11 != 0f;
        } catch (Throwable t) {
            projValid = false;
        }
    }

    /** Camera-facing orientation, or null when the isometric view is not active. */
    public static Billboard billboard(Minecraft mc) {
        return isActive() ? cameraBillboard(mc) : null;
    }

    /** Height of the visible world area, in blocks, at the given distance from the camera (-1 if unknown). */
    public static double visibleWorldHeight(double depth) {
        if (!projValid || projM11 == 0f) return -1.0;
        return projOrtho ? 2.0 / projM11 : 2.0 * depth / projM11;
    }

    /** Camera-facing orientation, always (does not need the isometric mod). */
    public static Billboard cameraBillboard(Minecraft mc) {
        Camera cam = mc.gameRenderer.getMainCamera();
        Vector3f look = new Vector3f(cam.getLookVector());
        Vector3f up = new Vector3f(cam.getUpVector());
        Vector3f left = new Vector3f(cam.getLeftVector());
        Vector3f right = new Vector3f(left).negate();
        Vector3f back = new Vector3f(look).negate();

        // Axes of the panel: +X = screen right, +Y = screen up, +Z = towards the camera.
        Quaternionf rot = new Quaternionf().setFromNormalized(new Matrix3f(right, up, back));
        WindowGeometry.Basis basis = new WindowGeometry.Basis(
                new Vec3(right.x, right.y, right.z),
                new Vec3(up.x, up.y, up.z),
                new Vec3(back.x, back.y, back.z));
        return new Billboard(basis, rot);
    }

    /** The ray the player is aiming with right now. */
    public static Aim aim(Minecraft mc, float partialTick) {
        LocalPlayer player = mc.player;
        Billboard bb = billboard(mc);
        if (bb == null) {
            return new Aim(player.getEyePosition(partialTick), player.getViewVector(partialTick), VANILLA_REACH, null);
        }
        return cursorAim(mc, bb);
    }

    /** Ray from the camera through the mouse cursor (works with or without the isometric mod). */
    public static Aim cursorAim(Minecraft mc, Billboard bb) {
        Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 camPos = cam.getPosition();
        Vec3 right = bb.basis().right();
        Vec3 up = bb.basis().up();
        Vec3 look = bb.basis().normal().scale(-1.0);

        // Cursor position in [-1, 1]. The isometric mod keeps Minecraft's "mouse grabbed" flag ON even though
        // the real cursor is free, so that flag cannot be used. Only a controller (noMouse) uses the centre.
        double nx = 0.0, ny = 0.0;
        if (!isNoMouse()) {
            double sw = Math.max(1, mc.getWindow().getScreenWidth());
            double sh = Math.max(1, mc.getWindow().getScreenHeight());
            nx = mc.mouseHandler.xpos() / sw * 2.0 - 1.0;
            ny = 1.0 - mc.mouseHandler.ypos() / sh * 2.0;
        }

        double ox, oy;
        boolean ortho = projOrtho;
        if (projValid) {
            ox = nx / projM00;
            oy = ny / projM11;
        } else {
            // projection not seen yet: use the isometric mod's own orthographic formula (zoom * 2 half-height)
            double halfH = 0.0;
            try {
                if (getZoomMethod != null) halfH = ((Number) getZoomMethod.invoke(null)).doubleValue() * 2.0;
            } catch (Throwable ignored) {
                halfH = 0.0;
            }
            if (halfH <= 0.0) {
                return new Aim(camPos, look, ISO_REACH, bb);
            }
            double aspect = (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
            ox = nx * halfH * aspect;
            oy = ny * halfH;
            ortho = true;
        }
        if (ortho) {
            // parallel rays: same direction for every pixel, the origin slides over the camera plane
            Vec3 origin = camPos.add(right.scale(ox)).add(up.scale(oy));
            return new Aim(origin, look, ISO_REACH, bb);
        }
        // perspective: all rays start at the camera and fan out
        Vec3 dir = look.add(right.scale(ox)).add(up.scale(oy)).normalize();
        return new Aim(camPos, dir, ISO_REACH, bb);
    }
}
