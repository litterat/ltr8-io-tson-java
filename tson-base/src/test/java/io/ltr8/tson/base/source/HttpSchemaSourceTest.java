package io.ltr8.tson.base.source;

import com.sun.net.httpserver.HttpServer;
import io.ltr8.tson.base.SchemaFetchException;
import io.ltr8.tson.base.SchemaFetchException.Reason;
import io.ltr8.tson.base.SchemaValidationException;
import org.junit.jupiter.api.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Driven against a real HTTP server on an ephemeral port rather than a stubbed client, because most of what is
 * being tested is behaviour of the transport -- a redirect, a slow response, an oversized body -- that a stub
 * would only assert about itself.
 */
class HttpSchemaSourceTest {

    private static final String SCHEMA = """
            !!id:"%s"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
                order => { sku: text  quantity: int32 }
            }""";

    /** The identity host schemas are named by -- never where they are fetched from. §2.2.1 forbids a port here. */
    private static final String HOST = "schemas.example.com";

    private HttpServer server;
    private String base;
    private final AtomicInteger requests = new AtomicInteger();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        base = "http://127.0.0.1:" + server.getAddress().getPort();
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    /** Serves {@code body} at {@code path} with {@code status}, counting every request that reaches it. */
    private void serve(String path, int status, String body) {
        server.createContext(path, exchange -> {
            requests.incrementAndGet();
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/tson");
            exchange.sendResponseHeaders(status, bytes.length);
            try (var out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
    }

    /** The reference a document would write: identity, not location. */
    private static String reference(String path) {
        return "https://" + HOST + path;
    }

    private static String schemaAt(String path) {
        return SCHEMA.formatted(reference(path));
    }

    /** Names are on {@link #HOST}; the bytes come from the test server. That split is the point of mapHost. */
    private HttpSchemaSource.Builder allowingThisServer() {
        return HttpSchemaSource.builder().mapHost(HOST, base).timeout(Duration.ofSeconds(2));
    }

    @Test
    void fetchesAPermittedOrigin() {
        serve("/order-1.tn", 200, schemaAt("/order-1.tn"));
        try (HttpSchemaSource source = allowingThisServer().build()) {
            assertTrue(source.fetch(reference("/order-1.tn")).contains("order =>"));
        }
    }

    /** Deny by default: a source with no allowed origin is exactly as inert as SchemaSource.registeredOnly(). */
    @Test
    void fetchesNothingUntilAnOriginIsAllowed() {
        serve("/order-1.tn", 200, schemaAt("/order-1.tn"));
        try (HttpSchemaSource source = HttpSchemaSource.builder().build()) {
            Assertions.assertEquals(Reason.NOT_PERMITTED, refusal(source, reference("/order-1.tn")).reason());
            assertEquals(0, requests.get(), "policy must refuse before opening a connection");
        }
    }

    /**
     * The control is an exact host, not a suffix. A suffix test written as ".example.com" also matches
     * "evil-example.com", which is the usual way this is defeated.
     */
    @Test
    void aHostIsMatchedExactlyNotBySuffix() {
        try (HttpSchemaSource source = HttpSchemaSource.builder().allowHost(HOST).build()) {
            Assertions.assertEquals(Reason.NOT_PERMITTED, refusal(source, "https://evil-schemas.example.com/x.tn").reason());
            Assertions.assertEquals(Reason.NOT_PERMITTED, refusal(source, "https://sub.schemas.example.com/x.tn").reason());
            Assertions.assertEquals(Reason.NOT_PERMITTED, refusal(source, "https://example.com/x.tn").reason());
        }
    }

    /**
     * The scheme is a transport hint, not part of the name (§2.2.1), so a reference written http:// names the
     * same document as one written https:// -- and both are fetched from wherever policy says.
     */
    @Test
    void theSchemeIsNotPartOfTheIdentity() {
        serve("/order-1.tn", 200, schemaAt("/order-1.tn"));
        try (HttpSchemaSource source = allowingThisServer().build()) {
            source.fetch("https://" + HOST + "/order-1.tn");
            source.fetch("http://" + HOST + "/order-1.tn");
            assertEquals(1, requests.get(), "one identity however the scheme is written");
        }
    }

    /** §2.2.1: an identifying URI carries no port, no userinfo and no fragment. Refused with a message that says so. */
    @Test
    void refusesAReferenceThatIsNotALegalIdentity() {
        try (HttpSchemaSource source = HttpSchemaSource.builder().allowHost(HOST).build()) {
            // The origin of https://allowed@evil/ is evil -- a reader, and some parsers, get this wrong.
            SchemaFetchException userinfo = refusal(source, "https://" + HOST + "@evil.example.com/x.tn");
            assertEquals(Reason.NOT_PERMITTED, userinfo.reason());
            assertTrue(userinfo.getMessage().contains("userinfo"), userinfo.getMessage());

            SchemaFetchException port = refusal(source, "https://" + HOST + ":8443/x.tn");
            assertEquals(Reason.NOT_PERMITTED, port.reason());
            assertTrue(port.getMessage().contains("port"), port.getMessage());

            SchemaFetchException fragment = refusal(source, "https://" + HOST + "/x.tn#frag");
            assertEquals(Reason.NOT_PERMITTED, fragment.reason());
            assertTrue(fragment.getMessage().contains("fragment"), fragment.getMessage());
        }
    }

    /** A redirect is the allow-list's exit door: the check happened on the first URI, the content comes from the second. */
    @Test
    void refusesToFollowARedirect() {
        server.createContext("/moved.tn", exchange -> {
            requests.incrementAndGet();
            exchange.getResponseHeaders().add("Location", "https://evil.example.com/x.tn");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        try (HttpSchemaSource source = allowingThisServer().build()) {
            SchemaFetchException refused = refusal(source, reference("/moved.tn"));
            assertEquals(Reason.TRANSPORT, refused.reason());
            assertTrue(refused.getMessage().contains("redirect"), refused.getMessage());
        }
    }

    /** {@code bücher.example}. */
    private static final String BUCHER = "b\u00FCcher.example";

    /** A host is allowed by name ([TSON-DATA] §2.2.1's host is a host value), so either label form permits it. */
    @Test
    void aHostIsAllowedByNameInEitherSpelling() {
        serve("/x.tn", 200, SCHEMA.formatted("https://" + BUCHER + "/x.tn"));
        try (HttpSchemaSource source = HttpSchemaSource.builder().mapHost("xn--bcher-kva.example", base)
                .timeout(Duration.ofSeconds(2)).build()) {
            assertTrue(source.fetch("https://" + BUCHER + "/x.tn").contains("order =>"));
        }
        try (HttpSchemaSource source = HttpSchemaSource.builder().mapHost(BUCHER, base)
                .timeout(Duration.ofSeconds(2)).build()) {
            assertTrue(source.fetch("https://XN--BCHER-KVA.example/x.tn").contains("order =>"));
        }
    }

    /** A path beyond US-ASCII travels as its URI spelling, and a failure names both spellings. */
    @Test
    void aPathBeyondAsciiIsRequestedInItsUriSpelling() {
        java.util.List<String> paths = new java.util.concurrent.CopyOnWriteArrayList<>();
        server.createContext("/", exchange -> {
            paths.add(exchange.getRequestURI().getRawPath());
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        try (HttpSchemaSource source = allowingThisServer().build()) {
            SchemaFetchException missing = refusal(source, reference("/sch\u00E9mas/x.tn"));
            assertEquals(Reason.NOT_FOUND, missing.reason());
            assertTrue(missing.getMessage().contains("requested as " + base + "/sch%C3%A9mas/x.tn"),
                    missing.getMessage());
        }
        assertEquals(java.util.List.of("/sch%C3%A9mas/x.tn"), paths);
    }

    @Test
    void reportsAMissingSchemaAsNotFound() {
        serve("/gone.tn", 404, "nope");
        try (HttpSchemaSource source = allowingThisServer().build()) {
            assertEquals(Reason.NOT_FOUND, refusal(source, reference("/gone.tn")).reason());
        }
    }

    @Test
    void reportsAFailingOriginAsTransport() {
        serve("/broken.tn", 500, "boom");
        try (HttpSchemaSource source = allowingThisServer().build()) {
            assertEquals(Reason.TRANSPORT, refusal(source, reference("/broken.tn")).reason());
        }
    }

    /**
     * [TSON-DATA] §7.1: octets that are not UTF-8 are refused, never decoded to U+FFFD. The host answered with a
     * document, and it is not one: a verdict on the schema, which a retry reaches again.
     */
    @Test
    void refusesADocumentThatIsNotUtf8() {
        String schema = schemaAt("/order-1.tn").replace("sku: text", "sku: text ^ { pattern: \"a?\" }");
        byte[] octets = schema.getBytes(StandardCharsets.UTF_8);
        int offset = schema.indexOf("a?");
        octets[offset] = (byte) 0xFF;
        server.createContext("/order-1.tn", exchange -> {
            exchange.sendResponseHeaders(200, octets.length);
            try (var out = exchange.getResponseBody()) {
                out.write(octets);
            }
        });
        try (HttpSchemaSource source = allowingThisServer().build()) {
            String message = assertThrows(SchemaValidationException.class,
                    () -> source.fetch(reference("/order-1.tn"))).getMessage();
            assertTrue(message.contains("'" + reference("/order-1.tn") + "'"), message);
            assertTrue(message.contains("0xFF at index " + offset), message);
        }
    }

    /** The cap is on bytes delivered, never on Content-Length, which the origin also controls. */
    @Test
    void refusesADocumentLargerThanTheCap() {
        serve("/big.tn", 200, "x".repeat(4096));
        try (HttpSchemaSource source = allowingThisServer().maxDocumentBytes(1024).build()) {
            assertEquals(Reason.TOO_LARGE, refusal(source, reference("/big.tn")).reason());
        }
    }

    @Test
    void givesUpOnASlowOrigin() {
        server.createContext("/slow.tn", exchange -> {
            requests.incrementAndGet();
            try {
                Thread.sleep(Duration.ofSeconds(3));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        try (HttpSchemaSource source = allowingThisServer().timeout(Duration.ofMillis(300)).build()) {
            assertEquals(Reason.TIMEOUT, refusal(source, reference("/slow.tn")).reason());
        }
    }

    /** Only content the operator has already hashed is accepted -- the loader then verifies the pin it required. */
    @Test
    void canRequireAContentHashPin() {
        serve("/order-1.tn", 200, schemaAt("/order-1.tn"));
        try (HttpSchemaSource source = allowingThisServer().requireContentHashPin(true).build()) {
            SchemaFetchException refused = refusal(source, reference("/order-1.tn"));
            assertEquals(Reason.NOT_PERMITTED, refused.reason());
            assertTrue(refused.getMessage().contains("sha256"), refused.getMessage());
            assertEquals(0, requests.get(), "policy must refuse before opening a connection");
        }
    }

    /**
     * Cached by canonical identity, so a varied query string cannot force repeated outbound fetches -- and a
     * pinned and an unpinned reference to one identity share the entry, which stays sound because the loader
     * verifies each reference's own pin against whatever is returned.
     */
    @Test
    void cachesByIdentitySoAQueryStringCannotForceRefetches() {
        serve("/order-1.tn", 200, schemaAt("/order-1.tn"));
        try (HttpSchemaSource source = allowingThisServer().build()) {
            source.fetch(reference("/order-1.tn"));
            source.fetch(reference("/order-1.tn"));
            source.fetch(reference("/order-1.tn") + "?sha256=" + "a".repeat(64));
            assertEquals(1, requests.get(), "one identity, one fetch");
            assertTrue(source.isCached(reference("/order-1.tn")));
        }
    }

    @Test
    void aFullCacheStopsCachingRatherThanFailing() {
        serve("/order-1.tn", 200, schemaAt("/order-1.tn"));
        try (HttpSchemaSource source = allowingThisServer().maxCachedSchemas(0).build()) {
            source.fetch(reference("/order-1.tn"));
            source.fetch(reference("/order-1.tn"));
            assertEquals(2, requests.get());
            assertFalse(source.isCached(reference("/order-1.tn")));
        }
    }

    /** preload is the intended startup path: fail on a misconfigured deployment rather than on its first request. */
    @Test
    void preloadFetchesEagerlyAndFailsLoudly() {
        serve("/order-1.tn", 200, schemaAt("/order-1.tn"));
        try (HttpSchemaSource source = allowingThisServer().build()) {
            source.preload(reference("/order-1.tn"));
            assertTrue(source.isCached(reference("/order-1.tn")));
            assertThrows(SchemaFetchException.class, () -> source.preload(reference("/missing.tn")));
        }
    }

    /**
     * Many threads first-fetching one identity at once. The cache is get-then-put rather than
     * {@code computeIfAbsent}, so a race costs a duplicate fetch and nothing else -- every caller must still get
     * the right document, and none may hang.
     */
    @Test
    @Timeout(120)
    void concurrentFirstFetchesOfOneIdentityAllSucceed() throws Exception {
        int threads = Math.max(8, Runtime.getRuntime().availableProcessors() * 2);
        String reference = reference("/order-1.tn");
        serve("/order-1.tn", 200, schemaAt("/order-1.tn"));
        Queue<Throwable> failures = new ConcurrentLinkedQueue<>();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);

        try (HttpSchemaSource source = allowingThisServer().timeout(Duration.ofSeconds(5)).build();
             ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                pool.submit(() -> {
                    try {
                        start.await();
                        assertEquals(schemaAt("/order-1.tn"), source.fetch(reference));
                    } catch (Throwable t) {
                        failures.add(t);
                    } finally {
                        done.countDown();
                    }
                });
            }
            start.countDown();
            assertTrue(done.await(60, TimeUnit.SECONDS), "threads did not finish -- a deadlock, most likely");
            assertTrue(failures.isEmpty(), "failures: " + failures);
            assertTrue(source.isCached(reference));
        }

        assertTrue(requests.get() <= threads,
                "a duplicate fetch is the accepted cost of not holding a lock across I/O; " + requests.get());
    }

    private static SchemaFetchException refusal(HttpSchemaSource source, String uri) {
        return assertThrows(SchemaFetchException.class, () -> source.fetch(uri));
    }

    private static InputStream body(String document) {
        return new ByteArrayInputStream(document.getBytes(StandardCharsets.UTF_8));
    }
}
