# ltr8-regex — RFC 9485 I-Regexp

A Thompson-NFA/Pike-VM matcher (linear time, no backtracking). Depends on nothing and knows nothing of TSON. Never
delegate to `java.util.regex` — it is a laxer superset and not ReDoS-safe.

**This copy is frozen: change nothing in this directory.** The library is developed in its own repository (the
sibling checkout `../ltr8-iregex-java`, artifact `io.ltr8:ltr8-iregex`), which carries this module's history. A fix
or a feature goes there, and its `BACKLOG.md` holds the outstanding work; the one here is as it stood at the move.
This module stays as it is until a version of the library is published to Maven, when the TSON modules take that
dependency and this directory is removed.

- `\p{..}` is answered by the running JDK (`Character.getType`) unless the caller passes a source of categories in
  its constants: choosing a Java version chooses the Unicode version. The module carries no category table and
  neither detects nor reports a version; a test of a category uses a code point whose category is the same on every
  supported Java (`GeneralCategoryTest`). A source's answer that is no constant, or is `SURROGATE`, is an
  `IllegalArgumentException` from `matches` (`CategorySourceTest`).
- The syntax tree (`RegexNode`, `RegexCategory`) is not exported; `IRegex` and `IRegexSyntaxException` are the only
  public types, with exactly the public members `IRegexTest.onlyIRegexAndItsExceptionArePublic` lists.
- `parse` judges the expansion limit and compiles; `matches` never throws `IRegexSyntaxException`. `NfaProgram.size`
  and its builder count alike, which `compile` checks on every pattern (`ExpansionLimitTest`).
- The builder walks each node once and makes a later copy of an atom by moving the first copy's instructions, never
  by walking it again, and skips the copies of an atom that emits nothing: compiling costs the tree and the
  instructions, never a quantity (`ExpansionLimitTest.anAtomThatCompilesToNothingCostsNothingToRepeat`).
- Nothing recurses over the pattern: the parser keeps its open groups on a heap stack, and `Sizes`, `crossing` and
  the builder iterate. A recursive walk would fail the 256 KB-stack tests (`NestingLimitTest`, `SmallStack`).
- A class or category escape compiles once to a `CodePointSet` that every copy shares; a test is a binary search and
  at most one question to the category source, never a pass over the members (`CodePointSetTest`).
- Whatever a description or message quotes of the pattern goes through `IRegexSyntaxException.show`, and the message
  shows at most 64 code points of the pattern (`RefusalMessageTest`).
- `IRegexSyntaxException.position()` is the code-point index of the first code point of the construct refused, a
  construct cut short by the end included (`RefusalPositionTest`).
- An input holding a lone surrogate matches no pattern, and the category source is never asked about one
  (`LoneSurrogateTest`).
- `NfaProgram`'s thread lists and closure stack are fixed at the program's size, which bounds them only while an
  epsilon instruction has at most two targets and is expanded at most once per closure (`ClosureStackTest`).
- A program of at most 256 stopping instructions and 1,024 in all is matched by sets of bits, its closures taken when
  built, and a larger one by thread lists; both must answer alike (`ClosureStackTest` runs each random pattern on
  both, `MatchPathTest` the boundary). Lifting the 1,024 makes building cost stopping instructions times program.
- `matches` keeps nothing between calls: a category source may match from within a match on the same thread
  (`ReentrantMatchTest`), which per-thread scratch would break.
- A match of a program of at most 64 stopping instructions allocates nothing (`MatchAllocationTest`). A program
  matched by thread lists allocates 16 bytes an instruction on each call, and that stands: growing the arrays with
  what a match reaches was measured at three times the worst case's time (0.48 to 1.5 seconds per 1,000 characters
  at the limit), and a match of such a program already costs a step an instruction for each character.
- Java 21: no language feature or API newer than 21, though the build here compiles for 25.
