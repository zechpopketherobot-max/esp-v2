package com.storageesp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

public class EspConfig {
    public boolean enabled = true;
    public boolean outline = true;
    public boolean fill = true;
    public boolean tracers = false;
    public int range = 96;        // blocks
    public int fillOpacity = 25;  // percent
    public Map<String, Boolean> types = new HashMap<>();
    public Map<String, Integer> colors = new HashMap<>();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static EspConfig instance;

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("storageesp.json");
    }

    public static EspConfig get() {
        if (instance == null) load();
        return instance;
    }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) instance = GSON.fromJson(Files.readString(p), EspConfig.class);
        } catch (Exception ignored) {
        }
        if (instance == null) instance = new EspConfig();
        if (instance.types == null) instance.types = new HashMap<>();
        if (instance.colors == null) instance.colors = new HashMap<>();
    }

    public static void save() {
        try {
            Files.writeString(path(), GSON.toJson(get()));
        } catch (Exception ignored) {
        }
    }

    public boolean isOn(StorageType t) {
        return types.getOrDefault(t.name(), t.defaultOn);
    }

    public void setOn(StorageType t, boolean on) {
        types.put(t.name(), on);
    }

    public int color(StorageType t) {
        return colors.getOrDefault(t.name(), t.defaultColor);
    }

    public void setColor(StorageType t, int rgb) {
        colors.put(t.name(), rgb);
    }
}
