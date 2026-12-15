package dev.minechess.gui;

import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.PieceType;
import com.github.bhlangonijr.chesslib.Side;
import dev.minechess.chess.ChessClock;
import dev.minechess.chess.ChessGame;
import dev.minechess.render.BoardLayout;
import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;

/**
 * The inventory view: six of the eight ranks at a time in columns 1-8, controls in column 9.
 * A chest has at most six rows, so the view scrolls.
 */
public final class ChessGui {
    private static final int VISIBLE_RANKS = 6;
    private static final int MAX_OFFSET = 8 - VISIBLE_RANKS;
    private static final int UP = 8, INFO = 26, CLOSE = 44, DOWN = 53;
    private static final String PROMOTIONS = "qrbn";
    private static final int[] PROMOTION_SLOTS = {1, 3, 5, 7};

    public static final class BoardView implements InventoryHolder {
        private final String gameId;
        private final boolean flipped;
        private int offset = MAX_OFFSET; // the own side
        private Inventory inventory;

        private BoardView(String gameId, boolean flipped) {
            this.gameId = gameId;
            this.flipped = flipped;
        }

        public String gameId() { return gameId; }
        @Override public Inventory getInventory() { return inventory; }
    }

    public static final class PromotionView implements InventoryHolder {
        private final String gameId;
        private final String move;
        private final boolean fromBoardView;
        private Inventory inventory;

        private PromotionView(String gameId, String move, boolean fromBoardView) {
            this.gameId = gameId;
            this.move = move;
            this.fromBoardView = fromBoardView;
        }

        public String gameId() { return gameId; }
        public boolean fromBoardView() { return fromBoardView; }

        /** The chosen move in UCI form, or null for an empty slot. */
        public String choice(int slot) {
            for (int i = 0; i < PROMOTION_SLOTS.length; i++) {
                if (PROMOTION_SLOTS[i] == slot) return move + PROMOTIONS.charAt(i);
            }
            return null;
        }

        @Override public Inventory getInventory() { return inventory; }
    }

    private ChessGui() {}

    public static void open(Player player, ChessGame game) {
        BoardView view = new BoardView(game.id(), player.getUniqueId().equals(game.black()));
        view.inventory = Bukkit.createInventory(view, 54, Component.text("MineChess · " + game.id()));
        draw(view, game);
        player.openInventory(view.inventory);
    }

    public static void openPromotion(Player player, ChessGame game, String from, String to) {
        PromotionView view = new PromotionView(game.id(), from + to, isViewing(player, game.id()));
        view.inventory = Bukkit.createInventory(view, 9, Component.text("Umwandeln in …"));
        boolean white = player.getUniqueId().equals(game.white());
        PieceType[] types = {PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT};
        for (int i = 0; i < types.length; i++) {
            view.inventory.setItem(PROMOTION_SLOTS[i], pieceItem(types[i], white, label(types[i])));
        }
        player.openInventory(view.inventory);
    }

    public static boolean isViewing(Player player, String gameId) {
        return player.getOpenInventory().getTopInventory().getHolder() instanceof BoardView view
            && view.gameId.equals(gameId);
    }

    public static void refresh(Player player, ChessGame game) {
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof BoardView view
                && view.gameId.equals(game.id())) draw(view, game);
    }

    public static void close(String gameId) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            InventoryHolder holder = player.getOpenInventory().getTopInventory().getHolder();
            if (holder instanceof BoardView board && board.gameId.equals(gameId)
                    || holder instanceof PromotionView promotion && promotion.gameId.equals(gameId)) {
                player.closeInventory();
            }
        }
    }

    public static void closeAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            InventoryHolder holder = player.getOpenInventory().getTopInventory().getHolder();
            if (holder instanceof BoardView || holder instanceof PromotionView) player.closeInventory();
        }
    }

    public static boolean isClose(int slot) { return slot == CLOSE; }

    /** Handles the scroll arrows; false if the slot is something else. */
    public static boolean scroll(BoardView view, int slot, ChessGame game) {
        if (slot != UP && slot != DOWN) return false;
        view.offset = slot == UP ? 0 : MAX_OFFSET;
        draw(view, game);
        return true;
    }

    public static String squareAt(BoardView view, int slot) {
        int row = slot / 9, column = slot % 9;
        if (column == 8) return null;
        int displayRank = view.offset + row;
        int rank = view.flipped ? displayRank : 7 - displayRank;
        int file = view.flipped ? 7 - column : column;
        return BoardLayout.square(file, rank);
    }

    private static void draw(BoardView view, ChessGame game) {
        Set<String> targets = game.targets();
        for (int slot = 0; slot < 54; slot++) {
            String square = squareAt(view, slot);
            if (square != null) view.inventory.setItem(slot, squareItem(game, square, targets.contains(square)));
        }
        view.inventory.setItem(UP, item(Material.ARROW, "Nach oben", NamedTextColor.YELLOW));
        view.inventory.setItem(DOWN, item(Material.ARROW, "Nach unten", NamedTextColor.YELLOW));
        view.inventory.setItem(CLOSE, item(Material.BARRIER, "Schließen", NamedTextColor.RED));
        view.inventory.setItem(INFO, infoItem(game));
    }

    private static ItemStack squareItem(ChessGame game, String square, boolean target) {
        Piece piece = game.pieceAt(square);
        if (piece == Piece.NONE) {
            if (target) return item(Material.LIME_STAINED_GLASS_PANE, square + " – hierhin ziehen", NamedTextColor.GREEN);
            boolean dark = (square.charAt(0) - 'a' + square.charAt(1) - '1') % 2 == 0;
            return item(dark ? Material.GRAY_STAINED_GLASS_PANE : Material.WHITE_STAINED_GLASS_PANE,
                square, NamedTextColor.GRAY);
        }
        boolean white = piece.getPieceSide() == Side.WHITE;
        String name = label(piece.getPieceType()) + " · " + (white ? "Weiß" : "Schwarz") + " (" + square + ")";
        ItemStack item = pieceItem(piece.getPieceType(), white, name);
        if (target || square.equals(game.selected())) {
            ItemMeta meta = item.getItemMeta();
            meta.setEnchantmentGlintOverride(true);
            meta.lore(List.of(text(target ? "Schlagen" : "Ausgewählt", NamedTextColor.GREEN)));
            item.setItemMeta(meta);
        }
        return item;
    }

    private static ItemStack infoItem(ChessGame game) {
        String status = switch (game.status()) {
            case WAITING -> "Warte auf Gegner";
            case ACTIVE -> (game.whiteToMove() ? "Weiß" : "Schwarz") + " ist am Zug";
            case FINISHED -> "Partie beendet";
        };
        ItemStack item = item(Material.PAPER, status, NamedTextColor.YELLOW);
        ChessClock clock = game.clock();
        if (clock != null) {
            long now = System.nanoTime() / 1_000_000;
            ItemMeta meta = item.getItemMeta();
            meta.lore(List.of(
                text("Weiß: " + ChessClock.format(clock.remaining(true, now)), NamedTextColor.GRAY),
                text("Schwarz: " + ChessClock.format(clock.remaining(false, now)), NamedTextColor.GRAY)));
            item.setItemMeta(meta);
        }
        return item;
    }

    private static ItemStack pieceItem(PieceType type, boolean white, String name) {
        Material material = switch (type) {
            case KING -> Material.LEATHER_HELMET;
            case QUEEN -> Material.LEATHER_CHESTPLATE;
            case KNIGHT -> Material.LEATHER_HORSE_ARMOR;
            case ROOK -> white ? Material.QUARTZ_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS;
            case BISHOP -> white ? Material.WHITE_BANNER : Material.BLACK_BANNER;
            default -> white ? Material.WHITE_CANDLE : Material.BLACK_CANDLE;
        };
        ItemStack item = item(material, name, white ? NamedTextColor.WHITE : NamedTextColor.DARK_PURPLE);
        if (item.getItemMeta() instanceof LeatherArmorMeta leather) {
            leather.setColor(white ? Color.WHITE : Color.fromRGB(0x1D1D21));
            leather.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_DYE);
            item.setItemMeta(leather);
        }
        return item;
    }

    private static String label(PieceType type) {
        return switch (type) {
            case KING -> "♔ König";
            case QUEEN -> "♕ Dame";
            case ROOK -> "♖ Turm";
            case BISHOP -> "♗ Läufer";
            case KNIGHT -> "♘ Springer";
            default -> "♙ Bauer";
        };
    }

    private static ItemStack item(Material material, String name, NamedTextColor color) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(text(name, color));
        item.setItemMeta(meta);
        return item;
    }

    private static Component text(String value, NamedTextColor color) {
        return Component.text(value, color).decoration(TextDecoration.ITALIC, false);
    }
}
