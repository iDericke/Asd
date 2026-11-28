package com.floatingcontainers;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;

/** Server side: everything that happens when a player clicks on the floating window. */
public final class WindowActions {
    private WindowActions() {}

    /** Last size each player chose, so new windows open with it. */
    private static final java.util.Map<java.util.UUID, Float> LAST_SCALE = new java.util.HashMap<>();

    public static float lastScale(net.minecraft.world.entity.player.Player player) {
        return LAST_SCALE.getOrDefault(player.getUUID(), 1.0f);
    }

    public static void rescale(ServerPlayer player, int entityId, int dir) {
        Entity e = player.level().getEntity(entityId);
        if (!(e instanceof FloatingWindowEntity w) || player.distanceToSqr(w) > 100.0) {
            return;
        }
        float s = Math.round((w.getWindowScale() + 0.1f * Integer.signum(dir)) * 10.0f) / 10.0f;
        w.setWindowScale(s);
        LAST_SCALE.put(player.getUUID(), w.getWindowScale());
    }


    /** The player placed the window somewhere else. Only accepted close to the player. */
    public static void move(ServerPlayer player, int entityId, double x, double y, double z) {
        Entity e = player.level().getEntity(entityId);
        if (!(e instanceof FloatingWindowEntity w) || player.distanceToSqr(w) > 100.0) {
            return;
        }
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            return;
        }
        if (player.getEyePosition().distanceToSqr(x, y, z) > 81.0) { // at most 9 blocks from the player
            return;
        }
        w.setPos(x, y, z);
    }

    public static void click(ServerPlayer player, int entityId, int target, int button, boolean shift) {
        Entity e = player.level().getEntity(entityId);
        if (!(e instanceof FloatingWindowEntity w) || player.distanceToSqr(w) > 64.0) {
            return;
        }
        Container c = w.getContainer();
        if (c == null || c.getContainerSize() != w.getRows() * 9) {
            w.discard();
            return;
        }

        player.level().playSound(null, w.getX(), w.getY(), w.getZ(),
                SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.4f, 1.0f);

        if (target < 0) {
            int b = -target - 1;
            switch (b) {
                case 0 -> sort(c);
                case 1 -> takeAll(player, c, shift);
                case 2 -> storeAll(player, c, shift);
                case WindowGeometry.BTN_CLOSE -> {
                    w.discard();
                    return;
                }
                default -> {
                    return;
                }
            }
        } else if (target < c.getContainerSize()) {
            slotClick(player, w, c, target, button, shift);
        } else {
            return;
        }
        c.setChanged();
        player.getInventory().setChanged();
        w.sendContents();
    }

    // ---------- slots ----------

    private static void slotClick(ServerPlayer player, FloatingWindowEntity w, Container c, int slot, int button, boolean shift) {
        ItemStack cur = c.getItem(slot);
        ItemStack held = player.getMainHandItem();

        if (shift) {
            // Shift click: slot -> player inventory, or held item -> empty slot
            if (!cur.isEmpty()) {
                player.getInventory().add(cur);
                c.setItem(slot, cur.isEmpty() ? ItemStack.EMPTY : cur);
            } else if (!held.isEmpty() && accepts(c, slot, held)) {
                c.setItem(slot, held.copy());
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            }
            return;
        }

        if (button == 1) {
            // Right click: interact with the item in the main hand
            if (held.isEmpty() && !cur.isEmpty()) {
                player.setItemInHand(InteractionHand.MAIN_HAND, cur.copy());
                c.setItem(slot, ItemStack.EMPTY);
            } else if (!held.isEmpty() && cur.isEmpty()) {
                if (accepts(c, slot, held)) {
                    c.setItem(slot, held.copy());
                    player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                }
            } else if (!held.isEmpty()) {
                if (ItemStack.isSameItemSameComponents(cur, held)) {
                    int space = Math.min(cur.getMaxStackSize(), c.getMaxStackSize()) - cur.getCount();
                    int move = Math.min(space, held.getCount());
                    if (move > 0) {
                        cur.grow(move);
                        held.shrink(move);
                    }
                } else if (accepts(c, slot, held)) {
                    ItemStack old = cur.copy();
                    c.setItem(slot, held.copy());
                    player.setItemInHand(InteractionHand.MAIN_HAND, old);
                }
            }
            return;
        }

        // Left click: select a slot, then click another one to move / merge / swap
        int sel = w.getSelected();
        if (sel < 0 || sel >= c.getContainerSize() || c.getItem(sel).isEmpty()) {
            if (!cur.isEmpty()) {
                w.setSelected(slot);
            }
            return;
        }
        if (sel == slot) {
            w.setSelected(-1);
            return;
        }
        ItemStack a = c.getItem(sel);
        ItemStack b = c.getItem(slot);
        if (b.isEmpty()) {
            c.setItem(slot, a.copy());
            c.setItem(sel, ItemStack.EMPTY);
        } else if (ItemStack.isSameItemSameComponents(a, b) && b.getCount() < Math.min(b.getMaxStackSize(), c.getMaxStackSize())) {
            int move = Math.min(a.getCount(), Math.min(b.getMaxStackSize(), c.getMaxStackSize()) - b.getCount());
            b.grow(move);
            a.shrink(move);
            if (a.isEmpty()) {
                c.setItem(sel, ItemStack.EMPTY);
            }
        } else {
            ItemStack ac = a.copy();
            c.setItem(sel, b.copy());
            c.setItem(slot, ac);
        }
        w.setSelected(-1);
    }

    // ---------- buttons ----------

    private static void sort(Container c) {
        List<ItemStack> all = new ArrayList<>();
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i).copy();
            if (s.isEmpty()) continue;
            for (ItemStack t : all) {
                if (ItemStack.isSameItemSameComponents(t, s) && t.getCount() < t.getMaxStackSize()) {
                    int m = Math.min(s.getCount(), t.getMaxStackSize() - t.getCount());
                    t.grow(m);
                    s.shrink(m);
                    if (s.isEmpty()) break;
                }
            }
            if (!s.isEmpty()) all.add(s);
        }
        all.sort(Comparator
                .comparing((ItemStack s) -> BuiltInRegistries.ITEM.getKey(s.getItem()).toString())
                .thenComparing(s -> -s.getCount()));
        c.clearContent();
        for (int i = 0; i < all.size() && i < c.getContainerSize(); i++) {
            c.setItem(i, all.get(i));
        }
    }

    private static void takeAll(ServerPlayer player, Container c, boolean onlyMatching) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (s.isEmpty()) continue;
            if (onlyMatching && !contains(inv.items, s)) continue;
            inv.add(s);
            c.setItem(i, s.isEmpty() ? ItemStack.EMPTY : s);
        }
    }

    private static void storeAll(ServerPlayer player, Container c, boolean onlyMatching) {
        Inventory inv = player.getInventory();
        List<ItemStack> contents = new ArrayList<>();
        for (int i = 0; i < c.getContainerSize(); i++) contents.add(c.getItem(i));

        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack s = inv.items.get(i);
            if (s.isEmpty()) continue;
            if (onlyMatching && !contains(contents, s)) continue;
            insert(c, s);
            inv.items.set(i, s.isEmpty() ? ItemStack.EMPTY : s);
        }
    }

    // ---------- helpers ----------

    private static boolean contains(List<ItemStack> list, ItemStack s) {
        for (ItemStack t : list) {
            if (!t.isEmpty() && ItemStack.isSameItemSameComponents(t, s)) return true;
        }
        return false;
    }

    /** Puts as much as possible of s into the container. s is reduced by what was moved. */
    private static void insert(Container c, ItemStack s) {
        int max = Math.min(s.getMaxStackSize(), c.getMaxStackSize());
        for (int i = 0; i < c.getContainerSize() && !s.isEmpty(); i++) {
            ItemStack t = c.getItem(i);
            if (!t.isEmpty() && ItemStack.isSameItemSameComponents(t, s) && t.getCount() < max) {
                int m = Math.min(s.getCount(), max - t.getCount());
                t.grow(m);
                s.shrink(m);
            }
        }
        for (int i = 0; i < c.getContainerSize() && !s.isEmpty(); i++) {
            if (c.getItem(i).isEmpty() && accepts(c, i, s)) {
                c.setItem(i, s.split(Math.min(s.getCount(), max)));
            }
        }
    }

    private static boolean accepts(Container c, int slot, ItemStack s) {
        if (c instanceof ShulkerBoxBlockEntity && Block.byItem(s.getItem()) instanceof ShulkerBoxBlock) {
            return false; // no shulker box inside a shulker box
        }
        return c.canPlaceItem(slot, s);
    }
}
