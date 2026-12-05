package cn.qingtianxiaoyu.rhythmcmaker.client;

import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;

public final class RhythmcAccountRegression {
    public static void main(String[] args) throws Exception {
        pkceAndScopes();
        loopbackIgnoresUnrelatedRequests();
        profileAndAvatar();
        titleLayout();
        System.out.println("Rhythmc account regression passed");
    }

    private static void pkceAndScopes() {
        String challenge = RhythmcAccountOAuth.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk");
        require(challenge.equals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"), "wrong PKCE S256 challenge");
        var uri = RhythmcAccountOAuth.authorizeUri("maker-test", RhythmcAccountOAuth.redirectUri(47811), "test-state", challenge);
        String query = URLDecoder.decode(uri.getRawQuery(), StandardCharsets.UTF_8);
        require(uri.getScheme().equals("https") && uri.getHost().equals(RhythmcAccountOAuth.SITE.getHost()), "wrong authorization origin");
        String scopes = java.util.Arrays.stream(query.split("&")).filter(part -> part.startsWith("scope="))
                .findFirst().orElseThrow().substring("scope=".length());
        require(java.util.Set.of(scopes.split(" ")).equals(java.util.Set.of("openid", "profile", "offline_access", "creator:read", "creator:publish")),
                "login must request the exact Maker permissions");
        require(!query.contains("client_secret"), "login must remain a public client");
    }

    private static void loopbackIgnoresUnrelatedRequests() throws Exception {
        try (var server = new ServerSocket()) {
            server.bind(new InetSocketAddress("127.0.0.1", 0));
            int port = server.getLocalPort();
            var task = new FutureTask<>(() -> RhythmcAccountOAuth.awaitCallback(server, "valid-state", () -> false, Duration.ofSeconds(5)));
            Thread.startVirtualThread(task);
            require(request(port, "evil.invalid", "/callback?code=forged&state=valid-state").startsWith("HTTP/1.1 400"), "wrong host accepted");
            require(request(port, "127.0.0.1:" + port, "/callback?code=forged&state=wrong").startsWith("HTTP/1.1 400"), "wrong state accepted");
            require(request(port, "127.0.0.1:" + port, "/callback?code=forged&state=valid-state&state=valid-state").startsWith("HTTP/1.1 400"), "duplicate fields accepted");
            String response = request(port, "127.0.0.1:" + port, "/callback?state=valid-state&code=test-code");
            require(response.startsWith("HTTP/1.1 200") && response.contains("Cache-Control: no-store") && !response.contains("test-code"), "callback leaked its authorization code");
            require(task.get(2, TimeUnit.SECONDS).equals("test-code"), "valid authorization was not delivered");
        }
        try (var server = new ServerSocket()) {
            server.bind(new InetSocketAddress("127.0.0.1", 0));
            try {
                RhythmcAccountOAuth.awaitCallback(server, "state", () -> true, Duration.ofMinutes(3));
                throw new AssertionError("cancelled login remained active");
            } catch (InterruptedException expected) { }
        }
    }

    private static String request(int port, String host, String path) throws Exception {
        try (var socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(2000);
            socket.getOutputStream().write(("GET " + path + " HTTP/1.1\r\nHost: " + host + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void profileAndAvatar() throws Exception {
        var profile = RhythmcAccountOAuth.profile(JsonParser.parseString("""
                {"accountId":82505401,"displayName":"谱师","avatarUrl":"/avatar.png"}
                """).getAsJsonObject());
        require(profile.id() == 82505401 && profile.name().equals("谱师"), "wrong account data");
        require(AboutScreen.avatarInitial(profile.name()).equals("谱"), "Chinese initial was lost");
        require(AboutScreen.avatarInitial("qingtian").equals("Q"), "Latin initial was lost");
        require(RhythmcAccountUi.readAvatar(new byte[32]) == null, "invalid avatar was accepted");
        var image = new BufferedImage(16, 18, BufferedImage.TYPE_INT_ARGB);
        var buffer = new ByteArrayOutputStream();
        ImageIO.write(image, "png", buffer);
        require(RhythmcAccountUi.readAvatar(buffer.toByteArray()).getHeight() == 18, "valid avatar not decoded");
    }

    private static void titleLayout() {
        var normal = RhythmcAccountUi.bounds(480, 270, 364, 115);
        require(normal.x() > 364 && normal.width() > 45 && normal.height() > 80 && normal.x() + normal.width() < 480,
                "title card must fit on the right without touching the primary menu");
        var narrow = RhythmcAccountUi.bounds(320, 180, 284, 93);
        require(narrow.y() + narrow.height() < 93 && narrow.x() + narrow.width() <= 320,
                "narrow window must keep an accessible account button outside the main menu");
    }

    private static void require(boolean passed, String problem) {
        if (!passed) throw new AssertionError(problem);
    }
}
