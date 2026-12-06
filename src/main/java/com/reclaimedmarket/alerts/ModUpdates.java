package com.reclaimedmarket.alerts;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.function.Consumer;
import java.util.regex.Pattern;

final class ModUpdates {
    private static final URI RELEASES = URI.create(
            "https://api.github.com/repos/ReclaimedFlips/reclaimed-flip-mod/releases?per_page=10");
    private static final Duration CHECK_INTERVAL = Duration.ofMinutes(30);
    private static final Pattern VERSION = Pattern.compile("v?([0-9]{1,9})\\.([0-9]{1,9})\\.([0-9]{1,9})");

    record Version(int major, int minor, int patch) implements Comparable<Version> {
        static Version parse(String text) {
            var matcher = VERSION.matcher(text);
            if (!matcher.matches()) return null;
            return new Version(Integer.parseInt(matcher.group(1)),
                    Integer.parseInt(matcher.group(2)), Integer.parseInt(matcher.group(3)));
        }

        @Override
        public int compareTo(Version other) {
            int result = Integer.compare(major, other.major);
            if (result == 0) result = Integer.compare(minor, other.minor);
            if (result == 0) result = Integer.compare(patch, other.patch);
            return result;
        }

        @Override
        public String toString() { return major + "." + minor + "." + patch; }
    }

    private final Version installed;
    private ClientPacketListener connection;
    private Version latest;
    private Version announced;
    private long nextCheck;

    ModUpdates(String installed) {
        this.installed = Version.parse(installed);
    }

    void tick(Minecraft client, Consumer<String> notice) {
        ClientPacketListener currentConnection = client.getConnection();
        if (connection != currentConnection) {
            connection = currentConnection;
            announced = null;
        }
        if (installed == null || connection == null || client.player == null || !ItemTips.onHypixel()) return;
        if (latest != null && latest.compareTo(installed) > 0
                && (announced == null || latest.compareTo(announced) > 0)) {
            announced = latest;
            notice.accept(latest.toString());
        }

        long now = System.nanoTime();
        if (nextCheck != 0 && now - nextCheck < 0) return;
        nextCheck = now + CHECK_INTERVAL.toNanos();
        HttpRequest request = HttpRequest.newBuilder(RELEASES)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "ReclaimedFlipMod")
                .timeout(Duration.ofSeconds(8))
                .build();
        AlertsCore.HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> response.statusCode() == 200 ? availableRelease(response.body()) : null)
                .thenAccept(version -> {
                    if (version != null) client.execute(() -> latest = version);
                })
                .exceptionally(error -> null);
    }

    static Version availableRelease(String response) {
        JsonElement payload = JsonParser.parseString(response);
        if (!payload.isJsonArray()) return null;
        Version result = null;
        for (JsonElement item : payload.getAsJsonArray()) {
            if (!(item instanceof JsonObject release) || !release.has("tag_name")
                    || !release.get("tag_name").isJsonPrimitive()
                    || !release.has("assets") || !release.get("assets").isJsonArray()) continue;
            if (release.has("draft") && release.get("draft").getAsBoolean()) continue;
            Version candidate = Version.parse(release.get("tag_name").getAsString());
            if (candidate == null || (result != null && candidate.compareTo(result) <= 0)) continue;

            // Reclaimed Flip publishes its installable JARs as GitHub prereleases as well.
            String jarName = "reclaimedmarketalerts-" + candidate + ".jar";
            for (JsonElement entry : release.getAsJsonArray("assets")) {
                if (entry instanceof JsonObject asset && asset.has("name") && asset.get("name").isJsonPrimitive()
                        && jarName.equals(asset.get("name").getAsString())
                        && asset.has("state") && asset.get("state").isJsonPrimitive()
                        && "uploaded".equals(asset.get("state").getAsString())) {
                    result = candidate;
                    break;
                }
            }
        }
        return result;
    }
}
