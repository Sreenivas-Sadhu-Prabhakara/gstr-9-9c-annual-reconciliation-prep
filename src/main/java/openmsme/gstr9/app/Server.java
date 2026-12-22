package openmsme.gstr9.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import openmsme.gstr9.domain.Book;
import openmsme.gstr9.domain.CsvImport;
import openmsme.gstr9.domain.FinancialYear;
import openmsme.gstr9.domain.Input;
import openmsme.gstr9.domain.Line;
import openmsme.gstr9.domain.Money;
import openmsme.gstr9.domain.Sample;
import openmsme.gstr9.domain.TbAccount;
import openmsme.gstr9.domain.Workbook;

/**
 * The local web interface and its JSON API, on the JDK's built-in HTTP server.
 * Same-origin only: the interface is served from the jar's resources and talks
 * to /api on the same loopback address. No outbound request of any kind.
 */
final class Server {

    /** A year of monthly figures for a large client fits easily; anything bigger is refused. */
    private static final int MAX_BODY = 8 << 20;

    private final Store store;
    private final Clock clock;
    private final HttpServer http;

    Server(Store store, Clock clock, InetSocketAddress addr) throws IOException {
        this.store = store;
        this.clock = clock;
        this.http = HttpServer.create(addr, 0);
        http.createContext("/api/", this::api);
        http.createContext("/", this::asset);
    }

    void start() {
        http.start();
    }

    void stop() {
        http.stop(0);
    }

    InetSocketAddress address() {
        return http.getAddress();
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    // ---------- static files ----------

    private static final Map<String, String> TYPES = Map.of(
            "html", "text/html; charset=utf-8", "css", "text/css; charset=utf-8",
            "js", "text/javascript; charset=utf-8", "svg", "image/svg+xml");

    private void asset(HttpExchange ex) throws IOException {
        try (ex) {
            if (!"GET".equals(ex.getRequestMethod()) && !"HEAD".equals(ex.getRequestMethod())) {
                send(ex, 405, "text/plain; charset=utf-8", "method not allowed");
                return;
            }
            String p = ex.getRequestURI().getPath();
            if (p.equals("/")) {
                p = "/index.html";
            }
            // Only plain names under web/ are served; nothing with .. or a backslash.
            if (p.contains("..") || p.contains("\\") || !p.matches("/[A-Za-z0-9_./-]+")) {
                send(ex, 404, "text/plain; charset=utf-8", "not found");
                return;
            }
            String ext = p.substring(p.lastIndexOf('.') + 1);
            String type = TYPES.get(ext);
            try (InputStream in = Server.class.getResourceAsStream("/web" + p)) {
                if (in == null || type == null) {
                    send(ex, 404, "text/plain; charset=utf-8", "not found");
                    return;
                }
                send(ex, 200, type, in.readAllBytes());
            }
        }
    }

    // ---------- API ----------

    /** Thrown for an import file with bad rows: answered 400 with every row's error. */
    static final class ImportRefused extends RuntimeException {
        final List<String> errors;

        ImportRefused(List<String> errors) {
            super("the file was not imported: " + errors.size() + " row(s) need fixing");
            this.errors = errors;
        }
    }

    private void api(HttpExchange ex) throws IOException {
        try (ex) {
            String method = ex.getRequestMethod();
            String path = ex.getRequestURI().getPath();
            Map<String, String> q = query(ex.getRequestURI().getRawQuery());
            try {
                if (!"GET".equals(method) && !sameOrigin(ex)) {
                    sendError(ex, 403, "cross-origin request refused");
                    return;
                }
                route(ex, method, path, q);
            } catch (ImportRefused e) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("error", e.getMessage());
                m.put("errors", e.errors.size() > 200 ? e.errors.subList(0, 200) : e.errors);
                sendJson(ex, 400, m);
            } catch (IllegalArgumentException | ArithmeticException e) {
                sendError(ex, 400, e.getMessage());
            } catch (IllegalStateException e) {
                sendError(ex, 409, e.getMessage());
            }
        }
    }

    private void route(HttpExchange ex, String method, String path, Map<String, String> q) throws IOException {
        String key = method + " " + path;
        String id = q.get("id");
        switch (key) {
            case "GET /api/state" -> sendJson(ex, 200, state());
            case "GET /api/workbook" -> sendJson(ex, 200, view(id));
            case "POST /api/workbook" -> {
                Map<String, Object> b = body(ex);
                String created = store.write(book -> book.create(Codec.str(b, "gstin"), Codec.str(b, "legalName"),
                        FinancialYear.parse(Codec.str(b, "fy"))).id());
                sendJson(ex, 200, view(created));
            }
            case "PUT /api/workbook" -> {
                Map<String, Object> b = body(ex);
                store.update(book -> {
                    Workbook w = book.get(id);
                    w.setHeader(Codec.str(b, "gstin"), Codec.str(b, "legalName"), FinancialYear.parse(Codec.str(b, "fy")));
                    String agg = Codec.str(b, "aggregateTurnover").trim();
                    w.setSettings(Money.parse(Codec.str(b, "tolerance")), Money.parse(Codec.str(b, "gstr9Threshold")),
                            Money.parse(Codec.str(b, "gstr9cThreshold")), agg.isEmpty() ? -1 : Money.parse(agg));
                });
                sendJson(ex, 200, view(id));
            }
            case "DELETE /api/workbook" -> {
                store.update(book -> book.delete(id));
                sendJson(ex, 200, Map.of("deleted", id));
            }
            case "POST /api/sample" -> sendJson(ex, 200, view(store.write(book -> Sample.load(book).id())));
            case "POST /api/import" -> {
                Map<String, Object> b = body(ex);
                String kind = Codec.str(b, "kind");
                String csv = Codec.str(b, "csv");
                CsvImport.Report r = store.write(book -> {
                    Workbook w = book.get(id);
                    CsvImport.Report rep = switch (kind) {
                        case "returns" -> CsvImport.returns(w, csv);
                        case "tb" -> CsvImport.trialBalance(w, csv);
                        default -> throw new IllegalArgumentException("kind must be returns or tb");
                    };
                    if (!rep.ok()) {
                        throw new ImportRefused(rep.errors());
                    }
                    return rep;
                });
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("rows", r.rows());
                m.put("cells", r.cells());
                m.put("view", view(id));
                sendJson(ex, 200, m);
            }
            case "DELETE /api/entries" -> {
                String form = q.getOrDefault("form", "");
                store.update(book -> book.get(id).clearEntries(form.isBlank() ? null : Line.Form.parse(form)));
                sendJson(ex, 200, view(id));
            }
            case "DELETE /api/tb" -> {
                store.update(book -> book.get(id).clearTrialBalance());
                sendJson(ex, 200, view(id));
            }
            case "PUT /api/inputs" -> {
                Map<String, Object> b = body(ex);
                store.update(book -> {
                    Workbook w = book.get(id);
                    for (Map.Entry<String, Object> e : b.entrySet()) {
                        Input in;
                        try {
                            in = Input.valueOf(e.getKey());
                        } catch (IllegalArgumentException bad) {
                            throw new IllegalArgumentException("unknown input " + e.getKey());
                        }
                        try {
                            w.setInput(in, Codec.typed(Codec.asMap(e.getValue())));
                        } catch (IllegalArgumentException bad) {
                            throw new IllegalArgumentException(in.ref() + " " + in.label(w.fy()) + ": " + bad.getMessage());
                        }
                    }
                    w.setInputsReviewed(true);
                });
                sendJson(ex, 200, view(id));
            }
            case "PUT /api/role" -> {
                Map<String, Object> b = body(ex);
                TbAccount.Role role = TbAccount.Role.parse(Codec.str(b, "role"));
                if (role == null) {
                    throw new IllegalArgumentException("role is required");
                }
                store.update(book -> book.get(id).setRole(Codec.str(b, "account"), role));
                sendJson(ex, 200, view(id));
            }
            case "GET /api/sample.csv" -> {
                boolean tb = "tb".equals(q.get("kind"));
                attachment(ex, tb ? "sample-trial-balance.csv" : "sample-returns.csv");
                send(ex, 200, "text/csv; charset=utf-8", tb ? Sample.trialBalanceCsv() : Sample.returnsCsv());
            }
            case "GET /api/export.csv" -> {
                String csv = store.read(book -> {
                    Workbook w = book.get(id);
                    attachment(ex, "gstr9-9c-" + w.gstin() + "-" + w.fy() + ".csv");
                    return Codec.exportCsv(w);
                });
                send(ex, 200, "text/csv; charset=utf-8", csv);
            }
            default -> sendError(ex, 404, "no such endpoint: " + key);
        }
    }

    private Map<String, Object> state() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("today", today().toString());
        m.put("dataFile", store.path().toString());
        List<Object> roles = new ArrayList<>();
        for (TbAccount.Role r : TbAccount.Role.values()) {
            roles.add(Map.of("code", r.name(), "label", r.label()));
        }
        m.put("roles", roles);
        List<Object> lines = new ArrayList<>();
        for (Line l : Line.values()) {
            lines.add(Map.of("form", l.form().label(), "code", l.code(), "label", l.label(), "kind", l.kind().name()));
        }
        m.put("lines", lines);
        m.put("workbooks", store.read((Book book) -> {
            List<Object> list = new ArrayList<>();
            for (Workbook w : book.workbooks()) {
                list.add(Codec.summary(w));
            }
            return list;
        }));
        return m;
    }

    private Map<String, Object> view(String id) {
        return store.read((Book book) -> Codec.view(book.get(id)));
    }

    private static void attachment(HttpExchange ex, String name) {
        ex.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"" + name.replaceAll("[^A-Za-z0-9._-]", "") + "\"");
    }

    // A page on another site could otherwise POST to this loopback port from the owner's browser.
    private static boolean sameOrigin(HttpExchange ex) {
        String origin = ex.getRequestHeaders().getFirst("Origin");
        String host = ex.getRequestHeaders().getFirst("Host");
        if (origin == null) {
            return true;
        }
        return host != null && (origin.equals("http://" + host) || origin.equals("https://" + host));
    }

    private static Map<String, Object> body(HttpExchange ex) throws IOException {
        try (InputStream in = ex.getRequestBody()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BODY) {
                    throw new IllegalArgumentException("request body too large");
                }
            }
            String s = out.toString(StandardCharsets.UTF_8);
            return s.isBlank() ? new HashMap<>() : Json.parseObject(s);
        }
    }

    static Map<String, String> query(String raw) {
        Map<String, String> q = new HashMap<>();
        if (raw == null || raw.isEmpty()) {
            return q;
        }
        for (String part : raw.split("&")) {
            int eq = part.indexOf('=');
            String k = eq < 0 ? part : part.substring(0, eq);
            String v = eq < 0 ? "" : part.substring(eq + 1);
            q.put(URLDecoder.decode(k, StandardCharsets.UTF_8), URLDecoder.decode(v, StandardCharsets.UTF_8));
        }
        return q;
    }

    private static void sendJson(HttpExchange ex, int status, Object body) throws IOException {
        send(ex, status, "application/json; charset=utf-8", Json.write(body));
    }

    private static void sendError(HttpExchange ex, int status, String message) throws IOException {
        sendJson(ex, status, Map.of("error", message == null ? "error" : message));
    }

    private static void send(HttpExchange ex, int status, String type, String body) throws IOException {
        send(ex, status, type, body.getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange ex, int status, String type, byte[] body) throws IOException {
        var h = ex.getResponseHeaders();
        h.set("Content-Type", type);
        h.set("X-Content-Type-Options", "nosniff");
        h.set("Referrer-Policy", "no-referrer");
        h.set("Cache-Control", "no-store");
        h.set("X-Frame-Options", "DENY");
        boolean head = "HEAD".equals(ex.getRequestMethod());
        ex.sendResponseHeaders(status, head ? -1 : body.length);
        if (!head) {
            try (OutputStream out = ex.getResponseBody()) {
                out.write(body);
            }
        }
    }
}
