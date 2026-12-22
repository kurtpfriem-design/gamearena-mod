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

    static class ArenaScreen extends Screen {
        ArenaScreen() { super(Component.literal("GameArena")); }

        void redraw() { rebuildWidgets(); }

        @Override
        public boolean isPauseScreen() { return false; }

        void button(Component text, int x, int y, int w, int h, Runnable action) {
            addRenderableWidget(Button.builder(text, b -> action.run()).bounds(x, y, w, h).build());
        }

        void label(String text, int y) {
            addRenderableWidget(new StringWidget(width / 2 - 150, y, 300, 12, Component.literal(text), font));
        }

        EditBox box(String value, int y, java.util.function.Consumer<String> change) {
            EditBox b = new EditBox(font, width / 2 - 100, y, 200, 18, Component.empty());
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

        @Override
        protected void init() {
            label("GameArena", 6);
            if (token == null) menu();
            else if (view == null) {
                label(message, 40);
                button(Component.literal("Abbrechen"), width / 2 - 60, 70, 120, 20, () -> { leave(); redraw(); });
            } else board();
        }

        void menu() {
            label("Server-Adresse", 24);
            box(server, 36, v -> server = v.trim().replaceAll("/+$", ""));
            String[][] games = {{"ttt", "Tic Tac Toe"}, {"vier", "Vier gewinnt"}, {"reversi", "Reversi"}};
            for (int i = 0; i < games.length; i++) {
                String id = games[i][0];
                button(Component.literal(games[i][1] + ": Raum öffnen"), width / 2 - 100, 60 + i * 22, 200, 20, () -> {
                    JsonObject o = player();
                    o.addProperty("game", id);
                    post("create", o, GameArenaMod::enter);
                });
            }
            label("Raumcode von einem Freund", 130);
            box(joinCode, 142, v -> joinCode = v.trim());
            button(Component.literal("Beitreten"), width / 2 - 60, 164, 120, 20, () -> {
                JsonObject o = player();
                o.addProperty("code", joinCode);
                post("join", o, GameArenaMod::enter);
            });
            label(message, 190);
        }

        void board() {
            String game = view.get("game").getAsString();
            JsonObject state = view.getAsJsonObject("state");
            JsonArray cells = state.getAsJsonArray("b"), names = view.getAsJsonArray("names");
            boolean over = !state.get("r").isJsonNull(), waiting = names.size() < 2;
            int turn = state.get("p").getAsInt();
            String status;
            if (waiting) status = "Warte auf Gegner. Raumcode: " + code;
            else if (!over) status = turn == seat ? "Du bist am Zug" : names.get(turn - 1).getAsString() + " ist am Zug";
            else {
                int winner = state.get("r").getAsInt();
                status = winner == 0 ? "Unentschieden!" : names.get(winner - 1).getAsString() + " gewinnt!";
            }
            label(message.isEmpty() ? status : message, 20);
            int cols = game.equals("ttt") ? 3 : game.equals("vier") ? 7 : 8;
            int rows = cells.size() / cols;
            int size = Math.max(12, Math.min(24, (height - 84) / rows));
            for (int i = 0; i < cells.size(); i++) {
                int v = cells.get(i).getAsInt(), index = i;
                Component text = Component.literal("");
                if (v != 0 && game.equals("ttt")) text = Component.literal(v == 1 ? "X" : "O");
                if (v != 0 && game.equals("vier")) text = Component.literal("●").withStyle(v == 1 ? ChatFormatting.RED : ChatFormatting.YELLOW);
                if (v != 0 && game.equals("reversi")) text = Component.literal(v == 1 ? "○" : "●");
                button(text, width / 2 - cols * size / 2 + (i % cols) * size, 36 + (i / cols) * size, size, size, () -> {
                    if (waiting || over || turn != seat) return;
                    int move = index;
                    if (game.equals("vier")) {
                        move = -1;
                        for (int r = 5; r >= 0 && move < 0; r--)
                            if (cells.get(r * 7 + index % 7).getAsInt() == 0) move = r * 7 + index % 7;
                    }
                    JsonObject o = auth();
                    o.addProperty("move", move);
                    post("move", o, j -> {});
                });
            }
            int y = height - 26, x = width / 2 - 155;
            if (waiting) button(Component.literal("Code in den Chat"), x, y, 150, 20, () -> {
                if (minecraft.player != null)
                    minecraft.player.connection.sendChat("Spiel mit mir in GameArena! Taste J, Raumcode " + code);
            });
            if (over) button(Component.literal("Revanche"), x, y, 150, 20, () -> post("rematch", auth(), j -> {}));
            button(Component.literal("Raum verlassen"), x + 160, y, 150, 20, () -> { leave(); redraw(); });
        }
    }
}
