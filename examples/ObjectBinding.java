/// Bind a TSON document straight to a Java record -- no schema, no build tool.
///
/// A single-file Java 25 program (compact source file + instance `main`). The `tson`
/// library is loaded via the module system:
///
///   ./gradlew :tson:modules
///   java --module-path tson/build/modules --add-modules ALL-MODULE-PATH examples/ObjectBinding.java
///
/// `import module io.ltr8.tson;` pulls in the front door and its transitive modules;
/// `import module java.base;` (implicit for a compact source file) gives `UUID`/`Inet4Address`/etc.
/// A processor reads the names of the libraries it is built over: `!ipv4` and `!email` are net.tn's,
/// `!uuid` is uuid.tn's.
import io.ltr8.tson.internet.TsonInternet;
import io.ltr8.tson.uuid.TsonUuid;
import module io.ltr8.tson;

void main() {
    Tson tson = Tson.builder().library(TsonInternet.LIBRARY).library(TsonUuid.LIBRARY).build();
    Server server = tson.objectReader().read("""
            {
                hostname: "web-01"
                address: !ipv4 192.0.2.10
                id: !uuid 9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09
                contact: !email "ops@example.com"
            }""", Server.class);

    IO.println("hostname:   " + server.hostname());
    IO.println("address:    " + server.address());
    IO.println("id:         " + server.id());
    IO.println("contact:    " + server.contact());
}

// The target shape. Records, Map/List, tuples, enums and sealed unions all bind with no custom code;
// the libraries' vocabulary (!ipv4/!uuid/!email/...) maps to the matching java.base types. It must be
// `public` so the library (a different module) can bind it reflectively.
public record Server(String hostname, Inet4Address address, UUID id, String contact) {}
