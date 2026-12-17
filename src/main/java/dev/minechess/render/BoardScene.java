package dev.minechess.render;

import com.github.bhlangonijr.chesslib.Piece;
import dev.minechess.chess.ChessGame;
import dev.minechess.chess.MoveVisual;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Interaction;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Everything of one game that lives in the world: tiles, pieces, click boxes, markers and the interface. */
final class BoardScene {
    private static final float HOP = 0.30f;
    private static final float SELECT_LIFT = 0.20f;
    private static final Color GLOW = Color.fromRGB(255, 205, 40);

    final RenderContext ctx;
    final String gameId;
    final World world;
    final BoardLayout layout;
    final Hud hud;
    final boolean arena;
    private final double floorY;
    private final PieceInstance[] pieces = new PieceInstance[64];
    private final Interaction[] boxes = new Interaction[64];
    private final String[] boxTypes = new String[64];
    private final Map<String, List<BlockDisplay>> markers = new LinkedHashMap<>();
    private final List<PieceInstance> ghosts = new ArrayList<>();
    private Timeline timeline;
    private boolean animating;
    private boolean fresh = true;
    private long whiteMillis = -1;
    private long blackMillis = -1;

    BoardScene(RenderContext ctx, ChessGame game, World world) {
        this.ctx = ctx;
        this.gameId = game.id();
        this.world = world;
        this.layout = game.layout();
        this.arena = game.arena();
        this.floorY = layout.y() + 1;
        this.hud = new Hud(ctx, world, layout, gameId);
        placeTiles();
    }

    // ---- geometry -----------------------------------------------------------

    static float facing(BoardLayout layout, boolean white) {
        int direction = white ? 1 : -1;
        return (float) Math.atan2(direction * layout.forwardX(), direction * layout.forwardZ());
    }

    private static int file(String square) { return square.charAt(0) - 'a'; }
    private static int rank(String square) { return square.charAt(1) - '1'; }
    private static int index(String square) { return rank(square) * 8 + file(square); }
    private double cx(String square) { return layout.blockX(file(square), rank(square)) + 0.5; }
    private double cz(String square) { return layout.blockZ(file(square), rank(square)) + 0.5; }

    private Block tile(int file, int rank) {
        return world.getBlockAt(layout.blockX(file, rank), layout.y(), layout.blockZ(file, rank));
    }

    private void placeTiles() {
        for (int rank = 0; rank < 8; rank++) {
            for (int file = 0; file < 8; file++) {
                Material material = (file + rank) % 2 == 0 ? ctx.theme().dark : ctx.theme().light;
                Block block = tile(file, rank);
                if (block.getType() != material) block.setType(material, false);
            }
        }
    }

    // ---- updating -----------------------------------------------------------

    void clock(ChessGame game, long white, long black, long now) {
        whiteMillis = white;
        blackMillis = black;
        hud.update(game, whiteMillis, blackMillis, now);
    }

    void update(ChessGame game, long now) {
        if (!animating) {
            placeMissingTiles();
            reconcile(game, fresh && ctx.animations());
        }
        fresh = false;
        boxes(game);
        if (!animating) selection(game);
        markers(game);
        hud.update(game, whiteMillis, blackMillis, now);
    }

    private void placeMissingTiles() {
        for (int rank = 0; rank < 8; rank++) {
            for (int file = 0; file < 8; file++) {
                Material wanted = (file + rank) % 2 == 0 ? ctx.theme().dark : ctx.theme().light;
                Block block = tile(file, rank);
                if (block.getType() != wanted) block.setType(wanted, false);
            }
        }
    }

    private void reconcile(ChessGame game, boolean intro) {
        for (int rank = 0; rank < 8; rank++) {
            for (int file = 0; file < 8; file++) {
                int index = rank * 8 + file;
                String square = BoardLayout.square(file, rank);
                Piece want = game.pieceAt(square);
                PieceInstance have = pieces[index];
                if (want == Piece.NONE) {
                    if (have != null) have.remove();
                    pieces[index] = null;
                    continue;
                }
                if (have == null || have.piece != want || !have.valid()) {
                    if (have != null) have.remove();
                    pieces[index] = spawnPiece(want, square, intro);
                    continue;
                }
                double x = cx(square), z = cz(square);
                if (Math.abs(have.x() - x) > 0.01 || Math.abs(have.z() - z) > 0.01
                        || Math.abs(have.y() - (floorY + have.lift())) > 0.01) {
                    have.moveTo(x, floorY + have.lift(), z, 0);
                }
                if (have.tilted() && !have.fallen) have.upright(0);
            }
        }
    }

    private PieceInstance spawnPiece(Piece piece, String square, boolean intro) {
        float scale = intro ? 0.02f : 1f;
        PieceInstance instance = PieceInstance.spawn(world, piece, cx(square), floorY, cz(square),
            facing(layout, piece.getPieceSide() == com.github.bhlangonijr.chesslib.Side.WHITE), ctx.theme(), ctx.detail(), scale);
        if (intro) {
            long delay = 2L + file(square) + rank(square);
            ctx.plugin().getServer().getScheduler().runTaskLater(ctx.plugin(), () -> {
                if (instance.valid() && !instance.fallen) instance.pose(new Quaternionf(), new Vector3f(), 1f, ctx.ticks(10));
            }, delay);
        }
        return instance;
    }

    private void boxes(ChessGame game) {
        for (int rank = 0; rank < 8; rank++) {
            for (int file = 0; file < 8; file++) {
                int index = rank * 8 + file;
                String square = BoardLayout.square(file, rank);
                Piece piece = game.pieceAt(square);
                String type = piece == Piece.NONE ? "" : piece.getPieceType().name();
                Interaction box = boxes[index];
                if (box != null && box.isValid() && type.equals(boxTypes[index])) continue;
                if (box != null) box.remove();
                boolean empty = type.isEmpty();
                Location at = new Location(world, cx(square), floorY, cz(square));
                boxes[index] = world.spawn(at, Interaction.class, hitbox -> {
                    hitbox.setPersistent(false);
                    hitbox.setInteractionWidth(empty ? 0.98f : 0.75f);
                    hitbox.setInteractionHeight(empty ? 0.06f : PieceModels.height(type) + 0.05f);
                    hitbox.getPersistentDataContainer().set(ctx.boardKey(), PersistentDataType.STRING, gameId);
                    hitbox.getPersistentDataContainer().set(ctx.targetKey(), PersistentDataType.STRING, square);
                });
                boxTypes[index] = type;
            }
        }
    }

    /** The selected piece hovers and glows. */
    private void selection(ChessGame game) {
        for (int index = 0; index < 64; index++) {
            PieceInstance piece = pieces[index];
            if (piece == null || !piece.valid()) continue;
            boolean selected = BoardLayout.square(index % 8, index / 8).equals(game.selected());
            piece.setLift(selected ? SELECT_LIFT : 0f, ctx.ticks(3));
            piece.glow(selected, GLOW);
        }
    }

    // ---- markers ------------------------------------------------------------

    private void markers(ChessGame game) {
        Map<String, String> wanted = new LinkedHashMap<>();
        if (game.lastFrom() != null) {
            wanted.put("last:" + game.lastFrom(), "plate-last");
            wanted.put("last:" + game.lastTo(), "plate-last");
        }
        if (game.status() == ChessGame.Status.ACTIVE && game.inCheck()) {
            String king = game.kingSquare(game.whiteToMove());
            if (king != null) wanted.put("check:" + king, "plate-check");
        }
        if (game.status() == ChessGame.Status.ACTIVE && game.selected() != null) {
            wanted.put("sel:" + game.selected(), "ring-select");
            Set<String> targets = game.targets();
            for (String target : targets) {
                boolean capture = game.pieceAt(target) != Piece.NONE;
                wanted.put((capture ? "cap:" : "dot:") + target, capture ? "ring-capture" : "dot");
            }
        }
        for (String key : new ArrayList<>(markers.keySet())) {
            List<BlockDisplay> parts = markers.get(key);
            boolean valid = parts.stream().allMatch(BlockDisplay::isValid);
            if (!wanted.containsKey(key) || !valid) {
                parts.forEach(BlockDisplay::remove);
                markers.remove(key);
            }
        }
        wanted.forEach((key, style) -> {
            if (!markers.containsKey(key)) markers.put(key, spawnMarker(key.substring(key.indexOf(':') + 1), style));
        });
    }

    private List<BlockDisplay> spawnMarker(String square, String style) {
        List<BlockDisplay> parts = new ArrayList<>();
        double x = cx(square), z = cz(square);
        switch (style) {
            case "plate-last" -> parts.add(plate(x, z, 0.98f, 0.006f, Material.YELLOW_STAINED_GLASS));
            case "plate-check" -> parts.add(plate(x, z, 0.98f, 0.010f, Material.RED_STAINED_GLASS));
            case "dot" -> parts.add(plate(x, z, 0.30f, 0.014f, Material.LIME_CONCRETE));
            default -> {
                Material material = style.equals("ring-capture") ? Material.RED_CONCRETE : Material.YELLOW_CONCRETE;
                float bar = 0.07f, length = 0.92f, edge = 0.5f - bar / 2 - 0.02f;
                parts.add(strip(x, z - edge, length, bar, material));
                parts.add(strip(x, z + edge, length, bar, material));
                parts.add(strip(x - edge, z, bar, length, material));
                parts.add(strip(x + edge, z, bar, length, material));
            }
        }
        return parts;
    }

    private BlockDisplay plate(double x, double z, float size, float lift, Material material) {
        return flat(x, z, size, size, lift, material);
    }

    private BlockDisplay strip(double x, double z, float sizeX, float sizeZ, Material material) {
        return flat(x, z, sizeX, sizeZ, 0.016f, material);
    }

    private BlockDisplay flat(double x, double z, float sizeX, float sizeZ, float lift, Material material) {
        return world.spawn(new Location(world, x, floorY, z), BlockDisplay.class, display -> {
            display.setPersistent(false);
            display.setBlock(material.createBlockData());
            display.setBrightness(new Display.Brightness(15, 15));
            display.setTransformation(new Transformation(new Vector3f(-sizeX / 2, lift, -sizeZ / 2),
                new Quaternionf(), new Vector3f(sizeX, 0.012f, sizeZ), new Quaternionf()));
        });
    }

    // ---- animation ----------------------------------------------------------

    boolean animating() { return animating; }

    /** Jumps to the end of a running animation; call before the next move is made. */
    void finishAnimation(ChessGame game) {
        if (timeline != null && timeline.running()) timeline.finishNow();
    }

    private void endAnimation(ChessGame game) {
        animating = false;
        timeline = null;
        for (PieceInstance ghost : ghosts) ghost.remove();
        ghosts.clear();
        reconcile(game, false);
    }

    void animate(ChessGame game, MoveVisual move) {
        if (!ctx.animations() || move == null) return;
        int fromIndex = index(move.from());
        PieceInstance mover = pieces[fromIndex];
        if (mover == null || !mover.valid()) return;
        PieceInstance victim = move.capture() ? pieces[index(move.captureSquare())] : null;
        PieceInstance rook = move.castle() ? pieces[index(move.rookFrom())] : null;
        Piece promoted = move.promotion() == null ? null : game.pieceAt(move.to());

        pieces[fromIndex] = null;
        if (victim != null) {
            pieces[index(move.captureSquare())] = null;
            ghosts.add(victim);
        }
        if (pieces[index(move.to())] != null) {
            ghosts.add(pieces[index(move.to())]);
        }
        pieces[index(move.to())] = mover;
        if (rook != null) {
            pieces[index(move.rookFrom())] = null;
            pieces[index(move.rookTo())] = rook;
        }
        mover.forgetLift();
        mover.glow(false, GLOW);

        animating = true;
        Timeline tl = new Timeline(ctx.plugin());
        timeline = tl;
        double fx = cx(move.from()), fz = cz(move.from());
        double tx = cx(move.to()), tz = cz(move.to());
        boolean jump = move.piece().equals("KNIGHT");
        int end;
        if (victim == null || !move.capture()) {
            end = glide(tl, mover, jump, fx, fz, tx, tz, 0);
            if (rook != null) {
                rook.forgetLift();
                end = Math.max(end, glide(tl, rook, false, cx(move.rookFrom()), cz(move.rookFrom()),
                    cx(move.rookTo()), cz(move.rookTo()), 0));
            }
            double landX = tx, landZ = tz;
            tl.at(end, () -> land(landX, landZ));
        } else {
            end = strike(tl, mover, victim, jump, move, fx, fz, tx, tz);
        }

        if (promoted != null) {
            int at = end + 1;
            tl.at(at, () -> {
                PieceInstance old = pieces[index(move.to())];
                if (old != null) old.remove();
                PieceInstance crowned = PieceInstance.spawn(world, promoted, tx, floorY, tz,
                    facing(layout, move.white()), ctx.theme(), ctx.detail(), 0.3f);
                crowned.pose(new Quaternionf(), new Vector3f(), 1f, ctx.ticks(8));
                pieces[index(move.to())] = crowned;
                world.spawnParticle(Particle.END_ROD, new Location(world, tx, floorY + 0.8, tz), 28, 0.25, 0.4, 0.25, 0.04);
                sound(Sound.ENTITY_PLAYER_LEVELUP, tx, tz, 0.6f, 1.4f);
            });
            end = at + ctx.ticks(8);
        }
        if (move.mate()) {
            String kingSquare = game.kingSquare(!move.white());
            PieceInstance king = kingSquare == null ? null : pieces[index(kingSquare)];
            if (king != null) {
                double dx = cx(kingSquare) - tx, dz = cz(kingSquare) - tz;
                double length = Math.hypot(dx, dz);
                if (length < 0.1) { dx = layout.forwardX(); dz = layout.forwardZ(); length = 1; }
                double ux = dx / length, uz = dz / length;
                int at = end + ctx.ticks(4);
                tl.at(at, () -> {
                    world.spawnParticle(Particle.CRIT, new Location(world, cx(kingSquare), floorY + 1.0, cz(kingSquare)),
                        30, 0.25, 0.4, 0.25, 0.3);
                    sound(Sound.BLOCK_ANVIL_LAND, cx(kingSquare), cz(kingSquare), 0.8f, 0.7f);
                });
                end = Math.max(end, fall(tl, king, ux, uz, at));
            }
        } else if (move.check()) {
            String kingSquare = game.kingSquare(!move.white());
            if (kingSquare != null) {
                tl.at(end + 1, () -> {
                    world.spawnParticle(Particle.CRIT, new Location(world, cx(kingSquare), floorY + 1.0, cz(kingSquare)),
                        16, 0.2, 0.35, 0.2, 0.25);
                    sound(Sound.BLOCK_NOTE_BLOCK_BELL, cx(kingSquare), cz(kingSquare), 0.9f, 0.6f);
                });
                end++;
            }
        }
        tl.at(end + 1, () -> { });
        tl.start(() -> endAnimation(game));
    }

    /** Lifts a piece, carries it over (a knight jumps) and puts it down. Returns the tick it landed. */
    private int glide(Timeline tl, PieceInstance piece, boolean jump, double fx, double fz, double tx, double tz, int start) {
        double distance = Math.hypot(tx - fx, tz - fz);
        int lift = ctx.ticks(4);
        int slide = Math.clamp(ctx.ticks((int) Math.round(5 + 3 * distance)), 3, 40);
        int drop = ctx.ticks(3);
        tl.at(start, () -> piece.moveTo(fx, floorY + HOP, fz, lift));
        int moveAt = start + lift;
        if (jump) {
            int half = Math.max(1, slide / 2);
            tl.at(moveAt, () -> piece.moveTo((fx + tx) / 2, floorY + 1.2, (fz + tz) / 2, half));
            tl.at(moveAt + half, () -> piece.moveTo(tx, floorY + HOP, tz, slide - half));
        } else {
            tl.at(moveAt, () -> piece.moveTo(tx, floorY + HOP, tz, slide));
        }
        int down = moveAt + slide;
        tl.at(down, () -> piece.moveTo(tx, floorY, tz, drop));
        return down + drop;
    }

    /** The attacker winds up, strikes, the victim is knocked over and the attacker takes its place. */
    private int strike(Timeline tl, PieceInstance mover, PieceInstance victim, boolean jump, MoveVisual move,
                       double fx, double fz, double tx, double tz) {
        double vx = cx(move.captureSquare()), vz = cz(move.captureSquare());
        double dx = vx - fx, dz = vz - fz;
        double distance = Math.hypot(dx, dz);
        if (distance < 0.01) { dx = layout.forwardX(); dz = layout.forwardZ(); distance = 1; }
        final double ux = dx / distance, uz = dz / distance;

        int liftTicks = ctx.ticks(4);
        tl.at(0, () -> mover.moveTo(fx, floorY + HOP, fz, liftTicks));
        int t = liftTicks;
        double ax = fx, az = fz;
        if (distance > 1.6) {
            ax = vx - ux * 1.1;
            az = vz - uz * 1.1;
            double run = Math.hypot(ax - fx, az - fz);
            int slide = Math.clamp(ctx.ticks((int) Math.round(5 + 3 * run)), 3, 40);
            final double bx = ax, bz = az;
            if (jump) {
                int half = Math.max(1, slide / 2);
                tl.at(t, () -> mover.moveTo((fx + bx) / 2, floorY + 1.2, (fz + bz) / 2, half));
                tl.at(t + half, () -> mover.moveTo(bx, floorY + HOP, bz, slide - half));
            } else {
                tl.at(t, () -> mover.moveTo(bx, floorY + HOP, bz, slide));
            }
            t += slide;
        }
        final double wx = ax - ux * 0.30, wz = az - uz * 0.30;
        int windup = ctx.ticks(3);
        tl.at(t, () -> mover.moveTo(wx, floorY + HOP + 0.12, wz, windup));
        t += windup + ctx.ticks(1);
        final double sx = vx - ux * 0.42, sz = vz - uz * 0.42;
        int strikeTicks = ctx.ticks(2);
        tl.at(t, () -> {
            mover.moveTo(sx, floorY + HOP, sz, strikeTicks);
            sound(Sound.ENTITY_PLAYER_ATTACK_SWEEP, sx, sz, 0.7f, 1.3f);
        });
        t += strikeTicks;
        int impact = t;

        Material debris = ctx.theme().piece(victim.white, PieceModels.Role.BODY);
        tl.at(impact, () -> {
            Location hit = new Location(world, vx, floorY + 0.7, vz);
            world.spawnParticle(Particle.CRIT, hit, 22, 0.2, 0.3, 0.2, 0.35);
            world.spawnParticle(Particle.POOF, hit, 6, 0.15, 0.2, 0.15, 0.02);
            sound(Sound.ENTITY_PLAYER_ATTACK_CRIT, vx, vz, 0.9f, 0.9f);
            victim.moveTo(vx + ux * 0.35, floorY, vz + uz * 0.35, ctx.ticks(6));
        });
        int fallEnd = fall(tl, victim, ux, uz, impact);
        int gone = Math.max(fallEnd, impact + ctx.ticks(6)) + ctx.ticks(4);
        tl.at(gone, () -> {
            Location at = new Location(world, vx + ux * 0.35, floorY + 0.25, vz + uz * 0.35);
            world.spawnParticle(Particle.BLOCK, at, 34, 0.3, 0.2, 0.3, 0.1, debris.createBlockData());
            world.spawnParticle(Particle.POOF, at, 5, 0.2, 0.1, 0.2, 0.02);
            sound(Sound.BLOCK_STONE_BREAK, vx, vz, 0.9f, 1.1f);
            victim.remove();
        });

        int slideIn = impact + ctx.ticks(2);
        int in = ctx.ticks(3);
        tl.at(slideIn, () -> mover.moveTo(tx, floorY + HOP, tz, in));
        int drop = ctx.ticks(3);
        tl.at(slideIn + in, () -> mover.moveTo(tx, floorY, tz, drop));
        int land = slideIn + in + drop;
        tl.at(land, () -> land(tx, tz));
        return Math.max(land, gone);
    }

    /** Knocks a piece over in three steps, away from the direction (ux, uz). Returns the last tick used. */
    private int fall(Timeline tl, PieceInstance piece, double ux, double uz, int start) {
        Vector3f pivot = new Vector3f((float) (ux * piece.baseRadius()), 0f, (float) (uz * piece.baseRadius()));
        int step = ctx.ticks(2);
        float[] angles = {35f, 65f, 90f};
        for (int i = 0; i < angles.length; i++) {
            Quaternionf tilt = new Quaternionf().rotateAxis((float) Math.toRadians(angles[i]), (float) uz, 0f, (float) -ux);
            tl.at(start + i * step, () -> piece.pose(tilt, pivot, 1f, step));
        }
        piece.fallen = true;
        return start + angles.length * step;
    }

    private void land(double x, double z) {
        world.spawnParticle(Particle.POOF, new Location(world, x, floorY + 0.05, z), 3, 0.22, 0.02, 0.22, 0.01);
        sound(Sound.BLOCK_STONE_PLACE, x, z, 0.8f, 1.0f);
    }

    private void sound(Sound sound, double x, double z, float volume, float pitch) {
        if (ctx.sounds()) world.playSound(new Location(world, x, floorY, z), sound, SoundCategory.BLOCKS, volume, pitch);
    }

    // ---- checks and cleanup -------------------------------------------------

    /** Problems found between the game and what is in the world; empty if everything matches. */
    List<String> verify(ChessGame game) {
        List<String> problems = new ArrayList<>();
        int expectedParts = 0;
        for (int index = 0; index < 64; index++) {
            String square = BoardLayout.square(index % 8, index / 8);
            Piece want = game.pieceAt(square);
            PieceInstance have = pieces[index];
            if (want == Piece.NONE) {
                if (have != null) problems.add("Figur auf leerem Feld " + square);
            } else if (have == null || have.piece != want || !have.valid()) {
                problems.add("Figur fehlt oder ist falsch auf " + square);
            } else {
                expectedParts += have.partCount();
                if (Math.abs(have.x() - cx(square)) > 0.05 || Math.abs(have.z() - cz(square)) > 0.05) {
                    problems.add("Figur steht nicht mittig auf " + square);
                }
            }
            if (boxes[index] == null || !boxes[index].isValid()) problems.add("Klickfläche fehlt auf " + square);
        }
        for (Map.Entry<String, List<BlockDisplay>> entry : markers.entrySet()) {
            for (BlockDisplay part : entry.getValue()) if (!part.isValid()) problems.add("Markierung defekt: " + entry.getKey());
        }
        if (!hud.healthy()) problems.add("Oberfläche unvollständig");
        if (animating) problems.add("Animation läuft noch");
        if (!ghosts.isEmpty()) problems.add("Übrig gebliebene Figuren: " + ghosts.size());
        return problems;
    }

    int pieceParts() {
        int count = 0;
        for (PieceInstance piece : pieces) if (piece != null) count += piece.partCount();
        return count;
    }

    void despawn() {
        if (timeline != null) timeline.cancel();
        timeline = null;
        animating = false;
        for (PieceInstance piece : pieces) if (piece != null) piece.remove();
        java.util.Arrays.fill(pieces, null);
        for (Interaction box : boxes) if (box != null) box.remove();
        java.util.Arrays.fill(boxes, null);
        for (List<BlockDisplay> parts : markers.values()) parts.forEach(BlockDisplay::remove);
        markers.clear();
        for (PieceInstance ghost : ghosts) ghost.remove();
        ghosts.clear();
        hud.remove();
    }
}
