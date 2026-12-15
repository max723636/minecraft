package dev.minechess.chesscom;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import org.junit.jupiter.api.Test;

class ChessComClientTest {
    @Test void parsesAProfile() throws IOException {
        var profile = ChessComClient.parseProfile(
            "{\"username\":\"Example_Player\",\"location\":\"Berlin MC-ABC234\",\"followers\":3}");
        assertEquals("Example_Player", profile.username());
        assertTrue(profile.location().contains("MC-ABC234"));
    }

    @Test void aMissingLocationIsEmpty() throws IOException {
        assertEquals("", ChessComClient.parseProfile("{\"username\":\"abc\"}").location());
    }

    @Test void parsesRatingsAndLeavesMissingModesOut() throws IOException {
        var ratings = ChessComClient.parseRatings(
            "{\"chess_daily\":{\"last\":{\"rating\":1411,\"rd\":50}},\"chess_rapid\":{\"last\":{\"rating\":1500}},"
            + "\"chess_bullet\":{\"record\":{}},\"tactics\":{}}");
        assertEquals(1500, ratings.rapid());
        assertEquals(1411, ratings.daily());
        assertNull(ratings.blitz());
        assertNull(ratings.bullet());
        assertEquals("Rapid 1500 · Daily 1411", ratings.describe());
        assertEquals("keine Wertung", ChessComClient.parseRatings("{}").describe());
    }

    @Test void rejectsGarbage() {
        assertThrows(IOException.class, () -> ChessComClient.parseProfile("not json"));
        assertThrows(IOException.class, () -> ChessComClient.parseProfile("[]"));
        assertThrows(IOException.class, () -> ChessComClient.parseProfile("{\"code\":0}"));
    }

    @Test void onlyPlausibleNamesPassTheCheck() {
        assertTrue(ChessComClient.validName("magnus_carlsen"));
        assertTrue(ChessComClient.validName("A-b_9"));
        assertFalse(ChessComClient.validName("ab"));
        assertFalse(ChessComClient.validName("../etc/passwd"));
        assertFalse(ChessComClient.validName("name with space"));
        assertFalse(ChessComClient.validName(null));
    }
}
