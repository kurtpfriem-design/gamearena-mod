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

        @Override public void extractRenderState(GuiGraphicsExtractor g) {
            int x = width / 2 - 166;
            g.fill(x - 2, 2, x + 334, height - 2, 0xFFFF4FA3);
            g.fill(x, 4, x + 332, height - 4, 0xF0171233);
            g.fill(x, 4, x + 332, 20, 0xFF3A2A78);
            super.extractRenderState(g);
        }

        Button button(Component text, int x, int y, int w, int h, Runnable action) {
            return addRenderableWidget(Button.builder(text, b -> action.run()).bounds(x, y, w, h).build());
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
            int pages = games == null ? 1 : (games.size() + 11) / 12;
            for (int i = 0; games != null && i < 12 && page * 12 + i < games.size(); i++) {
                JsonObject game = games.get(page * 12 + i).getAsJsonObject();
                button(Component.literal(game.get("name").getAsString()), x + i % 3 * 108, 48 + i / 3 * 21, 104, 20, () -> {
                    JsonObject o = player();
                    o.add("game", game.get("id"));
                    if (bot) o.addProperty("bot", level);
                    selected = -1;
                    post("create", o, GameArenaMod::enter);
                });
            }
            button(Component.literal("<"), x, 134, 30, 20, () -> { page = (page + pages - 1) % pages; redraw(); });
            button(Component.literal(games == null ? "Spiele laden" : "Seite " + (page + 1) + "/" + pages), x + 34, 134, 110, 20, this::load);
            button(Component.literal(">"), x + 148, 134, 30, 20, () -> { page = (page + 1) % pages; redraw(); });
            box(joinCode, x, 160, 100, v -> joinCode = v.trim());
            button(text("Code beitreten", ChatFormatting.GREEN), x + 104, 159, 110, 20, () -> {
                JsonObject o = player();
                o.addProperty("code", joinCode);
                post("join", o, GameArenaMod::enter);
            });
            box(server, x, 184, 320, v -> server = v.trim().replaceAll("/+$", ""));
            label(message, 206, ChatFormatting.RED);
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
            int size = Math.max(14, Math.min(24, (height - 66) / rows));
            for (int i = 0; i < cells.size(); i++) {
                int v = cells.get(i).getAsInt(), index = i, direct = -1;
                boolean hint = false;
                for (JsonElement e : legal) {
                    int m = e.getAsInt(), from = m / 1000 - 1;
                    if (m < 1000 ? m == i : from == selected && m % 1000 == i) direct = m;
                    if (m >= 1000 && from == i) hint = true;
                }
                ChatFormatting color = v == 1 || v == 3 ? ChatFormatting.RED : v == 2 || v == 4 ? ChatFormatting.AQUA : v == 6 ? ChatFormatting.DARK_RED : ChatFormatting.GOLD;
                Component t = v != 0 ? text(sym.get(v).getAsString(), color) : text(mine && direct >= 0 ? "·" : "", ChatFormatting.GREEN);
                if (i == selected) t = text("[" + sym.get(v).getAsString() + "]", ChatFormatting.GREEN);
                int move = direct;
                boolean movable = hint;
                button(t, width / 2 - cols * size / 2 + i % cols * size, 36 + i / cols * size, size, size, () -> {
                    if (!mine) return;
                    if (move >= 0) {
                        selected = -1;
                        JsonObject o = auth();
                        o.addProperty("move", move);
                        post("move", o, j -> {});
                    } else { selected = movable ? index : -1; redraw(); }
                });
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
