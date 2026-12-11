package io.ltr8.internet;

/**
 * Makes the value of a reference a parse admits, from the text and the boundaries of its components: given to a parse
 * in place of {@link Iri#of}, so that the caller decides what is built. {@code Iri::of} is one.
 *
 * <p>A parse calls it once for a text it admits, after the text is read and the parser's options are judged, and
 * never for a text it refuses. A function that captures nothing and builds nothing makes a parse that allocates
 * nothing. The sequence must not be retained past the call; read from octets, it is the octets, each the character
 * of its value, every boundary counts octets, and a component beyond ASCII is its UTF-8.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface IriValue<T> {

    /**
     * The value of the reference {@code text} is over {@code [from, to)}. Each boundary is an index into
     * {@code text}, -1 where the component is absent:
     *
     * <ul>
     *   <li>the scheme is {@code [from, schemeEnd)}, {@code schemeEnd} its {@code :};</li>
     *   <li>an authority is present exactly when {@code hostFrom} is not -1, and begins after the {@code //} that
     *       follows the scheme's {@code :}, or {@code from} where there is no scheme; its userinfo ends at
     *       {@code userinfoEnd}, its {@code @}; its host is {@code [hostFrom, hostTo)}, an IP literal without its
     *       brackets, of the form {@code hostKind}, null where there is no authority; its port follows the
     *       {@code :} at {@code portAt} up to {@code pathFrom};</li>
     *   <li>the path is {@code [pathFrom, end)}, which may be empty, {@code end} the first of {@code queryAt},
     *       {@code fragmentAt} and {@code to} present;</li>
     *   <li>the query follows the {@code ?} at {@code queryAt} up to the fragment's {@code #} or {@code to};</li>
     *   <li>the fragment follows the {@code #} at {@code fragmentAt} up to {@code to}.</li>
     * </ul>
     *
     * What it returns, null included, is the parse's result.
     */
    T of(CharSequence text, int from, int to, int schemeEnd, int userinfoEnd, int hostFrom, int hostTo,
            Iri.Host.Kind hostKind, int portAt, int pathFrom, int queryAt, int fragmentAt);
}
