package com.floatingcontainers;

import java.util.ArrayList;
import java.util.List;

import com.floatingcontainers.network.ContentsPayload;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.Container;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

/** The floating inventory window. Draws nothing itself: the renderer does it on the client. */
public class FloatingWindowEntity extends Entity {
    private static final EntityDataAccessor<BlockPos> DATA_POS =
            SynchedEntityData.defineId(FloatingWindowEntity.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Integer> DATA_ROWS =
            SynchedEntityData.defineId(FloatingWindowEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_SELECTED =
            SynchedEntityData.defineId(FloatingWindowEntity.class, EntityDataSerializers.INT);

    /** Client only: copy of the container contents, sent by the server. */
    public List<ItemStack> clientItems = new ArrayList<>();

    private int age;

    public FloatingWindowEntity(EntityType<? extends FloatingWindowEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_POS, BlockPos.ZERO);
        builder.define(DATA_ROWS, 3);
        builder.define(DATA_SELECTED, -1);
    }

    public BlockPos getContainerPos() {
        return this.entityData.get(DATA_POS);
    }

    public void setContainerPos(BlockPos pos) {
        this.entityData.set(DATA_POS, pos);
    }

    public int getRows() {
        return this.entityData.get(DATA_ROWS);
    }

    public void setRows(int rows) {
        this.entityData.set(DATA_ROWS, rows);
    }

    public int getSelected() {
        return this.entityData.get(DATA_SELECTED);
    }

    public void setSelected(int slot) {
        this.entityData.set(DATA_SELECTED, slot);
    }

    public Container getContainer() {
        return FloatingContainers.findContainer(level(), getContainerPos());
    }

    @Override
    public void tick() {
        if (level().isClientSide) {
            return;
        }
        age++;
        Container c = getContainer();
        if (c == null || c.getContainerSize() != getRows() * 9 || level().getNearestPlayer(this, 12.0) == null) {
            discard();
            return;
        }
        if (age % 10 == 1) {
            sendContents(c);
        }
    }

    public void sendContents() {
        Container c = getContainer();
        if (c != null) {
            sendContents(c);
        }
    }

    private void sendContents(Container c) {
        List<ItemStack> list = new ArrayList<>(c.getContainerSize());
        for (int i = 0; i < c.getContainerSize(); i++) {
            list.add(c.getItem(i).copy());
        }
        PacketDistributor.sendToPlayersTrackingEntity(this, new ContentsPayload(getId(), list));
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
