package dev.minechess.render;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The chess pieces as a stack of turned discs (built from rotated boxes) plus a composite knight.
 * Pure Java: the renderer turns every {@link Part} into one block display.
 *
 * <p>Coordinates are in blocks, relative to the centre of the square at floor level. The piece faces +z.
 */
public final class PieceModels {
    public enum Role { BODY, TRIM, ACCENT, EYE }

    public enum Detail {
        LOW, MEDIUM, HIGH;

        public static Detail parse(String text) {
            if (text != null) {
                for (Detail detail : values()) if (detail.name().equalsIgnoreCase(text.trim())) return detail;
            }
            return MEDIUM;
        }
    }

    /** A box centred on (x, y, z), turned by yaw (around y) and then pitch (around x), in degrees. */
    public record Part(float x, float y, float z, float sx, float sy, float sz, float yaw, float pitch, Role role) {}

    private static final Map<String, List<Part>> CACHE = new HashMap<>();
    private static final float LIFT = 0.0008f;

    private PieceModels() {}

    public static synchronized List<Part> of(String type, Detail detail) {
        return CACHE.computeIfAbsent(type + "/" + detail, key -> build(type, detail));
    }

    /** Highest point of the piece, used for the click box. */
    public static float height(String type) {
        float top = 0f;
        for (Part part : of(type, Detail.LOW)) {
            double pitch = Math.toRadians(part.pitch());
            double half = (Math.abs(part.sy() * Math.cos(pitch)) + Math.abs(part.sz() * Math.sin(pitch))) / 2;
            top = Math.max(top, (float) (part.y() + half));
        }
        return top;
    }

    /** The widest radius of the base, in blocks. */
    public static float baseRadius(String type) {
        return switch (type) {
            case "PAWN" -> 0.30f;
            case "ROOK", "KNIGHT" -> 0.33f;
            case "BISHOP" -> 0.31f;
            case "QUEEN" -> 0.34f;
            default -> 0.35f;
        };
    }

    // ---- construction -------------------------------------------------------

    private static final class Builder {
        final List<Part> parts = new ArrayList<>();
        final Detail detail;

        Builder(Detail detail) { this.detail = detail; }

        int steps(int normal) {
            return switch (detail) {
                case LOW -> Math.max(1, Math.round(normal * 0.5f));
                case MEDIUM -> Math.max(1, Math.round(normal * 0.8f));
                case HIGH -> Math.round(normal * 1.3f);
            };
        }

        void box(float cx, float y0, float cz, float sx, float sy, float sz, float yaw, float pitch, Role role) {
            parts.add(new Part(cx, y0 + sy / 2, cz, sx, sy, sz, yaw, pitch, role));
        }

        void cube(float cx, float y0, float cz, float size, float height, Role role) {
            box(cx, y0, cz, size, height, size, 0f, 0f, role);
        }

        /** A round disc of the given radius: four crossed rectangles make a regular octagon. */
        void disc(float cx, float cz, float y0, float y1, float r, Role role) {
            float height = y1 - y0;
            float minRadius = detail == Detail.HIGH ? 0.095f : 0.16f;
            if (detail == Detail.LOW || r < minRadius) {
                float side = r * 1.8f;
                box(cx, y0, cz, side, height, side, 0f, 0f, role);
                return;
            }
            float inradius = r * 0.96f;
            float length = inradius * 2f;
            float width = (float) (length * Math.tan(Math.toRadians(22.5)));
            for (int k = 0; k < 4; k++) {
                // Slightly different heights keep the shared top faces from flickering.
                float lowered = k * LIFT;
                box(cx, y0, cz, length, height - lowered, width, k * 45f, 0f, role);
            }
        }

        void disc(float y0, float y1, float r, Role role) { disc(0f, 0f, y0, y1, r, role); }

        /** A stack of discs whose radius goes from r0 at the bottom to r1 at the top. */
        void taper(float y0, float y1, float r0, float r1, int normalSteps, float curve, Role role) {
            int count = steps(normalSteps);
            float slice = (y1 - y0) / count;
            for (int i = 0; i < count; i++) {
                float t = (i + 0.5f) / count;
                float eased = (float) Math.pow(1f - t, curve);
                float r = r1 + (r0 - r1) * eased;
                disc(y0 + i * slice, y0 + (i + 1) * slice, r, role);
            }
        }

        /** A ball or egg, with the vertical radius ry. */
        void ball(float cx, float cz, float cy, float rxz, float ry, int normalSteps, Role role) {
            int count = steps(normalSteps);
            float slice = 2f * ry / count;
            for (int i = 0; i < count; i++) {
                float dy = -ry + (i + 0.5f) * slice;
                float r = rxz * (float) Math.sqrt(Math.max(0.0, 1.0 - (dy * dy) / (ry * ry)));
                disc(cx, cz, cy - ry + i * slice, cy - ry + (i + 1) * slice, Math.max(r, 0.03f), role);
            }
        }

        void ring(float y0, float y1, float radius, float size, int count, float tilt, Role role) {
            for (int i = 0; i < count; i++) {
                double angle = tilt + i * 2 * Math.PI / count;
                cube((float) (Math.sin(angle) * radius), y0, (float) (Math.cos(angle) * radius), size, y1 - y0, role);
            }
        }

        void foot(float radius, float y1) {
            disc(0f, 0.05f, radius, Role.BODY);
            disc(0.05f, y1, radius * 0.88f, Role.BODY);
        }
    }

    private static List<Part> build(String type, Detail detail) {
        Builder b = new Builder(detail);
        switch (type) {
            case "PAWN" -> pawn(b);
            case "ROOK" -> rook(b);
            case "KNIGHT" -> knight(b);
            case "BISHOP" -> bishop(b);
            case "QUEEN" -> queen(b);
            case "KING" -> king(b);
            default -> { }
        }
        return Collections.unmodifiableList(new ArrayList<>(b.parts));
    }

    private static void pawn(Builder b) {
        b.foot(0.30f, 0.10f);
        b.taper(0.10f, 0.34f, 0.20f, 0.10f, 4, 2f, Role.BODY);
        b.disc(0.34f, 0.38f, 0.17f, Role.TRIM);
        b.disc(0.38f, 0.42f, 0.10f, Role.BODY);
        b.ball(0f, 0f, 0.52f, 0.13f, 0.13f, 5, Role.BODY);
    }

    private static void rook(Builder b) {
        b.foot(0.33f, 0.12f);
        b.taper(0.12f, 0.54f, 0.25f, 0.19f, 4, 1.5f, Role.BODY);
        b.disc(0.54f, 0.59f, 0.27f, Role.TRIM);
        b.disc(0.59f, 0.68f, 0.30f, Role.BODY);
        b.ring(0.68f, 0.80f, 0.21f, 0.12f, 4, (float) (Math.PI / 4), Role.BODY);
        if (b.detail != Detail.LOW) b.ring(0.68f, 0.80f, 0.21f, 0.12f, 4, 0f, Role.BODY);
    }

    private static void bishop(Builder b) {
        b.foot(0.31f, 0.11f);
        b.taper(0.11f, 0.50f, 0.20f, 0.10f, 5, 1.8f, Role.BODY);
        b.disc(0.50f, 0.55f, 0.17f, Role.TRIM);
        b.disc(0.55f, 0.60f, 0.10f, Role.BODY);
        b.ball(0f, 0f, 0.78f, 0.14f, 0.19f, 6, Role.BODY);
        b.box(0f, 0.83f, 0.095f, 0.03f, 0.12f, 0.05f, 0f, -35f, Role.EYE);
        b.ball(0f, 0f, 1.03f, 0.05f, 0.05f, 2, Role.ACCENT);
    }

    private static void queen(Builder b) {
        b.foot(0.34f, 0.13f);
        b.taper(0.13f, 0.66f, 0.23f, 0.11f, 6, 1.8f, Role.BODY);
        b.disc(0.66f, 0.72f, 0.20f, Role.TRIM);
        b.disc(0.72f, 0.77f, 0.12f, Role.BODY);
        b.taper(0.77f, 1.03f, 0.12f, 0.25f, 4, 0.6f, Role.BODY);
        b.disc(1.03f, 1.08f, 0.26f, Role.ACCENT);
        int points = b.detail == Detail.LOW ? 4 : 8;
        for (int i = 0; i < points; i++) {
            double angle = i * 2 * Math.PI / points;
            float height = i % 2 == 0 ? 0.15f : 0.10f;
            b.cube((float) (Math.sin(angle) * 0.21), 1.08f, (float) (Math.cos(angle) * 0.21), 0.06f, height, Role.ACCENT);
        }
        b.ball(0f, 0f, 1.20f, 0.07f, 0.07f, 3, Role.ACCENT);
    }

    private static void king(Builder b) {
        b.foot(0.35f, 0.13f);
        b.taper(0.13f, 0.74f, 0.24f, 0.12f, 7, 1.8f, Role.BODY);
        b.disc(0.74f, 0.80f, 0.21f, Role.TRIM);
        b.disc(0.80f, 0.85f, 0.13f, Role.BODY);
        b.taper(0.85f, 1.08f, 0.13f, 0.26f, 4, 0.6f, Role.BODY);
        b.disc(1.08f, 1.13f, 0.27f, Role.ACCENT);
        b.cube(0f, 1.13f, 0f, 0.09f, 0.27f, Role.ACCENT);
        b.box(0f, 1.26f, 0f, 0.27f, 0.08f, 0.08f, 0f, 0f, Role.ACCENT);
    }

    private static void knight(Builder b) {
        b.foot(0.33f, 0.11f);
        b.taper(0.11f, 0.34f, 0.24f, 0.19f, 3, 1.2f, Role.BODY);
        // Chest and neck lean forward, the head points down and ahead.
        b.box(0f, 0.30f, -0.01f, 0.27f, 0.30f, 0.34f, 0f, 8f, Role.BODY);
        b.box(0f, 0.55f, -0.03f, 0.22f, 0.52f, 0.25f, 0f, 14f, Role.BODY);
        b.box(0f, 0.78f, 0.12f, 0.20f, 0.20f, 0.36f, 0f, 24f, Role.BODY);
        b.box(0f, 0.66f, 0.31f, 0.15f, 0.14f, 0.15f, 0f, 24f, Role.BODY);
        b.box(0f, 0.65f, 0.40f, 0.16f, 0.05f, 0.05f, 0f, 24f, Role.EYE);
        b.box(-0.06f, 0.95f, 0.02f, 0.05f, 0.13f, 0.05f, 0f, -8f, Role.BODY);
        b.box(0.06f, 0.95f, 0.02f, 0.05f, 0.13f, 0.05f, 0f, -8f, Role.BODY);
        b.box(-0.105f, 0.84f, 0.17f, 0.03f, 0.04f, 0.04f, 0f, 0f, Role.EYE);
        b.box(0.105f, 0.84f, 0.17f, 0.03f, 0.04f, 0.04f, 0f, 0f, Role.EYE);
        int mane = b.detail == Detail.LOW ? 2 : 4;
        for (int i = 0; i < mane; i++) {
            b.box(0f, 0.38f + i * 0.14f * (4f / mane), -0.17f - 0.01f * i, 0.07f, 0.15f, 0.08f, 0f, 14f, Role.TRIM);
        }
    }
}
