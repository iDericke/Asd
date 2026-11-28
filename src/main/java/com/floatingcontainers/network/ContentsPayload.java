package com.floatingcontainers.network;

import java.util.List;

import com.floatingcontainers.FloatingContainers;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Server -> client: current contents of the container shown by a window. */
public record ContentsPayload(int entityId, List<ItemStack> items) implements CustomPacketPayload {
    public static final Type<ContentsPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(FloatingContainers.MODID, "contents"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ContentsPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ContentsPayload::entityId,
            ItemStack.OPTIONAL_LIST_STREAM_CODEC, ContentsPayload::items,
            ContentsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
