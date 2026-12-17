package dev.minechess.render;

import static org.junit.jupiter.api.Assertions.*;

import dev.minechess.render.PieceModels.Detail;
import dev.minechess.render.PieceModels.Part;
import java.util.List;
import org.junit.jupiter.api.Test;

class PieceModelsTest {
    static final List<String> TYPES = List.of("PAWN", "ROOK", "KNIGHT", "BISHOP", "QUEEN", "KING");

    @Test void everyPieceHasPartsAtEveryDetail() {
        for (String type : TYPES) {
            int low = PieceModels.of(type, Detail.LOW).size();
            int medium = PieceModels.of(type, Detail.MEDIUM).size();
            int high = PieceModels.of(type, Detail.HIGH).size();
            assertTrue(low >= 5, type);
            assertTrue(low <= medium && medium <= high, type + ": " + low + "/" + medium + "/" + high);
        }
    }

    @Test void piecesStayInsideTheirSquare() {
        for (String type : TYPES) {
            for (Detail detail : Detail.values()) {
                for (Part part : PieceModels.of(type, detail)) {
                    double yaw = Math.toRadians(part.yaw());
                    double halfX = (Math.abs(part.sx() * Math.cos(yaw)) + Math.abs(part.sz() * Math.sin(yaw))) / 2;
                    double halfZ = (Math.abs(part.sx() * Math.sin(yaw)) + Math.abs(part.sz() * Math.cos(yaw))) / 2;
                    double reach = Math.max(Math.abs(part.x()) + halfX, Math.abs(part.z()) + halfZ);
                    assertTrue(reach <= 0.46, type + " " + detail + " ragt aus dem Feld: " + part + " reach=" + reach);
                    assertTrue(part.y() - part.sy() / 2 >= -0.001, type + " steckt im Boden: " + part);
                    assertTrue(part.sx() > 0 && part.sy() > 0 && part.sz() > 0, type + " leeres Teil: " + part);
                }
            }
        }
    }

    @Test void theHeightsFollowTheChessOrder() {
        float pawn = PieceModels.height("PAWN");
        float rook = PieceModels.height("ROOK");
        float knight = PieceModels.height("KNIGHT");
        float bishop = PieceModels.height("BISHOP");
        float queen = PieceModels.height("QUEEN");
        float king = PieceModels.height("KING");
        assertTrue(pawn < rook && rook < bishop && bishop < queen && queen < king, pawn + " " + rook + " " + bishop + " " + queen + " " + king);
        assertTrue(knight > rook && knight < queen, "Springer " + knight);
        assertTrue(king < 1.6f && pawn > 0.4f);
    }

    @Test void theModelsAreCachedAndImmutable() {
        assertSame(PieceModels.of("QUEEN", Detail.MEDIUM), PieceModels.of("QUEEN", Detail.MEDIUM));
        assertThrows(UnsupportedOperationException.class, () -> PieceModels.of("PAWN", Detail.LOW).clear());
    }

    @Test void aBoardStaysWithinTheEntityBudget() {
        int medium = 16 * PieceModels.of("PAWN", Detail.MEDIUM).size() + 4 * PieceModels.of("ROOK", Detail.MEDIUM).size()
            + 4 * PieceModels.of("KNIGHT", Detail.MEDIUM).size() + 4 * PieceModels.of("BISHOP", Detail.MEDIUM).size()
            + 2 * PieceModels.of("QUEEN", Detail.MEDIUM).size() + 2 * PieceModels.of("KING", Detail.MEDIUM).size();
        assertTrue(medium < 1100, "mittlere Stufe: " + medium);
    }

    @Test void detailNamesAreParsedLeniently() {
        assertEquals(Detail.HIGH, Detail.parse(" High "));
        assertEquals(Detail.LOW, Detail.parse("low"));
        assertEquals(Detail.MEDIUM, Detail.parse("irgendwas"));
        assertEquals(Detail.MEDIUM, Detail.parse(null));
    }
}
