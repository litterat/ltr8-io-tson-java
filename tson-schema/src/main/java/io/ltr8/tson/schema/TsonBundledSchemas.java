package io.ltr8.tson.schema;

import io.ltr8.tson.base.SchemaReference;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The real, published identities of three of the schema documents this library bundles and pre-loads -- meta (the
 * kernel: the one wait cycle a processor closes by pre-loading, every name it references and the concepts that belong
 * with them, [TSON-SCHEMA] §3.4), numeric (the exact and approximate numbers, one of the data-format libraries
 * importing the kernel alone), and core (importing the libraries but temporal, and declaring the author annotations)
 * -- plus {@link #fetch}, their raw source text, straight off this module's own classpath. The other libraries, binary,
 * temporal, net, uuid and http, and policy, the processor policy's vocabulary, are each their own module's, {@code
 * ltr8-tson-binary}, {@code ltr8-tson-temporal}, {@code ltr8-tson-internet}, {@code ltr8-tson-uuid}, {@code
 * ltr8-tson-http} and {@code ltr8-tson-policy}, which hold their identity and their text.
 * Each document's root holds the vocabulary an author writes, and its machinery sits under open nested maps: the
 * kernel's under three ({@link KernelNames}), the libraries' constructors under {@code numeric}, {@code binary},
 * {@code temporal}, {@code net} and {@code http}, maps of their own.
 *
 * <p>Both the identities and their source text live here, in {@code tson-schema}: "what these documents
 * are" (identity) and "where their content lives" (fetch) sit in the one module every consumer of them
 * already depends on -- {@code tson-compiler}'s {@code TsonCompiledVocabularyRegistry} and {@code
 * KernelBootstrapResolver} among them,
 * {@code tson-compiler} depending on this module and never the reverse.
 *
 * <p>{@link #fetch} is a static method on a class of constants, so there is no instance to implement
 * {@link io.ltr8.tson.base.source.SchemaSource} with. Its shape is that interface's single abstract method
 * exactly -- {@code String fetch(String uri)} -- so a caller needing a {@code SchemaSource} passes the
 * method reference {@code TsonBundledSchemas::fetch}, and no adapter class exists on either side. Such a source
 * serves these three alone: core.tn imports net.tn, so a source core.tn is loaded through serves that library's text
 * beside them.
 */
public final class TsonBundledSchemas {

    /**
     * The kernel's own real, published identity -- see {@code spec/m/meta.tn}'s own {@code !!id}. The one document
     * pre-loaded and bound to the software's revision, and the one this library's compiled-reader machinery is built
     * against.
     */
    public static final String META_ID = "https://tson.io/2027/41/m/meta.tn";

    /** numeric's own real, published identity -- see {@code spec/m/numeric.tn}'s own {@code !!id}. */
    public static final String NUMERIC_ID = "https://tson.io/2027/41/m/numeric.tn";

    /** core's own real, published identity -- see {@code spec/m/core.tn}'s own {@code !!id}. */
    public static final String CORE_ID = "https://tson.io/2027/41/m/core.tn";

    /**
     * The kernel's own published content-hash digest -- the {@code ?sha256=} on {@code spec/m/meta.tn}'s own {@code
     * !!id}. [TSON-SCHEMA] §10.2's "implementation-held digest": the kernel's {@link TsonLibrary} states it, so a
     * hash-pinned reference to a pre-loaded schema can be verified, and the shipped resource checked against it.
     */
    public static final String META_SHA256 = "6e8d8c07da9cfb6cc956291f46b88bcf064c2da59a5aeecbb42ecb8227888da2";

    /** numeric's own published content-hash digest -- the {@code ?sha256=} on {@code spec/m/numeric.tn}'s !!id. */
    public static final String NUMERIC_SHA256 = "bec57d0218afe40b0f12b76f84e3457342c2348b0902d7cce91a2498aa45303b";

    /** core's own published content-hash digest -- the {@code ?sha256=} on {@code spec/m/core.tn}'s {@code !!id}. */
    public static final String CORE_SHA256 = "cd869645b157f575a81974d164a77a6e8f293b3ab3908cffae9a8c0a88ff21f6";

    private static final Map<String, String> RESOURCES = Map.of(
            SchemaReference.parse(META_ID).identity(), "/meta.tn",
            SchemaReference.parse(NUMERIC_ID).identity(), "/numeric.tn",
            SchemaReference.parse(CORE_ID).identity(), "/core.tn");

    private static final String KERNEL_IDENTITY = SchemaReference.parse(META_ID).identity();

    private TsonBundledSchemas() {
    }

    /**
     * Whether {@code identity} names the kernel, meta.tn, in any spelling of its identity: the one document
     * pre-loaded by special resolution ([TSON-SCHEMA] §3.4), and the test an entry's origin is put to for the entry to
     * be the kernel's own, which is what a kind and a constructor are judged by ([TSON-SCHEMA] §4.1). An entry's
     * identity is its declaring document and its path, so a member a user schema contributes to {@code meta} is no
     * kernel entry. {@code false} for {@code null} and for a string that names no
     * identity.
     */
    public static boolean isKernel(String identity) {
        if (identity == null) {
            return false;
        }
        if (identity.equals(KERNEL_IDENTITY)) {
            return true; // already canonical, as a linked schema's origins are
        }
        try {
            return SchemaReference.parse(identity).identity().equals(KERNEL_IDENTITY);
        } catch (io.ltr8.tson.base.SchemaValidationException notAnIdentity) {
            return false;
        }
    }

    private static final Pattern KERNEL_OF_ANY_REVISION = Pattern.compile(
            Pattern.quote(KERNEL_IDENTITY.substring(0, KERNEL_IDENTITY.indexOf('/') + 1))
                    + "\\d{4}/\\d+" + Pattern.quote("/m/meta.tn"));

    /**
     * Whether the canonical {@code identity} names a kernel of some revision of the series, this library's or another:
     * the kernel's identity with its year and revision free ([TSON-SCHEMA] §3.4, §10). A processor pre-loads only its
     * own, so another is a second kernel wherever a closure reaches it.
     */
    public static boolean isKernelOfAnyRevision(String identity) {
        return identity != null && KERNEL_OF_ANY_REVISION.matcher(identity).matches();
    }

    /**
     * Returns one of the three schemas' own raw source text, straight off this module's own
     * classpath -- the resources {@code tson-schema/build.gradle.kts}'s {@code processResources} task
     * copies in from the repo's own {@code spec/m/}. Matched by canonical identity, so an {@code !!import} that
     * pins its target ({@code core.tn}'s of the libraries) is served as written.
     *
     * @throws IllegalStateException if {@code uri} names none of the three
     */
    public static String fetch(String uri) {
        String resource;
        try {
            resource = RESOURCES.get(SchemaReference.parse(uri).identity());
        } catch (io.ltr8.tson.base.SchemaValidationException notAnIdentity) {
            resource = null;
        }
        if (resource == null) {
            throw new IllegalStateException(
                    "'" + uri + "' is not one of this library's own bundled schemas "
                            + "(meta, numeric, core)");
        }
        try (InputStream in = TsonBundledSchemas.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IOException(resource + " not found on the classpath");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
