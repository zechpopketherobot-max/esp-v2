package com.storageesp;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Clean, flat config menu. Laid out in "virtual" coordinates (0,0 = panel top-left)
 * and scaled down automatically if the window / GUI scale is too small.
 */
public class EspScreen extends Screen {

    private static final int W = 290, PAD = 16, HEADER_H = 52;

    private static final int C_DIM = 0x99000000;
    private static final int C_BG = 0xF2121318;
    private static final int C_BORDER = 0xFF2A2D38;
    private static final int C_HOVER = 0xFF1D2029;
    private static final int C_ACCENT = 0xFF5B8CFF;
    private static final int C_TEXT = 0xFFE8EAF0;
    private static final int C_MUTED = 0xFF7F8594;
    private static final int C_OFF = 0xFF3B3F4B;

    private static final int[] PALETTE = {
            0xFFAA00, 0xFF4444, 0xAA55FF, 0xC98B4A, 0xFF66CC, 0x9AA0A6,
            0xFF7A33, 0x66CCFF, 0x55FF88, 0xFFFF55, 0xFFFFFF, 0x5B8CFF};

    private final EspConfig cfg = EspConfig.get();
    private final List<Row> rows = new ArrayList<>();
    private Row dragging;
    private int panelH;
    private float scale = 1f;
    private float ox, oy;

    public EspScreen() {
        super(Component.literal("Storage ESP"));
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void init() {
        rows.clear();
        rows.add(new Toggle("Enabled", () -> cfg.enabled, v -> cfg.enabled = v));
        rows.add(new Header("RENDER"));
        rows.add(new Toggle("Outline", () -> cfg.outline, v -> cfg.outline = v));
        rows.add(new Toggle("Fill", () -> cfg.fill, v -> cfg.fill = v));
        rows.add(new Toggle("Tracers", () -> cfg.tracers, v -> cfg.tracers = v));
        rows.add(new Slider("Range", 16, 256, () -> cfg.range, v -> cfg.range = v, " blocks"));
        rows.add(new Slider("Fill opacity", 5, 60, () -> cfg.fillOpacity, v -> cfg.fillOpacity = v, "%"));
        rows.add(new Header("STORAGE  (click swatch to change color)"));
        for (StorageType t : StorageType.values()) rows.add(new TypeRow(t));

        int y = HEADER_H;
        for (Row r : rows) {
            r.y = y;
            y += r.h;
        }
        panelH = y + PAD;

        scale = Math.min(1f, (height - 12f) / panelH);
        ox = (width - W * scale) / 2f;
        oy = (height - panelH * scale) / 2f;
    }

    @Override
    public void removed() {
        EspConfig.save();
        StorageEspMod.TARGETS.clear(); // force a fresh scan with the new settings
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ render

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        g.fill(0, 0, width, height, C_DIM);

        g.pose().pushMatrix();
        g.pose().translate(ox, oy);
        g.pose().scale(scale, scale);

        double mx = (mouseX - ox) / scale;
        double my = (mouseY - oy) / scale;

        // panel
        g.fill(-1, -1, W + 1, panelH + 1, C_BORDER);
        g.fill(0, 0, W, panelH, C_BG);
        g.fill(0, 0, W, 2, C_ACCENT);

        // title
        g.drawString(font, "Storage ESP", PAD, 16, C_TEXT, false);
        g.drawString(font, "see containers through walls", PAD, 29, C_MUTED, false);
        g.fill(PAD, HEADER_H - 6, W - PAD, HEADER_H - 5, C_BORDER);

        for (Row r : rows) r.draw(g, mx, my);

        g.pose().popMatrix();
    }

    // ------------------------------------------------------------------- input

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = (event.x() - ox) / scale;
        double my = (event.y() - oy) / scale;
        if (event.button() == 0) {
            for (Row r : rows) {
                if (r.hit(mx, my)) {
                    r.click(mx, my);
                    dragging = r;
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (dragging != null) {
            dragging.drag((event.x() - ox) / scale);
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = null;
        return super.mouseReleased(event);
    }

    // -------------------------------------------------------------------- rows

    private abstract class Row {
        int y;
        int h;

        Row(int h) {
            this.h = h;
        }

        abstract void draw(GuiGraphics g, double mx, double my);

        void click(double mx, double my) {}

        void drag(double mx) {}

        boolean hit(double mx, double my) {
            return mx >= PAD - 6 && mx <= W - PAD + 6 && my >= y && my < y + h;
        }

        void hover(GuiGraphics g, double mx, double my) {
            if (hit(mx, my)) g.fill(PAD - 6, y, W - PAD + 6, y + h, C_HOVER);
        }
    }

    private class Header extends Row {
        final String text;

        Header(String text) {
            super(24);
            this.text = text;
        }

        @Override
        void draw(GuiGraphics g, double mx, double my) {
            g.drawString(font, text, PAD, y + 12, C_MUTED, false);
        }

        @Override
        boolean hit(double mx, double my) {
            return false;
        }
    }

    private class Toggle extends Row {
        final String label;
        final BooleanSupplier get;
        final Consumer<Boolean> set;

        Toggle(String label, BooleanSupplier get, Consumer<Boolean> set) {
            super(22);
            this.label = label;
            this.get = get;
            this.set = set;
        }

        @Override
        void draw(GuiGraphics g, double mx, double my) {
            hover(g, mx, my);
            g.drawString(font, label, PAD, y + 7, C_TEXT, false);
            drawSwitch(g, W - PAD - 26, y + 5, get.getAsBoolean());
        }

        @Override
        void click(double mx, double my) {
            set.accept(!get.getAsBoolean());
        }
    }

    private class Slider extends Row {
        final String label, suffix;
        final int min, max;
        final IntSupplier get;
        final IntConsumer set;

        Slider(String label, int min, int max, IntSupplier get, IntConsumer set, String suffix) {
            super(32);
            this.label = label;
            this.min = min;
            this.max = max;
            this.get = get;
            this.set = set;
            this.suffix = suffix;
        }

        @Override
        void draw(GuiGraphics g, double mx, double my) {
            hover(g, mx, my);
            int v = get.getAsInt();
            g.drawString(font, label, PAD, y + 5, C_TEXT, false);
            String val = v + suffix;
            g.drawString(font, val, W - PAD - font.width(val), y + 5, C_MUTED, false);

            int tx = PAD, tw = W - PAD * 2, ty = y + 21;
            g.fill(tx, ty, tx + tw, ty + 3, C_OFF);
            int fw = Math.round(tw * (v - min) / (float) (max - min));
            g.fill(tx, ty, tx + fw, ty + 3, C_ACCENT);
            g.fill(tx + fw - 2, ty - 3, tx + fw + 2, ty + 6, 0xFFFFFFFF);
        }

        @Override
        void click(double mx, double my) {
            drag(mx);
        }

        @Override
        void drag(double mx) {
            int tx = PAD, tw = W - PAD * 2;
            double t = Math.max(0, Math.min(1, (mx - tx) / tw));
            set.accept((int) Math.round(min + t * (max - min)));
        }
    }

    private class TypeRow extends Row {
        final StorageType type;

        TypeRow(StorageType type) {
            super(20);
            this.type = type;
        }

        @Override
        void draw(GuiGraphics g, double mx, double my) {
            hover(g, mx, my);
            int rgb = cfg.color(type);
            boolean on = cfg.isOn(type);
            int a = on ? 0xFF000000 : 0x66000000;

            g.fill(PAD, y + 4, PAD + 12, y + 16, C_BORDER);
            g.fill(PAD + 1, y + 5, PAD + 11, y + 15, a | (rgb & 0xFFFFFF));
            g.drawString(font, type.label, PAD + 20, y + 6, on ? C_TEXT : C_MUTED, false);
            drawSwitch(g, W - PAD - 26, y + 4, on);
        }

        @Override
        void click(double mx, double my) {
            if (mx < PAD + 16) { // swatch -> cycle color
                int cur = cfg.color(type) & 0xFFFFFF;
                int idx = -1;
                for (int i = 0; i < PALETTE.length; i++) if (PALETTE[i] == cur) idx = i;
                cfg.setColor(type, PALETTE[(idx + 1) % PALETTE.length]);
            } else {
                cfg.setOn(type, !cfg.isOn(type));
            }
        }
    }

    private static void drawSwitch(GuiGraphics g, int x, int y, boolean on) {
        g.fill(x, y, x + 26, y + 12, on ? C_ACCENT : C_OFF);
        int kx = on ? x + 16 : x + 2;
        g.fill(kx, y + 2, kx + 8, y + 10, 0xFFFFFFFF);
    }
}
