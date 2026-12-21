package io.ltr8.tson.schema;

import io.ltr8.tson.base.CanonicalIdentity;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The real, published identities of five of the schema documents this library bundles and pre-loads -- meta (the
 * kernel: the one wait cycle a processor closes by pre-loading, every name it references and the concepts that belong
 * with them, [TSON-SCHEMA] §3.4), two of the three data-format libraries importing it alone, numeric (the exact and
 * approximate numbers) and net (addresses, networks, host names, URIs and UUIDs), core (importing the three, so one
 * import has every bundled type, and declaring the author annotations) and policy (the processor policy's vocabulary,
 * [TSON-DATA] §8.2, §9.1) -- plus {@link #fetch}, their raw source text, straight off this module's own classpath. The
 * third library, temporal, is its own module's, {@code ltr8-tson-temporal}, which holds its identity and its text.
 * Each document's root holds the vocabulary an author writes, and its machinery sits under open nested maps: the
 * kernel's under six ({@link KernelNames}), the libraries' constructors under {@code numeric}, {@code temporal} and
 * {@code net}, numeric's and net's being two of the kernel's.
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
 * serves these five alone: core.tn imports temporal.tn, so a source core.tn is loaded through serves that library's
 * text beside them.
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

    /** net's own real, published identity -- see {@code spec/m/net.tn}'s own {@code !!id}. */
    public static final String NET_ID = "https://tson.io/2027/41/m/net.tn";

    /** core's own real, published identity -- see {@code spec/m/core.tn}'s own {@code !!id}. */
    public static final String CORE_ID = "https://tson.io/2027/41/m/core.tn";

    /** policy's own real, published identity -- see {@code spec/m/policy.tn}'s own {@code !!id}. */
    public static final String POLICY_ID = "https://tson.io/2027/41/m/policy.tn";

    /**
     * The kernel's own published content-hash digest -- the {@code ?sha256=} on {@code spec/m/meta.tn}'s own {@code
     * !!id}. [TSON-SCHEMA] §10.2's "implementation-held digest": the kernel's {@link TsonLibrary} states it, so a
     * hash-pinned reference to a pre-loaded schema can be verified, and the shipped resource checked against it.
     */
    public static final String META_SHA256 = "291ddaf37566f9f084515d09626f1855d05f2cfb9413e3ce0073323f4933ddcd";

    /** numeric's own published content-hash digest -- the {@code ?sha256=} on {@code spec/m/numeric.tn}'s !!id. */
    public static final String NUMERIC_SHA256 = "3a59e33aa6e056c43133ec618a17191db36fc0bc16b2a3dfa5f614b3dd38a5f6";

    /** net's own published content-hash digest -- the {@code ?sha256=} on {@code spec/m/net.tn}'s {@code !!id}. */
    public static final String NET_SHA256 = "3cd6f1e8e26c57255a4e3e4cc07968abcb3f71ef6874f45e81c99d71e7771a3c";

    /** core's own published content-hash digest -- the {@code ?sha256=} on {@code spec/m/core.tn}'s {@code !!id}. */
    public static final String CORE_SHA256 = "f5d0aa1ad26ae5af69a7c2cd50f539b588bca0feba8ed068e083d0f3c4530515";

    /** policy's own published content-hash digest -- the {@code ?sha256=} on {@code spec/m/policy.tn}'s !!id. */
    public static final String POLICY_SHA256 = "05fb520a2e501e590fbc4d147e569e0c113d92314daf60123ed607bc55b658cb";

    private static final Map<String, String> RESOURCES = Map.of(
            CanonicalIdentity.canonicalize(META_ID), "/meta.tn",
            CanonicalIdentity.canonicalize(NUMERIC_ID), "/numeric.tn",
            CanonicalIdentity.canonicalize(NET_ID), "/net.tn",
            CanonicalIdentity.canonicalize(CORE_ID), "/core.tn",
            CanonicalIdentity.canonicalize(POLICY_ID), "/policy.tn");

    private static final String KERNEL_IDENTITY = CanonicalIdentity.canonicalize(META_ID);

    private TsonBundledSchemas() {
    }

    /**
     * Whether {@code identity} names the kernel, meta.tn, in any spelling of its identity: the one document
     * pre-loaded by special resolution ([TSON-SCHEMA] §3.4), and the test an entry's origin is put to for the entry to
     * be the kernel's own, which is what a kind and a constructor are judged by ([TSON-SCHEMA] §4.1). An entry's
     * identity is its declaring document and its path, so a member a user schema contributes to {@code meta}, or a
     * library to {@code numeric}, is no kernel entry. {@code false} for {@code null} and for a string that names no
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
            return CanonicalIdentity.canonicalize(identity).equals(KERNEL_IDENTITY);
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
     * Returns one of the five schemas' own raw source text, straight off this module's own
     * classpath -- the resources {@code tson-schema/build.gradle.kts}'s {@code processResources} task
     * copies in from the repo's own {@code spec/m/}. Matched by canonical identity, so an {@code !!import} that
     * pins its target ({@code core.tn}'s of the libraries) is served as written.
     *
     * @throws IllegalStateException if {@code uri} names none of the five
     */
    public static String fetch(String uri) {
        String resource;
        try {
            resource = RESOURCES.get(CanonicalIdentity.canonicalize(uri));
        } catch (io.ltr8.tson.base.SchemaValidationException notAnIdentity) {
            resource = null;
        }
        if (resource == null) {
            throw new IllegalStateException(
                    "'" + uri + "' is not one of this library's own bundled schemas "
                            + "(meta, numeric, net, core, policy)");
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
