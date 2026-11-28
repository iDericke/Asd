package com.floatingcontainers;

import com.floatingcontainers.client.ClientPayloadHandler;
import com.floatingcontainers.network.ClickPayload;
import com.floatingcontainers.network.ContentsPayload;
import com.floatingcontainers.network.MovePayload;
import com.floatingcontainers.network.ScalePayload;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(FloatingContainers.MODID)
public class FloatingContainers {
    public static final String MODID = "floatingcontainers";

    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<FloatingWindowEntity>> WINDOW =
            ENTITIES.register("floating_window", () ->
                    EntityType.Builder.<FloatingWindowEntity>of(FloatingWindowEntity::new, MobCategory.MISC)
                            .sized(0.2f, 0.2f)
                            .clientTrackingRange(8)
                            .updateInterval(20)
                            .noSave()
                            .noSummon()
                            .fireImmune()
                            .build("floating_window"));

    public FloatingContainers(IEventBus modBus) {
        ENTITIES.register(modBus);
        modBus.addListener(this::registerPayloads);
    }

    private void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(ClickPayload.TYPE, ClickPayload.STREAM_CODEC, ClickPayload::handle);
        registrar.playToServer(MovePayload.TYPE, MovePayload.STREAM_CODEC, MovePayload::handle);
        registrar.playToServer(ScalePayload.TYPE, ScalePayload.STREAM_CODEC, ScalePayload::handle);
        registrar.playToClient(ContentsPayload.TYPE, ContentsPayload.STREAM_CODEC, ClientPayloadHandler::handleContents);
    }

    /** Returns the container at this position (chest, double chest, barrel or shulker box), or null. */
    public static Container findContainer(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        Block block = state.getBlock();
        if (block instanceof ChestBlock chest) {
            return ChestBlock.getContainer(chest, state, level, pos, true);
        }
        if (block instanceof BarrelBlock || block instanceof ShulkerBoxBlock) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof Container c) {
                return c;
            }
        }
        return null;
    }

    /** Same value for both halves of a double chest, so they share one window. */
    public static BlockPos containerKey(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE)
                && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
            return pos.asLong() <= other.asLong() ? pos : other;
        }
        return pos;
    }
}
