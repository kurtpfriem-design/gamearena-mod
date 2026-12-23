package de.gamearena;

import java.util.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

class Arcade extends Screen {
    static final String[] NAMES = {"Stapelturm", "Flatterflug", "Punktlandung", "Reaktionstest"};
    final int game;
    final Screen back;
    final Random random = new Random();
    final List<float[]> blocks = new ArrayList<>();
    Button main, exit;
    boolean running;
    int score, target;
    long start, last, green;
    float y, vy, pipe, gap;
    String info = "Drücke START (oder Leertaste)";

    Arcade(int game, Screen back) { super(Component.literal(NAMES[game])); this.game = game; this.back = back; }

    @Override protected void init() {
        main = addRenderableWidget(Button.builder(Component.literal("START / KLICK"), b -> press()).bounds(width / 2 - 100, height - 28, 130, 22).build());
        exit = addRenderableWidget(Button.builder(Component.literal("Zurück"), b -> minecraft.gui.setScreen(back)).bounds(width / 2 + 36, height - 28, 64, 22).build());
        setInitialFocus(main);
    }

    @Override public boolean isPauseScreen() { return false; }

    void press() {
        long now = System.currentTimeMillis();
        if (!running) {
            running = true; score = 0; start = last = now; info = "";
            blocks.clear(); blocks.add(new float[]{60, 80});
            y = 100; vy = -90; pipe = 220; gap = 100;
            target = 1 + random.nextInt(60);
            green = now + 1500 + random.nextInt(3500);
            return;
        }
        if (game == 0) {
            float[] top = blocks.get(blocks.size() - 1);
            float x = moving(top[1]), left = Math.max(x, top[0]), w = Math.min(x, top[0]) + top[1] - left;
            if (w <= 0) end("Daneben! Höhe: " + score);
            else { blocks.add(new float[]{left, w}); score++; }
        } else if (game == 1) vy = -90;
        else if (game == 2) {
            float t = (now - start) / 1000f;
            end(String.format("Ziel %d s, du: %.2f s, Abstand: %.2f s", target, t, Math.abs(t - target)));
        } else end(now < green ? "Zu früh!" : "Reaktion: " + (now - green) + " ms");
    }

    void end(String text) { running = false; info = text; }

    float moving(float w) {
        float range = 200 - w, t = (System.currentTimeMillis() - start) * (0.09f + score * 0.004f) % (2 * range + 0.01f);
        return t > range ? 2 * range - t : t;
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        long now = System.currentTimeMillis();
        float dt = Math.min(0.05f, (now - last) / 1000f);
        last = now;
        float s = Math.min(width - 20, height - 70) / 200f;
        int ox = (int) (width / 2 - 100 * s), oy = 30;
        g.fillGradient(0, 0, width, height, 0xFF1B1040, 0xFF6B2D7A);
        int sky = game == 3 && running ? (now < green ? 0xFFC0392B : 0xFF27AE60) : 0xFF120B2E;
        rect(g, ox, oy, s, 0, 0, 200, 200, sky);
        if (game == 0) {
            int first = Math.max(0, blocks.size() - 12);
            for (int i = first; i < blocks.size(); i++) {
                float[] b = blocks.get(i);
                rect(g, ox, oy, s, b[0], 188 - (i - first) * 12, b[1], 11, color(i));
            }
            if (running) {
                float w = blocks.get(blocks.size() - 1)[1];
                rect(g, ox, oy, s, moving(w), 188 - (blocks.size() - first) * 12, w, 11, color(blocks.size()));
            }
        } else if (game == 1) {
            if (running) {
                vy += 260 * dt; y += vy * dt; pipe -= (60 + score * 2) * dt;
                if (pipe < -24) { pipe = 200; gap = 50 + random.nextInt(100); score++; }
                if (y < 0 || y > 192 || pipe < 48 && pipe + 24 > 40 && (y < gap - 32 || y + 8 > gap + 32)) end("Autsch! Punkte: " + score);
            }
            float px = Math.max(0, pipe), pw = Math.min(200, pipe + 24) - px;
            if (pw > 0) {
                rect(g, ox, oy, s, px, 0, pw, gap - 32, 0xFF3DDC84);
                rect(g, ox, oy, s, px, gap + 32, pw, 168 - gap, 0xFF3DDC84);
            }
            rect(g, ox, oy, s, 40, Math.max(0, Math.min(192, y)), 8, 8, 0xFFFFD23F);
        }
        String line = !running ? info : game == 2 ? "Stoppe bei genau " + target + " Sekunden!"
            : game == 3 ? (now < green ? "Warte auf Grün ..." : "JETZT!") : "Punkte: " + score;
        g.centeredText(font, NAMES[game], width / 2, 10, 0xFFFFD23F);
        g.centeredText(font, line, width / 2, oy + (int) (40 * s), 0xFFFFFFFF);
        super.extractRenderState(g);
        GameArenaMod.ArenaScreen.skin(g, font, main);
        GameArenaMod.ArenaScreen.skin(g, font, exit);
    }

    static int color(int i) { return new int[]{0xFF35E0FF, 0xFF3DDC84, 0xFFFFD23F, 0xFFFF7847, 0xFFFF4FA3}[i % 5]; }

    static void rect(GuiGraphicsExtractor g, int ox, int oy, float s, float x, float y, float w, float h, int c) {
        g.fill(ox + (int) (x * s), oy + (int) (y * s), ox + (int) ((x + w) * s), oy + (int) ((y + h) * s), c);
    }
}
