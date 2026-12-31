# Task Reference

Generated from the task registry, the same source as `cnavHelp` / `mvn cnav:help`. Do not edit by hand:
regenerate with `CNAV_UPDATE_DOCS=1 ./gradlew test --tests '*TasksDocTest'`.

Maven takes the same options as `-D<name>=<value>` on `mvn cnav:<goal>` (e.g. `mvn cnav:find-callers -Dpattern=Foo.bar`).

## All tasks (Gradle)

```
# code-navigator plugin

One task in full (parameters, examples, JSON schema, how to read results): ./gradlew cnavHelp --task=<goal>
All tasks accept --format=json and --format=llm. AI coding agents should run ./gradlew cnavAgentHelp instead.
Optional options are in [brackets]. Patterns are case-insensitive regex with camelCase shorthand (OwnCont matches OwnerController).

## Bytecode analysis (needs compiled classes)

cnavImpact               Change impact of classes or methods (or everything changed since a git ref): every method that calls or references them, through every level, with the entry points it reaches and the tests to run
    [--pattern=<Class|Class.method>] [--file=<path>] [--line=<N>] [--changed-since=<git-ref>] [--depth=<N>] [--scope=all|prod|test] [--verbose] [--only=endpoints|tests|entry-points|impacted|changed|effects]
cnavListClasses          List all classes in the project
    --pattern=<regex> [--jar=<path-or-artifact>] [--scope=all|prod|test]
cnavFindClass            Find classes matching a regex pattern
    --pattern=<regex> [--jar=<path-or-artifact>] [--scope=all|prod|test]
cnavFindSymbol           Find methods and fields matching a regex pattern
    --pattern=<regex> [--jar=<path-or-artifact>] [--scope=all|prod|test]
cnavClassDetail          Show detailed class information (methods, fields, interfaces)
    --pattern=<regex> [--jar=<path-or-artifact>] [--scope=all|prod|test]
cnavFindCallers          Full call hierarchy: find all callers of a method, recursively
    --pattern=<regex> [--maxdepth=<N>] [--depth=<N>] [--project-only=false] [--filter-synthetic=false] [--scope=all|prod|test]
cnavFindCallees          Full call hierarchy: find all methods called by a method, recursively
    --pattern=<regex> [--maxdepth=<N>] [--depth=<N>] [--project-only=false] [--filter-synthetic=false] [--scope=all|prod|test] [--max-implementors=<N>] [--branches=true]
cnavCallPaths            Call paths from entry points to a target method; with guard, only the paths that skip the check
    [--from=<regex>] [--from-annotation=<regex>] --to=<regex> [--guard=<regex>] [--guard-depth=<N>] [--maxdepth=<N>] [--top=<N>] [--project-only=false] [--scope=all|prod|test] [--branches=true]
cnavFindInterfaces       Find implementations of an interface
    --pattern=<regex> [--scope=all|prod|test]
cnavTypeHierarchy        Show type hierarchy (supertypes upward, implementors downward)
    --pattern=<regex> [--project-only=false] [--scope=all|prod|test]
cnavPackageDeps          Show package-level dependencies
    [--package=<regex>] [--project-only=false] [--reverse=true] [--scope=all|prod|test] [--no-compare] --compare-with=<N|age> --trend=<window>
cnavWhyDepends           Show why one package depends on another at class level
    --from-package=<pkg> --to-package=<pkg> [--scope=all|prod|test]
cnavDsm                  Generate Dependency Structure Matrix
    [--package-filter=<pkg>] [--include-external=true] [--dsm-depth=<N>] [--dsm-html=<path>] [--cycles=true] [--cycle=<pkgA>,<pkgB>] [--scope=all|prod|test] [--plan-file=<path>] [--no-compare] --compare-with=<N|age> --trend=<window>
cnavCycles               Detect dependency cycles using Tarjan's SCC algorithm. Supports fail-on-violation for CI gating.
    [--package-filter=<pkg>] [--include-external=true] [--dsm-depth=<N>] [--fail-on-violation] [--max-cycles=<N>] [--scope=all|prod|test] [--plan-file=<path>] [--no-compare] --compare-with=<N|age> --trend=<window>
cnavSimulateMove         Predict cycle impact of moving a class to a different package without modifying code
    --type=<class> --to-package=<pkg> [--package-filter=<pkg>] [--dsm-depth=<N>] [--scope=all|prod|test] [--plan-file=<path>]
cnavFindUsages           Find project references to types, methods, and fields/properties
    [--owner-class=<class>] --method=<regex> --field=<name> --type=<class> [--file=<path>] [--line=<N>] [--outside-package=<pkg>] [--filter-synthetic=false] [--scope=all|prod|test] [--group-by=none|file] [--raw] [--include-impls]
cnavRank                 Rank types by importance (PageRank on call graph)
    [--top=<N>] [--project-only=false] [--collapse-lambdas=false] [--scope=all|prod|test]
cnavDead                 Detect dead code (unreferenced classes and methods)
    [--filter=<regex>] [--exclude=<regex>] [--classes-only=true] [--exclude-annotated=<ann1>,<ann2>] [--scope=all|prod|test] [--treat-as-dead=<name>] [--baseline=<path>] [--min-confidence=high|medium|low] [--include-suppressed] [--no-compare] --compare-with=<N|age> --trend=<window>
cnavFindStringConstant   Search string constants in compiled code matching a regex
    --pattern=<regex> [--scope=all|prod|test]
cnavAnnotations          Find classes, methods, and fields by annotation pattern
    --pattern=<regex> [--target=class,method,field] [--scope=all|prod|test]
cnavComplexity           Show fan-in/fan-out complexity per class
    --pattern=<regex> [--project-only=false] [--detail=true] [--collapse-lambdas=false] [--top=<N>] [--scope=all|prod|test] [--no-compare] --compare-with=<N|age> --trend=<window>
cnavClassMetrics         Per-class cohesion (TCC/LCC) and complexity (WMC/CBO/DIT) metrics
    [--min-methods=<N>] [--min-tcc=<0.0-1.0>] [--max-wmc=<N>] [--max-cbo=<N>] [--scope=all|prod|test]
cnavMetrics              Quick project health snapshot: classes, packages, fan-in/out, cycles, dead code, hotspots
    [--after=YYYY-MM-DD] [--top=<N>] [--no-follow] [--package-filter=<pkg>] [--include-external=true] [--exclude-annotated=<ann1>,<ann2>] [--treat-as-dead=<name>] [--scope=all|prod|test] [--plan-file=<path>] [--no-compare] --compare-with=<N|age> --trend=<window>
cnavChangedSince         Show blast radius of changes since a git ref (changed classes and their callers)
    --ref=<git-ref> [--project-only=false] [--scope=all|prod|test]
cnavContext              Gather full context for a class: detail, callers, callees, interfaces
    --pattern=<regex> [--maxdepth=<N>] [--project-only=false] [--filter-synthetic=false] [--scope=all|prod|test]
cnavDistance             Compute structural distance between coupled packages
    [--package-filter=<pkg>] [--include-external=true] [--dsm-depth=<N>] [--top=<N>] [--scope=all|prod|test]
cnavStrength             Classify integration strength of inter-package dependencies
    [--package-filter=<pkg>] [--include-external=true] [--dsm-depth=<N>] [--top=<N>] [--scope=all|prod|test] [--no-compare] --compare-with=<N|age> --trend=<window>
cnavCohesion             Score package cohesion: ratio of internal to total class dependencies per package. Edges into a parent or child package count as internal (as in move-suggest). Also scores each package within its feature (the first package below the project root) and each feature as a whole; a package weak alone but cohesive within its feature is LAYERED, not REVIEW
    [--package-filter=<pkg>] [--top=<N>] [--min-edges=<N>] [--scope=all|prod|test] [--no-compare] --compare-with=<N|age> --trend=<window>
cnavMoveSuggest          Suggest misplaced classes based on dependency gravity — classes with more edges to another package than their own. Edges into a nested (parent or child) package count as internal, and a nested package is never proposed as a destination: a service package that orchestrates a domain sub-package always references it more than itself, which is what layering is, not misplacement. Test classes are not subjects unless scope=test — use test-alignment for test placement, since a test's gravity follows its object mothers, not its subject
    [--package-filter=<pkg>] [--top=<N>] [--max-fan-in=<N>] [--scope=all|prod|test] [--plan-file=<path>]
cnavSuggestStructure     Group misplaced classes by target package — shows which classes should move together and computes structural drift
    [--package-filter=<pkg>] [--top=<N>] [--max-fan-in=<N>] [--min-group-size=<N>] [--scope=all|prod|test]
cnavBalance              Composite balanced coupling analysis: strength × distance × volatility
    [--package-filter=<pkg>] [--include-external=true] [--dsm-depth=<N>] [--top=<N>] [--after=YYYY-MM-DD] [--min-revs=<N>] [--no-follow] [--scope=all|prod|test] [--plan-file=<path>] [--no-compare] --compare-with=<N|age> --trend=<window>
cnavRings                Detect hexagonal architecture rings and report violations. Rings are derived from dependency inversions (a port implemented by a class that does I/O), so the ring count is emergent, not fixed — code with no inversion anywhere reports a single ring and says so. Violations are inner classes reaching outward across a boundary; same-ring edges are peers, not violations. Composition roots are excluded. Supports fail-on-violation for CI gating.
    [--scope=all|prod|test] --mode=removed [--bootstrap-config] [--fail-on-violation] [--max-violations=<N>] [--plan-file=<path>] [--no-compare] --compare-with=<N|age> --trend=<window>
cnavTypeAffinity         Find types in a shared package that are exclusively used by one feature — candidates to move closer to their consumer
    [--package=<regex>] [--threshold=<N>] [--scope=all|prod|test]
cnavReport               Consolidated codebase health report: metrics, cycles, rings, move-suggest, cohesion, dead code
    [--package-filter=<pkg>] [--include-external=true] [--top=<N>] [--after=YYYY-MM-DD] [--no-follow] [--exclude-annotated=<ann1>,<ann2>] [--treat-as-dead=<name>] [--scope=all|prod|test]
cnavConverge             Composite architectural signal: intersect mode cross-references cycles/rings/change-coupling into a ranked ACT NOW/LATENT/MISSING ABSTRACTION list; risk mode ranks classes by change-frequency x complexity x coupling. Includes test sources by default (scope=all); when the result is large it emits an advisory pointing at scope=prod / exclude, since manually-wired DI and shared test infrastructure often inflate it with cycles that don't exist in production.
    [--mode=intersect|risk] [--package-filter=<pkg>] [--exclude=<regex>] [--after=YYYY-MM-DD] [--min-shared-revs=<N>] [--min-coupling=<N>] [--max-changeset-size=<N>] [--no-follow] [--top=<N>] [--scope=all|prod|test]
cnavTestCoupling         Detect callers that bypass domain services by calling port interface methods directly. subject=tests (default) is the original TTTD check; subject=adapters checks driving adapters (routes/controllers) for use-case orchestration hiding behind a direct port WRITE call, invisible to rings (an adapter calling a port is exactly what dependency-direction analysis permits)
    --ports=<regex> [--detail=true] [--exclude=<regex>] [--subject=tests|adapters|both] [--write-methods=<Iface.method1>,<Iface.method2>] [--read-methods=<Iface.method1>,<Iface.method2>] [--fail-on-violation] [--max-violations=<N>] [--no-compare] --compare-with=<N|age> --trend=<window>
cnavTestAlignment        Check that every test sits with, and is named after, the class it tests. Infers the subject from the call graph (most distinct methods called, which sees same-package calls that imports cannot) and cross-checks it against the FooTest -> Foo convention; a package move is only proposed where both signals agree. Reports the package delta, the name delta, and duplicate test class names separately — they have different fixes, and no dependency metric can see any of them
    [--exclude=<regex>] [--fail-on-violation] [--max-violations=<N>]
cnavAmbient              Detect domain (ring-0) classes reading ambient input directly: the wall clock (Instant.now()), randomness (UUID.randomUUID()), the environment (System.getenv()) or the filesystem/network. Invisible to rings and every other direction check — it is a static call on an already-imported type, not a dependency edge
    [--domain=<regex>] [--categories=clock,random,env,io] [--detail=true] [--exclude=<regex>] [--fail-on-violation] [--max-violations=<N>] [--scope=all|prod|test]
cnavEffects              A method's side effects in the order they happen (DB writes, commits, HTTP calls, events, the project's own), with the lambdas, branches and loops they run in
    [--pattern=<Class|Class.method>] [--file=<path>] [--line=<N>] [--changed-since=<git-ref>] [--maxdepth=<N>] [--include-reads] [--scope=all|prod|test]
cnavEffectsObserved      The static effects of every method next to what a test run saw them do (OpenTelemetry spans) and which methods the tests ran (JaCoCo)
    --spans=<path> [--coverage=<path>] [--scope=all|prod|test]
cnavDecisions            Where a use case is decided: an entry point's branches and the calls that cross a ring (IN, OUT, through a PORT), with the arm each call sits in
    [--pattern=<Class|Class.method>] [--file=<path>] [--line=<N>] [--maxdepth=<N>] [--only=candidates] [--scope=all|prod|test]
cnavEntryPoints          Every entry point with the choices that decide whether it changes something, split by where they are made (way in, core, way out), and the systems it changes
    [--pattern=<name>] [--maxdepth=<N>] [--all] [--top=<N>] [--scope=all|prod|test]

## Git history (no compilation needed)

cnavHotspots             Rank files by change frequency
    [--after=YYYY-MM-DD] [--min-revs=<N>] [--top=<N>] [--no-follow] [--scope=all|prod|test]
cnavChurn                Show code churn (lines added/deleted per file)
    [--after=YYYY-MM-DD] [--top=<N>] [--no-follow] [--scope=all|prod|test]
cnavCodeAge              Show time since last modification per file
    [--after=YYYY-MM-DD] [--top=<N>] [--no-follow] [--scope=all|prod|test]
cnavAuthors              Show number of distinct contributors per file
    [--after=YYYY-MM-DD] [--min-revs=<N>] [--top=<N>] [--no-follow] [--scope=all|prod|test]
cnavCoupling             Find files that change together (temporal coupling)
    [--after=YYYY-MM-DD] [--min-shared-revs=<N>] [--min-coupling=<N>] [--max-changeset-size=<N>] [--top=<N>] [--no-follow] [--scope=all|prod|test]
cnavVolatility           Show package-level volatility from git history (change frequency and churn)
    [--after=YYYY-MM-DD] [--min-revs=<N>] [--top=<N>] [--no-follow] [--scope=all|prod|test]

## Source files (no compilation needed)

cnavFindDeclaration      Find Kotlin declarations by pattern and report their exact source boundaries (lines, columns, offsets) via the compiler PSI
    --pattern=<regex> [--kind=all|class|function|property|typealias] [--scope=all|prod|test]
cnavSize                 List source files by line count
    [--top=<N>] [--over=<N>] [--scope=all|prod|test]
cnavDuplicates           Detect duplicate code blocks across source files (import/package headers excluded)
    [--top=<N>] [--min-tokens=<N>] [--scope=all|prod|test]

## Refactoring (rewrites source files)

cnavRenameParam          Rename a method parameter and update all named-argument call sites
    [--pattern=<Class.method>] --target-class=<fqcn> --method=<name> --param=<name> --new-name=<name> [--preview]
cnavRenameMethod         Rename a method and update all call sites (including interface implementations)
    [--pattern=<Class.method>] --target-class=<fqcn> --method=<name> --new-name=<name> [--preview]
cnavMoveClass            Move and/or rename a class (or a whole file with from-file), updating all references (alias: cnavRenameClass)
    --from=<fqcn> --to=<fqcn> --from-file=<path> [--move-tests] [--preview]
cnavMoveFile             Move a Kotlin source file to a new package, updating all class and top-level declaration references
    --from-file=<path> --to-package=<pkg> [--move-tests] [--preview]
cnavMovePackage          Move all classes in a package to a different package, updating all references
    --from-package=<pkg> --to-package=<pkg> [--preview]
cnavRenameProperty       Rename a property (val/var) and update all access sites, constructor call sites, and copy() calls
    --target-class=<fqcn> --property=<name> --new-name=<name> [--preview]
cnavChangeSignature      Change method signature: add, remove, or reorder parameters. Rewrites declaration and all call sites.
    [--pattern=<Class.method>] --target-class=<fqcn> --method=<name> --params=<params> [--defaults=<defaults>] [--preview]
cnavSafeDelete           Delete a class or method only if it has no usages (verified via bytecode analysis)
    [--pattern=<Class.method>] --target-class=<fqcn> --method=<name> [--preview]
cnavExecutePlan          Execute a refactoring plan file, applying each move sequentially
    [--plan-file=<path>] [--preview]

## Help

cnavHelp                 List every task and its options; task=<goal> documents one task in full
    [--task=<goal>]
cnavAgentHelp            Show workflow guidance for AI coding agents
    [--section=<name>] [--topic=<name>] [--task=<goal>]
cnavConfigHelp           Show configuration reference for all parameters
cnavVersion              Show the installed version and every task with its options (for agents checking what exists)

## Feedback

To give feedback, ask your agent: "Review the usage of code-navigator. What was good? What was bad? What could be improved?"
Email: cnav@mikill.no    Issues: https://github.com/anderssv/code-navigator/issues

Made by Anders Sveen / https://www.mikill.no
```

## agent-help

```
## cnavAgentHelp

Show workflow guidance for AI coding agents.

Parameters:
  --section=<name>  (optional) Help section: install, setup, workflow, questions, interpretation, schemas, extraction, recommendations, refactor, getting-started, skill
  --topic=<name>  (optional) Philosophy topic: hexagonal, tttd, fakes, manual-di
  --task=<goal>  (optional) Full documentation for one task: parameters, examples, JSON schema, interpretation, caveats

Examples:
  ./gradlew cnavAgentHelp
```

## ambient

```
## cnavAmbient

Detect domain (ring-0) classes reading ambient input directly: the wall clock (Instant.now()), randomness (UUID.randomUUID()), the environment (System.getenv()) or the filesystem/network. Invisible to rings and every other direction check — it is a static call on an already-imported type, not a dependency edge. Needs compiled classes.
Detects domain (ring-0) classes reading ambient input directly: the wall clock (Instant.now(), System.currentTimeMillis()), randomness (UUID.randomUUID()), the environment (System.getenv()), the filesystem or the network. Invisible to cnavRings and every other direction check because it is a static call on an already-imported type, not a dependency edge.
Passing an injected Clock (now(clock)) is not flagged; a zone overload (now(APP_ZONE)) still is.

Use it when asking:
- Does domain code read the clock, randomness or environment directly?
- Why are my domain tests non-deterministic?

Parameters:
  --domain=<regex>  (optional) Regex naming the domain classes to check. Default: ring 0 as rings computes it — pass this when rings cannot produce a layered hexagon for the project (e.g. "\\.domain\\.|\\.model\\.")
  --categories=clock,random,env,io  (optional) Which kinds of ambient input to check for (comma-separated). Default: all four
  --detail=true  (optional) Show individual call details
  --exclude=<regex>  (optional) Exclude results matching this regex
  --fail-on-violation  (optional, default: false) Fail the build when violations exceed the configured threshold (no-fail-on-violation switches it back off)
  --max-violations=<N>  (optional, default: 0) Max allowed violations before failing the build (used with fail-on-violation)
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavAmbient
  ./gradlew cnavAmbient --categories=clock
  ./gradlew cnavAmbient --domain="\\.domain\\." --detail=true

JSON output (--format=json):
  {"domainClassCount": 40, "clockConvention": "...", "findings": [{"category": "CLOCK", "class": "com.example.Order", "method": "place", "call": "java.time.Instant.now", "sourceFile": "Order.kt", "line": 42}]}

Reading the results:
- The clockConvention line says whether the codebase already injects a Clock somewhere; if so, the fix is to thread that same Clock into the flagged classes.

Related: cnavRings, cnavTestCoupling
```

## annotations

```
## cnavAnnotations

Find classes, methods, and fields by annotation pattern. Needs compiled classes.
Finds classes, methods and fields annotated with names matching a regex. Scans all three targets by default; --target=class,method,field narrows it.

Use it when asking:
- Which classes use annotation X?
- Which methods have annotation X?
- Where do we use framework DI annotations?

Parameters:
  --pattern=<regex>  (required) Class/symbol name regex (camelCase-aware: MyService matches com.example.MyService)
  --target=class,method,field  (optional, default: class,method,field) Annotation targets to search (default: all)
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavAnnotations --pattern=RestController
  ./gradlew cnavAnnotations --pattern=".*Mapping"
  ./gradlew cnavAnnotations --pattern=Inject --target=field

JSON output (--format=json):
  [{"className": "com.example.MyController", "sourceFile": "MyController.kt", "classAnnotations": ["RestController"],
    "methods": [{"method": "getUsers", "annotations": ["GetMapping"]}]}]

Related: cnavFindUsages, cnavDead
```

## authors

```
## cnavAuthors

Show number of distinct contributors per file.
Distinct contributors per file. More developers on a module means more coordination; high author counts correlate with defects.

Use it when asking:
- Who owns this code?
- Which files have no clear owner?

Parameters:
  --after=YYYY-MM-DD  (optional, default: 1 year ago) Only consider commits after this date
  --min-revs=<N>  (optional, default: 1) Min revisions to include
  --top=<N>  (optional, default: 50) Max results
  --no-follow  (optional) Disable git rename tracking
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavAuthors
  ./gradlew cnavAuthors --min-revs=3 --top=20

JSON output (--format=json):
  [{"file": "src/main/kotlin/Service.kt", "authors": 5, "revisions": 25}]

Reading the results:
- Many authors means higher coordination cost and defect risk; one or two means strong ownership. Combine with cnavHotspots to find heavily changed files without an owner.

Notes:
- --scope=prod keeps files under the production source roots, --scope=test those under the test ones. Files outside them (build scripts, a README) only show with --scope=all.

Related: cnavHotspots
```

## balance

```
## cnavBalance

Composite balanced coupling analysis: strength × distance × volatility. Needs compiled classes.
Composite balanced-coupling verdict per package pair, combining cnavStrength, ring separation from cnavRings, and cnavVolatility. Needs compiled code and git history.

Use it when asking:
- Overall coupling health?
- Which package pairs are problematic?

Parameters:
  --package-filter=<pkg>  (optional) Only include packages under this prefix
  --include-external=true  (optional, default: false) Include dependencies on classes outside the project
  --dsm-depth=<N>  (optional, default: 0) Package grouping depth
  --top=<N>  (optional, default: all) Max results
  --after=YYYY-MM-DD  (optional, default: 1 year ago) Only consider commits after this date
  --min-revs=<N>  (optional, default: 1) Min revisions to include
  --no-follow  (optional) Disable git rename tracking
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)
  --plan-file=<path>  (optional) JSON file with refactoring steps (simulates moves for analysis tasks, executes them for execute-plan)
  --no-compare  (optional) Don't compare with, or record to, the run history. By default analysis tasks keep their last 50 runs in .cnav/history and print what changed since the previous run (e.g. 'cycles 3 → 4 (+1)', with the specific cycles or violations that appeared or went away)
  --compare-with=<N|age>  (required) Compare with an older stored run instead of the previous one: a run count (3 = three runs back) or an age (12h, 7d, 2w = the newest run at least that old)
  --trend=<window>  (required) Also show the trend: the value now, one window ago and two windows ago (a window of 7d shows now, 7 days ago and 14 days ago)

Examples:
  ./gradlew cnavBalance
  ./gradlew cnavBalance --package-filter=com.example
  ./gradlew cnavBalance --top=20

JSON output (--format=json):
  [{"source": "com.example.api", "target": "com.example.persistence", "strength": "FUNCTIONAL", "distance": 3, "sourceVolatility": 12, "targetVolatility": 8, "verdict": "DANGER", "suggestion": "..."}]

Reading the results:
- DANGER = FUNCTIONAL coupling that crosses rings with high volatility. TOLERABLE = poor modularity but low volatility; monitor. BALANCED = strength and distance are complementary, or intentional layering (MODEL/CONTRACT at short distance).
- Distance here is architectural rings crossed, not package-name nesting; co-located features in the same ring score 0. Composition roots are never DANGER because their fan-out is by design.
- Start here, then drill into cnavStrength, cnavDistance and cnavVolatility for the individual dimensions.

Related: cnavStrength, cnavDistance, cnavVolatility, cnavRings
```

## call-paths

```
## cnavCallPaths

Call paths from entry points to a target method; with guard, only the paths that skip the check. Needs compiled classes.
Lists the call paths from entry points to a target method, shortest first. Entry points come from a method regex (--from=...), a method annotation (--from-annotation=PostMapping), or both. Interface calls are followed into every implementor, and the step shows which interface it went through.
With --branches=true each step shows the conditions under which the step before calls it (e.g. [when (hard) › false ->], or [always]), read from the Kotlin source.
With --guard=... it lists only the paths that skip the check. A method counts as guarded when its qualified name matches, when it or its class carries a matching annotation, or when it calls a match within --guard-depth=1 calls. Entry points whose every path is guarded are listed separately.

Use it when asking:
- Can any endpoint reach X without going through the authorization check?
- How does a request get from this controller to that repository method?
- Which entry points end up calling X?

Parameters:
  --from=<regex>  (optional) Entry-point method regex (Class.method, camelCase-aware). Combine with from-annotation to keep only methods matching both
  --from-annotation=<regex>  (optional) Treat methods carrying a matching annotation as entry points (e.g. PostMapping|DeleteMapping); method-level annotations only
  --to=<regex>  (required) Target method regex (Class.method, camelCase-aware); library methods allowed
  --guard=<regex>  (optional) Report only paths that skip this check: a method counts as guarded when its name or an annotation on it or its class matches, or it calls a match within guard-depth calls
  --guard-depth=<N>  (optional, default: 1) How many calls deep a method may reach the guard and still count as guarded (1 = calls it directly, 0 = only methods matching the guard themselves)
  --maxdepth=<N>  (optional, default: 8) Max calls along a path
  --top=<N>  (optional, default: 50) Max entry points listed
  --project-only=false  (optional, default: true) Hide JDK/stdlib/library classes (default: on)
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)
  --branches=true  (optional, default: false) Show the branches (if/else, when, try/catch, ?:, loops, return/throw) each call sits in, with their conditions, read from Kotlin source

Examples:
  ./gradlew cnavCallPaths --from="Controller\\." --to="UserRepository\\.delete"
  ./gradlew cnavCallPaths --from-annotation="PostMapping|DeleteMapping" --to="UserRepository\\.delete" --guard="authorize|PreAuthorize"
  ./gradlew cnavCallPaths --from="Routes\\." --to="PaymentGateway\\.charge" --guard=requireRole --guard-depth=2 --scope=prod
  ./gradlew cnavCallPaths --from="Controller\\." --to="Repo\\.delete" --branches=true

JSON output (--format=json):
  {"targets": ["com.example.UserRepository.delete"], "guard": "authorize", "maxDepth": 8, "entryCount": 12,
   "entries": [{"entry": "com.example.AdminController.purge", "morePaths": false,
     "paths": [[{"method": "...", "sourceFile": "...", "lineNumber": 40, "via": "com.example.UserPort", "conditions": [["try", "if (force)"]]}]]}],
   "guardedEntries": ["..."], "truncated": false, "notes": ["..."]}
  ("conditions" only with branches=true: one list of branch labels per call site, [] when unconditional, left out when unknown)

Reading the results:
- An unguarded path is a suspect, not a finding: read the methods on it. The guard may run in a filter, interceptor or framework annotation that the call graph doesn't see; add those annotations to the guard regex.
- The guard check ignores call order and conditions: a method that calls the guard anywhere, even after the target or in one branch only, counts as guarded.
- With --branches=true, read the conditions of an unguarded path before calling it a hole: a step under [if (user.isAdmin)] or a catch may already be safe. [always] means the step runs whenever the step before does.
- No path is not proof: reflection and dependency-injection wiring can hide calls.

Notes:
- Paths step through project methods only by default; the target itself may be a library method. Use --project-only=false to step through library code too.
- At most 3 paths are listed per entry point and --top=50 entry points in total; raise --maxdepth=8 for longer paths.

Related: cnavFindCallers, cnavFindCallees, cnavAnnotations
```

## change-signature

```
## cnavChangeSignature

Change method signature: add, remove, or reorder parameters. Rewrites declaration and all call sites. Needs compiled classes.
Changes a method signature: add, remove or reorder parameters. Rewrites the declaration and all call sites; positional arguments are reordered, named arguments preserved. New parameters need defaults for existing call sites.

Use it when asking:
- Change a method's parameters?
- Add, remove or reorder parameters?

Parameters:
  --pattern=<Class.method>  (optional) Class.method, as for find-callers (simple class names are resolved from the sources). Alternative to target-class + method
  --target-class=<fqcn>  (required) Fully qualified class name
  --method=<name>  (required) Method name
  --params=<params>  (required) New parameter list (e.g. "limit: Int, offset: Int, query: String")
  --defaults=<defaults>  (optional) Default values for new params at call sites (e.g. "query=\"\"") comma-separated name=value pairs
  --preview  (optional) Preview changes without writing to source files

Examples:
  ./gradlew cnavChangeSignature --target-class=com.example.UserService --method=findUsers --params="limit: Int, offset: Int, query: String" --defaults="query=\"\""
  ./gradlew cnavChangeSignature --target-class=com.example.UserService --method=findUsers --params="offset: Int, limit: Int" --preview

JSON output (--format=json):
  {"preview": false, "changes": [{"filePath": "...", "before": "...", "after": "..."}]}

Related: cnavRenameParam, cnavRenameMethod
```

## changed-since

```
## cnavChangedSince

Show blast radius of changes since a git ref (changed classes and their callers). Needs compiled classes.
Blast radius of changes since a git ref: finds changed source files, maps them to compiled classes and shows their callers. Needs both git and compilation.
Changed means changed on this branch since it left the ref (the merge base), committed or not, plus untracked files: the same as cnavImpact --changed-since=<ref>. Only this module's files count.

Use it when asking:
- What is the blast radius of my changes?
- What is affected by the commits since main?

Parameters:
  --ref=<git-ref>  (required) Git ref to compare against (branch, tag, or commit SHA)
  --project-only=false  (optional, default: true) Hide JDK/stdlib/library classes (default: on)
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavChangedSince --ref=main
  ./gradlew cnavChangedSince --ref=v1.2.0
  ./gradlew cnavChangedSince --ref=HEAD~5

JSON output (--format=json):
  {"changedClasses": [{"className": "com.example.Service", "sourceFile": "Service.kt", "callers": [{"className": "com.example.Controller", "method": "handle"}]}],
   "unresolvedFiles": ["build.gradle.kts"]}

Notes:
- Scope limits both the changed classes and their callers.
- Non-class files (build scripts, resources) appear under unresolvedFiles. Follow up with cnavFindCallers to trace deeper.

Related: cnavFindCallers, cnavHotspots
```

## churn

```
## cnavChurn

Show code churn (lines added/deleted per file).
Lines added and deleted per file over git history. Pre-release churn is a good predictor of post-release defects.

Use it when asking:
- Which files are being rewritten repeatedly?

Parameters:
  --after=YYYY-MM-DD  (optional, default: 1 year ago) Only consider commits after this date
  --top=<N>  (optional, default: 50) Max results
  --no-follow  (optional) Disable git rename tracking
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavChurn
  ./gradlew cnavChurn --after=2024-06-01 --top=30

JSON output (--format=json):
  [{"file": "src/main/kotlin/Service.kt", "added": 400, "deleted": 350, "commits": 12}]

Reading the results:
- Large added+deleted with low net change means repeated rewriting: look for design instability or unclear requirements. Churn concentrated in a few files marks volatility hotspots; cross-reference with cnavComplexity. High churn in tests is usually fine.

Notes:
- --scope=prod keeps files under the production source roots, --scope=test those under the test ones. Files outside them (build scripts, a README) only show with --scope=all.

Related: cnavHotspots, cnavCodeAge
```

## class-detail

```
## cnavClassDetail

Show detailed class information (methods, fields, interfaces). Needs compiled classes.
Shows class signature: fields, methods, superclass, implemented interfaces and annotations.
Filters out constructors, synthetic methods, property accessors and data class boilerplate.

Use it when asking:
- What does class X look like?
- What does class X look like in a dependency JAR?

Parameters:
  --pattern=<regex>  (required) Class/symbol name regex (camelCase-aware: MyService matches com.example.MyService)
  --jar=<path-or-artifact>  (optional) Scan a JAR file instead of project classes. Value: file path or artifact coordinate (group:name)
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavClassDetail --pattern=ResetPasswordService
  ./gradlew cnavClassDetail --pattern=".*Client"
  ./gradlew cnavClassDetail --pattern="domain\\.DomainError"
  ./gradlew cnavClassDetail --pattern=MyClient --jar=com.example:client-sdk

JSON output (--format=json):
  [{"className": "...", "sourceFile": "...", "superClass": "...",
    "annotations": [{"name": "...", "parameters": {}}],
    "interfaces": ["..."], "fields": [{"name": "...", "type": "...", "annotations": [...]}],
    "methods": [{"name": "...", "parameters": ["..."], "returnType": "...", "annotations": [...]}]}]

Related: cnavContext, cnavFindDeclaration, cnavTypeHierarchy
```

## class-metrics

```
## cnavClassMetrics

Per-class cohesion (TCC/LCC) and complexity (WMC/CBO/DIT) metrics. Needs compiled classes.
Per-class cohesion (TCC/LCC) and complexity (WMC/CBO/DIT). TCC/LCC is the fraction of method pairs sharing field access; low values mean the class does unrelated things (MONOLITH verdict). WMC is summed cyclomatic complexity, CBO counts distinct non-JDK types in signatures, DIT is superclass depth.

Use it when asking:
- Which classes should be split?
- How cohesive is class X?

Parameters:
  --min-methods=<N>  (optional, default: 0) Minimum eligible method count to include a class
  --min-tcc=<0.0-1.0>  (optional, default: 0.0) Minimum Tight Class Cohesion to include a class
  --max-wmc=<N>  (optional, default: 2147483647) Maximum WMC (summed cyclomatic complexity) to include a class
  --max-cbo=<N>  (optional, default: 2147483647) Maximum CBO (coupling between objects) to include a class
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavClassMetrics
  ./gradlew cnavClassMetrics --min-methods=5
  ./gradlew cnavClassMetrics --min-tcc=0.0 --max-wmc=20

JSON output (--format=json):
  [{"className": "com.example.Service", "package": "com.example", "totalMethods": 12, "tcc": 0.21, "lcc": 0.35, "verdict": "MONOLITH", "wmc": 48, "cbo": 9, "dit": 1}]

Reading the results:
- A MONOLITH verdict with high WMC is the strongest split candidate. Filter noise with --min-methods=3.

Related: cnavComplexity, cnavCohesion
```

## code-age

```
## cnavCodeAge

Show time since last modification per file.
Months since each file was last changed. Stable old code is good; frequently changing old code with structural problems is a hotspot.

Use it when asking:
- Which code is mature and which is still moving?

Parameters:
  --after=YYYY-MM-DD  (optional, default: 1 year ago) Only consider commits after this date
  --top=<N>  (optional, default: 50) Max results
  --no-follow  (optional) Disable git rename tracking
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavCodeAge
  ./gradlew cnavCodeAge --after=2023-01-01 --top=20

JSON output (--format=json):
  [{"file": "src/main/kotlin/Legacy.kt", "ageMonths": 18, "lastChangeDate": "2025-04-01"}]

Reading the results:
- Old, stable and clean: leave it alone. Old but recurring in hotspots: legacy burden, prioritise. Young code across many files: active development area, expect churn.

Notes:
- --scope=prod keeps files under the production source roots, --scope=test those under the test ones. Files outside them (build scripts, a README) only show with --scope=all.

Related: cnavHotspots, cnavChurn
```

## cohesion

```
## cnavCohesion

Score package cohesion: ratio of internal to total class dependencies per package. Edges into a parent or child package count as internal (as in move-suggest). Also scores each package within its feature (the first package below the project root) and each feature as a whole; a package weak alone but cohesive within its feature is LAYERED, not REVIEW. Needs compiled classes.
Scores package cohesion: internal class dependencies divided by total (internal + outgoing). Low cohesion means a package whose classes depend more on other packages than on each other. Verdict per package: COHESIVE, REVIEW or THIN_LAYER.

Use it when asking:
- Which packages should be split?
- Is package X a real module or a dumping ground?

Parameters:
  --package-filter=<pkg>  (optional) Only include packages under this prefix
  --top=<N>  (optional, default: all) Max results
  --min-edges=<N>  (optional, default: 0) Minimum total edges (internal+external) to include a package
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)
  --no-compare  (optional) Don't compare with, or record to, the run history. By default analysis tasks keep their last 50 runs in .cnav/history and print what changed since the previous run (e.g. 'cycles 3 → 4 (+1)', with the specific cycles or violations that appeared or went away)
  --compare-with=<N|age>  (required) Compare with an older stored run instead of the previous one: a run count (3 = three runs back) or an age (12h, 7d, 2w = the newest run at least that old)
  --trend=<window>  (required) Also show the trend: the value now, one window ago and two windows ago (a window of 7d shows now, 7 days ago and 14 days ago)

Examples:
  ./gradlew cnavCohesion
  ./gradlew cnavCohesion --top=10
  ./gradlew cnavCohesion --min-edges=5
  ./gradlew cnavCohesion --package-filter=com.example

JSON output (--format=json):
  [{"package": "com.example.services", "classes": 7, "internalEdges": 12, "externalEdges": 30, "cohesion": 0.29, "verdict": "REVIEW"}]

Reading the results:
- Domain packages should be COHESIVE; port packages that hold only interfaces are legitimately THIN_LAYER. REVIEW is the split candidate. --min-edges=10 filters noise from tiny packages.

Related: cnavClassMetrics, cnavMoveSuggest
```

## complexity

```
## cnavComplexity

Show fan-in/fan-out complexity per class. Needs compiled classes.
Fan-in/fan-out coupling per class. Fan-out counts calls from this class to other classes; fan-in counts calls into it. Without a pattern, all project classes sorted by fan-out descending.

Use it when asking:
- Which classes are most coupled?
- Is class X a god object?

Parameters:
  --pattern=<regex>  (required) Class/symbol name regex (camelCase-aware: MyService matches com.example.MyService)
  --project-only=false  (optional, default: true) Hide JDK/stdlib/library classes (default: on)
  --detail=true  (optional) Show individual call details
  --collapse-lambdas=false  (optional, default: true) Set false to show lambda classes separately
  --top=<N>  (optional, default: 50) Max results
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)
  --no-compare  (optional) Don't compare with, or record to, the run history. By default analysis tasks keep their last 50 runs in .cnav/history and print what changed since the previous run (e.g. 'cycles 3 → 4 (+1)', with the specific cycles or violations that appeared or went away)
  --compare-with=<N|age>  (required) Compare with an older stored run instead of the previous one: a run count (3 = three runs back) or an age (12h, 7d, 2w = the newest run at least that old)
  --trend=<window>  (required) Also show the trend: the value now, one window ago and two windows ago (a window of 7d shows now, 7 days ago and 14 days ago)

Examples:
  ./gradlew cnavComplexity
  ./gradlew cnavComplexity --pattern=Service
  ./gradlew cnavComplexity --pattern=".*Controller" --project-only=false
  ./gradlew cnavComplexity --pattern="domain\\..*" --detail=true

JSON output (--format=json):
  [{"className": "com.example.Service", "sourceFile": "Service.kt", "fanOut": 12, "fanIn": 5, "distinctOutgoingClasses": 4, "distinctIncomingClasses": 3,
    "outgoingByClass": [{"className": "com.example.Repo", "callCount": 5}], "incomingByClass": [{"className": "com.example.Controller", "callCount": 3}]}]

Reading the results:
- High fan-in (>20 callers) on a concrete class suggests a god object or central service; on an interface, abstract class or repository it is normal.
- High fan-out (>15 distinct dependencies) means the class depends on too many things and is a decomposition candidate; in a formatter or controller it is often acceptable coordination.

Related: cnavRank, cnavClassMetrics, cnavHotspots
```

## config-help

```
## cnavConfigHelp

Show configuration reference for all parameters.

Examples:
  ./gradlew cnavConfigHelp
```

## context

```
## cnavContext

Gather full context for a class: detail, callers, callees, interfaces. Needs compiled classes.
Everything about a class in one call: class detail, callers tree, callees tree, interface implementors and implemented interfaces.

Use it when asking:
- Give me everything about class X
- I need the full picture before touching X

Parameters:
  --pattern=<regex>  (required) Class/symbol name regex (camelCase-aware: MyService matches com.example.MyService)
  --maxdepth=<N>  (optional, default: 2) Max call tree depth (default: 2)
  --project-only=false  (optional, default: true) Hide JDK/stdlib/library classes (default: on)
  --filter-synthetic=false  (optional, default: true) Set false to include synthetic methods (equals, hashCode, copy, componentN, etc.)
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavContext --pattern=ResetPasswordService
  ./gradlew cnavContext --pattern=".*Controller" --maxdepth=3
  ./gradlew cnavContext --pattern=MyService --format=json

JSON output (--format=json):
  {"classDetail": {"className": "...", "sourceFile": "...", ...}, "callers": [{"method": "...", "children": [...]}],
   "callees": [{"method": "...", "children": [...]}], "implementors": [{"className": "...", "sourceFile": "..."}], "implementedInterfaces": ["..."]}

Notes:
- The methods the pattern matches are always shown; scope decides what is listed under them. So --scope=test on a production method shows the tests that reach it.

Related: cnavClassDetail, cnavFindCallers, cnavFindCallees
```

## converge

```
## cnavConverge

Composite architectural signal: intersect mode cross-references cycles/rings/change-coupling into a ranked ACT NOW/LATENT/MISSING ABSTRACTION list; risk mode ranks classes by change-frequency x complexity x coupling. Includes test sources by default (scope=all); when the result is large it emits an advisory pointing at scope=prod / exclude, since manually-wired DI and shared test infrastructure often inflate it with cycles that don't exist in production. Needs compiled classes.
Composite architectural signal. intersect mode (default) cross-references cycles, ring violations and change coupling and reports package pairs where the signals agree: ACT NOW (structural + coupled), LATENT (structural only), MISSING ABSTRACTION (coupled only). risk mode ranks classes by change frequency × complexity × coupling degree.
Includes test sources by default. When the result is large it prints an advisory suggesting --scope=prod or --exclude=<regex>, since manually wired DI and shared test infrastructure often add cycles that do not exist in production.

Use it when asking:
- Where should I start refactoring?
- Which structural problems also hurt in practice?

Parameters:
  --mode=intersect|risk  (optional, default: intersect) Analysis mode: intersect (default, cross-references cycles/rings/change-coupling for a ranked ACT NOW/LATENT/MISSING ABSTRACTION list) or risk (change-frequency x complexity x coupling ranking)
  --package-filter=<pkg>  (optional) Only include packages under this prefix
  --exclude=<regex>  (optional) Exclude results matching this regex
  --after=YYYY-MM-DD  (optional, default: 1 year ago) Only consider commits after this date
  --min-shared-revs=<N>  (optional, default: 5) Min shared commits
  --min-coupling=<N>  (optional, default: 30) Min coupling degree %
  --max-changeset-size=<N>  (optional, default: 30) Skip commits touching more files
  --no-follow  (optional) Disable git rename tracking
  --top=<N>  (optional, default: 50) Max results
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavConverge
  ./gradlew cnavConverge --mode=risk
  ./gradlew cnavConverge --scope=prod
  ./gradlew cnavConverge --exclude="\\.di\\.|testutil|e2e"

JSON output (--format=json):
  {"mode": "intersect", "edges": [{"source": "com.example.api", "target": "com.example.db", "verdict": "ACT NOW", "hasCycle": true, "hasRingViolation": false, "couplingDegree": 0.7}], "advisory": "..."}
  risk mode: {"mode": "risk", "entries": [{"className": "...", "sourceFile": "...", "changeFrequency": 25, "complexity": 14, "riskScore": 0.81}]}

Reading the results:
- ACT NOW pairs are where a structural problem is already costing change effort. LATENT is structure with no change pressure yet. MISSING ABSTRACTION is co-change without a dependency, which usually means a concept with no home.
- Honours the project's cnav-config.json rings settings, so violations you have already corrected in config do not reappear here.

Related: cnavCycles, cnavRings, cnavCoupling, cnavReport
```

## coupling

```
## cnavCoupling

Find files that change together (temporal coupling).
Files that change together in the same commits: implicit dependencies invisible to call graphs. Complements structural cnavPackageDeps with behavioural data.

Use it when asking:
- Which files change together?
- Is there a hidden dependency between A and B?

Parameters:
  --after=YYYY-MM-DD  (optional, default: 1 year ago) Only consider commits after this date
  --min-shared-revs=<N>  (optional, default: 5) Min shared commits
  --min-coupling=<N>  (optional, default: 30) Min coupling degree %
  --max-changeset-size=<N>  (optional, default: 30) Skip commits touching more files
  --top=<N>  (optional, default: 50) Max results
  --no-follow  (optional) Disable git rename tracking
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavCoupling
  ./gradlew cnavCoupling --min-shared-revs=10 --min-coupling=50

JSON output (--format=json):
  [{"entity": "Service.kt", "coupled": "Repository.kt", "degree": 71, "sharedRevs": 10, "avgRevs": 14, "stale": false}]

Reading the results:
- High coupling degree (>60%) with many shared revisions is a strong implicit dependency: extract the shared logic or make it explicit. High degree with few shared revisions (<5) may be coincidence; wait for data.
- A test file coupled with its production file is expected. Pairs marked stale have not changed together recently.

Notes:
- --scope=prod keeps files under the production source roots, --scope=test those under the test ones. Files outside them (build scripts, a README) only show with --scope=all.

Related: cnavConverge, cnavPackageDeps
```

## cycles

```
## cnavCycles

Detect dependency cycles using Tarjan's SCC algorithm. Supports fail-on-violation for CI gating. Needs compiled classes.
Detects dependency cycles with Tarjan's strongly-connected-components algorithm. Unlike cnavDsm --cycles=true, which only finds pairwise A<->B edges, this finds true multi-node cycles (A->B->C->A) and shows class-level edges for each.

Use it when asking:
- Are there circular package dependencies?
- Gate the build on new cycles

Parameters:
  --package-filter=<pkg>  (optional) Only include packages under this prefix
  --include-external=true  (optional, default: false) Include dependencies on classes outside the project
  --dsm-depth=<N>  (optional, default: 2) Package grouping depth
  --fail-on-violation  (optional, default: false) Fail the build when violations exceed the configured threshold (no-fail-on-violation switches it back off)
  --max-cycles=<N>  (optional, default: 0) Max allowed cycles before failing the build (used with fail-on-violation)
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)
  --plan-file=<path>  (optional) JSON file with refactoring steps (simulates moves for analysis tasks, executes them for execute-plan)
  --no-compare  (optional) Don't compare with, or record to, the run history. By default analysis tasks keep their last 50 runs in .cnav/history and print what changed since the previous run (e.g. 'cycles 3 → 4 (+1)', with the specific cycles or violations that appeared or went away)
  --compare-with=<N|age>  (required) Compare with an older stored run instead of the previous one: a run count (3 = three runs back) or an age (12h, 7d, 2w = the newest run at least that old)
  --trend=<window>  (required) Also show the trend: the value now, one window ago and two windows ago (a window of 7d shows now, 7 days ago and 14 days ago)

Examples:
  ./gradlew cnavCycles
  ./gradlew cnavCycles --package-filter=com.example --dsm-depth=3
  ./gradlew cnavCycles --fail-on-violation --max-cycles=0

JSON output (--format=json):
  [{"packages": ["api", "service"],
    "edges": [{"from": "api", "to": "service", "classEdges": [{"source": "api.Controller", "target": "service.Service"}]}],
    "testInvolvement": {"testInvolved": 1, "total": 2}}]

Reading the results:
- A 2-package cycle is often fixable by inverting one dependency or extracting a shared interface. A cycle of 3+ packages is an architectural tangle: find the weakest edge (fewest references) and break there first.
- Cycles in leaf packages (utilities, helpers) are low risk. Cycles spanning architectural layers (api↔persistence, domain↔infra) are high risk.
- Each cycle reports how many of its edges touch test sources; a cycle that only exists through test infrastructure is usually a --scope=prod away from disappearing.

Notes:
- CI gate: ./gradlew cnavCycles --scope=prod --fail-on-violation --max-cycles=0. Raise max-cycles to allow a known baseline and ratchet it down.
- --plan-file=plan.json simulates moves before you make them.

Related: cnavWhyDepends, cnavDsm, cnavSimulateMove, cnavConverge
```

## dead

```
## cnavDead

Detect dead code (unreferenced classes and methods). Needs compiled classes.
Finds potential dead code: classes with no incoming type-level references and methods with no cross-class callers.
Kotlin noise (data class boilerplate, companion objects, coroutine inner classes, bridge methods, static initialisers) is filtered automatically. Results are 'potential': reflection-based usage cannot be seen statically.
All framework presets are active by default. Entry-point annotations (@GetMapping, @Scheduled) exclude a member from results; modifier annotations (@Transactional, @Cacheable) report it with LOW confidence; supertype entry points (JpaRepository) and receiver-type entry points (Ktor Route extension functions) are excluded.

Use it when asking:
- Is there dead code?
- What became unused after removing feature X?

Parameters:
  --filter=<regex>  (optional) Only show results matching this regex
  --exclude=<regex>  (optional) Exclude results matching this regex
  --classes-only=true  (optional) Show only unreferenced classes, skip dead methods
  --exclude-annotated=<ann1>,<ann2>  (optional) Exclude classes/methods bearing these annotations (simple names, comma-separated)
  --scope=all|prod|test  (optional, default: prod) Filter by source set: all, prod (production only), test (test only)
  --treat-as-dead=<name>  (optional) Treat framework-annotated code as potentially dead (all frameworks protected by default). Available: cdi, grpc, jackson, jakarta, jaxrs, jpa, junit, ktor, microprofile, quarkus, spring, validation. Use ALL to remove all framework protections.
  --baseline=<path>  (optional) Path to a previous dead JSON output file. Shows diff: removed, remaining, and new dead code since baseline.
  --min-confidence=high|medium|low  (optional, default: low) Only show findings at or above this confidence level (high = strongest removal candidates, low = include framework-invoked maybes). Default: low (show all).
  --include-suppressed  (optional) Include findings annotated with @Suppress("unused") (excluded by default)
  --no-compare  (optional) Don't compare with, or record to, the run history. By default analysis tasks keep their last 50 runs in .cnav/history and print what changed since the previous run (e.g. 'cycles 3 → 4 (+1)', with the specific cycles or violations that appeared or went away)
  --compare-with=<N|age>  (required) Compare with an older stored run instead of the previous one: a run count (3 = three runs back) or an age (12h, 7d, 2w = the newest run at least that old)
  --trend=<window>  (required) Also show the trend: the value now, one window ago and two windows ago (a window of 7d shows now, 7 days ago and 14 days ago)

Examples:
  ./gradlew cnavDead
  ./gradlew cnavDead --filter="service"
  ./gradlew cnavDead --exclude="Main|Test|Application"
  ./gradlew cnavDead --exclude="com\\.example\\.grpc"
  ./gradlew cnavDead --classes-only=true
  ./gradlew cnavDead --exclude-annotated="RestController,Scheduled"
  ./gradlew cnavDead --scope=prod
  ./gradlew cnavDead --treat-as-dead=spring
  ./gradlew cnavDead --treat-as-dead=ALL
  ./gradlew cnavDead --baseline=build/cnav/dead-baseline.json
  ./gradlew cnavDead --min-confidence=high
  ./gradlew cnavDead --include-suppressed=true

JSON output (--format=json):
  [{"className": "com.example.Orphan", "kind": "class", "sourceFile": "Orphan.kt", "confidence": "high", "reason": "NO_REFERENCES"},
   {"className": "com.example.Service", "memberName": "unused", "kind": "method", "sourceFile": "Service.kt", "confidence": "medium", "reason": "TEST_ONLY"}]

Reading the results:
- Kotlin inline functions are checked too: their calls are found from the markers the compiler leaves in each caller. An uncalled one is at most MEDIUM confidence, since classes built without debug info have no markers.
- Confidence HIGH = unreferenced in production and tests. MEDIUM = unreferenced in production but used by tests. LOW = carries framework annotations, likely invoked by reflection.
- Reason NO_REFERENCES = nothing points at it. TEST_ONLY = referenced only from test code.
- --scope=prod hides TEST_ONLY items; --scope=test shows only them (dead test infrastructure).
- --treat-as-dead=<preset> drops a framework's protection; --treat-as-dead=ALL drops all of them. Presets: cdi, grpc, jackson, jakarta, jaxrs, jpa, junit, ktor, microprofile, quarkus, spring, validation. 'quarkus' bundles jaxrs, cdi, microprofile, jpa, jakarta, validation and jackson.
- Save --format=json output as a baseline and pass it back with --baseline=dead-baseline.json to see removed/remaining/new items between runs.

Notes:
- Use --exclude=<regex> for generated packages and --exclude-annotated=<a>,<b> for entry points the presets do not know.

Related: cnavSafeDelete, cnavFindUsages
```

## decisions

```
## cnavDecisions

Where a use case is decided: an entry point's branches and the calls that cross a ring (IN, OUT, through a PORT), with the arm each call sits in. Needs compiled classes.
Where a use case is decided: one entry point's tree with only its branches (conditions as written) and the calls that cross a ring, each in the arm it runs in. Everything else is collapsed, so a method without either prints one line.
IN is a call towards the core, OUT one away from it, PORT one out through an interface that the outermost ring implements; the tree stops at a port. Rings are those of cnavRings, with its corrections in cnav-config.json.
Code after a branch that returns or throws runs only when that branch didn't: it is shown under 'otherwise', as the other arm.
A function that registers Ktor routes is split into one tree per endpoint, headed by its verb and path.
Branches in the outermost ring, on the way in, are marked when they look like the core's business, by what the condition does and where its arms lead: 'leaked decision?' works something out (amount > 100_000) and then calls IN; 'hidden rule?' works something out and calls nothing inwards; 'sandwich?' calls IN, branches on the answer and calls IN again from an arm; 'condition not traced' calls IN on a value whose origin isn't visible. They are listed at the end, strongest first, with sandwiches only counted (they are common where pages are rendered); --only=candidates prints just that list.

Use it when asking:
- Is this controller or route deciding something the core should decide?
- What choices does this use case make, and in which layer?

Parameters:
  --pattern=<Class|Class.method>  (optional) The entry point (Class.method), or a class for all its methods. Or give file + line
  --file=<path>  (optional) Source file of the declaration (with line): find usages from a position, e.g. from a diff or stack trace, without the class name
  --line=<N>  (optional) Line in file: the method or class declared or running there
  --maxdepth=<N>  (optional, default: 10) How deep to follow project methods
  --only=candidates  (optional) Print only the branches worth a look, without the trees
  --scope=all|prod|test  (optional, default: prod) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavDecisions --pattern=OrderController.submit
  ./gradlew cnavDecisions --pattern=AppKt --only=candidates

JSON output (--format=json):
  {"entryPoints": [{"method": "a.OrderRoutesKt.register", "endpoints": ["POST /orders"], "ring": 2, "outermost": true, "sourceFile": "OrderRoutes.kt", "line": 12, "tree": [{"type": "call|choice|otherwise|exit|branchNotKnown", "direction": "IN|OUT|PORT|INSIDE", "call": "a.OrderService.submit", "ring": 1, "line": 14, "implementations": [...], "cut": null, "label": "if (amount > 100_000)", "condition": "READS_ANSWER|UNKNOWN|WORKS_OUT", "candidate": "LEAKED_DECISION|HIDDEN_RULE|SANDWICH|UNTRACED", "text": "return", "children": [...]}]}], "candidates": [{"candidate": "LEAKED_DECISION", "sourceFile": "OrderRoutes.kt", "line": 14, "label": "if (amount > 100_000)"}], "ringsFound": true, "notes": [...]}

Reading the results:
- A mark is a question, not a verdict: read the code before moving anything. 'leaked decision?' is the strongest, the others are for reflection. Parsing a form or a protocol field is a common false hit.
- Checks of the request itself (a length, a format, a content type) also work something out, and often belong where they are. 'Valid or not' before one inward call shows as a sandwich.
- Not marked: an answer that only picks a response, a gate that stops on an answer and otherwise carries on, and anything in an outer class the core calls.
- '(branch not known)' lists calls that no call in the source matched (function references, object expressions). 'unknown from here' means the tree goes on where cnav can't follow.

Notes:
- Methods in test code are left out unless --scope says otherwise.
- Conditions are read from their shape, without types: a condition behind a helper is judged only when the helper is a single expression. A rule in an outer helper that calls nothing inwards is collapsed, so it isn't listed.
- Kotlin source only. Property getters with logic, 'break' and 'continue', and 'require'/'check' are not shown as branches.
- A class in the wrong ring gets wrong marks: check cnavRings when a direction looks odd.

Related: cnavRings, cnavEffects, cnavFindCallees
```

## distance

```
## cnavDistance

Compute structural distance between coupled packages. Needs compiled classes.
Structural distance between coupled packages: tree hops from source to target package in the package hierarchy. High distance with many dependencies is long-range coupling.

Use it when asking:
- How far apart are coupled packages?

Parameters:
  --package-filter=<pkg>  (optional) Only include packages under this prefix
  --include-external=true  (optional, default: false) Include dependencies on classes outside the project
  --dsm-depth=<N>  (optional, default: 2) Package grouping depth
  --top=<N>  (optional, default: all) Max results
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavDistance
  ./gradlew cnavDistance --top=20
  ./gradlew cnavDistance --package-filter=com.example

JSON output (--format=json):
  [{"source": "com.example.api", "target": "com.example.persistence", "distance": 2, "deps": 5}]

Reading the results:
- distance=1 is siblings or parent/child (close, expected). 2-3 is nearby subtrees, normal for api→service or service→persistence. 4+ is very different parts of the tree; review whether an interface or shared module should mediate.
- High distance plus high dependency count is the priority case for an abstraction boundary or co-location.

Related: cnavStrength, cnavBalance
```

## dsm

```
## cnavDsm

Generate Dependency Structure Matrix. Needs compiled classes.
Dependency Structure Matrix: a compact grid of inter-package dependencies. Row depends on column; cells show reference counts. Highlights cyclic dependencies with class-level detail.
External dependencies (JDK, libraries) are filtered out unless --include-external=true.

Use it when asking:
- Give me an overview of the package structure
- Which packages are tangled?

Parameters:
  --package-filter=<pkg>  (optional) Only include packages under this prefix
  --include-external=true  (optional, default: false) Include dependencies on classes outside the project
  --dsm-depth=<N>  (optional, default: 2) Package grouping depth
  --dsm-html=<path>  (optional) Write interactive HTML matrix to file
  --cycles=true  (optional) Show only cyclic dependencies with class-level edges
  --cycle=<pkgA>,<pkgB>  (optional) Show only the cycle between two specific packages
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)
  --plan-file=<path>  (optional) JSON file with refactoring steps (simulates moves for analysis tasks, executes them for execute-plan)
  --no-compare  (optional) Don't compare with, or record to, the run history. By default analysis tasks keep their last 50 runs in .cnav/history and print what changed since the previous run (e.g. 'cycles 3 → 4 (+1)', with the specific cycles or violations that appeared or went away)
  --compare-with=<N|age>  (required) Compare with an older stored run instead of the previous one: a run count (3 = three runs back) or an age (12h, 7d, 2w = the newest run at least that old)
  --trend=<window>  (required) Also show the trend: the value now, one window ago and two windows ago (a window of 7d shows now, 7 days ago and 14 days ago)

Examples:
  ./gradlew cnavDsm
  ./gradlew cnavDsm --package-filter=com.example.api --dsm-depth=3
  ./gradlew cnavDsm --include-external=true --package-filter=com.example
  ./gradlew cnavDsm --dsm-html=build/dsm.html
  ./gradlew cnavDsm --cycles=true
  ./gradlew cnavDsm --cycle=api,service

JSON output (--format=json):
  {"packages": ["com.example.api", "com.example.db"], "cells": [{"from": "com.example.api", "to": "com.example.db", "count": 3}],
   "cycles": [{"packageA": "...", "packageB": "...", "forwardRefs": 3, "backwardRefs": 1, "forwardEdges": [...], "backwardEdges": [...]}]}

Reading the results:
- Cells below the diagonal are forward dependencies (expected); cells above it are backward dependencies and potential cycles. A clean DSM is lower-triangular.
- A dense row means the package depends on too many others: a decomposition or layering candidate. A dense column means high fan-in, fine for a stable abstraction and a smell for an implementation detail.
- Symmetric pairs (A→B and B→A) are mutual dependencies; the matrix prints a WARNING block with the class-level edges.
- Use --dsm-depth=2 to collapse deep packages and see higher-level structure.

Related: cnavPackageDeps, cnavCycles, cnavWhyDepends
```

## duplicates

```
## cnavDuplicates

Detect duplicate code blocks across source files (import/package headers excluded).
Token-based duplicate code detection across source files. Package and import declarations are dropped before tokenising so import blocks do not count. --min-tokens=100 keeps only large blocks.

Use it when asking:
- Is there duplicated code?
- Find copy-paste blocks

Parameters:
  --top=<N>  (optional, default: 50) Max results
  --min-tokens=<N>  (optional, default: 50) Minimum duplicate token sequence length
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavDuplicates
  ./gradlew cnavDuplicates --scope=prod
  ./gradlew cnavDuplicates --min-tokens=100
  ./gradlew cnavDuplicates --min-tokens=30 --top=20

JSON output (--format=json):
  [{"tokenCount": 149, "locations": [{"file": "Repository.kt", "startLine": 258, "endLine": 293}, {"file": "RepositoryFake.kt", "startLine": 90, "endLine": 119}]}]

Related: cnavSize
```

## effects

```
## cnavEffects

A method's side effects in the order they happen (DB writes, commits, HTTP calls, events, the project's own), with the lambdas, branches and loops they run in. Needs compiled classes.
A method's side effects in the order they happen: database writes, commits and rollbacks, outgoing HTTP calls, events and messages, mail, file transfers, remote calls, and the project's own kinds from cnav-config.json ("effects": {"Signing": ["*.SignatureService.sign"]}). Database reads only with --include-reads.
Follows the method's calls in order, into project methods and lambda bodies, up to --maxdepth=10 levels. A lambda passed to a function is a level named after it (withNewTransaction { }, retry { }, launch { }); a project function's own effects keep their place around the lambda's, so a commit after the body shows after it. Calls through an interface follow the production implementations; test fakes are counted, not followed.
With source, effects are nested under the if/else, when, try/catch and loops they run in. Methods without source keep the bytecode order and are named in a note.

Use it when asking:
- In what order does this handler write, commit and call out?
- Is anything signed, sent or published before the transaction commits?
- What does this changed method do to the outside world? (--changed-since=main)

Parameters:
  --pattern=<Class|Class.method>  (optional) The method (Class.method) whose effects to list, or a class for all its methods. Or give file + line
  --file=<path>  (optional) Source file of the declaration (with line): find usages from a position, e.g. from a diff or stack trace, without the class name
  --line=<N>  (optional) Line in file: the method or class declared or running there
  --changed-since=<git-ref>  (optional) Effects of every method changed since this git ref (committed or not), e.g. main for a review
  --maxdepth=<N>  (optional, default: 10) How deep to follow project methods
  --include-reads  (optional) Also list database reads
  --scope=all|prod|test  (optional, default: prod) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavEffects --pattern=OrderService.approve
  ./gradlew cnavEffects --changed-since=main --format=llm

JSON output (--format=json):
  {"methods": [{"method": "a.OrderService.approve", "effects": [{"type": "level|condition|implementation|effect", "kind": "DB write", "call": "java.sql.PreparedStatement.executeUpdate", "in": "a.Repo.save", "line": 22, "detail": "/api/sign", "children": [...]}], "withoutSource": [...], "unrecognisedPorts": [...], "librariesWithoutRule": [{"library": "Slack", "in": "a.Notifier.send", "calls": ["com.slack.api.methods.MethodsClient.chatPostMessage"]}]}], "lookedFor": [...]}

Reading the results:
- cnav reports the order; whether it is right is for the reader. Levels and conditions show what runs inside what, nothing is judged.
- "No effects found" lists the kinds looked for. A library that does I/O but has no rule is named in a note ("No effect rule for these libraries"): declare the calls that change something in cnav-config.json.

Notes:
- Effects are recognised from library calls by class and method name. A statement given as a string (JDBC 'execute', CQL, a Redis script) counts as a write. Redis and document stores are database effects.
- Inline functions leave no level (their body is part of the caller). A transaction opened in one method and closed in another isn't paired.

Related: cnavImpact, cnavFindCallees
```

## effects-observed

```
## cnavEffectsObserved

The static effects of every method next to what a test run saw them do (OpenTelemetry spans) and which methods the tests ran (JaCoCo). Needs compiled classes.
Joins what the code can do (the static effects of every method, as in cnavEffects) with what a test run actually did: the spans of a run under the OpenTelemetry Java agent, and which methods ran (a JaCoCo XML report).
Each outgoing call (a JDBC statement, an HTTP client call, another client span) is attributed to the nearest project method above it in the trace, and counted for every method above it. Needs the agent's methods instrumentation on the project's classes (otel.instrumentation.methods.include), whose spans carry the class and method.

Use it when asking:
- Which methods with side effects does no test ever run?
- Does the run see an effect the static walk doesn't know (a client library nobody declared)?

Parameters:
  --spans=<path>  (required) The spans of a test run under the OpenTelemetry Java agent: a file or a directory (OTLP JSON, e.g. the logging-otlp exporter's output captured in the test reports)
  --coverage=<path>  (optional) The tests' JaCoCo XML report (jacocoTestReport): says which methods ran
  --scope=all|prod|test  (optional, default: prod) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavEffectsObserved --spans=spans.jsonl
  ./gradlew cnavEffectsObserved --spans=build/test-results/test --coverage=build/reports/jacoco/test/jacocoTestReport.xml --format=llm

JSON output (--format=json):
  {"spans": 4203, "methods": [{"method": "a.Orders.approve", "static": {"DB write": 1}, "covered": true, "observed": {"DB write": 3}}], "notInStatic": [...], "unattributed": {"DB write": 12}, "details": {"DB write": ["INSERT public.orders"]}}

Reading the results:
- can: the static effects. ran: from coverage (unknown when the class isn't in the report). saw: the effects the run made under that method.
- "saw: none" means not run, or not instrumented: coverage tells which.
- Overloads share a name: a covered overload covers its siblings, and spans can't tell them apart.

Notes:
- Only what the agent instruments is seen (JDBC, common HTTP clients). Async work is followed by the agent's context propagation, not by cnav. Non-ASCII method names can't be listed in the agent's include setting.

Related: cnavEffects, cnavImpact
```

## entry-points

```
## cnavEntryPoints

Every entry point with the choices that decide whether it changes something, split by where they are made (way in, core, way out), and the systems it changes. Needs compiled classes.
One line per entry point that changes something: how many choices decide whether it does, where those choices are made, and which systems it changes. The most choices on the way in come first.
Way in is the outermost ring before the core is reached, core is everything inside it, way out is the outermost ring again, behind a port. Rings are those of cnavRings, with its corrections in cnav-config.json; without a ring boundary only the total is shown.
A choice is an if, a when, a ?: or a ?. with a change in one of its arms, or after it when the arm returned or threw. It counts once, however many arms it has and however many changes it leads to. Choices that only decide a response, a log line or a read are left out.
Entry points are Ktor routes and methods with a web, schedule, listener or message annotation. Anything else (a queue loop, main) can be measured with --pattern, which also lists the choices. Those in test code are left out unless --scope says otherwise.

Use it when asking:
- Which use cases are the hardest to test, and which have decisions outside the core?
- Which requests touch more than one system, so that the second can fail after the first?

Parameters:
  --pattern=<name>  (optional) Only these, with their choices listed: part of a route (POST /orders), a class, or any Class.method
  --maxdepth=<N>  (optional, default: 50) How deep to follow project methods
  --all  (optional) Also list the entry points that change nothing
  --top=<N>  (optional, default: 50) Max results
  --scope=all|prod|test  (optional, default: prod) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavEntryPoints
  ./gradlew cnavEntryPoints --pattern=/orders
  ./gradlew cnavEntryPoints --pattern=OrderController.submit

JSON output (--format=json):
  {"found": 24, "changing": 14, "ringsFound": true, "entryPoints": [{"name": "POST /orders", "method": "a.OrderRoutesKt.register", "sourceFile": "OrderRoutes.kt", "line": 12, "choices": {"total": 5, "wayIn": 2, "core": 2, "wayOut": 1, "list": [{"place": "IN|CORE|OUT", "sourceFile": "OrderRoutes.kt", "line": 14, "label": "if (amount == null)", "method": "a.OrderRoutesKt.register"}]}, "changes": [{"system": "SQL", "calls": ["a.JdbcOrders.save:20"]}], "changesOnGet": false, "cutShort": false}], "notes": [...]}

Reading the results:
- Choices on the way in are the ones to look at: use cnavDecisions on the same entry point to see whether they decide something the core should. Parsing and rejecting a request belongs there, and counts too.
- Choices on the way out are often retries, caching and which credentials to use: the same adapter adds them to every entry point that uses it.
- Two or more systems is a question, not a fault: what happens when the last one fails? Use cnavEffects to see the order.
- A GET that changes something is marked when it writes to a database, an event or a mail. Redis, HTTP and remote calls are not marked: those are often a cache or a lookup.

Notes:
- Changes are what cnavEffects recognises, plus the project's own in cnav-config.json. An entry point whose change isn't recognised is missing from the list: --all shows those too.
- A call that can't be told from a read by its name counts as a change: a lookup sent as a POST does.
- A call through an interface counts the choices of every production implementation. Kotlin source only, and 'require'/'check' are not seen as choices.
- Choices inside an inline function (a withAdminPoll { } wrapper with its own access check) are not counted: the compiler copies its body into the caller.

Related: cnavDecisions, cnavEffects, cnavRings
```

## execute-plan

```
## cnavExecutePlan

Execute a refactoring plan file, applying each move sequentially. Needs compiled classes.
Executes a refactoring plan file, applying each move step in order. The plan is a JSON array of actions; class names are resolved to FQCNs up front from the compiled class index before any step runs.
The same plan file on analysis tasks (cnavCycles, cnavDsm, cnavRings, cnavMetrics, cnavBalance, cnavMoveSuggest) is a what-if simulation; here it makes real changes.

Use it when asking:
- Apply a sequence of planned moves at once

Parameters:
  --plan-file=<path>  (optional) JSON file with refactoring steps (simulates moves for analysis tasks, executes them for execute-plan)
  --preview  (optional) Preview changes without writing to source files

Examples:
  ./gradlew cnavExecutePlan --plan-file=refactoring-plan.json
  ./gradlew cnavExecutePlan --plan-file=refactoring-plan.json --preview

JSON output (--format=json):
  {"results": [{"step": {"action": "move", "type": "...", "to": "..."}, "changes": [...], "error": null}], "totalChanges": 12}

Notes:
- A step that fails carries an error; a run that only reports 'No changes needed' with errors present is a bug, report it.

Related: cnavCycles, cnavMoveClass, cnavMoveSuggest
```

## find-callees

```
## cnavFindCallees

Full call hierarchy: find all methods called by a method, recursively. Needs compiled classes.
Full call hierarchy for a method: the complete tree of callees, recursively.
Builds a call graph from compiled code, then walks callees transitively up to maxdepth. Interface call sites are expanded to their implementors, capped by max-implementors.
With --branches=true each method's callees are printed inside the branches they run in (if/else, when, try/catch/finally, ?:, safe calls, loops), with the condition text and the return/throw exits, read from the Kotlin source.

Use it when asking:
- What calls does method X make?
- What does class X depend on at runtime?
- Under which conditions does X call Y? What does X do top to bottom?

Parameters:
  --pattern=<regex>  (required) Class.method name regex (camelCase-aware: MyService.doWork matches com.example.MyService.doWork)
  --maxdepth=<N>  (optional, default: 3) Max call tree depth
  --depth=<N>  (optional) Same as maxdepth: how many levels of callers/callees to follow
  --project-only=false  (optional, default: true) Hide JDK/stdlib/library classes (default: on)
  --filter-synthetic=false  (optional, default: true) Set false to include synthetic methods (equals, hashCode, copy, componentN, etc.)
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)
  --max-implementors=<N>  (optional, default: 5) Max polymorphic implementors to expand per interface call site before collapsing the rest into a '+N more' note
  --branches=true  (optional, default: false) Show the branches (if/else, when, try/catch, ?:, loops, return/throw) each call sits in, with their conditions, read from Kotlin source

Examples:
  ./gradlew cnavFindCallees --pattern=resetPassword --maxdepth=3
  ./gradlew cnavFindCallees --pattern=".*Controller\\.handle.*" --maxdepth=5
  ./gradlew cnavFindCallees --pattern="Service\\.create" --maxdepth=5 --project-only=true
  ./gradlew cnavFindCallees --pattern="Repository\\.save" --max-implementors=10
  ./gradlew cnavFindCallees --pattern="OrderService\\.place" --maxdepth=2 --branches=true

JSON output (--format=json):
  [{"method": "com.example.Service.doWork", "sourceFile": "Service.kt",
    "children": [{"method": "...", "sourceFile": "...", "children": [...]}],
    "branches": {"items": [{"call": "...", "line": 11}, {"branch": "if (!ok)", "kind": "IF", "line": 12,
      "items": [{"exit": "throw Forbidden()", "kind": "THROW", "line": 13}]}], "unplaced": [], "lambdas": []}}]
  ("branches" only with branches=true, on nodes whose Kotlin source was found; kinds: IF ELSE WHEN WHEN_ENTRY TRY CATCH FINALLY ELVIS SAFE_CALL LOOP)

Reading the results:
- With branches, calls are matched to the source by name: when two callees share a name (cache.delete and repo.delete) both show at each such call. Callees no source call matched are listed under "(branch not known)". Java methods and methods without source print without branches.
- With branches, a lambda written in the method (a suspend lambda such as coroutineScope { … }, or an object expression) is listed under "(lambda body)"; its calls are laid out in the branches of the function it is written in.
- In if (a() && b()) the call b() only runs when a() is true; it is shown before the branch as if it always ran.

Notes:
- The methods the pattern matches are always shown; scope decides what is listed under them. So --scope=test on a production method shows the tests that reach it.

Related: cnavFindCallers, cnavCallPaths, cnavContext
```

## find-callers

```
## cnavFindCallers

Full call hierarchy: find all callers of a method, recursively. Needs compiled classes.
Full call hierarchy for a method: the complete tree of callers, recursively, through interfaces and inheritance.
Builds a call graph from compiled code, then walks callers transitively up to maxdepth.
Takes one combined "Class.method" pattern. cnavFindUsages answers a similar question with separate owner-class/method params.

Use it when asking:
- Who calls method X?
- Show me the call hierarchy above X

Parameters:
  --pattern=<regex>  (required) Class.method name regex (camelCase-aware: MyService.doWork matches com.example.MyService.doWork)
  --maxdepth=<N>  (optional, default: 3) Max call tree depth
  --depth=<N>  (optional) Same as maxdepth: how many levels of callers/callees to follow
  --project-only=false  (optional, default: true) Hide JDK/stdlib/library classes (default: on)
  --filter-synthetic=false  (optional, default: true) Set false to include synthetic methods (equals, hashCode, copy, componentN, etc.)
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavFindCallers --pattern=resetPassword --maxdepth=3
  ./gradlew cnavFindCallers --pattern=".*Service\\.find.*" --maxdepth=5
  ./gradlew cnavFindCallers --pattern="Repo\\.save" --maxdepth=5 --project-only=true

JSON output (--format=json):
  [{"method": "com.example.Service.doWork", "sourceFile": "Service.kt",
    "children": [{"method": "...", "sourceFile": "...", "children": [...]}]}]

Reading the results:
- Calls to Kotlin inline functions are found from the markers the compiler leaves in each caller when it copies the body in. Only when an inline function shows no callers does the task warn: classes built without debug info have no markers, so check the source then.

Notes:
- The methods the pattern matches are always shown; scope decides what is listed under them. So --scope=test on a production method shows the tests that reach it.
- --project-only=true hides JDK/stdlib noise; raise --maxdepth=5 for deeper traversal.

Related: cnavFindCallees, cnavFindUsages, cnavContext
```

## find-class

```
## cnavFindClass

Find classes matching a regex pattern. Needs compiled classes.
Searches for classes matching a regex pattern. Matches against both class name and source file path (case-insensitive).

Use it when asking:
- Where is class X?
- Which classes are named like X?

Parameters:
  --pattern=<regex>  (required) Class/symbol name regex (camelCase-aware: MyService matches com.example.MyService)
  --jar=<path-or-artifact>  (optional) Scan a JAR file instead of project classes. Value: file path or artifact coordinate (group:name)
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavFindClass --pattern=Service
  ./gradlew cnavFindClass --pattern=".*Reset.*"
  ./gradlew cnavFindClass --pattern="domain\\..*"
  ./gradlew cnavFindClass --pattern=Service --jar=/path/to/lib.jar

JSON output (--format=json):
  [{"className": "com.example.Foo", "sourceFile": "Foo.kt", "sourcePath": "com/example/Foo.kt"}]

Related: cnavFindSymbol, cnavFindDeclaration, cnavClassDetail
```

## find-declaration

```
## cnavFindDeclaration

Find Kotlin declarations by pattern and report their exact source boundaries (lines, columns, offsets) via the compiler PSI.
Finds Kotlin declarations (classes, functions, properties, typealiases) by pattern and reports their exact source boundaries from the compiler's parser. No compilation needed.
Each hit carries start/end line and column, 0-based character offsets, the line the name is on, and a signature so overloads can be told apart.
Ranges include KDoc and annotations through the closing brace, so a declaration can be read, replaced or extracted without splitting on raw text.
Unqualified patterns match the declaration name; patterns containing a '.' match the dotted FQN (Class.member, package prefix) or the source path.

Use it when asking:
- Where exactly is method X.m in the source? Which lines does it span?
- List every method of class X with its line range
- I am about to read or edit a method and need its boundaries

Parameters:
  --pattern=<regex>  (required) Class/symbol name regex (camelCase-aware: MyService matches com.example.MyService)
  --kind=all|class|function|property|typealias  (optional, default: all) Restrict to a declaration kind: all (default), class (incl. interface/object/enum/annotation), function (incl. constructors), property, typealias
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavFindDeclaration --pattern=OrderService
  ./gradlew cnavFindDeclaration --pattern=OrderService.place
  ./gradlew cnavFindDeclaration --pattern="OrderService\\..*" --kind=function
  ./gradlew cnavFindDeclaration --pattern=placeOrder --scope=prod

JSON output (--format=json):
  [{"kind": "function", "fqn": "com.example.Service.doWork", "name": "doWork", "signature": "doWork(id: String): Int",
    "file": "/abs/path/Service.kt", "sourcePath": "com/example/Service.kt",
    "startLine": 12, "startColumn": 5, "endLine": 18, "endColumn": 5, "startOffset": 300, "endOffset": 480, "nameLine": 13}]

Reading the results:
- startLine/endLine cover the whole declaration including KDoc and annotations; nameLine is where the identifier sits. Read from nameLine when you only want the code.
- Offsets are 0-based over LF-normalised content with endOffset exclusive, so content.substring(startOffset, endOffset) is exactly the declaration text.
- Two hits with the same fqn are overloads; the signature tells them apart.

Notes:
- All methods of one class: --pattern="OrderService\\..*" --kind=function. The class itself plus every member: --pattern="OrderService(\\..*)?".
- Kotlin sources only. Local declarations inside function bodies are not reported.

Related: cnavFindSymbol, cnavClassDetail, cnavFindClass
```

## find-interfaces

```
## cnavFindInterfaces

Find implementations of an interface. Needs compiled classes.
Finds classes that implement a given interface. Builds an interface-to-implementors map from compiled code. Both main and test source sets are scanned by default, so test fakes are visible.

Use it when asking:
- Who implements interface X?
- Does port X have a test fake?

Parameters:
  --pattern=<regex>  (required) Class/symbol name regex (camelCase-aware: MyService matches com.example.MyService)
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavFindInterfaces --pattern=Repository
  ./gradlew cnavFindInterfaces --pattern=".*Client"
  ./gradlew cnavFindInterfaces --pattern="services\\.interfaces\\..*"
  ./gradlew cnavFindInterfaces --pattern=Repository --scope=test

JSON output (--format=json):
  [{"interface": "com.example.Repository",
    "implementors": [{"className": "com.example.SqlRepo", "sourceFile": "SqlRepo.kt"}]}]

Reading the results:
- A port with a production adapter but no test implementor is a missing fake. Use --scope=test to see only test implementations.

Related: cnavTypeHierarchy, cnavTestCoupling
```

## find-string-constant

```
## cnavFindStringConstant

Search string constants in compiled code matching a regex. Needs compiled classes.
Searches string constants in compiled code matching a regex (case-insensitive). Finds URLs, SQL fragments, configuration keys, log messages and other literals. This pattern is plain regex, no camelCase expansion.

Use it when asking:
- Where is string X hardcoded?
- Which classes contain SQL or URLs?

Parameters:
  --pattern=<regex>  (required) Regex to match against string constant values
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavFindStringConstant --pattern="http://"
  ./gradlew cnavFindStringConstant --pattern="SELECT.*FROM"
  ./gradlew cnavFindStringConstant --pattern="password|secret|key"

JSON output (--format=json):
  [{"className": "com.example.Service", "methodName": "connect", "value": "http://localhost:8080", "sourceFile": "Service.kt"}]

Related: cnavAnnotations
```

## find-symbol

```
## cnavFindSymbol

Find methods and fields matching a regex pattern. Needs compiled classes.
Searches for symbols (methods, fields) matching a regex pattern. Matches against package, class name, symbol name and source file (case-insensitive).
Filters out constructors, synthetic methods, property accessors and data class generated methods.

Use it when asking:
- Which class declares method or field X?

Parameters:
  --pattern=<regex>  (required) Class/symbol name regex (camelCase-aware: MyService matches com.example.MyService)
  --jar=<path-or-artifact>  (optional) Scan a JAR file instead of project classes. Value: file path or artifact coordinate (group:name)
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavFindSymbol --pattern=resetPassword
  ./gradlew cnavFindSymbol --pattern=".*Service.*"
  ./gradlew cnavFindSymbol --pattern="find.*"
  ./gradlew cnavFindSymbol --pattern=find --jar=com.example:my-lib

JSON output (--format=json):
  [{"package": "com.example", "class": "Service", "symbol": "doWork", "kind": "method", "sourceFile": "Service.kt"}]

Notes:
- Reports the declaring class and file, not the position inside it; use cnavFindDeclaration for exact lines.

Related: cnavFindDeclaration, cnavFindCallers, cnavClassDetail
```

## find-usages

```
## cnavFindUsages

Find project references to types, methods, and fields/properties. Needs compiled classes.
Finds project references to a type, method or field: method calls, field accesses and type references in compiled code. Owner-aware, so it distinguishes same-named methods on different types, and finds Kotlin property accessors by their compiled name (getMonthNumber for .monthNumber).
Provide --type=X for a comprehensive search, or --owner-class=X with --method=m or --field=f. --field=f alone searches every project class as owner, which is how you find a Kotlin top-level property whose file you do not know.
Output is collapsed by default: new/init/checkcast become one 'instantiation', lambda callers roll up to the enclosing class. When the target is an interface, [impl] lines list implementors; --include-impls also searches usages of each implementor.

Use it when asking:
- Where is type X used?
- Where is field X read or written?
- Is anything still referencing X before I delete it?
- Where do we call external API X.m? (migration)

Parameters:
  --owner-class=<class>  (optional) Class name or pattern — matches method call and field owners (camelCase-aware: MyService matches com.example.MyService)
  --method=<regex>  (required) Method name regex
  --field=<name>  (required) Field/property name — also finds getter/setter calls. Alone (no owner-class), searches every project class, incl. Kotlin top-level <File>Kt facades
  --type=<class>  (required) Find ALL references to a class: calls, fields, casts, signatures (camelCase-aware)
  --file=<path>  (optional) Source file of the declaration (with line): find usages from a position, e.g. from a diff or stack trace, without the class name
  --line=<N>  (optional) Line in file: the method or class declared or running there
  --outside-package=<pkg>  (optional) Exclude callers inside this package
  --filter-synthetic=false  (optional, default: true) Set false to include synthetic methods (equals, hashCode, copy, componentN, etc.)
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)
  --group-by=none|file  (optional, default: none) Group results: none (default, per-reference) or file (collapse to one line per source file with count)
  --raw  (optional) Show raw bytecode-level output without collapsing
  --include-impls  (optional) When target is an interface, also search usages of implementors

Examples:
  ./gradlew cnavFindUsages --owner-class=kotlinx.datetime.LocalDate --method=getMonthNumber
  ./gradlew cnavFindUsages --owner-class=kotlinx.datetime.Clock
  ./gradlew cnavFindUsages --owner-class=com.example.Config --field=timeout
  ./gradlew cnavFindUsages --field=RATE_LIMIT_PUBLIC
  ./gradlew cnavFindUsages --type=kotlinx.datetime.Instant
  ./gradlew cnavFindUsages --type=kotlinx.datetime.Instant --outside-package=com.example.datetime
  ./gradlew cnavFindUsages --type=com.example.SignatureContext --group-by=file

JSON output (--format=json):
  [{"callerClass": "com.example.MyService", "callerMethod": "process",
    "targetOwner": "kotlinx.datetime.LocalDate", "targetMethod": "getMonthNumber", "kind": "method_call", "sourceFile": "MyService.kt"}]
  With --group-by=file: [{"sourceFile": "MyService.kt", "referenceCount": 3}]

Reading the results:
- Same-package references, extension functions, companion objects and lambdas are all found; this is the main reason to prefer it over grep.
- --group-by=file gives a one-line-per-file summary; --raw shows bytecode-level detail without collapsing.

Notes:
- 'method' and 'field' are mutually exclusive. Needs compiled bytecode, so it cannot find references to a class you have already deleted; grep covers that one case.

Related: cnavFindCallers, cnavSafeDelete, cnavContext
```

## help

```
## cnavHelp

List every task and its options; task=<goal> documents one task in full.

Parameters:
  --task=<goal>  (optional) Full documentation for one task: parameters, examples, JSON schema, interpretation, caveats

Examples:
  ./gradlew cnavHelp
```

## hotspots

```
## cnavHotspots

Rank files by change frequency.
Ranks files by change frequency. The most-changed files are where effort concentrates and are priority refactoring targets if they also have structural problems.

Use it when asking:
- Which files change the most?

Parameters:
  --after=YYYY-MM-DD  (optional, default: 1 year ago) Only consider commits after this date
  --min-revs=<N>  (optional, default: 1) Min revisions to include
  --top=<N>  (optional, default: 50) Max results
  --no-follow  (optional) Disable git rename tracking
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavHotspots
  ./gradlew cnavHotspots --after=2024-01-01 --min-revs=5 --top=20

JSON output (--format=json):
  [{"file": "src/main/kotlin/Service.kt", "revisions": 25, "totalChurn": 340}]

Reading the results:
- High revision count plus structural problems (high fan-out, cycles) is the priority refactoring target. High revision count with clean structure is just active development.

Notes:
- --scope=prod keeps files under the production source roots, --scope=test those under the test ones. Files outside them (build scripts, a README) only show with --scope=all.

Related: cnavComplexity, cnavChurn, cnavAuthors, cnavConverge
```

## impact

```
## cnavImpact

Change impact of classes or methods (or everything changed since a git ref): every method that calls or references them, through every level, with the entry points it reaches and the tests to run. Needs compiled classes.
Change impact of a class or method you are about to change: every method that calls it, directly or through other methods and through interfaces the class implements, up to depth levels. For a class, also every place that only holds it as a type (fields, signatures).
Lists the entry points the change reaches (prod methods nothing in the project calls, and methods a framework invokes such as routes and scheduled jobs) and the test classes that exercise it, then every impacted method grouped by package with its distance from the change.
Takes the target as --pattern=Person.actionsOn, --pattern=Person, several separated by commas, a source position (--file=src/main/kotlin/a/Person.kt --line=35, or several as --file=a.kt:12,b.kt:30), or --changed-since=main for every method changed since a git ref (committed or not), e.g. for a review.
Ktor routes are recognised from the compiled routing calls: reached endpoints are listed as verb + full path with the guards around them (authenticate(...) and the project's own wrapper functions), and tests that call those paths over HTTP (testApplication) are added to the tests to run.
Lambda, object-expression and coroutine bodies are shown as the function they are written in, at the line of the call.
A position outside any declaration (package, imports, a comment, a blank line between declarations) is skipped and listed under 'Skipped'; with only that, the result is empty with the reason as a hint, so a script can move on.
For scripts: --only=endpoints (or tests, entry-points, impacted, changed) prints just that list, one per line, without markers; with --format=json a JSON array.

Use it when asking:
- What does changing X impact?
- Which tests should I run after changing X?
- Which routes or jobs reach X?
- Which endpoints, behind which roles, does this branch touch?

Parameters:
  --pattern=<Class|Class.method>  (optional) The class or method you are changing (simple class names are fine). Or give file + line
  --file=<path>  (optional) Source file of the declaration (with line): find usages from a position, e.g. from a diff or stack trace, without the class name
  --line=<N>  (optional) Line in file: the method or class declared or running there
  --changed-since=<git-ref>  (optional) Impact of every method changed since this git ref (committed or not), e.g. main for a review
  --depth=<N>  (optional, default: 5) How many levels of callers to follow
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)
  --verbose  (optional) Also list every entry-point annotation that is checked for
  --only=endpoints|tests|entry-points|impacted|changed|effects  (optional) Print only this list, one per line (JSON: an array), without markers: for scripts

Examples:
  ./gradlew cnavImpact --pattern=Person.actionsOn
  ./gradlew cnavImpact --pattern=Person --depth=3
  ./gradlew cnavImpact --file=src/main/kotlin/com/example/Person.kt --line=35
  ./gradlew cnavImpact --changed-since=main
  ./gradlew cnavImpact --changed-since=main --only=endpoints

JSON output (--format=json):
  {"changed": ["a.Person.actionsOn"], "summary": "...", "cutAtDepth": 0,
   "impacted": [{"method": "a.web.Page.section", "distance": 1, "sourceFile": "Page.kt", "line": 7, "sourceSet": "prod", "framework": null}],
   "entryPoints": [...same shape...], "testClasses": ["a.PersonTest"],
   "endpoints": [{"verb": "POST", "path": "/api/v1/x", "guards": ["authenticate(orders)"]}]}  ("entryPointRules" only with verbose)

Reading the results:
- The first line is a summary; read it before the rest. A large number with few entry points usually means a widely used helper.
- Distance 1 calls or references the changed code directly. A method with no callers in the project is an entry point only when it is prod code; tests are listed under 'Tests to run'.
- Calls to Kotlin inline functions are included: the compiler leaves no call instruction, but it marks each inlined call in the caller, and those markers are read as calls.
- Every entry point says why it is one, and the output ends with the rules used, so a framework that is not covered is visible: its entry points show up as 'nothing in the project calls it' at the outermost method.

Notes:
- Default depth is 5; the summary says when the limit cut branches off.

Related: cnavFindCallers, cnavFindUsages, cnavCallPaths, cnavChangedSince
```

## list-classes

```
## cnavListClasses

List all classes in the project. Needs compiled classes.
Lists all classes in the project and their source files. Scans both main and test source sets by default.

Use it when asking:
- What classes exist in this project?
- What classes are in library JAR X?

Parameters:
  --pattern=<regex>  (required) Class/symbol name regex (camelCase-aware: MyService matches com.example.MyService)
  --jar=<path-or-artifact>  (optional) Scan a JAR file instead of project classes. Value: file path or artifact coordinate (group:name)
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavListClasses
  ./gradlew cnavListClasses --pattern=Service
  ./gradlew cnavListClasses --jar=/path/to/lib.jar
  ./gradlew cnavListClasses --jar=com.example:my-lib

JSON output (--format=json):
  [{"className": "com.example.Foo", "sourceFile": "Foo.kt", "sourcePath": "com/example/Foo.kt"}]

Notes:
- Use --jar=<path-or-artifact> to list the classes inside a dependency instead of the project.

Related: cnavFindClass, cnavClassDetail
```

## metrics

```
## cnavMetrics

Quick project health snapshot: classes, packages, fan-in/out, cycles, dead code, hotspots. Needs compiled classes.
Quick project health snapshot combining structural analysis and git history: total classes, packages, average fan-in/fan-out, cycle count, dead classes/methods and top hotspots.

Use it when asking:
- How healthy is this codebase?
- Did my refactoring improve the structure?

Parameters:
  --after=YYYY-MM-DD  (optional, default: 1 year ago) Only consider commits after this date
  --top=<N>  (optional, default: 5) Max results per section
  --no-follow  (optional) Disable git rename tracking
  --package-filter=<pkg>  (optional) Only include packages under this prefix
  --include-external=true  (optional, default: false) Include dependencies on classes outside the project
  --exclude-annotated=<ann1>,<ann2>  (optional) Exclude classes/methods bearing these annotations (simple names, comma-separated)
  --treat-as-dead=<name>  (optional) Treat framework-annotated code as potentially dead (all frameworks protected by default). Available: cdi, grpc, jackson, jakarta, jaxrs, jpa, junit, ktor, microprofile, quarkus, spring, validation. Use ALL to remove all framework protections.
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)
  --plan-file=<path>  (optional) JSON file with refactoring steps (simulates moves for analysis tasks, executes them for execute-plan)
  --no-compare  (optional) Don't compare with, or record to, the run history. By default analysis tasks keep their last 50 runs in .cnav/history and print what changed since the previous run (e.g. 'cycles 3 → 4 (+1)', with the specific cycles or violations that appeared or went away)
  --compare-with=<N|age>  (required) Compare with an older stored run instead of the previous one: a run count (3 = three runs back) or an age (12h, 7d, 2w = the newest run at least that old)
  --trend=<window>  (required) Also show the trend: the value now, one window ago and two windows ago (a window of 7d shows now, 7 days ago and 14 days ago)

Examples:
  ./gradlew cnavMetrics
  ./gradlew cnavMetrics --top=10 --after=2024-01-01
  ./gradlew cnavMetrics --package-filter=com.example

JSON output (--format=json):
  {"totalClasses": 42, "packageCount": 8, "averageFanOut": 5.1, "maxFanIn": 24, "maxFanOut": 11, "cycleCount": 1, "deadClassCount": 3, "deadMethodCount": 7,
   "topHotspots": [{"file": "Service.kt", "revisions": 25, "totalChurn": 340}]}

Reading the results:
- Use it as a baseline before and after refactoring. A rising cycle count or average fan-out over time means the architecture is degrading; a falling cycle count means layering work is taking effect.

Related: cnavReport, cnavCycles, cnavDead, cnavHotspots
```

## move-class

```
## cnavMoveClass (alias: cnavRenameClass)

Move and/or rename a class (or a whole file with from-file), updating all references. Needs compiled classes.
Moves a class to a different package and/or renames it, updating the package declaration, the file location and every reference, including same-package references that have no import. cnavRenameClass is an alias; change the package part of 'to' to also move.
Imports that become same-package after the move are stripped (aliased and nested-class imports are kept). TEXT and LLM output carry a 'file moved: old -> new' line; do not git mv afterwards.

Use it when asking:
- Move a class to a different package?
- Rename a class?

Parameters:
  --from=<fqcn>  (required) Fully qualified class name to move/rename
  --to=<fqcn>  (required) Target fully qualified class name
  --from-file=<path>  (required) Relative path to the source file to move (e.g. src/main/kotlin/com/example/Foo.kt)
  --move-tests  (optional) Also move tests that mirror the moved class's package (FooTest, FooTests, FooIT, FooSpec in the same package)
  --preview  (optional) Preview changes without writing to source files

Examples:
  ./gradlew cnavMoveClass --from=com.example.services.UserService --to=com.example.domain.UserService
  ./gradlew cnavMoveClass --from=com.example.services.UserService --to=com.example.services.AccountService
  ./gradlew cnavMoveClass --from=com.example.services.UserService --to=com.example.domain.AccountService --preview
  ./gradlew cnavMoveClass --from-file=src/main/kotlin/com/example/services/Events.kt --to=com.example.events

JSON output (--format=json):
  {"preview": false, "from": "com.example.services.UserService", "to": "com.example.domain.AccountService",
   "changes": [{"filePath": "/src/main/kotlin/Service.kt", "diff": ["- package com.example.services", "+ package com.example.domain"]}]}

Notes:
- A file that declares several classes is refused with a message naming them; use cnavMoveFile or --from-file=<path>.

Related: cnavMoveFile, cnavMovePackage, cnavFindUsages
```

## move-file

```
## cnavMoveFile

Move a Kotlin source file to a new package, updating all class and top-level declaration references. Needs compiled classes.
Moves a Kotlin source file to a new package, updating all class and top-level declaration references. Handles multi-class files and Kt facade files.

Use it when asking:
- Move a whole file (several classes, top-level functions) to another package?

Parameters:
  --from-file=<path>  (required) Relative path to the source file to move (e.g. src/main/kotlin/com/example/Foo.kt)
  --to-package=<pkg>  (required) Target package (dot-separated)
  --move-tests  (optional) Also move tests that mirror the moved class's package (FooTest, FooTests, FooIT, FooSpec in the same package)
  --preview  (optional) Preview changes without writing to source files

Examples:
  ./gradlew cnavMoveFile --from-file=src/main/kotlin/com/example/Metrics.kt --to-package=com.example.billing
  ./gradlew cnavMoveFile --from-file=src/main/kotlin/com/example/Metrics.kt --to-package=com.example.billing --preview

JSON output (--format=json):
  {"preview": false, "changes": [{"filePath": "...", "before": "...", "after": "..."}]}

Related: cnavMoveClass, cnavMovePackage
```

## move-package

```
## cnavMovePackage

Move all classes in a package to a different package, updating all references. Needs compiled classes.
Moves all classes in a package to a different package, updating all references. Applies by default; --preview shows the plan without writing.

Use it when asking:
- Move all classes in a package?
- Rename a package?

Parameters:
  --from-package=<pkg>  (required) Source package (dot-separated)
  --to-package=<pkg>  (required) Target package (dot-separated)
  --preview  (optional) Preview changes without writing to source files

Examples:
  ./gradlew cnavMovePackage --from-package=com.example.services --to-package=com.example.domain
  ./gradlew cnavMovePackage --from-package=com.example.services --to-package=com.example.domain --preview

JSON output (--format=json):
  {"preview": false, "results": [{"from": "...", "to": "...", "changes": [...]}]}

Related: cnavMoveClass, cnavSuggestStructure
```

## move-suggest

```
## cnavMoveSuggest

Suggest misplaced classes based on dependency gravity — classes with more edges to another package than their own. Edges into a nested (parent or child) package count as internal, and a nested package is never proposed as a destination: a service package that orchestrates a domain sub-package always references it more than itself, which is what layering is, not misplacement. Test classes are not subjects unless scope=test — use test-alignment for test placement, since a test's gravity follows its object mothers, not its subject. Needs compiled classes.
Suggests misplaced classes from dependency gravity: a class with more outgoing edges to another package than to its own. Ubiquitous types (high fan-in), library packages, and parent/child packages are never proposed as destinations.

Use it when asking:
- Which classes are in the wrong package?

Parameters:
  --package-filter=<pkg>  (optional) Only include packages under this prefix
  --top=<N>  (optional, default: all) Max results
  --max-fan-in=<N>  (optional, default: 10) Exclude ubiquitous types with fan-in above this threshold from move suggestions
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)
  --plan-file=<path>  (optional) JSON file with refactoring steps (simulates moves for analysis tasks, executes them for execute-plan)

Examples:
  ./gradlew cnavMoveSuggest
  ./gradlew cnavMoveSuggest --top=10
  ./gradlew cnavMoveSuggest --max-fan-in=5
  ./gradlew cnavMoveSuggest --package-filter=com.example
  ./gradlew cnavMoveSuggest --plan-file=plan.json

JSON output (--format=json):
  [{"class": "com.example.api.Dto", "currentPackage": "com.example.api", "suggestedPackage": "com.example.domain", "edgesToCurrent": 1, "edgesToSuggested": 6, "confidence": 0.86, "absenceDriven": false}]

Reading the results:
- A row marked absence-driven has no same-package edges to divide by, so its confidence rounds toward 1.00 without saying much; treat it as advisory.
- Not for tests: a test's gravity is dominated by object mothers and fixtures. Use cnavTestAlignment for test placement.

Notes:
- --plan-file=plan.json shows suggestions as if the planned moves were already made.

Related: cnavSuggestStructure, cnavSimulateMove, cnavMoveClass
```

## package-deps

```
## cnavPackageDeps

Show package-level dependencies. Needs compiled classes.
Shows package-level dependencies: which packages call into which other packages. Aggregates the call graph by package, excluding self-dependencies.
Without --package=<regex> all packages are shown. With --reverse=true the direction flips to who depends on each package.

Use it when asking:
- What depends on package X?
- What does package X import?
- What are the dependencies between packages?

Parameters:
  --package=<regex>  (optional) Filter packages by regex
  --project-only=false  (optional, default: true) Hide JDK/stdlib/library classes (default: on)
  --reverse=true  (optional) Show reverse dependencies
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)
  --no-compare  (optional) Don't compare with, or record to, the run history. By default analysis tasks keep their last 50 runs in .cnav/history and print what changed since the previous run (e.g. 'cycles 3 → 4 (+1)', with the specific cycles or violations that appeared or went away)
  --compare-with=<N|age>  (required) Compare with an older stored run instead of the previous one: a run count (3 = three runs back) or an age (12h, 7d, 2w = the newest run at least that old)
  --trend=<window>  (required) Also show the trend: the value now, one window ago and two windows ago (a window of 7d shows now, 7 days ago and 14 days ago)

Examples:
  ./gradlew cnavPackageDeps
  ./gradlew cnavPackageDeps --package=services
  ./gradlew cnavPackageDeps --package="ktor\\.routes"
  ./gradlew cnavPackageDeps --reverse=true
  ./gradlew cnavPackageDeps --package=domain --reverse=true
  ./gradlew cnavPackageDeps --project-only=true

JSON output (--format=json):
  [{"package": "com.example.services", "dependencies": ["com.example.domain"]}]
  With --reverse=true: "dependents" replaces "dependencies".

Notes:
- Bytecode analysis, so more accurate than source-level import scanning.

Related: cnavDsm, cnavWhyDepends, cnavCycles
```

## rank

```
## cnavRank

Rank types by importance (PageRank on call graph). Needs compiled classes.
Ranks types by structural importance using PageRank on the call graph. Types called by many important types score higher. Finds core abstractions, god classes and critical dependencies.

Use it when asking:
- What are the most important types?
- Where does a change have the largest blast radius?

Parameters:
  --top=<N>  (optional, default: 50) Max results
  --project-only=false  (optional, default: true) Hide JDK/stdlib/library classes (default: on)
  --collapse-lambdas=false  (optional, default: true) Set false to show lambda classes separately
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavRank
  ./gradlew cnavRank --top=20
  ./gradlew cnavRank --project-only=false

JSON output (--format=json):
  [{"className": "com.example.Core", "rank": 0.42, "inDegree": 5, "outDegree": 2}]

Reading the results:
- High rank means many transitive dependents. A top-ranked concrete class is a candidate for interface extraction; a top-ranked interface or abstract class is healthy.
- Compare with fan-in from cnavComplexity: rank captures transitive importance, fan-in direct dependents. Moderate fan-in with high rank is a hidden linchpin.

Related: cnavComplexity, cnavChangedSince
```

## rename-method

```
## cnavRenameMethod

Rename a method and update all call sites (including interface implementations). Needs compiled classes.
Renames a method and updates all call sites, including implementations and overrides of interface methods. Applies by default; --preview shows the plan without writing.

Use it when asking:
- Rename a method?

Parameters:
  --pattern=<Class.method>  (optional) Class.method, as for find-callers (simple class names are resolved from the sources). Alternative to target-class + method
  --target-class=<fqcn>  (required) Fully qualified class name
  --method=<name>  (required) Method name
  --new-name=<name>  (required) New name
  --preview  (optional) Preview changes without writing to source files

Examples:
  ./gradlew cnavRenameMethod --pattern=UserService.findUsers --new-name=findAll --preview
  ./gradlew cnavRenameMethod --target-class=com.example.UserService --method=findUsers --new-name=searchUsers
  ./gradlew cnavRenameMethod --target-class=com.example.UserService --method=findUsers --new-name=searchUsers --preview

JSON output (--format=json):
  {"preview": false, "method": "find", "newName": "search",
   "changes": [{"filePath": "/src/main/kotlin/Service.kt", "diff": ["- fun find(", "+ fun search("]}]}

Related: cnavFindCallers, cnavChangeSignature
```

## rename-param

```
## cnavRenameParam

Rename a method parameter and update all named-argument call sites. Needs compiled classes.
Renames a method parameter and updates all named-argument call sites. Applies by default; --preview shows the plan without writing.

Use it when asking:
- Rename a method parameter?

Parameters:
  --pattern=<Class.method>  (optional) Class.method, as for find-callers (simple class names are resolved from the sources). Alternative to target-class + method
  --target-class=<fqcn>  (required) Fully qualified class name
  --method=<name>  (required) Method name
  --param=<name>  (required) Current parameter name
  --new-name=<name>  (required) New name
  --preview  (optional) Preview changes without writing to source files

Examples:
  ./gradlew cnavRenameParam --target-class=com.example.UserService --method=findUsers --param=limit --new-name=maxResults
  ./gradlew cnavRenameParam --target-class=com.example.UserService --method=findUsers --param=limit --new-name=maxResults --preview

JSON output (--format=json):
  {"preview": false, "param": "limit", "newName": "maxResults",
   "changes": [{"filePath": "/src/main/kotlin/Service.kt", "diff": ["- limit: Int", "+ maxResults: Int"]}]}

Related: cnavChangeSignature, cnavRenameMethod
```

## rename-property

```
## cnavRenameProperty

Rename a property (val/var) and update all access sites, constructor call sites, and copy() calls. Needs compiled classes.
Renames a val/var property and updates all access sites, constructor named arguments and copy() calls. Applies by default; --preview shows the plan without writing.

Use it when asking:
- Rename a property?

Parameters:
  --target-class=<fqcn>  (required) Fully qualified class name
  --property=<name>  (required) Current property name
  --new-name=<name>  (required) New name
  --preview  (optional) Preview changes without writing to source files

Examples:
  ./gradlew cnavRenameProperty --target-class=com.example.UserProfile --property=fullName --new-name=displayName
  ./gradlew cnavRenameProperty --target-class=com.example.UserProfile --property=fullName --new-name=displayName --preview

JSON output (--format=json):
  {"preview": false, "property": "fullName", "newName": "displayName",
   "changes": [{"filePath": "/src/main/kotlin/UserProfile.kt", "diff": ["- val fullName: String", "+ val displayName: String"]}]}

Related: cnavFindUsages, cnavRenameMethod
```

## report

```
## cnavReport

Consolidated codebase health report: metrics, cycles, rings, move-suggest, cohesion, dead code. Needs compiled classes.
Consolidated codebase health report: metrics, cycles, rings, move suggestions, cohesion and dead code in a single pass, as one sectioned overview.

Use it when asking:
- Give me a one-shot health report of the whole codebase

Parameters:
  --package-filter=<pkg>  (optional) Only include packages under this prefix
  --include-external=true  (optional, default: false) Include dependencies on classes outside the project
  --top=<N>  (optional, default: 50) Max results
  --after=YYYY-MM-DD  (optional, default: 1 year ago) Only consider commits after this date
  --no-follow  (optional) Disable git rename tracking
  --exclude-annotated=<ann1>,<ann2>  (optional) Exclude classes/methods bearing these annotations (simple names, comma-separated)
  --treat-as-dead=<name>  (optional) Treat framework-annotated code as potentially dead (all frameworks protected by default). Available: cdi, grpc, jackson, jakarta, jaxrs, jpa, junit, ktor, microprofile, quarkus, spring, validation. Use ALL to remove all framework protections.
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavReport
  ./gradlew cnavReport --scope=prod

JSON output (--format=json):
  {"metrics": {...}, "cycles": [...], "rings": {...}, "moveSuggestions": [...], "cohesion": [...], "deadCode": [...]}

Notes:
- Each section is the same JSON its standalone task produces.

Related: cnavMetrics, cnavConverge
```

## rings

```
## cnavRings

Detect hexagonal architecture rings and report violations. Rings are derived from dependency inversions (a port implemented by a class that does I/O), so the ring count is emergent, not fixed — code with no inversion anywhere reports a single ring and says so. Violations are inner classes reaching outward across a boundary; same-ring edges are peers, not violations. Composition roots are excluded. Supports fail-on-violation for CI gating. Needs compiled classes.
Detects hexagonal architecture rings from dependency inversions. A ring boundary is a port: an interface owned by the inside, implemented by a class that does I/O. The ring count is emergent (0 = innermost); code with no inversion reports 1 ring and says why.
Reports OUTWARD violations only (an inner class reaching outward across a boundary); same-ring edges are peers and composition roots are excluded. Two further checks are independent of ring number: a domain class must never depend on service-tier code, and calling a concrete adapter instead of its port is a port bypass. A class and its own Kt file facade are never a violation.
Optional cnav-config.json "rings" section: expected, compositionRoots, notCompositionRoots, adapters, notAdapters, valuePackages, frameworkPackages, serviceTier, notServiceTier. A directive matching no class is reported, not ignored. --bootstrap-config generates a starting section from detected patterns.

Use it when asking:
- Does my code follow layer rules?
- Are there hexagonal architecture violations?
- Gate the build on layering regressions

Parameters:
  --scope=all|prod|test  (optional, default: prod) Filter by source set: all, prod (production only), test (test only)
  --mode=removed  (required) REMOVED: rings has no modes. Both former modes (emergent, package) computed topological depth, not hexagonal rings. Passing this now fails with an explanation rather than silently analysing something else.
  --bootstrap-config  (optional) Generate a starting cnav-config.json based on emergent ring analysis — best-effort suggestions meant to be reviewed and tweaked before use
  --fail-on-violation  (optional, default: false) Fail the build when violations exceed the configured threshold (no-fail-on-violation switches it back off)
  --max-violations=<N>  (optional, default: 0) Max allowed violations before failing the build (used with fail-on-violation)
  --plan-file=<path>  (optional) JSON file with refactoring steps (simulates moves for analysis tasks, executes them for execute-plan)
  --no-compare  (optional) Don't compare with, or record to, the run history. By default analysis tasks keep their last 50 runs in .cnav/history and print what changed since the previous run (e.g. 'cycles 3 → 4 (+1)', with the specific cycles or violations that appeared or went away)
  --compare-with=<N|age>  (required) Compare with an older stored run instead of the previous one: a run count (3 = three runs back) or an age (12h, 7d, 2w = the newest run at least that old)
  --trend=<window>  (required) Also show the trend: the value now, one window ago and two windows ago (a window of 7d shows now, 7 days ago and 14 days ago)

Examples:
  ./gradlew cnavRings
  ./gradlew cnavRings --bootstrap-config=true
  ./gradlew cnavRings --fail-on-violation --max-violations=0

JSON output (--format=json):
  {"ringCount": 3, "rings": [{"ring": 0, "classes": ["..."]}], "violations": [{"from": "com.example.domain.Order", "to": "com.example.db.OrderDao", "fromRing": 0, "toRing": 2, "kind": "OUTWARD"}],
   "adapters": [{"className": "...", "reason": "FRAMEWORK_TYPE", "evidence": "..."}], "compositionRoots": ["..."]}

Reading the results:
- An OUTWARD violation means an inner class depends on an outer one: extract an interface (port) in the inner ring and move the concrete class outward. Run cnavWhyDepends on the pair to see the exact edges.
- "1 ring, no inversion boundaries" means nothing inverts a dependency yet: find a class that does I/O, extract the interface its callers need, and have the I/O class implement it.
- The "Why these are adapters" histogram shows the classification reason per adapter with the evidence type; a surprising adapter usually names the external type that should go in valuePackages or frameworkPackages.
- Kt and Test suffixes are stripped automatically; write *Route, not *RouteKt.

Notes:
- Looks at production code only unless told otherwise: with --scope=all, a test that uses a fake or a driver counts as an inner class reaching outward.
- CI gate: ./gradlew cnavRings --fail-on-violation --max-violations=0.

Related: cnavWhyDepends, cnavStrength, cnavBalance, cnavAmbient, cnavTestCoupling
```

## safe-delete

```
## cnavSafeDelete

Delete a class or method only if it has no usages (verified via bytecode analysis). Needs compiled classes.
Deletes a class, or one method of it, only if bytecode analysis finds no usages. Omit the method to delete the whole class.

Use it when asking:
- Delete X if nothing uses it

Parameters:
  --pattern=<Class.method>  (optional) Class.method, as for find-callers (simple class names are resolved from the sources). Alternative to target-class + method
  --target-class=<fqcn>  (required) Fully qualified class name
  --method=<name>  (required) Method name
  --preview  (optional) Preview changes without writing to source files

Examples:
  ./gradlew cnavSafeDelete --target-class=com.example.UnusedService
  ./gradlew cnavSafeDelete --target-class=com.example.UserService --method=unusedMethod
  ./gradlew cnavSafeDelete --target-class=com.example.UnusedService --preview

JSON output (--format=json):
  {"deleted": true, "changes": [{"filePath": "...", "before": "...", "after": "..."}], "reason": "...", "usages": [{"callerClass": "...", "callerMethod": "...", "sourceFile": "..."}]}

Reading the results:
- A refusal lists the usages found; those are the call sites to migrate first. Afterwards grep for stale string references, which bytecode cannot see.

Related: cnavDead, cnavFindUsages
```

## simulate-move

```
## cnavSimulateMove

Predict cycle impact of moving a class to a different package without modifying code. Needs compiled classes.
Predicts the cycle impact of moving a class to a different package without modifying code. Shows cycles removed and added by the simulated move.

Use it when asking:
- If I move class X to package Y, what happens to the cycles?

Parameters:
  --type=<class>  (required) Find ALL references to a class: calls, fields, casts, signatures (camelCase-aware)
  --to-package=<pkg>  (required) Target package (dot-separated)
  --package-filter=<pkg>  (optional) Only include packages under this prefix
  --dsm-depth=<N>  (optional, default: 2) Package grouping depth
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)
  --plan-file=<path>  (optional) JSON file with refactoring steps (simulates moves for analysis tasks, executes them for execute-plan)

Examples:
  ./gradlew cnavSimulateMove --type=RedisCache --to-package=com.example.infrastructure

JSON output (--format=json):
  {"type": "com.example.api.Dto", "toPackage": "com.example.domain", "cyclesBefore": 2, "cyclesAfter": 1, "removed": [...], "added": [...]}

Notes:
- For several moves at once, put them in a plan file and run cnavCycles --plan-file=plan.json instead.

Related: cnavCycles, cnavMoveSuggest, cnavExecutePlan
```

## size

```
## cnavSize

List source files by line count.
Lists source files (Kotlin/Java) by line count, largest first. --over=100 hides small files.

Use it when asking:
- Which source files are the largest?

Parameters:
  --top=<N>  (optional, default: 50) Max results
  --over=<N>  (optional, default: 0) Only show files over N lines
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavSize
  ./gradlew cnavSize --over=100
  ./gradlew cnavSize --over=200 --top=10

JSON output (--format=json):
  [{"file": "services/UserService.kt", "lines": 61}, {"file": "domain/Domain.kt", "lines": 22}]

Related: cnavComplexity, cnavHotspots
```

## strength

```
## cnavStrength

Classify integration strength of inter-package dependencies. Needs compiled classes.
Classifies each inter-package dependency edge by integration strength, the kind of knowledge shared (Balanced Coupling, Vlad Khononov): CONTRACT (interface or abstract class), MODEL (data class or record), FUNCTIONAL (concrete class). When a pair has edges at several levels the strongest wins.

Use it when asking:
- How tightly coupled are packages?
- Do dependencies go through contracts or concrete classes?

Parameters:
  --package-filter=<pkg>  (optional) Only include packages under this prefix
  --include-external=true  (optional, default: false) Include dependencies on classes outside the project
  --dsm-depth=<N>  (optional, default: 0) Package grouping depth
  --top=<N>  (optional, default: all) Max results
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)
  --no-compare  (optional) Don't compare with, or record to, the run history. By default analysis tasks keep their last 50 runs in .cnav/history and print what changed since the previous run (e.g. 'cycles 3 → 4 (+1)', with the specific cycles or violations that appeared or went away)
  --compare-with=<N|age>  (required) Compare with an older stored run instead of the previous one: a run count (3 = three runs back) or an age (12h, 7d, 2w = the newest run at least that old)
  --trend=<window>  (required) Also show the trend: the value now, one window ago and two windows ago (a window of 7d shows now, 7 days ago and 14 days ago)

Examples:
  ./gradlew cnavStrength
  ./gradlew cnavStrength --top=20
  ./gradlew cnavStrength --package-filter=com.example

JSON output (--format=json):
  [{"source": "com.example.api", "target": "com.example.model", "strength": "MODEL", "contract": 1, "model": 2, "functional": 0, "totalDeps": 3}]

Reading the results:
- CONTRACT is healthy coupling through abstractions. FUNCTIONAL between distant packages is the priority refactoring target: introduce an interface or shared model.
- Combine with cnavDistance: high distance plus FUNCTIONAL is the worst case, low distance plus CONTRACT the best.

Related: cnavDistance, cnavBalance, cnavRings
```

## suggest-structure

```
## cnavSuggestStructure

Group misplaced classes by target package — shows which classes should move together and computes structural drift. Needs compiled classes.
Groups move-suggest results by target package to show structural drift: which packages are quietly absorbing classes from where.

Use it when asking:
- Is a whole group of classes drifting toward another package?

Parameters:
  --package-filter=<pkg>  (optional) Only include packages under this prefix
  --top=<N>  (optional, default: all) Max results
  --max-fan-in=<N>  (optional, default: 10) Exclude ubiquitous types with fan-in above this threshold from move suggestions
  --min-group-size=<N>  (optional, default: 2) Minimum number of classes in a structure group
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavSuggestStructure
  ./gradlew cnavSuggestStructure --min-group-size=3
  ./gradlew cnavSuggestStructure --package-filter=com.example

JSON output (--format=json):
  [{"targetPackage": "com.example.domain", "classes": [{"class": "com.example.api.Dto", "currentPackage": "com.example.api", "confidence": 0.86}]}]

Related: cnavMoveSuggest, cnavMovePackage
```

## test-alignment

```
## cnavTestAlignment

Check that every test sits with, and is named after, the class it tests. Infers the subject from the call graph (most distinct methods called, which sees same-package calls that imports cannot) and cross-checks it against the FooTest -> Foo convention; a package move is only proposed where both signals agree. Reports the package delta, the name delta, and duplicate test class names separately — they have different fixes, and no dependency metric can see any of them. Needs compiled classes.
Checks that every test sits with, and is named after, the class it tests. The subject is inferred from the call graph (the production class the test drives through the most distinct methods, which sees same-package calls that imports cannot) and cross-checked against the FooTest -> Foo convention.
Three finding kinds, reported separately because they have different fixes: package (both signals agree the subject is elsewhere → cnavMoveClass), name (named after a class in another package but drives something else → cnavRenameClass), duplicate (two test classes sharing a simple name). Plus an advisory list of tests named after a class that does not exist.

Use it when asking:
- Are my tests in the right place?
- Is this test named after what it tests?

Parameters:
  --exclude=<regex>  (optional) Exclude results matching this regex
  --fail-on-violation  (optional, default: false) Fail the build when violations exceed the configured threshold (no-fail-on-violation switches it back off)
  --max-violations=<N>  (optional, default: 0) Max allowed violations before failing the build (used with fail-on-violation)

Examples:
  ./gradlew cnavTestAlignment
  ./gradlew cnavTestAlignment --exclude="Journey|EndpointsTest"
  ./gradlew cnavTestAlignment --fail-on-violation --max-violations=3

JSON output (--format=json):
  {"analysedTests": 96, "violationCount": 3, "packageMismatches": [{"testClass": "...", "subject": "...", "testPackage": "...", "subjectPackage": "...", "distinctMethods": 5}],
   "nameMismatches": [{"testClass": "...", "nameSubject": "...", "callSubject": "..."}], "duplicateNames": [{"simpleName": "...", "testClasses": ["..."]}], "unknownSubjects": [...]}

Reading the results:
- A package move is only proposed where both signals agree; where they disagree, the disagreement is the finding.
- Do not use cnavMoveSuggest for this: a test's dependency gravity is dominated by object mothers and fixtures. --exclude="Journey|EndpointsTest" drops tests that legitimately span many classes.

Related: cnavMoveClass, cnavTestCoupling
```

## test-coupling

```
## cnavTestCoupling

Detect callers that bypass domain services by calling port interface methods directly. subject=tests (default) is the original TTTD check; subject=adapters checks driving adapters (routes/controllers) for use-case orchestration hiding behind a direct port WRITE call, invisible to rings (an adapter calling a port is exactly what dependency-direction analysis permits). Needs compiled classes.
Detects callers that bypass domain services by calling port interface methods directly (Testing Through The Domain violations).
--subject=tests (default): tests should mutate state through domain or service methods, not by calling repository or client methods. --subject=adapters: a driving adapter (route, controller) calling a port WRITE method directly means the use-case orchestration lives in the adapter, which cnavRings cannot see because it only measures direction. Read-side pass-through from an adapter is not flagged.

Use it when asking:
- Are tests bypassing the domain?
- TTTD violations?
- Do controllers write to repositories directly?

Parameters:
  --ports=<regex>  (required) Regex matching port interface names (hexagonal boundaries that get faked in tests, e.g. .*Repository|.*Client)
  --detail=true  (optional) Show individual call details
  --exclude=<regex>  (optional) Exclude results matching this regex
  --subject=tests|adapters|both  (optional, default: tests) Who's checked for calling a port directly instead of through the domain service that owns it: tests (default, the original TTTD check), adapters (a driving adapter — a route/controller, not a service-tier class — calling a port WRITE method directly, meaning that write's orchestration has nowhere to live but the adapter), or both
  --write-methods=<Iface.method1>,<Iface.method2>  (optional) Force these port methods (simple-interface-name.method, comma-separated) to be treated as writes for subject=adapters, overriding the name-heuristic (add/update/delete/save/create/insert/remove/finalize/migrate/... prefixes)
  --read-methods=<Iface.method1>,<Iface.method2>  (optional) Force these port methods (simple-interface-name.method, comma-separated) to be treated as reads for subject=adapters, overriding the name-heuristic
  --fail-on-violation  (optional, default: false) Fail the build when violations exceed the configured threshold (no-fail-on-violation switches it back off)
  --max-violations=<N>  (optional, default: 0) Max allowed violations before failing the build (used with fail-on-violation)
  --no-compare  (optional) Don't compare with, or record to, the run history. By default analysis tasks keep their last 50 runs in .cnav/history and print what changed since the previous run (e.g. 'cycles 3 → 4 (+1)', with the specific cycles or violations that appeared or went away)
  --compare-with=<N|age>  (required) Compare with an older stored run instead of the previous one: a run count (3 = three runs back) or an age (12h, 7d, 2w = the newest run at least that old)
  --trend=<window>  (required) Also show the trend: the value now, one window ago and two windows ago (a window of 7d shows now, 7 days ago and 14 days ago)

Examples:
  ./gradlew cnavTestCoupling --ports=".*Repository|.*Client"
  ./gradlew cnavTestCoupling --ports=".*Repository|.*Client|.*Gateway" --detail=true
  ./gradlew cnavTestCoupling --ports=".*Repository" --subject=adapters

JSON output (--format=json):
  [{"caller": "com.example.UserServiceTest", "port": "com.example.UserRepository", "methods": ["save"], "confidence": 0.9, "adapterTest": false}]

Reading the results:
- Each finding shows the test class, the port it calls, a confidence score, and whether it is an adapter test (testing the adapter itself, which is acceptable).
- A high-confidence violation is a service test calling repository.save() to set up state; fix by calling the service method that production uses. Violations often mean a fake is missing for that port.
- Acceptable exceptions: adapter tests, explicitly marked integration tests, and test data builders that use ports internally. Exclude them with --exclude=".*IntegrationTest".

Notes:
- Set --ports=".*Repository|.*Client" to name your port types. CI gate with --fail-on-violation --max-violations=0.

Related: cnavFindInterfaces, cnavRings, cnavTestAlignment
```

## type-affinity

```
## cnavTypeAffinity

Find types in a shared package that are exclusively used by one feature — candidates to move closer to their consumer. Needs compiled classes.
Which packages have strong affinity to the types in a target package. Separates single-owner types (candidates for moving to their only consumer) from shared types.

Use it when asking:
- Who really owns the types in package X?
- Which types in a shared package belong to one consumer?

Parameters:
  --package=<regex>  (optional) Filter packages by regex
  --threshold=<N>  (optional, default: 1) Max number of consumer domains to still count as single-owner
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavTypeAffinity --package=com.example.domain
  ./gradlew cnavTypeAffinity --package=com.example.domain --threshold=2

JSON output (--format=json):
  {"singleOwner": [{"type": "com.example.shared.Money", "owner": "com.example.billing", "usages": 9, "ringImpact": "..."}], "shared": [{"type": "...", "consumers": ["..."]}]}

Related: cnavMoveSuggest, cnavCohesion
```

## type-hierarchy

```
## cnavTypeHierarchy

Show type hierarchy (supertypes upward, implementors downward). Needs compiled classes.
Shows the type hierarchy for classes matching a pattern: supertypes upward (superclass chain and interfaces, recursively) and implementors downward.

Use it when asking:
- What does class X extend or implement?

Parameters:
  --pattern=<regex>  (required) Class/symbol name regex (camelCase-aware: MyService matches com.example.MyService)
  --project-only=false  (optional, default: true) Hide JDK/stdlib/library classes (default: on)
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavTypeHierarchy --pattern=Service
  ./gradlew cnavTypeHierarchy --pattern=".*Repository"
  ./gradlew cnavTypeHierarchy --pattern="domain\\..*" --project-only=true

JSON output (--format=json):
  [{"className": "com.example.SqlRepo", "sourceFile": "SqlRepo.kt",
    "supertypes": [{"className": "com.example.Repository", "kind": "INTERFACE", "supertypes": []}],
    "implementors": []}]

Notes:
- Scope limits both the classes matched and their implementors. For the test implementors of a production interface, use cnavFindInterfaces --scope=test.

Related: cnavFindInterfaces, cnavClassDetail
```

## version

```
## cnavVersion

Show the installed version and every task with its options (for agents checking what exists).

Examples:
  ./gradlew cnavVersion --format=llm
```

## volatility

```
## cnavVolatility

Show package-level volatility from git history (change frequency and churn).
Aggregates file-level git history to the package level: which packages change most. A key dimension of Balanced Coupling; volatile packages need loose coupling, stable ones tolerate tighter coupling.

Use it when asking:
- Which packages change the most?

Parameters:
  --after=YYYY-MM-DD  (optional, default: 1 year ago) Only consider commits after this date
  --min-revs=<N>  (optional, default: 1) Min revisions to include
  --top=<N>  (optional, default: 50) Max results
  --no-follow  (optional) Disable git rename tracking
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavVolatility
  ./gradlew cnavVolatility --after=2024-01-01 --top=20

JSON output (--format=json):
  [{"package": "com.example.api", "revisions": 120, "fileCount": 8, "avgRevisionsPerFile": 15.0, "totalChurn": 2400}]

Notes:
- --scope=prod keeps files under the production source roots, --scope=test those under the test ones. Files outside them (build scripts, a README) only show with --scope=all.

Related: cnavBalance, cnavHotspots
```

## why-depends

```
## cnavWhyDepends

Show why one package depends on another at class level. Needs compiled classes.
Shows why one package depends on another at class level: each class-level edge from the source package to the target package, sorted by reference count.

Use it when asking:
- Why does package A depend on package B?
- Which classes cause the cycle between A and B?

Parameters:
  --from-package=<pkg>  (required) Source package (dot-separated)
  --to-package=<pkg>  (required) Target package (dot-separated)
  --scope=all|prod|test  (optional, default: all) Filter by source set: all, prod (production only), test (test only)

Examples:
  ./gradlew cnavWhyDepends --from-package=com.example.api --to-package=com.example.db

JSON output (--format=json):
  [{"sourceClass": "com.example.api.Controller", "targetClass": "com.example.db.Repo", "count": 3}]

Related: cnavPackageDeps, cnavCycles, cnavRings
```
