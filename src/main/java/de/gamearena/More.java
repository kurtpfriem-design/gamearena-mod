package de.gamearena;

import java.util.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

class More extends Screen {
    static final String[] NAMES = {"Kartenchaos", "Doppelt gesehen", "Memory", "Himmelshüpfer", "Straßenlauf", "Farbtor", "Flottenduell"};
    static final String[] SYM = {"★", "♥", "♦", "♣", "♠", "☀", "☂", "☃", "✿", "♪", "⚑", "⚓", "☕", "✂", "⚡", "☾"};
    static final int[] COLORS = {0xFFE5484D, 0xFF2F81F7, 0xFF2DA44E, 0xFFD4A017, 0xFF8B5CF6};
    record Deco(Button b, int color, String text) {}

    final int game;
    final Screen back;
    final Random random = new Random();
    final List<Deco> decos = new ArrayList<>();
    final List<Integer> mine = new ArrayList<>(), bot = new ArrayList<>(), open = new ArrayList<>(), one = new ArrayList<>(), two = new ArrayList<>();
    final List<float[]> platforms = new ArrayList<>();
    int[] pairs = new int[16];
    final int[] foe = new int[64], own = new int[64];
    boolean[] found = new boolean[16];
    int top, score, px = 4, row, dir, ball, gate;
    float x = 100, y = 150, vy, fall;
    boolean over;
    long start = System.currentTimeMillis(), last = start;
    String info = "";
    Button left, right;

    More(int game, Screen back) {
        super(Component.literal("Mehr Spiele"));
        this.game = game;
        this.back = back;
        reset();
    }

    void reset() {
        over = false; score = 0; info = ""; px = 4; row = 0; dir = 0; x = 100; y = 150; vy = -190; fall = 0;
        start = last = System.currentTimeMillis();
        mine.clear(); bot.clear(); open.clear(); platforms.clear();
        for (int i = 0; i < 6; i++) { mine.add(card()); bot.add(card()); }
        top = random.nextInt(4) * 12 + random.nextInt(10);
        List<Integer> deck = new ArrayList<>();
        for (int i = 0; i < 16; i++) deck.add(i / 2);
        Collections.shuffle(deck);
        for (int i = 0; i < 16; i++) { pairs[i] = deck.get(i); found[i] = false; }
        for (int i = 0; i < 8; i++) platforms.add(new float[]{i == 0 ? 80 : random.nextInt(160), 185 - i * 28});
        fleet(foe);
        fleet(own);
        deal();
        ball = random.nextInt(3); gate = random.nextInt(3);
    }

    void fleet(int[] sea) {
        Arrays.fill(sea, 0);
        for (int len : new int[]{4, 3, 3, 2, 2}) {
            boolean placed = false;
            while (!placed) {
                int step = random.nextBoolean() ? 1 : 8;
                int a = random.nextInt(step == 1 ? 9 - len : 8), b = random.nextInt(step == 8 ? 9 - len : 8);
                int from = b * 8 + a;
                placed = true;
                for (int i = 0; i < len; i++) if (sea[from + i * step] != 0) placed = false;
                if (placed) for (int i = 0; i < len; i++) sea[from + i * step] = 1;
            }
        }
    }

    boolean sunk(int[] sea) { for (int v : sea) if (v == 1) return false; return true; }

    void shoot(int i) {
        if (over || foe[i] > 1) return;
        foe[i] += 2;
        score++;
        if (sunk(foe)) { over = true; info = "Du gewinnst!"; }
        else {
            List<Integer> free = new ArrayList<>(), near = new ArrayList<>();
            for (int j = 0; j < 64; j++) {
                if (own[j] > 1) continue;
                free.add(j);
                if (j >= 8 && own[j - 8] == 3 || j < 56 && own[j + 8] == 3 || j % 8 > 0 && own[j - 1] == 3 || j % 8 < 7 && own[j + 1] == 3) near.add(j);
            }
            List<Integer> pick = near.isEmpty() ? free : near;
            own[pick.get(random.nextInt(pick.size()))] += 2;
            if (sunk(own)) { over = true; info = "Der Bot gewinnt!"; }
        }
        rebuildWidgets();
    }

    int card() { return random.nextInt(4) * 12 + random.nextInt(12); }

    void deal() {
        List<Integer> s = new ArrayList<>();
        for (int i = 0; i < SYM.length; i++) s.add(i);
        Collections.shuffle(s);
        one.clear(); two.clear();
        one.addAll(s.subList(0, 6));
        two.add(s.get(0));
        two.addAll(s.subList(6, 11));
        Collections.shuffle(one); Collections.shuffle(two);
    }

    @Override public boolean isPauseScreen() { return false; }

    Button add(String text, int color, int bx, int by, int w, int h, Runnable action) {
        Button b = addRenderableWidget(Button.builder(Component.literal(text), q -> action.run()).bounds(bx, by, w, h).build());
        decos.add(new Deco(b, color, text));
        return b;
    }

    @Override protected void init() {
        decos.clear();
        int mid = width / 2;
        add("Zurück", COLORS[4], mid + 70, height - 26, 80, 20, () -> minecraft.gui.setScreen(game < 0 ? back : new More(-1, back)));
        if (game < 0) {
            for (int i = 0; i < NAMES.length; i++) {
                int id = i;
                add(NAMES[i], COLORS[i % 5], mid - 155 + i % 2 * 160, 40 + i / 2 * 40, 150, 34, () -> minecraft.gui.setScreen(new More(id, back)));
            }
            return;
        }
        add("Neu starten", COLORS[2], mid - 150, height - 26, 100, 20, () -> { reset(); rebuildWidgets(); });
        if (game == 6) {
            int c = Math.max(8, Math.min(18, Math.min((width - 30) / 16, (height - 70) / 8)));
            for (int i = 0; i < 64; i++) {
                int index = i;
                add(foe[i] == 3 ? "X" : foe[i] == 2 ? "·" : "", foe[i] == 3 ? COLORS[0] : COLORS[1], mid - 8 * c - 6 + i % 8 * c, 34 + i / 8 * c, c - 1, c - 1, () -> shoot(index));
                add(own[i] == 3 ? "X" : own[i] == 2 ? "·" : "", own[i] == 3 ? COLORS[0] : own[i] == 1 ? 0xFF777788 : 0xFF23466E, mid + 6 + i % 8 * c, 34 + i / 8 * c, c - 1, c - 1, () -> {});
            }
        } else if (game == 0) {
            int w = Math.min(46, (width - 16) / Math.max(1, mine.size()));
            for (int i = 0; i < mine.size(); i++) {
                int c = mine.get(i), index = i;
                add(face(c), COLORS[c / 12], mid - mine.size() * w / 2 + i * w, height - 90, w - 2, 52, () -> play(index));
            }
            add("Ziehen", COLORS[4], mid - 40, height - 26, 90, 20, () -> { if (!over) { mine.add(card()); botTurn(); rebuildWidgets(); } });
        } else if (game == 1) {
            for (int i = 0; i < 6; i++) {
                symbol(one.get(i), mid - 126 + i * 42, 56);
                symbol(two.get(i), mid - 126 + i * 42, 118);
            }
        } else if (game == 2) {
            int s = Math.min(48, (height - 70) / 4);
            for (int i = 0; i < 16; i++) {
                int index = i;
                boolean shown = found[i] || open.contains(i);
                add(shown ? SYM[pairs[i]] : "?", shown ? COLORS[pairs[i] % 5] : 0xFF3A2A78, mid - 2 * s + i % 4 * s, 34 + i / 4 * s, s - 3, s - 3, () -> flip(index));
            }
        } else if (game == 3) {
            left = add("◀", COLORS[1], mid - 40, height - 26, 40, 20, () -> dir = -1);
            right = add("▶", COLORS[1], mid + 8, height - 26, 40, 20, () -> dir = 1);
        } else if (game == 4) {
            add("◀", COLORS[1], mid - 45, height - 26, 34, 20, () -> px = Math.max(0, px - 1));
            add("▲", COLORS[2], mid - 8, height - 26, 34, 20, () -> { if (!over) { row++; score = row; } });
            add("▶", COLORS[1], mid + 29, height - 26, 34, 20, () -> px = Math.min(8, px + 1));
        } else add("Farbe!", COLORS[3], mid - 40, height - 26, 90, 20, () -> ball = (ball + 1) % 3);
    }

    String face(int c) { int v = c % 12; return v == 10 ? "+2" : v == 11 ? "Stopp" : "" + v; }

    void symbol(int s, int bx, int by) {
        add(SYM[s], COLORS[s % 5], bx, by, 38, 38, () -> {
            if (over) return;
            if (one.contains(s) && two.contains(s)) { score++; deal(); } else score = Math.max(0, score - 1);
            rebuildWidgets();
        });
    }

    void play(int i) {
        int c = mine.get(i);
        if (over || c / 12 != top / 12 && c % 12 != top % 12) return;
        mine.remove(i);
        top = c;
        if (mine.isEmpty()) { over = true; info = "Du gewinnst!"; }
        else if (c % 12 == 10) { bot.add(card()); bot.add(card()); }
        else if (c % 12 != 11) botTurn();
        rebuildWidgets();
    }

    void botTurn() {
        for (int guard = 0; guard < 20; guard++) {
            int c = -1;
            for (int k : bot) if (k / 12 == top / 12 || k % 12 == top % 12) { c = k; break; }
            if (c < 0) { bot.add(card()); return; }
            bot.remove(Integer.valueOf(c));
            top = c;
            if (bot.isEmpty()) { over = true; info = "Der Bot gewinnt!"; return; }
            if (c % 12 == 10) { mine.add(card()); mine.add(card()); }
            else if (c % 12 != 11) return;
        }
    }

    void flip(int i) {
        if (open.size() == 2) open.clear();
        if (found[i] || open.contains(i)) return;
        open.add(i);
        if (open.size() == 2) {
            score++;
            if (pairs[open.get(0)] == pairs[open.get(1)]) { found[open.get(0)] = true; found[open.get(1)] = true; }
        }
        rebuildWidgets();
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        long now = System.currentTimeMillis();
        float dt = Math.min(0.05f, (now - last) / 1000f);
        last = now;
        g.fillGradient(0, 0, width, height, 0xFF1B1040, 0xFF6B2D7A);
        int mid = width / 2;
        float s = Math.min(width - 20, height - 66) / 200f;
        int ox = (int) (mid - 100 * s), oy = 30;
        String line = info;
        if (game == 0) {
            g.fill(mid - 24, 44, mid + 24, 110, 0xFFFFFFFF);
            g.fill(mid - 21, 47, mid + 21, 107, COLORS[top / 12]);
            g.centeredText(font, face(top), mid, 73, 0xFFFFFFFF);
            if (!over) line = "Bot hat " + bot.size() + " Karten. Lege gleiche Farbe oder Zahl.";
        } else if (game == 1) {
            int rest = 60 - (int) ((now - start) / 1000);
            if (rest <= 0) over = true;
            line = over ? "Zeit um! Punkte: " + score : "Finde das doppelte Zeichen. Zeit: " + rest + "  Punkte: " + score;
        } else if (game == 2) {
            boolean done = true;
            for (boolean f : found) done &= f;
            line = (done ? "Geschafft! " : "") + "Versuche: " + score;
        } else if (game == 6) {
            if (!over) line = "Links schießen, rechts deine Flotte";
        } else if (game >= 3) {
            Arcade.rect(g, ox, oy, s, 0, 0, 200, 200, 0xFF120B2E);
            if (game == 3) {
                if (!over) {
                    int d = left != null && left.isHovered() ? -1 : right != null && right.isHovered() ? 1 : dir;
                    x = (x + d * 100 * dt + 200) % 200;
                    vy += 320 * dt; y += vy * dt;
                    for (float[] p : platforms) if (vy > 0 && x + 10 > p[0] && x < p[0] + 40 && y + 10 >= p[1] && y + 10 <= p[1] + 9) vy = -190;
                    if (y < 90) {
                        float up = 90 - y; y = 90; score += (int) up;
                        for (float[] p : platforms) { p[1] += up; if (p[1] > 200) { p[1] -= 224; p[0] = random.nextInt(160); } }
                    }
                    if (y > 200) over = true;
                }
                for (float[] p : platforms) if (p[1] >= 0 && p[1] < 195) Arcade.rect(g, ox, oy, s, p[0], p[1], 40, 5, 0xFF3DDC84);
                if (y >= 0 && y < 190) Arcade.rect(g, ox, oy, s, x, y, 10, 10, 0xFFFFD23F);
            } else if (game == 4) {
                for (int i = -1; i < 8; i++) {
                    int lane = row + i;
                    float ly = 160 - i * 22;
                    boolean road = lane > 0 && lane % 3 != 0;
                    Arcade.rect(g, ox, oy, s, 0, ly, 200, 20, road ? 0xFF33333F : 0xFF2E7D4F);
                    if (!road) continue;
                    for (int c = 0; c < 2; c++) {
                        float t = (now - start) / 1000f * (30 + lane * 13 % 40) + lane * 71 + c * 110;
                        float cx = lane % 2 == 0 ? t % 220 - 24 : 196 - t % 220;
                        float from = Math.max(0, cx), to = Math.min(200, cx + 28);
                        if (to > from) Arcade.rect(g, ox, oy, s, from, ly + 3, to - from, 14, COLORS[lane % 5]);
                        if (i == 0 && cx < px * 22 + 16 && cx + 28 > px * 22 + 4) over = true;
                    }
                }
                Arcade.rect(g, ox, oy, s, px * 22 + 4, 164, 12, 12, 0xFFFFD23F);
            } else {
                if (!over) {
                    fall += (55 + score * 5) * dt;
                    if (fall >= 150) {
                        if (ball == gate) { score++; fall = 0; gate = random.nextInt(3); } else over = true;
                    }
                }
                Arcade.rect(g, ox, oy, s, 20, 170, 160, 14, COLORS[gate]);
                Arcade.rect(g, ox, oy, s, 92, 10 + fall, 16, 16, COLORS[ball]);
            }
            line = (over ? "Vorbei! " : "") + "Punkte: " + score;
        }
        super.extractRenderState(g);
        for (Deco d : decos) {
            int bx = d.b.getX(), by = d.b.getY(), w = d.b.getWidth(), h = d.b.getHeight();
            if (d.b.isHovered()) g.fill(bx - 1, by - 1, bx + w + 1, by + h + 1, 0xFFFFFFFF);
            g.fill(bx, by, bx + w, by + h, d.color);
            g.fill(bx + 2, by + 1, bx + w - 2, by + h / 2, 0x30FFFFFF);
            g.centeredText(font, d.text, bx + w / 2, by + (h - 8) / 2, 0xFFFFFFFF);
        }
        g.centeredText(font, game < 0 ? "Neue Spiele" : NAMES[game], mid, 8, 0xFFFFD23F);
        g.centeredText(font, line, mid, 20, 0xFFFFFFFF);
    }
}
