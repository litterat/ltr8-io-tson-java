package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.internet.UriTemplate.Value;
import io.ltr8.internet.UriTemplateSyntaxException.Reason;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** {@link UriTemplate}: RFC 6570's examples, the levels, the refusals with their indexes, and expansion's rules. */
class UriTemplateTest {

    /** RFC 6570 §1.2's tables: the level each is shown at, the template, its expansion. */
    private static final String LEVEL_EXAMPLES = """
            1 {var}                  value
            1 {hello}                Hello%20World%21
            2 {+var}                 value
            2 {+hello}               Hello%20World!
            2 {+path}/here           /foo/bar/here
            2 here?ref={+path}       here?ref=/foo/bar
            2 X{#var}                X#value
            2 X{#hello}              X#Hello%20World!
            3 map?{x,y}              map?1024,768
            3 {x,hello,y}            1024,Hello%20World%21,768
            3 {+x,hello,y}           1024,Hello%20World!,768
            3 {+path,x}/here         /foo/bar,1024/here
            3 {#x,hello,y}           #1024,Hello%20World!,768
            3 {#path,x}/here         #/foo/bar,1024/here
            3 X{.var}                X.value
            3 X{.x,y}                X.1024.768
            3 {/var}                 /value
            3 {/var,x}/here          /value/1024/here
            3 {;x,y}                 ;x=1024;y=768
            3 {;x,y,empty}           ;x=1024;y=768;empty
            3 {?x,y}                 ?x=1024&y=768
            3 {?x,y,empty}           ?x=1024&y=768&empty=
            3 ?fixed=yes{&x}         ?fixed=yes&x=1024
            3 {&x,y,empty}           &x=1024&y=768&empty=
            4 {var:3}                val
            4 {var:30}               value
            4 {list}                 red,green,blue
            4 {list*}                red,green,blue
            4 {keys}                 semi,%3B,dot,.,comma,%2C
            4 {keys*}                semi=%3B,dot=.,comma=%2C
            4 {+path:6}/here         /foo/b/here
            4 {+list}                red,green,blue
            4 {+list*}               red,green,blue
            4 {+keys}                semi,;,dot,.,comma,,
            4 {+keys*}               semi=;,dot=.,comma=,
            4 {#path:6}/here         #/foo/b/here
            4 {#list}                #red,green,blue
            4 {#list*}               #red,green,blue
            4 {#keys}                #semi,;,dot,.,comma,,
            4 {#keys*}               #semi=;,dot=.,comma=,
            4 X{.var:3}              X.val
            4 X{.list}               X.red,green,blue
            4 X{.list*}              X.red.green.blue
            4 X{.keys}               X.semi,%3B,dot,.,comma,%2C
            4 X{.keys*}              X.semi=%3B.dot=..comma=%2C
            4 {/var:1,var}           /v/value
            4 {/list}                /red,green,blue
            4 {/list*}               /red/green/blue
            4 {/list*,path:4}        /red/green/blue/%2Ffoo
            4 {/keys}                /semi,%3B,dot,.,comma,%2C
            4 {/keys*}               /semi=%3B/dot=./comma=%2C
            4 {;hello:5}             ;hello=Hello
            4 {;list}                ;list=red,green,blue
            4 {;list*}               ;list=red;list=green;list=blue
            4 {;keys}                ;keys=semi,%3B,dot,.,comma,%2C
            4 {;keys*}               ;semi=%3B;dot=.;comma=%2C
            4 {?var:3}               ?var=val
            4 {?list}                ?list=red,green,blue
            4 {?list*}               ?list=red&list=green&list=blue
            4 {?keys}                ?keys=semi,%3B,dot,.,comma,%2C
            4 {?keys*}               ?semi=%3B&dot=.&comma=%2C
            4 {&var:3}               &var=val
            4 {&list}                &list=red,green,blue
            4 {&list*}               &list=red&list=green&list=blue
            4 {&keys}                &keys=semi,%3B,dot,.,comma,%2C
            4 {&keys*}               &semi=%3B&dot=.&comma=%2C
            """;

    /** RFC 6570 §3.2's examples, §3.2.1 to §3.2.9: the template and its expansion. */
    private static final String SECTION_3_2_EXAMPLES = """
            {count}              one,two,three
            {count*}             one,two,three
            {/count}             /one,two,three
            {/count*}            /one/two/three
            {;count}             ;count=one,two,three
            {;count*}            ;count=one;count=two;count=three
            {?count}             ?count=one,two,three
            {?count*}            ?count=one&count=two&count=three
            {&count*}            &count=one&count=two&count=three
            {var}                value
            {hello}              Hello%20World%21
            {half}               50%25
            O{empty}X            OX
            O{undef}X            OX
            {x,y}                1024,768
            {x,hello,y}          1024,Hello%20World%21,768
            ?{x,empty}           ?1024,
            ?{x,undef}           ?1024
            ?{undef,y}           ?768
            {var:3}              val
            {var:30}             value
            {list}               red,green,blue
            {list*}              red,green,blue
            {keys}               semi,%3B,dot,.,comma,%2C
            {keys*}              semi=%3B,dot=.,comma=%2C
            {+var}               value
            {+hello}             Hello%20World!
            {+half}              50%25
            {base}index          http%3A%2F%2Fexample.com%2Fhome%2Findex
            {+base}index         http://example.com/home/index
            O{+empty}X           OX
            O{+undef}X           OX
            {+path}/here         /foo/bar/here
            here?ref={+path}     here?ref=/foo/bar
            up{+path}{var}/here  up/foo/barvalue/here
            {+x,hello,y}         1024,Hello%20World!,768
            {+path,x}/here       /foo/bar,1024/here
            {+path:6}/here       /foo/b/here
            {+list}              red,green,blue
            {+list*}             red,green,blue
            {+keys}              semi,;,dot,.,comma,,
            {+keys*}             semi=;,dot=.,comma=,
            {#var}               #value
            {#hello}             #Hello%20World!
            {#half}              #50%25
            foo{#empty}          foo#
            foo{#undef}          foo
            {#x,hello,y}         #1024,Hello%20World!,768
            {#path,x}/here       #/foo/bar,1024/here
            {#path:6}/here       #/foo/b/here
            {#list}              #red,green,blue
            {#list*}             #red,green,blue
            {#keys}              #semi,;,dot,.,comma,,
            {#keys*}             #semi=;,dot=.,comma=,
            {.who}               .fred
            {.who,who}           .fred.fred
            {.half,who}          .50%25.fred
            www{.dom*}           www.example.com
            X{.var}              X.value
            X{.empty}            X.
            X{.undef}            X
            X{.var:3}            X.val
            X{.list}             X.red,green,blue
            X{.list*}            X.red.green.blue
            X{.keys}             X.semi,%3B,dot,.,comma,%2C
            X{.keys*}            X.semi=%3B.dot=..comma=%2C
            X{.empty_keys}       X
            X{.empty_keys*}      X
            {/who}               /fred
            {/who,who}           /fred/fred
            {/half,who}          /50%25/fred
            {/who,dub}           /fred/me%2Ftoo
            {/var}               /value
            {/var,empty}         /value/
            {/var,undef}         /value
            {/var,x}/here        /value/1024/here
            {/var:1,var}         /v/value
            {/list}              /red,green,blue
            {/list*}             /red/green/blue
            {/list*,path:4}      /red/green/blue/%2Ffoo
            {/keys}              /semi,%3B,dot,.,comma,%2C
            {/keys*}             /semi=%3B/dot=./comma=%2C
            {;who}               ;who=fred
            {;half}              ;half=50%25
            {;empty}             ;empty
            {;v,empty,who}       ;v=6;empty;who=fred
            {;v,bar,who}         ;v=6;who=fred
            {;x,y}               ;x=1024;y=768
            {;x,y,empty}         ;x=1024;y=768;empty
            {;x,y,undef}         ;x=1024;y=768
            {;hello:5}           ;hello=Hello
            {;list}              ;list=red,green,blue
            {;list*}             ;list=red;list=green;list=blue
            {;keys}              ;keys=semi,%3B,dot,.,comma,%2C
            {;keys*}             ;semi=%3B;dot=.;comma=%2C
            {?who}               ?who=fred
            {?half}              ?half=50%25
            {?x,y}               ?x=1024&y=768
            {?x,y,empty}         ?x=1024&y=768&empty=
            {?x,y,undef}         ?x=1024&y=768
            {?var:3}             ?var=val
            {?list}              ?list=red,green,blue
            {?list*}             ?list=red&list=green&list=blue
            {?keys}              ?keys=semi,%3B,dot,.,comma,%2C
            {?keys*}             ?semi=%3B&dot=.&comma=%2C
            {&who}               &who=fred
            {&half}              &half=50%25
            ?fixed=yes{&x}       ?fixed=yes&x=1024
            {&x,y,empty}         &x=1024&y=768&empty=
            {&x,y,undef}         &x=1024&y=768
            {&var:3}             &var=val
            {&list}              &list=red,green,blue
            {&list*}             &list=red&list=green&list=blue
            {&keys}              &keys=semi,%3B,dot,.,comma,%2C
            {&keys*}             &semi=%3B&dot=.&comma=%2C
            """;

    /** §3.2's variable assignments, which §1.2's tables use a subset of; {@code undef} is absent, so undefined. */
    private static final Map<String, Value> VARIABLES = variables();

    private static Map<String, Value> variables() {
        Map<String, Value> variables = new HashMap<>();
        variables.put("count", Value.of(List.of("one", "two", "three")));
        variables.put("dom", Value.of(List.of("example", "com")));
        variables.put("dub", Value.of("me/too"));
        variables.put("hello", Value.of("Hello World!"));
        variables.put("half", Value.of("50%"));
        variables.put("var", Value.of("value"));
        variables.put("who", Value.of("fred"));
        variables.put("base", Value.of("http://example.com/home/"));
        variables.put("path", Value.of("/foo/bar"));
        variables.put("list", Value.of(List.of("red", "green", "blue")));
        LinkedHashMap<String, String> keys = new LinkedHashMap<>();
        keys.put("semi", ";");
        keys.put("dot", ".");
        keys.put("comma", ",");
        variables.put("keys", Value.of(keys));
        variables.put("v", Value.of("6"));
        variables.put("x", Value.of("1024"));
        variables.put("y", Value.of("768"));
        variables.put("empty", Value.of(""));
        variables.put("empty_keys", Value.of(new LinkedHashMap<>()));
        return variables;
    }

    @Test
    void section1Point2sExamplesExpandAndSitAtTheirLevel() {
        int count = 0;
        for (String line : LEVEL_EXAMPLES.lines().toList()) {
            String[] example = line.trim().split(" +");
            int shown = Integer.parseInt(example[0]);
            UriTemplate template = UriTemplate.parse(example[1]);
            assertEquals(example[2], template.expand(VARIABLES), example[1]);
            boolean modified = example[1].matches(".*\\{[^}]*[:*][^}]*}.*");
            assertTrue(template.level() <= shown, example[1]);
            if (shown < 4 || modified) {
                assertEquals(shown, template.level(), example[1]);
            }
            count++;
        }
        assertEquals(66, count);
    }

    @Test
    void section3Point2sExamplesExpand() {
        int count = 0;
        for (String line : SECTION_3_2_EXAMPLES.lines().toList()) {
            String[] example = line.trim().split(" +");
            assertEquals(example[1], UriTemplate.parse(example[0]).expand(VARIABLES), example[0]);
            count++;
        }
        assertEquals(115, count);
    }

    @Test
    void theLevelIsTheLowestThatHoldsTheTemplate() {
        Map<String, Integer> levels = new LinkedHashMap<>();
        levels.put("", 1);
        levels.put("abc", 1);
        levels.put("a{x}b{y}", 1);
        levels.put("{+x}", 2);
        levels.put("{#x}", 2);
        levels.put("{x,y}", 3);
        levels.put("{+x,y}", 3);
        levels.put("{.x}", 3);
        levels.put("{/x}{;x}{?x}{&x}", 3);
        levels.put("{x:2}", 4);
        levels.put("{x*}", 4);
        levels.put("{x}{+y}{?z*}", 4);
        levels.forEach((text, level) -> assertEquals(level, UriTemplate.parse(text).level(), text));
    }

    @Test
    void theVariablesAreEachNameOnceInOrderOfFirstUse() {
        assertEquals(List.of("a", "b", "c.d", "e%20f"), UriTemplate.parse("{a}x{b,a:3}{+c.d}{?e%20f*,b}").variables());
        assertEquals(List.of(), UriTemplate.parse("/no/expressions").variables());
    }

    @Test
    void eachRefusalNamesItsReasonAndIndex() {
        Object[][] cases = {
                {"a b", Reason.LITERAL, 1}, {"}", Reason.LITERAL, 0}, {"'{var}'", Reason.LITERAL, 0},
                {"a\"b", Reason.LITERAL, 1}, {"<", Reason.LITERAL, 0}, {">", Reason.LITERAL, 0},
                {"a\\b", Reason.LITERAL, 1}, {"^", Reason.LITERAL, 0}, {"`", Reason.LITERAL, 0},
                {"|", Reason.LITERAL, 0}, {"a\u0000", Reason.LITERAL, 1}, {"\u007F", Reason.LITERAL, 0},
                {"/id*}", Reason.LITERAL, 4},
                {"a\u0085", Reason.NOT_UCSCHAR, 1}, {"\uD800x", Reason.NOT_UCSCHAR, 0},
                {"x\uDC00", Reason.NOT_UCSCHAR, 1}, {"\uFDD0", Reason.NOT_UCSCHAR, 0},
                {"\uD83D\uDE00\uFFFE", Reason.NOT_UCSCHAR, 2},
                {"%2x", Reason.PERCENT_ENCODING, 0}, {"a%2", Reason.PERCENT_ENCODING, 1},
                {"{%zz}", Reason.PERCENT_ENCODING, 1}, {"{a%2}", Reason.PERCENT_ENCODING, 2},
                {"a{b", Reason.UNCLOSED_EXPRESSION, 1}, {"{a b", Reason.UNCLOSED_EXPRESSION, 0},
                {"{/id*", Reason.UNCLOSED_EXPRESSION, 0},
                {"{=a}", Reason.RESERVED_OPERATOR, 1}, {"{,a}", Reason.RESERVED_OPERATOR, 1},
                {"{!a}", Reason.RESERVED_OPERATOR, 1}, {"{@a}", Reason.RESERVED_OPERATOR, 1},
                {"{|a}", Reason.RESERVED_OPERATOR, 1},
                {"{}", Reason.VARIABLE_NAME, 1}, {"{+}", Reason.VARIABLE_NAME, 2}, {"{a,}", Reason.VARIABLE_NAME, 3},
                {"{..a}", Reason.VARIABLE_NAME, 2}, {"{a.}", Reason.VARIABLE_NAME, 2},
                {"{a..b}", Reason.VARIABLE_NAME, 3}, {"{a.$}", Reason.VARIABLE_NAME, 2},
                {"{\u00E9}", Reason.VARIABLE_NAME, 1}, {"{a b}", Reason.VARIABLE_NAME, 2},
                {"{a{b}", Reason.VARIABLE_NAME, 2}, {"{-a}", Reason.VARIABLE_NAME, 1},
                {"{?a=b}", Reason.VARIABLE_NAME, 3}, {"{??a}", Reason.VARIABLE_NAME, 2},
                {"{a:0}", Reason.MODIFIER, 3}, {"{a:01}", Reason.MODIFIER, 3}, {"{a:}", Reason.MODIFIER, 3},
                {"{a:10000}", Reason.MODIFIER, 7}, {"{a:x}", Reason.MODIFIER, 3}, {"{a*:3}", Reason.MODIFIER, 3},
                {"{a:3*}", Reason.MODIFIER, 4}, {"{a**}", Reason.MODIFIER, 3}, {"{a*b}", Reason.MODIFIER, 3},
        };
        for (Object[] c : cases) {
            String text = (String) c[0];
            UriTemplateSyntaxException e = assertThrows(UriTemplateSyntaxException.class,
                    () -> UriTemplate.parse(text), text);
            assertEquals(c[1], e.reason(), text);
            assertEquals(c[2], e.index(), text);
            assertTrue(e.getMessage().contains("at index " + c[2]), e.getMessage());
            assertFalse(UriTemplate.isValid(text), text);
            assertEquals(Optional.empty(), UriTemplate.tryParse(text), text);
        }
    }

    @Test
    void aRangeIsReadInPlaceAndARefusalIndexesTheBuffer() {
        String buffer = "[{x}/caf\u00E9]";
        assertEquals("{x}/caf\u00E9", UriTemplate.parse(buffer, 1, buffer.length() - 1).text());
        UriTemplateSyntaxException e = assertThrows(UriTemplateSyntaxException.class,
                () -> UriTemplate.parse("abc{x:0}", 3, 8));
        assertEquals(Reason.MODIFIER, e.reason());
        assertEquals(6, e.index());
    }

    @Test
    void theLargestPrefixIsAdmittedAndCountsCodePoints() {
        assertEquals("value", UriTemplate.parse("{var:9999}").expand(VARIABLES));
        Map<String, Value> clef = Map.of("c", Value.of("\uD834\uDD1Estave"));
        assertEquals("%F0%9D%84%9Es", UriTemplate.parse("{c:2}").expand(clef));
    }

    @Test
    void aLiteralBeyondAsciiIsEncodedAndAnEncodedOneIsCopied() {
        assertEquals("caf%C3%A9/value", UriTemplate.parse("caf\u00E9/{var}").expand(VARIABLES));
        assertEquals("x%20y/value%F0%9D%84%9E%EE%80%80", UriTemplate.parse("x%20y/{var}\uD834\uDD1E\uE000")
                .expand(VARIABLES));
        assertEquals("[a]:@!$&()*+,;=~", UriTemplate.parse("[a]:@!$&()*+,;=~").expand(Map.of()));
    }

    @Test
    void reservedExpansionPassesAnEncodedTripletAndEncodesALonePercent() {
        Map<String, Value> values = Map.of("id", Value.of("admin%2F"), "bad", Value.of("%foo"), "cut",
                Value.of("%2Fab"));
        assertEquals("admin%2F", UriTemplate.parse("{+id}").expand(values));
        assertEquals("admin%252F", UriTemplate.parse("{id}").expand(values));
        assertEquals("#%25foo", UriTemplate.parse("{#bad}").expand(values));
        assertEquals("%252", UriTemplate.parse("{+cut:2}").expand(values));
    }

    @Test
    void anExplodedPairWithAnEmptyValueIsItsNameUnlessFormStyle() {
        LinkedHashMap<String, String> pairs = new LinkedHashMap<>();
        pairs.put("a", "");
        pairs.put("b", "1");
        Map<String, Value> values = Map.of("p", Value.of(pairs), "l", Value.of(List.of("", "x")));
        assertEquals("a,b=1", UriTemplate.parse("{p*}").expand(values));
        assertEquals(".a.b=1", UriTemplate.parse("{.p*}").expand(values));
        assertEquals(";a;b=1", UriTemplate.parse("{;p*}").expand(values));
        assertEquals("?a=&b=1", UriTemplate.parse("{?p*}").expand(values));
        assertEquals("?p=a,,b,1", UriTemplate.parse("{?p}").expand(values));
        assertEquals(";l;l=x", UriTemplate.parse("{;l*}").expand(values));
        assertEquals("?l=&l=x", UriTemplate.parse("{?l*}").expand(values));
        assertEquals("//x", UriTemplate.parse("{/l*}").expand(values));
    }

    @Test
    void anAssociativeArrayExpandsInTheOrderOfItsMap() {
        TreeMap<String, String> sorted = new TreeMap<>(Map.of("b", "2", "a", "1", "c", "3"));
        assertEquals("?a=1&b=2&c=3", UriTemplate.parse("{?m*}").expand(Map.of("m", Value.of(sorted))));
        LinkedHashMap<String, String> given = new LinkedHashMap<>();
        given.put("z", "26");
        given.put("a", "1");
        assertEquals("z,26,a,1", UriTemplate.parse("{m}").expand(Map.of("m", Value.of(given))));
    }

    @Test
    void anUndefinedPairIsLeftOutAndAnArrayOfNoneIsUndefined() {
        LinkedHashMap<String, String> pairs = new LinkedHashMap<>();
        pairs.put("a", null);
        pairs.put("b", "1");
        Value value = Value.of(pairs);
        assertEquals(List.of("b"), List.copyOf(((Value.Pairs) value).pairs().keySet()));
        assertEquals("?b=1", UriTemplate.parse("{?m*}").expand(Map.of("m", value)));
        LinkedHashMap<String, String> none = new LinkedHashMap<>();
        none.put("a", null);
        assertEquals("XY", UriTemplate.parse("X{?m*}{/l}Y").expand(Map.of("m", Value.of(none), "l",
                Value.of(List.of()))));
    }

    @Test
    void aValueIsImmutableAndRefusesWhatSection2Point3DoesNotHold() {
        List<String> items = new ArrayList<>(List.of("a"));
        Value value = Value.of(items);
        items.add("b");
        assertEquals(List.of("a"), ((Value.Items) value).items());
        assertThrows(NullPointerException.class, () -> Value.of(Arrays.asList("a", null)));
        assertThrows(NullPointerException.class, () -> Value.of((String) null));
        LinkedHashMap<String, String> nullName = new LinkedHashMap<>();
        nullName.put(null, "a");
        assertThrows(NullPointerException.class, () -> Value.of(nullName));
        assertThrows(UnsupportedOperationException.class, () -> ((Value.Pairs) VARIABLES.get("keys")).pairs()
                .put("x", "y"));
    }

    @Test
    void aPrefixOfACompositeIsRefusedWholeAtItsVarspec() {
        StringBuilder out = new StringBuilder("kept");
        UriTemplateExpansionException e = assertThrows(UriTemplateExpansionException.class,
                () -> UriTemplate.parse("/a{x}/{+keys:1}").expand(VARIABLES::get, out));
        assertEquals(UriTemplateExpansionException.Reason.PREFIX_OF_COMPOSITE, e.reason());
        assertEquals(8, e.index());
        assertEquals("kept", out.toString());
        e = assertThrows(UriTemplateExpansionException.class, () -> UriTemplate.parse("{list:2}").expand(VARIABLES));
        assertEquals(1, e.index());
        assertEquals("", UriTemplate.parse("{empty_keys:1}").expand(VARIABLES));
        assertEquals("", UriTemplate.parse("{undef:1}").expand(VARIABLES));
    }

    @Test
    void aLoneSurrogateInWhatIsExpandedIsRefused() {
        Map<String, Value> values = Map.of("s", Value.of("ab\uD800"), "l", Value.of(List.of("x", "\uDC00")));
        UriTemplateExpansionException e = assertThrows(UriTemplateExpansionException.class,
                () -> UriTemplate.parse("x{?s}").expand(values));
        assertEquals(UriTemplateExpansionException.Reason.NOT_UNICODE, e.reason());
        assertEquals(3, e.index());
        assertEquals(UriTemplateExpansionException.Reason.NOT_UNICODE, assertThrows(
                UriTemplateExpansionException.class, () -> UriTemplate.parse("{l*}").expand(values)).reason());
        assertEquals("ab", UriTemplate.parse("{s:2}").expand(values));
    }

    @Test
    void anExpansionIsUsAsciiAppendedToABuilderAndReadAsAReferenceOnRequest() {
        Map<String, Value> values = Map.of("id", Value.of("\u00FC/\u4F8B"), "x", Value.of("["));
        String expanded = UriTemplate.parse("https://example.com{/id}").expand(values);
        assertEquals("https://example.com/%C3%BC%2F%E4%BE%8B", expanded);
        assertTrue(expanded.chars().allMatch(c -> c < 0x80));
        StringBuilder out = new StringBuilder("<");
        UriTemplate.parse("{id}").expand(values::get, out);
        assertEquals("<%C3%BC%2F%E4%BE%8B", out.toString());
        UriTemplate template = UriTemplate.parse("http://example.com/{+x}");
        assertEquals("http://example.com/[", template.expand(values));
        assertThrows(IriSyntaxException.class, () -> template.expand(values, IriReferenceParser.URI_REFERENCE));
        Iri iri = UriTemplate.parse("https://example.com{/id}").expand(values, IriReferenceParser.URI_REFERENCE);
        assertEquals(expanded, iri.text());
        IriReferenceParser https = Iri.uriParser().schemes(List.of("https")).build();
        assertThrows(IriConstraintException.class, () -> UriTemplate.parse("http://a{/id}").expand(values, https));
        Function<String, Value> function = values::get;
        assertEquals(iri, UriTemplate.parse("https://example.com{/id}").expand(function, https));
    }

    @Test
    void aParserMayRefuseATemplateAboveALevel() {
        UriTemplateParser two = UriTemplate.parser().maxLevel(2).build();
        assertEquals(2, two.maxLevel());
        assertEquals(4, UriTemplateParser.ANY.maxLevel());
        assertEquals("{+x}", two.parse("{+x}").text());
        UriTemplateConstraintException e = assertThrows(UriTemplateConstraintException.class,
                () -> two.parse("{x,y}"));
        assertEquals(UriTemplateConstraintException.Constraint.MAX_LEVEL, e.constraint());
        assertEquals(3, e.template().level());
        assertFalse(two.isValid("{x,y}"));
        assertEquals(Optional.empty(), two.tryParse("{x,y}"));
        assertEquals(Optional.of(UriTemplateConstraintException.Constraint.MAX_LEVEL),
                two.violation(UriTemplate.parse("{x*}")));
        assertEquals(Optional.empty(), two.violation(UriTemplate.parse("{#x}")));
        assertThrows(UriTemplateSyntaxException.class, () -> two.parse("{x"));
        assertThrows(IllegalArgumentException.class, () -> UriTemplate.parser().maxLevel(0).build());
        assertThrows(IllegalArgumentException.class, () -> UriTemplate.parser().maxLevel(5).build());
    }

    @Test
    void aTemplateIsEqualByItsText() {
        UriTemplate a = UriTemplate.parse("/a{b}");
        assertEquals(a, UriTemplate.parse("x/a{b}y", 1, 6));
        assertEquals(a.hashCode(), UriTemplate.parse("/a{b}").hashCode());
        assertFalse(a.equals(UriTemplate.parse("/a{c}")));
        assertEquals("/a{b}", a.toString());
    }

    @Test
    void nullIsRefusedAtEntry() {
        UriTemplate template = UriTemplate.parse("{x}");
        assertThrows(NullPointerException.class, () -> UriTemplate.parse(null));
        assertThrows(NullPointerException.class, () -> template.expand((Map<String, Value>) null));
        assertThrows(NullPointerException.class, () -> template.expand((Function<String, Value>) null));
        assertThrows(NullPointerException.class, () -> template.expand(Map.of(), (IriReferenceParser) null));
        assertThrows(NullPointerException.class, () -> template.expand(name -> null, (StringBuilder) null));
    }
}
