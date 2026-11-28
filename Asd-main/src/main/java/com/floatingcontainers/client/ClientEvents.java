package com.floatingcontainers.client;

import com.floatingcontainers.FloatingContainers;
import com.floatingcontainers.FloatingWindowEntity;
import com.floatingcontainers.WindowGeometry;
import com.floatingcontainers.network.ClickPayload;
import com.floatingcontainers.network.ScalePayload;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public class ClientEvents {
    private static long lastClick = 0;

    @EventBusSubscriber(modid = FloatingContainers.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class ModBus {
        @SubscribeEvent
        public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(FloatingContainers.WINDOW.get(), FloatingWindowRenderer::new);
        }
    }

    @EventBusSubscriber(modid = FloatingContainers.MODID, value = Dist.CLIENT)
    public static class GameBus {
        /** Mouse wheel while pointing at a window changes its size (instead of changing the hotbar slot). */
        @SubscribeEvent
        public static void onScroll(InputEvent.MouseScrollingEvent event) {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            if (player == null || mc.level == null || mc.screen != null) return;
            if (event.getScrollDeltaY() == 0) return;

            IsoCompat.Aim aim = IsoCompat.aim(mc, 1.0f);
            FloatingWindowEntity bestWindow = null;
            double bestDist = Double.MAX_VALUE;
            for (FloatingWindowEntity w : mc.level.getEntitiesOfClass(
                    FloatingWindowEntity.class, player.getBoundingBox().inflate(8.0))) {
                WindowGeometry.Hit hit = aim.raycast(w);
                if (hit != null && hit.distance() < bestDist) {
                    bestDist = hit.distance();
                    bestWindow = w;
                }
            }
            if (bestWindow == null) return;

            event.setCanceled(true);
            PacketDistributor.sendToServer(new ScalePayload(bestWindow.getId(), event.getScrollDeltaY() > 0 ? 1 : -1));
        }

        /** Clicking (attack or use key) while looking at a window sends the click to the server. */
        @SubscribeEvent
        public static void onInteract(InputEvent.InteractionKeyMappingTriggered event) {
            if (!event.isAttack() && !event.isUseItem()) return;

            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            if (player == null || mc.level == null || mc.screen != null) return;

            WindowMover.validate(mc);
            if (WindowMover.isMoving()) {
                // a window is being moved: left click drops it, right click cancels
                event.setCanceled(true);
                event.setSwingHand(false);
                if (WindowMover.justStarted()) return;
                if (mc.level.getEntity(WindowMover.movingId) instanceof FloatingWindowEntity mw) {
                    if (event.isAttack()) {
                        WindowMover.place(mw);
                    } else {
                        WindowMover.cancel(mw);
                    }
                } else {
                    WindowMover.movingId = -1;
                }
                lastClick = Util.getMillis();
                return;
            }

            IsoCompat.Aim aim = IsoCompat.aim(mc, 1.0f);

            FloatingWindowEntity bestWindow = null;
            WindowGeometry.Hit best = null;
            for (FloatingWindowEntity w : mc.level.getEntitiesOfClass(
                    FloatingWindowEntity.class, player.getBoundingBox().inflate(8.0))) {
                WindowGeometry.Hit hit = aim.raycast(w);
                if (hit != null && (best == null || hit.distance() < best.distance())) {
                    best = hit;
                    bestWindow = w;
                }
            }
            if (best == null) return;

            event.setCanceled(true);
            event.setSwingHand(false);

            long now = Util.getMillis();
            if (now - lastClick < 120) return;
            lastClick = now;

            if (best.target() == -(WindowGeometry.BTN_MOVE + 1)) {
                // "move" button: handled on the client only
                if (event.isAttack()) {
                    WindowMover.start(bestWindow, aim);
                }
                return;
            }

            if (best.target() != WindowGeometry.NONE) {
                PacketDistributor.sendToServer(new ClickPayload(
                        bestWindow.getId(), best.target(), event.isAttack() ? 0 : 1, player.isShiftKeyDown()));
            }
        }
    }
}
