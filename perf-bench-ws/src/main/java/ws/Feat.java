package ws;

import jakarta.jws.WebParam;
import jakarta.jws.WebResult;
import jakarta.jws.WebService;
import jakarta.xml.bind.annotation.XmlMimeType;

/** Operations used by the feature fixtures of {@link WsBenchmark} (SOAP 1.2, MTOM, headers, faults, ...). */
@WebService(name = "Feat", targetNamespace = "urn:bench-feat")
public interface Feat {
    Models.Catalog echoCatalog(@WebParam(name = "in") Models.Catalog in);

    @WebResult(name = "out")
    @XmlMimeType("application/octet-stream")
    byte[] echoBlob(@WebParam(name = "in") @XmlMimeType("application/octet-stream") byte[] in);

    Models.Catalog echoWithHeader(@WebParam(name = "in") Models.Catalog in,
                                  @WebParam(name = "trace", header = true) String trace);

    String fail(@WebParam(name = "msg") String msg) throws BenchFault;
}
