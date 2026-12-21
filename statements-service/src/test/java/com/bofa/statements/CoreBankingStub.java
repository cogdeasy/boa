package com.bofa.statements;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * In-process stand-in for core-banking with the documented seed users and accounts. Like core-banking on
 * main, it returns any account to any signed-in user, so access control must come from statements-service.
 * Passwords are test-only values.
 */
final class CoreBankingStub implements HttpHandler {

    static final String SERVICE_USER = "svc.payments";
    static final String SERVICE_PASSWORD = "stub-service-password";
    static final String CUSTOMER_PASSWORD = "stub-customer-password";
    static final String TELLER_PASSWORD = "stub-teller-password";

    private static final String API = "/api/v1";

    /** username -> { password, role, cif } */
    private final Map<String, String[]> users = new LinkedHashMap<String, String[]>();
    /** account number -> cif */
    private final Map<String, String> accounts = new LinkedHashMap<String, String>();
    private final List<String> requests = Collections.synchronizedList(new ArrayList<String>());
    private final HttpServer server;

    CoreBankingStub() throws IOException {
        users.put("dana.whitfield", new String[] {CUSTOMER_PASSWORD, "CUSTOMER", "100000001"});
        users.put("marcus.oyelaran", new String[] {CUSTOMER_PASSWORD, "CUSTOMER", "100000002"});
        users.put("teller01", new String[] {TELLER_PASSWORD, "TELLER", null});
        users.put(SERVICE_USER, new String[] {SERVICE_PASSWORD, "OPS", null});
        accounts.put("104000123455", "100000001");
        accounts.put("104000123463", "100000001");
        accounts.put("211000048218", "100000002");
        accounts.put("307000555010", null);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this);
        server.start();
    }

    String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + API;
    }

    /** Raw request lines seen so far, e.g. {@code svc.payments GET /api/v1/accounts/104000123455}. */
    List<String> requests() {
        synchronized (requests) {
            return new ArrayList<String>(requests);
        }
    }

    void reset() {
        requests.clear();
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getRawPath();
        String user = authenticate(exchange.getRequestHeaders().getFirst("Authorization"));
        requests.add(user + " " + exchange.getRequestMethod() + " " + exchange.getRequestURI().toASCIIString());
        if (user == null) {
            respond(exchange, 401, "{\"code\":\"UNAUTHORIZED\"}");
            return;
        }
        String role = users.get(user)[1];
        String cif = users.get(user)[2];
        boolean staff = !"CUSTOMER".equals(role);
        String[] parts = path.substring(API.length() + 1).split("/");

        if (path.equals(API + "/customers/me")) {
            if (staff) {
                respond(exchange, 403, "{\"code\":\"FORBIDDEN\",\"message\":\"Access is denied\"}");
            } else {
                respond(exchange, 200, "{\"cif\":\"" + cif + "\"}");
            }
        } else if (parts.length == 3 && parts[0].equals("customers") && parts[2].equals("accounts")) {
            if (!staff && !parts[1].equals(cif)) {
                respond(exchange, 403, "{\"code\":\"FORBIDDEN\"}");
                return;
            }
            StringBuilder json = new StringBuilder("[");
            for (Map.Entry<String, String> a : accounts.entrySet()) {
                if (parts[1].equals(a.getValue())) {
                    json.append(json.length() > 1 ? "," : "").append(account(a.getKey()));
                }
            }
            respond(exchange, 200, json.append("]").toString());
        } else if (parts.length == 2 && parts[0].equals("accounts") && accounts.containsKey(parts[1])) {
            respond(exchange, 200, account(parts[1]));
        } else if (parts.length == 3 && parts[0].equals("accounts") && parts[2].equals("transactions")
                && accounts.containsKey(parts[1])) {
            respond(exchange, 200, "{\"content\":[{\"postedOn\":\"2026-10-05\",\"amount\":\"-25.00\","
                    + "\"runningBalance\":\"975.00\",\"description\":\"POS PURCHASE\"}],\"total\":1}");
        } else {
            respond(exchange, 404, "{\"code\":\"NOT_FOUND\"}");
        }
    }

    private String account(String number) {
        String cif = accounts.get(number);
        return "{\"accountNumber\":\"" + number + "\",\"cif\":" + (cif == null ? "null" : "\"" + cif + "\"")
                + ",\"maskedNumber\":\"********" + number.substring(8) + "\",\"nickname\":\"Checking\","
                + "\"ledgerBalance\":\"1000.00\"}";
    }

    private String authenticate(String header) {
        if (header == null || !header.startsWith("Basic ")) {
            return null;
        }
        String[] pair = new String(Base64.getDecoder().decode(header.substring(6)), StandardCharsets.UTF_8)
                .split(":", 2);
        String[] user = users.get(pair[0]);
        return user != null && pair.length == 2 && user[0].equals(pair[1]) ? pair[0] : null;
    }

    private static void respond(HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
