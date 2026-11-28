package com.floatingcontainers.network;

import com.floatingcontainers.FloatingContainers;
import com.floatingcontainers.WindowActions;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client -> server: the player scrolled the mouse wheel over a window (dir = +1 bigger, -1 smaller). */
public record ScalePayload(int entityId, int dir) implements CustomPacketPayload {
    public static final Type<ScalePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(FloatingContainers.MODID, "scale"));

    public static final StreamCodec<FriendlyByteBuf, ScalePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ScalePayload::entityId,
            ByteBufCodecs.INT, ScalePayload::dir,
            ScalePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ScalePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                WindowActions.rescale(player, payload.entityId(), payload.dir());
            }
        });
    }
}
