package cn.qingtianxiaoyu.rhythmcmaker.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Client-only read access to RhythMC Net. Minecraft credentials are never involved. */
final class RhythmcAccountOAuth {
    static final URI SITE = URI.create("https://rhythmc-wdev.frkovo.uk");
    static final String CLIENT_ID_PROPERTY = "rhythmc.maker.oauthClientId";
    static final String DEFAULT_CLIENT_ID = "rhythmc-maker";
    static final int FIRST_PORT = 47811, LAST_PORT = 47815;
    private static final String AUTH = "/api/auth/oauth2/";
    private static final String SCOPE = "openid profile offline_access creator:read creator:publish";
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private static final SecureRandom RANDOM = new SecureRandom();

    static final class Problem extends IOException {
        Problem(String message) { super(message); }
    }

    record Profile(long id, String name, String avatarUrl) { }
    record Login(Profile profile, String accessToken, String clientId, long expiresAtNanos) {
        @Override public String toString() { return "RhythmcLogin[account=" + profile.id() + "]"; }
    }

    static Login login(Consumer<URI> browser, BooleanSupplier cancelled) throws IOException, InterruptedException {
        String clientId = System.getProperty(CLIENT_ID_PROPERTY, DEFAULT_CLIENT_ID).strip();
        if (clientId.isBlank()) throw new Problem("未设置 RhythMC OAuth 客户端 ID。");
        String state = random(), verifier = random();
        String redirect, code;
        try (ServerSocket listener = bind()) {
            redirect = redirectUri(listener.getLocalPort());
            if (cancelled.getAsBoolean()) throw new InterruptedException();
            browser.accept(authorizeUri(clientId, redirect, state, challenge(verifier)));
            code = awaitCallback(listener, state, cancelled, Duration.ofMinutes(3));
        }
        if (cancelled.getAsBoolean()) throw new InterruptedException();
        var token = json(HTTP.send(form("token", Map.of("grant_type", "authorization_code", "client_id", clientId,
                "redirect_uri", redirect, "code_verifier", verifier, "code", code)), bounded(65_536)));
        String access = string(token, "access_token");
        if (access.isEmpty() || !access.matches("[A-Za-z0-9._~+/=-]{1,8192}")) throw new Problem("RhythMC 未返回可用的访问令牌。");
        long lifetime = token.has("expires_in") ? token.get("expires_in").getAsLong() : 3600;
        long expires = System.nanoTime() + Duration.ofSeconds(Math.clamp(lifetime, 0, 86_400)).toNanos();
        boolean accepted = false;
        try {
            if (cancelled.getAsBoolean()) throw new InterruptedException();
            var request = request(SITE.resolve("/api/creator/v1/me")).header("Authorization", "Bearer " + access).build();
            Profile profile = profile(json(HTTP.send(request, bounded(65_536))));
            accepted = !cancelled.getAsBoolean();
            if (!accepted) throw new InterruptedException();
            return new Login(profile, access, clientId, expires);
        } finally {
            if (!accepted) revoke(access, clientId);
        }
    }

    static void revoke(Login login) { revoke(login.accessToken(), login.clientId()); }

    private static void revoke(String access, String clientId) {
        // Clearing local state never depends on the server accepting revocation.
        try { HTTP.send(form("revoke", Map.of("client_id", clientId, "token", access, "token_type_hint", "access_token")), bounded(65_536)); }
        catch (IOException | RuntimeException ignored) { }
        catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
    }

    static byte[] avatar(String url) throws IOException, InterruptedException {
        if (url.isEmpty()) return new byte[0];
        URI uri = SITE.resolve(url);
        for (int hop = 0; hop <= 1; hop++) {
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
                    || uri.getPort() != -1 && uri.getPort() != 443) return new byte[0];
            // The public avatar request never carries the account token, even on the original site.
            var response = HTTP.send(request(uri).header("Accept", "image/*").build(), bounded(2 * 1024 * 1024));
            if (response.statusCode() == 200) return response.body();
            String location = response.headers().firstValue("Location").orElse("");
            if (response.statusCode() < 300 || response.statusCode() >= 400 || location.isBlank()) break;
            uri = uri.resolve(location);
        }
        return new byte[0];
    }

    static Profile profile(JsonObject json) throws IOException {
        try {
            long id = Long.parseLong(string(json, "accountId"));
            if (id <= 0) throw new NumberFormatException();
            String name = string(json, "displayName").replaceAll("\\p{Cntrl}", " ").strip();
            return new Profile(id, name.isBlank() ? "RhythMC 玩家" : name, string(json, "avatarUrl"));
        } catch (NumberFormatException ignored) {
            throw new Problem("RhythMC 未返回可用的账户 ID。");
        }
    }

    private static JsonObject json(HttpResponse<byte[]> response) throws IOException {
        JsonObject result;
        try { result = JsonParser.parseString(new String(response.body(), StandardCharsets.UTF_8)).getAsJsonObject(); }
        catch (RuntimeException ignored) { throw new Problem("RhythMC 暂时无法返回账户数据。"); }
        if (response.statusCode() != 200 || result.has("error")) {
            throw new Problem(oauthError(string(result, "error")));
        }
        return result;
    }

    private static String oauthError(String error) {
        return switch (error) {
            case "invalid_client", "unauthorized_client", "invalid_redirect", "invalid_redirect_uri", "invalid_scope" ->
                    "RhythMC 站点尚未授权此 Maker 登录配置，请联系站点管理员。";
            case "access_denied" -> "未授权登录。";
            default -> "RhythMC 登录未完成，请检查网络或重试。";
        };
    }

    private static String string(JsonObject json, String name) {
        var value = json.get(name);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }

    private static HttpRequest.Builder request(URI uri) { return HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(12)); }

    private static HttpRequest form(String endpoint, Map<String, String> fields) {
        return request(SITE.resolve(AUTH + endpoint)).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(fields))).build();
    }

    private static String form(Map<String, String> fields) {
        return fields.entrySet().stream().map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "="
                + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8)).collect(Collectors.joining("&"));
    }

    static URI authorizeUri(String clientId, String redirect, String state, String challenge) {
        return SITE.resolve(AUTH + "authorize?" + form(Map.of("client_id", clientId, "redirect_uri", redirect,
                "response_type", "code", "scope", SCOPE, "state", state, "code_challenge", challenge, "code_challenge_method", "S256")));
    }

    private static String random() {
        byte[] value = new byte[32];
        RANDOM.nextBytes(value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    static String challenge(String verifier) {
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    static String redirectUri(int port) { return "http://127.0.0.1:" + port + "/callback"; }

    private static ServerSocket bind() throws IOException {
        for (int port = FIRST_PORT; port <= LAST_PORT; port++) {
            var socket = new ServerSocket();
            try {
                socket.bind(new InetSocketAddress("127.0.0.1", port), 4);
                return socket;
            } catch (IOException unavailable) { socket.close(); }
        }
        throw new Problem("登录回调端口已被占用，请关闭其他登录窗口后重试。");
    }

    static String awaitCallback(ServerSocket listener, String state, BooleanSupplier cancelled, Duration timeout)
            throws IOException, InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        listener.setSoTimeout(300);
        while (System.nanoTime() - deadline < 0 && !cancelled.getAsBoolean()) {
            Map<String, String> callback;
            try (var socket = listener.accept()) {
                socket.setSoTimeout(400);
                long readDeadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
                var headers = new ByteArrayOutputStream();
                var in = socket.getInputStream();
                int tail = 0;
                while (headers.size() < 8192 && System.nanoTime() - readDeadline < 0) {
                    int b = in.read();
                    if (b < 0) break;
                    headers.write(b);
                    tail = (tail << 8) | b;
                    if (tail == 0x0d0a0d0a) break;
                }
                callback = tail == 0x0d0a0d0a ? callback(headers.toString(StandardCharsets.US_ASCII), listener.getLocalPort(), state) : null;
                String status = callback == null ? "400 Bad Request" : "200 OK";
                byte[] body = (callback == null ? "Invalid callback." : "已收到授权结果，请返回 RhythMC Maker。").getBytes(StandardCharsets.UTF_8);
                var out = socket.getOutputStream();
                out.write(("HTTP/1.1 " + status + "\r\nContent-Type: text/plain; charset=utf-8\r\nCache-Control: no-store\r\n"
                        + "Referrer-Policy: no-referrer\r\nConnection: close\r\nContent-Length: " + body.length + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                out.write(body);
            } catch (SocketTimeoutException ignored) { continue; }
            catch (IOException ignored) { if (!listener.isClosed()) continue; else throw ignored; }
            if (callback == null) continue;
            if (callback.containsKey("error")) throw new Problem(oauthError(callback.get("error")));
            return callback.get("code");
        }
        if (cancelled.getAsBoolean()) throw new InterruptedException();
        throw new Problem("浏览器授权超时，请重试。");
    }

    static Map<String, String> callback(String headers, int port, String state) {
        var lines = headers.split("\r\n");
        var request = lines[0].split(" ");
        if (request.length != 3 || !request[0].equals("GET")) return null;
        String host = null;
        for (int i = 1; i < lines.length; i++) {
            if (!lines[i].regionMatches(true, 0, "Host:", 0, 5)) continue;
            if (host != null) return null;
            host = lines[i].substring(5).strip();
        }
        if (!("127.0.0.1:" + port).equals(host)) return null;
        try {
            URI uri = URI.create(request[1]);
            if (uri.isAbsolute() || uri.getRawAuthority() != null || !"/callback".equals(uri.getRawPath()) || uri.getRawQuery() == null) return null;
            var query = new HashMap<String, String>();
            for (String pair : uri.getRawQuery().split("&")) {
                String[] parts = pair.split("=", 2);
                if (parts.length != 2 || query.putIfAbsent(URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
                        URLDecoder.decode(parts[1], StandardCharsets.UTF_8)) != null) return null;
            }
            if (!MessageDigest.isEqual(state.getBytes(StandardCharsets.US_ASCII), query.getOrDefault("state", "").getBytes(StandardCharsets.UTF_8))) return null;
            boolean code = !query.getOrDefault("code", "").isBlank(), error = !query.getOrDefault("error", "").isBlank();
            return code == error ? null : query;
        } catch (IllegalArgumentException ignored) { return null; }
    }

    private static HttpResponse.BodyHandler<byte[]> bounded(int limit) {
        return info -> new HttpResponse.BodySubscriber<>() {
            private final HttpResponse.BodySubscriber<byte[]> body = HttpResponse.BodySubscribers.ofByteArray();
            private Flow.Subscription subscription;
            private long bytes;
            public CompletionStage<byte[]> getBody() { return body.getBody(); }
            public void onSubscribe(Flow.Subscription value) { subscription = value; body.onSubscribe(value); }
            public void onNext(List<ByteBuffer> items) {
                for (var item : items) bytes += item.remaining();
                if (bytes > limit) {
                    subscription.cancel();
                    body.onError(new Problem("RhythMC 响应超过允许大小。"));
                } else body.onNext(items);
            }
            public void onError(Throwable failure) { body.onError(failure); }
            public void onComplete() { body.onComplete(); }
        };
    }
}
