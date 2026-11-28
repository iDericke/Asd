package com.floatingcontainers;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@EventBusSubscriber(modid = FloatingContainers.MODID)
public class ContainerEvents {

    /** Sneak + right click with an empty hand on a chest / barrel / shulker box opens the floating window. */
    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (!player.isShiftKeyDown() || !player.getMainHandItem().isEmpty() || player.isSpectator()) {
            return;
        }
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        Container container = FloatingContainers.findContainer(level, pos);
        if (container == null) {
            return;
        }

        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);

        if (level.isClientSide || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        ServerLevel serverLevel = (ServerLevel) level;
        BlockPos key = FloatingContainers.containerKey(level, pos);

        // If this container already has a window, close it instead (toggle).
        var existing = serverLevel.getEntitiesOfClass(FloatingWindowEntity.class,
                new AABB(pos).inflate(16),
                w -> FloatingContainers.containerKey(level, w.getContainerPos()).equals(key));
        if (!existing.isEmpty()) {
            existing.forEach(FloatingWindowEntity::discard);
            return;
        }

        Vec3 spot = player.getEyePosition().add(player.getLookAngle().scale(1.8));
        float yaw = Mth.wrapDegrees(180.0f - player.getYRot());
        yaw = Math.round(yaw / 45.0f) * 45.0f;

        FloatingWindowEntity window = new FloatingWindowEntity(FloatingContainers.WINDOW.get(), serverLevel);
        window.setPos(spot.x, spot.y, spot.z);
        window.setYRot(yaw);
        window.setWindowScale(WindowActions.lastScale(player));
        window.setContainerPos(pos.immutable());
        window.setRows(Math.max(1, container.getContainerSize() / 9));
        serverLevel.addFreshEntity(window);
    }
}
