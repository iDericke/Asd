package com.floatingcontainers;

import net.minecraft.world.phys.Vec3;

/** Layout of the floating window and ray picking. Shared by the renderer, the client clicks and the server. */
public final class WindowGeometry {
    public static final int COLS = 9;
    public static final float SLOT = 0.19f;
    public static final float PAD = 0.06f;
    public static final float HEADER = 0.17f;
    public static final float BTN = 0.16f;
    /** How much the window leans back, in degrees (0 = vertical wall, 90 = lying flat). */
    public static final float TILT = 30.0f;
    public static final int BUTTONS = 5; // 0 = sort, 1 = take all, 2 = store all, 3 = move (client only), 4 = close
    public static final int BTN_MOVE = 3;
    public static final int BTN_CLOSE = 4;
    /** The ray hit the panel but not a slot or button. */
    public static final int NONE = Integer.MAX_VALUE;

    private WindowGeometry() {}

    public record Hit(double distance, int target) {}

    public static float width() {
        return COLS * SLOT + 2 * PAD;
    }

    public static float height(int rows) {
        return rows * SLOT + HEADER + 2 * PAD;
    }

    public static float slotX(int i) {
        return -width() / 2 + PAD + (i % COLS + 0.5f) * SLOT;
    }

    public static float slotY(int i, int rows) {
        return height(rows) / 2 - PAD - HEADER - (i / COLS + 0.5f) * SLOT;
    }

    public static float buttonX(int b) {
        return -width() / 2 + PAD + (b + 0.5f) * (BTN + 0.01f);
    }

    public static float buttonY(int rows) {
        return height(rows) / 2 - PAD - HEADER / 2;
    }

    /** The three world-space axes of the panel: "right", "up" and the normal (pointing towards the viewer). */
    public record Basis(Vec3 right, Vec3 up, Vec3 normal) {}

    /** Basis of the classic window: faces the horizontal direction of its yaw and leans back by TILT. */
    public static Basis fixedBasis(float yRotDegrees) {
        double theta = Math.toRadians(yRotDegrees);
        double phi = Math.toRadians(TILT);
        double hx0 = Math.sin(theta), hz0 = Math.cos(theta); // horizontal direction towards the viewer
        return new Basis(
                new Vec3(Math.cos(theta), 0, -Math.sin(theta)),
                new Vec3(-hx0 * Math.sin(phi), Math.cos(phi), -hz0 * Math.sin(phi)),
                new Vec3(hx0 * Math.cos(phi), Math.sin(phi), hz0 * Math.cos(phi)));
    }

    /** Returns what the player is looking at on the window, or null if the ray misses the panel. */
    public static Hit raycast(FloatingWindowEntity w, Vec3 eye, Vec3 look, double maxDist) {
        return raycast(w, eye, look, maxDist, fixedBasis(w.getYRot()));
    }

    /** Same, with an explicit panel orientation (used when the window is turned towards the camera). */
    public static Hit raycast(FloatingWindowEntity w, Vec3 eye, Vec3 look, double maxDist, Basis basis) {
        return raycast(w, eye, look, maxDist, basis, w.anchor());
    }

    /** Same, with the panel centre given explicitly (the camera-facing window is lifted above the entity). */
    public static Hit raycast(FloatingWindowEntity w, Vec3 eye, Vec3 look, double maxDist, Basis basis, Vec3 c) {
        Vec3 r = basis.right(), u = basis.up(), n = basis.normal();

        double den = look.dot(n);
        if (den > -1.0E-4) return null; // looking at the back or parallel

        double t = ((c.x - eye.x) * n.x + (c.y - eye.y) * n.y + (c.z - eye.z) * n.z) / den;
        if (t < 0 || t > maxDist) return null;

        double hx = eye.x + look.x * t - c.x;
        double hy = eye.y + look.y * t - c.y;
        double hz = eye.z + look.z * t - c.z;
        double s = w.getRenderScale();
        double lx = (hx * r.x + hy * r.y + hz * r.z) / s;
        double ly = (hx * u.x + hy * u.y + hz * u.z) / s;

        int rows = w.getRows();
        float W = width(), H = height(rows);
        if (Math.abs(lx) > W / 2 || Math.abs(ly) > H / 2) return null;

        // buttons
        for (int b = 0; b < BUTTONS; b++) {
            if (Math.abs(lx - buttonX(b)) <= BTN / 2 && Math.abs(ly - buttonY(rows)) <= HEADER / 2) {
                return new Hit(t, -(b + 1));
            }
        }
        // slots
        double col = Math.floor((lx + W / 2 - PAD) / SLOT);
        double row = Math.floor((H / 2 - PAD - HEADER - ly) / SLOT);
        if (col >= 0 && col < COLS && row >= 0 && row < rows) {
            return new Hit(t, (int) (row * COLS + col));
        }
        return new Hit(t, NONE);
    }
}
