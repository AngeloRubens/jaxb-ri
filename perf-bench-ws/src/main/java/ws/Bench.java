package ws;

import jakarta.jws.WebParam;
import jakarta.jws.WebService;

/** Service endpoint interface: default WRAPPED document/literal. */
@WebService(name = "Bench", targetNamespace = "urn:bench-ws")
public interface Bench {
    Models.FieldCatalog echoRows(@WebParam(name = "in") Models.FieldCatalog in);

    Models.Catalog echoCatalog(@WebParam(name = "in") Models.Catalog in);
}
