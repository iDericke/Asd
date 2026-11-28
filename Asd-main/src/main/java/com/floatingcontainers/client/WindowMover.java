package com.floatingcontainers.client;

import com.floatingcontainers.FloatingWindowEntity;
import com.floatingcontainers.network.MovePayload;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * "Move" button: while active the window follows the cursor (it slides on a plane that faces the camera,
 * so its distance from the camera does not change). Left click drops it there, right click cancels.
 */
public final class WindowMover {
    /** Farthest the window may be dragged from the player's eyes. */
    private static final double MAX_REACH = 6.5;

    public static int movingId = -1;
    private static Vec3 planePoint = Vec3.ZERO;
    private static Vec3 grabOffset = Vec3.ZERO;
    private static long startedAt = 0;

    private WindowMover() {}

    public static boolean isMoving() {
        return movingId >= 0;
    }

    public static boolean isMoving(FloatingWindowEntity w) {
        return w.getId() == movingId;
    }

    /** Ignore clicks right after pressing the button, so the same click does not drop the window at once. */
    public static boolean justStarted() {
        return Util.getMillis() - startedAt < 250;
    }

    private static Vec3 liftOf(IsoCompat.Aim aim) {
        return aim.billboard() != null ? new Vec3(0.0, IsoCompat.ISO_LIFT, 0.0) : Vec3.ZERO;
    }

    private static Vec3 hitPlane(IsoCompat.Aim aim, Vec3 point, Vec3 normal) {
        double den = aim.dir().dot(normal);
        if (Math.abs(den) < 1.0E-4) return null;
        double t = point.subtract(aim.origin()).dot(normal) / den;
        if (t < 0 || t > 1000.0) return null;
        return aim.origin().add(aim.dir().scale(t));
    }

    public static void start(FloatingWindowEntity w, IsoCompat.Aim aim) {
        planePoint = w.anchor().add(liftOf(aim));
        Vec3 hit = hitPlane(aim, planePoint, aim.basisFor(w).normal());
        grabOffset = hit != null ? hit.subtract(planePoint) : Vec3.ZERO;
        movingId = w.getId();
        startedAt = Util.getMillis();
        w.clientMovePos = w.position();
    }

    /** Called every frame by the renderer while this window is being moved. */
    public static void update(FloatingWindowEntity w, IsoCompat.Aim aim, LocalPlayer player) {
        Vec3 hit = hitPlane(aim, planePoint, aim.basisFor(w).normal());
        if (hit == null) return;
        Vec3 pos = hit.subtract(grabOffset).subtract(liftOf(aim));

        Vec3 eye = player.getEyePosition();
        Vec3 d = pos.subtract(eye);
        if (d.length() > MAX_REACH) {
            pos = eye.add(d.normalize().scale(MAX_REACH));
        }
        w.clientMovePos = pos;
    }

    public static void place(FloatingWindowEntity w) {
        Vec3 p = w.clientMovePos;
        if (p != null) {
            PacketDistributor.sendToServer(new MovePayload(w.getId(), p.x, p.y, p.z));
            // move it here right away; the server's own position update would take a moment to arrive
            w.setPos(p.x, p.y, p.z);
            w.xo = w.xOld = p.x;
            w.yo = w.yOld = p.y;
            w.zo = w.zOld = p.z;
        }
        finish(w);
    }

    public static void cancel(FloatingWindowEntity w) {
        finish(w);
    }

    private static void finish(FloatingWindowEntity w) {
        if (w != null) w.clientMovePos = null;
        movingId = -1;
    }

    /** Drops the state if the window disappeared (closed, out of range, world change). */
    public static void validate(Minecraft mc) {
        if (movingId < 0) return;
        if (mc.level == null || !(mc.level.getEntity(movingId) instanceof FloatingWindowEntity)) {
            movingId = -1;
        }
    }
}
