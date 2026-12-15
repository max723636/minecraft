package dev.minechess.chesscom;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Pattern;

/** Read-only access to Chess.com's public data API. All calls block, so keep them off the main thread. */
public final class ChessComClient {
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]{3,25}");
    private static final String BASE = "https://api.chess.com/pub/player/";

    /** The account does not exist. */
    public static final class NotFoundException extends IOException {
        public NotFoundException(String name) { super("Chess.com-Konto nicht gefunden: " + name); }
    }

    /** location is what the player typed into the profile; empty if unset. */
    public record Profile(String username, String location) {}

    /** A rating is null if the player has none in that mode. */
    public record Ratings(Integer rapid, Integer blitz, Integer bullet, Integer daily) {
        public String describe() {
            StringBuilder text = new StringBuilder();
            add(text, "Rapid", rapid);
            add(text, "Blitz", blitz);
            add(text, "Bullet", bullet);
            add(text, "Daily", daily);
            return text.length() == 0 ? "keine Wertung" : text.toString();
        }

        private static void add(StringBuilder text, String label, Integer rating) {
            if (rating == null) return;
            if (text.length() > 0) text.append(" · ");
            text.append(label).append(' ').append(rating);
        }
    }

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public static boolean validName(String name) { return name != null && NAME.matcher(name).matches(); }

    public Profile fetchProfile(String name) throws IOException {
        return parseProfile(get(name, ""));
    }

    public Ratings fetchRatings(String name) throws IOException {
        return parseRatings(get(name, "/stats"));
    }

    private String get(String name, String suffix) throws IOException {
        if (!validName(name)) throw new IOException("Ungültiger Benutzername.");
        HttpRequest request = HttpRequest.newBuilder(URI.create(BASE + name.toLowerCase(Locale.ROOT) + suffix))
            .timeout(Duration.ofSeconds(8))
            .header("User-Agent", "MineChess (Minecraft plugin)")
            .header("Accept", "application/json")
            .GET().build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 404) throw new NotFoundException(name);
            if (response.statusCode() != 200) throw new IOException("Chess.com antwortet mit Status " + response.statusCode());
            return response.body();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Unterbrochen.", ex);
        }
    }

    public static Profile parseProfile(String json) throws IOException {
        JsonObject object = object(json);
        String username = text(object, "username");
        if (username.isEmpty()) throw new IOException("Unerwartete Antwort von Chess.com.");
        return new Profile(username, text(object, "location"));
    }

    public static Ratings parseRatings(String json) throws IOException {
        JsonObject object = object(json);
        return new Ratings(rating(object, "chess_rapid"), rating(object, "chess_blitz"),
            rating(object, "chess_bullet"), rating(object, "chess_daily"));
    }

    private static JsonObject object(String json) throws IOException {
        try {
            JsonElement element = JsonParser.parseString(json);
            if (element.isJsonObject()) return element.getAsJsonObject();
        } catch (RuntimeException ex) {
            throw new IOException("Unlesbare Antwort von Chess.com.", ex);
        }
        throw new IOException("Unerwartete Antwort von Chess.com.");
    }

    private static String text(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element == null || !element.isJsonPrimitive() ? "" : element.getAsString();
    }

    private static Integer rating(JsonObject stats, String mode) {
        JsonElement section = stats.get(mode);
        if (section == null || !section.isJsonObject()) return null;
        JsonElement last = section.getAsJsonObject().get("last");
        if (last == null || !last.isJsonObject()) return null;
        JsonElement rating = last.getAsJsonObject().get("rating");
        return rating == null || !rating.isJsonPrimitive() ? null : rating.getAsInt();
    }
}
