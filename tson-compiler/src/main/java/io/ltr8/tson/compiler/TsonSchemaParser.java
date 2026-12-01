package io.ltr8.tson.compiler;

import io.ltr8.tson.atom.IdentifierGrammar;
import io.ltr8.tson.compiler.stream.DocumentStart;
import io.ltr8.tson.schema.KernelNames;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.tson.base.ParseException;
import io.ltr8.tson.compiler.ast.Annotation;
import io.ltr8.tson.compiler.ast.DataValue;
import io.ltr8.tson.compiler.ast.TokenForm;
import io.ltr8.tson.compiler.ast.TokenValue;
import io.ltr8.tson.compiler.ast.schema.ApplicationRef;
import io.ltr8.tson.compiler.ast.schema.ArrayExpr;
import io.ltr8.tson.compiler.ast.schema.AtomRefinement;
import io.ltr8.tson.compiler.ast.schema.ChoiceExpr;
import io.ltr8.tson.compiler.ast.schema.ConstructionDef;
import io.ltr8.tson.compiler.ast.schema.DefinitionMark;
import io.ltr8.tson.compiler.ast.schema.DependentType;
import io.ltr8.tson.compiler.ast.schema.ElementType;
import io.ltr8.tson.compiler.ast.schema.FieldDef;
import io.ltr8.tson.compiler.ast.schema.FieldTypeExpr;
import io.ltr8.tson.compiler.ast.schema.GroupDef;
import io.ltr8.tson.compiler.ast.schema.Instance;
import io.ltr8.tson.compiler.ast.schema.MapExpr;
import io.ltr8.tson.compiler.ast.schema.NameRef;
import io.ltr8.tson.compiler.ast.schema.RecordDef;
import io.ltr8.tson.compiler.ast.schema.RecordEntry;
import io.ltr8.tson.compiler.ast.schema.RecordExpr;
import io.ltr8.tson.compiler.ast.schema.TypeExprDef;
import io.ltr8.tson.compiler.ast.schema.RemovalSet;
import io.ltr8.tson.compiler.ast.schema.SchemaDocument;
import io.ltr8.tson.compiler.ast.schema.SchemaMap;
import io.ltr8.tson.compiler.ast.schema.SchemaMapDef;
import io.ltr8.tson.compiler.ast.schema.SizeSpec;
import io.ltr8.tson.compiler.ast.schema.StructuralTypeDef;
import io.ltr8.tson.compiler.ast.schema.TupleExpr;
import io.ltr8.tson.compiler.ast.schema.TypeDef;
import io.ltr8.tson.compiler.ast.schema.TypeExpr;
import io.ltr8.tson.compiler.ast.schema.TypeRef;
import io.ltr8.tson.compiler.lexer.Token;
import io.ltr8.tson.base.CanonicalIdentity;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.compiler.lexer.TokenType;
import io.ltr8.tson.atom.number.NumberGrammar;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Parses a token stream into a {@link SchemaDocument} per the schema grammar of Part 2 §5 and its
 * ABNF (§12.1). Extends {@link TsonDataParser} to reuse the machinery Part 2 itself says it imports from
 * Part 1 §7.4 -- {@code annotation}, {@code data-value}, directive parsing, and the separator/
 * adjacency primitives -- rather than re-implementing identical grammar a second time (see {@link
 * TsonDataParser}'s own Javadoc on why it isn't {@code final}). Deliberately in the same package and
 * module as {@code TsonDataParser} and {@code Lexer}, not a separate module: the schema *grammar* is just
 * as tightly coupled to the shared lexer/compiler machinery as the data grammar is (§1.3: "higher
 * parts introduce no new tokens, no new lexer modes"), the same reasoning that already keeps the
 * lexer and structural compiler in one module. {@code tson-schema} is reserved for the *produced*
 * schema (§8 resolver output, Class 2's actual semantic layer) -- genuinely separate, later work,
 * not started yet -- not for this grammar layer.
 *
 * <p>This is a grammar-only compiler: it builds the AST of {@link io.ltr8.tson.compiler.ast.schema}
 * faithfully from source text and does not resolve, validate, or desugar anything (no namespace
 * lookups, no resolved entries, no IS-A computation -- all §8 concerns).
 * "Building the schema" here means the grammar layer only.
 */
public final class TsonSchemaParser extends TsonDataParser {

    /**
     * Every {@link SchemaMap.Declaration} built during this parse, keyed by reference identity --
     * same reasoning as {@link #positions} (inherited from {@link TsonDataParser}), a separate
     * table because {@code SchemaMap.Declaration} is a different key type from {@code CoreValue}.
     * This is what lets a resolver look up "where was this declared" using the exact {@code
     * Declaration} object it already holds, without {@code SchemaMap.Declaration} itself carrying a
     * {@code Position} field (it's compared structurally elsewhere, same concern as {@code
     * CoreValue}).
     */
    private final Map<SchemaMap.Declaration, Position> declarationPositions = new IdentityHashMap<>();

    /**
     * Every {@link FieldDef} built during this parse, at its own name token, keyed by reference identity --
     * same table shape and same reasoning as {@link #declarationPositions}, one level finer. What lets a read
     * diagnostic that already points at {@code /person/age} position itself at {@code age} rather than at
     * {@code person}'s declaration line, which is all a per-declaration table can offer.
     */
    private final Map<FieldDef, Position> fieldPositions = new IdentityHashMap<>();

    /**
     * Where a recovered parse's problems go, and the switch between the two modes: {@code null} (the
     * {@link #parseSchemaDocument()} entry point) is fail-fast, and the first {@link ParseException}
     * leaves this class. A receiver turns on the declaration-level recovery in {@link #parseSchemaMap}.
     */
    private DiagnosticsReceiver receiver;

    /** Count of problems handed to {@link #receiver} -- the {@code ctx.reported()} idiom, for a receiver that keeps no list. */
    private int reported;

    /** This document's own {@code !!id} once read, so a recovered declaration's diagnostic can say which schema it is in. */
    private String schemaId = "";

    /** The declaration currently being parsed, or {@code ""} before its name token is reached -- the {@code /name} schema pointer a recovered diagnostic carries. */
    private String declarationInProgress = "";

    /**
     * The document's one declaration map, which every schema map's members go into, a nested map's under their paths
     * ({@link #parseMembers}).
     */
    private Map<String, SchemaMap.Declaration> declarationSink = new LinkedHashMap<>();

    /** The path a schema map nested as the value of the declaration being parsed gives its members: its name and a dot. */
    private String declarationPrefix = "";

    /** The types the declaration being parsed wrote in its parameter list, by parameter name ({@link #parseTypeParam}). */
    private Map<String, TypeExpr> parameterTypes = new LinkedHashMap<>();

    private final String source;

    /** {@link #contentHash}'s answer once asked: hashed once, whichever of a caller or the parse asks first. */
    private Optional<String> contentHash;

    public TsonSchemaParser(String source) {
        super(source);
        this.source = source;
    }

    /**
     * The document's content hash ([TSON-DATA] §2.2.1), empty where its first line has no terminator. Answered from
     * the text before any of it is parsed, so a caller holding a pinned reference can verify the content before using
     * it; the parsed {@link SchemaDocument} carries the same value.
     */
    public Optional<String> contentHash() {
        if (contentHash == null) {
            contentHash = TsonContentHash.sha256IfAddressable(source.getBytes(StandardCharsets.UTF_8));
        }
        return contentHash;
    }

    /** Every {@link SchemaMap.Declaration} built by {@link #parseSchemaDocument()}, mapped to its own name token's start {@link Position} -- see {@link #declarationPositions}'s own Javadoc for why this is identity-keyed. */
    public Map<SchemaMap.Declaration, Position> declarationPositions() {
        return Collections.unmodifiableMap(declarationPositions);
    }

    /**
     * Everything this parse recorded about where things sit in the source, as the one carrier the resolver
     * chain threads -- see {@link SchemaPositions}.
     */
    public SchemaPositions schemaPositions() {
        return new SchemaPositions(new IdentityHashMap<>(declarationPositions), new IdentityHashMap<>(fieldPositions),
                new IdentityHashMap<>(), SchemaPositions.identitySet(java.util.Set.of()));
    }

    /** Parses fail-fast: the first syntax error anywhere in the document leaves as a {@link ParseException}. */
    public SchemaDocument parseSchemaDocument() {
        // Only recovery can empty this, and recovery needs a receiver, which this entry point never sets.
        return parseDocumentBody().orElseThrow();
    }

    /**
     * Parses reporting every <em>declaration</em>'s syntax error to {@code receiver} instead of throwing at the
     * first, so an author sees all of them in one pass -- the parse-phase peer of what resolution and linking
     * already do. Panic-mode recovery: a failed declaration is reported, its remaining tokens are skipped to the
     * next {@code name =>} back at schema-map depth, and parsing resumes there.
     *
     * <p><b>A parse that reported anything hands back no document at all</b> ({@link Optional#empty()}), even
     * though the declarations around the broken ones did parse. A half-document is not a thing a later phase
     * can use: resolving it reports every reference to a dropped declaration as unresolved, on top of the
     * syntax error that is the real problem, and §8.1's error categories are per layer precisely so a layer's
     * verdict is not second-guessed by the next one. The surviving nodes exist only to keep parsing.
     *
     * <p><b>Two failures are not recoverable and still throw.</b> A malformed <em>header</em> (a retired or ill-placed
     * directive, a directive argument that isn't a URI, a root not tagged {@code !schema}) has no following construct
     * to resynchronise on -- the schema map has not started. And a token that will not <em>lex</em> raises {@link
     * io.ltr8.tson.compiler.lexer.LexException} from underneath this recovery, since resynchronising means reading the
     * very tokens that don't exist; the lexer being fail-fast is the floor on how much of a broken document this can
     * report ({@code STRUCTURED-OUTPUT.md} tracks it).
     */
    public Optional<SchemaDocument> parseSchemaDocument(DiagnosticsReceiver receiver) {
        this.receiver = receiver;
        Optional<SchemaDocument> document = parseDocumentBody();
        return reported > 0 ? Optional.empty() : document;
    }

    /**
     * This document's {@code !!id} canonicalized (§2.2.1) so a parse diagnostic's {@code schemaId} matches the
     * one every later phase reports under, <b>falling back to the id as written</b> when it does not canonicalize.
     * A non-canonical id is a real error, but it is the resolver's to report; raising it from the grammar layer
     * would replace a syntax diagnostic the author can act on with a different complaint about a different line.
     */
    private static String canonicalIdOrAsWritten(String id) {
        try {
            return CanonicalIdentity.canonicalize(id);
        } catch (SchemaValidationException e) {
            return id;
        }
    }

    /** How many problems {@link #parseSchemaDocument(DiagnosticsReceiver)} reported -- zero meaning the document parsed clean. */
    public int reported() {
        return reported;
    }

    private Optional<SchemaDocument> parseDocumentBody() {
        // §2.2's header comes off the stream's first event, exactly as a data document's does -- one
        // implementation of that grammar, not one per conformance class. What differs is the verdict, which
        // is this parser's: a schema document's root is tagged `!schema`, where a data document's need not be.
        DocumentStart start = documentStart();
        final Optional<String> id = start.id();
        id.ifPresent(value -> schemaId = canonicalIdOrAsWritten(value));

        Optional<SchemaMap> body = parseSchemaMap();

        if (!check(TokenType.EOF)) {
            throw parseError("unexpected content after the schema map: " + describe(peek()));
        }
        return body.map(map -> new SchemaDocument(id, start.imports(), map, contentHash()));
    }

    // ── Schema Map (§2.1, §12.1) ─────────────────────────────────────────

    /**
     * Empty only when recovery reported every declaration there was, leaving nothing §2.1's at-least-one rule
     * could be satisfied with -- {@link #parseSchemaDocument(DiagnosticsReceiver)} already discards the
     * document in that case, so there is no map to build and nothing that would read it.
     */
    private Optional<SchemaMap> parseSchemaMap() {
        List<Annotation> annotations = parseAnnotationList();
        expectSchemaTag();
        Map<String, SchemaMap.Declaration> declarations = new LinkedHashMap<>();
        declarationSink = declarations;
        parseMembers("");
        return declarations.isEmpty() ? Optional.empty() : Optional.of(new SchemaMap(annotations, declarations));
    }

    /**
     * A schema map's braced members, from its opening {@code '{'} to its closing {@code '}'}, each put into the
     * document's one declaration map ({@link #declarationSink}) under {@code prefix} plus its own name: the root's
     * under their names, a nested map's under their paths ({@link SchemaMapDef}). Returns the members' own names in
     * the order written; one a recovered parse reported is left out.
     */
    private List<String> parseMembers(String prefix) {
        expect(TokenType.LBRACE, "a schema map's opening '{'");
        if (check(TokenType.RBRACE)) {
            throw parseError("a schema map requires at least one declaration; '{}' is not permitted here (§2.1)");
        }
        int mapDepth = nesting();
        List<String> members = new ArrayList<>();
        boolean more = true;
        while (more) {
            try {
                SchemaMap.Declaration declaration = parseDeclaration(prefix);
                putDeclaration(declarationSink, declaration);
                members.add(declaration.name().substring(prefix.length()));
                more = consumeSeparatorOrCloseCheck(TokenType.RBRACE);
            } catch (ParseException e) {
                if (receiver == null) {
                    throw e;
                }
                report(e);
                more = recoverToNextDeclaration(mapDepth);
            }
        }
        expect(TokenType.RBRACE, "a schema map's closing '}'");
        return members;
    }

    /**
     * The root's {@code !schema} tag ([TSON-DATA] §2.2): what makes the document a schema. It names the kernel root's
     * {@code schema}, an alias of {@code meta.schema}, resolved against the pre-loaded kernel whatever the document
     * imports, so the grammar matches it as a spelling ({@link DocumentStart#SCHEMA_TAG}): which grammar the payload
     * takes is decided before any name is looked up. A document without it is data, and handing one to a schema
     * parser is a syntax error naming the rule.
     */
    private void expectSchemaTag() {
        if (!check(TokenType.BANG)) {
            throw parseError("a schema document's root is tagged '!" + DocumentStart.SCHEMA_TAG + "' "
                    + "([TSON-DATA] §2.2); this document's root is not, which makes it a data document");
        }
        Token bang = advance();
        Token name = peek();
        if (name.type() != TokenType.UNQUOTED || !bang.end().equals(name.start())
                || !DocumentStart.SCHEMA_TAG.equals(name.text())) {
            throw parseError("a schema document's root is tagged '!" + DocumentStart.SCHEMA_TAG + "' "
                    + "([TSON-DATA] §2.2), found '!' followed by " + describe(name));
        }
        advance();
    }

    /** Hands one recovered declaration's syntax error to {@link #receiver}, pointed at the declaration it was found in. */
    private void report(ParseException e) {
        reported++;
        receiver.report(TsonDiagnostics.ofSchemaSyntaxError(schemaId, declarationInProgress, e));
    }

    /**
     * Panic-mode resynchronisation after a reported declaration: discards tokens until the next declaration
     * begins, returning {@code true} if one does and {@code false} at the schema map's own {@code }} or at
     * end of input.
     *
     * <p><b>A declaration start is {@code name =>} back at {@code mapDepth}, and nothing else.</b> Two tokens
     * decide it unambiguously, which is exactly the lookahead this stream has. The looser candidates were
     * rejected: a bare name is most of a broken declaration's own wreckage, and a leading {@code @} is equally
     * an annotation on a field. The cost of the strict rule is that an annotated declaration resynchronises at
     * its <em>name</em>, so the recovered node loses annotations the author wrote -- harmless, since a document
     * that reported here is discarded whole.
     *
     * <p><b>Depth is the cursor's, not a tally kept here</b> ({@link TsonDataStream#nesting()}): a declaration
     * failing inside a record body leaves the cursor on that <em>record's</em> closing brace, and a local
     * counter starting at zero would read it as the schema map's own and stop one declaration in.
     */
    private boolean recoverToNextDeclaration(int mapDepth) {
        declarationInProgress = "";
        while (true) {
            if (check(TokenType.EOF)) {
                return false;
            }
            if (nesting() == mapDepth) {
                if (check(TokenType.RBRACE)) {
                    return false;
                }
                if (check(TokenType.UNQUOTED) && peekSecond().type() == TokenType.MAP_ARROW) {
                    return true;
                }
            }
            advance();
        }
    }

    private void putDeclaration(Map<String, SchemaMap.Declaration> declarations, SchemaMap.Declaration declaration) {
        declarations.put(declaration.name(), declaration);
    }

    private SchemaMap.Declaration parseDeclaration(String prefix) {
        List<Annotation> nameAnnotations = parseAnnotationList();
        Position namePosition = peek().start();
        String name = prefix + expectTypeName("a declaration name");
        declarationInProgress = name;
        declarationPrefix = name + ".";
        expect(TokenType.MAP_ARROW, "a declaration's '=>'");
        List<Annotation> typeDefAnnotations = parseAnnotationList();
        Position markPosition = peek().start();
        Optional<DefinitionMark> mark = parseDefinitionMarkOpt();
        parameterTypes = new LinkedHashMap<>();
        TypeDef typeDef = parseTypeDef(mark);
        if (mark.isPresent() && !(typeDef instanceof StructuralTypeDef)) {
            throw new ParseException("'" + mark.get().word() + "' marks a record definition -- a record body, a"
                    + " composition or a subtraction -- and none follows it (§5.2, §12.1)", markPosition);
        }
        SchemaMap.Declaration declaration = new SchemaMap.Declaration(nameAnnotations, name, typeDefAnnotations,
                typeDef, parameterTypes);
        declarationPositions.put(declaration, namePosition);
        declarationInProgress = "";
        return declaration;
    }

    // ── Type Definitions (§5, §12.1) ─────────────────────────────────────

    /**
     * {@code [definition-mark ws]} at the head of a type definition (§12.1) -- {@code abstract} or {@code
     * final}, the words that say how a record may be realised. Empty where the declaration writes neither,
     * which is OPEN and has no spelling. That a record definition follows is checked once the type definition is
     * read, since only a brace's dispatch or the tokens after a name tell one from a map, an alias or an application.
     *
     * <p><b>The words are marks here unconditionally, and that is the whole of the reservation.</b> They are
     * ordinary identifiers at every other position -- a declaration name, a field name, a field's type, an
     * annotation name, a type argument -- so no name leaves the namespace and [TSON-DATA] §7.4's "no reserved
     * words" stands. What a schema declaring {@code abstract => { … }} gives up is naming it as a whole
     * declaration body ({@code pet => abstract}), which the second branch below says outright rather than
     * leaving to the type-ref parse and a puzzling error two tokens later.
     *
     * <p>Deciding on the word alone is what keeps the marked composition writable: {@code mid => abstract base
     * & { … }} and {@code pet => abstract} differ only in what follows the head, so a conditional reading
     * would have to give one of them up, and an abstract link in a chain is worth more than an alias to a type
     * called {@code abstract}.
     */
    private Optional<DefinitionMark> parseDefinitionMarkOpt() {
        if (!check(TokenType.UNQUOTED)) {
            return Optional.empty();
        }
        Optional<DefinitionMark> mark = DefinitionMark.of(peek().text());
        if (mark.isEmpty()) {
            return Optional.empty();
        }
        advance();
        if (check(TokenType.UNQUOTED) && DefinitionMark.of(peek().text()).isPresent()) {
            throw parseError("'" + mark.get().word() + "' and '" + peek().text() + "' on one declaration -- a"
                    + " record states how it may be realised once, and the marks are alternatives rather than"
                    + " companions (§5.2)");
        }
        if (check(TokenType.UNQUOTED) && peekSecond().type() == TokenType.MAP_ARROW) {
            // The next declaration's own name, so this one's definition is missing. It has to be caught here:
            // an identifier does open a type-def, so nothing downstream would notice before the map loop hits
            // an unexpected `=>` two tokens later.
            throw missingDefinition(mark.get());
        }
        return mark;
    }

    /**
     * A declaration that wrote a mark and then no type definition. The mark is the reading, so the diagnostic
     * names what the author most likely meant instead: the one thing the two words give up at this position.
     */
    private ParseException missingDefinition(DefinitionMark mark) {
        return parseError("'" + mark.word() + "' here marks how the type that follows may be realised (§5.2),"
                + " and no definition follows -- a type or parametric record named '" + mark.word() + "' may be"
                + " declared and referenced anywhere else, but not named as a whole declaration body");
    }

    /** Whether the cursor is on a token that can open a {@code type-def} (§12.1) -- the five alternatives' heads. */
    private boolean startsTypeDef() {
        return check(TokenType.BANG) || check(TokenType.LBRACE) || check(TokenType.LPAREN)
                || check(TokenType.LBRACKET) || check(TokenType.UNQUOTED);
    }

    private TypeDef parseTypeDef(Optional<DefinitionMark> mark) {
        // The parameter list comes first, so one token then decides the alternative: `!` with no parameters
        // is an instance or an atom refinement, `!` with parameters an instance carrying them (§12.1). `<` only
        // ever starts a parameter list, so consuming it costs no lookahead.
        List<String> typeParams = parseTypeParamsOpt();
        if (mark.isPresent() && !startsTypeDef()) {
            // Reached both by a bare `pet => abstract` and by `pet => abstract<text>`, which applies a
            // parametric record of that name. The second cannot be caught where the mark is read, since `abstract <T>
            // { … }` opens identically; what separates them is whether a definition follows the parameters.
            throw missingDefinition(mark.get());
        }

        if (check(TokenType.BANG)) {
            return parseAtomRefinementOrInstance(typeParams);
        }

        if (check(TokenType.LBRACE)) {
            return braceTypeDef(mark, typeParams);
        }
        if (check(TokenType.LPAREN)) {
            return new TypeExprDef(typeParams, parseTypeRef());
        }
        if (check(TokenType.LBRACKET)) {
            return new TypeExprDef(typeParams, parseBracket());
        }

        TypeRef head = parseTypeRefHead();
        if (check(TokenType.CARET)) {
            String written = switch (head) {
                case NameRef name -> name.name();
                case ApplicationRef generic -> generic.name() + "<...>";
            };
            throw parseError("'^' follows '!name' and takes values (§5.5, §5.7), and '" + written + "' has no '!': "
                    + "a record's fields are restated in a composition, '" + written + " & { ... }' (§5.8)");
        }
        if (check(TokenType.AMPERSAND) || check(TokenType.MINUS)) {
            return new StructuralTypeDef(mark, typeParams, parseConstructionDefContinuation(head));
        }
        if (check(TokenType.LBRACE)) {
            throw parseError("expected '&' (composition) after a bare type-ref, found '{'");
        }
        return new TypeExprDef(typeParams, head);
    }

    /** A brace at a type-def position: a record body is the declaration's structural-def, a map its type-expr. */
    private TypeDef braceTypeDef(Optional<DefinitionMark> mark, List<String> typeParams) {
        TypeExpr form = parseBraceType();
        return form instanceof RecordExpr record ? new StructuralTypeDef(mark, typeParams, record.body())
                : new TypeExprDef(typeParams, form);
    }

    /**
     * §12.2's brace dispatch, one rule at every position a brace opens a type: a record body or the map sugar. The
     * token is consumed and the decision made on what follows -- the consume-one-then-inspect idiom [TSON-DATA] §2.8
     * already fixes for the data grammar's own brace, within the same budget of one consumed token plus one of
     * lookahead. {@code '}'} (the empty record), {@code '('} (a leading field group) and {@code '@'} (§6 annotations,
     * which the map sugar admits nowhere inside its braces) commit to a record; a name followed by {@code '=>'}, or by
     * {@code '<'} opening a generic key's arguments, commits to a map, and so does an adjacent {@code '!'}, so the key
     * refuses {@code kind!} by name rather than as a field missing its {@code ':'}. A name followed by anything else is
     * a record whose field is missing its {@code ':'}, and {@link #parseFieldDef} names it as one. A brace or bracket
     * opens neither, a key being a name.
     */
    private TypeExpr parseBraceType() {
        expect(TokenType.LBRACE, "a record body's or map type's opening '{'");
        if (check(TokenType.LBRACE) || check(TokenType.LBRACKET)) {
            throw parseError("a map type's key is a type name (§5.3), and " + describe(peek()) + " opens a type "
                    + "written in place, which no key is: declare the key type under a name and write that name");
        }
        if (braceOpensMap()) {
            return parseMapBody();
        }
        return new RecordExpr(parseRecordBody());
    }

    /** The dispatch decision itself, with the {@code '{'} already consumed -- see {@link #parseBraceType}. */
    private boolean braceOpensMap() {
        return check(TokenType.UNQUOTED)
                && (peekSecond().type() == TokenType.MAP_ARROW || peekSecond().type() == TokenType.LESS_THAN
                        || peekSecond().type() == TokenType.BANG && peek().adjacentTo(peekSecond()));
    }

    /**
     * {@code "!schema" ws schema-map} as a declaration's value ({@link SchemaMapDef}): a schema map nested as an entry,
     * its members declarations of this document under their paths. The tag names what the root's does
     * ({@link #expectSchemaTag}), the pre-loaded kernel's {@code schema} or its target by path, {@code meta.schema}, and
     * is matched as a spelling for the same reason: it decides that the payload is the schema grammar's and never a
     * data map, before any name is looked up, so no declaration of this document can capture it. A schema map is a
     * value and takes no parameters.
     */
    private TypeDef nestedSchemaMap(List<String> typeParams) {
        if (!typeParams.isEmpty()) {
            throw parseError("'!" + DocumentStart.SCHEMA_TAG + " { ... }' is a schema map nested as an entry, a "
                    + "value, and takes no type parameters");
        }
        String prefix = declarationPrefix;
        String declaration = declarationInProgress;
        List<String> members = parseMembers(prefix);
        declarationInProgress = declaration;
        declarationPrefix = prefix;
        return new SchemaMapDef(members);
    }

    private TypeDef parseAtomRefinementOrInstance(List<String> typeParams) {
        Token bang = expect(TokenType.BANG, "an atom refinement or constructor application ('!name')");
        Token name = peek();
        if (name.type() != TokenType.UNQUOTED) {
            throw mismatch("a type name immediately after '!'");
        }
        if (!bang.end().equals(name.start())) {
            throw parseError("'!' must be immediately adjacent to the type name (no whitespace)");
        }
        advance();
        requireQualifiedName(name);
        String target = name.text();

        // A nested schema map is tagged `!schema`, the kernel root's alias the root's tag names, or by its target's
        // path, `!meta.schema`, as resolved output writes it: one grammar for both (see nestedSchemaMap).
        if ((DocumentStart.SCHEMA_TAG.equals(target) || KernelNames.SCHEMA.equals(target))
                && check(TokenType.LBRACE)) {
            return nestedSchemaMap(typeParams);
        }
        if (check(TokenType.CARET)) {
            // §12.1 gives `atom-refinement` no parameter list: a refinement of an atom instance has no
            // parameter to take, so the two forms are told apart here rather than by a production of their
            // own.
            if (!typeParams.isEmpty()) {
                throw parseError("a parameterized atom refinement is not a type-def (§12.1): '^' takes no type "
                        + "parameters, since a refinement of an atom instance has none to bind");
            }
            advance();
            // atom-refinement = "!" qualified-name ws "^" ws record-def (§12.1) -- a braced record of constraint
            // bindings, and nothing wider. The `^` has already committed this production and the grammar
            // does not backtrack, so anything but a brace is this production's own error rather than a
            // fall-through to `instance`, whose payload could not start with `^` either.
            if (!check(TokenType.LBRACE)) {
                throw mismatch("'{' -- an atom refinement's body is a braced record of constraint "
                        + "bindings (§5.5), never a bare value, a second type-ref or an annotation");
            }
            return new AtomRefinement(target, new DataValue(List.of(), Optional.empty(), parseCoreValue()));
        }
        // instance = [type-params] "!" qualified-name ws core-value (§12.1) -- see Instance's own Javadoc. The
        // constructor name goes straight into the wrapping DataValue's own typeRef; there is no room in this
        // production for the payload to carry further annotations or a second, competing type-ref.
        return new Instance(typeParams, new DataValue(List.of(), Optional.of(target), parseCoreValue()));
    }

    /**
     * Supertype chain, trailing body, and removal set (§5.8, §5.9). {@code first} is already
     * consumed. On each {@code &}, one token of lookahead decides whether {@code {} } terminates
     * the chain as the trailing body or another supertype follows -- see {@code ConstructionDef}'s own
     * Javadoc; §12.1's {@code construction-def} draws its operands from {@code supertype-ref} and admits the
     * trailing {@code record-def} on each alternative.
     */
    private ConstructionDef parseConstructionDefContinuation(TypeExpr first) {
        List<TypeExpr> supertypes = new ArrayList<>();
        supertypes.add(first);
        Optional<RecordDef> body = Optional.empty();
        while (check(TokenType.AMPERSAND)) {
            advance();
            if (check(TokenType.LBRACE)) {
                body = Optional.of(parseRecordDef());
                break;
            }
            supertypes.add(parseTypeRef());
        }
        Optional<RemovalSet> removal = Optional.empty();
        if (check(TokenType.MINUS)) {
            // §12.3: "-" MUST be separated from the preceding token by whitespace. After an
            // unquoted supertype name the lexer already guarantees this (otherwise the hyphen
            // would have been absorbed into the name, per the same footgun as data-grammar's
            // "-"/continuation rule) -- but after a construction's closing "}" it does not, since
            // "}" isn't an unquoted-continuation character either way, so this check is only ever
            // load-bearing in that second case.
            Position beforeMinus = lastTokenEnd();
            if (beforeMinus.equals(peek().start())) {
                throw parseError("a removal clause's '-' must be separated from the preceding token "
                        + "by whitespace (otherwise it would be absorbed into a hyphenated name)");
            }
            removal = Optional.of(parseRemovalSet());
        }
        return new ConstructionDef(supertypes, body, removal);
    }

    private RemovalSet parseRemovalSet() {
        expect(TokenType.MINUS, "a removal clause's '-'");
        expect(TokenType.LBRACE, "a removal set's opening '{'");
        List<String> names = new ArrayList<>();
        names.add(expectDeclaredFieldName("a removed field name").text());
        while (consumeSeparatorOrCloseCheck(TokenType.RBRACE)) {
            names.add(expectDeclaredFieldName("a removed field name").text());
        }
        expect(TokenType.RBRACE, "a removal set's closing '}'");
        return new RemovalSet(names);
    }

    // ── Records, Fields, Groups (§5.2, §5.11, §12.1) ─────────────────────

    private RecordDef parseRecordDef() {
        expect(TokenType.LBRACE, "a record body's opening '{'");
        return parseRecordBody();
    }

    /**
     * {@link #parseRecordDef} past its opening {@code '{'} -- {@link #parseBraceType} consumes that token
     * before it knows which construct it opened.
     */
    private RecordDef parseRecordBody() {
        List<RecordEntry> entries = new ArrayList<>();
        if (!check(TokenType.RBRACE)) {
            entries.add(parseRecordEntry());
            while (consumeSeparatorOrCloseCheck(TokenType.RBRACE)) {
                entries.add(parseRecordEntry());
            }
        }
        expect(TokenType.RBRACE, "a record body's closing '}'");
        return new RecordDef(entries);
    }

    private RecordEntry parseRecordEntry() {
        List<Annotation> annotations = parseAnnotationList();
        if (check(TokenType.LPAREN)) {
            return parseGroupDef(annotations);
        }
        return parseFieldDef(annotations);
    }

    private FieldDef parseFieldDef(List<Annotation> annotations) {
        // Taken before the token is consumed, exactly as a declaration's own name position is.
        Position namePosition = peek().start();
        Token name = expectDeclaredFieldName("a record field name");
        // The name's `?`: the key may be omitted (§5.2). `?` is always a token of its own, so `a?:` needs no
        // lexer change, and adjacency is what keeps `a ?:` from reading as the same mark.
        boolean omittable = consumeAdjacentQuestion();
        if (check(TokenType.MAP_ARROW)) {
            throw parseError("a record body's entries are 'name: type'; '=>' begins a map type only where a "
                    + "type is expected (§12.2), not in a composition tail or a constructor vocabulary");
        }
        expect(TokenType.COLON, "a record field's ':'");

        Optional<FieldDef.FieldType> type = Optional.empty();
        Optional<FieldDef.Modifier> modifier = Optional.empty();
        if (check(TokenType.TILDE) || check(TokenType.EQUAL)) {
            modifier = Optional.of(parseFieldModifier());
        } else {
            FieldTypeExpr ref = parseFieldType();
            boolean voidable = consumeAdjacentQuestion();
            type = Optional.of(new FieldDef.FieldType(ref, voidable));
            if (check(TokenType.TILDE) || check(TokenType.EQUAL)) {
                modifier = Optional.of(parseFieldModifier());
            }
        }
        FieldDef field = new FieldDef(annotations, name.text(), omittable, type, modifier);
        fieldPositions.put(field, namePosition);
        return field;
    }

    private FieldDef.Modifier parseFieldModifier() {
        FieldDef.Modifier.Kind kind = check(TokenType.TILDE) ? FieldDef.Modifier.Kind.DEFAULT : FieldDef.Modifier.Kind.FIXED;
        advance();

        FieldDef.Modifier.Value value;
        if (kind == FieldDef.Modifier.Kind.FIXED && check(TokenType.QUESTION)) {
            // `=?`: pinned by the members rather than here -- the discriminator spelling (§5.2).
            advance();
            return new FieldDef.Modifier(kind, new FieldDef.Modifier.Value.Deferred());
        }
        if (check(TokenType.VOID)) {
            advance();
            value = new FieldDef.Modifier.Value.Absent();
        } else {
            Token t = peek();
            TokenForm form = switch (t.type()) {
                case UNQUOTED -> TokenForm.UNQUOTED;
                case SINGLE_LINE_STRING -> TokenForm.SINGLE_LINE_QUOTED;
                case MULTI_LINE_STRING -> TokenForm.MULTI_LINE_QUOTED;
                default -> throw mismatch(kind == FieldDef.Modifier.Kind.DEFAULT
                        ? "a scalar token or the void sentinel '_' after '~'"
                        : "a scalar token, the void sentinel '_', or '?' after '='");
            };
            advance();
            if (form == TokenForm.UNQUOTED && check(TokenType.BANG) && t.adjacentTo(peek())) {
                throw dependentTypeOffAFieldsType(t);
            }
            value = new FieldDef.Modifier.Value.Literal(recordPosition(new TokenValue(t.text(), form), t.start()));
        }
        return new FieldDef.Modifier(kind, value);
    }

    /**
     * {@code group-def} (§5.11): {@code |} separates options, and the members of one option
     * are separated as a record body's entries are. The grammar refuses a group that restates what plain fields
     * or another group already state, so each presence rule has one spelling ({@link #checkGroupShape}).
     */
    private GroupDef parseGroupDef(List<Annotation> annotations) {
        Position start = peek().start();
        expect(TokenType.LPAREN, "a field group's opening '('");
        List<List<GroupDef.Member>> options = new ArrayList<>();
        options.add(parseGroupOption());
        while (check(TokenType.PIPE)) {
            advance();
            options.add(parseGroupOption());
        }
        expect(TokenType.RPAREN, "a field group's closing ')'");
        GroupDef.Quantifier quantifier = consumeAdjacent(TokenType.QUESTION) ? GroupDef.Quantifier.AT_MOST_ONE
                : consumeAdjacent(TokenType.PLUS) ? GroupDef.Quantifier.AT_LEAST_ONE
                : GroupDef.Quantifier.EXACTLY_ONE;
        if (quantifier != GroupDef.Quantifier.EXACTLY_ONE && (check(TokenType.QUESTION) || check(TokenType.PLUS))
                && lastTokenEnd().equals(peek().start())) {
            throw parseError("a field group takes one mark after its ')': '?' for at most one option, or '+' for "
                    + "at least one of its members (§5.11)");
        }
        GroupDef group = new GroupDef(annotations, options, quantifier);
        checkGroupShape(group, start);
        return group;
    }

    private List<GroupDef.Member> parseGroupOption() {
        List<GroupDef.Member> members = new ArrayList<>();
        members.add(parseGroupMember());
        while (!check(TokenType.PIPE) && !check(TokenType.RPAREN) && !check(TokenType.EOF)) {
            if (check(TokenType.COMMA)) {
                advance();
            }
            members.add(parseGroupMember());
        }
        return members;
    }

    private GroupDef.Member parseGroupMember() {
        List<Annotation> annotations = parseAnnotationList();
        Token name = expectDeclaredFieldName("a field group member's name");
        // Optional once the member's option is chosen: the option, not the record, is what the mark is about.
        boolean omittable = consumeAdjacentQuestion();
        expect(TokenType.COLON, "a field group member's ':'");
        FieldTypeExpr type = parseFieldType();
        boolean voidable = consumeAdjacentQuestion();
        if (check(TokenType.TILDE) || check(TokenType.EQUAL)) {
            // §5.11: a member's presence is the group's, and a group does not inject, so `~`, `=` and `=?`
            // are parse errors here. Said plainly, because the next token to be read is `|` or `)` and the
            // failure would otherwise be reported as a malformed group.
            throw parseError("a field group member takes no value modifier -- §5.11 gives the group a "
                    + "member's presence, so none of them takes a default, a pin, or the discriminator mark "
                    + "'=?', whose field must be required");
        }
        return new GroupDef.Member(annotations, name.text(), omittable, type, voidable);
    }

    /**
     * The shapes a group may take (§5.11), each refused with the spelling it restates:
     * <ul>
     *   <li>the only member of an option takes no {@code ?}, being present exactly when its option is chosen;
     *   <li>{@code +} takes options of one field each, at least two of them;
     *   <li>a group of one option is {@code ?}, with at least two members and one of them unmarked. A bare one
     *       is plain fields, or with every member marked the {@code +} group; a {@code ?} one with a single
     *       member, or with every member marked, is plain optional fields.
     * </ul>
     */
    private static void checkGroupShape(GroupDef group, Position start) {
        for (List<GroupDef.Member> option : group.options()) {
            if (option.size() == 1 && option.getFirst().omittable()) {
                throw new ParseException("'" + option.getFirst().name() + "' is the only member of its option, "
                        + "so the '?' on its name changes nothing -- it is present exactly when its option is "
                        + "chosen (§5.11); write it without the '?'", start);
            }
        }
        List<GroupDef.Member> members = group.members();
        String names = String.join(", ", members.stream().map(GroupDef.Member::name).toList());
        if (group.quantifier() == GroupDef.Quantifier.AT_LEAST_ONE) {
            if (group.options().stream().anyMatch(option -> option.size() > 1)) {
                throw new ParseException("a '+' group's options are single fields, at least one of them present "
                        + "-- an option holding several fields belongs to a bare or '?' group (§5.11)", start);
            }
            if (members.size() < 2) {
                throw new ParseException("a '+' group needs at least two members -- at least one of a single "
                        + "field is that field, required (§5.11)", start);
            }
            return;
        }
        if (group.options().size() > 1) {
            return;
        }
        boolean anyUnmarked = members.stream().anyMatch(member -> !member.omittable());
        if (group.quantifier() == GroupDef.Quantifier.EXACTLY_ONE) {
            throw new ParseException(anyUnmarked
                    ? "a bare group of one option states plain fields -- its option is always chosen, so its "
                            + "unmarked members are required and its marked ones optional; declare (" + names
                            + ") as fields (§5.11)"
                    : "a bare group of one option whose members are all marked admits at least one of them -- "
                            + "write it with '+', each member its own option: (" + String.join(" | ",
                            members.stream().map(GroupDef.Member::name).toList()) + ")+ (§5.11)", start);
        }
        if (members.size() < 2 || !anyUnmarked) {
            throw new ParseException("a '?' group of one option " + (members.size() < 2 ? "and one member"
                    : "whose members are all marked") + " admits each member independently -- declare ("
                    + names + ") as optional fields (§5.11)", start);
        }
    }

    // ── Type References (§5.3, §12.1) ────────────────────────────────────

    /**
     * A type-ref position (§5.3): a field's type, a group member's type, a choice variant, an inline element,
     * a type argument. <b>{@code !} is rejected here by name rather than by falling through to "expected a
     * type reference"</b> -- writing the refinement inline ({@code quantity: !integer ^ { min: 1 }}) is the
     * natural first attempt, and the grammar's answer (declare it under its own name, reference it by name)
     * is a one-line fix an author cannot guess from a token-level complaint.
     */
    private TypeExpr parseTypeRef() {
        if (check(TokenType.LPAREN)) {
            return parseChoiceRef();
        }
        if (check(TokenType.LBRACKET)) {
            return parseBracket();
        }
        if (check(TokenType.LBRACE)) {
            return parseBraceType();
        }
        if (check(TokenType.BANG)) {
            throw parseError("an atom refinement or constructor application is not permitted at a type-ref "
                    + "position (§5.3); declare a named type instead (e.g. 'quantity_t => !integer ^ { min: 1 }') "
                    + "and reference it by name");
        }
        return parseTypeRefHead();
    }

    /**
     * A record field's or a field group member's type: a type-ref, or {@code kind!}, a {@link DependentType}, which
     * the grammar admits here and nowhere else (§5.2, §12.1). One token of lookahead after the name decides it.
     */
    private FieldTypeExpr parseFieldType() {
        if (check(TokenType.UNQUOTED) && peekSecond().type() == TokenType.BANG && peek().adjacentTo(peekSecond())) {
            return parseDependentType(advance());
        }
        if (check(TokenType.SINGLE_LINE_STRING) && peekSecond().type() == TokenType.BANG
                && peek().adjacentTo(peekSecond())) {
            throw parseError("a dependent field's '!' follows the name of a field of the same record, one unquoted "
                    + "identifier, and a quoted token is none (§12.1)");
        }
        return inPlace(parseTypeRef());
    }

    /**
     * A type at a slot, past which nothing composes or subtracts: those are written at a declaration and never in
     * place (§5.2), since what they make would be named by nothing. {@code at: point & { z: int32 }} is refused naming
     * the declaration to write, and so is a name followed by {@code '{'}, the same reach without the operator, or a
     * definition mark, which marks a declaration alone. A {@code '^'} there is refused as at a declaration: it follows
     * {@code !name}.
     */
    private TypeExpr inPlace(TypeExpr written) {
        if (check(TokenType.CARET)) {
            throw parseError("'^' follows '!name' and takes values (§5.5, §5.7), and a record's fields are restated "
                    + "in a composition, declared under a name ('my_type => base & { ... }') and named here (§5.2)");
        }
        String operator = check(TokenType.AMPERSAND) ? "&" : check(TokenType.MINUS) ? "-" : null;
        if (operator != null) {
            String what = operator.equals("&") ? "composes a type, and a composition"
                    : "removes fields from a type, and a subtraction";
            throw parseError("'" + operator + "' " + what + " is declared, never written in place (§5.2): declare it "
                    + "under a name ('my_type => base " + operator + " { ... }') and write that name");
        }
        if (written instanceof NameRef name && check(TokenType.LBRACE)) {
            throw parseError(DefinitionMark.of(name.name()).isPresent()
                    ? "'" + name.name() + "' marks how a declared record may be realised (§5.2), and a record "
                            + "written in place is its bare body, '{ ... }': declare the record to mark it"
                    : "'" + name.name() + "' followed by '{' is no type: a record written in place is its bare body, "
                            + "'{ ... }', and a composition ('&') of a named type is declared (§5.2)");
        }
        return written;
    }

    /**
     * {@code type-name ["<" type-args ">"]} -- the name-based tail shared by every type-ref position and by
     * construction heads. An adjacent {@code <} makes it an application; an adjacent {@code !} is a
     * dependent field's type off a field's type ({@link #parseFieldType}), refused naming where it stands.
     */
    private TypeRef parseTypeRefHead() {
        Token head = expect(TokenType.UNQUOTED, "a type reference");
        if (check(TokenType.BANG) && head.adjacentTo(peek())) {
            throw dependentTypeOffAFieldsType(head);
        }
        requireQualifiedName(head);
        String name = head.text();
        if (check(TokenType.LESS_THAN)) {
            if (!head.adjacentTo(peek())) {
                throw parseError("'<' applies '" + name + "' only adjacent to it (§12.3): write '" + name
                        + "<...>' with no whitespace before '<'");
            }
            advance();
            List<TypeExpr> args = parseTypeArgs();
            expect(TokenType.GREATER_THAN, "a type argument list's closing '>'");
            return new ApplicationRef(name, args);
        }
        return new NameRef(name);
    }

    /**
     * {@code kind!} past its token, the {@code !} next at the cursor: the token one identifier, a single segment, and
     * the {@code !} followed by whitespace (§12.3). The whitespace is what keeps a postfix {@code !} apart from a
     * prefix one, so {@code a!b}, <code>kind!}</code> and {@code kind!?} do not parse.
     */
    private DependentType parseDependentType(Token head) {
        if (head.text().indexOf('.') >= 0 || IdentifierGrammar.validate(head.text()).isPresent()) {
            throw new ParseException("'" + head.text() + "!' types no dependent field -- the '!' follows the name of "
                    + "one field of the same record, one identifier, a single segment (§12.1)", head.start());
        }
        Token bang = advance();
        if (!check(TokenType.EOF) && bang.adjacentTo(peek())) {
            throw parseError("a dependent field's '!' must be followed by whitespace (§12.3): write '"
                    + head.text() + "! ' before " + describe(peek()));
        }
        return new DependentType(head.text());
    }

    /** {@code head} followed by an adjacent {@code !} where no field's type is written. */
    private static ParseException dependentTypeOffAFieldsType(Token head) {
        return new ParseException("'" + head.text() + "!' is a dependent field's type, and stands only as a record "
                + "field's type, a field group member's included -- never inside a type, nor at any other position "
                + "(§5.2, §12.1)", head.start());
    }

    private TypeExpr parseChoiceRef() {
        Position start = peek().start();
        expect(TokenType.LPAREN, "a choice type's opening '('");
        List<TypeExpr> variants = new ArrayList<>();
        variants.add(inPlace(parseTypeRef()));
        if (!check(TokenType.PIPE)) {
            throw new ParseException("a choice type requires at least two variants separated by '|' (§5.4)", start);
        }
        while (check(TokenType.PIPE)) {
            advance();
            variants.add(inPlace(parseTypeRef()));
        }
        expect(TokenType.RPAREN, "a choice type's closing ')'");
        return new ChoiceExpr(variants);
    }

    /**
     * {@code bracket-type} (§12.1) -- the one bracket production, serving every position. One element with an
     * optional size specifier is an {@link ArrayExpr}; two or more are a {@link TupleExpr}. Arity is all that
     * distinguishes them, which is why both alternatives share a first element.
     *
     * <p>There is no separate inline form, and no position where a size specifier or an element {@code ?} is
     * refused: §12.1 has one bracket production, and §5.3 makes both legal at every type-ref position, the
     * construction written in place carrying them.
     */
    private TypeExpr parseBracket() {
        expect(TokenType.LBRACKET, "an array or tuple type's opening '['");
        ElementType first = parseElementType();
        if (check(TokenType.SEMICOLON)) {
            advance();
            SizeSpec size = parseSizeSpec(TokenType.RBRACKET);
            expect(TokenType.RBRACKET, "an array type's closing ']'");
            return new ArrayExpr(first, Optional.of(size));
        }
        List<ElementType> elements = new ArrayList<>();
        elements.add(first);
        while (consumeSeparatorOrCloseCheck(TokenType.RBRACKET)) {
            elements.add(parseElementType());
        }
        expect(TokenType.RBRACKET, "an array or tuple type's closing ']'");
        return elements.size() == 1 ? new ArrayExpr(first, Optional.empty()) : new TupleExpr(elements);
    }

    /**
     * {@code map-key = type-name ["<" type-args ">"]} (§12.1) -- a plain reference, optionally carrying type
     * arguments, and never a bracket or paren form. That restriction is what holds {@link #braceOpensMap}'s
     * record/map decision to two tokens; a composite key type earns a named declaration instead.
     */
    private TypeRef parseMapKey() {
        TypeRef key = parseTypeRefHead();
        rejectKeyQuestion();
        return key;
    }

    /**
     * A map's <em>key</em> never admits {@code ?}. [TSON-DATA] §2.9 forbids the void sentinel in key
     * position outright and [TSON-SCHEMA] §7.6 restates it, so there is no state for the marker to bind and
     * no reading under which one could be wanted -- unlike the value side, which takes it ({@link
     * #parseMapBody}).
     */
    private void rejectKeyQuestion() {
        if (check(TokenType.QUESTION)) {
            throw parseError("'?' is not permitted on a map type's key (§7.6); a map key is never absent, "
                    + "so there is no state to mark -- write it on the value if the value may be absent");
        }
    }

    /**
     * The single-entry rule (§5.3): a map <em>type</em> carries one key type and one value type, mirroring the
     * data notation's shape rather than its arity. A second entry -- the habit the data grammar's multi-entry
     * {@code {k => v  k2 => v2}} teaches -- is named as one rather than reported as an unexpected token.
     */
    private void requireMapClose() {
        if (!check(TokenType.RBRACE)) {
            throw parseError("a map type is a single 'key => value' entry (§5.3), however many entries a map "
                    + "value may hold; found " + describe(peek()));
        }
    }

    private List<TypeExpr> parseTypeArgs() {
        List<TypeExpr> args = new ArrayList<>();
        args.add(inPlace(parseTypeArg()));
        while (consumeSeparatorOrCloseCheck(TokenType.GREATER_THAN)) {
            args.add(inPlace(parseTypeArg()));
        }
        return args;
    }

    /**
     * {@code type-arg = type-ref} (§12.1, §5.10): an argument is a type, so a quoted or numeric token, which names
     * none, is refused here rather than read as a value.
     */
    private TypeExpr parseTypeArg() {
        Token t = peek();
        if (t.type() == TokenType.SINGLE_LINE_STRING || t.type() == TokenType.MULTI_LINE_STRING
                || (t.type() == TokenType.UNQUOTED && NumberGrammar.tryParse(t.text()).isPresent())) {
            throw parseError("'" + t.text() + "' is no type argument: an argument is a type, written as a "
                    + "reference -- a name or an application -- and never a literal token (§5.10)");
        }
        if (t.type() == TokenType.UNQUOTED) {
            return parseTypeRefHead();
        }
        if (t.type() == TokenType.LPAREN) {
            return parseChoiceRef();
        }
        if (t.type() == TokenType.LBRACKET) {
            return parseBracket();
        }
        if (t.type() == TokenType.LBRACE) {
            return parseBraceType();
        }
        if (t.type() == TokenType.VOID) {
            throw parseError("the void sentinel '_' is not valid in a type argument position (§7.6)");
        }
        throw mismatch("a type argument (a type reference)");
    }

    // ── Declaration-Level Container Forms (§5.3, §12.1) ──────────────────

    /**
     * {@code map-type} past its opening {@code '{'} (§12.1): one {@code key => value} entry, an optional size
     * specifier after {@code ';'}, and the closing brace. The size specifier is the bracket form's own, under
     * the same grammar and the same {@code N <= M} coherence rule (§5.3).
     *
     * <p>The value is an {@link #parseElementType}, so {@code {K => V?}} marks it OPTIONAL exactly as
     * {@code [T?]} marks an element -- §12.3's adjacency rule included, rather than restated. The key is not
     * ({@link #rejectKeyQuestion}), an absent key being a resolver error ([TSON-DATA] §2.9). §5.3 states
     * both halves, and §7.6 makes an absent entry value conditional on the map's own value state rather than
     * unconditionally permitted.
     */
    private MapExpr parseMapBody() {
        TypeRef key = parseMapKey();
        expect(TokenType.MAP_ARROW, "a map type's '=>'");
        ElementType value = parseElementType();
        Optional<SizeSpec> size = Optional.empty();
        if (check(TokenType.SEMICOLON)) {
            advance();
            size = Optional.of(parseSizeSpec(TokenType.RBRACE));
        }
        requireMapClose();
        expect(TokenType.RBRACE, "a map type's closing '}'");
        return new MapExpr(key, value, size);
    }

    /**
     * {@code element-type = type-ref ["?"]} (§12.1). Nesting needs no case of its own: a bracket or map form
     * <em>is</em> a type-ref, so {@code [[T; 2]; 3]} is the recursion here and not a second production.
     */
    private ElementType parseElementType() {
        TypeExpr ref = inPlace(parseTypeRef());
        return new ElementType(ref, consumeAdjacentQuestion());
    }

    /**
     * {@code size-spec} (§12.1), shared by the bracket and map forms -- {@code closing} is the bracket or brace
     * the open-ended {@code N..} form runs up against.
     */
    private SizeSpec parseSizeSpec(TokenType closing) {
        if (check(TokenType.RANGE)) {
            advance();
            return new SizeSpec.Max(expectSizeBound());
        }
        String lower = expectSizeBound();
        if (check(TokenType.RANGE)) {
            advance();
            if (check(closing)) {
                return new SizeSpec.Min(lower);
            }
            return new SizeSpec.Ranged(lower, expectSizeBound());
        }
        return new SizeSpec.Exact(lower);
    }

    private String expectSizeBound() {
        return expect(TokenType.UNQUOTED, "a size bound").text();
    }

    // ── Names and Small Helpers ───────────────────────────────────────────

    private List<Annotation> parseAnnotationList() {
        List<Annotation> annotations = new ArrayList<>();
        while (check(TokenType.AT)) {
            annotations.add(parseAnnotation());
        }
        return annotations;
    }

    /**
     * {@code type-params = "<" ws type-param *( separator type-param ) [ws ","] ws ">"}, with {@code type-param =
     * param-name [ws ":" ws type-ref]} (§12.1). The names are the list every consumer reads; a written type is
     * collected into {@link #parameterTypes} for the declaration being parsed, since it narrows what resolution
     * derives rather than shaping the type-def.
     */
    private List<String> parseTypeParamsOpt() {
        if (!check(TokenType.LESS_THAN)) {
            return List.of();
        }
        advance();
        List<String> params = new ArrayList<>();
        params.add(parseTypeParam());
        while (consumeSeparatorOrCloseCheck(TokenType.GREATER_THAN)) {
            params.add(parseTypeParam());
        }
        expect(TokenType.GREATER_THAN, "a type parameter list's closing '>'");
        return params;
    }

    private String parseTypeParam() {
        String name = expectTypeName("a type parameter");
        if (check(TokenType.COLON)) {
            advance();
            parameterTypes.put(name, parseTypeRef());
        }
        return name;
    }

    /**
     * {@code type-name = identifier} (§12.1, through the kernel's {@code meta.type_name} role; {@code param-name}
     * shares it verbatim). The token is matched in full against the kernel's {@code meta.identifier} profile, which
     * <b>subsumes</b> §12.1's separate "numbers are not declarable names" rule rather than standing beside it:
     * identifier-Start is {@code XID_Start}, and every spelling the number grammar admits begins with a digit, a
     * sign or a dot, all of which sit in token-Start only so a <em>number</em> can be an unquoted token. One rule
     * therefore answers both, and answers the names that begin like a number without being one.
     */
    private String expectTypeName(String context) {
        Token t = expect(TokenType.UNQUOTED, context);
        requireIdentifierName(t);
        return t.text();
    }

    /**
     * A field name a schema declares: the shared {@code field-name} production, any single-line token. What the
     * name may be is its record's field name type ([TSON-SCHEMA] §5.2), which the linker judges every declared
     * name by once the record and the type it inherits are resolved.
     */
    private Token expectDeclaredFieldName(String construct) {
        return expectFieldNameToken(construct);
    }

    /**
     * {@code qualified-name} (§12.1): segments joined by {@code .}, each an identifier -- {@code text}, or {@code
     * geo.address}, which parses and whose resolution is a later phase's.
     */
    private void requireQualifiedName(Token t) {
        for (String segment : t.text().split("\\.", -1)) {
            Optional<String> violation = segment.isEmpty() ? Optional.of("a segment between the dots is empty")
                    : IdentifierGrammar.validate(segment);
            if (violation.isPresent()) {
                throw new ParseException("'" + t.text() + "' is not a valid type name -- " + violation.get(),
                        t.start());
            }
        }
    }

    private void requireIdentifierName(Token t) {
        // isPresent/get rather than ifPresent: the lambda would capture `t`, which allocates once per
        // name on a path every document runs through. Optional.empty() is a singleton, so this is free.
        Optional<String> violation = IdentifierGrammar.validate(t.text());
        if (violation.isPresent()) {
            throw new ParseException("'" + t.text() + "' is not a valid type name -- " + violation.get(),
                    t.start());
        }
    }

    /**
     * {@code "?"} MUST be immediately adjacent to the preceding token (§12.3) -- field name, field type,
     * tuple/array position, or field group.
     */
    private boolean consumeAdjacentQuestion() {
        return consumeAdjacent(TokenType.QUESTION);
    }

    /** A {@code ?} or {@code +} mark, which binds to the token before it and so must touch it. */
    private boolean consumeAdjacent(TokenType mark) {
        if (!check(mark)) {
            return false;
        }
        Position prevEnd = lastTokenEnd();
        if (!prevEnd.equals(peek().start())) {
            throw parseError("'" + peek().text() + "' must be immediately adjacent to what it marks (no whitespace)");
        }
        advance();
        return true;
    }
}
