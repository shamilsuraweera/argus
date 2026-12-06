package lk.argus.simulator;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Executors;

/**
 * Streams synthetic transactions to the Argus API.
 * Usage: Simulator [baseUrl] [count]   (defaults: http://localhost:8090, 200)
 * Roughly 1 in 10 transactions is an injected fraud pattern.
 */
public class Simulator {

    private static final List<String> COUNTRIES = List.of("LK", "IN", "GB", "US", "SG", "AE");
    private static final List<String> RISKY = List.of("KP", "IR", "SY");

    public static void main(String[] args) throws Exception {
        String base = args.length > 0 ? args[0] : "http://localhost:8090";
        int count = args.length > 1 ? Integer.parseInt(args[1]) : 200;
        Random rnd = new Random();
        HttpClient http = HttpClient.newHttpClient();

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < count; i++) {
                String json = rnd.nextInt(10) == 0 ? fraud(rnd) : normal(rnd);
                executor.submit(() -> send(http, base, json));
                Thread.sleep(20);
            }
        }
        System.out.println("Sent " + count + " transactions to " + base);
    }

    private static String normal(Random rnd) {
        return json("ACC-" + (1 + rnd.nextInt(500)), "ACC-" + (1 + rnd.nextInt(500)),
                5 + rnd.nextInt(2000), COUNTRIES.get(rnd.nextInt(COUNTRIES.size())), "DEV-" + rnd.nextInt(800));
    }

    private static String fraud(Random rnd) {
        String country = rnd.nextBoolean() ? RISKY.get(rnd.nextInt(RISKY.size())) : "LK";
        return json("ACC-MULE-" + (1 + rnd.nextInt(5)), "ACC-" + (1 + rnd.nextInt(500)),
                10_000 + rnd.nextInt(40_000), country, "DEV-SHARED-1");
    }

    private static String json(String account, String counterparty, int amount, String country, String device) {
        return """
                {"accountId":"%s","counterpartyId":"%s","amount":%d,"currency":"USD","country":"%s","deviceId":"%s"}"""
                .formatted(account, counterparty, amount, country, device);
    }

    private static void send(HttpClient http, String base, String json) {
        try {
            var req = HttpRequest.newBuilder(URI.create(base + "/api/transactions"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();
            var res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.body().contains("\"level\":\"HIGH\"")) System.out.println("HIGH  " + res.body());
        } catch (Exception e) {
            System.err.println("send failed: " + e.getMessage());
        }
    }
}
