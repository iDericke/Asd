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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** The floating inventory window. Draws nothing itself: the renderer does it on the client. */
public class FloatingWindowEntity extends Entity {
    private static final EntityDataAccessor<BlockPos> DATA_POS =
            SynchedEntityData.defineId(FloatingWindowEntity.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Integer> DATA_ROWS =
            SynchedEntityData.defineId(FloatingWindowEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_SELECTED =
            SynchedEntityData.defineId(FloatingWindowEntity.class, EntityDataSerializers.INT);

    private static final EntityDataAccessor<Float> DATA_SCALE =
            SynchedEntityData.defineId(FloatingWindowEntity.class, EntityDataSerializers.FLOAT);

    public static final float MIN_SCALE = 0.5f;
    public static final float MAX_SCALE = 2.5f;
    public static final float HOVER_BOOST = 0.3f;

    /** Client only: 0 = normal size, 1 = fully enlarged because the player is pointing at the window. */
    public float hoverAnim = 0.0f;

    /** Client only: copy of the container contents, sent by the server. */
    public List<ItemStack> clientItems = new ArrayList<>();

    /** Client only: where the window is being dragged to while the player is moving it (null = not moving). */
    public Vec3 clientMovePos = null;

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
        builder.define(DATA_SCALE, 1.0f);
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

    public float getWindowScale() {
        return this.entityData.get(DATA_SCALE);
    }

    public void setWindowScale(float scale) {
        this.entityData.set(DATA_SCALE, Math.max(MIN_SCALE, Math.min(MAX_SCALE, scale)));
    }

    /** Size actually used to draw and to aim (includes the hover enlargement). */
    public float getRenderScale() {
        return getWindowScale() * (1.0f + HOVER_BOOST * hoverAnim);
    }

    /** Where the window is drawn and aimed at (the drag position while it is being moved). */
    public Vec3 anchor() {
        return clientMovePos != null ? clientMovePos : position();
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
