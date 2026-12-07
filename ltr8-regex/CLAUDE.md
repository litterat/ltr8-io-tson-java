# ltr8-regex — RFC 9485 I-Regexp

A Thompson-NFA/Pike-VM matcher (linear time, no backtracking). Depends on nothing and knows nothing of TSON. Never
delegate to `java.util.regex` — it is a laxer superset and not ReDoS-safe.
Outstanding work is in this directory's `BACKLOG.md`, not the root one.

- `\p{..}` is answered by the running JDK (`Character.getType`) unless the caller passes a source of categories in
  its constants: choosing a Java version chooses the Unicode version. The module carries no category table and
  neither detects nor reports a version; a test of a category uses a code point whose category is the same on every
  supported Java (`GeneralCategoryTest`). A source's answer that is no constant, or is `SURROGATE`, is an
  `IllegalArgumentException` from `matches` (`CategorySourceTest`).
- The syntax tree (`RegexNode`, `RegexCategory`) is not exported; `IRegex` and `IRegexSyntaxException` are the API
  (`IRegexTest`).
- `parse` judges the expansion limit and compiles; `matches` never throws `IRegexSyntaxException`. `NfaProgram.size`
  and its builder count alike, which `compile` checks on every pattern (`ExpansionLimitTest`).
- `IRegexSyntaxException.position()` is the code-point index of the first code point of the construct refused, a
  construct cut short by the end included (`RefusalPositionTest`).
- An input holding a lone surrogate matches no pattern, and the category source is never asked about one
  (`LoneSurrogateTest`).
- `NfaProgram`'s thread lists and closure stack are fixed at the program's size, which bounds them only while an
  epsilon instruction has at most two targets and is expanded at most once per closure (`ClosureStackTest`).
- Java 21: no language feature or API newer than 21, though the build here compiles for 25.
