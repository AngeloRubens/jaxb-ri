package ws;

import com.sun.net.httpserver.HttpContext;
import com.sun.net.httpserver.HttpServer;
import jakarta.xml.ws.Endpoint;
import jakarta.xml.ws.Service;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

import javax.xml.namespace.QName;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * JAX-WS RI client to server SOAP round trip over loopback HTTP, client and server in one JVM.
 *
 * <ul>
 *   <li>{@code impl}: a label only (the jaxb-ri build is chosen by the classpath of the JVM).</li>
 *   <li>{@code fixture}: {@code rows32|rows256} (FieldCatalog with 32 / 256 rows) or
 *       {@code catalog32} (Catalog with 32 books).</li>
 * </ul>
 *
 * The setup checks that the JAXB runtime was loaded from the requested variant directory
 * ({@code -Dbench.variant=NAME}) and that the echoed graph equals the sent one.
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 8, time = 1)
@Fork(value = 2, jvmArgsAppend = {"-XX:+UseG1GC", "-XX:ActiveProcessorCount=2", "-Xms1g", "-Xmx1g", "-Dsun.net.httpserver.nodelay=true"})
@State(Scope.Benchmark)
public class WsBenchmark {
    private static final String NS = "urn:bench-ws";

    @Param({"baseline"})
    public String impl;

    @Param({"rows32"})
    public String fixture;

    private Endpoint endpoint;
    private HttpServer server;
    private ExecutorService pool;
    private Bench port;
    private Models.FieldCatalog rows;
    private Models.Catalog catalog;

    @Setup(Level.Trial)
    public void setup() throws Exception {
        String variant = System.getProperty("bench.variant");
        String variants = System.getProperty("bench.variants");
        for (String name : new String[] {
                "org.glassfish.jaxb.runtime.v2.runtime.JAXBContextImpl",
                "org.glassfish.jaxb.core.v2.model.nav.Navigator"}) {
            URL jar = Class.forName(name).getProtectionDomain().getCodeSource().getLocation();
            System.out.println("JAXB " + name + " from: " + jar);
            if (variant != null && !variant.isEmpty() && variants != null && !variants.isEmpty()) {
                String prefix = new java.io.File(variants, variant).toURI().getPath();
                if (!jar.getPath().startsWith(prefix)) {
                    throw new IllegalStateException(name + " is loaded from " + jar + ", not from " + prefix);
                }
            }
        }
        Class<?> wsService = Class.forName("com.sun.xml.ws.api.WSService");
        URL wsJar = wsService.getProtectionDomain().getCodeSource().getLocation();
        System.out.println("jaxws-rt from: " + wsJar);
        if (variant != null && !variant.isEmpty() && variants != null && !variants.isEmpty()) {
            java.io.File custom = new java.io.File(new java.io.File(variants, variant), "jaxws-rt.jar");
            if (custom.exists() && !new java.io.File(wsJar.getPath()).equals(custom)) {
                throw new IllegalStateException("jaxws-rt is loaded from " + wsJar + ", not from " + custom);
            }
        }
        Package wsPkg = wsService.getPackage();
        System.out.println("jaxws-rt version: " + (wsPkg == null ? null : wsPkg.getImplementationVersion()));

        switch (fixture) {
            case "rows32" -> rows = Models.fieldRows(32);
            case "rows256" -> rows = Models.fieldRows(256);
            case "catalog32" -> catalog = Models.catalog(32);
            default -> throw new IllegalArgumentException("unknown fixture " + fixture);
        }

        // The server binds the port itself (no find-then-bind race) and owns the executor.
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        pool = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "ws-bench-server");
            t.setDaemon(true);
            return t;
        });
        server.setExecutor(pool);
        HttpContext context = server.createContext("/bench");
        server.start();
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/bench";
        endpoint = Endpoint.create(new BenchImpl());
        endpoint.publish(context);

        Service service = Service.create(new URL(url + "?wsdl"), new QName(NS, "BenchService"));
        port = service.getPort(new QName(NS, "BenchPort"), Bench.class);

        String expected;
        String actual;
        if (rows != null) {
            expected = Models.describe(rows);
            actual = Models.describe(port.echoRows(rows));
        } else {
            expected = Models.describe(catalog);
            actual = Models.describe(port.echoCatalog(catalog));
        }
        if (!expected.equals(actual)) {
            throw new IllegalStateException("round trip changed the data for " + fixture);
        }
    }

    @TearDown(Level.Trial)
    public void tearDown() {
        if (endpoint != null) endpoint.stop();
        if (server != null) server.stop(0);
        if (pool != null) pool.shutdownNow();
    }

    @Benchmark
    public Object roundtrip() {
        return rows != null ? port.echoRows(rows) : port.echoCatalog(catalog);
    }
}
