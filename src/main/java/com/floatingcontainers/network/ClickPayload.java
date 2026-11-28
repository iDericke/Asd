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

/** Client -> server: the player clicked on a slot (target >= 0) or a button (target < 0) of a window. */
public record ClickPayload(int entityId, int target, int button, boolean shift) implements CustomPacketPayload {
    public static final Type<ClickPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(FloatingContainers.MODID, "click"));

    public static final StreamCodec<FriendlyByteBuf, ClickPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ClickPayload::entityId,
            ByteBufCodecs.INT, ClickPayload::target,
            ByteBufCodecs.VAR_INT, ClickPayload::button,
            ByteBufCodecs.BOOL, ClickPayload::shift,
            ClickPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ClickPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                WindowActions.click(player, payload.entityId(), payload.target(), payload.button(), payload.shift());
            }
        });
    }
}
