package openmsme.gstr9.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ServerTest {

    @TempDir
    Path dir;

    private Server server;
    private String base;
    private final HttpClient client = HttpClient.newHttpClient();

    @BeforeEach
    void start() throws IOException {
        Clock clock = Clock.fixed(Instant.parse("2026-12-08T06:00:00Z"), ZoneOffset.UTC);
        server = new Server(Store.open(dir.resolve("data.json")), clock, new InetSocketAddress("127.0.0.1", 0));
        server.start();
        base = "http://127.0.0.1:" + server.address().getPort();
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    private HttpResponse<String> call(String method, String path, String body) throws Exception {
        HttpRequest.Builder r = HttpRequest.newBuilder(URI.create(base + path));
        r.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return client.send(r.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String json(Object o) {
        return Json.write(o);
    }

    @Test
    void servesTheInterface() throws Exception {
        HttpResponse<String> r = call("GET", "/", null);
        assertEquals(200, r.statusCode());
        assertTrue(r.body().contains("<title>GSTR-9/9C Annual Reconciliation Prep"));
        assertEquals(200, call("GET", "/assets/app.js", null).statusCode());
        assertEquals(404, call("GET", "/../pom.xml", null).statusCode());
        assertEquals(404, call("GET", "/nothing.html", null).statusCode());
        assertEquals("nosniff", r.headers().firstValue("X-Content-Type-Options").orElse(""));
    }

    @Test
    void createImportReviewAndExport() throws Exception {
        HttpResponse<String> c = call("POST", "/api/workbook", json(Map.of("gstin", "29aaaaa0000a1z5", "legalName", "Test", "fy", "2025-26")));
        assertEquals(200, c.statusCode(), c.body());
        assertTrue(c.body().contains("\"gstin\":\"29AAAAA0000A1Z5\""));

        String csv = "form,month,line,value,igst,cgst,sgst,cess\nGSTR-1,2025-04,B2B,\"1,00,000\",0,9000,9000,0\nGSTR-3B,2025-04,3.1a,100000,0,9000,9000,0\n";
        HttpResponse<String> imp = call("POST", "/api/import?id=W1", json(Map.of("kind", "returns", "csv", csv)));
        assertEquals(200, imp.statusCode(), imp.body());
        assertTrue(imp.body().contains("\"cells\":2"));
        assertTrue(imp.body().contains("\"ref\":\"4B\""));
        assertTrue(imp.body().contains("\"value\":\"1,00,000.00\""));

        HttpResponse<String> bad = call("POST", "/api/import?id=W1", json(Map.of("kind", "returns", "csv", "GSTR-1,2027-01,B2B,1,0,0,0,0\n")));
        assertEquals(400, bad.statusCode());
        assertTrue(bad.body().contains("\"errors\":[\"row 1: 2027-01 is outside 2025-26"), bad.body());

        HttpResponse<String> tb = call("POST", "/api/import?id=W1", json(Map.of("kind", "tb", "csv", "Sales,0,\"1,00,000\"\nInput CGST,10,0\n")));
        assertEquals(200, tb.statusCode(), tb.body());
        HttpResponse<String> role = call("PUT", "/api/role?id=W1", json(Map.of("account", "Input CGST", "role", "NONE")));
        assertEquals(200, role.statusCode(), role.body());

        HttpResponse<String> in = call("PUT", "/api/inputs?id=W1", json(Map.of("FOREX", Map.of("value", "-1,000"))));
        assertEquals(200, in.statusCode(), in.body());
        assertTrue(in.body().contains("\"value\":\"-1,000.00\""));
        HttpResponse<String> badIn = call("PUT", "/api/inputs?id=W1", json(Map.of("REV_RULE42", Map.of("cgst", "-5"))));
        assertEquals(400, badIn.statusCode());
        assertTrue(badIn.body().contains("7C"));

        assertTrue(in.body().contains("\"ref\":\"6A1\""));
        call("POST", "/api/workbook", json(Map.of("gstin", "29AAAAA0000A1Z5", "legalName", "Test", "fy", "2023-24")));
        HttpResponse<String> old = call("PUT", "/api/inputs?id=W2", json(Map.of("ITC_PREV_FY", Map.of("igst", "5"))));
        assertEquals(400, old.statusCode());
        assertTrue(old.body().contains("no such row"), old.body());
        assertFalse(call("GET", "/api/workbook?id=W2", null).body().contains("\"ref\":\"6A1\""));
        call("DELETE", "/api/workbook?id=W2", null);

        HttpResponse<String> x = call("GET", "/api/export.csv?id=W1", null);
        assertEquals(200, x.statusCode());
        assertTrue(x.headers().firstValue("Content-Disposition").orElse("").contains("gstr9-9c-29AAAAA0000A1Z5-2025-26.csv"));
        assertTrue(x.body().contains("GSTR-9,4,\"4B\""));
        assertTrue(x.body().contains("100000.00,0.00,9000.00,9000.00,0.00"));
        assertTrue(x.body().contains("GSTR-9C,5,\"5R\""));
        assertTrue(x.body().contains("\n2024-25,\"Notification 13/2025-Central Tax"), "the export names the form layout it used");

        HttpResponse<String> st = call("GET", "/api/state", null);
        assertTrue(st.body().contains("\"workbooks\":[{\"id\":\"W1\""), st.body());

        assertEquals(200, call("DELETE", "/api/entries?id=W1&form=GSTR-1", null).statusCode());
        assertEquals(200, call("DELETE", "/api/workbook?id=W1", null).statusCode());
        assertEquals(400, call("GET", "/api/workbook?id=W1", null).statusCode());
    }

    @Test
    void sampleLoadsAndItsTemplatesDownload() throws Exception {
        HttpResponse<String> s = call("POST", "/api/sample", "");
        assertEquals(200, s.statusCode(), s.body());
        assertTrue(s.body().contains("\"ACTION\":7"), s.body().substring(0, 400));
        assertEquals(409, call("POST", "/api/sample", "").statusCode(), "the same GSTIN and year twice is refused");
        HttpResponse<String> t = call("GET", "/api/sample.csv?kind=returns", null);
        assertTrue(t.body().startsWith("form,month,line,value,igst,cgst,sgst,cess\n"));
        assertTrue(call("GET", "/api/sample.csv?kind=tb", null).body().startsWith("account,debit,credit,role\n"));
    }

    @Test
    void refusesCrossOriginWritesAndBadInput() throws Exception {
        HttpRequest r = HttpRequest.newBuilder(URI.create(base + "/api/sample"))
                .header("Origin", "https://evil.example").POST(HttpRequest.BodyPublishers.noBody()).build();
        assertEquals(403, client.send(r, HttpResponse.BodyHandlers.ofString()).statusCode());
        assertEquals(400, call("POST", "/api/workbook", json(Map.of("gstin", "123", "fy", "2025-26"))).statusCode());
        assertEquals(400, call("POST", "/api/workbook", "{not json").statusCode());
        assertEquals(404, call("GET", "/api/nothing", null).statusCode());
    }
}
