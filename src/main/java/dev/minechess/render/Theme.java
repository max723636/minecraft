package dev.minechess.render;

import dev.minechess.arena.ArenaGeometry.Kind;
import dev.minechess.render.PieceModels.Role;
import org.bukkit.Material;

/** The materials of a board, its platform and its pieces. */
public enum Theme {
    CLASSIC(Material.SMOOTH_SANDSTONE, Material.GREEN_TERRACOTTA, Material.DARK_OAK_PLANKS,
        Material.POLISHED_ANDESITE, Material.POLISHED_BLACKSTONE_BRICKS, Material.DEEPSLATE_BRICKS,
        Material.STONE_BRICK_WALL),
    WOOD(Material.BIRCH_PLANKS, Material.ACACIA_PLANKS, Material.DARK_OAK_PLANKS,
        Material.SPRUCE_PLANKS, Material.DARK_OAK_PLANKS, Material.STRIPPED_DARK_OAK_LOG,
        Material.POLISHED_BLACKSTONE_BRICK_WALL),
    SLATE(Material.SMOOTH_STONE, Material.POLISHED_DEEPSLATE, Material.POLISHED_BLACKSTONE,
        Material.DEEPSLATE_TILES, Material.POLISHED_BLACKSTONE_BRICKS, Material.DEEPSLATE_BRICKS,
        Material.DEEPSLATE_BRICK_WALL);

    public final Material light;
    public final Material dark;
    public final Material frame;
    public final Material floor;
    public final Material trim;
    public final Material under;
    public final Material rail;

    Theme(Material light, Material dark, Material frame, Material floor, Material trim, Material under, Material rail) {
        this.light = light;
        this.dark = dark;
        this.frame = frame;
        this.floor = floor;
        this.trim = trim;
        this.under = under;
        this.rail = rail;
    }

    public static Theme parse(String text) {
        if (text != null) {
            for (Theme theme : values()) if (theme.name().equalsIgnoreCase(text.trim())) return theme;
        }
        return CLASSIC;
    }

    public Material piece(boolean white, Role role) {
        return switch (role) {
            case BODY -> white ? Material.SMOOTH_QUARTZ : Material.POLISHED_BLACKSTONE;
            case TRIM -> white ? Material.LIGHT_GRAY_CONCRETE : Material.GRAY_CONCRETE;
            case ACCENT -> Material.GOLD_BLOCK;
            case EYE -> white ? Material.BLACK_CONCRETE : Material.WHITE_CONCRETE;
        };
    }

    /** The block for a part of the platform. */
    public Material arena(Kind kind) {
        return switch (kind) {
            case UNDER -> under;
            case FLOOR -> floor;
            case FLOOR_TRIM -> trim;
            case FRAME -> frame;
            case FRAME_CORNER -> Material.GOLD_BLOCK;
            case LAMP -> Material.SEA_LANTERN;
            case PODIUM -> trim;
            case PILLAR_BASE -> Material.POLISHED_BLACKSTONE;
            case PILLAR -> Material.QUARTZ_PILLAR;
            case RAIL -> rail;
            case BARRIER -> Material.BARRIER;
        };
    }
}
