package com.storageesp;

import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;

public enum StorageType {
    CHEST("Chest", 0xFFAA00, true),
    TRAPPED_CHEST("Trapped Chest", 0xFF4444, true),
    ENDER_CHEST("Ender Chest", 0xAA55FF, true),
    BARREL("Barrel", 0xC98B4A, true),
    SHULKER("Shulker Box", 0xFF66CC, true),
    HOPPER("Hopper", 0x9AA0A6, false),
    FURNACE("Furnace", 0xFF7A33, false),
    DISPENSER("Dispenser / Dropper", 0x66CCFF, false),
    BREWING("Brewing Stand", 0x55FF88, false);

    public final String label;
    public final int defaultColor;
    public final boolean defaultOn;

    StorageType(String label, int defaultColor, boolean defaultOn) {
        this.label = label;
        this.defaultColor = defaultColor;
        this.defaultOn = defaultOn;
    }

    /** Returns null if the block entity isn't a storage type we track. */
    public static StorageType of(BlockEntity be) {
        if (be instanceof TrappedChestBlockEntity) return TRAPPED_CHEST; // must be before ChestBlockEntity
        if (be instanceof ChestBlockEntity) return CHEST;
        if (be instanceof EnderChestBlockEntity) return ENDER_CHEST;
        if (be instanceof BarrelBlockEntity) return BARREL;
        if (be instanceof ShulkerBoxBlockEntity) return SHULKER;
        if (be instanceof HopperBlockEntity) return HOPPER;
        if (be instanceof AbstractFurnaceBlockEntity) return FURNACE;
        if (be instanceof DispenserBlockEntity) return DISPENSER; // includes droppers
        if (be instanceof BrewingStandBlockEntity) return BREWING;
        return null;
    }
}
