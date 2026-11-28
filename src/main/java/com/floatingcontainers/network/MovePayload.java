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

/** Client -> server: the player dropped the window at a new position. */
public record MovePayload(int entityId, double x, double y, double z) implements CustomPacketPayload {
    public static final Type<MovePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(FloatingContainers.MODID, "move"));

    public static final StreamCodec<FriendlyByteBuf, MovePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, MovePayload::entityId,
            ByteBufCodecs.DOUBLE, MovePayload::x,
            ByteBufCodecs.DOUBLE, MovePayload::y,
            ByteBufCodecs.DOUBLE, MovePayload::z,
            MovePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(MovePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                WindowActions.move(player, payload.entityId(), payload.x(), payload.y(), payload.z());
            }
        });
    }
}
