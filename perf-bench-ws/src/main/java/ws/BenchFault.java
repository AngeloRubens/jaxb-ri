package ws;

import jakarta.xml.ws.WebFault;

@WebFault(name = "BenchFault", targetNamespace = "urn:bench-feat")
public class BenchFault extends Exception {
    private final FaultInfo faultInfo;

    public BenchFault(String message, FaultInfo faultInfo) {
        super(message);
        this.faultInfo = faultInfo;
    }

    public FaultInfo getFaultInfo() {
        return faultInfo;
    }

    @jakarta.xml.bind.annotation.XmlRootElement(name = "BenchFault", namespace = "urn:bench-feat")
    public static class FaultInfo {
        public String code;
        public String detail;

        public FaultInfo() {
        }

        public FaultInfo(String code, String detail) {
            this.code = code;
            this.detail = detail;
        }
    }
}
