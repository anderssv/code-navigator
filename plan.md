# Plan

Open work, ordered by value against complexity: the top of each section first. Done work moves to `plan-completed.md`.

- **Value**: high (wrong answers or damaged code otherwise, or a frequent need) / medium / low.
- **Complexity**: low (hours, contained) / medium (a few days, several files) / high (a design change).
- **Status**: ACTIVE (next up) / FUTURE / PARKED (revisit on demand). **Source**: where it came from. "Review 2026-11" is the
  two-round scope review of 0.2.1 (18 reviewers, flows from the entry points); its reports listed file and line per finding.

---

## 1. Now: high value, low or medium complexity

Fix these first: each one gives wrong answers, damages code, or misleads an agent today, and none needs a redesign.

### Inherited members lose their callers (call graph)
**Value: high** · **Complexity: medium** · ACTIVE · Source: review 2026-11 (queries, dead code, both rounds; confirmed by running cnav on itself)

A call through a subclass is recorded on the subclass (`Sub.foo`) and never mapped to the class that declares `foo`.
Verified: `cnavFindCallers --pattern='CodeNavigatorTask.buildOptionsMap$'` gives 0 callers; 57 Gradle tasks call it.
Everything built on the call graph inherits it:
- find-callers, impact, find-usages, call-paths: no callers or usages for inherited methods.
- dead code: they are reported HIGH (on cnav: `FileCache.getOrBuild`/`read`/`write`, every `taskOptionsMap`).
  `DeadCodeFinder.kt:142-202` spreads liveness down to subclasses, never up.
- Interfaces and abstract bases are looked up one level only (`CallTreeBuilder.resolveInterfaceDispatchCallers`,
  `ChangeImpactAnalyzer.callersOf`): `Impl : AbstractBase : Port` and sub-interfaces lose callers and callees.

Fix once, in the call graph: resolve a call's owner up the superclass chain to the declaring class (the class files
have the hierarchy), and walk all supertypes, not one level. Tests with real fixtures (inherited method, abstract
base, sub-interface).

Merges: "Potentially dead code in cnav's own codebase" (the `FileCache`/`*Cache.build()` methods it lists are this
bug), and the dead-code "base-class method only called through a subclass" finding.

### Call-graph and other caches: one versioned name, checked against what built them, safe writes
**Value: high** · **Complexity: medium** · ACTIVE · Source: review 2026-11 (call graph core, build hooks, dead code, cross-cutting) + internal

Results depend on which task ran last, and upgrades keep old graphs:
- Tasks share `call-graph-v2.cache`/`interface-registry.cache` but build them from different class sets (prod only vs
  prod+test). `FileCache.getOrBuild` only compares timestamps of the reader's own directories, so dead code reads a
  graph with test classes (on cnav: 0 TEST_ONLY findings, and with `--scope=all` every test class HIGH dead).
- The `-v2` rename only reached half the callers: `CallGraphCache.cacheFileFor` (`call-graph.cache`,
  `call-graph-<scope>.cache`), `test-call-graph.cache`, and Rank/Complexity/ChangedSince/Converge/Metrics/Report/
  PackageDeps still use old names, so they read graphs without inline/lambda/accessor edges.
- `FileCache.atomicWrite` uses one fixed `.tmp` name and ignores `renameTo`'s result: concurrent runs can leave a
  truncated cache that reads as fresh. Same for the run history (`RunHistory.kt:134/287`).
- Declared method names are joined with `,`; Kotlin backtick test names can contain commas, so a cached graph differs
  from a fresh one.
- Skipped-file warnings are lost on a cache hit; an empty test class directory makes the tagged graph rebuild on
  every run; the cache timestamp is taken after the scan; a removed directory still counts as fresh.
- With `-Pcnav.compile=false` the staleness check compares newest source and class across all modules at once.

Fix: one cache key per (format version, task's class set); store the set and check it on read; unique temp file +
atomic move; a structured format (merges the old "Structured cache format"); measure whether the cache is worth
keeping at all (old idea "Remove cnav disk cache entirely").

### Git: one runner, refs validated, paths decoded
**Value: high** · **Complexity: low** · ACTIVE · Source: review 2026-11 (git flow, cross-cutting, both rounds)

- **Security**: the user's ref goes straight into `git diff`/`git merge-base` (`GitDiffRunner.kt:24`,
  `GitChangedLines.kt`): `--output=<path>` makes git write a file. Reject refs starting with `-` and put `--` before
  paths.
- Three runners (`GitLogRunner`, `GitDiffRunner`, `GitChangedLines.git`) with different error handling, no
  timeout, and `redirectErrorStream(true)`, so git warnings are parsed as file names.
- Non-ASCII paths (æøå) come back quoted (`core.quotePath`) and are dropped; `GitChangedLines` also drops paths with
  spaces. Use `-z` / `-c core.quotePath=false`.
- `changed-since` and impact's `changed-since` mean different things (committed only vs. merge base to working tree);
  neither sees untracked files. Pick one meaning for both.
- `git log --all` counts stashes and every remote branch and isn't limited to the module's directory, so each module
  of a multi-module repo gets the whole repo's history; the `build/`/`target/` filter only works at the repo root.
- Tests: run git against a real temporary repository for changed-since (invalid ref, no repo, shallow clone,
  rename, quoted path).
- Old item "`cnavChangedSince` parameter naming" (`--ref` is unintuitive; `--since`) folds in here.

### Flags and numbers: parse what was given, reject what can't be parsed
**Value: high** · **Complexity: low** · ACTIVE · Source: review 2026-11 (registry)

- A FLAG is on whenever its key is present (`ParamDef.parseFrom`, `TaskRegistry.kt:87`): `-Dmove-tests=false` moves
  tests, and a `cnav-config.json` default `"no-follow": false` switches it on. Parse true/false values.
- INT/DOUBLE/BOOLEAN that don't parse silently become the default (`top=abc` gives 50); DATE fails. Fail with the
  task's usage hint. (Hard to decide for config files that rely on today's leniency: warn first?)
- Long numbers in `--compare-with`/durations throw in `RunHistory` although history must never fail a task.

### JSON in and out: one escaper, one parser
**Value: high** · **Complexity: medium** · ACTIVE · Source: review 2026-11 (registry, rewriter core, cross-cutting) + internal

- Three escape functions (`JsonBuilder.escapeJson`, `RunComparisonFormatter`, refactor `JsonSupport`); none escapes
  control characters (\b, \f, \u0000…), so output can be invalid JSON; NaN/Infinity throw.
- `PackageVolatilityFormatter.kt:50` formats with the system locale then parses: crashes in comma-decimal locales
  (Norwegian).
- The hand-written parser doesn't decode `\uXXXX`, `\/`, `\b`, `\f`; it reads `cnav-config.json` and the results
  passed back from Gradle workers. `PlanMutator` parses plan files with a regex.
- Fix: one small JSON library (kotlinx.serialization or Jackson) for all of it. Merges old "Replace regex JSON
  parsing with Jackson".

### Failures that report success
**Value: high** · **Complexity: medium** · ACTIVE · Source: review 2026-11 (moves, renames, adapters, cross-cutting, dead code)

Agents and CI read exit codes and "No changes needed":
- Maven refactoring goals print bad-parameter errors and exit 0 (Gradle fails); refactoring errors, a refused
  safe-delete, execute-plan step errors, a missing `--baseline` file and changed-since without `ref` exit 0 in both.
- move-file prints "No changes needed." when the move failed (missing file, existing target, wrong-file refusal):
  `MoveFileTask.kt:98`, `MoveFileMojo.kt:69`.
- Maven call-tree goals replace the real error with a fixed usage line; execute-plan reports an internal error
  instead of a Maven failure; test-coupling without `--ports` throws a raw `IllegalStateException`;
  change-signature with a bad `--defaults` prints a stack trace.
- Decide one rule (error → non-zero exit, in both adapters) and test it end to end.

### Refactorings run on stale or missing classes
**Value: high** · **Complexity: low** · ACTIVE · Source: review 2026-11 (adapters, build hooks, renames)

- Maven move-class, move-package, move-file, safe-delete, rename-method and execute-plan have no `@Execute` and no
  staleness check: safe-delete decides "no usages" from old or missing classes and deletes used code.
- rename-method reads compiled classes (call sites, override family) but is `requiresCompilation=false`, so Gradle
  doesn't compile first either.
- Fix: compile first and refuse stale classes, as the bytecode tasks already do.

### safe-delete: refuse when it can't be sure
**Value: high** · **Complexity: medium** · ACTIVE · Source: review 2026-11 (renames, both rounds)

It only sees bytecode calls from main classes to the exact class, so it deletes code that is still used:
calls from inside the same class, through an interface or superclass, inline functions, test-only use, other
modules; and it deletes the first function with the name even if it is an override. The usages it finds are never
shown. Until the type-resolution work below lands: check same-class and supertype calls, include test classes, and
refuse (with the reason) whenever a usage can't be ruled out.

### Help and docs that tell agents false things
**Value: high** · **Complexity: low** · ACTIVE · Source: review 2026-11 (help flow, cross-cutting, both rounds)

Agents follow these literally. All 134 commands in the help texts use real options; these are wrong:
- The agent-help `cnav()` jq helper (`AgentHelpText.kt:296`) keeps the CNAV markers, so every `| jq` recipe fails.
- `ConfigHelpText` says `-Pllm=true`/`-Pprod-only=true` still work (silently ignored) and lists `--llm=true` (fails
  the build); it shows one task's description and default for every task sharing an option name (`--pattern`,
  `--depth` default 5 on callers, `--method` "deprecated" on find-usages, `--top` 50 on metrics/balance).
- `doc/tasks.md` uses `-P` syntax 33 times (fails now) and covers ~20 of 59 tasks; README and docs describe
  `cnavLayerCheck` (removed) and `--exclude-framework` (it is `treat-as-dead`), use deprecated task names, and
  `rootPackage` only works for some tasks.
- AGENTS.md: tells agents to use `-Pllm=true`; its source layout lists files that don't exist (`JsonFormatter.kt`,
  `LlmFormatter.kt`) and calls `config/` dependency-free (it imports the refactor JSON parser).
- dead's scope notice says the default is `all`; it is `prod`.
- The `schemas` section example uses the deprecated `--methods=true`.

### Call graph: Kotlin edge cases still wrong
**Value: high** · **Complexity: medium** · ACTIVE · Source: review 2026-11 (call graph core, dead code)

- A recursive call through a lambda (`launch { poll() }` inside `poll`) is taken for a coroutine continuation: the
  back edge is removed and the body never linked. Decide by the class's superclass (`ContinuationImpl`), not the
  call-back.
- Needs investigation: an inline function called from its own class may get no edge (the owner is filtered out of the
  SMAP list, `CallGraphBuilder`), and inline edges match by name, so every SMAP class with a same-named function gets
  one.
- `$default` through `DefaultImpls` (interfaces compiled in the old mode) loses the caller: the bridge is in another
  class.
- dead: `copy-<hash>` with `-` or `_` in the hash is reported HIGH (`KotlinMethodFilter.kt:19`).
- `--branches` misses `internal` (`name$module`) and value-class (`name-hash`) functions (`BranchPlacer`), repeats
  the real function's branches on `$default` bridges, and shows `<field:INSTANCE>`.


## 2. Next: high value, high complexity

### Edit refactorings choose by name, not by type
**Value: high** · **Complexity: high** · FUTURE · Source: review 2026-11 (renames, rewriter core, both rounds)

rename-method, rename-param, rename-property and change-signature decide what to edit by identifier, so they edit
same-named members on other receivers and miss real uses, then report success:
- rename-method: any receiver, Kotlin and Java; misses unqualified calls (`with`/`apply`/extensions), callable
  references, infix calls, and callers through a subtype or the interface (bytecode scan matches the exact class).
- rename-param: renames `other.name`, shadowing locals, named arguments on any receiver; on constructors only the
  declaration (init blocks, initializers, `super(...)` break; `val`/`var` params only warn); misses overrides.
- rename-property: renames `x.prop` on any receiver and every `.copy(prop=)`, but not unqualified uses in the class.
- change-signature: rewrites every call with the name (other functions, other overloads) but only the first
  overload's declaration; no overrides or body; `TODO()` for defaulted params; trailing lambdas moved into the
  brackets; positional arguments dropped in mixed calls; `Map<String, Int>` split on the comma; no Maven mojo.
- Kotlin `object` declarations unsupported in the declaration finder, despite CHANGELOG; two finders disagree.
- Without the resolver (the batch path), renaming a class also renames same-named enum entries, nested classes,
  functions and named arguments.

Needs type resolution in the edit pass (the K1 resolver the move path already uses with a classpath). Merges the old
"Refactoring 'compile to verify' warning is unconditional": once edits are resolved, report "all N sites updated"
and warn only on unresolved ones.

### Moves: lost edits, wrong files, imports, atomicity
**Value: high** · **Complexity: high (parts low)** · ACTIVE · Source: review 2026-11 (moves, refactor, rewriter core, both rounds) + field-test(greitt)

Low-complexity parts first:
- move-file picks the wrong file: no `/` boundary in the path match (`MoveFileRewriter.kt:29-31`, `Service.kt`
  matches `UserService.kt`), duplicates not reported, and the wrong-file check runs after writing.
- move-package refuses multi-class files even when every class is requested (batch fallback uses
  `allowMultiClass=false`, `MoveClassRewriter.kt:247-253`), leaving the package half moved.
- Old item "`cnavMoveClass --from-file`: parameter mismatch accepted, rewrote 67 files" (greitt): reject a target
  that looks like a class, never rewrite symbols not declared in the moved file, guard on blast radius.

Then the design:
- move-package writes facade/multi-class moves to disk first, then writes the batch from the original texts:
  their edits are lost and moved files come back (`MoveClassRewriter.kt:207-209, 251, 374-385`). The move paths copy
  the same logic (list and map helpers, three import loops, three write helpers); unify them so every path computes
  all changes in memory first.
- Imports: `import old.pkg.*` users get no new import; aliased and indented imports aren't rewritten; nested,
  companion and constant imports (`old.Foo.Inner`, `old.Foo.Companion.x`) keep the old package; `package x;` and
  `package x // c` aren't matched (three package regexes).
- No write is atomic; two batch moves to the same target overwrite each other; execute-plan applies plans partly
  and its preview checks each step against the original files, so preview ≠ apply. Merges old "Post-execution
  simulation drift detection".
- Tests: no end-to-end test for moves in Gradle; none for move-package/execute-plan, errors or exit codes in Maven.

### Gradle and Maven drift: shared orchestrators for every task
**Value: high** · **Complexity: high** · FUTURE · Source: review 2026-11 (adapters, cross-cutting) + internal

About 35 tasks have no orchestrator, so each adapter carries its own copy of the pipeline, and the copies have
drifted: Maven `report` ignores `-Dno-follow` (stores null, checks "true"); `plan-file`, `baseline`, `html` and
execute-plan paths resolve against the project in one adapter and the working directory in the other (Maven DSM
`html` turns an absolute path into a relative one); dead code scans different directories; complexity and
simulate-move have no orchestrator; changed-since checks a missing classes dir in Maven only.
Also: change-signature has no Maven mojo and `TaskOptionSyncTest.kt:80` skips goals without one (`?: continue`);
about 10 Gradle refactoring tasks use only the invoked project's sources (crash at an aggregator, edit one module
while reading all); the Gradle worker uses Kotlin compiler 2.0.21 while core builds against 2.2.0; Maven find-callers/
find-callees skip the misplaced-option warning; `cnav-config.json` at a multi-module root is ignored in subprojects
(needs investigation). Merges old "Reduce Gradle/Maven duplication via orchestrator extraction" and "`cnavConverge`
(Gradle) reads only the current module's classes".

### Gradle tasks tested end to end; configuration cache
**Value: medium** · **Complexity: medium** · FUTURE · Source: review 2026-11 (adapters, cross-cutting)

No test runs a Gradle task end to end (TestKit): the worker classloader, PSI classpath and option wiring are never
exercised, while Maven has `mavenTest`. `build.gradle.kts` claims configuration-cache support but every task reads
`Task.project` at execution time; no test runs with `--configuration-cache`.


## 3. Wrong numbers and results in analysis tasks

### Architecture metrics: wrong numbers and disagreeing tasks
**Value: high** · **Complexity: medium** · FUTURE · Source: review 2026-11 (architecture, dsm, both rounds) + field tests

- `metrics`/`report` count external packages in `packages` (99 for cnav, which has 38); `avg-fan-in` always equals
  `avg-fan-out`.
- `balance`: its own `RingDetector` instead of `cnavRings`' inversion rings, ignores the rings config and
  `dsm-depth` (every edge distance=0 on cnav); `OVER_ENGINEERED` can never happen. `FileToPackageMapper` only maps
  `src/main|test` at the git root, so submodules get 0 volatility and balance never says DANGER.
- `strength`: no UNKNOWN category despite CHANGELOG (all-unknown edges become CONTRACT, then BALANCED); ignores
  `dsm-depth`; with `include-external` it and `balance` disagree.
- simulate-move: drops intra-package edges (misses cycles a move creates), lists surviving cycles as removed and
  added, ignores `--dsm-depth`/root package; its move logic is a copy of `PlanMutator.applyMove`.
- type-affinity ring impact only removes edges.
- complexity: `--scope=prod` still counts test callers.
- cohesion: detail mode counts only the same package while the score counts parent/child; its own root/nesting
  detection breaks on the default package; ties sort by file-walk order (also in MoveSuggester, StructureGrouper),
  so `--top` differs between machines.
- Old items folded in: "`cnavBalance` volatility values lack context", "`cnavConverge --mode=risk` includes
  complexity=0 classes".

### Dead code: remaining false positives and gaps
**Value: high** · **Complexity: medium** · FUTURE · Source: review 2026-11 (dead code) + internal

(The inheritance and cache bugs above are the big ones.) Also:
- Code reached only from framework entry points (`@TaskAction`, `@GetMapping`), `main` or static initialisers is
  HIGH dead, because those entry points don't count as users (on cnav: `RingsTask.render`,
  `MoveClassTask.handleFileMove`).
- Anything with `$` in its name (nested classes, sealed variants, companions) is never checked (hard to decide:
  pinned by tests, but hides real dead code).
- `--baseline` is skipped when nothing is dead, so "N removed" never shows; Gradle and Maven resolve its path
  differently.
- ambient defaults to scope=all, so `--domain` also checks test classes and can fail `--fail-on-violation` builds;
  test-coupling ignores `--scope`.
- Old items folded in, with their notes:
  - "Meta-annotation traversal": `@RestController` → `@Controller` → `@Component`, so excluding `Component` doesn't
    exclude `@RestController`. Resolve meta-annotations transitively from the annotation classes on the classpath
    (needs "Full classpath scanning"); covers custom stereotypes automatically.
  - "Transitive dead code detection": a method is transitively dead if all its callers are dead; iterate to a fixed
    point, with levels `DEAD`, `TRANSITIVELY_DEAD`, `TEST_ONLY`, `SHRINKING` (declining caller trend).
  - "`cnavDead --scope=prod` no-visible-effect guidance" (explain when the filter changes nothing) and "Remove
    `junit` from `FrameworkPresets`" (`--treat-as-dead=junit` has no effect: test classes are live).

### Queries: patterns, library types, consistent options
**Value: medium** · **Complexity: medium** · FUTURE · Source: review 2026-11 (queries) + field tests

- find-usages finds nothing for library types/methods (`java.io.File`): it only resolves project classes, and its
  hint points to another query that also finds nothing. It drops usages from the target's own class and can print
  "1 reference" with an empty list (`UsageCollapser.kt:52`).
- Class patterns also match through package names (`CodeNavigatorTask` matches ~140 classes in find-class); in
  find-callers/callees the `.` in `Class.method` is "any character", so compiler classes become extra roots.
- Subclasses are labelled interface "implementations".
- Collapse lambda/coroutine bodies into their source method in every call tree (`CallGraph.sourceMethodOf`, used by
  impact and find-string-constant already).
- Old items folded in: "`why-depends` ignores `format=json`/`llm`" (both still call `format`), "`--owner-class`
  missing from `cnavFindCallers`", "`cnavSize` rejects `--scope`", "Consistent `--project-only` support across all
  tasks".

### Ktor endpoints: more route shapes
**Value: medium** · **Complexity: medium** · FUTURE · Source: review 2026-11 (queries)

Paths come from the last string constant before the route call: a non-`const` path is reported at the parent's path,
typed Resources (`get<Users> {}`) are left out, and tests cover one fixture shape. Guards set up other than through
`authenticate` or a project wrapper (role checks in the handler, per-route plugins) aren't seen.

### Windows: line endings and path separators
**Value: medium** · **Complexity: medium** · FUTURE · Source: review 2026-11 (rewriter core)

Refactorings never normalise CRLF before PSI parsing, so resolver offsets can land in the wrong place; import
ordering turns CRLF into LF and drops blank lines between groups; with a classpath, `\` source paths never match
the resolver's `/` paths so a move retargets nothing; `RenameLocationFinder` and a file-name helper split on `/` only.
Needs a Windows CI run.

### Performance on large codebases
**Value: medium** · **Complexity: medium** · FUTURE · Source: review 2026-11 (several)

Unmeasured, but quadratic or repeated work: cohesion, `PackageDepthCalculator`, MoveSuggester and complexity scan all
dependencies per package/class; converge risk searches all hotspot files per class; `RingDetector` is packages ×
edges and type-affinity runs it per candidate; `TypeMatcher.SetMatcher` checks every target per class; every run
re-reads all class files several times (freshness walk, annotation/inline/dead-code scans uncached); the diff builds
a full m×n table (~1.6 GB at 20k lines) and the text diff compares by position. Measure on a large project first.

### Help, size and duplicates
**Value: medium** · **Complexity: low** · FUTURE · Source: review 2026-11 (help) + field-test(ra-backend)

- duplicates reports pairs only (a block copied 3 times shows as several pairs); `--min-tokens` ≤ 0 crashes; it is
  dominated by generated files (old item "`cnavDuplicates` is dominated by generated files": add `--exclude` and
  skip `@Generated`/`generated/`).
- size and duplicates print paths relative to the source root, which agents can't open.

### Architecture of cnav itself
**Value: medium** · **Complexity: medium** · PARKED · Source: review 2026-11 (cross-cutting) + internal

All packages form one dependency cycle: `config` imports the refactor JSON parser, `formatting` ↔ `dsm`,
`relations` ↔ `bytecode`, the bytecode package depends on feature packages; ~35 class-directory scans handle
unreadable class files three ways (reported, swallowed, crashing: `SourcePositionResolver`, used by impact). Old
items folded in: "Hexagonal architecture analysis of cnav itself", and the DANGER balance edge
`no.f12.codenavigator → navigation.types` (`AgentHelpText` importing `FrameworkPresets`).

### Review the code no reviewer opened
**Value: medium** · **Complexity: medium** · FUTURE · Source: review 2026-11 (coverage check)

196 of 453 production files (~13,500 lines) were opened by neither review round: dsm 37 (cycles, rings, DSM,
move-suggest, suggest-structure, formatters, HTML), the Gradle and Maven adapters 56, the git-history builders in
`analysis` 19, `classinfo` 11, `classmetrics` 8, `symbol` 6, `bytecode` 6, and a few in other packages. Review them
by entry point (the code-review skill's scope mode), tracing each with `cnavImpact`; files no entry point reaches are
dead or test-only.


## 4. Features

### Shared `--granularity=package|file|class` across structural (`cnavDsm`) and change-based (`cnavChangeCoupling`) coupling, plus a combined "belongs together" view
**Value: high** · **Complexity: medium** · ACTIVE · Source: internal (design discussion)

Motivation: "does file/class X belong in the same package as Y" needs two independent signals — structural coupling (do they actually reference each other in code) and change coupling (do they habitually get edited together) — cross-referenced. Right now `cnavDsm` is package-only and `cnavChangeCoupling` is file-only, so they can't be joined on a common key.

**Structural side (`cnavDsm`/new `cnavFileDeps`)**: `DsmDependencyExtractor` already produces real class-pair bytecode edges; `DsmMatrixBuilder` currently only aggregates them up to package pairs. Class and file granularity are different aggregation levels over the *same* underlying data, not separate implementations:
- **class**: no aggregation — expose the class-pair edges directly (this already exists internally as `DsmMatrix.classDependencies`, used today only for `--cycles=true` drill-down; needs to become a first-class output shape).
- **file**: aggregate class-pairs by `sourceFile` (this is what was previously scoped as a separate `cnavFileDeps` task — folding it into `cnavDsm --granularity=file` avoids a second task/orchestrator/formatter trio).
- **package**: current behavior, unchanged.

**Change-coupling side (`cnavChangeCoupling`)**: currently file-level only, driven by raw git file paths from `ChangeCouplingBuilder`.
- **package**: straightforward — map each changed file path to its containing package (strip source root, take directory) and aggregate co-change counts at that level. No new data source needed.
- **class**: git operates on files, not classes, so **real per-class attribution is out of scope for now — a file stands in for its class** when the mapping is unambiguous (the common one-class-per-file case: label the pair with the class name instead of the path). A file that declares multiple top-level classes (sealed hierarchies, multi-class files) stays labeled by file path rather than being split or over-attributed to every class it contains. This is a labeling/display change over the existing file-level co-change computation, not a new attribution model — call this out explicitly in the task's help text so it isn't mistaken for true class-level git blame attribution.

**Combined view**: once both sides share one granularity enum, join structural DSM edges and change-coupling pairs at the same granularity and surface pairs that score high on *both* — a much stronger "these belong together" signal than either alone (structural-only misses shared-concept-but-not-directly-referenced pairs; change-coupling-only is noisy from incidental same-PR edits). Where to land the join (a new `cnavConverge`-style mode vs. a field on one of the two existing outputs) is still open — decide once both sides support the shared granularity.

**Order of work**: (1) `cnavDsm --granularity=class|file|package` first, since the underlying class-pair data already exists and this unblocks the file-level piece without a new task; (2) `cnavChangeCoupling --granularity=package|class` next; (3) the combined view last, once both sides can be keyed the same way.

### Consider: operation sequences as the primary interface
**Value: high** · **Complexity: high** · FUTURE · Source: design-discussion

Could the sequence-of-operations pattern (`--plan-file`) become the default mode rather than an add-on? Instead of many dedicated targets (cnavCycles, cnavDsm, cnavRings, cnavBalance, cnavSimulateMove), a single target accepts a JSON describing what to analyze and what virtual mutations to apply. This would:
- Eliminate many separate targets in favour of one composable interface
- Unify `cnavSimulateMove` into the plan format (just another step + "then show cycles")
- Allow agents to express complex queries in one invocation

Trade-offs:
- Requires robust JSON validation with clear error messages when fields are missing or malformed
- Discoverability is worse (no `--help` per task, everything is JSON schema)
- Simple queries become more verbose
- Existing per-task interface is already well-established

Could be a new single target (`cnavAnalyze --plan-file=...`) alongside the existing tasks, not replacing them immediately.

### Auto-suggest refactoring sequences
**Value: high** · **Complexity: high** · FUTURE · Source: design-discussion

Needs the JSON parsing item above first.

Now that `--plan-file` supports simulating N sequential moves, can we automatically suggest a sequence? Heuristics to explore:
- Start with weakest-link edges from `CycleBreakAnalyzer` — for each, identify which class to move and where
- Greedy: try moving each class on a weak edge to the "other side", pick the move that reduces cycle count the most, repeat
- Type affinity: if a class has higher affinity to another package (from `cnavTypeAffinity`), suggest moving it there
- Ring violations: classes in the wrong ring (from emergent detection) are candidates for moves
- Combine: score = cycle_reduction × affinity_alignment × ring_improvement

Output: a suggested `plan-file` JSON that the agent (or human) can review, adjust, and then execute.
Prerequisite: `--plan-file` wiring complete + Jackson JSON parsing for robust plan validation.

### PSI-based refactoring operations
**Value: high** · **Complexity: varies** · FUTURE · Source: internal

Correction: there is no `ChangeSignatureMojo` (see the Gradle/Maven drift item); the edit operations below should wait for the type-resolution work above.

Now that `cnavRenameMethod` has been migrated to PSI (v0.1.90), the compiler integration barrier is gone — we have a working two-phase architecture (ASM location finding → PSI editing in isolated classloader) that new operations can reuse.

Inspired by [Martin](https://github.com/audunstrand/martin) by Audun Fauchald Strand.

**Catalog updated**: `cnavSafeDelete` and `cnavChangeSignature` (steps 3 and 5 below) are already implemented (`SafeDeleteTask`/`SafeDeleteMojo`, `ChangeSignatureTask`/`ChangeSignatureMojo`, both with `*WorkAction` PSI editors) — struck from the remaining work, kept in the order list for context. Nothing else in the full catalog exists yet (confirmed: no `extract-*`, `convert-to-*`, `inline`, `add-named-arguments`, `introduce-parameter-object`, `pull-up-method`, `replace-constructor-with-factory`, or `encapsulate-field` goals registered in `TaskRegistry`).

**Help text is now data-driven** (unreleased after 0.1.119): per-task `TaskDoc` in `TaskDocs.kt`, rendered by `HelpRender`; `cnavAgentHelp` has install / guide / `--task` layers plus a generated `skill` section. Java PSI support for `cnavFindDeclaration` and a `--section=skill` that writes files directly (instead of printing) are the open follow-ups.

**Precursor shipped**: `cnavFindDeclaration` (unreleased after 0.1.119) exposes PSI-exact declaration ranges (lines, columns, offsets, signature) as a read-only search. Every extract-* operation below needs exactly these ranges as input, and an agent can already use them to do a manual extract without text-splitting. Java sources are not covered yet — the embedded compiler ships a Java PSI too, but it is a separate code path.

**Effort key (post-PSI migration):**
- **Low** = PSI tree walking + text replacement, no type resolution needed.
- **Medium** = Needs bytecode-guided location finding or cross-file coordination.
- **High** = Needs `BindingContext` / full type resolution (not yet implemented).

**Recommended implementation order (quick wins first):**
1. `cnavConvertToExpressionBody` / `cnavConvertToBlockBody` — trivial, validates pattern (low)
2. `cnavExtractVariable` / `cnavExtractConstant` — single-file (low)
3. ~~`cnavSafeDelete`~~ — **DONE**, leverages existing dead code detection (low)
4. `cnavConvertToDataClass` — single-file with PSI validation (low)
5. ~~`cnavChangeSignature`~~ — **DONE**, reuses RenameLocationFinder, high value for agents (medium)
6. `cnavExtractParameter` — combines single-file + cross-file (medium)
7. `cnavExtractInterface` — medium, high value for architecture improvements

**Full catalog:**

Extract operations:
- `cnavExtractFunction` (high — needs BindingContext)
- `cnavExtractVariable` (low)
- `cnavExtractConstant` (low)
- `cnavExtractParameter` (medium)
- `cnavExtractInterface` (medium)
- `cnavExtractSuperclass` (medium)

Inline / simplify:
- `cnavInline` (medium)
- `cnavConvertToExpressionBody` / `cnavConvertToBlockBody` (low)

Signature & structure:
- ~~`cnavChangeSignature`~~ — **DONE** (medium)
- `cnavAddNamedArguments` (medium)
- `cnavIntroduceParameterObject` (medium)
- `cnavPullUpMethod` (medium)
- `cnavReplaceConstructorWithFactory` (medium)

Type conversions:
- `cnavConvertToDataClass` (low)
- `cnavConvertToExtensionFunction` (medium)
- `cnavConvertToSealedClass` (medium)
- `cnavTypeMigration` (high — needs BindingContext)
- `cnavConvertPropertyToFunction` (medium)

Safety:
- ~~`cnavSafeDelete`~~ — **DONE** (low)
- `cnavEncapsulateField` (medium)

**Notes:**
- All "medium" operations follow the two-phase pattern proven by `cnavRenameMethod`: ASM finds locations → PSI edits.
- "High" operations blocked on BindingContext. Consider Martin delegation until we add support.

### Pass-through services
**Value: medium** · **Complexity: medium** · FUTURE · Source: field-test(greitt) + design review

A service-tier class that adds a layer of indirection without absorbing any logic — the mirror image of the adapter-coupling check above (there, logic is missing from where it belongs; here, a class exists but is empty ceremony).

**The originally proposed predicate — "a service method with exactly one outgoing call" — does not survive Kotlin bytecode.** Measured against this repo's own compiled classes:
- `CallGraphBuilder.build` is a textbook one-line delegate (`= buildTagged(dirs.map { ... })`) and compiles to **~20 invoke instructions** — the inline `map` is inlined into the body. Any pass-through using `let`/`map`/`require`/`also` is a false *negative*.
- Every public method with non-null params emits `Intrinsics.checkNotNullParameter`, so the naive count is 2, not 1.
- `CallGraph` callee sets also carry synthetic `<field:...>` and `<class-literal>` refs, and are `Set`s — repeat calls collapse.
- Across 1,766 real named methods here, **229 (13%) are single-call-and-branchless and 90 (5%) delegate to a project-internal type**. On any real app that's ~100 raw candidates before port filtering. Per-method flagging is noise — confirming the false-positive risk originally flagged.

What makes it defensible is moving the unit of judgment from method to **class**:
- **Subjects**: `HexRingsOutput.serviceTier` minus port implementors — reuse `TestCouplingOrchestrator.driveAdapterCandidates` verbatim, it already computes this shape.
- **Per method**: after a noise filter (`kotlin.jvm.internal.*`, `CollectionsKt`, `StringsKt`, iterator machinery, field/class-literal refs), all remaining calls resolve to ports via the existing `resolvePortInterface`; branch count 0; no field writes.
- **Class predicate**: a pure pass-through class has `WMC == methodCount` (zero branches anywhere) and touches no field but the port. Both numbers already exist — `MethodComplexityAnalyzer` and `FieldAccessAnalyzer`. Report only classes with ratio ≥ 0.8 and ≥ 3 methods.
- **Weight writes only**, reusing `PortMethodClassifier` — read-side pass-through is idiomatic, as that file already argues.
- **Strongest corroborator**: descriptor identity between the service method and the port method it calls (same args in, same return out, untouched = ceremony). Needs the descriptor-aware scan from the ambient-input check above, which is why that one goes first.

Ship as a **report only** — never wire it to `--fail-on-violation`.

### `cnavChangedSince` → layered impact predictor
**Value: medium** · **Complexity: medium** · FUTURE · Source: internal

Largely covered by `cnavImpact` (0.1.126+: transitive callers, interfaces, endpoints, tests, `changed-since`). What is left: historically co-changed files and same-package peers as lower-confidence tiers.

Expand from single-hop blast radius into multi-signal impact predictor: direct callers → transitive callers → interface implementor callers → historically co-changed → same-package peers. Each with confidence tier.

### `cnavConverge`: unify intersect and risk mode output
**Value: medium** · **Complexity: medium** · FUTURE · Source: field-test(kotlin-htmx)

Field-tested on kotlin-htmx: both modes work and produce correct, actionable results independently (intersect found real LATENT/MISSING ABSTRACTION package pairs; risk correctly surfaced a high-churn, high-complexity, high-coupling class as the top hit). But the two modes are completely separate pipelines with no shared output — no combined view like "this class is high-risk AND it's in a cyclically-coupled package pair." An agent wanting the full picture currently has to run both and correlate manually.

Would need `ConvergeOrchestrator`'s risk-mode entries (per-class) to cross-reference intersect-mode's package-pair edges (`ConvergedEdge.source`/`.target` via `ClassComplexity.className.packageName()`) — e.g. a risk entry whose class's package is on both sides of an ACT_NOW edge could be flagged/boosted. Not attempted yet; the two modes' underlying `SourcePathIndex`-based path resolution already gives both a shared way to key off the same file, so the plumbing exists — just the correlation logic and a combined output shape don't yet.

### Port volatility lockstep detector
**Value: medium** · **Complexity: medium** · FUTURE · Source: internal

Cross-reference interfaces with volatility. If port interface changes as frequently as its adapter, the abstraction isn't stable.

### Full classpath scanning option
**Value: medium** · **Complexity: medium** · FUTURE · Source: internal

Also the prerequisite for meta-annotation traversal in dead code, and for find-usages on library types.

`--classpath=true` to scan full runtime classpath. Applies to list/find/class/interfaces/usages. AI agents frequently need library API signatures.

### `cnav-config.json` — consolidated project config (rings + modules + defaults)
**Value: high** · **Complexity: medium** · FUTURE (partly done) · Source: field-test(greitt, v0.1.106)

One file, three top-level sections, sharing one location (`cnav-config.json` at project root) — but each section still has its own parser rather than a single unified one (see note at the end).

**Actual current schema** (flat, not nested under a `"config"` wrapper):
```json
{
  "defaults": {
    "format": "llm",
    "scope": "prod",
    "packageFilter": "no.mikill.greitt",
    "excludeAnnotated": ["org.springframework.stereotype.Component"]
  },
  "ringNames": ["domain", "port", "application", "infrastructure", "web-output", "web-input", "composition-root"],
  "hints": {
    "domain": ["*Domain*", "*Event", "*Exception", "*Types"],
    "port": ["*Port", "*Repository", "*Client"]
  },
  "overrides": {
    "no.mikill.greitt.web.RoutePaths": "web-input"
  }
}
```

**`rings` (hints/overrides/ringNames)** — **SUPERSEDED** (v0.1.115-SNAPSHOT). This whole model is gone: `cnavRings` now derives rings from dependency inversions rather than a package/hint-based ladder, so `RingsHintsConfig`, `hints`, and `ringNames` no longer exist — `cnav-config.json` rejects them outright with a message pointing at the new `rings` section (`expected`, `compositionRoots`, `adapters`, `notAdapters`). See "Derive cnavRings from dependency inversions" in `plan-completed.md`.

**`defaults`** — **DONE** (v0.1.112). New `CnavConfig.loadDefaults`/`applyDefaults` in core (`no.f12.codenavigator.config`) reads the `defaults` object as string values and merges it under a task's properties map — **any param name for any task works generically**, since it's just a key/value merge before `ParamDef.parseFrom(properties)` runs; there's no per-task allowlist, unmatched keys are silently ignored exactly like an unrecognized CLI flag. Precedence: explicit CLI options > `cnav-config.json` defaults > a task's own hardcoded `ParamDef` default.
- **Gradle**: wired once, centrally, in `CodeNavigatorTask.buildOptionsMap()` — covers **every** Gradle task automatically, no per-task changes needed.
- **Maven**: no shared base task exists (see orchestrator-extraction notes above), so each mojo needs an explicit `project.applyConfigDefaults(buildPropertyMap())` wrap (added to `MavenSupport.kt`). **Now wired for all ~48 Maven mojos** (v0.1.112) — the 37 sharing the plain `enhanceProperties(buildPropertyMap())` pattern via bulk mechanical edit, `find-callees`/`find-callers` via the one shared `CallTreeMojoSupport.execute()` call site, `why-depends` directly (it didn't even call `enhanceProperties`, a separate pre-existing minor gap left as-is), and `rename-class` for free via its `MoveClassMojo` superclass. Left out on purpose: `cnavHelp`/`cnavAgentHelp`/`cnavConfigHelp` — pure help output, no task-level params for a default to meaningfully apply to. Verified end-to-end with a real local Maven install (`./mvnw install`) against a scratch project: config default applies with no `-D` flag given, explicit `-Dformat=text` still overrides it, on both a plain mojo (`why-depends`) and the shared-support path (`find-callers`).

  Found one more small Maven-only divergence while verifying: `CallTreeMojoSupport`'s "no methods found" path used a raw `println(...)` instead of `OutputWrapper.emptyResult(config.format, ...)`, ignoring `--format` — Gradle's `CallTreeTaskSupport` didn't have this gap. Fixed alongside since it was a one-line change in the same file.
- Verified end-to-end against the real plugin (Gradle composite build) that a config default applies when no CLI flag is given, and that an explicit CLI flag still overrides it.
- Not done: "always show active defaults in output header when config is in use" (original concern about implicit defaults hiding active config) — no output currently surfaces which defaults came from the file vs CLI vs hardcoded.
- Also candidate but not implemented: `ci.maxCycles`/`ci.maxViolations` for the `--fail-on-violation` CI gate (raised in v0.1.111 field feedback) — works today via the generic mechanism (`{"defaults": {"max-cycles": "0"}}`), just not given dedicated `ci.*` schema treatment.

**`modules`** — **NOT CURRENTLY NEEDED**: Gradle workspace discovery is automatic from the real project dependency graph; unrelated siblings are excluded without configuration. Add include/exclude overrides only if field use finds legitimate exceptions.

**Deferred cleanup**: N/A — `RingsHintsConfig` no longer exists (see the `rings` entry above); this cleanup item is moot.

### Interpretation/hint fields in JSON output
**Value: medium** · **Complexity: medium** · FUTURE (partly done) · Source: field-test(bass-ra)

First concrete instance shipped (v0.1.112): `JsonFormatter.formatCycles` now emits `"testInvolvement":{"testInvolved":N,"total":M}` as a real structured field, landed as part of the formatting-layer-boundary fix. Establishes the shape (per-result field, not a wrapper object) — reuse this pattern for the rest.

Still only TEXT/LLM: `BALANCE_INTERPRETATION`/`COUPLING_INTERPRETATION` strings, `cnavRings`' test-involvement line and package-mode notice (`cnavRings` JSON isn't structured at all yet — see the new item above), and any other task's interpretation footer. Applies to: `cnavBalance`, `cnavCoupling`, `cnavRings` (any task that appends an interpretation/notice today).

### `TaskGuidance` — structured context output for all tasks
**Value: medium** · **Complexity: high** · FUTURE (partly done) · Source: internal

The `TaskGuidance` data class already exists (`no.f12.codenavigator.formatting.TaskGuidance`, 13 lines: `purpose`/`parameterGuidance`/`interpretation`) and has exactly one real instance — `TestCouplingGuidance.GUIDANCE`, used by `TestCouplingTask`/`TestCouplingMojo` via `OutputWrapper.wrapWithGuidance(...)`. That's a working precedent, not the full rollout — the plan's actual ask ("for all tasks", "replaces scattered `*_INTERPRETATION` constants") hasn't happened. The scattered `*_INTERPRETATION` constants (balance, coupling, rings, etc.) are still scattered. Remaining work: define a `TaskGuidance` instance per task and wire it into the no-params fallback / LLM header uniformly, following the `TestCouplingGuidance` pattern.

```kotlin
data class TaskGuidance(
    val purpose: String,
    val parameterGuidance: String,
    val interpretation: String,
)
```

### Preview-by-default for write commands
**Value: medium** · **Complexity: low** · FUTURE · Source: field-test(bass-ra)

Safer default: preview mode on by default, explicit `--apply=true` to commit. Breaking change — needs deprecation cycle.

### Maven reactor workspace resolver
**Value: medium** · **Complexity: high** · FUTURE · Source: internal

Gradle's `AnalysisWorkspaceResolver` has no Maven equivalent — Maven mojos still see only their own module. Real support needs `MavenSession`/reactor project list threaded into every mojo (no shared base Mojo class exists today, so this is per-mojo wiring, not a single change point). Lower priority than the Gradle-side work since Maven-based multi-module cnav usage hasn't been field-tested yet.

### Module-qualified class identity for duplicate FQCNs
**Value: medium** · **Complexity: high** · FUTURE · Source: internal

`WorkspaceClassIndex.modulesOfClass()` correctly detects when the same FQCN exists in more than one module (`Map<ClassName, Set<String>>`), and that's surfaced in DSM/Cycles/Rings module labels. But the underlying dependency graphs (`PackageDependency`, `CallGraph`, etc.) are still keyed by `ClassName` alone — a genuine duplicate silently merges into one graph node, so cross-module edges touching a duplicated class can't be attributed to the correct module. This is a real correctness gap, not just a display one; fixing it means threading module identity into the dependency-extraction layer itself (`DsmDependencyExtractor`, `CallGraphBuilder`), which touches every consumer. High effort, parked until duplicate FQCNs across dependency modules are shown to matter in practice (uncommon with clean module boundaries).

### Module-level dependency aggregation/reporting
**Value: low** · **Complexity: medium** · FUTURE · Source: internal

Class/package-level analysis already runs against the shared workspace and labels results by module. A dedicated module-level view (e.g. "module A depends on module B via N class references, here are the top edges") doesn't exist yet — today you infer it by reading module labels across many package-level results. Low priority; the underlying data already exists in `AnalysisWorkspace`'s `dependencies`/`dependenciesOf`, so this would be a formatter/aggregation exercise, not new analysis.

### Structural ring mode improvement
**Value: medium** · **Complexity: medium** · FUTURE · Source: field-test(greitt, v0.1.102)

Improve the default `--mode=package` to detect ring subpackages by their dependency shape (not naming). A subpackage is Ring 0 if it has no framework deps, Ring 2 if it imports I/O — regardless of what it's called. Validates that detected ring boundaries are respected.

### Intra-package ring violations for emergent mode
**Value: medium** · **Complexity: medium** · FUTURE · Source: field-test(greitt, v0.1.102)

In emergent mode, report violations where a domain class (ring 0) within a package depends on an adapter class (ring 2) — upward dependencies within a package. Currently SCC collapse makes this hard to detect (cycles hide direction). May need pre-SCC edge analysis.

### `branches` follow-ups
**Value: medium** · **Complexity: medium** · FUTURE · Source: internal

`branches` shipped for Kotlin (see `plan-completed.md`). Left out of the first version:
- **Java and other JVM languages:** no conditions. Options: rebuild simple conditions from bytecode (jump instructions plus the call before them), or parse Java source.
- **Guard check uses branches:** `call-paths --guard` still counts a method as guarded if it calls the guard anywhere. With the branch outline it could require the guard call to come before the target call, and outside any branch that doesn't also contain the target.
- **`&&` / `||`:** in `if (a() && b())` the call `b()` only runs when `a()` is true; it is shown as an unconditional call before the branch.
- **Name matching:** calls are matched to bytecode callees by name only, so `cache.delete()` and `repo.delete()` in different branches each show both callees. Matching by line number would separate them when they are on different lines (needs call-site lines in the call graph).
- **Constructors and `init` blocks:** no branches for `<init>` (class body, property initializers, `init {}`).

### `test-involvement` line for cnavBalance
**Value: low** · **Complexity: medium** · PARKED · Source: field-test(bass-ra)

The `test-involvement: N of M … involve test sources` line (printed when scope=all) was added to cnavCycles and cnavRings (emergent), which retain class-level edges end-to-end. cnavBalance was deferred: its public result (`BalanceEntry`/`BalanceOutput`) is package-level and `BalanceOrchestrator` consumes the class-level `extractResult.data` internally without surfacing it. To add the line for Balance, thread a test-involvement count out of the orchestrator (it already has the class-level deps + can build a `SourceSetResolver` from the unfiltered tagged dirs) into `BalanceOutput`, then render via `TestInvolvement.notice(...)`.

The formatting-boundary cleanup this was waiting on is now done (see above) — `TestInvolvement.Counts` flowing through as a field on the orchestrator's output, rendered by the formatter, is the established pattern (`CyclesOutput`/`EmergentRingsOutput`). Apply the same pattern here whenever this gets picked up.

### `cnavMoveSuggest`: hexagonal architecture awareness
**Value: low** · **Complexity: high** · FUTURE · Source: field-test(bass-ra, v0.1.97)

Suggests moving ports into domain packages. Algorithm optimizes for proximity without understanding ring boundaries. Could use `cnavRings` to suppress suggestions violating ring boundaries.

### Test suite health
**Value: medium** · **Complexity: medium** · FUTURE (partly done) · Source: internal

- **Cache KotlinParser in rewriter tests** — 71% of test time in 5 classes. Sharing parsed AST could cut from 10.4s to ~3-4s.
- Done since: `FieldExtractor` has tests (`FieldExtractorTest`); `JsonFormatter`/`LlmFormatter` were split per feature.

### Gradle incremental task support
**Value: medium** · **Complexity: high** · FUTURE · Source: internal

`@InputFiles`/`@OutputFile`/`InputChanges`. Most beneficial for leaf tasks (`cnavListClasses`, `cnavFindSymbol`).

### Martin as external tool integration
**Value: medium** · **Complexity: high** · FUTURE · Source: internal

Delegate to Martin's daemon for extract/inline/change-signature operations. Unified UX, no compiler dependency bloat. Risk: external dependency on Martin maintenance. Effort higher than it looks (daemon lifecycle, error handling, version compat).

### Document that read-only analysis already supports any JVM language
**Value: medium** · **Complexity: low** · PARKED · Source: internal

Re-scoped from "Evaluate other JVM languages to support" after checking the actual code: the read-only analysis layer (`navigation/bytecode/`, 9 files — DSM, cycles, rings, hotspots, dead code, complexity, usages, call trees, etc.) is entirely ASM bytecode-based with zero source-language assumptions. It already works on Groovy/Scala/Java projects today, same as Kotlin, with no new code — the README already claims this (line 3: "Works with any JVM language... since it analyzes compiled bytecode"). What's missing is making the *write* side's limitation equally explicit (see next item) rather than letting the blanket "any JVM language" claim imply refactor operations too. Low effort: verify the claim still holds (re-run a couple of read-only tasks against a non-Kotlin/Java fixture if one's easy to construct) and tighten the docs.

### Refactor/write operations are Kotlin-PSI-only, no real path to other languages
**Value: low** · **Complexity: high** · PARKED · Source: internal

Checked the actual refactor-package code (prompted by a user question doubting the old item's "low effort" label): of the 5 refactor operations, only `RenameMethod` has a real per-language dispatch (`LanguageRenameRewriter` interface, `KotlinRenameMethodRewriter`/`JavaRenameMethodRewriter` — ~170/193 lines each, i.e. building the Java parallel cost a full second implementation). The other four — `ChangeSignature`, `SafeDelete`, `RenameParam`, `RenameProperty` — call straight into `KtPsiFactory`/`withKotlinPsiFactory` (kotlin-compiler-embeddable) with **no file-extension guard**: given a `.java` file (or any other JVM language source), they'll attempt to parse it with the Kotlin parser rather than rejecting it or routing elsewhere. `MoveClassRewriter` sits on OpenRewrite's `ChangeType`, nominally language-neutral, but its own file-path matching is hardcoded to `.kt` suffixes and the plan already documents real Kotlin-visitor traversal limits (`KotlinIsoVisitor` doesn't traverse 3+ levels of nested lambdas).

Real Groovy/Scala write support means sourcing a usable embeddable frontend per language and then building a second PSI-editing pipeline per operation (comparable cost to the one existing `RenameMethod` Java rewriter, × 4 more operations) — high effort, not the "low (research)" this used to be labeled. Parked rather than promoted; the immediate actionable follow-up is documenting the current failure mode (see item above), not building the support.

### cnavMoveFunction — move top-level Kotlin functions
**Value: low** · **Complexity: high** · PARKED · Source: field-test(bass-ra)

Move top-level functions (e.g. `objectMapper()` from `di/Serialization.kt` to `config/Serialization.kt`). Top-level functions in Kotlin compile to `*Kt` facade classes, so bytecode-level tracking works, but the refactoring operation needs to handle the source differently (no class declaration to move, just function bodies).

### Per-package health dashboard
**Value: low** · **Complexity: medium** · FUTURE · Source: internal

Aggregate all per-package metrics into a single view: volatility, coupling strength breakdown, distance profile, cycle involvement, balance assessment. Could be a mode of `cnavMetrics` (`--by-package=true`) or separate `cnavPackageHealth` task.

### `cnavTestHealth` — verify all test methods actually ran
**Value: medium** · **Complexity: medium** · PARKED · Source: user-feedback

Count `@Test`-annotated methods from bytecode, compare against JUnit XML results, flag the delta. Catches silently skipped tests (e.g., non-`Unit` return types).

### `cnavDiff` — structural diff between builds
**Value: low** · **Complexity: medium** · PARKED · Source: internal

Compare two compiled states: added/removed/changed classes, methods, dependency edges. No demand from field use. Most diff needs handled by git-based tasks.

### `cnavUnused` — unused build dependencies
**Value: low** · **Complexity: medium** · PARKED · Source: internal

For each declared dependency JAR, extract package list. Scan project bytecode for references. Dependencies with zero references are candidates for removal. Caveat: runtime-only deps (JDBC drivers, logging backends) need exclusion mechanism. Niche — existing tools (gradle-lint, dependency-analysis) already cover this.

### `cnavFakeCoverage` — verify all ports have fakes
**Value: low** · **Complexity: low** · PARKED · Source: internal

Scan interfaces matching a pattern (`*Repository`, `*Client`), check each has at least one implementation in test source set. InterfaceRegistry + test source filter — infrastructure exists.

### `cnavContextUsage` — verify consistent test context usage
**Value: low** · **Complexity: medium** · PARKED · Source: internal

Check that test classes use a shared test context rather than constructing dependencies ad-hoc.

### `cnavInterfacePurity` — check interfaces use domain types
**Value: low** · **Complexity: medium** · PARKED · Source: internal

For interfaces matching a pattern, check method signatures reference only domain-package types (not DTO/infrastructure types).

### Kotlin name-mangled method display
**Value: low** · **Complexity: low** · PARKED · Source: internal

Methods like `validateAndParse-IoAF18A` — add `[inline-class-mangled]` note in output.

### Improve `cnavAnnotations` discoverability
**Value: low** · **Complexity: low** · PARKED · Source: field-test(v0.1.44)

Task alias (`cnavFindByAnnotation`), retention policy documentation in help text. No-results hint for `-Pmethods=true` already done (v0.1.46).

### Suppress root-package deprecation warning when auto-detection matches
**Value: low** · **Complexity: low** · PARKED · Source: internal

If configured `rootPackage` matches auto-detection, suppress warning.

### TextEdit as universal edit primitive
**Value: low** · **Complexity: low** · PARKED · Source: internal

Martin's `SourceRewriter` (43 lines). We already have PSI — marginal added value.

### Daemon mode with warm compiler environment
**Value: low** · **Complexity: medium** · PARKED · Source: internal

Gradle daemon already provides JVM reuse. Marginal benefit.


## 5. Open questions, rejected and parked ideas

### Scope decision: tool vs. platform
**PARKED** · Source: internal

40 tasks today, 20+ planned. Stay focused (TaskRegistry scales) or invest in extensibility (plugin system, composable pipelines)?

### Evaluated and rejected

- **CLI-first architecture** — REJECTED. Build-tool plugins provide frictionless installation, version management, transitive deps. CLI would require separate install + JVM coordination. Shared orchestration extraction achieves dedup without DX regression.
- **Classpath discovery via Gradle init script** — NOT NEEDED. We already run inside Gradle.
- **Policy split across a port boundary** — REJECTED (design review): the rule lives half in SQL the analyzer can't read; at most attach "port call receives N literal constants" as evidence on another finding.

### Parked future ideas

- **Cross-reference hotspots with bytecode**: Combine `cnavHotspots` with `cnavCallers`/`cnavDeps`. (internal)
- **Entity ownership / main developer**: Who "owns" each file by contribution weight. Mode on `cnavAuthors`. (internal)
- **Architectural-level grouping**: Aggregate file-level results by logical component/layer. (internal)
- **Source-level structural analysis**: Analyze imports from source without compilation. (internal)
- **Fail fast on wrong bytecode**: Replace `ScanResult<T>` partial-fail with hard failure. (internal)
- **Abstractness per package** (`A` metric): Not needed for Balanced Coupling pipeline. Add as standalone if demand emerges. (internal)
- **Custom entry-point config file** (`.cnav-entry-points`): Framework presets cover most cases. (internal)
- **DI-aware `cnavInjectors`**: Solvable with `cnavUsages -Ptype=X` + interface dispatch. (internal)
- **Stable JSON schemas** (`cnavSchema`): JSON is self-describing. Agents infer from examples. (internal)
