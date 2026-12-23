package io.ltr8.tson.schema;

import io.ltr8.tson.base.SchemaReference;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * The real, published identity of the kernel, meta.tn -- the one wait cycle a processor closes by pre-loading, every
 * name it references and the concepts that belong with them, [TSON-SCHEMA] §3.4 -- plus {@link #fetch}, its raw source
 * text, straight off this module's own classpath. Every other bundled document -- the data-format libraries, the
 * documentation library and policy, the processor policy's vocabulary -- is its own module's ({@code
 * ltr8-tson-numeric}, {@code ltr8-tson-docs}, {@code ltr8-tson-temporal} and the rest), which holds its identity and
 * its text.
 * Each document's root holds the vocabulary an author writes, and its machinery sits under open nested maps: the
 * kernel's under three ({@link KernelNames}), the libraries' constructors under {@code numeric}, {@code binary},
 * {@code temporal}, {@code net} and {@code http}, maps of their own.
 *
 * <p>Both the identity and its source text live here, in {@code tson-schema}: "what the document is" (identity) and
 * "where its content lives" (fetch) sit in the one module every consumer of it already depends on -- {@code
 * tson-compiler}'s {@code TsonCompiledVocabularyRegistry} and {@code KernelBootstrapResolver} among them, {@code
 * tson-compiler} depending on this module and never the reverse.
 *
 * <p>{@link #fetch} is a static method on a class of constants, so there is no instance to implement
 * {@link io.ltr8.tson.base.source.SchemaSource} with. Its shape is that interface's single abstract method
 * exactly -- {@code String fetch(String uri)} -- so a caller needing a {@code SchemaSource} passes the
 * method reference {@code TsonBundledSchemas::fetch}, and no adapter class exists on either side.
 */
public final class TsonBundledSchemas {

    /**
     * The kernel's own real, published identity -- see {@code meta.tn}'s own {@code !!id}. The one document
     * pre-loaded and bound to the software's revision, and the one this library's compiled-reader machinery is built
     * against.
     */
    public static final String META_ID = "https://tson.io/2027/41/m/meta.tn";

    /**
     * The kernel's own published content-hash digest -- the {@code ?sha256=} on {@code meta.tn}'s own {@code !!id}.
     * [TSON-SCHEMA] §10.2's "implementation-held digest": the kernel's {@link TsonLibrary} states it, so a hash-pinned
     * reference to a pre-loaded schema can be verified, and the shipped resource checked against it.
     */
    public static final String META_SHA256 = "6e8d8c07da9cfb6cc956291f46b88bcf064c2da59a5aeecbb42ecb8227888da2";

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
     * Returns the kernel's raw source text, straight off this module's own classpath, where it is a resource at its
     * root. Matched by canonical identity, so a reference pinning it is served as written.
     *
     * @throws IllegalStateException if {@code uri} does not name the kernel
     */
    public static String fetch(String uri) {
        if (!isKernel(uri)) {
            throw new IllegalStateException("'" + uri + "' is not this library's own bundled schema (meta)");
        }
        try (InputStream in = TsonBundledSchemas.class.getResourceAsStream("/meta.tn")) {
            if (in == null) {
                throw new IOException("/meta.tn not found on the classpath");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
