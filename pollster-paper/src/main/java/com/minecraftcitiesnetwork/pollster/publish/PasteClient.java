package com.minecraftcitiesnetwork.pollster.publish;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.minecraftcitiesnetwork.pollster.Failures;
import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import java.util.zip.GZIPOutputStream;

/** Uploads a snapshot to a bytebin-compatible paste service without blocking the caller. */
public final class PasteClient {

    /** The service the viewer reads from when a link does not name another. */
    public static final String DEFAULT_PASTE_URL = "https://api.pastes.dev";

    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_-]+");

    private final HttpClient http;
    private final Executor network;
    private final ObjectMapper mapper = new ObjectMapper();

    public PasteClient(@NotNull HttpClient http, @NotNull Executor network) {
        this.http = http;
        this.network = network;
    }

    /**
     * Never throws and never blocks: every failure becomes a {@link PublishResult.Failed} that
     * completes on the network executor.
     */
    public @NotNull CompletableFuture<PublishResult> upload(byte[] json, @NotNull URI pasteUrl,
                                                            @NotNull URI viewerUrl, @NotNull Duration timeout) {
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(URI.create(trimSlash(pasteUrl.toString()) + "/post"))
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .header("Content-Encoding", "gzip")
                    .header("User-Agent", "Pollster")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(gzip(json)))
                    .build();
        } catch (IOException | IllegalArgumentException e) {
            return CompletableFuture.supplyAsync(() -> new PublishResult.Failed(describe(e)), this.network);
        }
        // HttpRequest.timeout only covers the wait for headers; orTimeout also bounds a stalled body.
        return this.http.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .orTimeout(timeout.toMillis() + 500, TimeUnit.MILLISECONDS)
                .handleAsync((response, error) -> {
                    if (error != null) {
                        return new PublishResult.Failed(describe(error));
                    }
                    return interpret(response, pasteUrl, viewerUrl);
                }, this.network);
    }

    private PublishResult interpret(HttpResponse<String> response, URI pasteUrl, URI viewerUrl) {
        int status = response.statusCode();
        if (status < 200 || status > 299) {
            return new PublishResult.Failed("The paste service answered HTTP " + status);
        }
        String key = response.headers().firstValue("Location").map(PasteClient::lastSegment).orElse("");
        if (key.isBlank()) {
            try {
                JsonNode body = this.mapper.readTree(response.body());
                key = body != null && body.hasNonNull("key") ? body.get("key").asText() : "";
            } catch (IOException e) {
                key = "";
            }
        }
        if (key.isBlank()) {
            return new PublishResult.Failed("The paste service did not return a key");
        }
        // The key goes into a link an admin will click, and the viewer only accepts these characters.
        if (!KEY.matcher(key).matches()) {
            return new PublishResult.Failed("The paste service returned a key that is not valid");
        }
        return new PublishResult.Published(link(viewerUrl, pasteUrl, key));
    }

    /**
     * The viewer link for a paste. It names the paste service in {@code ?paste=}, so a viewer built
     * to read from another service still looks where the paste is.
     */
    static URI link(URI viewerUrl, URI pasteUrl, String key) {
        String viewer = trimSlash(viewerUrl.toString()) + "/";
        String paste = URLEncoder.encode(trimSlash(pasteUrl.toString()), StandardCharsets.UTF_8);
        return URI.create(viewer + "?paste=" + paste + "#" + key);
    }

    private static String lastSegment(String location) {
        String trimmed = trimSlash(location.trim());
        return trimmed.substring(trimmed.lastIndexOf('/') + 1);
    }

    private static String trimSlash(String url) {
        String result = url;
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private static byte[] gzip(byte[] json) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(buffer)) {
            out.write(json);
        }
        return buffer.toByteArray();
    }

    private static String describe(Throwable error) {
        Throwable cause = Failures.cause(error);
        if (cause instanceof HttpTimeoutException || cause instanceof TimeoutException) {
            return "The paste service timed out";
        }
        return Failures.describe(cause);
    }
}
