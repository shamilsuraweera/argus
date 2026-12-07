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
 * Roughly 1 in 10 transactions comes from one of 3 seeded fraud rings.
 */
public class Simulator {
    private static final String API_KEY = System.getenv().getOrDefault("ARGUS_INGEST_KEY", "");


    private static final List<String> COUNTRIES = List.of("LK", "IN", "GB", "US", "SG", "AE");
    private static final List<String> RISKY = List.of("KP", "IR", "SY");
    private static final int RINGS = 3;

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

    /** Ordinary customer: mostly uses their own device, occasionally a different one. */
    private static String normal(Random rnd) {
        int account = 1 + rnd.nextInt(500);
        String device = rnd.nextInt(30) == 0 ? "DEV-" + (1000 + rnd.nextInt(5000)) : "DEV-" + account;
        return json("ACC-" + account, "ACC-" + (1 + rnd.nextInt(500)),
                5 + rnd.nextInt(2000), COUNTRIES.get(rnd.nextInt(COUNTRIES.size())), device);
    }

    /**
     * Fraud ring: 4 accounts per ring share one device; accounts 1 to 3 pass money round in a loop
     * (1 to 2 to 3 to 1), and account 4 pays out to an ordinary account.
     */
    private static String fraud(Random rnd) {
        int ring = 1 + rnd.nextInt(RINGS);
        int member = 1 + rnd.nextInt(4);
        String account = "ACC-R" + ring + "-" + member;
        String counterparty = member < 4 ? "ACC-R" + ring + "-" + (member % 3 + 1) : "ACC-" + (1 + rnd.nextInt(500));
        String country = rnd.nextBoolean() ? RISKY.get(rnd.nextInt(RISKY.size())) : "LK";
        return json(account, counterparty, 10_000 + rnd.nextInt(40_000), country, "DEV-RING-" + ring);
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
                    .header("X-Api-Key", API_KEY)
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();
            var res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() == 401) {
                System.err.println("The API rejected the ingest key. Set ARGUS_INGEST_KEY to the same value the API runs with.");
                System.exit(1);
            }
            if (res.body().contains("\"level\":\"HIGH\"")) System.out.println("HIGH  " + res.body());
        } catch (Exception e) {
            System.err.println("send failed: " + e.getMessage());
        }
    }
}
