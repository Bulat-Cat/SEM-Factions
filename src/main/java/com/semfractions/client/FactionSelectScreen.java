package com.semfractions.client;

import com.semfractions.Faction;
import com.semfractions.SemFractions;
import com.semfractions.network.FactionNetwork;
import com.semfractions.network.SelectFactionPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Three big cards: Russia, PMC, USA. Not closable with ESC until the player has picked a faction. */
public class FactionSelectScreen extends Screen {

    private static final int GAP = 14;

    private final Faction[] factions = Faction.values();
    private final float[] hover = new float[factions.length];
    private final boolean[] hasEmblem = new boolean[factions.length];
    @Nullable
    private final Faction current;
    private final boolean forced;

    private int ticks;
    private int cardW, cardH, x0, y0;

    public FactionSelectScreen(@Nullable Faction current, boolean forced) {
        super(Component.translatable("screen." + SemFractions.MODID + ".title"));
        this.current = current;
        this.forced = forced;
    }

    private static ResourceLocation emblemTexture(Faction f) {
        return new ResourceLocation(SemFractions.MODID, "textures/gui/emblem_" + f.id() + ".png");
    }

    @Override
    protected void init() {
        var resources = Minecraft.getInstance().getResourceManager();
        for (int i = 0; i < factions.length; i++) {
            hasEmblem[i] = resources.getResource(emblemTexture(factions[i])).isPresent();
        }
        cardW = Mth.clamp((width - 60 - 2 * GAP) / 3, 90, 160);
        cardH = Mth.clamp(height - 120, 150, 250);
        x0 = (width - (3 * cardW + 2 * GAP)) / 2;
        y0 = (height - cardH) / 2 + 8;
    }

    @Override
    public void tick() {
        ticks++;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return !forced;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int cardAt(double mx, double my) {
        for (int i = 0; i < factions.length; i++) {
            int x = x0 + i * (cardW + GAP);
            if (mx >= x && mx < x + cardW && my >= y0 - 6 && my < y0 + cardH) return i;
        }
        return -1;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fillGradient(0, 0, width, height, 0xF0101216, 0xF0060709);

        float t = Math.min(1f, (ticks + partialTick) / 14f);
        float ease = 1f - (1f - t) * (1f - t) * (1f - t);

        // title
        Component title = Component.translatable("screen." + SemFractions.MODID + ".title").withStyle(ChatFormatting.BOLD);
        g.pose().pushPose();
        g.pose().translate(width / 2f, y0 - 36 - (1f - ease) * 10f, 0);
        g.pose().scale(2f, 2f, 1f);
        g.drawCenteredString(font, title, 0, 0, 0xFFFFFFFF);
        g.pose().popPose();
        g.drawCenteredString(font, Component.translatable("screen." + SemFractions.MODID + ".subtitle"),
                width / 2, y0 - 16, 0xFF9A9DA3);

        int hovered = cardAt(mouseX, mouseY);
        for (int i = 0; i < factions.length; i++) {
            hover[i] += ((i == hovered ? 1f : 0f) - hover[i]) * 0.3f;
            int x = x0 + i * (cardW + GAP);
            // staggered slide-in + lift on hover
            float local = Mth.clamp(ease * 1.5f - i * 0.25f, 0f, 1f);
            int y = y0 + Math.round((1f - local) * 40f) - Math.round(hover[i] * 6f);
            drawCard(g, i, x, y);
        }

        // footer
        Component footer = hovered >= 0
                ? Component.translatable("screen." + SemFractions.MODID + ".enlist", Component.translatable(factions[hovered].nameKey()))
                : Component.translatable("screen." + SemFractions.MODID + ".hint");
        g.drawCenteredString(font, footer, width / 2, y0 + cardH + 14, 0xFFFFFFFF);
        if (!forced) {
            g.drawCenteredString(font, Component.translatable("screen." + SemFractions.MODID + ".esc"),
                    width / 2, y0 + cardH + 26, 0xFF6C7077);
        }
    }

    private void drawCard(GuiGraphics g, int i, int x, int y) {
        Faction f = factions[i];
        float h = hover[i];

        // glow + border + body
        int glow = ((int) (h * 110) << 24) | (f.accent() & 0xFFFFFF);
        g.fill(x - 4, y - 4, x + cardW + 4, y + cardH + 4, glow);
        g.fill(x, y, x + cardW, y + cardH, CardArt.lerpColor(0xFF3A3D42, f.accent(), h));
        g.fill(x + 2, y + 2, x + cardW - 2, y + cardH - 2, 0xFF1A1C1F);

        if (f == current) {
            g.drawString(font, Component.translatable("screen." + SemFractions.MODID + ".current"),
                    x + 6, y + 6, 0xFF55FF55, true);
        }

        // emblem
        int size = Mth.clamp(cardH - 150, 44, 96);
        int ex = x + (cardW - size) / 2;
        int ey = y + 16;
        if (hasEmblem[i]) {
            g.blit(emblemTexture(f), ex, ey, size, size, 0, 0, 256, 256, 256, 256);
        } else {
            CardArt.shield(g, font, f, x + cardW / 2, ey, size);
        }

        // flag block (bottom): grey plate with black border, flag inside, accent bar under it
        int barH = 8;
        int barY = y + cardH - 10 - barH;
        int plateH = Mth.clamp(cardH / 7, 24, 34);
        int plateY = barY - 8 - plateH;
        g.fill(x + 8, plateY, x + cardW - 8, plateY + plateH, 0xFF000000);
        g.fill(x + 10, plateY + 2, x + cardW - 10, plateY + plateH - 2, 0xFF808080);
        int flagH = plateH - 6;
        int flagW = flagH * 3 / 2;
        CardArt.flag(g, f, x + (cardW - flagW) / 2, plateY + 3, flagW, flagH);
        g.fill(x + 8, barY, x + cardW - 8, barY + barH, 0xFF000000);
        g.fill(x + 10, barY + 2, x + cardW - 10, barY + barH - 2, f.accent());

        // name + description between emblem and flag
        int textY = ey + size + 8;
        Component name = Component.translatable(f.nameKey()).withStyle(ChatFormatting.BOLD);
        List<FormattedCharSequence> nameLines = font.split(name, cardW - 16);
        for (int l = 0; l < Math.min(3, nameLines.size()); l++) {
            FormattedCharSequence line = nameLines.get(l);
            g.drawString(font, line, x + (cardW - font.width(line)) / 2, textY, 0xFFFFFFFF, true);
            textY += 10;
        }
        textY += 3;
        List<FormattedCharSequence> descLines = font.split(Component.translatable(f.descKey()), cardW - 16);
        for (int l = 0; l < Math.min(3, descLines.size()); l++) {
            if (textY + 9 > plateY - 2) break;
            FormattedCharSequence line = descLines.get(l);
            g.drawString(font, line, x + (cardW - font.width(line)) / 2, textY, 0xFF9A9DA3, false);
            textY += 10;
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int i = cardAt(mouseX, mouseY);
            if (i >= 0) {
                select(factions[i]);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        int index = keyCode - 49; // GLFW_KEY_1 = 49
        if (index >= 0 && index < factions.length) {
            select(factions[index]);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void select(Faction faction) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        FactionNetwork.sendToServer(new SelectFactionPacket(faction.ordinal()));
        onClose();
    }
}
