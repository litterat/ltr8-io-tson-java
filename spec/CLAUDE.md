# spec/ — the spec cache and the Part 3 draft

On this branch `tson-part1-data.md` and `tson-part2-schema.md` are Revision 41's proposed text, edited in place, with
`tson-rev41-changelog.md` recording each change: `git diff main -- spec/` is the proposal's text. The published text is at
`https://tson.io/raw/2026/40/`; when in doubt, re-fetch and check the revision number. `tson-rev40-changelog.md` is
the closed revision's change log, which keeps every register entry Revision 40 answered under its number. The
bundled schemas are not here: each is a resource of the module holding its library (the root `CLAUDE.md` says where,
`design/process.md` has their rules). One thing here is live:

- **`tson-part3-json.md` is drafted here and edited in place.** A finding is an edit in the same session, said in the
  commit. State the rule in the prose and, where the choice was open, why the alternative lost. The document never
  mentions this codebase. Keep edits to what implementation forced a decision about; a section you build against and
  leave unedited is one you are asserting is right.

`design/process.md` has the procedure.
