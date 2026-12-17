package dev.minechess.render;

import com.github.bhlangonijr.chesslib.Piece;
import dev.minechess.chess.ChessClock;
import dev.minechess.chess.ChessGame;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The board's user interface in the world: name plates, status, move list, buttons and the promotion choice. */
final class Hud {
    private static final class Plate {
        TextDisplay text;
        Interaction box;
        String shown = "";
    }

    private record Button(String id, String label, int background) {}

    private final RenderContext ctx;
    private final World world;
    private final BoardLayout layout;
    private final String gameId;
    private final double floorY;
    private final Map<String, Plate> plates = new LinkedHashMap<>();
    private final List<PieceInstance> picker = new ArrayList<>();
    private final List<Interaction> pickerBoxes = new ArrayList<>();
    private String pickerKey = "";
    private String buttonKey = "";
    private boolean built;

    Hud(RenderContext ctx, World world, BoardLayout layout, String gameId) {
        this.ctx = ctx;
        this.world = world;
        this.layout = layout;
        this.gameId = gameId;
        this.floorY = layout.y() + 1;
    }

    // ---- building blocks ----------------------------------------------------

    private Location at(double u, double v, double y) {
        return new Location(world, layout.worldX(u, v), floorY + y, layout.worldZ(u, v));
    }

    private Plate plate(String id, double u, double v, double y, float scale, int background) {
        Plate plate = new Plate();
        plate.text = world.spawn(at(u, v, y), TextDisplay.class, text -> {
            text.setPersistent(false);
            text.setBillboard(Display.Billboard.VERTICAL);
            text.setBrightness(new Display.Brightness(15, 15));
            text.setBackgroundColor(Color.fromARGB(background));
            text.setAlignment(TextDisplay.TextAlignment.CENTER);
            text.setSeeThrough(false);
            text.setShadowed(false);
            text.setLineWidth(400);
            text.setViewRange(1.5f);
            text.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                new Vector3f(scale, scale, scale), new Quaternionf()));
            text.text(Component.empty());
        });
        plates.put(id, plate);
        return plate;
    }

    private Interaction box(double u, double v, double y, float width, float height, String target) {
        return world.spawn(at(u, v, y), Interaction.class, box -> {
            box.setPersistent(false);
            box.setInteractionWidth(width);
            box.setInteractionHeight(height);
            box.getPersistentDataContainer().set(ctx.boardKey(), PersistentDataType.STRING, gameId);
            box.getPersistentDataContainer().set(ctx.targetKey(), PersistentDataType.STRING, target);
        });
    }

    private void set(String id, Component text, String key) {
        Plate plate = plates.get(id);
        if (plate == null || key.equals(plate.shown) && plate.text.isValid()) return;
        plate.shown = key;
        plate.text.text(text);
    }

    // ---- update -------------------------------------------------------------

    void update(ChessGame game, long whiteMillis, long blackMillis, long now) {
        if (!ctx.hud()) return;
        if (!built || !plates.get("white").text.isValid()) rebuild();
        set("white", namePlate(game, true, whiteMillis), namePlateKey(game, true, whiteMillis));
        set("black", namePlate(game, false, blackMillis), namePlateKey(game, false, blackMillis));
        Component status = status(game, now);
        set("status", status, status.toString());
        Component moves = moves(game);
        set("moves", moves, moves.toString());
        buttons(game, now);
        picker(game);
    }

    private void rebuild() {
        removePlates();
        plates.clear();
        built = true;
        buttonKey = "";
        plate("white", 4, -1.7, 1.15, 1.3f, 0x99000000);
        plate("black", 4, 9.7, 1.15, 1.3f, 0x99000000);
        plate("status", 10.7, 4, 4.6, 1.15f, 0xAA000000);
        plate("moves", 10.7, 4, 2.55, 1.0f, 0x88000000);
    }

    private String namePlateKey(ChessGame game, boolean white, long millis) {
        return game.status() + "|" + game.whiteToMove() + "|" + (white ? game.whiteName() : game.blackName())
            + "|" + (millis < 0 ? "" : ChessClock.format(millis)) + "|" + game.ply() + "|" + game.capturedByWhite().size()
            + "/" + game.capturedByBlack().size();
    }

    private Component namePlate(ChessGame game, boolean white, long millis) {
        boolean turn = game.status() == ChessGame.Status.ACTIVE && game.whiteToMove() == white;
        String name = white ? game.whiteName() : game.blackName();
        if (name.isEmpty()) name = "wartet auf Gegner …";
        Component text = Component.text((white ? "♔ " : "♚ ") + name, turn ? NamedTextColor.GOLD : NamedTextColor.WHITE);
        if (millis >= 0) {
            text = text.append(Component.newline())
                .append(Component.text(ChessClock.format(millis), turn ? NamedTextColor.YELLOW : NamedTextColor.GRAY));
        }
        List<String> captured = new ArrayList<>(white ? game.capturedByWhite() : game.capturedByBlack());
        if (!captured.isEmpty()) {
            captured.sort((a, b) -> Integer.compare(ChessGame.value(b), ChessGame.value(a)));
            StringBuilder glyphs = new StringBuilder();
            for (String type : captured) glyphs.append(glyph(type));
            int balance = white ? game.materialBalance() : -game.materialBalance();
            if (balance > 0) glyphs.append("  +").append(balance);
            text = text.append(Component.newline())
                .append(Component.text(glyphs.toString(), white ? NamedTextColor.GRAY : NamedTextColor.WHITE));
        }
        return text;
    }

    private static String glyph(String type) {
        return switch (type) {
            case "PAWN" -> "♟";
            case "KNIGHT" -> "♞";
            case "BISHOP" -> "♝";
            case "ROOK" -> "♜";
            case "QUEEN" -> "♛";
            default -> "?";
        };
    }

    private Component status(ChessGame game, long now) {
        Component head = Component.text("Schach · " + game.id(), NamedTextColor.GRAY);
        Component body;
        switch (game.status()) {
            case WAITING -> body = Component.text("Warte auf einen Gegner", NamedTextColor.YELLOW)
                .append(Component.newline()).append(Component.text("/chess join " + game.id(), NamedTextColor.GRAY));
            case FINISHED -> body = Component.text(game.resultText() == null ? "Partie beendet" : game.resultText(),
                NamedTextColor.GOLD);
            default -> {
                boolean white = game.whiteToMove();
                body = Component.text((white ? "Weiß" : "Schwarz") + " ist am Zug", NamedTextColor.WHITE);
                if (game.promotionPending()) {
                    body = body.append(Component.newline())
                        .append(Component.text("Wähle eine Figur!", NamedTextColor.AQUA));
                } else if (game.inCheck()) {
                    body = body.append(Component.newline()).append(Component.text("Schach!", NamedTextColor.RED));
                }
                if (game.drawOffer() != null) {
                    body = body.append(Component.newline())
                        .append(Component.text("Remis wurde angeboten", NamedTextColor.YELLOW));
                }
            }
        }
        return head.append(Component.newline()).append(body);
    }

    private Component moves(ChessGame game) {
        List<String> sans = game.sans();
        if (sans.isEmpty()) return Component.text("Noch keine Züge", NamedTextColor.GRAY);
        int pairs = (sans.size() + 1) / 2;
        int first = Math.max(0, pairs - 10);
        Component text = Component.empty();
        for (int pair = first; pair < pairs; pair++) {
            String white = sans.get(pair * 2);
            String black = pair * 2 + 1 < sans.size() ? sans.get(pair * 2 + 1) : "";
            boolean last = pair == pairs - 1;
            if (pair > first) text = text.append(Component.newline());
            text = text.append(Component.text((pair + 1) + ". " + white + (black.isEmpty() ? "" : "   " + black),
                last ? NamedTextColor.YELLOW : NamedTextColor.WHITE));
        }
        return text;
    }

    // ---- buttons ------------------------------------------------------------

    private void buttons(ChessGame game, long now) {
        List<Button> wanted = new ArrayList<>();
        switch (game.status()) {
            case WAITING -> {
                wanted.add(new Button("join", "▶ Beitreten", 0xCC1E7B34));
                wanted.add(new Button("cancel", "✖ Abbrechen", 0xCC8B2323));
                wanted.add(new Button("back", "⌂ Zurück", 0xCC444444));
            }
            case ACTIVE -> {
                wanted.add(new Button("draw", "½ Remis", 0xCC2B5C9E));
                wanted.add(new Button("resign", game.resignArmedAny(now) ? "Wirklich aufgeben?" : "⚑ Aufgeben", 0xCC8B2323));
                wanted.add(new Button("back", "⌂ Zurück", 0xCC444444));
            }
            case FINISHED -> {
                wanted.add(new Button("close", "✖ Brett schließen", 0xCC8B2323));
                wanted.add(new Button("back", "⌂ Zurück", 0xCC444444));
            }
        }
        StringBuilder key = new StringBuilder();
        for (Button button : wanted) key.append(button.id()).append(':').append(button.label()).append(';');
        boolean intact = true;
        for (String id : List.of("join", "cancel", "back", "draw", "resign", "close")) {
            Plate plate = plates.get("btn:" + id);
            if (plate != null && !plate.text.isValid()) intact = false;
        }
        if (key.toString().equals(buttonKey) && intact) return;
        buttonKey = key.toString();
        for (String id : new ArrayList<>(plates.keySet())) {
            if (!id.startsWith("btn:")) continue;
            Plate old = plates.remove(id);
            old.text.remove();
            if (old.box != null) old.box.remove();
        }
        double[] spots = wanted.size() == 3 ? new double[] {1.3, 4.0, 6.7} : new double[] {2.3, 5.7};
        for (int i = 0; i < wanted.size(); i++) {
            Button button = wanted.get(i);
            Plate plate = plate("btn:" + button.id(), 10.7, spots[i], 0.95, 1.2f, button.background());
            plate.text.text(Component.text(button.label(), NamedTextColor.WHITE));
            plate.shown = button.label();
            plate.box = box(10.7, spots[i], 0.95 - 0.28, 1.5f, 0.56f, "btn:" + button.id());
        }
    }

    // ---- promotion choice ---------------------------------------------------

    private void picker(ChessGame game) {
        boolean show = game.status() == ChessGame.Status.ACTIVE && game.promotionPending();
        String key = show ? game.promotionFrom() + game.promotionTo() + (game.whiteToMove() ? "w" : "b") : "";
        boolean intact = true;
        for (PieceInstance piece : picker) if (!piece.valid()) intact = false;
        for (Interaction box : pickerBoxes) if (!box.isValid()) intact = false;
        Plate title = plates.get("picker");
        if (show && (title == null || !title.text.isValid())) intact = false;
        if (key.equals(pickerKey) && intact) return;
        clearPicker();
        pickerKey = key;
        if (!show) return;
        boolean white = game.whiteToMove();
        String[] types = {"QUEEN", "ROOK", "BISHOP", "KNIGHT"};
        String[] codes = {"q", "r", "b", "n"};
        for (int i = 0; i < 4; i++) {
            double u = 4 + (i - 1.5) * 1.4;
            Location spot = at(u, 4, 2.3);
            Piece piece = Piece.valueOf((white ? "WHITE_" : "BLACK_") + types[i]);
            float facing = BoardScene.facing(layout, white) + (float) Math.PI;
            picker.add(PieceInstance.spawn(world, piece, spot.getX(), spot.getY(), spot.getZ(), facing, ctx.theme(),
                ctx.detail(), 1f));
            pickerBoxes.add(box(u, 4, 2.2, 1.1f, 1.7f, "promo:" + codes[i]));
        }
        Plate heading = plate("picker", 4, 4, 4.4, 1.2f, 0xAA000000);
        heading.text.text(Component.text("Wähle eine Figur", NamedTextColor.AQUA));
        heading.shown = "picker";
    }

    private void clearPicker() {
        for (PieceInstance piece : picker) piece.remove();
        picker.clear();
        for (Interaction box : pickerBoxes) box.remove();
        pickerBoxes.clear();
        Plate heading = plates.remove("picker");
        if (heading != null) heading.text.remove();
        pickerKey = "";
    }

    // ---- cleanup ------------------------------------------------------------

    private void removePlates() {
        for (Plate plate : plates.values()) {
            plate.text.remove();
            if (plate.box != null) plate.box.remove();
        }
    }

    void remove() {
        clearPicker();
        removePlates();
        plates.clear();
        built = false;
    }

    /** Number of entities of the interface, for the self test. */
    int entityCount() {
        int count = picker.size() + pickerBoxes.size();
        for (Plate plate : plates.values()) count += plate.box == null ? 1 : 2;
        return count;
    }

    boolean healthy() {
        if (!ctx.hud()) return true;
        if (!built) return false;
        for (Plate plate : plates.values()) {
            if (!plate.text.isValid() || plate.box != null && !plate.box.isValid()) return false;
        }
        return true;
    }

}
