package dev.minechess.render;

import java.util.List;

/** Each chess piece is a small stack of boxes, rendered as block displays. */
public final class PieceShapes {
    /** width = across the board, depth = towards the opponent, y = bottom edge. */
    public record Box(float width, float height, float depth, float side, float y, float forward, boolean accent) {}

    private PieceShapes() {}

    private static Box box(float width, float height, float y) {
        return new Box(width, height, width, 0f, y, 0f, false);
    }

    private static Box at(float width, float height, float side, float y, float forward) {
        return new Box(width, height, width, side, y, forward, false);
    }

    public static List<Box> of(String type) {
        return switch (type) {
            case "PAWN" -> List.of(box(.45f, .10f, 0f), box(.22f, .30f, .10f), box(.32f, .24f, .40f));
            case "ROOK" -> List.of(box(.60f, .12f, 0f), box(.40f, .50f, .12f), box(.56f, .12f, .62f),
                at(.16f, .15f, -.20f, .74f, -.20f), at(.16f, .15f, .20f, .74f, -.20f),
                at(.16f, .15f, -.20f, .74f, .20f), at(.16f, .15f, .20f, .74f, .20f));
            case "KNIGHT" -> List.of(box(.60f, .12f, 0f),
                new Box(.28f, .50f, .34f, 0f, .12f, -.06f, false),
                new Box(.28f, .26f, .58f, 0f, .60f, .08f, false),
                at(.08f, .14f, -.09f, .86f, -.12f), at(.08f, .14f, .09f, .86f, -.12f));
            case "BISHOP" -> List.of(box(.55f, .12f, 0f), box(.34f, .35f, .12f), box(.22f, .35f, .47f),
                box(.30f, .26f, .82f), new Box(.10f, .12f, .10f, 0f, 1.08f, 0f, true));
            case "QUEEN" -> List.of(box(.64f, .14f, 0f), box(.40f, .60f, .14f), box(.24f, .24f, .74f),
                box(.50f, .10f, .98f),
                at(.11f, .16f, -.19f, 1.08f, -.19f), at(.11f, .16f, .19f, 1.08f, -.19f),
                at(.11f, .16f, -.19f, 1.08f, .19f), at(.11f, .16f, .19f, 1.08f, .19f),
                new Box(.18f, .18f, .18f, 0f, 1.10f, 0f, true));
            case "KING" -> List.of(box(.64f, .14f, 0f), box(.42f, .70f, .14f), box(.56f, .10f, .84f),
                box(.30f, .20f, .94f),
                new Box(.10f, .34f, .10f, 0f, 1.14f, 0f, true),
                new Box(.30f, .10f, .10f, 0f, 1.28f, 0f, true));
            default -> List.of();
        };
    }

    public static float height(String type) {
        float height = 0f;
        for (Box box : of(type)) height = Math.max(height, box.y() + box.height());
        return height;
    }
}
