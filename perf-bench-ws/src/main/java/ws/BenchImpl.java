package ws;

@jakarta.jws.WebService(endpointInterface = "ws.Bench", serviceName = "BenchService",
        portName = "BenchPort", targetNamespace = "urn:bench-ws")
public class BenchImpl implements Bench {
    @Override
    public Models.FieldCatalog echoRows(Models.FieldCatalog in) {
        return in;
    }

    @Override
    public Models.Catalog echoCatalog(Models.Catalog in) {
        return in;
    }
}
