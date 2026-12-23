package dev.biosplice.identity;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public final class MojangProfileResolver {
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[A-Za-z0-9_]{3,16}$");
    private static final long CACHE_TTL_MS = 10L * 60L * 1000L;
    private static final int MAX_URL_LENGTH = 1024;
    private static final String USER_AGENT = "BioSplice-Identity/1.0";

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private static final dev.biosplice.util.BoundedResourceCache<String, CachedProfile> CACHE =
            new dev.biosplice.util.BoundedResourceCache<>(256, dev.biosplice.util.CacheScope.SERVER_LIFECYCLE, dev.biosplice.util.BoundedResourceCache.noOpDisposer());

    private MojangProfileResolver() {}

    public record ProfileLookup(String compactUuid, String canonicalName) {}

    public record TextureData(String skinUrl, boolean slim) {}

    public record ResolvedSkin(String canonicalName, String compactUuid, String skinUrl, boolean slim) {}

    private record CachedProfile(ResolvedSkin skin, long expiresAtMs) {}

    public static boolean isValidUsername(String username) {
        return username instanceof String && USERNAME_PATTERN.matcher(username.trim()).matches();
    }

    public static String validateSkinUrl(String rawUrl) {
        if (rawUrl.isBlank()) {
            throw new IllegalArgumentException("Skin URL cannot be empty.");
        }
        String trimmed = rawUrl.trim();
        if (trimmed.length() > MAX_URL_LENGTH) {
            throw new IllegalArgumentException("Skin URL is too long (max 1024 characters).");
        }
        URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Malformed skin URL.");
        }
        if (!(uri.getScheme() instanceof String scheme) || (!scheme.equalsIgnoreCase("https") && !scheme.equalsIgnoreCase("http"))) {
            throw new IllegalArgumentException("Skin URL must start with https:// or http://.");
        }
        if (uri.getUserInfo() instanceof String) {
            throw new IllegalArgumentException("Skin URL must not contain credentials.");
        }
        String host = uri.getHost();
        if (!(host instanceof String) || host.isBlank()) {
            throw new IllegalArgumentException("Skin URL must include a valid host.");
        }
        String lowerHost = host.toLowerCase(Locale.ROOT);
        if (isDisallowedHost(lowerHost)) {
            throw new IllegalArgumentException("Local or private network URLs are not allowed.");
        }
        return uri.toASCIIString();
    }

    public static byte[] downloadValidatedSkinBytes(String rawUrl, int maxBytes) throws Exception {
        String currentUrl = validateSkinUrl(rawUrl);
        for (int hop = 0; hop <= 2; hop++) {
            URI uri = URI.create(currentUrl);
            verifyPublicDns(uri.getHost());
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(uri)
                    .timeout(Duration.ofSeconds(10))
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "image/png")
                    .GET()
                    .build();
            HttpResponse<InputStream> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
            int status = resp.statusCode();
            if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                try (InputStream ignored = resp.body()) {
                }
                String loc = resp.headers().firstValue("Location").orElse("");
                if (loc.isBlank() || hop == 2) {
                    throw new IllegalStateException("Too many or invalid redirects");
                }
                URI nextUri = uri.resolve(loc.trim());
                currentUrl = validateSkinUrl(nextUri.toASCIIString());
                continue;
            }
            if (status != 200) {
                try (InputStream ignored = resp.body()) {
                }
                throw new IllegalStateException("HTTP " + status);
            }
            try (InputStream in = resp.body()) {
                return in.readNBytes(maxBytes + 1);
            }
        }
        throw new IllegalStateException("Too many redirects");
    }

    private static void verifyPublicDns(String host) throws Exception {
        InetAddress[] addrs = InetAddress.getAllByName(host);
        if (addrs.length == 0) {
            throw new IllegalArgumentException("Could not resolve host");
        }
        for (InetAddress addr : addrs) {
            if (addr.isAnyLocalAddress()
                    || addr.isLoopbackAddress()
                    || addr.isLinkLocalAddress()
                    || addr.isSiteLocalAddress()
                    || addr.isMulticastAddress()) {
                throw new IllegalArgumentException("Private or local network address blocked");
            }
            if (addr instanceof Inet4Address) {
                byte[] b = addr.getAddress();
                int b0 = b[0] & 0xFF;
                int b1 = b[1] & 0xFF;
                if (b0 == 100 && (b1 >= 64 && b1 <= 127)) {
                    throw new IllegalArgumentException("Private carrier-grade NAT address blocked");
                }
            }
        }
    }

    private static boolean isDisallowedHost(String host) {
        if (host.equals("localhost")
                || host.endsWith(".localhost")
                || host.endsWith(".local")
                || host.equals("::1")
                || host.equals("[::1]")
                || host.startsWith("127.")
                || host.startsWith("10.")
                || host.startsWith("0.")
                || host.startsWith("169.254.")
                || host.startsWith("192.168.")
                || host.startsWith("[fc")
                || host.startsWith("[fd")
                || host.startsWith("[fe80")
                || host.startsWith("fc")
                || host.startsWith("fd")
                || host.startsWith("fe80:")) {
            return true;
        }
        if (host.startsWith("172.")) {
            String[] parts = host.split("\\.");
            if (parts.length >= 2) {
                try {
                    int second = Integer.parseInt(parts[1]);
                    if (second >= 16 && second <= 31) {
                        return true;
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return false;
    }

    public static ProfileLookup parseProfileLookup(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        if (!root.has("id") || !root.has("name")) {
            throw new IllegalArgumentException("Invalid Mojang profile response.");
        }
        String id = root.get("id").getAsString().trim();
        String name = root.get("name").getAsString().trim();
        if (id.isEmpty() || name.isEmpty()) {
            throw new IllegalArgumentException("Empty Mojang profile fields.");
        }
        return new ProfileLookup(id, name);
    }

    public static TextureData parseTexturesFromSessionJson(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        if (!root.has("properties") || !root.get("properties").isJsonArray()) {
            throw new IllegalArgumentException("No texture properties found for player.");
        }
        JsonArray properties = root.getAsJsonArray("properties");
        for (JsonElement elem : properties) {
            if (!elem.isJsonObject()) {
                continue;
            }
            JsonObject prop = elem.getAsJsonObject();
            if (!prop.has("name") || !"textures".equals(prop.get("name").getAsString())) {
                continue;
            }
            if (!prop.has("value")) {
                continue;
            }
            String b64 = prop.get("value").getAsString();
            byte[] decoded = Base64.getDecoder().decode(b64);
            String payloadJson = new String(decoded, StandardCharsets.UTF_8);
            JsonObject payloadObj = JsonParser.parseString(payloadJson).getAsJsonObject();
            if (!payloadObj.has("textures") || !payloadObj.get("textures").isJsonObject()) {
                throw new IllegalArgumentException("Player profile has no textures block.");
            }
            JsonObject textures = payloadObj.getAsJsonObject("textures");
            if (!textures.has("SKIN") || !textures.get("SKIN").isJsonObject()) {
                throw new IllegalArgumentException("Player has no custom skin uploaded.");
            }
            JsonObject skinObj = textures.getAsJsonObject("SKIN");
            if (!skinObj.has("url")) {
                throw new IllegalArgumentException("Skin entry is missing texture URL.");
            }
            String skinUrl = skinObj.get("url").getAsString().trim();
            if (skinUrl.startsWith("http://textures.minecraft.net/")) {
                skinUrl = "https://" + skinUrl.substring("http://".length());
            }
            boolean slim = false;
            if (skinObj.has("metadata") && skinObj.get("metadata").isJsonObject()) {
                JsonObject meta = skinObj.getAsJsonObject("metadata");
                if (meta.has("model") && "slim".equalsIgnoreCase(meta.get("model").getAsString())) {
                    slim = true;
                }
            }
            return new TextureData(validateSkinUrl(skinUrl), slim);
        }
        throw new IllegalArgumentException("Player profile does not contain a textures property.");
    }

    public static CompletableFuture<ResolvedSkin> resolveByUsernameAsync(String rawUsername) {
        if (!isValidUsername(rawUsername)) {
            return CompletableFuture.failedFuture(
                    new IllegalArgumentException("Invalid Minecraft username (3-16 letters, numbers, or underscores).")
            );
        }
        String cleanName = rawUsername.trim();
        String cacheKey = cleanName.toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        if (CACHE.lookup(cacheKey) instanceof dev.biosplice.util.BoundedResourceCache.Lookup.Hit<CachedProfile>(CachedProfile cached)
                && cached.expiresAtMs() > now) {
            return CompletableFuture.completedFuture(cached.skin());
        }

        String encodedName = URLEncoder.encode(cleanName, StandardCharsets.UTF_8);
        HttpRequest uuidReq = HttpRequest.newBuilder()
                .uri(URI.create("https://api.mojang.com/users/profiles/minecraft/" + encodedName))
                .timeout(Duration.ofSeconds(10))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .GET()
                .build();

        return HTTP.sendAsync(uuidReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenCompose(uuidResp -> {
                    int status = uuidResp.statusCode();
                    if (status == 204 || status == 404) {
                        return CompletableFuture.failedFuture(
                                new IllegalArgumentException("Player '" + cleanName + "' was not found on Mojang.")
                        );
                    }
                    if (status != 200) {
                        return CompletableFuture.failedFuture(
                                new IllegalStateException("Mojang lookup failed (HTTP " + status + ").")
                        );
                    }
                    ProfileLookup lookup;
                    try {
                        lookup = parseProfileLookup(uuidResp.body());
                    } catch (RuntimeException ex) {
                        return CompletableFuture.failedFuture(ex);
                    }

                    HttpRequest sessionReq = HttpRequest.newBuilder()
                            .uri(URI.create("https://sessionserver.mojang.com/session/minecraft/profile/" + lookup.compactUuid()))
                            .timeout(Duration.ofSeconds(10))
                            .header("User-Agent", USER_AGENT)
                            .header("Accept", "application/json")
                            .GET()
                            .build();

                    return HTTP.sendAsync(sessionReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                            .thenApply(sessionResp -> {
                                if (sessionResp.statusCode() != 200) {
                                    throw new IllegalStateException("Mojang session server failed (HTTP " + sessionResp.statusCode() + ").");
                                }
                                TextureData tex = parseTexturesFromSessionJson(sessionResp.body());
                                ResolvedSkin resolved = new ResolvedSkin(
                                        lookup.canonicalName(),
                                        lookup.compactUuid(),
                                        tex.skinUrl(),
                                        tex.slim()
                                );
                                CACHE.put(cacheKey, new CachedProfile(resolved, System.currentTimeMillis() + CACHE_TTL_MS));
                                CACHE.put(lookup.canonicalName().toLowerCase(Locale.ROOT), new CachedProfile(resolved, System.currentTimeMillis() + CACHE_TTL_MS));
                                return resolved;
                            });
                });
    }
}
