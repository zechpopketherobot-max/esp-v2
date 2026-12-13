package com.storageesp;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

public class StorageEspMod implements ClientModInitializer {

    public record Target(AABB box, int rgb) {}

    /** Cached results, refreshed a few times a second, drawn every frame. */
    public static final List<Target> TARGETS = new ArrayList<>();

    public static KeyMapping MENU_KEY;
    private static KeyMapping TOGGLE_KEY;
    private int tickCounter = 0;

    @Override
    public void onInitializeClient() {
        EspConfig.load();

        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("storageesp", "main"));

        MENU_KEY = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.storageesp.menu", InputConstants.Type.KEYSYM, InputConstants.KEY_RSHIFT, category));
        TOGGLE_KEY = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.storageesp.toggle", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), category));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (MENU_KEY.consumeClick()) {
                if (client.screen == null) client.setScreen(new EspScreen());
            }
            while (TOGGLE_KEY.consumeClick()) {
                EspConfig cfg = EspConfig.get();
                cfg.enabled = !cfg.enabled;
                EspConfig.save();
            }
            if (++tickCounter >= 5) { // ~4x per second
                tickCounter = 0;
                scan(client);
            }
        });

        EspRenderer.init();
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> EspRenderer.close());
    }

    // ---------------------------------------------------------------- scanning

    private static void scan(Minecraft mc) {
        TARGETS.clear();
        EspConfig cfg = EspConfig.get();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null || !cfg.enabled) return;

        double rangeSq = (double) cfg.range * cfg.range;
        double px = player.getX(), py = player.getY(), pz = player.getZ();
        int chunkRadius = (cfg.range >> 4) + 1;
        int pcx = Mth.floor(px) >> 4;
        int pcz = Mth.floor(pz) >> 4;

        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                // On the client this returns an empty chunk (no block entities) if it isn't loaded.
                LevelChunk chunk = level.getChunk(pcx + dx, pcz + dz);

                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    StorageType type = StorageType.of(be);
                    if (type == null || !cfg.isOn(type)) continue;

                    BlockPos pos = be.getBlockPos();
                    double ddx = pos.getX() + 0.5 - px;
                    double ddy = pos.getY() + 0.5 - py;
                    double ddz = pos.getZ() + 0.5 - pz;
                    if (ddx * ddx + ddy * ddy + ddz * ddz > rangeSq) continue;

                    AABB box = boxFor(level, pos, be.getBlockState(), type);
                    if (box != null) TARGETS.add(new Target(box, cfg.color(type)));
                }
            }
        }
    }

    private static AABB chestBox(BlockPos pos) {
        double i = 1.0 / 16.0;
        return new AABB(pos.getX() + i, pos.getY(), pos.getZ() + i,
                pos.getX() + 1 - i, pos.getY() + 14.0 / 16.0, pos.getZ() + 1 - i);
    }

    private static AABB union(AABB a, AABB b) {
        return new AABB(Math.min(a.minX, b.minX), Math.min(a.minY, b.minY), Math.min(a.minZ, b.minZ),
                Math.max(a.maxX, b.maxX), Math.max(a.maxY, b.maxY), Math.max(a.maxZ, b.maxZ));
    }

    /** Double chests become one merged box (the RIGHT half defers to the LEFT half). */
    private static AABB boxFor(Level level, BlockPos pos, BlockState st, StorageType type) {
        if (type == StorageType.CHEST || type == StorageType.TRAPPED_CHEST || type == StorageType.ENDER_CHEST) {
            AABB single = chestBox(pos);
            if (st.getBlock() instanceof ChestBlock && st.hasProperty(ChestBlock.TYPE)) {
                ChestType ct = st.getValue(ChestBlock.TYPE);
                if (ct != ChestType.SINGLE) {
                    BlockPos other = findPartner(level, pos, st);
                    if (other != null) {
                        if (ct == ChestType.RIGHT) return null;
                        return union(single, chestBox(other));
                    }
                }
            }
            return single;
        }
        return new AABB(pos).inflate(0.002);
    }

    private static BlockPos findPartner(Level level, BlockPos pos, BlockState st) {
        Direction facing = st.getValue(ChestBlock.FACING);
        ChestType ct = st.getValue(ChestBlock.TYPE);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (d.getAxis() == facing.getAxis()) continue;
            BlockPos np = pos.relative(d);
            BlockState ns = level.getBlockState(np);
            if (ns.is(st.getBlock())
                    && ns.hasProperty(ChestBlock.TYPE)
                    && ns.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                    && ns.getValue(ChestBlock.TYPE) != ct
                    && ns.getValue(ChestBlock.FACING) == facing) {
                return np;
            }
        }
        return null;
    }
}
