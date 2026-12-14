package com.semfractions.client;

import com.semfractions.Faction;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Procedurally drawn flags and fallback emblems, so the mod needs no binary assets to look good. */
final class CardArt {

    /** Draws the national flag of the faction into the given rectangle. */
    static void flag(GuiGraphics g, Faction f, int x, int y, int w, int h) {
        switch (f) {
            case RUSSIA -> {
                int t = h / 3;
                g.fill(x, y, x + w, y + t, 0xFFFFFFFF);
                g.fill(x, y + t, x + w, y + 2 * t, 0xFF0039A6);
                g.fill(x, y + 2 * t, x + w, y + h, 0xFFD52B1E);
            }
            case USA -> {
                for (int i = 0; i < 13; i++) {
                    int y1 = y + i * h / 13;
                    int y2 = y + (i + 1) * h / 13;
                    g.fill(x, y1, x + w, y2, i % 2 == 0 ? 0xFFB22234 : 0xFFFFFFFF);
                }
                int cw = w * 2 / 5;
                int ch = 7 * h / 13;
                g.fill(x, y, x + cw, y + ch, 0xFF3C3B6E);
                for (int r = 0; r < 4; r++) {
                    for (int c = 0; c < 5; c++) {
                        int px = x + (c + 1) * cw / 6;
                        int py = y + (r + 1) * ch / 5;
                        g.fill(px, py, px + 1, py + 1, 0xFFFFFFFF);
                    }
                }
            }
            case PMC -> {
                g.fill(x, y, x + w, y + h, 0xFF202326);
                int cx = x + w / 2;
                int cy = y + h / 2;
                int r = Math.max(4, h / 3);
                int acc = f.accent();
                // crosshair
                g.fill(cx - r, cy - r, cx + r, cy - r + 1, acc);
                g.fill(cx - r, cy + r - 1, cx + r, cy + r, acc);
                g.fill(cx - r, cy - r, cx - r + 1, cy + r, acc);
                g.fill(cx + r - 1, cy - r, cx + r, cy + r, acc);
                g.fill(cx - r - 3, cy, cx - 2, cy + 1, 0xFFFFFFFF);
                g.fill(cx + 2, cy, cx + r + 3, cy + 1, 0xFFFFFFFF);
                g.fill(cx, cy - r - 3, cx + 1, cy - 2, 0xFFFFFFFF);
                g.fill(cx, cy + 2, cx + 1, cy + r + 3, 0xFFFFFFFF);
            }
        }
    }

    /**
     * Fallback emblem: a shield with the faction's initials.
     * Resource packs can replace it with assets/sem_fractions/textures/gui/emblem_<id>.png (256x256).
     */
    static void shield(GuiGraphics g, Font font, Faction f, int cx, int top, int size) {
        int color = f.emblemColor();
        int half = size * 3 / 8;
        int bodyH = size * 3 / 5;
        int tipH = size - bodyH;
        drawShield(g, cx, top, half, bodyH, tipH, color);
        drawShield(g, cx, top + 3, half - 3, bodyH - 3, tipH - 1, 0xFF1A1C1F);
        drawShield(g, cx, top + 6, half - 6, bodyH - 6, tipH - 2, (f.accent() & 0xFFFFFF) | 0xFF000000);

        Component label = Component.translatable(f.shortKey()).withStyle(net.minecraft.ChatFormatting.BOLD);
        float scale = Math.max(1.2f, size / 32f);
        g.pose().pushPose();
        g.pose().translate(cx, top + bodyH / 2f + 2, 0);
        g.pose().scale(scale, scale, 1f);
        g.drawString(font, label, -font.width(label) / 2, -4, 0xFFFFFFFF, true);
        g.pose().popPose();
    }

    private static void drawShield(GuiGraphics g, int cx, int top, int half, int bodyH, int tipH, int color) {
        if (half <= 0 || bodyH <= 0) return;
        g.fill(cx - half, top, cx + half, top + bodyH, color);
        for (int r = 0; r < tipH; r++) {
            int hw = half * (tipH - r) / Math.max(1, tipH);
            g.fill(cx - hw, top + bodyH + r, cx + hw, top + bodyH + r + 1, color);
        }
    }

    static int lerpColor(int a, int b, float t) {
        int ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255;
        int br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
        int r = (int) (ar + (br - ar) * t);
        int gr = (int) (ag + (bg - ag) * t);
        int bl = (int) (ab + (bb - ab) * t);
        return 0xFF000000 | r << 16 | gr << 8 | bl;
    }

    private CardArt() {}
}
