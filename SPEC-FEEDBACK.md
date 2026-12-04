# Spec feedback

Issues, ambiguities and inconsistencies found in the TSON spec while building this implementation. See `CLAUDE.md`
for why this file exists and when to add to it. Spec quotes are from 2026 Revision 40, Part 1 and Part 2, the
working copies in `spec/`, unless noted otherwise.

Format per entry: spec section, the problem, the interpretation this implementation chose, and a suggested
resolution where there is one.

**This register holds what is open against the current revision, and it renumbers from #1 each time a revision
closes.** It is an input to the next revision's adjudication, so its numbering is the numbering that revision's
change log will answer against: a stable index of the open set, not an archive of everything ever raised.

**Revision 40 closed every entry open against Revision 39; what is open against it is below.** The closed entries are
gone. The register as it stood is published with Revision 40 as its close-out record, and the change log in `spec/`
keeps each entry under its number: its §2 gives each verdict, its §3 each section's rule before and after, and its
§5 the readings the spec author ruled on. What the implementation still has to build for them is in `BACKLOG.md`.

**This file is the as-built record**, not a pointer to one: where an entry proposes a design this implementation
has built, the entry states the design, what is running and what is not, so that a reviewer editing the spec needs
nothing beside it. Where the evidence is a consumer of this library and not this library, the entry says so and
states what is running there on the same terms.

**Part 3 is edited, not registered.** [TSON-JSON] is drafted alongside the implementation, and
`spec/tson-part3-json.md` is edited directly as findings arise, with git history as its record. An entry spanning
Part 2 and Part 3 stays here and says which half is which.

**Numbers are not reused and gaps are left** while a revision is open, so a citation written against the open set
stays valid until the register renumbers.

**Cite the spec, not the argument that got it there:** `design/` and the Javadoc name the section that requires a
behaviour, and a `SPEC-FEEDBACK.md #N` citation is for an entry below, where there is no section to point at yet.
When an entry closes, its citations become spec citations and the entry is deleted.

---

## 1. §11.2: is "no recursive fetching" required, and of which sources?

**The problem.** [TSON-SCHEMA] §11.2 introduces its list with "when enabled SHOULD enforce", and the list holds
items worded as requirements: "**No recursive fetching.** A fetched schema's own `!!import` directives and externs
MUST NOT trigger further fetches; transitive dependencies must be pre-registered or pre-fetched." A MUST NOT under a
SHOULD has no single reading, and the transport-security item mixes the levels the same way. The item also does not
say what a fetch is: the section opens on network access, and a processor may obtain schemas from a directory or an
in-memory map by the same route.

**What is running.** This implementation obtains every schema it does not hold through one configured source, and a
schema obtained that way has its own `!!import`s and its externs' schemas obtained through the same source,
recursively, so each is subject to that source's allow-list and size limit and to the pin rules as the first was.
Both shipped sources, HTTP and file, deny by default. A locked library fetches nothing (§10.1), which is the
section's closing recommendation for production.

**The interpretation chosen.** The list is read at the level its lead-in gives, SHOULD, and recursion is kept: a
schema whose imports are not fetched cannot be resolved at all, and a deployment that wants no fetch on a request
loads its schemas at startup and locks.

**Suggested resolution.** Give each item of the list one level. If recursion is to be forbidden, say whether that
reaches a non-network source, and what a processor reports for a fetched schema whose import it holds no copy of.
The alternative that matches what is running: every fetch, a transitive one included, is subject to the same
allow-list, pin and size rules, and a closed library (§10.1) is how a deployment rules fetching out.

## 2. §8.1: in what order is `chain.subtypes` written?

**The problem.** §8.1 writes `supertypes` "sorted" and `subtypes` as "the inverse over the namespace of the schema
being resolved", with no order. `subtypes` is a `meta.set_type`, and §7.5 writes a set's elements "in source
declaration order" so that resolved documents are "compared as §8 writes them, with no table of unordered positions
to consult and no canonicalisation step". A family's members are declared across the documents of a closure (§3.3.4),
so they have no one source order: the order they are met in is the order of the `!!import` lines, which §2.2.3 says
carries nothing. A schema importing two schemas that each grow one family lists it one way, the same schema with its
imports written the other way round lists it the other, and two processors resolving one document can differ in
that list alone.

**What is running.** `subtypes` is sorted and without repeats, as `supertypes` is, in every chain this
implementation builds, so a family is one list for one set of members, whichever order the imports reaching it are
written or merged in. This implementation's conformance runner compares both lists sorted (`ResolvedForm`), so no
vector it runs depends on the order either way.

**The interpretation chosen.** Sorted, by the reasoning §8.1 already gives `supertypes`: one chain has one
spelling, and a derived cache that every reader discards and recomputes (§8.1) has no order of its own to keep.

**Suggested resolution.** Write `subtypes` sorted, as `supertypes` is.
