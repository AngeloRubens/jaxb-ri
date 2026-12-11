package ws;

import jakarta.jws.WebService;
import jakarta.xml.ws.BindingType;
import jakarta.xml.ws.Provider;
import jakarta.xml.ws.ServiceMode;
import jakarta.xml.ws.WebServiceProvider;
import jakarta.xml.ws.soap.Addressing;
import jakarta.xml.ws.soap.MTOM;
import jakarta.xml.ws.soap.SOAPBinding;

import javax.xml.transform.Source;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import java.io.StringReader;
import java.io.StringWriter;

/** Server side of the feature fixtures. Each nested class differs from {@link Base} only by its annotations. */
public final class FeatImpls {
    private FeatImpls() {
    }

    public static class Base implements Feat {
        @Override
        public Models.Catalog echoCatalog(Models.Catalog in) {
            return in;
        }

        @Override
        public byte[] echoBlob(byte[] in) {
            return in;
        }

        @Override
        public Models.Catalog echoWithHeader(Models.Catalog in, String trace) {
            return in;
        }

        @Override
        public String fail(String msg) throws BenchFault {
            throw new BenchFault("failed: " + msg, new BenchFault.FaultInfo("E42", msg));
        }
    }

    @WebService(endpointInterface = "ws.Feat", serviceName = "FeatService", portName = "FeatPort", targetNamespace = "urn:bench-feat")
    public static class Soap11 extends Base {
    }

    @WebService(endpointInterface = "ws.Feat", serviceName = "FeatService", portName = "FeatPort", targetNamespace = "urn:bench-feat")
    @BindingType(SOAPBinding.SOAP12HTTP_BINDING)
    public static class Soap12 extends Base {
    }

    @WebService(endpointInterface = "ws.Feat", serviceName = "FeatService", portName = "FeatPort", targetNamespace = "urn:bench-feat")
    @MTOM
    public static class Mtom11 extends Base {
    }

    @WebService(endpointInterface = "ws.Feat", serviceName = "FeatService", portName = "FeatPort", targetNamespace = "urn:bench-feat")
    @BindingType(SOAPBinding.SOAP12HTTP_BINDING)
    @MTOM
    public static class Mtom12 extends Base {
    }

    @WebService(endpointInterface = "ws.Feat", serviceName = "FeatService", portName = "FeatPort", targetNamespace = "urn:bench-feat")
    @Addressing
    public static class Wsa extends Base {
    }

    /** Payload-mode provider: reads the payload into a string and answers with it. */
    @WebServiceProvider(serviceName = "ProvService", portName = "ProvPort", targetNamespace = "urn:bench-feat")
    @ServiceMode(jakarta.xml.ws.Service.Mode.PAYLOAD)
    public static class Prov implements Provider<Source> {
        @Override
        public Source invoke(Source request) {
            try {
                StringWriter out = new StringWriter();
                TransformerFactory.newInstance().newTransformer().transform(request, new StreamResult(out));
                return new StreamSource(new StringReader(out.toString()));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
