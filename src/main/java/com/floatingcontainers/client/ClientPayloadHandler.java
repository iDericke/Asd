package com.floatingcontainers.client;

import java.util.ArrayList;

import com.floatingcontainers.FloatingWindowEntity;
import com.floatingcontainers.network.ContentsPayload;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Only ever called on the client. */
public final class ClientPayloadHandler {
    private ClientPayloadHandler() {}

    public static void handleContents(ContentsPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) return;
            Entity e = mc.level.getEntity(payload.entityId());
            if (e instanceof FloatingWindowEntity w) {
                w.clientItems = new ArrayList<>(payload.items());
            }
        });
    }
}
