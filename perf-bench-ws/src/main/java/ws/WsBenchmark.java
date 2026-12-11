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

import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.Dispatch;
import jakarta.xml.ws.handler.Handler;
import jakarta.xml.ws.handler.soap.SOAPHandler;
import jakarta.xml.ws.handler.soap.SOAPMessageContext;
import jakarta.xml.ws.soap.SOAPBinding;

import javax.xml.namespace.QName;
import javax.xml.transform.Source;
import javax.xml.transform.stream.StreamSource;
import java.io.StringReader;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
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

    private Supplier<Object> op;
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

        if (isFeature(fixture)) {
            setupFeature();
            return;
        }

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

    // ---- feature fixtures: SOAP 1.2, MTOM, headers, faults, WS-Addressing, handlers, Provider/Dispatch ----

    private static final String FEAT_NS = "urn:bench-feat";
    private static final String PROV_XML = providerXml(32);

    private static boolean isFeature(String f) {
        return switch (f) {
            case "soap12", "header32", "mtom4k", "mtom256k", "inline256k", "mtom12-256k", "fault", "wsa", "handler32", "provider" -> true;
            default -> false;
        };
    }

    private static String providerXml(int n) {
        StringBuilder sb = new StringBuilder("<p:catalog xmlns:p=\"urn:bench-feat\">");
        for (int i = 0; i < n; i++) {
            sb.append("<p:book id=\"").append(i).append("\">XML book ").append(i).append(" - SIMDXML</p:book>");
        }
        return sb.append("</p:catalog>").toString();
    }

    public static class Touch implements SOAPHandler<SOAPMessageContext> {
        @Override
        public boolean handleMessage(SOAPMessageContext ctx) {
            return ctx.getMessage() != null;
        }

        @Override
        public boolean handleFault(SOAPMessageContext ctx) {
            return true;
        }

        @Override
        public void close(jakarta.xml.ws.handler.MessageContext ctx) {
        }

        @Override
        public Set<QName> getHeaders() {
            return Collections.emptySet();
        }
    }

    private static byte[] blob(int n) {
        byte[] b = new byte[n];
        for (int i = 0; i < n; i++) {
            b[i] = (byte) (i * 31 + 7);
        }
        return b;
    }

    private void setupFeature() throws Exception {
        Object impl;
        switch (fixture) {
            case "soap12" -> impl = new FeatImpls.Soap12();
            case "mtom4k", "mtom256k" -> impl = new FeatImpls.Mtom11();
            case "mtom12-256k" -> impl = new FeatImpls.Mtom12();
            case "wsa" -> impl = new FeatImpls.Wsa();
            case "provider" -> impl = new FeatImpls.Prov();
            default -> impl = new FeatImpls.Soap11();
        }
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
        endpoint = Endpoint.create(impl);
        if (fixture.equals("handler32")) {
            List<Handler> chain = new java.util.ArrayList<>();
            chain.add(new Touch());
            endpoint.getBinding().setHandlerChain(chain);
        }
        endpoint.publish(context);

        if (fixture.equals("provider")) {
            QName portName = new QName(FEAT_NS, "ProvPort");
            Service service = Service.create(new QName(FEAT_NS, "ProvService"));
            service.addPort(portName, SOAPBinding.SOAP11HTTP_BINDING, url);
            Dispatch<Source> dispatch = service.createDispatch(portName, Source.class, Service.Mode.PAYLOAD);
            op = () -> dispatch.invoke(new StreamSource(new StringReader(PROV_XML)));
            Object first = op.get();
            if (first == null) {
                throw new IllegalStateException("no response from the provider");
            }
            return;
        }

        Service service = Service.create(new URL(url + "?wsdl"), new QName(FEAT_NS, "FeatService"));
        Feat feat = service.getPort(new QName(FEAT_NS, "FeatPort"), Feat.class);
        BindingProvider bp = (BindingProvider) feat;
        if (fixture.startsWith("mtom")) {
            ((SOAPBinding) bp.getBinding()).setMTOMEnabled(true);
        }
        if (fixture.equals("handler32")) {
            List<Handler> chain = new java.util.ArrayList<>();
            chain.add(new Touch());
            bp.getBinding().setHandlerChain(chain);
        }

        Models.Catalog cat = Models.catalog(32);
        String expectedCat = Models.describe(cat);
        switch (fixture) {
            case "soap12", "wsa", "handler32" -> op = () -> feat.echoCatalog(cat);
            case "header32" -> op = () -> feat.echoWithHeader(cat, "trace-0123456789");
            case "mtom4k" -> {
                byte[] b = blob(4 * 1024);
                op = () -> feat.echoBlob(b);
            }
            case "mtom256k", "inline256k", "mtom12-256k" -> {
                byte[] b = blob(256 * 1024);
                op = () -> feat.echoBlob(b);
            }
            case "fault" -> op = () -> {
                try {
                    return feat.fail("boom");
                } catch (BenchFault e) {
                    return e;
                }
            };
            default -> throw new IllegalArgumentException("unknown fixture " + fixture);
        }

        Object r = op.get();
        boolean ok = switch (fixture) {
            case "soap12", "wsa", "handler32", "header32" -> expectedCat.equals(Models.describe(r));
            case "mtom4k" -> Arrays.equals((byte[]) r, blob(4 * 1024));
            case "fault" -> r instanceof BenchFault f && "E42".equals(f.getFaultInfo().code);
            default -> Arrays.equals((byte[]) r, blob(256 * 1024));
        };
        if (!ok) {
            throw new IllegalStateException("round trip changed the data for " + fixture);
        }
    }

    @Benchmark
    public Object roundtrip() {
        if (op != null) {
            return op.get();
        }
        return rows != null ? port.echoRows(rows) : port.echoCatalog(catalog);
    }
}
