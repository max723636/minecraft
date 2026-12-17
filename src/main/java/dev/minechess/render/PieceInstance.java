package dev.minechess.render;

import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.Side;
import dev.minechess.render.PieceModels.Part;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.bukkit.util.Transformation;

/** One chess piece in the world: a group of block displays that moves, tilts and glows as one. */
final class PieceInstance {
    final Piece piece;
    final String type;
    final boolean white;
    private final World world;
    private final List<Part> parts;
    private final List<BlockDisplay> displays = new ArrayList<>();
    private final float facing;
    private final float baseRadius;

    private double x;
    private double y;
    private double z;
    private float lift;
    private Quaternionf tilt = new Quaternionf();
    private final Vector3f pivot = new Vector3f();
    private float scale = 1f;
    /** A piece that was knocked over stays lying until the board is rebuilt. */
    boolean fallen;
    private boolean glowing;

    private PieceInstance(World world, Piece piece, List<Part> parts, float facing) {
        this.world = world;
        this.piece = piece;
        this.type = piece.getPieceType().name();
        this.white = piece.getPieceSide() == Side.WHITE;
        this.parts = parts;
        this.facing = facing;
        this.baseRadius = PieceModels.baseRadius(type);
    }

    static PieceInstance spawn(World world, Piece piece, double x, double y, double z, float facing, Theme theme,
                               PieceModels.Detail detail, float scale) {
        PieceInstance instance = new PieceInstance(world, piece, PieceModels.of(piece.getPieceType().name(), detail), facing);
        instance.x = x;
        instance.y = y;
        instance.z = z;
        instance.scale = scale;
        Location at = new Location(world, x, y, z);
        for (Part part : instance.parts) {
            Material material = theme.piece(instance.white, part.role());
            Transformation transformation = instance.transformation(part);
            instance.displays.add(world.spawn(at, BlockDisplay.class, display -> {
                display.setPersistent(false);
                display.setBlock(material.createBlockData());
                display.setBrightness(new Display.Brightness(15, 15));
                display.setInterpolationDuration(0);
                display.setTeleportDuration(0);
                display.setTransformation(transformation);
            }));
        }
        return instance;
    }

    boolean valid() {
        for (BlockDisplay display : displays) if (!display.isValid()) return false;
        return !displays.isEmpty();
    }

    int partCount() { return displays.size(); }

    double x() { return x; }
    double y() { return y; }
    double z() { return z; }
    float lift() { return lift; }
    float baseRadius() { return baseRadius; }
    boolean tilted() { return !tilt.equals(new Quaternionf()) || scale != 1f; }

    /** Moves the piece; the client glides there over the given number of ticks. */
    void moveTo(double nx, double ny, double nz, int ticks) {
        x = nx;
        y = ny;
        z = nz;
        Location target = new Location(world, nx, ny, nz);
        for (BlockDisplay display : displays) {
            display.setTeleportDuration(Math.clamp(ticks, 0, 59));
            display.teleport(target);
        }
    }

    /** Hovers above the tile (a selected piece) or sits down again. */
    void setLift(float newLift, int ticks) {
        if (newLift == lift) return;
        double base = y - lift;
        lift = newLift;
        moveTo(x, base + newLift, z, ticks);
    }

    /** Tilts the piece around a point at floor level and scales it. */
    void pose(Quaternionf newTilt, Vector3f newPivot, float newScale, int ticks) {
        tilt = new Quaternionf(newTilt);
        pivot.set(newPivot);
        scale = newScale;
        for (int i = 0; i < displays.size(); i++) {
            BlockDisplay display = displays.get(i);
            display.setInterpolationDelay(0);
            display.setInterpolationDuration(Math.max(0, ticks));
            display.setTransformation(transformation(parts.get(i)));
        }
    }

    void upright(int ticks) {
        pose(new Quaternionf(), new Vector3f(), 1f, ticks);
        fallen = false;
    }

    /** Forgets that the piece hovered, for when an animation takes over the position. */
    void forgetLift() { lift = 0f; }

    void glow(boolean on, Color color) {
        if (on == glowing) return;
        glowing = on;
        for (BlockDisplay display : displays) {
            display.setGlowing(on);
            if (on) display.setGlowColorOverride(color);
        }
    }

    void remove() {
        for (BlockDisplay display : displays) display.remove();
        displays.clear();
    }

    /**
     * Part centre = pivot + tilt * (facing * centre - pivot), scaled; the box is turned by tilt * facing * own turn.
     * A display draws its unit cube from the corner, so the translation moves the centre back by half the size.
     */
    private Transformation transformation(Part part) {
        Quaternionf own = new Quaternionf().rotateY((float) Math.toRadians(part.yaw()))
            .rotateX((float) Math.toRadians(part.pitch()));
        Quaternionf face = new Quaternionf().rotateY(facing);
        Quaternionf total = new Quaternionf(tilt).mul(face).mul(own);
        Vector3f centre = new Vector3f(part.x(), part.y(), part.z());
        face.transform(centre);
        centre.sub(pivot);
        tilt.transform(centre);
        centre.add(pivot);
        centre.mul(scale);
        Vector3f size = new Vector3f(part.sx(), part.sy(), part.sz()).mul(scale);
        Vector3f halfTurned = new Vector3f(size).mul(0.5f);
        total.transform(halfTurned);
        centre.sub(halfTurned);
        return new Transformation(centre, total, size, new Quaternionf());
    }
}
