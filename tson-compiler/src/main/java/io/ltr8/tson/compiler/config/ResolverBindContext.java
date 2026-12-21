package io.ltr8.tson.compiler.config;

import io.ltr8.bind.DataBindContext;
import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.base.SourcePosition;
import io.ltr8.number.Rational;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.meta.NameRef;
import io.ltr8.tson.schema.meta.ValueRef;
import io.ltr8.tson.schema.meta.Token;
import io.ltr8.tson.schema.meta.TypeRef;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The scalars the libraries state ({@link TsonLibrary#scalars()}) plus the registrations that cannot live beside
 * them -- what binding <b>this library's own resolved schema model</b> needs on top of what a consumer's classes
 * need. A form taking no libraries takes {@link StandardLibraries#ALL}.
 *
 * <p>None could travel. {@link Token}, {@link ValueRef} and {@link TypeRef} are {@code tson-schema}'s, a reference's
 * text read by {@code tson-atom}'s grammar ({@link TypeRefNameBridge}, registered for {@link NameRef} as well, since a
 * value written by its own class is described by its variant), and {@link
 * SourcePosition}'s bridge names this module's own {@code Position}, the only concrete implementation there is.
 * {@link Rational}, the {@code rational} reader's host value, is a record, which {@code ltr8-bind} would otherwise
 * bind structurally;
 * {@code numeric.rational_type}'s bounds are typed {@code rational} and held as one, while a consumer binds
 * {@code rational} through a bridge to their own type (see {@code RationalParser}). They are needed wherever a {@code
 * schema.meta} value is itself bound -- schema resolution and the resolved-form round trip -- and nowhere a
 * consumer's data goes: a consumer's own classes bind through the context the consumer supplies, which carries
 * none of them.
 *
 * <p>{@code Object} is registered as an atom in a context built here from nothing ({@link #registerDefaults}), so a
 * meta layer's host class takes a dependent field ([TSON-SCHEMA] §5.2) whole: the component receives the value a
 * schema document holds as written, of whichever type the field's sibling names. {@link #registerAbsent} leaves it to
 * the consumer's context, as for their own data: registering it there would bind any component erased to {@code
 * Object}, a type variable's among them, as whatever its value reads to, where it is otherwise refused.
 *
 * <p>So the split is by what needs it rather than by module convenience.
 */
public final class ResolverBindContext {

    private ResolverBindContext() {
    }

    /** A fresh context carrying the libraries' scalars and the schema model's own registrations. */
    public static DataBindContext defaultContext() {
        return registerDefaults(DataBindContext.builder()).build();
    }

    public static DataBindContext.Builder registerDefaults(DataBindContext.Builder builder) {
        return registerDefaults(builder, StandardLibraries.ALL);
    }

    /** {@code builder} with the scalars of {@code libraries} and the schema model's own registrations added. */
    public static DataBindContext.Builder registerDefaults(DataBindContext.Builder builder,
            List<TsonLibrary> libraries) {
        return builder.registerAtoms(List.copyOf(scalars(libraries)))
                .registerAtom(Token.class)
                .registerAtom(Rational.class)
                .registerAtom(SourcePosition.class, new SourcePositionStringBridge())
                .registerAtom(ValueRef.class, new ValueRefNameBridge())
                .registerAtom(TypeRef.class, new TypeRefNameBridge())
                .registerAtom(NameRef.class, new TypeRefNameBridge.ForName())
                .registerAtom(Object.class);
    }

    public static DataBindContext.Builder registerAbsent(DataBindContext.Builder builder) {
        return registerAbsent(builder, StandardLibraries.ALL);
    }

    /**
     * {@link #registerDefaults(DataBindContext.Builder, List)}, adding each registration only where {@code builder}
     * does not already hold it -- for a builder derived from a consumer's context, which already registers the
     * scalars it binds.
     */
    public static DataBindContext.Builder registerAbsent(DataBindContext.Builder builder,
            List<TsonLibrary> libraries) {
        for (Class<?> atom : scalars(libraries)) {
            if (!builder.registersAtom(atom)) {
                builder.registerAtom(atom);
            }
        }
        if (!builder.registersAtom(Token.class)) {
            builder.registerAtom(Token.class);
        }
        if (!builder.registersAtom(Rational.class)) {
            builder.registerAtom(Rational.class);
        }
        if (!builder.registersAtom(SourcePosition.class)) {
            builder.registerAtom(SourcePosition.class, new SourcePositionStringBridge());
        }
        if (!builder.registersAtom(ValueRef.class)) {
            builder.registerAtom(ValueRef.class, new ValueRefNameBridge())
                .registerAtom(TypeRef.class, new TypeRefNameBridge())
                .registerAtom(NameRef.class, new TypeRefNameBridge.ForName());
        }
        return builder;
    }

    /** One registration each: two libraries may state one scalar. */
    private static Set<Class<?>> scalars(List<TsonLibrary> libraries) {
        Set<Class<?>> scalars = new LinkedHashSet<>();
        for (TsonLibrary library : Objects.requireNonNull(libraries, "libraries")) {
            scalars.addAll(library.scalars());
        }
        return scalars;
    }
}
