package de.gamearena;

import com.google.gson.*;
import com.mojang.blaze3d.platform.InputConstants;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.util.stream.Stream;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class GameArenaMod implements ClientModInitializer {
    static final HttpClient HTTP = HttpClient.newHttpClient();
    static final Path CONFIG = FabricLoader.getInstance().getConfigDir().resolve("gamearena.txt");
    static String server = "http://localhost:3000", joinCode = "", code, token, message = "";
    static int seat, session;
    static JsonObject view;
    static Stream<String> events;

    @Override
    public void onInitializeClient() {
        try { server = Files.readString(CONFIG).trim(); } catch (Exception ignored) {}
        KeyMapping key = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.gamearena.open", InputConstants.KEY_J, KeyMapping.Category.MISC));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (key.consumeClick()) mc.gui.setScreen(new ArenaScreen());
        });
    }

    static void refresh() {
        if (Minecraft.getInstance().gui.screen() instanceof ArenaScreen s) s.redraw();
    }

    static void fail(String text) { message = text; refresh(); }

    static void leave() {
        session++;
        if (events != null) events.close();
        events = null; view = null; code = null; token = null; message = "";
    }

    static void post(String path, JsonObject body, java.util.function.Consumer<JsonObject> done) {
        Minecraft mc = Minecraft.getInstance();
        int current = session;
        try {
            var request = HttpRequest.newBuilder(URI.create(server + "/api/" + path))
                .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
            HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((res, error) -> mc.execute(() -> {
                if (current != session) return;
                try {
                    JsonObject json = JsonParser.parseString(res.body()).getAsJsonObject();
                    if (json.has("error")) fail(json.get("error").getAsString());
                    else done.accept(json);
                } catch (Exception e) { fail("Server nicht erreichbar."); }
            }));
        } catch (Exception e) { fail("Ungültige Server-Adresse."); }
    }

    static void enter(JsonObject json) {
        code = json.get("code").getAsString();
        token = json.get("token").getAsString();
        seat = json.get("seat").getAsInt();
        message = "Verbinde ...";
        refresh();
        Minecraft mc = Minecraft.getInstance();
        int current = session;
        var request = HttpRequest.newBuilder(URI.create(server + "/api/events?code=" + code + "&token=" + token)).build();
        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofLines()).thenAccept(res -> {
            Stream<String> lines = res.body();
            mc.execute(() -> { if (current == session) events = lines; else lines.close(); });
            lines.filter(l -> l.startsWith("data: ")).forEach(l -> mc.execute(() -> {
                if (current != session) return;
                JsonObject next = JsonParser.parseString(l.substring(6)).getAsJsonObject();
                if (next.has("state")) { view = next; message = ""; refresh(); }
                else { leave(); fail("Der Raum wurde geschlossen."); }
            }));
        }).exceptionally(e -> null);
    }

    static JsonObject auth() {
        JsonObject o = new JsonObject();
        o.addProperty("code", code);
        o.addProperty("token", token);
        return o;
    }

    static JsonArray games;
    static boolean bot = true;
    static int level = 2, page, selected = -1;

    static class ArenaScreen extends Screen {
        static final String[] LEVELS = {"Anfänger", "Leicht", "Mittel", "Schwer", "Experte"};
        ArenaScreen() { super(Component.literal("GameArena")); }
        void redraw() { rebuildWidgets(); }
        @Override public boolean isPauseScreen() { return false; }

        record Tile(Button b, String piece, int v, boolean hint, boolean marked, boolean last, boolean dark) {}
        final java.util.List<Tile> tiles = new java.util.ArrayList<>();
        final java.util.List<Button> skins = new java.util.ArrayList<>();
        final java.util.Map<Button, JsonObject> thumbs = new java.util.HashMap<>();
        long changed = System.currentTimeMillis();

        @Override public void extractRenderState(GuiGraphicsExtractor g) {
            g.fillGradient(0, 0, width, height, 0xFF1B1040, 0xFF6B2D7A);
            for (int i = 0; i < 40; i++) {
                int sx = i * 97 % Math.max(1, width), sy = (int) ((i * 53 + System.currentTimeMillis() / (30 + i % 5 * 12)) % Math.max(1, height));
                g.fill(sx, sy, sx + 2, sy + 2, 0x66FFFFFF);
            }
            g.fill(0, 0, width, 21, 0xAA000000);
            g.fill(0, 21, width, 23, 0xFFFF4FA3);
            super.extractRenderState(g);
            for (Button b : skins) skin(g, font, b);
            thumbs.forEach((b, game) -> thumb(g, b, game));
            float pop = Math.min(1f, (System.currentTimeMillis() - changed) / 250f);
            for (Tile t : tiles) {
                int x = t.b.getX(), y = t.b.getY(), n = t.b.getWidth();
                g.fill(x, y, x + n, y + n, t.marked ? 0xFFFFD23F : t.b.isHovered() ? 0xFF7E6BD0 : t.dark ? 0xFF33276B : 0xFF45368A);
                int cx = x + n / 2, cy = y + n / 2, r = (int) (n * 0.38f * (t.last ? 0.4f + 0.6f * pop : 1));
                if (t.v == 0) { if (t.hint) disc(g, cx, cy, Math.max(2, n / 8), 0xFF7CFFB2); continue; }
                if (t.v == 7) { g.fill(x, y, x + n, y + n, 0x88000000); continue; }
                if (t.v > 10) g.centeredText(font, t.piece, cx, cy - 4, t.v < 20 ? 0xFFFFFFFF : 0xFF000000);
                else if (t.v == 5) g.fill(x + n / 3, y + 2, x + n * 2 / 3, y + n - 2, 0xFFD9A066);
                else {
                    int c = t.v == 6 ? 0xFFFF3B30 : t.v == 1 || t.v == 3 ? 0xFFFF4FA3 : 0xFF35E0FF;
                    disc(g, cx + 1, cy + 2, r, 0x66000000);
                    disc(g, cx, cy, r, c);
                    disc(g, cx - r / 3, cy - r / 3, r / 4, 0x88FFFFFF);
                    if (t.v == 3 || t.v == 4) disc(g, cx, cy, r / 2, 0xFFFFD23F);
                }
            }
        }

        static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int c) {
            g.fill(x + 3, y, x + w - 3, y + h, c);
            g.fill(x + 1, y + 1, x + 3, y + h - 1, c);
            g.fill(x + w - 3, y + 1, x + w - 1, y + h - 1, c);
            g.fill(x, y + 3, x + 1, y + h - 3, c);
            g.fill(x + w - 1, y + 3, x + w, y + h - 3, c);
        }

        static void skin(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, Button b) {
            int x = b.getX(), y = b.getY(), w = b.getWidth(), h = b.getHeight();
            int[] colors = {0xFFE83E8C, 0xFF1C9FD6, 0xFF7B4DFF, 0xFF18A66A, 0xFFE8712D, 0xFFC0399F};
            int c = colors[Math.floorMod(b.getMessage().getString().hashCode(), colors.length)];
            boolean hover = b.isHovered() || b.isFocused();
            g.fill(x, y, x + w, y + h, 0xFF241450);
            round(g, x + 1, y + 3, w - 1, h - 3, 0x88000000);
            if (hover) { y -= 2; round(g, x - 1, y - 1, w + 2, h + 1, 0xFFFFFFFF); }
            round(g, x, y, w, h - 1, c);
            g.fill(x + 3, y + 1, x + w - 3, y + h / 2 - 1, hover ? 0x55FFFFFF : 0x30FFFFFF);
            boolean card = h >= 30;
            if (card) {
                disc(g, x + 14, y + h / 2, 9, 0x55000000);
                disc(g, x + 14, y + h / 2 - 1, 5, 0xFFFFD23F);
            }
            g.centeredText(font, b.getMessage(), x + w / 2 + (card && w > 130 ? 16 : card ? 11 : 0), y + (h - 9) / 2, 0xFFFFFFFF);
        }

        static void thumb(GuiGraphicsExtractor g, Button b, JsonObject game) {
            if (!game.has("b")) return;
            JsonArray cells = game.getAsJsonArray("b");
            int cols = game.get("w").getAsInt(), rows = game.get("h").getAsInt();
            int s = 32 / Math.max(cols, rows);
            int x = b.getX() + 3 + (32 - cols * s) / 2;
            int y = b.getY() + (b.getHeight() - rows * s) / 2 - (b.isHovered() || b.isFocused() ? 2 : 0);
            g.fill(x - 1, y - 1, x + cols * s + 1, y + rows * s + 1, 0xFF120B2E);
            for (int i = 0; i < cells.size(); i++) {
                int cx = x + i % cols * s, cy = y + i / cols * s, v = cells.get(i).getAsInt();
                g.fill(cx, cy, cx + s, cy + s, (i % cols + i / cols) % 2 == 1 ? 0xFF33276B : 0xFF45368A);
                if (v == 0 || v == 7) continue;
                if (v == 5) g.fill(cx + s / 4, cy, cx + s - s / 4, cy + s - 1, 0xFFD9A066);
                else disc(g, cx + s / 2, cy + s / 2, Math.max(1, (s - 1) / 2),
                    v > 20 ? 0xFF000000 : v > 10 ? 0xFFFFFFFF : v == 6 ? 0xFFFF3B30 : v == 1 || v == 3 ? 0xFFFF4FA3 : 0xFF35E0FF);
            }
        }

        static void disc(GuiGraphicsExtractor g, int cx, int cy, int r, int color) {
            for (int dy = -r; dy <= r; dy++) {
                int w = (int) Math.sqrt(r * r - dy * dy);
                g.fill(cx - w, cy + dy, cx + w + 1, cy + dy + 1, color);
            }
        }

        Button button(Component text, int x, int y, int w, int h, Runnable action) {
            Button made = addRenderableWidget(Button.builder(text, b -> action.run()).bounds(x, y, w, h).build());
            skins.add(made);
            return made;
        }
        Component text(String s, ChatFormatting color) { return Component.literal(s).withStyle(color); }
        void label(String s, int y, ChatFormatting color) {
            int w = font.width(s);
            addRenderableWidget(new StringWidget(width / 2 - w / 2, y, w, 10, text(s, color), font));
        }
        EditBox box(String value, int x, int y, int w, java.util.function.Consumer<String> change) {
            EditBox b = new EditBox(font, x, y, w, 18, Component.empty());
            b.setMaxLength(100);
            b.setValue(value);
            b.setResponder(change);
            return addRenderableWidget(b);
        }
        JsonObject player() {
            JsonObject o = new JsonObject();
            o.addProperty("name", minecraft.getUser().getName());
            try { Files.writeString(CONFIG, server); } catch (Exception ignored) {}
            return o;
        }
        void load() {
            message = "Lade Spiele ...";
            HTTP.sendAsync(HttpRequest.newBuilder(URI.create(server + "/api/games")).build(), HttpResponse.BodyHandlers.ofString())
                .whenComplete((res, e) -> minecraft.execute(() -> {
                    try { games = JsonParser.parseString(res.body()).getAsJsonArray(); message = ""; }
                    catch (Exception x) { message = "Server nicht erreichbar."; }
                    refresh();
                }));
        }

        @Override protected void init() {
            tiles.clear();
            skins.clear();
            thumbs.clear();
            label("★ GameArena ★", 8, ChatFormatting.GOLD);
            if (token != null && view != null) board();
            else if (token != null) {
                label(message, 40, ChatFormatting.WHITE);
                button(Component.literal("Abbrechen"), width / 2 - 60, 70, 120, 20, () -> { leave(); redraw(); });
            } else menu();
        }

        void menu() {
            int x = width / 2 - 160;
            button(text(bot ? "Gegen Bot" : "Mit Freund", ChatFormatting.AQUA), x, 24, 156, 20, () -> { bot = !bot; redraw(); });
            button(text("Bot: " + LEVELS[level], ChatFormatting.YELLOW), x + 164, 24, 156, 20, () -> { level = (level + 1) % 5; redraw(); });
            int across = Math.max(2, Math.min(5, (width - 20) / 156)), down = Math.max(1, (height - 172) / 42), per = across * down;
            int pages = games == null ? 1 : Math.max(1, (games.size() + per - 1) / per);
            page %= pages;
            int left = width / 2 - across * 78;
            for (int i = 0; games != null && i < per && page * per + i < games.size(); i++) {
                JsonObject game = games.get(page * per + i).getAsJsonObject();
                Button card = button(Component.literal(game.get("name").getAsString()), left + i % across * 156, 72 + i / across * 42, 150, 38, () -> {
                    JsonObject o = player();
                    o.add("game", game.get("id"));
                    if (bot) o.addProperty("bot", level);
                    selected = -1;
                    post("create", o, GameArenaMod::enter);
                });
                thumbs.put(card, game);
            }
            for (int i = 0; i < 4; i++) {
                int id = i;
                button(text(Arcade.NAMES[i], ChatFormatting.LIGHT_PURPLE), x + i * 81, 46, 78, 20, () -> minecraft.gui.setScreen(new Arcade(id, this)));
            }
            int low = height - 98;
            button(Component.literal("★ Neue Spiele"), x + 182, low, 138, 20, () -> minecraft.gui.setScreen(new More(-1, this)));
            button(Component.literal("<"), x, low, 30, 20, () -> { page = (page + pages - 1) % pages; redraw(); });
            button(Component.literal(games == null ? "Spiele laden" : "Seite " + (page + 1) + "/" + pages), x + 34, low, 110, 20, this::load);
            button(Component.literal(">"), x + 148, low, 30, 20, () -> { page = (page + 1) % pages; redraw(); });
            box(joinCode, x, height - 72, 100, v -> joinCode = v.trim());
            button(text("Code beitreten", ChatFormatting.GREEN), x + 104, height - 73, 110, 20, () -> {
                JsonObject o = player();
                o.addProperty("code", joinCode);
                post("join", o, GameArenaMod::enter);
            });
            box(server, x, height - 48, 320, v -> server = v.trim().replaceAll("/+$", ""));
            label(message, height - 22, ChatFormatting.RED);
            if (games == null && message.isEmpty()) load();
        }

        void board() {
            JsonObject state = view.getAsJsonObject("state");
            JsonArray cells = state.getAsJsonArray("b"), names = view.getAsJsonArray("names"),
                sym = view.getAsJsonArray("sym"), legal = view.getAsJsonArray("moves");
            boolean over = !state.get("r").isJsonNull(), mine = names.size() > 1 && !over && state.get("p").getAsInt() == seat;
            String status = view.get("title").getAsString() + ": ";
            if (names.size() < 2) status += "Raumcode " + code;
            else if (!over) status += mine ? "Du bist am Zug" : "Gegner ist am Zug";
            else status += state.get("r").getAsInt() == 0 ? "Unentschieden!" : state.get("r").getAsInt() == seat ? "Du gewinnst!" : "Verloren!";
            label(message.isEmpty() ? status : message, 24, ChatFormatting.WHITE);
            int cols = view.get("w").getAsInt(), rows = view.get("h").getAsInt();
            int size = Math.max(10, Math.min((height - 70) / rows, (width - 16) / cols));
            changed = System.currentTimeMillis();
            for (int i = 0; i < cells.size(); i++) {
                int v = cells.get(i).getAsInt(), index = i, direct = -1;
                boolean hint = false;
                for (JsonElement e : legal) {
                    int m = e.getAsInt(), from = m / 1000 - 1;
                    if (m < 1000 ? m == i : from == selected && m % 1000 == i) direct = m;
                    if (m >= 1000 && from == i) hint = true;
                }
                int move = direct;
                boolean movable = hint;
                Button cell = button(Component.empty(), width / 2 - cols * size / 2 + i % cols * size, 38 + i / cols * size, size, size, () -> {
                    if (!mine) return;
                    if (move >= 0) {
                        selected = -1;
                        JsonObject o = auth();
                        o.addProperty("move", move);
                        post("move", o, j -> {});
                    } else { selected = movable ? index : -1; redraw(); }
                });
                tiles.add(new Tile(cell, sym.get(v).isJsonNull() ? "" : sym.get(v).getAsString(), v, mine && direct >= 0 && v == 0, i == selected, i == state.get("last").getAsInt(), (i % cols + i / cols) % 2 == 1));
            }
            int y = height - 26, x = width / 2 - 155;
            if (names.size() < 2) button(Component.literal("Code in den Chat"), x, y, 150, 20, () -> {
                if (minecraft.player != null) minecraft.player.connection.sendChat("GameArena: Taste J, Raumcode " + code);
            });
            if (over) button(text("Revanche", ChatFormatting.GREEN), x, y, 150, 20, () -> post("rematch", auth(), j -> {}));
            button(Component.literal("Zum Menü"), x + 160, y, 150, 20, () -> { leave(); selected = -1; redraw(); });
        }
    }
}
