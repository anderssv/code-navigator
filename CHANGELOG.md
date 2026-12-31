# Changelog

## Unreleased

## 0.5.9

### Added
- **`cnavEntryPoints` takes `--scope`** (default prod): entry points declared in test code are listed with test or all.
- **`--scope` on every query it makes sense for:** `cnavDecisions` (default prod), `cnavSize`, `cnavHotspots`, `cnavChurn`, `cnavCodeAge`, `cnavAuthors`, `cnavCoupling` and `cnavVolatility` (default all, as before). In git history the path a file has now decides, so history from before a move stays with it. A `scope` under `defaults` in `cnav-config.json` now reaches these tasks too.

### Changed
- **`cnavRings` looks at production code by default**, like `cnavDead` and `cnavEffects`. Without a scope it counted every test that uses a fake or a driver as an inner class reaching outward. `--scope=all` still does. A CI gate without a scope can only find fewer violations.
- **`cnavTestCoupling --scope` is deprecated**: it never had an effect, since `--subject` decides whose calls are checked. It is still accepted, with a warning.

### Fixed
- **`cnavReport` and `cnavConverge` judge rings on production code** also when they look at all code, so tests no longer show up as ring violations there.
- **`cnavReport` no longer says a rings directive "matched no class"** when the class exists in the test sources; 0.5.8 fixed that for `cnavRings` only.
- **`--scope` left test code in some results:** test changes counted in the git history behind `cnavReport`, `cnavMetrics`, `cnavBalance` and `cnavConverge`; test implementors in `cnavTypeHierarchy`, `cnavContext` and `cnavFindUsages`; test callers in `cnavChangedSince`.

## 0.5.8

### Fixed
- **`cnavCycles` and `cnavReport` say how many composition-root classes were left out also when no cycle is left**: the empty result used a fixed "No package cycles detected." that skipped the note.
- **`cnavRings --scope=prod` no longer calls a directive unmatched when its class exists in the test sources** (a test context listed under `compositionRoots`). A pattern that matches no class in any source set is still reported.
- **`cnavConverge` keeps test and production code apart when it looks for package cycles**, and leaves out edges from classes listed under `rings.compositionRoots` in `cnav-config.json`, as `cnavCycles` and `cnavReport` do. A test beside its slice that boots the app no longer shows up as a cycle (and so as a "ACT NOW" pair with change coupling).
- **The large-result advisory of `cnavConverge`** names `rings.compositionRoots` next to `--exclude`, since only that works for `cnavCycles` too.

## 0.5.7

### Added
- **`cnavCycles` and `cnavReport` leave out composition roots**: classes listed under `rings.compositionRoots` in `cnav-config.json` (a test context that wires everything) no longer close cycles. The output says how many classes were left out.
- **`cnavEntryPoints`** (`mvn cnav:entry-points`): every entry point (Ktor route, web/schedule/listener method) that changes something, with how many choices decide whether it does, split into way in, core and way out, and the systems it changes. The most choices on the way in come first; a GET that writes is marked. `--pattern` lists the choices of one route, class or method.
- **More libraries in `cnavEffects`, `cnavImpact` and `cnavEffectsObserved`:** Redis (Jedis, Lettuce, Spring Data Redis), MongoDB, Cosmos DB, Azure Tables, Elasticsearch/OpenSearch, Cassandra, Hibernate, R2DBC, Vert.x SQL, kotliquery, Spring Data templates; Apache HttpClient 4 and 5, JAX-RS client, Retrofit, `HttpURLConnection`, Google and Vert.x HTTP clients; Event Grid, Azure queues, JMS, RabbitMQ, Pulsar, NATS, Pub/Sub; gRPC, SOAP `Dispatch`, LDAP, AWS SDK v1; mail as its own kind. The libraries come from the OpenTelemetry agent's list, the rules are the calls a project writes.
- **"No effect rule for these libraries"** names I/O libraries cnav knows of but has no rule for (Slack, Kubernetes, JDBI, …), so a gap doesn't look like "no effects". JSON: `librariesWithoutRule`.

### Fixed
- **`cnav-config.json` is read once per task**, into one object that goes to every analysis that needs a part of it (defaults, `rings`, `effects`). A task can no longer skip the file by not being handed the project directory, and a malformed file fails once, naming the file.
- **`cnavReport` ignored `cnav-config.json`'s `rings` section** (neither adapter passed the project directory), and its cycles merged test and production code. It now runs the same cycle analysis as `cnavCycles`.
- **`cnavCycles` with tests in scope no longer reports loops that cannot exist**: a test beside its slice that boots the app made the package look like it depended on itself through the root. Production and test code are now analysed as separate nodes, so only real cycles (in production, or among tests) are reported.
- **One scope rule for every task**: a task's own default (`cnavDead`, `cnavEffects`, `cnavEffectsObserved`: prod) is what its help says and what runs, through one `TaskDef.scope`. `cnavDead` documented all but ran prod; the generic scope text no longer claims "all (default)".
- **Calls on a project type that inherits from a library type** (`OrderRepository : JpaRepository`) are recognised as the library's, including methods redeclared without a body (`findByName`).
- **A body written in an abstract class** is followed when an implementation doesn't replace it.
- **"Calls into libraries with no recognised effect"** no longer names methods whose effects were only cut by the depth limit, nor metrics and tracing calls.

## 0.5.6

### Fixed
- **`cnavImpact --only=<section>` with nothing to list** prints `none` in text instead of an empty output; JSON is still `[]`.
- **`cnavCycles` header** says when packages outside the common prefix are shown in full (`no.bankid` next to a stripped `no.bankid.skranken`), instead of leaving it to look like a bug.

## 0.5.5

### Added
- **`cnavEffectsObserved`** (`mvn cnav:effects-observed`): joins the static effects of every method with what a test run saw them do (OpenTelemetry Java agent spans: JDBC statements as DB read/write, HTTP and other client calls, attributed to the nearest instrumented project method) and which methods ran (JaCoCo XML). Lists effectful methods no test runs, and effects seen in a run that the static walk doesn't know.

### Fixed
- **A task's own default for a text option was ignored**: `cnavEffects` documents `scope` as prod by default but ran with all. The task's default now applies.
- **`cnavEffects` missed common remote calls**: Azure Key Vault, storage and credential calls ("Remote call"), SFTP/FTP ("File transfer"), ktor's `submitForm` (a call with default arguments is the call: `submitForm$default`) and Nimbus' `HTTPRequest.send`.
- **The "no recognised effect" note** now also names concrete classes that call a client-like library (`…Client`, `…Sender`, `…Connection`), lists the calls that matter first (`getTokenSync`, not `getExpiresAt`), and leaves out logging (logstash) and reactor plumbing. It reads "Calls into libraries with no recognised effect".
- **`Class.method` patterns now find** Kotlin's mangled names (`changeStatus` for `changeStatus-V0zP6H0`), a companion's methods on the outer class (`Well.load`, `Well.Companion.load`) and nested classes written with a dot (`Outer.Inner.go`).
- **A changed line inside a lambda or anonymous object resolved to the enclosing function** when the lambda inlined library code (its line numbers run past the end of the file); `cnavImpact --changed-since` then missed its endpoints, such as an `options { }` route handler.
- **`cnavImpact`: a changed `main` or handler is listed as an entry point**, and effect counts are always in the same kind order.
- **`cnavDead`: fewer false positives**: a class implementing a project interface that extends a library interface (`interface P : JWSSigner`) counts as implementing the library one; a method called only from a static initializer is alive; a class used only in `is`, `as` or `catch` is used (these references are not shown as callees).

## 0.5.4

### Fixed
- **Impact was inflated by constructors**: every constructor calls its parent's, so changing one class's constructor (or `toString`/`equals`/`hashCode`, which `Any` also has) reported every other constructor or stringification in the project as impacted. On a field project a plain data class reported 529 impacted methods and 23 endpoints; a `HEAD~20` range went from 722 impacted methods to 55.
- **`cnavEffects` merged overloads of one name**: with `save(Int)` and `save(String)` in a class, the last one's body was used for both, so writes were lost and the second call printed "(effects shown above)". Overloads are now told apart by their signature, also in the cycle guard, so an overload calling another overload is followed.
- **`cnavEffects` put `if (a) f() else g()` on one line under the `if` only**; each call now goes to the arm it is written in.
- **`getOrElse { }`, `onFailure { }`, `onSuccess { }`, `recover { }`, `orElse { }` and the like are branches in `cnavEffects`/`cnavBranches`/`cnavDecisions`** (they were shown as if the lambda always ran).
- **"(effects shown above)" in `cnavEffects` now says which step**: `(effects shown above, step 17)`.
- **`--maxdepth` printed "No effects found" without saying why**; it now says calls below the limit were not followed.
- **`cnavImpact --scope=prod` listed test methods under Changed**, and a changed lambda or anonymous body was listed as its own entry; it is now the function it is written in.

## 0.5.3

### Added
- **`cnavDecisions` / `mvn cnav:decisions`**: where a use case is decided. One entry point's tree with only its branches and the calls that cross a ring (IN towards the core, OUT away from it, PORT through an interface the outermost ring implements), each in the arm it runs in. Code after a branch that returns or throws is shown as the other arm (`otherwise`), and functions that register Ktor routes are split into one tree per endpoint. Branches in the outermost ring that look like the core's business are marked as candidates (`leaked decision?`, `hidden rule?`, `sandwich?`, `condition not traced`) by what the condition does and where its arms lead; `--only=candidates` prints just those. Kotlin source only.

## 0.5.2

### Fixed
- **`cnavImpact` and `cnavEffects` could run forever** on code with many interfaces (reported on a large Ktor service: 100% CPU, no output after 15 minutes). Every call through an interface re-walked each implementation and everything below it, so the work grew exponentially. Each method is now walked once per run and repeated occurrences say "(effects shown above)"; a work limit stops the walk with a "Cut short" note instead of hanging. Impact's effect counts count each effect once.
- **Impact listed effects for lambda and anonymous-class bodies** (`OtpServiceClientImpl$probeAll$2$1$1.invokeSuspend`) next to the function they are written in; they now count towards that function.

## 0.5.1

### Fixed
- **`cnavImpact --only=effects` (and the effects lines) ignored `--scope`**: changed test methods were counted with `--scope=prod`.
- **A rollback was labelled "DB commit"**; it is now its own kind, "DB rollback".

### Added
- **`cnavEffects` names likely domain effects it doesn't recognise**: ports (interfaces) followed into a production implementation that calls a library with no known kind (an HSM, an SMS gateway), e.g. `JwsSigner.signJws → HsmJwsSigner.signJws (calls Signature.getInstance, …)`, with a pointer to declaring them in `cnav-config.json`. Reads, the database libraries' own plumbing, logging and serialisation don't count. Also in JSON (`unrecognisedPorts`).

## 0.5.0

### Added
- **`cnavEffects` / `mvn cnav:effects`**: a method's side effects in the order they happen (database writes, commits and rollbacks, outgoing HTTP calls with their path, events and messages, and the project's own kinds from `cnav-config.json` `effects`), with the lambdas they run in as named levels (`withNewTransaction { }`), the `if`/`when`/`try`/loops from the source around them, and calls through interfaces followed into production implementations. A project wrapper's own effects keep their place around the lambda's, so a commit after the body shows after it, also when the wrapper is an interface and runs the body inside another lambda (`withContext { block(tx) }`). Lambdas passed to Java functional interfaces (`Supplier`, `Runnable`) count as levels too. cnav reports the order; the reader judges it. `--pattern`, `--file`/`--line` or `--changed-since` like impact; `--include-reads`; `--scope=prod` by default.
- **impact counts each changed method's effects** ("Orders.approve: 1 DB write, 1 DB commit") and points at `cnavEffects` for their order; `--only=effects`, and `effects` in JSON.
- **`cnavVersion` / `mvn cnav:version`**: the installed version and every task with its options (type and default in JSON), generated from the task registry, so an agent can check whether a task or option exists before using it instead of parsing `tasks --all` or the help. `--format=llm` gives one line per task.

## 0.4.1

### Fixed
- **find-callers ran out of memory on a setup function called from many places** (`--pattern=installPlugins` in a large service). The pattern also matched every lambda class the compiler made inside the function, each becoming a root with its own tree, and the same callers were repeated under each. A pattern naming a function now finds the function (lambdas only when nothing else matches), and each method's callers are expanded once per answer; later occurrences say "(shown above)" (`shownAbove` in JSON).
- **impact listed each endpoint twice when an E2E test harness installs the app's routes itself** (once bare, once "inside withTestContext → …"). Routes rooted in test code no longer add endpoints the app already registers.
- **An accessor of a capitalised property (`getBUSINESS_ZONE`) wasn't recognised as the property's**, which could report it as an unused method; one shared JavaBeans rule now.
- Gradle option spellings in two more messages (`--max-implementors`, `--ports`) are now spelled for the tool in use.

### Changed
- **impact groups many endpoints** by path prefix and wrappers ("/api/orders/v1, inside authenticate(app-token) (5):"), so a change in shared code that reaches dozens can be scanned. JSON and `--only=endpoints` keep one endpoint per line.
- Test fixtures, examples and notes no longer use names from the projects cnav was field-tested on.

## 0.4.0

### Changed (may affect scripts and agents)
- rename-method/-property/-param and change-signature edit what resolves to the target, not every same-named identifier; change-signature refuses overloaded names, removed-but-used parameters, function references and nested calls. rename-property and rename-param compile first.
- Gradle refactorings read and edit every project in the build, and run once when invoked at a root.
- metrics JSON: `averageFanIn` replaced by `maxFanIn` and `maxFanOut`. balance: `OVER_ENGINEERED` removed; strength: new `UNKNOWN`.
- The Gradle plugin no longer declares configuration-cache support (tasks run without it instead of failing).

### Added
- **`mvn cnav:change-signature`**: change-signature existed only for Gradle.

### Fixed
- **simulate-move missed cycles a move creates** (edges inside the moved class's package were dropped), listed surviving cycles as both removed and added, ignored `--dsm-depth`, printed text for `--format=json`, and Maven ignored `--plan-file`. One shared orchestrator now; an ambiguous class name is an error instead of the first match.
- **complexity `--scope=prod` counted test callers in fan-in.**
- **type-affinity's ring impact ignored the moved type's own dependencies**; it now simulates the move, and says when the owner's ring would rise.
- **cohesion, move-suggest and structure ordered ties by scan order**, so `--top` could differ between machines; cohesion's detail view now counts parent/child packages as internal, like its score.
- **converge `--mode=risk` ranked classes with no calls in or out.**
- **balance's volatility numbers now say what they are**: revisions per package, and the median that counts as high (`volatile` per entry in JSON).
- **balance and volatility only counted the 50 most changed files**, so most packages had volatility 0 and balance could rarely say DANGER. Files are also mapped to packages by their own `package` line, so source layouts other than `src/main|test/kotlin|java` at the module root (e.g. `src/core/kotlin`, other source sets) count.
- **strength and balance: edges whose targets couldn't be classified were reported as CONTRACT**; they are now UNKNOWN. `--dsm-depth` was accepted but ignored; it now groups packages for both (default 0: full package names, as before). Balance also treats packages with composition roots configured in `cnav-config.json`'s `rings` section as composition roots, and no longer documents an `OVER_ENGINEERED` verdict it could never give. Per-task option defaults shown in help are now the ones the task actually uses.
- **metrics and report: `packages` counted every package the code calls into** (99 for cnav itself, which has 38); it now counts the project's own. Average fan-in always equals average fan-out (every dependency counts once on each side), so `averageFanIn` is replaced by `maxFanIn` and `maxFanOut` (also in LLM output and run history). metrics no longer fails in a git repository without commits.
- **Gradle refactorings in multi-module builds edited only the module they ran in, and failed at an aggregator root.** A method renamed in `:lib` wasn't renamed where `:app` calls it. Refactorings now read and edit every project in the build (and compile all of them first); run without a path at the root, the refactoring runs once instead of once per project; the Kotlin compiler for the worker is resolved through a project that has repositories.
- **`cnav-config.json` at the root of a multi-module build was ignored in its modules** (defaults and the `rings` section). A module now uses its own file or the nearest one up to its build's root.
- **Path options resolve against the project in both tools**: Maven execute-plan, plan-file and dead's baseline used the directory mvn ran from, and Maven DSM's `html` turned an absolute path into one under the project.
- **Maven find-callers, find-callees, call-paths and why-depends didn't warn about options that belong to another goal.**
- **The Gradle worker ran Kotlin compiler 2.0.21** while cnav is built and tested against 2.2.0; a test keeps the three versions in step.
- **Maven output gave Gradle instructions.** Hints in shared output were written in Gradle's spelling (`cnavFindUsages --type=…`, `use cnavListClasses`, `--scope=prod`, follow-up commands after refactorings) or both at once (`--field=x / -Dfield=x`). They are now spelled for the tool in use, and a test keeps Gradle spellings out of shared output.
- **Maven `annotations` printed `[]` when nothing matched**, without the message and hints Gradle gives; its error for a missing option was stale. Both now run the same orchestrator.
- **`changed-since` listed untracked build output** (`build/`, `target/`, `.gradle/`) as changes; it now leaves it out, like the history tasks.
- **safe-delete (and the rename fallbacks) couldn't find members of an `object`**: only classes were searched.
- **change-signature rewrites the calls that resolve to the method, keeping their arguments.** It rewrote every call with the method's name (other classes, other overloads) by position, so named and mixed calls lost positional arguments and trailing lambdas moved into the brackets; it changed only the first overload's declaration and no overrides; added parameters without a value became `TODO()`; `Map<String, Int>` was split on its comma. Now the function and every override get the new list (overrides without defaults), and each call is rebuilt from how its arguments bound to parameters. It refuses, instead of guessing, for overloaded names, a removed parameter the body still uses, an added parameter without a value, function references and nested calls. Gradle now also rewrites calls from tests.
- **rename-param edits the parameter, not every identifier with its name.** It renamed `other.name`, locals shadowing the parameter and named arguments on any function with a same-named parameter; for constructors it renamed only the declaration (initializers, `init` blocks and named arguments broke the build); overrides kept the old name. Now, by resolution: the parameter in the function and every override, its uses in their bodies (initializers and `init` blocks for a constructor), and named arguments in calls to any of them. rename-param now compiles first (Gradle and Maven).
- **rename-property edits what resolves to the property.** It renamed `x.prop` on any class and every `.copy(prop = …)`, and missed unqualified uses inside the class and callable references. Declarations (including constructor `val`s), reads, named arguments in constructor and `copy` calls, and references are now found by resolution; uses through types missing from the classpath are renamed where the bytecode calls the accessors, with a warning. rename-property now compiles first (Gradle and Maven), since it reads the compiled classes.
- **rename-method edits what resolves to the method, not every call with that name.** It renamed `other.greet()` on unrelated classes and missed unqualified calls (`with(x) { greet() }`, inside extensions), callable references (`Greeter::greet`) and infix calls. Kotlin edits now come from type resolution over the sources and the compile classpath: every declaration and reference in the method's override family, nothing else. A same-named call whose type can't be resolved is still renamed where the compiled code calls the method, with a warning naming the files. Gradle didn't use the shared code path at all (its worker called the name-matching editor directly); both build tools now go through `RenameMethodRewriter.edit`.
- **With the configuration cache on (`org.gradle.configuration-cache=true`), every cnav task failed the build** ("Invocation of 'Task.project' … at execution time is unsupported"), although the plugin declared configuration-cache support. The tasks are now marked as not compatible, so Gradle runs them without the cache, and the plugin no longer declares support.
- **Calls that leave out default arguments of an interface method compiled the pre-Kotlin-2.2 way** (`DefaultImpls`, the default before 2.2) had no caller: the call was attributed to the `DefaultImpls` bridge.
- **Inlined calls are attributed to the class the inlined code came from**, read from the class file's SMAP line mapping. Before, every inlined class with a function of the same name got the caller (`Alpha.wrap` inlined gave `Beta.wrap` a caller too).
- **`--branches` no longer repeats a function's branches on its `$default` bridge, and no longer lists `<field:INSTANCE>`** (the read of an object before calling it) as a call.

## 0.3.0

### Changed (may affect scripts and agents)
- Refactoring failures and refusals now fail the build (non-zero exit) after printing the result.
- Option values that don't parse (`--top=abc`, `yes` for a boolean) are errors instead of the default.
- `cnavChangedSince` and impact's `--changed-since` include uncommitted and untracked changes; git-history tasks use the current branch only and, in multi-module builds, only the module's own files.
- move-package and execute-plan write nothing when any step fails; a class whose source can't be found is a failed step.
- `doc/tasks.md` is generated from the task registry.

### Fixed
- **Move targets in the wrong shape are refused before anything is parsed**: move-class `--to=a.c` (a package where a class is expected, e.g. `a.c.Foo`) and an unqualified `--from`; move-file and move-package `--to-package=a.c.Foo` (a class where a package is expected). A mixed-up target once rewrote 67 files in a field test.
- **Two moves in one batch onto the same file are refused**; before, the last one silently overwrote the first.
- **Refactorings write each file whole**: every write goes through a temp file and an atomic move, and a moved file is written at its new place before the old one is removed, so a failure can't leave a half-written or lost file.
- **A class with a nested class couldn't be moved**: the nested class was taken for a second top-level class in the file, so move-class refused ("the entire file moves together") and move-package refused the file. Only top-level declarations count now.
- **Moves rewrite more import and package shapes**: a file with `import old.*` that uses the moved class gets an import of it; `package old;` and `package old // comment` are rewritten; a file without a package declaration is an error instead of "no changes". (Aliased, nested-class and companion-member imports were already handled, but the nested-class bug above blocked them.)
- **Moves are computed in full before anything is written, and batches are all or nothing.**
  - move-package lost edits: facade files and multi-class files were written first, then the batch wrote consumers from their original text, undoing those imports. Every move now runs on the text the previous ones left, in memory, and is written once.
  - move-package refused a file declaring several classes even when the whole package (every class in it) was being moved, leaving the package half moved. Such a file now moves whole.
  - move-package and execute-plan wrote the steps that worked when another step failed. Now nothing is written and every step says why. A step that matches no source file is now an error instead of a warning.
  - execute-plan previewed each step against the original files but applied them one after another, so preview and apply could differ. It now runs as one batch, the same in preview and apply, in Gradle and Maven.
  - move-file's `--from-file=Service.kt` matched `UserService.kt`; it now matches whole path segments, and several matching files is an error listing them. The check that the right file moves now runs before anything is written.
- **Option values that don't parse are an error naming the option, not a silent default.** `--top=abc` gave 50, `--min-...=high` gave the default, a boolean option took `yes` as `false`; a bad date threw a raw parse exception. This includes values from `cnav-config.json`. Report's `top` and type-affinity's `threshold` now go through the same parsing. Very large numbers in `--compare-with`/`--trend` no longer crash; they are ignored with a warning like other bad values.
- **Git: one runner, correct paths, one meaning of "changed since".**
  - Files with non-ASCII names (æøå) were dropped (git quoted them); paths with spaces were dropped from impact's `--changed-since`.
  - git's warnings were read as file names; they are now kept apart, shown when git fails, and a hung git is stopped.
  - In a multi-module repository each module got the whole repository's history and changes, with paths from the repository root (so impact's `--changed-since` couldn't open the files). Git now runs limited to the module, with paths from it, and the `build/`/`target/` filter works for every module.
  - History (churn, hotspots, coupling, code age, authors, …) counted every branch and stash (`git log --all`); it now uses the current branch.
  - `cnavChangedSince` only saw committed changes, and impact's `--changed-since` missed new untracked files. Both now mean the same: changed on this branch since the merge base with the ref, committed or not, including untracked files.
- **JSON output is always valid, and JSON input is read correctly.** One escaper replaces three: control characters (e.g. in string constants) are now escaped, and NaN/Infinity are written as `null`. One parser replaces the refactor-package one and `PlanMutator`'s regex: it decodes `\uXXXX`, `\/`, `\b`, `\f`, rejects invalid escapes, and a plan value containing `}` no longer cuts the step short. A plan file that isn't a JSON array is an error.
- **Refactoring failures no longer exit 0.** A bad parameter (Maven), a refused safe-delete, a move-class/move-file error, a rename that changed nothing because the target wasn't found, a refused change-signature and an execute-plan with failed steps now fail the build after printing the result. move-file ignored the rewriter's error and printed "No changes needed." when it refused, e.g. a move onto an existing file; it now shows the error.
- **Recursion inside a suspend lambda was taken for a coroutine state machine.** `suspend fun poll() = runner.suspending { … poll() }` lost the lambda's call back to `poll` and the lambda body wasn't linked. A state machine is now recognised by its superclass (`ContinuationImpl`, where a suspend lambda extends `SuspendLambda`); the old call-back rule is only used for caches without supertypes.
- **An inline function called from its own class had no caller** (e.g. a top-level inline function used in the same file). An inline function's own body no longer counts as calling itself.
- **dead code reported data classes' `copy-<hash>` methods** when the hash contained `-` or `_`.
- **`--branches` placed calls to `internal` and value-class functions under "(branch not known)"**: the compiler's `$<module>` and `-<hash>` name suffixes are now stripped when matching calls to the source.
- **Help and docs no longer tell agents things that aren't true.**
  - The `| jq` recipes in agent help failed: the documented shell helper kept the CNAV marker lines. It now extracts only the result (tested by running it) and uses `-q`.
  - config-help said `-Pllm=true`/`-Pprod-only=true` still work (they are ignored) and offered `--llm` (it fails the build); it also showed one task's description and default for every task with an option of the same name (impact's `pattern` everywhere, `depth` default 5 on find-callers, find-usages' `method` as deprecated). Each task's own option and default is now shown.
  - `doc/tasks.md` is generated from the task registry, like `cnavHelp`, and a test fails when it is out of date. It covered about 20 of 59 tasks, used `-P` options that now fail, and described the removed `cnavLayerCheck`.
  - README: current task names, `--format=llm` instead of `--llm`, `cnavRings` instead of `cnavLayerCheck`. AGENTS.md/CLAUDE.md: `--format=llm` instead of `-Pllm=true`, and a source layout that matches the code.
- **safe-delete refuses when it can't rule out a usage, instead of deleting.** It used to check only bytecode calls to the exact class, from main classes, so it deleted methods that were still in use. It now refuses when:
  - another method of the same class calls it (those calls were filtered out);
  - it's called through a subclass or a supertype, or inlined (callers now come from the call graph);
  - it overrides a supertype's method, or a subclass overrides it;
  - the class has several overloads with that name (it deleted whichever came first);
  - there are no compiled classes to check against (that looked like "no usages");
  - tests use it (test classes are now checked in Gradle and Maven).
  The usages it finds are now shown in Gradle too; they were dropped on the way back from the worker.
- **Results no longer depend on which task ran last.** Tasks reading different class sets (prod only, or prod and test) shared one cache file, checked only by timestamp: after find-callers or impact, dead code read a graph that included test classes, so code used only by tests looked alive, and the tasks kept overwriting each other's cache. Every cache file name now includes a short hash of the class directories (and, for the call graph, their source sets), so each class set has its own. This also stops the call graph from being rebuilt on every run when the test class directory exists but is empty.
- **Caches are written safely.** Each write uses its own temp file and an atomic move, so two runs at once can no longer leave a half-written cache that reads as fresh (the run history too). A cache's time is set to when its scan started, so a class compiled during the scan makes it stale.
- **Maven safe-delete could delete code that is still used.** The Maven refactoring goals that read compiled classes (move-class, move-package, move-file, safe-delete, rename-method, execute-plan) didn't compile first or check for stale classes, so on an uncompiled project safe-delete found no usages and deleted a method other code calls (reproduced in `mavenTest`). They now run `test-compile` first and refuse stale classes, like the analysis goals. In Gradle, rename-method now compiles first too (it reads compiled classes for call sites and overrides but was marked as not needing them).
- **A git ref from user input could make git write a file.** `changed-since` and impact's `changed-since` passed the ref straight to git, so `--output=<file>` was read as a git option. Refs starting with `-` are now rejected before git runs.
- **`--flag=false` turned the flag on.** A flag counted as set whenever it was present, whatever its value: `-Dmove-tests=false` moved tests, and `"no-follow": false` in `cnav-config.json` switched it on. Flags now take `true`/`false`, and other values are an error naming the flag. Maven `report -Dno-follow` now works (it compared against `"true"` while storing no value), and Maven move-file's `-Dpreview` without a value no longer applies the move.
- **Volatility JSON crashed in comma-decimal locales** (Norwegian and others): a number was formatted with the system locale and parsed back. All decimal output (text and LLM too, which printed `0,50`) is now locale-independent, and a test keeps it that way.
- **Methods called through a subclass or a sub-interface had no callers.** Bytecode names the class a call is made through (`ConcreteTask.buildOptions`), not the class that declares the method (`BaseTask.buildOptions`), and the call graph kept it that way, so find-callers, impact, find-usages and call-paths found nothing for inherited methods, and dead code reported them dead with HIGH confidence. On cnav's own code, `CodeNavigatorTask.buildOptionsMap` went from 0 callers to the 57 tasks that call it. The call graph now resolves every call to the declaring project class, through superclasses and interfaces at any depth, once, so every task sees it. Callers through an interface are also found when the interface is reached through an abstract base class or a sub-interface (`Impl : AbstractBase : Port`), in call trees and impact.
- **Every call-graph cache file name now carries the format version** (`call-graph-v3.cache`, `test-call-graph-v3.cache`, the per-scope files). The previous rename missed Rank, Complexity, ChangedSince, Converge, Metrics, Report, PackageDeps and dead code's test cache, which kept reading graphs from before the inline and lambda fixes. A test now fails on any cache name written outside `CallGraphCache`.
- **Test names containing a comma no longer break the call-graph cache** (method names were stored comma-separated, so a cached graph differed from a fresh one).

## 0.2.1

### Fixed
- **`impact` lowercased the first letter of capitalised property names** in the folded "Changed" list (`bUSINESS_ZONE` for `BUSINESS_ZONE`). Names now follow the JavaBeans rule the getter came from: `getAppId` → `appId`, `getURL` → `URL`, `getBUSINESS_ZONE` → `BUSINESS_ZONE`.

## 0.2.0

### Fixed
- **Calls that leave out default arguments were lost.** `signature(picture)` on `fun signature(dataUri: String, algorithm: … = S256)` compiles to a call to the generated `signature$default`, which every task filtered as generated, so `signature` had no callers and showed as an entry point (or dead code). Calls now go through the bridge to the function, in the shared call graph, like the `access$` accessors. Verified on another-project's `NormalizationKt.signature`.
- **`impact` no longer lists static initializers (`<clinit>`, e.g. of enums) as entry points.**

### Changed
- **`impact` folds changed properties into one line per class.** A changed data class listed every generated getter (`getAppId`, …) and `componentN`/`copy` as changed methods; the "Changed" list now says `Proof: properties appId, archiveId` and the summary counts methods and properties apart. The changed methods themselves are unchanged (`only=changed` still prints them all).

## 0.1.128

### Added
- **`impact` takes several file positions:** `file=a.kt:12,b.kt:30`.
- **`impact only=endpoints|tests|entry-points|impacted|changed`:** just that list, one per line (JSON: an array), without markers, for scripts.

### Changed
- **A position outside any declaration is said to be one.** `file`/`line` on the package line, an import, a comment or a blank line between declarations used to fall back to the whole class. Now: `impact` skips it and lists it under "Skipped" (an empty result with the reason when nothing else is left), and `find-usages` fails with the reason. The source line is read when the file can be found, to tell a blank line from an annotation above a function. A line in a property initialiser or init block still means the class.

### Fixed
- **Calls into private functions from lambdas were lost.** A lambda (or inner class) calling a private function goes through a synthetic `access$name` accessor, which every task filters as generated, so the real call disappeared: a private `createUser` called inside `transactionRunner.withNewTransaction { tx -> … }` had "no callers" and became a made-up entry point. Calls now go through to the member, in the shared call graph, so every task sees them. The same applied to a private suspend function's continuation calling back through its accessor, which showed as a caller. Verified on a large multi-module service.
- **`find-string-constant` missed literals written inside lambdas.** Compiler-made classes and `$lambda$` methods were skipped entirely, so `call { post("/api/v1/orders/submit", request) }` found nothing. They are now read, and a match is shown under the function it is written in. Verified on a large multi-module service.
- **Lambda bodies in functions with mangled JVM names** (taking or returning `Result` or another value class, e.g. `submitBooking-gIAlu-s`) and lambda methods with extra indexes (`register$lambda$0$0`) are now tied to their function.
- **Lambda plumbing is gone from call trees:** `invoke → create → <init>`, `invoke → invokeSuspend` and the `invoke` bridge inside one compiler-made class no longer show as callers.
- **A suspend lambda assigned to a local variable was not tied to the function it is written in.** `val result = runner.withNewTransaction { tx -> createUser(tx) }` compiles to `UserService$createOrUpdate$result$1`, and the name rule only knew `Outer$method$1`, so the body was neither collapsed into `createOrUpdate` nor linked back to it by name when no constructor call was seen. Class names are now read from the longest prefix down, so local-variable and nested segments resolve. Fixed in the shared call graph (`AnonymousBodies`), so every task gets it.

## 0.1.127

### Added
- **`impact` for several changes at once:** `pattern=A.m,B.n,Person` (comma-separated), or `changed-since=<git-ref>` for everything changed since a ref, committed or not (diff from the merge base to the working tree). Changed lines are mapped to the methods they are in, so a review gets one combined answer: all entry points reached and all tests to run, with the changed methods listed.
- **Ktor routes in `impact`.** Routes are rebuilt from the compiled routing calls (shared in `navigation/ktor`): reached endpoints are listed as verb and full path with the guards around them, e.g. `POST /api/v1/orders/submit, inside withOrderSubmitRole → authenticate(orders)`, and tests that call those paths over HTTP (`testApplication`) are added to the tests to run.

### Changed
- **`impact` shows one line per method as written** (tests too: a test's lambda counts as its test class). Lambda, object-expression and coroutine bodies (`Routes$register$1$1.invokeSuspend`, `method$lambda$0`) collapse into the function they are written in, at the line of the call inside them, and moving out of such a body no longer counts as a call level. The mapping is shared (`CallGraph.sourceMethodOf`) for other tasks to use.
- **`impact` no longer repeats the entry-point rules on every run.** A one-line pointer instead; `verbose` lists every annotation checked for.

### Fixed
- **`impact` no longer loses an entry point because a test calls it** (`testApplication { module() }`).
- **Calls inside lambdas and coroutines were lost, and coroutine state machines showed up as callers and entry points.** Fixed once, in the call graph every task uses (find-callers, find-callees, call-paths, impact, dead, context, test-coupling):
  - A coroutine continuation (`Svc$submit$1.invokeSuspend`) calling its own suspend function back is no longer a caller of it, so it no longer appears as a caller or as an entry point "nothing in the project calls".
  - A lambda compiled as a class and reached through its `INSTANCE` field (non-capturing lambdas with Kotlin 1.x, `-Xlambdas=class` or `@JvmSerializableLambda`) is linked to the method that uses it, like a constructed one.
  - Any compiler-made body still unreached is linked by its name to the method it is written in (`Outer$method$1$1`, `method$lambda$0$lambda$1`, Java `lambda$method$0`), nested lambdas through the lambda around them.

## 0.1.126

### Added
- **Calls to Kotlin `inline` functions are found.** The compiler leaves no call instruction, but it leaves a `$i$f$<function>` marker in each caller and names the function's class in the caller's debug info; those are now read as call edges. `find-callers`, `impact` and everything else built on the call graph see them, and `find-callers` only warns about an inline function when it found no callers at all. `dead` now checks inline functions instead of skipping them all: a called one is not reported, an uncalled one is, at no more than MEDIUM confidence. Inline functions from libraries are not turned into edges. The call-graph cache file is versioned (`call-graph-v2.cache`), so existing caches are rebuilt.
- **`cnavImpact` / `cnav:impact`: change impact of a class or method.** Each entry point says why it is one (`spring @GetMapping`, `main`, `nothing in the project calls it`), and the output ends with the list of entry-point rules used, so frameworks that aren't covered are visible. Given `pattern=Person.actionsOn`, `pattern=Person`, or `file=… line=…`, lists every method that calls it, directly or through other methods and through interfaces the class implements (up to `depth`, default 5), and for a class also every place that only holds it as a type. Starts with a summary line, then the entry points the change reaches (prod methods nothing in the project calls, and framework-invoked ones such as routes and scheduled jobs), the test classes to run, and every impacted method by package with its distance from the change. Text, LLM and JSON output. `changed-since` answers the same question from a git diff instead of a named class.

## 0.1.125

### Added
- **`pattern=Class.method` on `rename-method`, `rename-param`, `change-signature` and `safe-delete`**, the same form `find-callers` takes, as an alternative to `target-class` + `method`. A simple class name (`Person.actionsOn`) is resolved from the sources; an ambiguous one is an error listing the candidates. For `safe-delete`, a pattern whose last part is capitalised names a class.
- **`find-usages` from a source position:** `file=<path> line=<N>` finds usages of the method (or class) declared or running at that line, e.g. straight from a diff or a stack trace, without the fully qualified name. Resolved from the line numbers in the class files.
- **Summary line first in `format=llm`** for `find-usages` (`70 references in 17 files (prod 9, test 8)`) and `find-callers`/`find-callees` (`4 callers (2 direct) in 2 files (prod 1, test 1), 3 levels deep`), so an agent can decide whether to read the rest. The call-tree summary also says when the depth limit cut branches off.
- **`depth` as another name for `maxdepth`** on `find-callers`/`find-callees`. The call hierarchy was already multi-level (default 3); the summary now says when raising it would show more.
- **Maven: an option of another cnav goal is reported** (`Ignored -Dmaxdepth: not an option of cnav:rename-method. Its options: ...`) instead of silently dropped. Gradle already rejects unknown options and points to `help --task`.
- Agent help recommends running with `-q`, which drops Gradle's and Maven's own lines (daemon start, problems report, BUILD SUCCESSFUL) and keeps cnav's output.

### Fixed
- **Calls made from `main` were missing from `find-callers` (and every call-graph task).** `main` was treated as compiler-generated in the caller role too, so whatever it called looked uncalled from there. It is still hidden as a callee.

### Changed
- **Bytecode tasks no longer answer from stale classes.** A run on class files older than the sources warned "STALE BUILD", then answered anyway, and the answer could be confidently wrong (callers missing, the wrong file). An agent reading the result easily missed the warning.
  - Gradle: tasks that read bytecode now compile first, test classes included (`testClasses`, in every module they analyse): most tasks read test classes when present, and compiling only main left test callers silently missing. Maven goals that read test classes now run `test-compile` instead of `compile` for the same reason. This undoes the earlier "drop forced compilation" decision; an up-to-date compile costs little.
  - When compiling is turned off with `-Pcnav.compile=false` (e.g. while the code doesn't compile mid-refactoring), stale classes fail the task with a non-zero exit. `-Pcnav.allowStale=true` analyses the last successful build anyway, and the warning is then printed even with `-q`.
  - When the build compiled first, the mtime comparison is no longer reported: the compiler's up-to-date check is authoritative, and the comparison only gave false alarms (e.g. a checkout touching sources the compiler rightly skipped). Maven goals already compiled first (`@Execute`) and now follow the same rule.

## 0.4.1

### Added
- **`branches` for `find-callees` and `call-paths`:** shows the branches each call sits in (`if`/`else`, `when`, `try`/`catch`/`finally`, `?:`, safe calls, loops) with the condition text and the `return`/`throw` exits, read from the Kotlin source. `find-callees` prints each method's callees inside their branches; `call-paths` shows the conditions of each step, e.g. `[when (hard) › false ->]`. Calls are matched to the source by name; Java methods print without branches.
- **`call-paths`:** lists the call paths from entry points (`from` method regex and/or `from-annotation`) to a target method (`to`), following interface calls into implementors. With `guard`, it lists only the paths that skip the check, for finding endpoints that reach sensitive code without authorization or validation. A method counts as guarded when its name or an annotation on it or its class matches, or when it calls a match within `guard-depth` calls.

### Fixed
- **Calls inside suspend lambdas and object expressions were cut off.** A `coroutineScope { … }`/`launch { … }` body or an `object :` expression compiles to its own class that the outer method only constructs, so `find-callees`, `call-paths` and other call-walking tasks never reached what it calls. The method that constructs such a class now calls its body (`invokeSuspend` for suspend lambdas). Suspend functions' own continuation classes are left alone.
- **Coroutine bookkeeping showed as callees.** Field reads on compiler-made classes (a continuation's `label`, `result`, captured values) are now hidden by `filter-synthetic`.

## 0.1.124

### Added
- **`move-tests` for `move-class`/`move-file`:** also moves tests that mirror the moved class's package (`FooTest`, `FooTests`, `FooIT`, `FooSpec` in the same package), for projects whose architecture rules require tests to follow production packages. Without it, the output now names each such test that stays behind and how to move it.

### Fixed
- **Diffs apply with `git apply`.** Paths in `---`/`+++` headers are relative to the git repository root instead of `a/` glued onto an absolute path.
- **Imports land in sorted order.** An import a move adds or rewrites is placed where ktlint's default layout (or plain lexicographic order) expects it, when the file's imports already follow that order. Files with hand-arranged imports are left as they were.
- **The multi-class error names the right command.** It now gives a ready-to-run `move-file` command with `from-file`/`to-package` for the build tool in use (`mvn ... -Dfrom-file=...`), instead of the Gradle-only `cnavMoveFile --from-file`.

## 0.1.123

### Fixed
- **`cnavMoveFile` moved the wrong file, and added imports that were wrong or missing.** Package matching was a substring test, so `package a.b` also matched `a.b.ods`:
  - A file in a subpackage could be picked as the file to move (when it nests a class with the same short name), and its package line was rewritten (`users.web.ods`). The exact package is now required, the requested file path is used as given, and a move that would touch a different file is an error.
  - Extensions on nullable/generic receivers (`fun Actor?.displayName`) no longer register the receiver type as a moved declaration, and `private` top-level functions/properties are never imported.
  - The moved file now gets imports for what it used from its old package (classes, functions, properties), also for Kotlin-facade and multi-class files.
- **`cnavCohesion` penalised splitting a feature into rings.** Adapter subpackages that depend inward on the feature's domain scored as incoherent ("REVIEW"), so the score fell as the architecture improved. Now:
  - Edges into a parent or child package count as internal, as `cnavMoveSuggest` already did.
  - Each package also gets a feature cohesion, counting every package under the same feature (first package below the project root) as internal, and each feature with more than one package is scored as a whole (text and LLM output; JSON per-package entries gain `feature`/`featureCohesion`).
  - A package that is weak alone but cohesive within its feature gets the new verdict `LAYERED` instead of `REVIEW`.
- Not done: bytecode-based filtering of imports (a property `SourceInfo.label` can still be mistaken for a moved extension `label`), and a compile check after the move.

## 0.1.122

### Fixed
- **Maven: the source-based goals (`move-class`, `move-file`, `move-package`, `execute-plan`, `rename-method`, `rename-param`, `rename-property`, `safe-delete`, `size`, `duplicates`, `find-declaration`) did nothing in Kotlin projects, and said "No changes needed."** Reported from a single-module Kotlin project (api-pm-bsu) where every move came back as success while nothing on disk could have changed. Two independent causes, both Maven-only (Gradle was unaffected):
  - The goals took their source roots from `project.compileSourceRoots`. In a Kotlin Maven project `src/main/kotlin` only ends up in that list while kotlin-maven-plugin runs in the *same* Maven invocation; cnav goals are separate invocations, so the list held just the default `src/main/java`, which doesn't exist. The rewriters then scanned zero files. Source roots now also include the conventional `src/main/kotlin`/`src/test/kotlin` and any `<sourceDirs>` configured on kotlin-maven-plugin (compile vs test-compile executions respected). The same list feeds the stale-class check, which was blind to Kotlin sources for the same reason.
  - `kotlin-compiler-embeddable`, which the PSI-based rewriters need, was declared `provided` in the plugin's pom, so Maven never put it on the plugin's classpath and any run that did find sources died with `NoClassDefFoundError: org/jetbrains/kotlin/com/intellij/openapi/util/Disposer`. It is now a regular dependency of the plugin. This makes the first download of the plugin larger (the Kotlin compiler jar, ~60 MB).

  Verified against a minimal Kotlin Maven project, invoked the way the report did (separate `mvn` run, plugin not declared in the pom): preview, a real move followed by `mvn compile`, and `move-file` all work, with and without `<sourceDirs>` configured.
- **Refactoring goals no longer report "No changes needed" when they scanned nothing or didn't find what they were asked to move** (Gradle and Maven). Scanning zero Kotlin files now fails with an error naming every source root it looked under and flagging the ones that don't exist; a class or file that isn't among the scanned sources reports which name wasn't found and how many files were scanned. "No changes needed" is now reserved for the case where the thing was found and is already in place.

## 0.1.121

### Added
- Analysis tasks (`cnavDsm`, `cnavCycles`, `cnavRings`, `cnavBalance`, `cnavStrength`, `cnavCohesion`, `cnavMetrics`, `cnavDead`, `cnavTestCoupling`, `cnavPackageDeps`, `cnavComplexity`, and the Maven equivalents) now keep a history of their runs and print what changed since the previous one, e.g. `Compared to previous run (2h ago, 2026-10-21 10:40): cycles 3 → 4 (+1)`, followed by the specific findings that appeared (`+ cycleEdge: web -> admin`) or went away (`− ...`), capped at 10 lines with "… and N more". Runs are stored per task in `<project>/.cnav/history/<task>.log`, outside `build/` so `clean` doesn't erase them; the folder gets its own `.gitignore` (`*`) the first time it is created, so the project's `.gitignore` is never touched — delete that file to commit the history. Each run stores a few counts the task already computes plus, where the task reports individual findings, an identifier per finding (cycle edges, ring/domain-service/port-bypass violations, test-coupling calls, dead members, balance/strength/cohesion verdicts), so a swap that leaves the count unchanged is still visible. Counts-only tasks: metrics, complexity, package-deps. The last 50 runs are kept per task and option set, and when a file passes 1 MB the oldest runs lose their item lists first (their counts and dates stay) and only then are old runs dropped. `--compare-with=<N|age>` diffs against an older run (`3` = three runs back, `7d`/`12h`/`2w` = the newest run at least that old) and `--trend=<window>` adds the value now, one window ago and two windows ago (`--trend=7d` → now, 7 days ago, 14 days ago, with dates and the overall change). Runs taken with different result-shaping options (scope, package filter, `--top`, ...) share a file but are never compared with each other, so `--scope=prod` is not diffed against `--scope=all`. A missing, corrupt or older-format file is silently replaced; history can never fail an analysis. Results that are empty are recorded too, so the run where the last cycle disappears reports `cycles 1 → 0 (-1)`, and the comparison prints before a `--fail-on-violation` failure. In `--format=json` it is a separate `---CNAV_COMPARE_BEGIN---`/`---CNAV_COMPARE_END---` block after the normal output, so parsers of the main block are unaffected. `--no-compare` (`-Dno-compare`) turns it all off and neither reads nor writes the history.

### Fixed
- `cnavFindCallers` and `cnavFindUsages` reported "no callers"/"no usages" for code called only from a constructor or static initializer, because the default `--filter-synthetic=true` treated `<init>`/`<clinit>` as generated noise even in the caller role. Those methods hold real code: property initializers, `init {}` blocks, `object` initializers, and the body of an anonymous `object : Foo { ... }` expression (compiled into `Outer$fn$1.<init>`). Reported from a real run on project-b, where a call from an anonymous object inside `SystemContext` was visible in the bytecode but missing from cnav's result. This is the same class of bug as the earlier `$lambda$` caller fix, which only covered `$lambda$` names. Constructors and static initializers are now kept when they are the caller, and still filtered when they are the callee, where there is nothing user-written to show. Workaround on older versions: `--filter-synthetic=false`.

## 0.1.120

### Changed
- Help output restructured around per-task documentation data. Every task now has a `TaskDoc` (details, when-to-use questions, result heuristics, JSON schema, caveats, related tasks) in `TaskDocs.kt`, and `cnavHelp`, `cnavAgentHelp`, its sections and the new per-task view are all projections of it, so a task documented once is documented everywhere and a missing schema or heuristic is a test failure instead of silent drift. Before this, 24 of 54 tasks had no JSON schema in the agent help and 11 were never mentioned outside the generated task table.
  - `cnavAgentHelp` is now three layers: `--section=install` is a short rules-and-pointer snippet for CLAUDE.md/AGENTS.md (no task reference); the default output is a guide of about a third the previous size (rules, which task answers which question, refactoring protocol, a one-line-per-task directory); `--task=<goal>` gives one task in full (parameters, examples, JSON schema, how to read results, caveats, related). New sections: `questions` (every when-to-use question with its command) and `skill` (a Claude Code / Cursor skill file generated from the same data; save as `.claude/skills/code-navigator/SKILL.md`). `interpretation` and `schemas` are generated and now cover every task that documents them.
  - Output is Markdown throughout (`#`/`##` headings) instead of `=== ===` banners with column padding, and Gradle and Maven renders are tested to differ only in command syntax. Several task and parameter descriptions that hard-coded Gradle spellings (`--fail-on-violation`, `cnavDead`) now name the parameter or goal neutrally.
  - `TaskDef.kind` (QUERY or MUTATION) replaces the overloaded use of `TaskCategory.SOURCE` to mean "refactoring command"; `TaskRegistry.REFACTORING_TASKS` is every MUTATION task. A read-only source scanner such as `cnavFindDeclaration` no longer needs an `intent` to exist.
  - `cnavHelp` is now a compact listing: one line per task with its description, one line with its options (optional ones in brackets), about 150 lines for the whole plugin. `cnavHelp --task=<goal>` prints the same full per-task view as the agent help.
  - The help tests are structural invariants (every task documented, every param in its own task's block, no dangling task names, layer size budgets, Gradle/Maven parity) instead of 150 assertions on wording.

### Added
- `cnavFindDeclaration` — search Kotlin declarations by pattern and get their exact source boundaries from the compiler's parser: start/end line and column, 0-based character offsets, the line the name sits on, and a signature so overloads can be told apart. Ranges cover the whole declaration (KDoc and annotations through the closing brace), so an agent can replace, extract or read a method or class without splitting on raw text. Same pattern semantics as the other `find-*` tasks (case-insensitive regex, camelCase-aware): an unqualified pattern matches the declaration name, a dotted one (`OrderService.place`, `com\.example\..*`) matches the full dotted name or source path. `--kind=class|function|property|typealias` narrows; `--scope` picks prod/test sources. Needs no compilation — it is a parse, not a resolve — and reuses the isolated PSI worker the refactoring tasks already run in. Kotlin sources only. Prompted by a user suggestion: "a Kotlin parser gives you clean method boundaries, so you don't have to split on raw text".

## 0.1.119

### Fixed
- `cnavConverge` ignored the project's `cnav-config.json` rings settings (composition roots, adapter and value-package overrides): it called the same `RingsOrchestrator` classifier as `cnavRings`, but with a default `RingsConfig()`. Violations a project had already corrected in config came back as ACT NOW/LATENT while `cnavRings` on the same build reported none. On the reporting project this produced six phantom ring violations, the top one labelled ACT NOW. Intersect mode now loads the project's rings config and passes the real source sets and scope, the same as `cnavRings`.
- `cnavFindUsages --field=<name>` no longer requires `--owner-class`. Kotlin compiles a top-level `val` onto a synthetic `<File>Kt` class, so you had to know which file declared the property, which is usually what you were trying to find out. With `--field` alone, every project class is searched as the owner (library classes are excluded, so a common name doesn't match every getter on the classpath). This was the one routine case where agents told never to grep reached for grep anyway.

## 0.1.118

### Changed (breaking)
- `--fail-on-violation` is now a real flag: pass `--fail-on-violation`, not `--fail-on-violation=true`. Gradle's `@Option` is either a boolean flag (bare, rejects a value) or value-taking — never both — so the bare form could not be added compatibly. **Any Gradle CI gate using `--fail-on-violation=true` must drop the `=true`**, on `cnavCycles`, `cnavRings`, `cnavAmbient`, `cnavTestCoupling` and `cnavTestAlignment`. Gradle's generated `--no-fail-on-violation` switches a `cnav-config.json` default back off (the param stays `ParamType.BOOLEAN` rather than `FLAG` precisely so that negation is not read as "on"), and an unset flag leaves a config default alone rather than overwriting it with `false`. Maven is unaffected: `-Dfail-on-violation` and `-Dfail-on-violation=true` both still work.
- `cnavRings` classifies a port implementation with the adapter it stands in for. Reported from the field as "cnav has no notion of a fake in `src/main`" — an in-memory or fallback implementation landed in the service tier while the implementation it stands in for sat in the adapter ring. The right reading is the opposite: cnav does not need a concept of a fake, it needs the two to agree, because a port implementation's ring follows the boundary it implements, not whether it happens to open a socket. The cause is the *absence* of dependencies, not problematic ones — every adapter rule keys on evidence of touching the outside, and an in-memory implementation trips none of them, so it fell through to "service tier", which is the wrong half of the asymmetry since it is not a service either. New `AdapterReason.PORT_IMPLEMENTATION`: when an interface has an implementor already classified as an adapter, its other implementors are classified with it, evidence naming the port. This reuses the definition of a port the ring ladder already has (`InversionRingDetector.portsImplementedBy`) rather than inventing one. Two guards against over-reach, each covered by a test verified to fail when the guard is removed: something outside the implementor set must depend on the interface (so a marker interface nobody programs to cannot drag its implementors outward), and value types are excluded outright (a domain interface *is* programmed to by every service, so the first guard alone would let one implementor that happens to name a framework type pull its siblings out of ring 0). **Ring membership can change** for projects with in-memory port implementations; an `expectedRingCount` pin may need updating. Reverses a previously-tested behaviour, deliberately.
- `cnavMoveSuggest` no longer counts edges into a nested package as pull away from the current package, and never proposes a parent or child package as a destination. On the reporting project, 7 of 22 suggestions proposed moving a class into its own child package — every service in `polls`, plus its port, told to move to `polls.model`, a layout cnav's own ring analysis endorses. "More edges to another package than to my own" is exactly what layering produces, and the advice did not converge: follow it and the child absorbs the services, re-run and a new majority-elsewhere class appears; its fixed point is one giant package.

### Added
- `cnavTestAlignment` — checks that every test sits with, and is named after, the class it tests. Infers each test's subject from the call graph (the production class it drives through the most *distinct* methods, which sees same-package calls that imports cannot) and cross-checks that against the `FooTest -> Foo` convention. Three violation kinds reported separately because they have different fixes: `package` (both signals agree on a subject in another package → `cnavMoveClass`), `name` (the test is named after a class in another package but drives something else → `cnavRenameClass`), `duplicate` (two test classes sharing a simple name — not a dependency fact at all, so no dependency metric can see it). Plus an advisory list, excluded from the CI gate, for tests named after a class that does not exist: a behaviour-named test is a legitimate convention and a genuinely misnamed one looks identical from here. `--exclude=<regex>` drops tests that legitimately span many classes (endpoint tests living with their feature slice, journey/E2E tests); `--fail-on-violation` / `--max-violations` make it a ratchetable gate.
  - Built because the field report that asked for it came with the strongest possible evidence: three genuine defects were found by hand, fixed, and **both `cnavMoveSuggest` and `cnavCycles` produced byte-identical output before and after** — no dependency metric registered either the defect or the repair.
  - Tuned after its first field run flagged 40 of 96 test classes, 11 of 15 checked being false positives. The name check now stays silent when the named subject sits in the test's own package (a test of extension functions necessarily drives the receiver type through more distinct methods than the facade under test, and asserting is calling), and fakes, mothers, builders and fixtures are excluded from subject ranking. Re-verified on the same project: 0 violations, with both injected probe defects still caught.
- `cnavRings` prints a "Why these are adapters" histogram: count per classification reason, with the top evidence types under each. On the reporting project 35 of 43 adapters shared one reason and 13 of those a single parameter type — visible only via a hand-written shell pipeline before this.
- `cnavMoveSuggest` marks `own=0` rows `absence-driven` in TEXT/LLM/JSON. Such a row has no same-package edges to divide by, so confidence rounds toward 1.00 and the weakest rows presented as the strongest — the interpretation line said so explicitly ("low own-edges = strong signal") and now says the output is advisory.

### Fixed
- The call-graph cache never evicted deleted classes, so a CI gate that fired could not be turned green again. `CacheFreshness` compared every `.class` file's mtime against the cache's, but a *deleted* class leaves no mtime behind — every survivor is still older, so the cache stayed "fresh" and kept serving classes that no longer existed. Adding classes invalidated correctly; removing them never did. A developer fixing a violation by deleting or renaming a class stayed red until `build/cnav` was wiped by hand. The freshness scan now includes directory mtimes, since removing an entry bumps its containing directory's. Affects every task that reads the call graph.
- `cnavPackageDeps --scope=prod` silently ignored `--scope`, reporting test-only source sets as production packages, while `cnavCycles`/`cnavRings` on the same build excluded them correctly. The task did narrow its class directories by scope, but then read `cnav/call-graph.cache` — which `cnavRank` and `cnavComplexity` write from a full-project scan, and which `CacheFreshness` only checks by timestamp. `cnavCycles`/`cnavRings` don't use that cache at all, which is exactly why the filter appeared to work there. Now goes through a shared `PackageDepsOrchestrator` (Gradle and Maven run the same pipeline) using a source-set-validating read and a scope-specific cache file. `cnavMetrics` and `cnavReport` had the same shape and are fixed the same way.
- The call-graph cache round-trip dropped `testAnnotatedClasses`, and `cnavTestCoupling --subject=tests` gates its entire check on it — so on any warm cache, i.e. every run after the first, that check quietly found nothing.
- `cnavDuplicates` output was half import blocks: 14 of 29 groups under `--scope=prod` were two files importing the same framework symbols. Not actionable, and it buried the real findings badly enough that a stale conclusion in the reporting project's own docs went unnoticed across re-runs, including a 93-token body duplicate that is now the top result. `package`/`import` declarations are dropped before tokenizing.
- `cnavMoveClass` printed `--- a//Users/...` / `+++ b//Users/...` — the same path on both sides, with a doubled separator — and said nothing about having moved the file, so a follow-up `git mv` was attempted on a file cnav had already moved. The unified diff now names the old path on `---` and the new on `+++` (git rename form) without doubling the separator, TEXT and LLM output carry a `file moved: <old> -> <new>` line, and imports that became same-package after the move are stripped (aliased and nested-class imports are kept, since they still bind a name).
- `cnavMoveSuggest` no longer proposes a library package as a destination (extension-function receiver gravity could point at one), and requires at least 2 edges to the winning package — every `--scope=test` suggestion on the reporting project came out `own=0 target=1 confidence=1.00`, one edge dividing into apparent certainty.
- `cnavMoveSuggest` no longer treats test classes as move subjects unless `--scope=test`: object mothers live in the subject's model package, so every test's gravity points at the data package regardless of what it tests. Three correctly-placed tests were flagged in the reported run while the one genuinely misplaced test did not appear at all.
- `cnavMoveSuggest` no longer suggests moving a supertype with no same-package edges. A port interface's references *are* its signature, so scoring it by where they land can only ever conclude "move me to whoever I name" — reported at `confidence=1.00, own=0`.
- `cnavHelp` labelled every parameter without a default `(required)`, so pure filters like `--exclude`, `--package`, `--detail`, `--domain` and `--exclude-annotated` were rendered as mandatory. Added `ParamDef.optional` and audited all default-less params; the genuinely required ones keep the label. `--max-violations` also described itself as "Max allowed *ring* violations" on every task sharing the string.

## 0.1.117

### Added
- `cnavAmbient` — detects domain (ring-0) classes reading ambient, nondeterministic input directly from the platform: the wall clock (`Instant.now()`, `System.currentTimeMillis()`), randomness (`UUID.randomUUID()`, `Math.random()`), the environment (`System.getenv()`), or the filesystem/network. Like `cnavTestCoupling --subject=adapters`, this is something true about the inside that no dependency edge reveals: the call is a *static* call on a type the file already imports for its own field declarations, not a constructor-injected dependency, so `cnavRings` and every other direction check see nothing. The class looks pure from the outside and is untestable without freezing global state. Reported with exact `file:line` from the bytecode line-number table.
  - The exemption is keyed on the method **descriptor**, not on arity: `LocalDate.now()` and `LocalDate.now(clock)` differ only in descriptor, so a check keyed on (owner, name) alone would flag precisely the projects that already inject a clock. A zone overload (`ZonedDateTime.now(APP_ZONE)` — the shape found in the field) is still reported: a zone changes *which* wall clock is read, not whether one is read.
  - Reads the project's own convention before judging: classes holding or receiving a `Clock` are counted, and when no class anywhere injects one, CLOCK findings are reported as advisory (a design choice the project has made everywhere) rather than as drift. RANDOM/ENV/IO findings stand on their own regardless.
  - Findings in default arguments and initializers (`val at: Instant = Instant.now()`) are listed separately — the most common hit and usually the cheapest fix.
  - Subjects default to ring 0 as `cnavRings` computes it, with `--domain=<regex>` for projects where no layered hexagon can be derived (reported explicitly rather than silently checking every class). `--categories=clock,random,env,io` narrows the check; `--detail`, `--exclude`, and the `--fail-on-violation`/`--max-violations` CI gate work as on the other structural checks.

### Fixed
- `cnavFindCallers` reported a bare `(no callers)` for Kotlin `inline` functions, which is a false statement about live code: the compiler copies an inline body into every call site, so no invoke instruction survives for bytecode analysis to find. Reported from the field with 15 real call sites showing as none. The danger was the workflow, not the wrong answer — cnav's own recommended agent snippet says never to cross-check references with grep, so an agent following it would read "(no callers)" as fact and delete working code. `cnavFindCallers` now flags inline functions and replaces the bare message with an explicit incompleteness warning (`--format=json` carries it as `"inline": true` / `"incompleteReason"`), shown whether or not callers were found, since any caller list for an inline function is incomplete rather than merely possibly-empty. `cnavDead` already handled inline functions via `InlineMethodDetector` while `cnavFindCallers` did not; both now read the same detector, so the two tasks can no longer disagree about which functions bytecode cannot answer for (the detector moved from `deadcode/` to `bytecode/` to make that shared use explicit). The agent-help "never grep" guidance now carves out inline functions and points at the warning, so the instruction no longer outruns what bytecode can answer.
## 0.1.116

### Added
- `cnavTestCoupling` generalizes the "Testing Through the Domain" check one layer over via a new `--subject=tests|adapters|both` parameter (default `tests`, unchanged behavior). `--subject=adapters` detects use-case orchestration hiding in a driving adapter — a route/controller (not a service-tier class) calling a port *write* method directly, meaning the orchestration that write implies (validate → mutate → persist → notify) has nowhere to live but the adapter itself. This closes a real blind spot: `cnavRings`/`cnavCycles`/`cnavBalance`/`cnavStrength` all measure *dependency direction*, and an adapter calling a port is exactly what hexagonal architecture permits — "zero violations" on those checks can still mean the application layer is hollow, because none of them measure whether the inside is doing any work. Only the *absence* of a service-tier class between the adapter and the port write reveals it, which is exactly what the new check looks for (reusing `cnavRings`' own adapter/service-tier classification). Read-side pass-through from a handler (`repository.get(id)` called straight from a route) is deliberately never flagged — flagging it would bury the real signal — via a name-heuristic write/read classifier (`add`/`update`/`delete`/`save`/`create`/`insert`/`remove`/`finalize`/`migrate`/`persist`/`publish`/`send`/`register`/`revoke`/`archive`/`schedule`/`cancel`/`set` prefixes), with `--write-methods`/`--read-methods` overrides for names the heuristic gets wrong. Gateable like `cnavRings`/`cnavCycles` via the existing `--fail-on-violation`/`--max-violations` parameters. Field-tested against project-a: reproduced an independent human/LLM code reviewer's top finding exactly (10 route-resident writes across two route files, matching the reviewer's manual `cnavFindUsages` count method-for-method), correctly excluded every read-side pass-through call, and correctly excluded every genuine service-tier caller of the same write methods — validated with a fresh, zero-context subagent that independently confirmed the healthy/unhealthy contrast against source.

### Fixed
- `cnav-config.json`'s `rings.valuePackages` only suppressed `SINK_WITH_EXTERNAL_CALLS` (a class calling a value library with no outgoing project calls) — it was never threaded into the `FRAMEWORK_SIGNATURE`/`FRAMEWORK_TYPE` checks, so a package declared pure only stopped one of the three rules from misclassifying it. Reported via field use on project-a: declaring `jakarta.validation.` a value package fixed classes that merely *called* it, but not `ValidationService` (which names a `jakarta.validation.Validator` in its own signature — `FRAMEWORK_SIGNATURE`) or `HtmlConstraints` (which references a `@NotBlank` annotation type internally — `FRAMEWORK_TYPE`), both of which had to be worked around with `notAdapters` instead. Bean-validation annotations are metadata, never I/O, regardless of which of the three rules would otherwise catch them — a package declared a value library is now exempt from all three uniformly, the same way the built-in `VALUE_LIBRARY_PACKAGES` list already was.
- `cnavMoveFile`/`cnavMoveClass --from-file`/`cnavMovePackage`/`cnavExecutePlan` under-reached on former same-package callers of a moved *top-level function or property* (and, in the batch/`cnavMovePackage` path, a moved *class* too): a same-package caller referencing the moved symbol unqualified had no import to rewrite before the move (none was needed), and the existing same-package-import-adding logic only ever tracked the moved class's own simple name (or, for a pure top-level file, the synthetic `FileNameKt` facade name a caller never actually references in source) — never the real function/property names a caller's code contains. The tool reported success with a plausible-looking file count while silently leaving the untouched caller's now-broken reference in the tree, only caught by the compiler afterward. This is the inverse of the earlier `cnavMoveClass --from-file` over-reach bug (that one rewrote too much off the wrong set; this one rewrote too little for the same underlying reason) — the fix in both cases is getting the *caller set* right, not the *import set*. Fixed across all three affected code paths (`moveClass`'s sibling-name handling, `moveKtFacade`, `moveMultiClassFile`) plus the batch/`CompositeRecipe` path (`runBatchedMoves`), which had the same gap independently and needed its own fix since its own attribution logic (which move a change belongs to) also only recognized files that already had the *old* import to rewrite — never a file gaining a brand-new one.
- `cnavFindCallers`' `--call-pattern` and `cnavFindUsages`' `--owner-class`/`--method` answer near-identical questions with different parameter shapes, and reaching for the wrong one on either task produced a bare "unknown option" error. Help text for both tasks now cross-references the other's actual parameter name.

## 0.1.115

### Changed (breaking)
- `cnavRings` now detects hexagonal rings from dependency inversions rather than topological depth. A ring
  boundary is a port (an interface owned by the inside, implemented by a class that does I/O), so the ring
  count is emergent. Code with no inversion reports a single ring and explains why.
- Violations are OUTWARD only. Two classes in the same ring are peers, not a violation.
- Composition roots are excluded from ring assignment entirely.
- `--mode` removed from `cnavRings` / `cnav:rings`; passing it fails with an explanation. Both former modes
  computed topological depth, not rings.
- `cnav-config.json`: `ringNames` and `hints` are rejected with a message. Use the new `rings` section
  (`expected`, `compositionRoots`, `adapters`, `notAdapters`). Directives are absolute, and a directive
  matching no class is reported rather than silently ignored.
- `cnavReport` and `cnavConverge` now report the same rings and violations as `cnavRings`.

### Added
- Adapter classification reports *why* a class is an adapter (`FRAMEWORK_SIGNATURE`, `FRAMEWORK_TYPE`,
  `SINK_WITH_EXTERNAL_CALLS`, `UNCALLED_ENTRY_POINT`, `CONFIGURED`), so a surprising classification is
  debuggable.
- A framework type named in a *signature* (supertype, field, parameter, return) is a stronger adapter
  signal than one touched only inside a method body, and is reported separately.
- `UNCALLED_ENTRY_POINT` now requires the class to be wired by a composition root. A class nothing
  references at all is no longer classified as an adapter — that is dead code, not a driving adapter.
- `rings.expected` pins the ring count and reports when detection disagrees.
- `--bootstrap-config` generates the new `rings` config section.
- Adapter classification carries *evidence* — the specific external type that triggered a `FRAMEWORK_SIGNATURE`/`FRAMEWORK_TYPE`/`SINK_WITH_EXTERNAL_CALLS`/`UNCALLED_ENTRY_POINT` finding (e.g. `[names a framework type in its signature — io.ktor.server.application.ApplicationCall]`) — printed in TEXT/LLM and as an `"evidence"` field in JSON. Lets a reader judge whether a classification is a real I/O signal or a cnav package-list gap without re-deriving it from bytecode. The violations section now includes a concrete, worked-example hint (using the run's own first evidenced violation, with copy-pasteable JSON) for both remediation paths: a `cnav-config.json` override (project-specific) or a source-level fix to `AdapterDetector.kt` (general-purpose library, benefits every project) — explicitly distinguishing "running against code-navigator's own source" from "running against any other project," since only one of those makes a source fix possible.
- `cnav-config.json`'s `rings` section gains `valuePackages`/`frameworkPackages` — project-local extensions to the built-in package-prefix lists used to classify adapters, for libraries too niche or too project-specific (an internal I/O client, a niche ID-generation library) to belong in cnav's built-in lists.
- `cnavRings` now detects a service/orchestration tier structurally, one boundary further in than adapters: any class with a direct dependency on a port or an adapter is service-tier, regardless of how deep in the call chain it sits. Two new checks are independent of ring number: **domain → service violations** (a domain class — neither adapter nor service-tier — must never depend on service-tier code; service can depend on domain, never the reverse) and **port bypass violations** (calling a concrete adapter directly instead of through the port it implements, when a port exists). Deliberately flat (a direct-edge test, not transitive closure) — a fully transitive definition would make the domain/service invariant unenforceable by construction, since anything depending on a service would itself become classified as service, silently erasing the violation. `cnav-config.json`'s `rings` section gains `serviceTier`/`notServiceTier` overrides (mirroring `adapters`/`notAdapters`) for the resulting judgment calls the flat definition can't make on its own (e.g. a generic retry-loop utility that takes a service-tier dependency as a parameter).
- A class and its own Kotlin file facade (`Foo`/`FooKt` — e.g. a private top-level logger initialized with `Foo::class.java` in the same file as `Foo`) are never reported as a ring violation, domain→service violation, or port bypass — this is a compiler artifact of one file, not a dependency between two classes.
- `cnavRings` now recognizes Spring Data JPA/Mongo/Elasticsearch/Redis repositories and Quarkus Panache repositories as ports even with zero compiled implementors — these frameworks generate the actual implementation via a runtime dynamic proxy, so a repository interface (`interface OwnerRepository extends JpaRepository<Owner, Integer>`) previously had no visible implementor and was itself misclassified as the adapter (it extends a real framework type), collapsing "port" and "adapter" into one class and hiding the inversion boundary entirely. A synthetic implementor (`<Interface>$GeneratedProxy`, always labeled as synthetic) now stands in for the proxy cnav can never see directly, so these repositories form a real, detectable boundary.
- Composition roots now carry evidence too — the specific adapter each one wires (`ApplicationKt (wires: OwnerRepositoryImpl)`), consistent with adapter evidence. `cnav-config.json`'s `rings` section gains `notCompositionRoots`, for the case where a class detected as a composition root is actually a framework entry point cnav hasn't learned to recognize as an adapter (a scheduled job, a message listener) — structurally indistinguishable from a true composition root ("nothing calls it, and it wires an adapter") without teaching cnav that specific framework's annotations.
- The violations hint now distinguishes two very different situations that previously looked identical: evidence that's a real external library (the existing `notAdapters`/`valuePackages`/`frameworkPackages` remediation options apply) versus evidence that's itself a *project* class — a much stronger signal of a structural classification bug (e.g. a project's own root package coincidentally colliding with a built-in framework prefix) rather than a per-project config decision. The hint now says so explicitly and points at filing an issue instead of suggesting a config override that cannot fix it.

### Fixed
- Field-tested `cnavRings` against Spring PetClinic (the official Spring Boot reference app): `CompositionRootDetector` didn't exclude classes already classified as adapters from composition-root candidacy — a class the framework invokes reflectively (e.g. a `@Controller` method routed by annotation, never called from within the project's own bytecode) looks structurally identical to a true composition root ("nothing calls it" + "it reaches an adapter"), so every controller was misclassified as an assembler and excluded from ring detection entirely. Also, `frameworkFindingFor`'s signature-type check didn't filter out project-internal classes before matching a framework prefix — harmless for most projects, but Spring PetClinic's own root package literally *is* `org.springframework.samples.petclinic`, so any class referencing another project class self-matched the bare `"org.springframework"` prefix, misclassifying ~20 of 30 classes as adapters. Also added `java.io.Serializable` (an exact, narrow exclusion, not a package prefix) to the non-adapter-signal list — a pure JDK marker interface with no I/O of its own, unlike `java.io.File`/`java.io.InputStream` which stay real signals. Together these fixes took Spring PetClinic from "0 adapters, no boundaries detected" to a correct, clean 2-ring hexagonal read with zero violations.
- Field-tested `cnavRings`' new adapter detection against a real Kotlin/Ktor codebase (project-a): `SINK_WITH_EXTERNAL_CALLS` was flagging pure value/DSL library usage as an I/O adapter signal — a class referencing `kotlinx.datetime`, `kotlinx.html`, or `kotlinx.serialization` types (dates, HTML tag builders, serialization annotations) with no other project calls was misclassified as an adapter, when these carry no I/O of their own. Also missing from the core-JDK stdlib exclusion list: `java.security.` (hashing/crypto) and `java.nio.charset.` (encoding) — both non-I/O, unlike `java.nio.file.` which is real filesystem I/O and correctly still counts. On project-a's production code this cut violation count from 68 to 15, with the remainder verified legitimate (JDBC/env config loading, `jakarta.validation`, real file resolution, a genuine 3rd-party QR library, serialization codecs).
- Field-tested further against a large SOAP-heavy service (JAXB/SOAP-heavy Kotlin/Ktor codebase): the bare `"javax."` prefix in `FRAMEWORK_PACKAGES` was too broad — it correctly covers real I/O/security signals (`javax.net.ssl`, `javax.xml.parsers`, `javax.security.auth`, `javax.sql`), but also misclassified `javax.xml.datatype.XMLGregorianCalendar` (JAXB's pure date value type, no I/O) as a framework signal, cascading into ~15 misclassified JAXB-generated SOAP value types. Fixed by making the value-library exclusion list a carve-out checked *before* any framework-prefix match, rather than trying to enumerate every legitimate `javax.*` sub-package (which risked silently losing real signals — verified against this exact codebase's actual usage before choosing this approach over a naive narrowing). Also added logging (`org.slf4j.`, `net.logstash.logback.`) to the non-adapter-signal list — logging is ubiquitous and treated as a reliable no-op for boundary-detection purposes, not an I/O signal, since almost every class in a codebase logs something. Violations dropped from 24 to 10 on this codebase across both fixes.
- Validated the evidence/hint output with fresh agents that had zero prior context on this work, specifically to check whether the tool's own output (not this changelog) is self-sufficient to act on. They independently found two more real false positives on the same large SOAP-heavy service: Micrometer's core measurement API (`io.micrometer.core.instrument.` — `Timer`/`Tag`/`Meter`/`MeterRegistry`; records in-memory only, the actual I/O happens in a separate concrete exporter package like `io.micrometer.prometheusmetrics`, which stays uncovered and still counts) and OpenTelemetry's instrumentation API (`io.opentelemetry.api.`, `io.opentelemetry.context.` — spans/scopes/baggage wrap a call for observability, they aren't the I/O itself; the real export lives in a separate `io.opentelemetry.exporter.*` package). Both added to the non-adapter-signal list. Violations dropped further from 10 to 5 on this codebase.
- Two remaining violation-evidence types found in that same round were investigated but confirmed *not* false positives after reading their actual usage: `com.fasterxml.jackson.databind.JsonNode` used as a plain data-class field (no I/O) and `org.apache.commons.pool2.impl.GenericObjectPoolConfig` used only to set pool-tuning properties (no I/O) — both are genuinely inert value/config types. Rather than a package-prefix carve-out (their containing packages have real adapter-relevant siblings — `ObjectMapper`, `GenericObjectPool`/`PooledObjectFactory`), added a new narrow, exact-match `EXACT_VALUE_TYPES` set (alongside the pre-existing `java.io.Serializable` entry, folded into the same set) so the siblings stay real signals.
- `SignatureTypeScanner` now also excludes **private** fields and methods, not just method bodies — a private helper's parameter/return type is never visible to callers of the class, so it carries the same weight as a type touched only inside a method body, not a real signature exposure. Found via a further blind-agent review: a private factory method inside a DI-assembler class's companion object (`private fun createOtpHttpClient(): HttpClient`) was contributing a `FRAMEWORK_SIGNATURE` finding to the *outer* class (Kotlin companion-object members fold onto the enclosing top-level class), even though nothing outside the class could ever see that type. (On this particular codebase the same class also has an unrelated genuine public signature exposure — `val objectMapper: ObjectMapper` — so its adapter classification didn't change; the fix is a general correctness improvement, verified via a new test-project fixture and full suite pass, not driven by a specific project's violation count.)
- Field-tested against a Java/Maven RealWorld/Conduit reference implementation (Spring MVC + Spring Data JPA + Spring Security): the same "annotation-only, no framework type in signature" blind spot already known from Spring PetClinic recurred here, this time affecting six real `@RestController` classes — their fields/parameters/return types were entirely project DTOs and services, so `SignatureTypeScanner` (which deliberately never visits annotations) had nothing to catch, and since nothing in the project's own bytecode calls a controller (the framework dispatches to it via reflection), each one looked structurally identical to a composition root instead of the driving adapter it actually is. Fixed with a new, independent, and deliberately narrow signal: a curated set of framework annotations that exist *specifically* to mark an HTTP/RPC entry point (`@RestController`, `@Controller`, JAX-RS/Quarkus `@Path`) now classify a class as an adapter directly (new `AdapterReason.FRAMEWORK_ENTRY_POINT_ANNOTATION`), checked before every other signal. Deliberately excludes generic stereotypes like `@Component`/`@Service`/`@Bean` — those mark ordinary DI beans, the overwhelming majority of which are domain/service code, not adapters (verified against a real counter-example on this same codebase: `AuthorizationConfig`, a `@Component` invoked only via Spring Security SpEL string expressions, correctly stays a harder, separate, out-of-scope case — no general annotation-based signal can catch string-based reflective dispatch). Took this codebase from 6 controllers misclassified as composition roots down to 2 genuine composition-root candidates, zero violations, a clean 2-ring read — validated end-to-end with a fresh, zero-context subagent per the established pattern.
- Field-tested against Quarkus RealWorld-style microservices (`quarkus-super-heroes`: JAX-RS, gRPC, MongoDB Panache, Kafka/Avro, MicroProfile Rest Client). Found and fixed a genuine conflict the new entry-point-annotation signal introduced: JAX-RS `@Path` marks a *server-side* resource as an adapter, but a MicroProfile Rest Client interface (the *client*-side counterpart, implemented by a runtime-generated proxy — the same pattern as a Spring Data repository) frequently carries the identical `@Path` annotation, describing an outbound call rather than an inbound one. Without a fix, such an interface was misclassified as the adapter itself instead of a port. Fixed by extending `ProxyPortDetector` (previously supertype-only, for Spring Data/Panache) to also recognize `@RegisterRestClient`-annotated interfaces with zero compiled implementors — the existing dedup between `ProxyPortDetector` and `AdapterDetector` findings in `RingGraphBuilder` resolves the conflict automatically, no change needed in `AdapterDetector` itself. On one microservice this took a previously flat "1 ring, no boundaries" read to a correct 2-ring hexagonal structure with a real inversion boundary.
- Same field test surfaced several more real classification gaps once the annotation/proxy fixes above were in place and re-tested: (1) `io.quarkus.logging.Log` and `org.jboss.logging.` matched the bare `"io.quarkus"`/generic framework prefixes instead of being excluded like `org.slf4j` — added to the logging exclusion list; this had been silently outranking the *real* reason a class was (or wasn't) an adapter, since a logging call is often the only body-level reference visible when the actual dependency is on a project-internal port interface. (2) `com.google.protobuf.` (protoc-generated message/descriptor infrastructure — `*OrBuilder` interfaces, the per-`.proto` `GeneratedFile` descriptor holder) and `org.apache.avro.` (Avro's generated-schema infrastructure — `SpecificRecordBase`/`SpecificRecordBuilderBase`, the per-class `BinaryMessageEncoder`/`Decoder` every generated record carries as static convenience fields) are both pure wire-format value/codec metadata with no I/O of their own — the real transport lives in a separate, uncovered package (`io.grpc.`/`io.quarkus.grpc.` for gRPC; the surrounding Kafka/messaging connector for Avro) — added to `VALUE_LIBRARY_PACKAGES`. (3) `jakarta.ws.rs.WebApplicationException`/`javax.ws.rs.WebApplicationException` (a pure exception/value type, inspected for its status code, not used to perform I/O), `jakarta.ws.rs.core.Response`/`javax.ws.rs.core.Response` (a value/builder object — closer to `JsonNode` than to `ObjectMapper`; the actual HTTP write happens later, inside the JAX-RS runtime), and `java.nio.ByteBuffer` (a pure in-memory byte container, no I/O of its own — real I/O happens via a separate `java.nio.channels.*` channel) added as exact-match value types. (4) Conversely, `io.smallrye.reactive.messaging.` (Quarkus/SmallRye's Kafka/AMQP `MutinyEmitter` — a class genuinely calling `send`/`sendAndForget` performs real outbound I/O) was *missing* from `FRAMEWORK_PACKAGES` entirely — a real service that publishes to Kafka was invisible to adapter classification until this was added. Deliberately left one residual, more ambiguous hop unfixed: the same Avro-generated class's `throws java.io.IOException` declaration still triggers classification — a checked-exception declaration is a much weaker "no I/O" signal than the previous fixes (many real I/O methods declare it too), so this is documented rather than excluded.

### Fixed: `cnavDead` false positive on companion-object `const val` holders

Classes that hold `const val` declarations inside a `companion object` (e.g. `class Foo { companion object { const val X = "x" } }`) were still flagged `HIGH` confidence dead code after the 0.1.113 fix, because `ConstValHolderDetector` only checked a class's own `KmClass.properties`, not its companion's. The companion class file (`Foo$Companion.class`) was detected correctly, but the outer class `Foo` — the one actually flagged dead — was not. Now when a companion class is detected as a const-val holder, the outer class is also registered as one.

### Fixed: `cnavMovePackage`/`cnavExecutePlan` JSON output produced invalid JSON when error messages contained backslashes or double quotes

The `formatJson` path in `ExecutePlanFormatter` used a hand-rolled replace of `"` only, missing `\`, `\n`, `\r`, and `\t`. Now uses the existing `escapeJson` helper consistently with all other JSON formatters.

## 0.1.114

### Fixed: `cnavMovePackage`/`cnavExecutePlan` silently swallowed per-class errors when total changes was zero

A step that failed with a real error (e.g. a sealed class with nested objects hitting the multi-class-file guard) produced zero changes, and the error was never rendered by `ExecutePlanFormatter` in any output format, nor checked by the bail-early "No changes needed" path in `cnavMovePackage`/`cnavExecutePlan` (both Gradle and Maven) — result: a genuine, actionable failure printed as an empty success. `ExecutePlanResult.allErrors` now collects step errors, all three formatters render them, and the early-return condition now checks for errors before declaring "no changes needed." Reported via field use in [project-c PR #1461](https://github.com/example-org/project-c/pull/1461).

## 0.1.113

### Fixed: `cnavDead` false positive on Kotlin `const val` holder objects

Classes/objects composed entirely of `const val` declarations (e.g. a `TemplateKeys` holder) were flagged `HIGH` confidence dead code, because Kotlin inlines `const val` references as literals at every call site and no bytecode edge survives back to the declaring class. `ConstValHolderDetector` (parses `@kotlin.Metadata`, same technique as the existing inline-method detector) now identifies these holders, and `ConfidenceScorer` downgrades them to `LOW` confidence instead of `HIGH` — still surfaced for review, no longer misrepresented as a confident deletion candidate. Reported in [#1](https://github.com/anderssv/code-navigator/issues/1).

### Changed: Gradle module discovery is automatic for analysis tasks

Code-navigator now resolves an `AnalysisWorkspace` before analysis: the invoked project/source subtree plus real transitive `project(...)` dependencies, with unrelated siblings excluded. The former `--multi-module` task option has been removed — module discovery is input infrastructure, not analysis configuration. Existing single-module builds remain one-node workspaces and keep their existing output. Multi-module DSM, Cycles, and Rings preserve module provenance in TEXT/LLM/JSON; other Gradle bytecode analyses consume the same workspace class directories automatically. A committed `test-project-multi/` fixture verifies `:service -> :shared` while excluding `:unrelated`.

## 0.1.112

### New: `cnavClassMetrics` — per-class cohesion and CK metrics

New task computing TCC/LCC cohesion (fraction of method pairs sharing field access) plus WMC (summed cyclomatic complexity), CBO (coupling between objects, signature-based), and DIT (superclass chain depth) per class. Verdict (HIGH/MEDIUM/LOW/MONOLITH) flags classes worth splitting. Filterable via `--min-methods`, `--min-tcc`, `--max-wmc`, `--max-cbo`.

### New: `cnavDsm --multi-module` aggregates across a project's real dependencies (Gradle only)

`cnavDsm` can now aggregate class directories across a multi-project Gradle build instead of seeing only the module it runs in. Inclusion follows the actual dependency graph, not project-tree proximity: the invoked project's own subtree is always included, real `project(...)` dependencies are walked in transitively, and unrelated sibling modules are excluded even if they happen to have the plugin applied. Output labels rows/columns with their originating module (`[:shared] api`) in TEXT/LLM, and adds a `packageModules` field in JSON.

### New: `cnav-config.json` `defaults` section

A `defaults` object in `cnav-config.json` lets a project commit shared task options instead of repeating them on every CLI invocation (`{"defaults": {"format": "llm", "scope": "prod"}}`). Works generically for any task/param — CLI options always take precedence, then `cnav-config.json`, then a task's own hardcoded default. Wired centrally for all Gradle tasks and individually across all ~48 Maven mojos.

### New: `cnavRings` real JSON output

`--format=json` on `cnavRings` now returns structured JSON (ring assignments, violations, mixed-ring packages, hints-applied flag, test-involvement) for both `--mode=package` and `--mode=emergent`, instead of the same prose text as `--format=text` wrapped in markers.

### Fix: `cnavHotspots` split a file's history across renames and never dropped deleted files

A renamed file's revision/churn history was split into two separate entries — one under the old path, one under the new — instead of being summed. Deleted files (including old rename names) stayed in the output indefinitely since nothing checked whether they still existed. Both fixed: renames (including transitive chains) are now merged into one entry, and files no longer present on disk are excluded.

### Fix: 13 Maven mojos ignored `--format` on their empty-result path

`AuthorAnalysisMojo`, `ChangedSinceMojo`, `ClassDetailMojo`, `CodeAgeMojo`, `ChurnMojo`, `ContextMojo`, `ComplexityMojo`, `DeadCodeMojo`, `FindInterfaceImplsMojo`, `HotspotsMojo`, `RankMojo`, `PackageDepsMojo`, `StringConstantMojo`, and `TypeHierarchyMojo` used a raw `println(...)` on the no-results path instead of `OutputWrapper.emptyResult(...)`, silently breaking `--format=json`/`--format=llm` (no `CNAV_BEGIN`/`CNAV_END` markers, non-JSON body) whenever the result set was empty. Gradle equivalents were already correct.

## 0.1.111

### New: `--fail-on-violation` CI gate for `cnavCycles` and `cnavRings`

Both tasks can now fail the build when violations exceed a threshold, so CI catches structural regressions instead of them drifting back in silently:

```bash
./gradlew cnavCycles --scope=prod --fail-on-violation=true --max-cycles=0
./gradlew cnavRings  --scope=prod --fail-on-violation=true --max-violations=0
```

Works for `cnavRings` in both `--mode=emergent` and `--mode=package`. Raise `--max-cycles`/`--max-violations` above 0 to allow a known baseline while blocking further regressions, then ratchet the threshold down as violations are fixed. Gradle throws `GradleException`, Maven throws `MojoFailureException`, after printing the normal output.

### New: `cnavMoveSuggest` supports `--plan-file` what-if simulation

Run `cnavMoveSuggest`, write the suggested move to a `plan.json`, then re-run with `--plan-file=plan.json` to see the updated suggestion list before executing — the same iterate-then-execute workflow already available on `cnavCycles`/`cnavRings`/`cnavDsm`/`cnavSimulateMove`/`cnavMetrics`/`cnavBalance`.

### Fix: Maven `--plan-file` was a silent no-op on `cnavCycles`, `cnavRings`, `cnavDsm`, and `cnavMetrics`

These Maven goals accepted `--plan-file` on the CLI but never applied the mutation to the extracted dependency graph, so the flag did nothing. Gradle's equivalents already worked correctly. Fixed by routing both build tools through shared core orchestrators (`CyclesOrchestrator`, `DsmOrchestrator`, `RingsOrchestrator`, `MetricsOrchestrator`, plus `VolatilityOrchestrator`/`CouplingOrchestrator`/`TypeAffinityOrchestrator` for parity), which also closed two more Maven-only gaps found along the way: `cnavTypeAffinity` wasn't reporting skipped files, and `cnavCoupling`'s empty-result message ignored `--format`.

## 0.1.110

### New: `cnavDead` respects `@Suppress("unused")` by default

Findings annotated with `@Suppress("unused")` are now excluded from dead-code output by default, making results immediately actionable without manual exclusion lists. Use `--include-suppressed` to opt out and see everything.

## 0.1.109

### Fix: `cnavMoveSuggest` no longer misplaces extension functions on external types

Kotlin extension functions on external receiver types (Ktor, Spring, JDBC, etc.) compiled to `*Kt` facade classes were falsely suggested for moving toward the domain types they produce, because bytecode analysis only saw the outbound edges to domain, not the receiver that anchors the class architecturally.

Two rules now applied:

**Rule 1 — receiver type gravity.** The receiver type of each extension function counts as a weighted dependency edge (weight 3, matching structural supertypes). `fun JWTPrincipal.toAppPrincipal()` now contributes a gravitational pull toward the `jwt/` package that contains it.

**Rule 2 — external-receiver suppression.** Kt facades whose *all* receiver types are external to the project are suppressed from move suggestions entirely. An extension on a framework type is adapter glue by definition — it belongs co-located with that framework boundary, not moved toward the domain types it produces. Facades with mixed receivers (some internal, some external) are not suppressed.

## 0.1.108

### Fix: `cnavMoveFile` incorrectly rewrote imports of receiver types in extension functions

`TOP_LEVEL_FUN_PATTERN` captured the receiver type name (e.g. `AppDependencies`) instead of the function name (`createTest`) for extension functions like `fun AppDependencies.Companion.createTest(...)`. This caused import rewrites of the receiver type in unrelated production files.

### Fix: `cnavBalance` distance is now ring separation, not package-name nesting

Distance was lexical package-name tree hops, producing false `DANGER` verdicts on deeply-nested package-by-feature layouts (`ktor.routes.v1.payments → services` scored distance=5). Distance is now the number of architectural rings an edge crosses (from `RingDetector`), so co-located features at the same ring score 0. Composition roots (DI/wiring packages) are never flagged `DANGER`.

### Fix: `cnavRings` composition-root violations — also suppress edges targeting roots

Previously only edges *sourced from* composition roots were suppressed. Edges whose *target* is a composition root are now also excluded — nothing should be penalized for being depended-on by wiring code.

### Fix: Staleness warning no longer fires on regenerated sources under `build/`

The "newest source file" scan now prunes `build/`, `target/`, `out/`, and `generated` subdirectories, so a regenerated `.kt` file under a build output directory no longer triggers a false stale-class warning.

### New: `cnavRings` defaults to emergent mode

`--mode=emergent` (class-level) is now the default. Package mode is still available with `--mode=package` and prints a notice framing it as a cross-feature independence check rather than a per-package layer label.

### New: `cnavRings` ring size counts and interpretive notes

- Package mode now shows per-ring package counts (`Ring N (label): M packages`), matching emergent's `Ring N (label): M classes`.
- Both modes emit a `## Notes` section with factual observations (high ring count, outsized outer ring, dominant outer ring). Observations appear in all formats; action recommendations appear in LLM output only.

### New: `cnavDead --min-confidence`

Filter dead-code findings by confidence level: `--min-confidence=high|medium|low` (default `low`, show all). Useful for getting only the HIGH-confidence actionable set in one call.

### New: `cnavCoupling` marks stale paths `[stale]`

Pairs whose file path no longer exists on disk (rename/delete noise from `git --all` history) are marked `[stale]` in TEXT/LLM output and `"stale":true` in JSON.

### New: Test-involvement line for `cnavCycles` and `cnavRings`

When run without `--scope`, output now appends `test-involvement: N of M … involve test sources. Re-run with --scope=prod for production-only architecture signal.`

### New: Deprecated `-P` alias note in agent/config help

`cnavAgentHelp` and `cnavConfigHelp` now note that `-Pllm=true` / `-Pprod-only=true` are deprecated aliases of `--format=llm` / `--scope=prod`.

## 0.1.107

### Fix: `cnavRings` package mode now applies `cnav-config.json`

Package mode (`--mode=package`, the default) now loads `cnav-config.json` and applies `ringNames` so ring labels match emergent mode. When the config is found, the output includes a notice: `(cnav-config.json loaded — ring names applied)`.

### Fix: Warning when `ringNames` count doesn't cover all detected rings

Both package and emergent mode now warn when the configured `ringNames` list is shorter than the number of detected rings, e.g.:

```
Warning: ringNames covers 4 rings but rings up to 11 were detected — rings 4–11 will use default names.
```

### Improvement: `--bootstrap-config` output and footer mention `overrides`

The bootstrap config header comment now shows an `overrides` example for pinning specific classes by FQCN. The emergent mode footer clarifies when to use `hints` (glob patterns) vs `overrides` (specific FQCNs).

## 0.1.106

### New: `cnav-config.json` ring hints

Configure ring classification overrides via `cnav-config.json` in the project root. Use glob patterns or fully-qualified class names to pin specific classes/clusters to a minimum ring. Useful when heuristics misclassify known infrastructure patterns.

```
./gradlew cnavRings --mode=emergent                                       # auto-discovers cnav-config.json
./gradlew cnavRings --mode=emergent --bootstrap-config                    # scan ring 0, emit starting config
```

Self-documenting output: when hints are active, LLM output appends a tip to write the config after reviewing results.

### New: `cnavMoveClass --from-file`

`cnavMoveClass` now detects multi-class files early and returns an error listing unrequested sibling classes, instead of silently moving the entire file. Specify `--from-file` to move the entire file (delegates to `MoveFileRewriter`).

```
./gradlew cnavMoveClass --class=com.example.Foo --from-file=src/main/kotlin/com/example/Foo.kt --to-package=com.example.newpkg
```

### New: Structural supertype gravity in `cnavMoveSuggest`

Classes that implement/extend types in another package now receive additional dependency gravity (weight 3) in move-suggest, bypassing the ubiquitous-type filter. Fixes a blind spot where fakes/tests implementing domain interfaces were invisible to co-location suggestions.

## 0.1.105

### New: `cnavMovePackage` task

Batch-move all classes in a package to a different package, updating all references. Scans the project for classes in the source package and applies `move-class` to each.

```
./gradlew cnavMovePackage --from-package=com.example.oldpkg --to-package=com.example.newpkg --preview
./gradlew cnavMovePackage --from-package=com.example.oldpkg --to-package=com.example.newpkg
```

### New: Refactoring result LLM hints

After successful refactoring operations, the LLM output now includes task-specific follow-up suggestions. For example, after `cnavMoveClass`, the LLM output suggests running `cnavPackageDeps`, `cnavRings`, and `cnavCycles` to verify structural improvement. Rename/delete/change-signature operations suggest `cnavFindUsages` for verification.

### Feedback section in help output

Both `cnavHelp` and `cnavAgentHelp` now include a feedback section at the end with the LLM feedback prompt and contact info (cnav@mikill.no, GitHub issues).

## 0.1.104

### New: `--plan-file` parameter for simulation

All structural analysis tasks (DSM, Cycles, Rings, SimulateMove, Metrics, Balance) now accept `--plan-file=path.json` to simulate moves before executing them. The plan mutates the dependency graph so you can preview the effect of refactoring.

```
./gradlew cnavRings --mode=emergent --plan-file=plan.json
./gradlew cnavDsm --plan-file=plan.json
```

Plan format: `[{"action":"move","type":"com.example.api.Dto","to":"com.example.service"}]`

### New: `cnavExecutePlan` task

Executes a plan file, performing actual file moves with import rewriting. Resolves class names to FQCNs upfront via compiled class index. Supports `--preview` for dry-run.

```
./gradlew cnavExecutePlan --plan-file=plan.json --preview
./gradlew cnavExecutePlan --plan-file=plan.json
```

### Fix: `cnavRings --mode=emergent --plan-file` now correctly updates class universe

Previously, plan simulation in emergent ring detection only mutated dependency edges but not the project class set, causing moved classes to be treated as external. Now both edges and the class universe are updated consistently.

## 0.1.103

### New: `cnavSimulateMove` task

Predicts the cycle impact of moving a class to a different package without modifying code. Shows cycles removed and added by the simulated move.

```
./gradlew cnavSimulateMove --type=Cache --to-package=com.example.shared --scope=prod
```

### New: Cycle break analysis

`cnavCycles` now shows edge weights (reference counts) and identifies the weakest links to break:

```
⚡ Weakest links to break:
  cache -> config (1 ref)
  ra -> cache (2 refs)
```

### New: Emergent ring detection

`cnavRings --mode=emergent` classifies classes by import shape (framework imports = adapter, SCC collapse for cycles, longest-path for layering). Shows mixed-ring package summaries.

## 0.1.102

### New: `cnavTypeAffinity` task

Analyzes which package a type "belongs to" based on usage patterns. Helps identify misplaced classes that are used more heavily by another package than their own.

### Per-task help on refactoring errors

All 7 Gradle refactoring tasks and 5 Maven mojos now show usage hints and examples when required parameters are missing. Previously they showed a bare error message.

### Bug fixes

- **cnavDead**: Fixed false positive on `*Kt` facade classes (companion object holders)
- **cnavMoveFile**: Fixed missing output (was not printing the result)
- **cnavRenameProperty**: Fixed inconsistent property resolution

### Internal

- Migrated 12 test files from synthetic bytecode to test-project
- Removed project-specific names from test fixtures and docs
- Fixed SafeDeleteConfig and ChangeSignatureConfig to use `parseRequiredFrom` (consistent error handling)

## 0.1.100

### ⚠️ Breaking change: `--llm` removed, use `--format=llm`

The `--llm` flag has been removed. Use `--format=llm` instead (Gradle: `--format=llm`, Maven: `-Dformat=llm`).

Before: `./gradlew cnavDead --llm`
After:  `./gradlew cnavDead --format=llm`

### Internal cleanup

- **Removed:** `--llm` option from all Gradle tasks and `-Dllm` from Maven mojos
- **Refactored:** `OutputWrapper.formatAndWrap` now takes a single `(OutputFormat) -> String` lambda instead of three named lambdas (`text`, `json`, `llm`)
- **Added:** Feedback section to README

## 0.1.99

### ⚠️ Breaking change: Gradle parameter syntax

**Gradle tasks now use `--option=value` syntax instead of `-Pkey=value`.**

Before: `./gradlew cnavDead -Pfilter=Service -Pformat=llm`
After:  `./gradlew cnavDead --filter=Service --format=llm`

Maven is unchanged (`-Dkey=value`).

If you pass the old `-P` syntax, you'll get a clear error message showing the new syntax. Run `./gradlew help --task <taskName>` to see all available options for any task.

**Migration for agents**: Run `cnavAgentHelp --section=install` and update your AGENTS.md/CLAUDE.md with the new instructions.

### Other changes

- **New:** `CodeNavigatorTask` base class provides shared `--format` option to all tasks
- **New:** Legacy `-P` property detection — passing old-style properties shows a migration guide with the correct `--option` syntax
- **Improved:** `./gradlew help --task cnavDead` now lists all available options (powered by Gradle's native `@Option` support)
- **Improved:** Unknown options are rejected by Gradle with "Unknown command-line option" error

## 0.1.98

- **Fixed:** `cnavChangeSignature` now finds methods in `object` declarations (not just `class`), fixing lookup failures for suspend functions and other methods in objects/companions.
- **Fixed:** `cnavMoveFile` no longer throws `ClassNotFoundException` for `KotlinParser` — the OpenRewrite classpath was not wired to the worker task.
- **New:** Unknown parameter detection — passing an unrecognized `-P` property (not known to any cnav task) now produces an error with the correct usage hint, helping catch typos.
- **Improved:** `cnavChangeSignature` also checks companion objects when the method isn't found directly on the class.

## 0.1.97

- **Removed:** `cnavLayerCheck` — superseded by `cnavRings` which auto-detects hexagonal architecture rings without configuration.
- **Improved:** Refactoring task lists in `cnavAgentHelp` are now generated from `TaskRegistry` metadata, preventing documentation drift when tasks are added or removed.
- **Internal:** Added `intent`/`intentDetail` fields to `TaskDef` for SOURCE-category tasks. New tests enforce that all SOURCE tasks have metadata, appear in help text, and that all task names referenced in agent help actually exist in the registry.

## 0.1.96

- **New:** `cnavChangeSignature` — change method signature: add, remove, or reorder parameters. Rewrites declaration and all positional call sites. Named arguments are preserved. New parameters require defaults for existing call sites (inserted as positional args, not Kotlin default values).
- **Internal:** PSI-based rewriting in classloader-isolated worker; supports preview mode.

## 0.1.95

- **New:** `cnavSafeDelete` — deletes a class or method only if it has no usages, verified via bytecode analysis. Refuses deletion and reports usage sites when references exist. Supports preview mode.
- **Internal:** PSI-based deletion in classloader-isolated worker; usage scanning via ASM `UsageScanner`.

## 0.1.94

- **New:** `cnavRenameParam` migrated from OpenRewrite to PSI-based refactoring. Handles parameter declaration, body references, named arguments at call sites (including self-calls within the same class), and cascade detection.
- **New:** `cnavRenameProperty` migrated from OpenRewrite to PSI-based refactoring. Handles val/var constructor declaration, property access sites, named arguments at constructor and copy() call sites.
- **New:** `cnavRenameMethod` multi-language support — `LanguageRenameRewriter` interface with `KotlinRenameMethodRewriter` and `JavaRenameMethodRewriter`, orchestrated by `RenameMethodEditor` which dispatches by file extension.
- **New:** ADR-0009 documenting refactoring technology preference order (PSI > OpenRewrite > regex).
- **Docs:** README now notes that refactoring operations use heuristics when full type resolution is unavailable.
- **Internal:** Removed OpenRewrite dependency from rename-param and rename-property code paths. OpenRewrite retained for move-class (`ChangeType` recipe) where type-resolved import rewriting is needed.

## 0.1.93

- **New:** `cnavRenameMethod` migrated from OpenRewrite to PSI-based refactoring. Two-phase architecture: ASM bytecode scanning finds call-site files and implementors (Phase 1), then PSI edits at those locations in isolated classloader (Phase 2).
- **Improved:** `cnavRenameMethod` now finds cross-package call sites where the target class is injected without explicit imports (e.g., dependency injection). Previously missed by import-only heuristics.
- **Performance:** `cnavRenameMethod` reduced from 16s cold / 7s warm (OpenRewrite) to ~2s total (PSI + bytecode guidance) on a 140-file project.
- **New:** `RenameLocationFinder` — ASM-based scanner that identifies call-site source files and interface implementors from compiled bytecode, including lambda classes.
- **Fixed:** Maven build compatibility — upgraded `kotlin-compiler-embeddable` to 2.2.0 to match `rewrite-kotlin` dependency.
- **Internal:** Added 8 ADRs documenting architectural decisions (PSI migration, classloader isolation, bytecode analysis, etc.).
- **Docs:** Added Acknowledgements section crediting Audun Fauchald Strand's [martin](https://github.com/audunstrand/martin) as architectural inspiration.

## 0.1.89

- **New:** `cnavSuggestStructure` — groups misplaced classes by target package, showing structural reorganization opportunities and computing a drift score (% of classes clustering outside their package).
- **New:** `cnavMoveFile` — moves a Kotlin source file to a new package by relative path (`-Pfrom-file=<path> -Pto-package=<pkg>`), updating all class and top-level declaration references in consumers. Handles multi-class files, Kt facade files, and mixed declarations.
- **Improved:** `cnavMoveClass` now handles classes living in files not named after them (e.g., secondary classes in multi-class files). Falls back to content-based search when filename doesn't match class name. When the file has multiple classes, all are moved together as a unit.
- **Improved:** `cnavMoveClass` now warns when the target file already exists, suggesting manual merge instead of silently overwriting.
- **Fixed:** `cnavMoveClass` — consumer imports of top-level declarations (val/fun) co-located with a named class are now updated when moving the class.
- **Internal:** Fixed build warnings (Kotlin 2.2.0 in test-project, toolchain repositories, duplicate Maven source roots).

## 0.1.88

- **Improved:** Refactoring tasks (rename-method, rename-property, rename-param, move-class) now show full unified diff in LLM format output instead of one-line change summaries.
- **New:** `format=diff` — raw unified diff output (no markers, no headers) for refactoring tasks. Without `-Ppreview`, changes are applied AND the diff is returned so the agent knows the file state without re-reading.

## 0.1.87

- **New:** `cnavAgentHelp -Ptopic=<name>` — philosophy-specific guidance for AI agents. Topics: `hexagonal` (rings, layer-check, strength, cycles), `tttd` (test-coupling violations), `fakes` (missing fakes, mock replacement), `manual-di` (framework DI migration). Each topic covers philosophy, supporting tasks, result interpretation, and fix actions.

## 0.1.86

- **New:** `cnavReport` — consolidated codebase health report running metrics, cycles, rings, move-suggest, cohesion, and dead code in a single pass. Produces a sectioned overview for quick assessment.
- **Improved:** `cnavRings` now supports `-Pscope=prod` to exclude test edges from ring detection (previously only `cnavCycles` supported scope filtering).

## 0.1.85

- **Improved:** `cnavTestCoupling` — major noise reduction. Adapter tests auto-detected behaviorally (primary callee is port implementor or port interface with 3+ calls) and suppressed from output. Constructor calls (`<init>`) excluded. Inner-class coroutine lambdas aggregated to outer class. Test class detection uses `@Test` annotations instead of name suffixes (excludes fakes, utilities, extensions). Added confidence score, `-Pexclude` parameter, and `-Pdetail=true` mode showing per-call breakdown.
- **Internal:** Moved 10 test classes to matching packages (formatting, registry, navigation.cache, navigation.relations.callgraph). Breaks the formatting↔relations prod cycle.

## 0.1.84

- **New:** `cnavTestCoupling` — detects tests that bypass domain services by calling port interface methods directly (Testing Through the Domain violations). Reports per-class verdict: DOMAIN_ORIENTED, MIXED, or DATA_ORIENTED. Distinguishes interface methods from fake-only methods. Use `-Pports=".*Repository|.*Client"` to specify port interfaces.
- **New:** `TaskGuidance` mechanism — structured context output (purpose, parameter guidance, interpretation) included in LLM format output. Helps AI agents understand what parameters to use and how to interpret results.

## 0.1.83

- **New:** `cnavRings` — auto-detects hexagonal architecture rings from bytecode dependencies. No config file needed. Reports ring assignments and peer violations (same-ring packages depending on each other).
- **Improved:** All LLM formatter output now includes an interpretation section explaining what the results mean and how to act on them.
- **Improved:** Shared logic consolidation — `TarjanSCC`, `BalanceOrchestrator`, `PackageHealthExtractor` extracted to reduce duplication.
- **Fixed:** `cnavMoveClass` now adds imports for former same-package classes when moving a file to a different package. Previously, unqualified references to sibling classes were left broken.

## 0.1.82

- **Improved:** `cnavMoveSuggest` callers-based confidence — incoming edges from same-package siblings reduce confidence score. A class with many callers from its own package is less likely to be misplaced.
- **Improved:** `cnavMoveSuggest` feature-slice awareness — classes that share an in-package dependency with a sibling are recognized as cohesive feature slices and suppressed from suggestions.

## 0.1.81

- **Improved:** `cnavMoveSuggest` now suppresses composition roots (DI containers, wiring classes matching `*Context`, `*Module`, `*Application*`, `*Wiring*`, `*Dependencies*`, or classes with edges to 5+ distinct packages) and driving adapters (`*Routes*`, `*Controller*`, `*Endpoint*`, `*Handler*`) from suggestions since these naturally depend on many packages by design.
- **Improved:** Install section updated with explicit anti-explore directive and upgrade prompt in README.

## 0.1.80

- **Fixed:** `cnavMoveClass` no longer rewrites imports of sibling classes in the same package when moving a Kt facade. Only imports belonging to the moved file (declared classes + top-level functions/properties) are rewritten.
- **Fixed:** `cnavTypeHierarchy` now resolves full supertype/interface chains through classpath JARs. Library types (e.g., `JpaRepository → Repository`) are resolved when `project-only=false`.
- **Fixed:** `cnavStrength` with `include-external=true` now lazily resolves external library classes from runtime classpath JARs, eliminating most `unknown` classifications. External types are properly classified as CONTRACT/MODEL/FUNCTIONAL.
- **Improved:** `cnavFindCallers` adds a UX hint when the search pattern matches only the class-name portion of multiple methods in the same class, suggesting `cnavFindUsages -Ptype=` instead.

## 0.1.79

- **New:** `cnavCohesion` — package cohesion scoring. Measures the ratio of internal class dependencies to total outgoing dependencies per package. Includes class count, verdict (COHESIVE/REVIEW/THIN_LAYER), min-edges threshold, and per-class detail mode.
- **New:** `cnavMoveSuggest` — suggests misplaced classes based on dependency gravity. Identifies classes with more outgoing edges to another package than their own and suggests where to move them. Filters ubiquitous types via `max-fan-in` parameter.
- **New:** `cnavAgentHelp -Psection=getting-started` — hexagonal architecture guidance. Step-by-step guide for assessing and improving codebase structure toward ports & adapters.
- **Improved:** `DsmDependencyExtractor` supports `includeSamePackage` parameter for intra-package dependency analysis.
- **Improved:** README and help text now position code-navigator as opinionated about hexagonal architecture.

## 0.1.78

- **New:** `cnavWhyDepends` — explains why one package depends on another at class level, showing which classes in the source package reference which classes in the target package.
- **Improved:** Extracted `FindUsagesOrchestrator` — shared find-usages logic (type resolution, interface expansion, scanning, filtering, collapsing) moved from Gradle task and Maven mojo into core, eliminating ~90 lines of duplication.
- **Improved:** Restructured navigation packages — split `core/` into `types/`, `bytecode/`, `cache/`; moved callgraph/hierarchy/interfaces under `relations/`.
- **Fixed:** Broke `formatting ↔ navigation.dsm` cycle by extracting `DsmOutputFormatter`.
- **Fixed:** Skip recommendation annotations on non-source files in coupling and hotspot output.
- **Fixed:** Dead code count mismatch between `cnavMetrics` and `cnavDead`; added `@RestControllerAdvice` as Spring entry point; retired `OVER_ENGINEERED` verdict.
- **Fixed:** Made `packageFilter` nullable instead of using `PackageName("")` as magic empty value.

## 0.1.77

- **New:** Stale class file detection — all bytecode-based tasks now compare source and class file timestamps. Warns when source is newer than compiled classes. Errors with clear message when no class files exist.
- **Changed:** Gradle tasks no longer force compilation via `dependsOn("classes")`. If compilation is broken mid-refactoring, cnav runs against the last successful build with a staleness warning.
- **New:** `cnavAgentHelp -Psection=refactor` — intent-based task lookup for refactoring workflows. Groups tasks by: move/rename, explore before refactoring, find targets, and verify after.
- **Improved:** Extracted `ConfidenceScorer` from `DeadCodeFinder` — confidence scoring rules are now independently testable.
- **Improved:** Introduced `DeadCodeQuery` data class to bundle `DeadCodeFinder.find()` parameters (previously 21 positional parameters).
- **Improved:** Extracted `StrengthOrchestrator` and `DistanceOrchestrator` — shared analysis logic moved from Gradle tasks and Maven mojos into core.

## 0.1.76

- **Fixed:** `type-hierarchy` now always shows direct supertypes including library types (e.g., `JpaRepository`). Previously `projectOnly=true` (the default) hid all non-project supertypes, making the command near-useless for classes extending framework types. Recursion still stops at library type boundaries.
- **Fixed:** Call graph cache invalidation when source set tags don't match. A non-tagged `getOrBuild` call (from `metrics`, `package-deps`, etc.) could write the cache with all classes tagged as `MAIN`. Subsequent `getOrBuildTagged` calls (from `find-callers`, `find-usages`, etc.) would read the stale cache and misclassify test classes as `[prod]`.
- **Changed:** `cnavDead` now defaults to `scope=prod` instead of `scope=all`. Test classes are excluded by default since test runners discover them via annotations, not bytecode calls. Output includes a notice: "Test classes excluded. Use scope=all to include test classes."
- **Improved:** Documentation clarifies that `find-callers` and `find-callees` produce full recursive call hierarchies, not just direct callers/callees.

## 0.1.75

- **Fixed:** `cnavFindSymbol`, `cnavListClasses`, `cnavClassDetail`, and `cnavDeadCode` crashed with `Artifact 'task ':jar'' not found in runtimeClasspath` on projects that have a `jar` task. Property reading now uses CLI `-P` properties exclusively instead of `Project.findProperty()`, which incorrectly picked up Gradle-internal project properties (like task references).

## 0.1.74

- **Improved:** `cnavFindUsages` pipeline refactored to Match→Enrich→Scan. Patterns are now resolved against `ClassIndexCache` before scanning, replacing per-class-file regex matching with O(1) set lookups. Interface detection and implementor expansion happen in a dedicated enrich phase before the single scan pass.
- **Improved:** Self-reference filtering — usages where the caller class is the same as the target are excluded from output, reducing noise for data classes and delegation patterns.
- **Improved:** Coroutine continuation references (`$<get-...>` accessors, `invokeSuspend` delegating to same-class methods) are collapsed to keep output focused on real call sites.
- **Improved:** Disambiguation hint — when a short-name pattern matches multiple classes, the output includes a hint showing all matched FQNs so agents can narrow the query.
- **Improved:** Interface-first sorting — `[impl]` lines now appear before `[ref]` lines in output for better scanability.
- **Fixed:** `targetOwner` in field/method-signature type references now correctly reflects the matched type instead of the caller class or raw regex pattern.

## 0.1.73

- **New:** `cnavFindUsages` now collapses bytecode noise by default. Constructor patterns (`new` + `<init>` + `checkcast`) are merged into a single `instantiation` entry. Lambda caller classes (e.g., `Service$getCurrentStatus$2$deferred$1`) collapse to their enclosing class (`Service`). Multiple reference kinds from the same caller/target pair merge into one line with combined kind tags (e.g., `instantiation,method-call`). The flat output format is preserved — each line is self-contained with file name and scope tag. Use `-Praw=true` to get the previous bytecode-level output.
- **New:** Smart usages — when `cnavFindUsages -Ptype=X` targets an interface, the output now auto-includes `[impl]` lines listing all implementors alongside the `[ref]` usage lines. Add `-Pinclude-impls` to also search usages of each implementor class, merging results into the same output.

## 0.1.72

- **Improved:** `cnavAgentHelp` now surfaces refactoring tasks by intent. The compact output has a new "Common Refactoring Tasks" section listing `cnavMoveClass`, `cnavRenameMethod`, `cnavRenameProperty`, `cnavRenameParam` as the answer to "I want to move/rename X" rather than requiring agents to find them in a parameter table. The `install` section (recommended paste target for project AGENTS.md files) now names write commands first and warns against manually editing imports after a refactor.
- **Improved:** Both the `install` and compact `cnavAgentHelp` outputs now use prohibition framing (NEVER/ALWAYS) instead of suggestion framing (IMPORTANT/Always) for grep vs. cnav tool routing. This is the single highest-leverage change for preventing agents from defaulting to grep for code references.

## 0.1.71

- **New:** `cnavFindUsages` summary mode — add `-Pgroup-by=file` to collapse results to one line per source file with a reference count, instead of listing every individual bytecode reference. Supported in all output formats: TEXT (`Caller.kt (3 references)`), JSON (`[{"sourceFile":"Caller.kt","referenceCount":3}]`), and LLM (`Caller.kt 3`). Useful for data-class-heavy types where the default output produces 40+ lines of boilerplate (`copy`, `componentN`, getters, field refs) from a handful of actual usages. Default behavior unchanged.

## 0.1.70

- **New:** `cnavDuplicates` — detect duplicate code blocks across source files using token-based matching (Rabin-Karp rolling hash). Supports `-Pscope=prod|test|all`, `-Pmin-tokens=<N>` (default 50), `-Ptop=<N>`, and all output formats (text/json/llm). No compilation required.
- **Improved:** Usage examples in help text are now generated from `TaskDef.examples` definitions in `TaskRegistry`, eliminating hand-written duplication. Examples reference `ParamDef` instances directly — `TaskDef` validates at construction time that all referenced params exist, preventing drift between examples and actual parameters.

## 0.1.69

- **Breaking:** Replaced `-Pprod-only=true` / `-Ptest-only=true` with a single `-Pscope=all|prod|test` parameter (default: `all`). The old parameters are removed entirely — passing them has no effect (they are treated as unknown Gradle properties). All tasks that previously accepted `prod-only`/`test-only` now accept `scope`. Affects all 22 config classes, all Gradle tasks, and all Maven mojos.
- **Improved:** `warnUnsupportedProperties` now includes the task's usage help in the warning message when an unsupported cnav parameter is detected.
- **Improved:** `INCLUDETEST` deprecation message updated to reference `scope=prod` instead of `prod-only`.

## 0.1.68

- **New:** `cnavRenameClass` — non-deprecated alias for `cnavMoveClass`. Agents looking for a "rename class" command now find it directly. In Gradle, `cnavRenameClass` is a full task (not deprecated). In Maven, `mvn cnav:rename-class` works identically to `mvn cnav:move-class`. TaskDef gains an `aliases` field for future aliases.
- **Improved:** Agent help (`cnavAgentHelp`) restructured with action-oriented workflow sections: "When Refactoring" (preview before rename/move, find-usages before delete, grep after delete), "When Exploring" (decision tree for find-usages vs find-callers vs context), and "cnav vs grep" (strengthened with same-package references as the primary differentiator).

## 0.1.67

- **Fixed:** `cnavFindCallers` / `cnavFindCallees` now match Kotlin companion object methods when the pattern uses the enclosing class name. For example, `-Ppattern=EventSender.load` now correctly matches `EventSender$Companion.load` in bytecode. Previously, the `$Companion` inner class was invisible to pattern matching, requiring users to know the bytecode-level class name.

## 0.1.66

- **New:** `cnavFindUsages` now filters out synthetic/compiler-generated caller methods by default. Usages from Kotlin-generated methods like `copy`, `componentN`, `hashCode`, `equals`, `toString`, `copy$default`, `<init>`, `<clinit>`, `access$*`, and lambda methods are excluded from results. Opt out with `-Pfilter-synthetic=false` (Gradle) or `-Dfilter-synthetic=false` (Maven).

## 0.1.65

- **New:** `cnavMoveClass` now supports Kotlin files with top-level declarations. When `-Pfrom` ends with `Kt` (the JVM facade class name, e.g. `com.example.CookieSupportKt`), the rewriter strips the suffix to find the source file (`CookieSupport.kt`), updates the package declaration, runs `ChangeType` for each class declared in the file, and rewrites imports for top-level functions and properties in all consumer files.

## 0.1.64

- **Fixed:** Dead code detection no longer reports classes used only via field access (e.g. `EnumType.SOME_VALUE`) as dead. `CallGraphBuilder` now handles `visitFieldInsn` (GETSTATIC, GETFIELD, etc.) to create type reference edges for cross-class field accesses.
- **Fixed:** Dead code detection no longer reports classes used only as classloader anchors (e.g. `MyClass::class.java.getResourceAsStream()`) as dead. `CallGraphBuilder` now handles `visitLdcInsn` for `LDC Type` instructions to create type reference edges for class literal references.
- **Fixed:** Dead code detection no longer reports marker interfaces (interfaces with zero methods) as dead when implementors are alive. `DeadCodeFinder` now propagates liveness from alive implementors back to their interfaces after the BFS pass.

## 0.1.62

- **Fixed:** Maven artifact coordinate resolution for `-Djar=group:name` — added `requiresDependencyResolution = ResolutionScope.RUNTIME` to `list-classes`, `find-class`, `class-detail`, and `find-symbol` mojos. Without this, `runtimeClasspathElements` was empty and artifact coordinates always failed to resolve. Direct JAR file paths were not affected.

## 0.1.61

- **New:** `-Pjar=<path-or-artifact>` parameter for `cnavListClasses`, `cnavFindClass`, `cnavClassDetail`, and `cnavFindSymbol`. Scans classes from a JAR file instead of project classes. Supports file paths (`-Pjar=/path/to/lib.jar`) and artifact coordinates (`-Pjar=com.example:library`) resolved from the project's `runtimeClasspath`. When `-Pjar` is set, `prod-only`/`test-only` filters are ignored.
- **New:** `-Ppattern` filter added to `cnavListClasses` — previously the only bytecode inspection task without a pattern filter.
- **New:** `ByteArray` overloads for `ClassInfoExtractor.extract()`, `ClassDetailExtractor.extract()`, and `SymbolExtractor.extract()` — enables extraction from in-memory class bytes (e.g. JAR entries) without writing to disk.
- **New:** `JarClassScanner` — reads `.class` entries from JAR files, returning entry name, raw bytes, and a label for error messages.
- **New:** `GradleSupport.resolveJar()` — resolves `-Pjar` values as either file paths or artifact coordinates via Gradle's `runtimeClasspath.resolvedConfiguration.resolvedArtifacts`.

## 0.1.60

- **Fixed:** Dead code detection no longer reports inherited/framework methods as dead. Methods like Exposed ORM's `Column.nullable()` were falsely attributed to the calling table class because the JVM bytecode dispatches on the subclass type. `CallGraphBuilder` now tracks which methods are actually declared in each class, and `DeadCodeFinder` uses this to filter out inherited methods. Fixes false positives on projects using Exposed, Spring Data, and similar frameworks with fluent builder APIs.
- **Fixed:** `cnavFindUsages` now detects usages through INVOKEDYNAMIC instructions (lambdas and method references). Previously, lambda-based usages like `{ rowToPoll(it) }` and Java-style method references like `Service::process` were invisible to the usage scanner.
- **Fixed:** `cnavDsm` / `cnavCycles` / `cnavPackageDeps` now detect dependencies through INVOKEDYNAMIC instructions. Lambda and method reference edges were previously missing from package dependency analysis.
- **Refactoring:** Rewriter tests (`MoveClassRewriterTest`, `RenameMethodRewriterTest`, `RenamePropertyRewriterTest`, `RenameParamRewriterTest`) now cache `ParsedSources` across test methods for faster execution. Extracted shared `ParsedSources` data class and `parseKotlinSources()` into `RewriterSupport`.

## 0.1.59

- **New:** `cnavRenameProperty` task / `cnav:rename-property` goal — renames a Kotlin property (including `val`/`var` constructor parameters) and updates all access sites: constructor named arguments, `copy()` named arguments, direct property access, and getter/setter calls. Parameters: `-Ptarget-class=<FQN>` (required), `-Pproperty=<name>` (required), `-PnewName=<name>` (required), `-Ppreview` (dry-run mode). Both Gradle and Maven support. TEXT, JSON, and LLM output formats.
- **Improved:** `cnavRenameParam` constructor `val`/`var` warning now points users to `cnavRenameProperty` instead of suggesting manual update or IDE refactoring.
- **New:** `cnavMoveClass` now supports class renaming via optional `-Pnew-name=<name>` parameter. Can move, rename, or both in a single operation. `-Pnew-package` is now optional when `-Pnew-name` is specified.
- **Breaking:** `cnavMoveClass` API simplified — replaced `-Ptarget-class`, `-Pnew-package`, and `-Pnew-name` with `-Pfrom=<FQN>` and `-Pto=<FQN>`. The `to` parameter is a fully qualified class name; package and simple name are derived from it. JSON output keys changed: `className` → `from`, `newPackage` → `to`, `newName` removed. Other rename tasks (`cnavRenameParam`, `cnavRenameMethod`, `cnavRenameProperty`) are unchanged.

## 0.1.58

- **New:** Companion object support in `cnavRenameMethod` and `cnavRenameParam` — both rename rewriters now match companion object methods when the user specifies the outer class FQN. Shared `matchesClassOrCompanion()` helper handles both `Foo.Companion` and `Foo$Companion` FQN forms.
- **New:** Constructor `val`/`var` parameter warning in `cnavRenameParam` — detects when a renamed parameter is a constructor property and emits a warning explaining that property access sites need manual updating (full property rename deferred to future `cnavRenameProperty` task).
- **New:** `RenameResult` now carries `warnings: List<String>` field, serialized in JSON output and displayed in all three formats (TEXT, JSON, LLM).
- **Improved:** Refactoring recommendation messages across all three formatters (`cnavRenameParam`, `cnavRenameMethod`, `cnavMoveClass`) now warn that "refactorings are not always fully accurate" and recommend compiling to verify.
- **Improved:** `cnavMoveClass` added to the README Refactoring task table.

## 0.1.57

- **Fixed:** `cnavMoveClass` now correctly moves interfaces, objects, enums, and sealed classes — not just classes. The file detection used content-based matching (`class $name`) which missed all non-class types. Replaced with deterministic path-based detection.
- **Fixed:** File move operation now uses `Files.move()` instead of `File.renameTo()`, which could silently fail (e.g. cross-device moves). Failures now throw an exception.

## 0.1.56

- **New:** `cnavMoveClass` task / `cnav:move-class` goal — moves a Kotlin class to a different package and updates all references project-wide using OpenRewrite's `ChangeType` recipe with classpath-based type resolution. Handles package declaration, import updates, and type references (fields, parameters, return types, generics). File is relocated to the new package directory. Parameters: `-Ptarget-class=<FQN>` (required), `-Pnew-package=<pkg>` (required), `-Ppreview` (dry-run mode). Requires compilation (`requiresCompilation=true`). Both Gradle and Maven support. TEXT, JSON, and LLM output formats.
- **Improved:** `cnavAgentHelp` install and compact sections now emphasize cnav over grep for code navigation.
- **Improved:** `cnavAgentHelp` recommendations section added with guidance on coverage, TDD, commit cadence, and architecture conformance.

## 0.1.55

- **New:** `cnavRenameMethod` task / `cnav:rename-method` goal — renames a method/function across a Kotlin codebase using OpenRewrite. Finds and updates the method declaration, all call sites, and interface/superclass implementor declarations (interface dispatch). Parameters: `-Ptarget-class=<FQN>` (required), `-Pmethod=<name>` (required), `-PnewName=<name>` (required), `-Ppreview` (dry-run mode). Both Gradle and Maven support. TEXT, JSON, and LLM output formats.
- **Refactoring:** Extracted shared rewriter infrastructure from `cnavRenameParam` and `cnavRenameMethod` — `DiffSupport.kt` (unified diff computation), `RewriterSupport.kt` (source file collection and path resolution), `JsonSupport.kt` (change serialization). Both rewriters now share common code.
- **Refactoring:** Renamed `apply` parameter to `preview` (inverted semantics) across both rewriter tasks — default is now apply mode, `-Ppreview` opts into dry-run.
- **Refactoring:** Extracted shared test fixtures (`FormatterTestFixtures.kt`) with 14 object mother functions, reducing ~224 lines of duplicated test data construction across `JsonFormatterTest`, `LlmFormatterTest`, and `ContextFormatterTest`.
- **Refactoring:** Extracted `deadClassNames()`/`deadMethodNames()`/`deadClasses()`/`deadMethods()` helper functions in `DeadCodeFinderTest`, replacing ~40 repeated filter/map expressions.
- **Improved:** Rewriter test suite runs 87% faster by eliminating Gradle subprocess calls and using preview mode assertions.

## 0.1.54

- **New:** `cnavRenameParam` task / `cnav:rename-param` goal — renames a method/function parameter across a Kotlin codebase using OpenRewrite. Detects cascade candidates where a renamed parameter is forwarded to another method with a same-named parameter, suggesting the user consider renaming there too. Supports preview mode (`-Ppreview`). Gradle task uses classloader isolation for OpenRewrite. TEXT, JSON, and LLM output formats.

## 0.1.53

- **New:** `cnavLayerCheck` task / `cnav:layer-check` goal — architecture conformance checking based on hexagonal architecture principles. Layers are defined by class naming patterns (globs like `*Controller`, `*Service`, `*Repository`, `*`) in a `.cnav-layers.json` config file, not by listing packages. First matching pattern wins, enabling enforcement in projects organized by feature. Detects two violation types: OUTWARD (class depends on a higher/outer layer) and PEER (class exceeds `peerLimit` for same-layer dependencies). Supports `peerLimit` per layer (`-1` = unlimited, default `0` = no peer deps), `testInfrastructure` flag (allows test classes to depend on wiring/context layers without OUTWARD violations), and `-Pinit=true` to generate a starter config. TEXT, JSON, and LLM output formats with non-zero exit code on violations.
- **New:** `testInfrastructure` attribute on layer config — when `true`, test classes (names ending in `Test` or `TestKt`) are allowed to depend on that layer without generating OUTWARD violations. Production code depending on a testInfrastructure layer is still a violation.
- **New:** `cnavSize` task / `cnav:size` goal — lists source files (Kotlin/Java) by line count, largest first. First source-level task: scans source files directly, no compilation needed. Parameters: `-Pover=N` (minimum line count), `-Ptop=N` (default 50). Includes "Consider splitting" recommendation when largest file exceeds 3× median. TEXT, JSON, and LLM output formats.
- **New:** `SOURCE` TaskCategory for tasks that analyze source files without compilation.
- **Improved:** `ClassName` now hosts `candidateNames()`, `isTest()`, and `STRIPPABLE_SUFFIXES` — moved from `LayerConfig.companion` for reuse. `Kt` and `Test` suffixes are stripped recursively before pattern matching.
- **Improved:** `SimpleJson` parser supports boolean values (`true`/`false` literals) for config parsing.
- **Improved:** AgentHelpText troubleshooting section and import/dependency question added.

## 0.1.52

- **New:** Terse recommendations in analysis formatters — short, actionable one-liners appended to output when thresholds are exceeded.
  - **Cycles**: "Extract shared types into a new package or invert one dependency direction."
  - **Complexity**: Flags high fan-out (>10 distinct outgoing classes) and high fan-in (>20 distinct incoming classes).
  - **Change coupling**: Flags degree >=70% with merge/extract suggestion. Suppresses test+main pairs (expected to co-change).
  - **Hotspots**: Flags files with revisions >=2× median (minimum 5 files in dataset).
- **Improved:** README revised — streamlined Getting Started with copy-paste agent prompt, added 6 missing tasks to task table, reorganized into 5 groups.

## 0.1.51

- **New:** `cnavVolatility` task / `cnav:volatility` goal — aggregates file-level git history to the package level. Shows which packages change most often, a key dimension of Balanced Coupling analysis. Parameters: `-Pafter=YYYY-MM-DD`, `-Pmin-revs=N`, `-Ptop=N`. TEXT, JSON, and LLM output formats.
- **New:** `cnavBalance` task / `cnav:balance` goal — composite balanced coupling analysis combining strength × distance × volatility into a single verdict per package pair. Verdicts: BALANCED, TOLERABLE, OVER_ENGINEERED, DANGER. Requires both compiled code and git history. Parameters: `-Ppackage-filter=<regex>`, `-Ptop=N`, `-Pafter=YYYY-MM-DD`, `-Pmin-revs=N`.
- **New:** `COMPOSITE` TaskCategory — distinguishes aggregated/composite analysis tasks (e.g. `balance`) from base analyses. `balance` reclassified from HYBRID to COMPOSITE.
- **Improved:** Help text and agent help text now include a "Useful Combinations" section suggesting task combos for refactoring targets, architecture overview, change risk, and code review context.
- **Improved:** Composite goals (e.g. `balance`) now list their base goals in parentheses in help text.
- **Improved:** ConfigHelpText includes a "Composite Analysis" section for COMPOSITE category tasks.

## 0.1.50

- **Refactoring:** Extracted `registry` package from root — `TaskRegistry`, `BuildTool`, `CacheFreshness` moved to `no.f12.codenavigator.registry`.
- **Refactoring:** Extracted `formatting` package from root — `LlmFormatter`, `JsonFormatter`, `TableFormatter`, `OutputWrapper` moved to `no.f12.codenavigator.formatting`.
- **Refactoring:** Extracted `navigation.core` package — `DomainTypes`, `BytecodeReader`, `FileCache`, `KotlinMethodFilter`, `AnnotationParameterCollector`, `LambdaCollapser`, `PatternEnhancer`, `ProjectClassScanner`, `RootPackageDetector`, `SkippedFileReporter`, `SourceSetResolver` moved to `no.f12.codenavigator.navigation.core`.
- **Improved:** Package structure — broke the 17-package mega-cycle into two smaller independent cycles (5-package and 7-package). Root package now contains only help text files.

## 0.1.49

- **New:** `cnavDistance` task / `cnav:distance` goal — measures structural distance between packages using shortest path in the dependency graph. Parameters: `-Ppackage-filter=<regex>` (scope), `-Ptop=N` (limit, default unlimited). TEXT, JSON, and LLM output formats with `displayPrefix` stripping.
- **New:** `cnavStrength` task / `cnav:strength` goal — classifies integration strength between packages using Balanced Coupling heuristics. Categories: CONTRACT (interfaces/abstractions), MODEL (data/entity classes), FUNCTIONAL (direct logic coupling), UNKNOWN (external/unclassifiable). Parameters: `-Ppackage-filter=<regex>`, `-Ptop=N` (default unlimited). TEXT, JSON, and LLM output formats.
- **New:** Framework entry point hints in `cnavFindCallers` — when a method annotated with framework annotations (e.g. `@GetMapping`, `@Test`, `@Scheduled`) shows `(no callers)`, an inline hint is appended explaining it is a framework entry point invoked at runtime. Prevents AI agents from misinterpreting framework entry points as dead code. Supported in all three output formats (TEXT, LLM, JSON).
- **Improved:** LLM formatter now shows `(no callers)` / `(no callees)` messages for root nodes with empty children, matching TEXT format for consistency.
- **Improved:** JPA-annotated classes (`@Entity`, `@Table`, `@MappedSuperclass`, etc.) are now classified as MODEL in integration strength analysis via `FrameworkPresets`.
- **Improved:** Class name stripping — all formatters (TEXT, LLM, JSON) that use `displayPrefix` now also strip class names, not just package names. Applies to DSM, cycles, and DSM cycles output.
- **Improved:** Interpretation heuristics added to `cnavAgentHelp` for DSM, cycles, distance, rank, code-age, churn, authors, and metrics tasks.
- **Improved:** Distance and Strength tasks default `top` to unlimited (show all results). Other tasks retain `top=50` default. Help texts now show task-specific defaults.
- **Improved:** Source-only extraction filtering for Distance/Strength — only project source classes are analyzed, excluding test and external dependencies.
- **Fixed:** Unclassifiable external targets in strength analysis now tracked as UNKNOWN instead of incorrectly defaulting to FUNCTIONAL.
- **Fixed:** Package-filter bugs in `cnavDistance` and `cnavStrength` — filter now correctly scopes both source and target packages.
- **Fixed:** `top=0` now rejected with a clear error message instead of silently returning empty results.
- **Fixed:** Override tasks excluded from base task list in `cnavAgentHelp` global params section.

## 0.1.48

- **Fixed:** `cnavMetrics` dead code count now matches `cnavDead`. Previously, `MetricsTask`/`MetricsMojo` called `DeadCodeFinder.find()` without passing delegation methods, bridge methods, interface implementors, class fields, inline methods, external interfaces, or receiver types — producing inflated dead code counts (e.g. 46 vs 7).
- **New:** DSM and package dependency tasks now show explanatory hints when there are no inter-package dependencies. Single-package projects get a clear message instead of bare "no dependencies found."
- **New:** Git-history tasks (`cnavChurn`, `cnavHotspots`, `cnavCodeAge`, `cnavAuthors`, `cnavCoupling`) now automatically exclude build output directories (`build/`, `target/`, `bin/`, `.gradle/`, `out/`, `node_modules/`) from analysis results.
- **Improved:** Deprecated `method` parameter message now specifies it applies to find-callers/find-callees and shows both Gradle and Maven syntax.

## 0.1.47

- **Fixed:** Polymorphic dispatch resolution now runs inside the BFS alongside intra-class call propagation. Previously, methods discovered via intra-class calls (e.g. abstract method dispatched from `this.singleMatch()`) were never resolved to implementor overrides, causing false positive dead code reports. This was the #1 source of false positives in field testing.
- **Fixed:** Inner class usage now propagates liveness to enclosing classes. `TokenError$ExitException` being used no longer leaves `TokenError` flagged as dead.
- **New:** `DelegationMethodDetector` filters Kotlin delegation-generated methods from dead code results. Compares bytecode methods against Kotlin metadata to identify compiler-generated forwarding methods (e.g. `clear`, `put`, `remove` on a class delegating `Map`).
- **New:** `BridgeMethodDetector` filters JVM bridge methods (`ACC_BRIDGE`) from dead code results. Bridge methods are generated for type erasure and covariant return types and are never meaningful dead code candidates.

## 0.1.46

- **Breaking:** Renamed `exclude-framework` parameter to `treat-as-dead` with clearer semantics. Framework presets now explicitly mark matching entry points as dead code candidates rather than excluding them from analysis.
- **New:** Unified source set model — all bytecode tasks now support `-Pprod-only=true` / `-Ptest-only=true` for filtering by source set. The old `-Pinclude-test` parameter is deprecated. Source set tags (`[prod]`/`[test]`) propagate through all formatters. 26 tasks updated across Gradle and Maven.
- **New:** `SourceSetResolver` maps class names to source sets from tagged directories, enabling per-class source set awareness without separate compilation passes.
- **New:** Receiver-type-based entry point detection for Ktor dead code analysis — extension functions on Ktor types (`Route`, `Application`, `Pipeline`, etc.) are recognized as framework entry points.
- **New:** `testOnly` filter for `cnavDead` — `-Ptest-only=true` shows only dead code items with `reason=TEST_ONLY` (production methods/classes called only from tests).
- **New:** Nimbus JWT interfaces (`JWSKeySelector`, `JWKSource`, `JWSVerifier`, etc.) added to `KTOR_SUPERTYPES` for entry point detection.
- **New:** Unsupported parameter validation — Gradle tasks now fail fast with a clear error when a valid cnav parameter is passed to a task that doesn't support it (e.g. `-Ptest-only=true` on a task without that parameter). Prevents silent parameter ignoring.
- **Fixed:** InterfaceRegistry superclass tracking — classes implementing interfaces via a superclass chain are now correctly discovered (Bug #13).
- **Fixed:** SymbolFilter source file matching removed — was incorrectly filtering out valid symbols when source file metadata didn't match (Bug #16).
- **Fixed:** Empty-result output consistency — all tasks now produce consistent output format when no results are found (Bug #15).
- **Fixed:** Search matching, dead code test filtering, and CamelCase stopword handling improvements.
- **Improved:** Uniform hint delivery in JSON/LLM output across all tasks.
- **Improved:** `cnavAgentHelp` updated with no-results hint suggesting `-Pmethods=true` and retention policy for annotation queries.

## 0.1.45

- **Improved:** Filter Kotlin compiler-internal annotations (e.g. `@kotlin.Metadata`, `@kotlin.jvm.internal.*`, `@org.jetbrains.annotations.*`) from `cnavClassDetail` and `cnavAnnotations` output. These synthetic annotations cluttered results without providing useful information.
- **Fixed:** `cnavDead` now ensures test classes are compiled before analysis. Previously, prod-only dead code detection could miss test usages when test compilation hadn't run yet. Gradle tasks depend on `testClasses`; Maven mojo runs at `TEST_COMPILE` phase.
- **Improved:** `cnavAnnotations` gained `include-test` parameter to include test source set annotations in results.
- **Improved:** `cnavFindSymbol` gained `include-test` parameter to include test source set symbols in results.
- **Improved:** Error messages now auto-generated from `TaskDef` via `usageHint(BuildTool)` instead of hardcoded strings. Fixes 5 tasks that still referenced deprecated pre-rename aliases in their error output.

## 0.1.44

- **Improved:** Runtime validation of property keys in `enhanceProperties()` — throws `IllegalArgumentException` if a Maven mojo's `buildPropertyMap()` contains keys not matching `TaskDef.params`. Catches drift between Maven mojos and TaskDef at runtime.
- **Improved:** Required parameter validation centralized via `ParamDef.parseRequiredFrom()`. Applied to 9 Config classes — consistent error messages with task name and expected parameters.
- **Improved:** HelpText parameter descriptions now default to `ParamDef.description`, eliminating ~58 duplicated description strings. Task-specific context retained where it adds value.
- **Improved:** `ParamDef` gained `deprecated` and `deprecatedMessage` fields for structured deprecation tracking.
- **Improved:** All `Config.parse()` methods standardized to use `ParamDef.parseFrom(properties)` instead of raw map lookups, ensuring param name, type parsing, and default values come from a single definition.
- **Improved:** Replaced `root-package` with `package-filter` for DSM/cycles/metrics. Default now auto-detects project classes — no configuration needed. `-Proot-package` still works but emits deprecation warning.
- **Improved:** Better error messages for wrong parameter names in callers/callees tasks.
- **Refactoring:** Gradle task names derived from `TaskDef.goal` — legacy names registered as deprecated aliases with warnings.
- **Refactoring:** `TaskCategory` enum drives `ConfigHelpText` grouping instead of hardcoded task lists.
- **Refactoring:** Gradle plugin registration auto-generated from `TaskRegistry.ALL_TASKS` loop.

## 0.1.43

- **New:** `cnavContext` task / `cnav:context` goal — smart context gathering for AI agents. Given a class pattern, gathers class detail (signature, fields, methods, annotations), callers tree, callees tree, interface implementations, and implemented interfaces in a single invocation. Parameters: `-Ppattern=<class>` (required), `-PmaxDepth=<n>` (default 2), plus standard filtering (`project-only`, `prod-only`, `test-only`) and output format (`format=text|json|llm`). Pure composition of existing features — reduces agent round-trips from 4-5 to 1.

## 0.1.42

- **New:** Prod/test source set separation — all bytecode tasks now tag each caller, callee, and usage reference with `[test]` or `[prod]` based on which source set the class came from. Adds `-Pprod-only=true` / `-Ptest-only=true` filtering parameters to `cnavCallers`, `cnavCallees`, `cnavUsages`, `cnavComplexity`, and `cnavRank`.
- **New:** `SourceSet` enum (`MAIN`/`TEST`) in `DomainTypes.kt` with full propagation through `CallGraph`, `CallTreeNode`, `UsageSite`, and all formatters (TEXT, LLM, JSON).
- **New:** `CallGraphBuilder.buildTagged()` accepts tagged directories (`List<Pair<File, SourceSet>>`) for source-set-aware call graph construction.
- **New:** `CallGraphCache` persists source sets in a backward-compatible `[SOURCE_SETS]` section.
- **New:** `UsageScanner.scanTagged()` tags each `UsageSite` with the directory's source set.
- **New:** Gradle `Project.taggedClassDirectories()` and Maven `MavenProject.taggedClassDirectories()` helpers for resolving tagged source set directories.

## 0.1.41

- **Breaking:** Renamed `framework` parameter to `exclude-framework` with inverted semantics. All framework presets are now active by default — no configuration needed for Spring, Quarkus, or other frameworks. Use `exclude-framework=<preset>` to disable a specific preset, or `exclude-framework=ALL` to disable all.
- **New:** gRPC framework preset. Entry-point annotations: `@GrpcService`, `@GrpcClient`, `@GlobalInterceptor`, `@GrpcGenerated` (Quarkus, Spring, and standard gRPC). Modifier annotations: `@Blocking`, `@NonBlocking`, `@RunOnVirtualThread`, `@RegisterInterceptor` (SmallRye/Quarkus). Available as standalone `grpc` preset and included in `spring` and `quarkus` composites.
- **Improved:** Dead code output now includes a note about using `exclude=<regex>` to filter out known false positives (e.g. generated packages).
- **Improved:** Help texts document using `exclude` for package-level filtering of dead code results (e.g. generated protobuf code).

## 0.1.40

- **Improved:** `cnavCallers`/`cnavCallees` — annotation parameters now appear in call tree output. Annotations show their parameters (e.g. `@GetMapping(value="/users") [spring]`) in all three output formats (TEXT, LLM, JSON). Previously only the annotation name and framework were shown.
- **Improved:** Introduced `AggregatedAnnotations` as the return type from `AnnotationExtractor.scanAll()`, carrying parameter maps alongside annotation name sets.
- **Refactoring:** Extracted shared `annotationParameterVisitor()` utility from duplicated ASM visitor logic in `AnnotationExtractor` and `ClassDetailExtractor`.

## 0.1.39

- **Improved:** Split `navigation/` package into 12 feature sub-packages (`annotation/`, `callgraph/`, `classinfo/`, `complexity/`, `deadcode/`, `dsm/`, `hierarchy/`, `interfaces/`, `metrics/`, `rank/`, `stringconstant/`, `symbol/`) for better code organization. Shared utilities remain at the `navigation/` root.
- **Improved:** Maven plugin now routes all mojos through `TaskRegistry.enhanceProperties()` for consistency with Gradle tasks and forward-compatibility with pattern enhancement.
- **Improved:** Maven plugin now uses `FileCache` for call graph, interface registry, class index, and symbol index — matching Gradle's caching behavior for faster repeated runs.
- **Improved:** `OutputWrapper.formatAndWrap()` — new convenience method combining format dispatch and output wrapping, used by all Gradle tasks and Maven mojos.
- **Improved:** Added Jakarta Validation and JPA/Jackson framework annotation presets for dead code detection.
- **Improved:** Annotation handling now uses fully-qualified names internally (`AnnotationExtractor`, `FrameworkPresets`, `ClassDetailExtractor`), with `AnnotationName` inline value class for type safety.
- **Improved:** Pattern matching documentation added to `cnavHelp` and `cnavAgentHelp` output.
- **Improved:** README split into `doc/` files (`tasks.md`, `agent-setup.md`, `how-it-works.md`) with task summary table.
- **Refactoring:** Kebab-case parameter consistency — renamed `projectonly` → `project-only`, `includetest` → `include-test`, `ownerClass` → `owner-class`.
- **Refactoring:** All Gradle tasks migrated from raw `buildPropertyMap()` to `buildPropertyMap(TaskDef)` for centralized property enhancement.
- **Refactoring:** Complexity task parameter renamed from `classname` to `pattern` (reuses shared `PATTERN` ParamDef).
- **Refactoring:** Split `METHOD` ParamDef into `CALL_PATTERN` (callers/callees, with pattern enhancement) and `METHOD` (find-usages only).

## 0.1.38

- **New:** `cnavAnnotations` task / `cnav:annotations` goal — query classes and methods by annotation pattern. Parameters: `-Ppattern=<annotation-name-regex>` (required), `-Pmethods=true` (show method-level matches). Finds all classes/methods bearing matching annotations with source file locations. Supports TEXT, JSON, and LLM output formats. Useful for endpoint discovery (`@GetMapping`), transaction boundary analysis (`@Transactional`), async method inventory (`@Async`), and more.
- **Improved:** `cnavCallers`/`cnavCallees` — interface dispatch resolution. When tracing callers of `Impl.method()`, also finds callers of `Interface.method()` where `Impl` implements `Interface`. When tracing callees from a call to `Interface.method()`, shows concrete implementor methods. Always on — no flag needed. Fixes a major gap in Spring/DI-heavy codebases where calls go through interfaces.
- **Improved:** `cnavDead` — framework annotation presets. New `-Pframework=spring|jpa|jackson` parameter auto-excludes known framework annotations from dead code results. Multiple presets can be combined (`-Pframework=spring,jackson`). The Spring preset includes Controller, Service, Component, Repository, Configuration, Bean, Entity, and 15+ more annotations. Reduces false positives significantly in framework-heavy projects.
- **Improved:** `cnavDead` — `package-info` classes are now automatically filtered from dead code results (they are metadata-only and never referenced by other classes).
- **Improved:** `cnavDead` — dead code reason tagging. Added `reason` field (`NO_REFERENCES` or `TEST_ONLY`) and `-Pprod-only=true` filter to distinguish "never referenced anywhere" from "only used in tests."

## 0.1.37

- **Improved:** Dead code detection — external interface confidence flagging. Dead methods on classes that implement interfaces from outside the project scope (e.g. `javax.xml.bind.XmlAdapter`, `com.sksamuel.hoplite.Decoder`, `javax.net.ssl.HostnameVerifier`) are now flagged with LOW confidence instead of HIGH, since they are likely invoked by frameworks via reflection. Dead classes are not affected — if no one constructs the class, the external interface doesn't help.

## 0.1.36

- **Improved:** Dead code detection — Kotlin inline function filtering. Inline functions leave no call edges in bytecode (the compiler inlines the body at each call site), causing them to be falsely flagged as dead. Now parses `@kotlin.Metadata` annotations using `kotlin-metadata-jvm` to identify inline functions and filters them from dead method results. New dependency: `org.jetbrains.kotlin:kotlin-metadata-jvm`.

## 0.1.35

- **Improved:** Dead code detection — intra-class call tracking. Methods called within the same class by an externally-alive method are no longer flagged as dead. Uses transitive BFS propagation so `A→B→C` within a class marks all three alive when `A` is called from outside. Previously the #1 source of false positives.
- **Improved:** Dead code detection — interface dispatch resolution. When `Interface.method()` is called, all implementing classes' `method()` are now marked as alive. Uses `InterfaceRegistry` data already available in the plugin.
- **Improved:** Dead code detection — Kotlin property accessor filtering. Generated `getName()`/`setName()` methods matching declared fields are no longer reported as dead. Uses existing `KotlinMethodFilter.isAccessorForField()` with a new `FieldExtractor` that scans class files for field names.

## 0.1.34

- **Changed:** `cnavAgentHelp -Psection=install` output slimmed down to a minimal blurb — announces the tool and points to `cnavAgentHelp` for details. Task lists, parameter docs, and permission setup removed from install section.
- **New:** `cnavAgentHelp -Psection=setup` — new section with Claude Code permission rule instructions (moved from install).

## 0.1.33

- **New:** `cnavTypeHierarchy` task / `cnav:type-hierarchy` goal — show the full type hierarchy for classes matching a pattern. Walks supertypes recursively upward (superclass chain + interfaces) and shows implementors downward via `InterfaceRegistry`. Parameters: `-Ppattern=<regex>` (required), `-Pprojectonly=true|false` (optional, default false). Supports TEXT, JSON, and LLM output formats. Filters `java.lang.Object` from the supertype chain.
- **New:** `ParamType` refactored to sealed class with generics — `ParamType<T>` variants carry their own parse lambdas, enabling type-safe `ParamDef<T>.parse()` returning the correct type directly.

## 0.1.32

- **New:** `cnavFindStringConstant` task / `cnav:find-string-constant` goal — search string literals embedded in bytecode via ASM's `visitLdcInsn()`. Parameters: `-Ppattern=<regex>` (required). Finds URL paths, HTTP headers, config keys, SQL fragments, and other compile-time string constants. Supports TEXT, JSON, and LLM output formats.
- **New:** `cnavDead` confidence scoring — dead code results now include a confidence level: **high** (unreferenced everywhere), **medium** (only referenced in test code), **low** (class/method has framework annotations suggesting reflection/DI usage). Confidence shown in all three output formats.
- **New:** `cnavDead -Pexclude-annotated=<annotations>` — exclude classes and methods with specific annotations from dead code results. Accepts comma-separated annotation simple names (e.g., `-Pexclude-annotated=Scheduled,EventListener`). More precise than regex-based `-Pexclude` for framework entry points.
- **New:** Annotation parameter completeness in `cnavClass` — enum parameters (e.g., `@Retention(RUNTIME)`), array parameters (e.g., `@RequestMapping(value=[/api, /v2])`), and nested annotation parameters are now captured and displayed. Previously only simple values (String, int, boolean) were shown.
- **New:** `ParamType` enum (`STRING`, `LIST_STRING`) on `ParamDef` — centralizes comma-separated list parsing for parameters that accept multiple values.

## 0.1.31

- **New:** Show annotations in `cnavClass` output — class-level, method-level, and field-level annotations are now extracted from bytecode and displayed in all three output formats (TEXT, LLM, JSON). Annotation parameters with simple values (String, int, boolean, etc.) are included. Spring annotations like `@Service`, `@Transactional`, `@CircuitBreaker` are now visible without reading source files.
- **New:** Centralized fuzzy/short-name matching — added `enhancePattern` flag to `ParamDef` so pattern enhancement (camelCase-aware, short-name matching) is applied automatically for marked parameters. `cnavUsages -Ptype` and `-PownerClass` now support fuzzy matching, consistent with other tasks. Eliminates the need to first run `cnavFindClass` to resolve FQNs.
- **Refactoring:** `PatternEnhancer.enhance()` calls removed from 5 individual `Config.parse()` methods — enhancement is now handled centrally in `TaskDef.enhanceProperties()` and `GradleSupport.buildPropertyMap(TaskDef)`.

## 0.1.30

- **New:** Claude Code permission rule guidance added to README and `cnavAgentHelp` install section — explains how to auto-approve cnav Bash commands with wildcard permission rules for both Gradle and Maven.

## 0.1.29

- **New:** Progressive section loading for `cnavAgentHelp` — split monolithic output (~330 lines) into on-demand sections via `-Psection=<name>`. Default output is now a compact task-selection guide (~150 lines). Available sections: `install` (AGENTS.md snippet), `workflow` (step-by-step analysis), `interpretation` (result heuristics), `schemas` (JSON output schemas), `extraction` (output extraction, jq examples).
- **New:** `cnavHelp` output now includes a hint for AI coding agents to run `cnavAgentHelp`.
- **Fix:** Simplified `sed` extraction examples — removed `2>/dev/null` and arcane sed patterns that triggered agent approval prompts.

## 0.1.28

- **Lower JDK requirement from 21 to 17** — the plugin now targets JDK 17 bytecode, making it usable on projects that require JDK 17. Still analyzes bytecode up to Java 24 (ASM 9.9.1). Gradle 9.x (which requires JDK 17+) is still required.
- **Refactoring:** Move `OutputFormat` to new `config` package — breaks cyclic package dependency between root, `navigation`, and `analysis` packages (S1)
- **Refactoring:** Remove resolution logic from `JsonFormatter.formatCallTree` — eliminates mixing of `CallTreeBuilder.build()` resolution with formatting, enforcing the parsing/resolution/formatting separation principle (S3)
- **Refactoring:** Consolidate cache classes into generic `FileCache<T>` — unified `ClassIndexCache`, `SymbolIndexCache`, `InterfaceRegistryCache`, `CallGraphCache` under a shared abstract base with `isFresh()`, `getOrBuild()`, and `FIELD_SEPARATOR` (S4)
- **Refactoring:** Consolidate duplicated methods across extractors — moved `isAccessorForField`, `isExcludedMethod`, `KOTLIN_ACCESSOR`, `EXCLUDED_FIELDS` into `KotlinMethodFilter` (S5)
- **Refactoring:** Delete dead code — removed unused `CalleeTreeFormatter` and `CallerTreeFormatter` wrapper classes (S2)
- **New:** Result Interpretation section in `cnavAgentHelp` output — heuristics for fan-in, fan-out, dead code, change coupling, and hotspots
- **Tests:** Added bytecode version test for Java 24 to verify reading newest class files

## 0.1.27

- **Fix:** `cnavUsages` simple name matching — owner class and type references now match correctly when using simple class names (#70)
- **Refactoring:** Extract filter composition to `CallGraphConfig.buildFilter()` — eliminates duplicated filter-building logic across callers/callees tasks (Gradle + Maven)
- **Refactoring:** Consolidate all parsing and interpretation logic into `ClassName` and `PackageName` domain types — eliminates `.value` access across 27 production files. Added `startsWith(PackageName)`, `topLevelClass()`, `collapseLambda()`, `isSynthetic()`, `fromInternal()`, `isSyntheticName()`, `matches()`, `packagePath()` to `ClassName`; added `matches()`, `contains()`, `depth()`, `isChildOf()`, `splitSegments()` to `PackageName`; changed `SymbolInfo.className` from `String` to `ClassName`
- **Refactoring:** Extract shared test utilities (`TestClassWriter`, `TestCallGraphBuilder`) from 13 test files, removing ~900 lines of test duplication
- **Refactoring:** Add `MethodRef.isGenerated()` delegating to `KotlinMethodFilter` — centralizes generated-method detection
- **Fix:** DSM formatter display — package prefix no longer doubled in output
- **Tests:** Added tests for `ClassDetailScanner`, `ClassDetailExtractor`, `DependencyCollector`, `ChangeCouplingFormatter`, `CallGraphConfig.buildFilter()` — coverage improvements across multiple modules

## 0.1.26

- **New:** `-Pfield=<name>` parameter for `cnavUsages` — find all reads/writes of a field or Kotlin property. Matches direct field access (GETFIELD/PUTFIELD) and property accessor calls (`get<Field>`, `set<Field>`, `is<Field>`). Requires `ownerClass`, mutually exclusive with `method`.
- **Fix:** Gradle and Maven error messages now show the specific validation error (e.g. "Cannot specify both 'field' and 'method'") instead of a generic "Missing required property" message.

## 0.1.25

- **New:** Line numbers in `cnavCallers`/`cnavCallees` output — extracted from bytecode line number tables and shown in all three formats: TEXT `(File.kt:42)`, LLM `File.kt:42`, JSON `"lineNumber":42`. Cached in a backward-compatible `[LINES]` section.
- **Fix:** `-Pformat=llm` now correctly selects LLM output format — previously only the boolean `-Pllm=true` flag worked, while the string `format` parameter was ignored.
- **Fix:** Root node source file resolution for inner classes in `cnavCallers`/`cnavCallees` — property expansion now correctly handles inner class boundaries.

## 0.1.24

- **Fix:** Resolve `<unknown>` source file locations for Kotlin inner classes, lambdas, and companion objects in `cnavCallers`/`cnavCallees` output — progressively strips `$` suffixes to find the outer class source file
- **New:** Kotlin-aware property name resolution — `cnavCallers -Pmethod=accountNumber` automatically expands to `getAccountNumber`/`setAccountNumber`/`isAccountNumber` when no direct match is found
- **New:** Filter synthetic/generated methods from `cnavCallers`/`cnavCallees` — `-Pfilter-synthetic=true` (default) hides `equals`, `hashCode`, `copy`, `componentN`, constructors, and other compiler-generated methods
- **New:** "Common Questions → Which Task" section in `cnavAgentHelp` output — maps natural-language questions to the correct task and parameters for better discoverability

## 0.1.23

- Add `cnavMetrics` task / `cnav:metrics` goal — quick project health snapshot combining bytecode and git analysis. Shows total classes, package count, average fan-in/fan-out, cycle count (Tarjan SCC), dead code counts, and top hotspots.
- Add `cnavCycles` task / `cnav:cycles` goal — true multi-node dependency cycle detection using Tarjan's strongly connected components algorithm. Parameters: `-Proot-package=<pkg>`, `-Pdsm-depth=<N>`.
- Add `top` parameter to `cnavCoupling` and `cnavComplexity` to limit result count
- Add `PatternEnhancer` for camel-case-aware pattern matching — e.g. `Service` now matches `MyServiceImpl`
- Default `maxdepth` to 3 for `cnavCallers` and `cnavCallees` (was required)
- Make `cnavComplexity` work without `-Pclassname` — defaults to showing all project classes sorted by fan-out descending
- **Refactoring:** Introduce `ClassName` and `PackageName` value classes throughout the codebase for type-safe identifiers
- **Refactoring:** Collapse Kotlin lambda inner classes (`$`-containing) in complexity and rank output
- **Refactoring:** Generate help text (AgentHelpText, HelpText) from `TaskRegistry` to prevent parameter drift — all parameter documentation is now data-driven
- **Fix:** `cnavCycles` no longer reads ambient Gradle `depth` property — renamed to `dsm-depth`
- **Fix:** `cnavMetrics` cycle count now uses Tarjan SCC and resolves `rootPackage` from extension config
- **Fix:** Filter Kotlin `$default` and `$$forInline` synthetic methods from dead code results

## 0.1.22

- Add `cnavComplexity` task / `cnav:complexity` goal — analyzes class complexity via fan-in (incoming calls) and fan-out (outgoing calls). Parameters: `-Pclassname=<pattern>` (filter by class), `-Ptop=N` (default 50), `-Pprojectonly=true|false` (default true). TEXT, JSON, and LLM output formats.
- Add `classes-only` mode to `cnavDead` — when `-Pclasses-only=true`, reports only dead classes (no individual methods). Useful for a high-level overview.
- **Noise reduction:** `cnavDead` now filters Kotlin compiler-generated noise from results:
  - Coroutine inner classes (`$`-containing class names)
  - Data class boilerplate (`copy`, `copy$default`, `equals`, `hashCode`, `toString`, `componentN`)
  - Name-mangled copy methods for inline value class parameters (`copy-<hash>`, `copy-<hash>$default`)
  - Inline value class methods (`box-impl`, `unbox-impl`, `equals-impl`, `hashCode-impl`, `toString-impl`, `constructor-impl`)
  - Bridge/synthetic methods (`access$*`, lambda methods)
  - Constructors/initializers (`<init>`, `<clinit>`)
  - Enum boilerplate (`$values`, `valueOf`, `values`)
  - Entry points (`main`)
- **Noise reduction:** `cnavComplexity` now filters `$`-containing generated inner classes from pattern matching
- **Fix:** Rename `cnavComplexity` parameter from `-Pclass` to `-Pclassname` to avoid Gradle built-in property collision
- Refactor Gradle tasks and Maven mojos to use central parameter registry (`ParamDef`, `TaskDef`, `TaskRegistry`) — single source of truth for parameter definitions across both build tools

## 0.1.21

- Add `cnavRank` task / `cnav:rank` goal — ranks types by structural importance using PageRank on the call graph. Types called by many important types score higher. Includes inDegree and outDegree counts. Parameters: `-Ptop=N` (default 50), `-Pprojectonly=true|false` (default true). TEXT, JSON, and LLM output formats.
- **Fix:** `cnavUsages` now deduplicates results — the same usage site is no longer reported multiple times
- **Fix:** DSM HTML output path (`-Pdsm-html` / `-Ddsm-html`) now resolves relative to the project directory instead of the working directory

## 0.1.20

- **Fix:** Rename `-Powner` to `-PownerClass` (Gradle) / `-DownerClass` (Maven) in `cnavUsages` / `cnav:find-usages`. The old `-Powner` parameter collided with Gradle's built-in `owner` property, causing the value to be silently ignored.

## 0.1.19

- Add `-Pcycles=true` parameter to `cnavDsm` / `cnav:dsm` — outputs only cyclic dependencies with class-level edges in both directions, skipping the full DSM matrix. Supports TEXT, JSON, and LLM formats.
- Make `-Ptype` in `cnavUsages` comprehensive — now also matches method call and field instruction owners, so `-Ptype=ContextKt` finds calls to `ContextKt.locateResourceFile()`. Empty results now show guidance suggesting FQN checks and alternative parameters.

## 0.1.18

- Add `cnavUsages` task / `cnav:find-usages` goal — bytecode-based search for project references to external types and methods
  - Three usage kinds: METHOD_CALL (visitMethodInsn), FIELD_ACCESS (visitFieldInsn), TYPE_REFERENCE (visitTypeInsn + descriptor parsing)
  - Parameters: `-Powner=<class>` (FQN of type), `-Pmethod=<name>` (specific method), `-Ptype=<class>` (all type references)
  - Owner-aware matching — distinguishes same-named methods on different types
  - Finds Kotlin property accessors by bytecode name (e.g., `getMonthNumber` for `.monthNumber`)
  - TEXT, JSON, and LLM output formats
- Update help texts (HelpText, ConfigHelpText, AgentHelpText) with `cnavUsages` documentation, migration workflow guidance, and JSON schema

## 0.1.17

- Improve agent help text: lead with one-shot accuracy benefit, add "When to Use What" decision guide

## 0.1.16

- Fix: set JVM toolchain to 21 so the published plugin works on Java 21+ (0.1.14 was accidentally compiled targeting JVM 25)
- Maven navigation goals now auto-compile before running (`@Execute(phase=COMPILE)`), so `mvn compile` is no longer needed as a separate step

## 0.1.14

- Gracefully handle unsupported bytecode versions instead of crashing — classes compiled for a newer JVM than the plugin supports are skipped with a summary warning, and details written to `build/cnav/skipped-files.txt`
- Upgrade ASM from 9.7.1 to 9.9.1 for Java 25 class file support
- Upgrade build JDK to 25 (bytecode target remains 21, so the plugin still works on JDK 21+)
- Update dependencies: Gradle plugin-publish 2.1.1, Kotlin 2.2.0 (Maven), maven-surefire 3.5.5, maven-gpg 3.2.8

## 0.1.13

- Add `codeNavigator {}` Gradle config block for persistent project defaults (no more repeating `-P` flags)
- Add `rootPackage` config property — scopes DSM analysis to a package prefix (default: `""`, all packages)
- `-P` flags still override config block values
- Document Maven `<configuration>` block for equivalent persistent defaults
- Reorganize README Getting Started section to top

## 0.1.12

- Fix: Maven help text showed incorrect goal name `cnav:help-config` instead of `cnav:config-help`
- Add missing `cnavAgentHelp` / `cnav:agent-help` assertions to HelpTextTest
- Add backward-compatibility default-parameter tests for HelpText and ConfigHelpText
- Add `agent-help` and `config-help` sections to README task reference

## 0.1.11

- Add `BuildTool` enum for build-tool-aware help text — Gradle users see `./gradlew cnavXxx -Pparam=value`, Maven users see `mvn cnav:goal -Dparam=value`
- Make `HelpText`, `AgentHelpText`, and `ConfigHelpText` accept a `BuildTool` parameter
- Gradle tasks and Maven Mojos now pass the correct build tool for contextual help output
- Set Maven plugin `goalPrefix` to `cnav` (previously derived as `code-navigator`)
- Add `test-project-maven/` for end-to-end Maven plugin testing
- Add Maven examples alongside Gradle in README.md Tasks section

## 0.1.10

- Add Maven plugin (`code-navigator-maven-plugin`) with full feature parity — all 17 goals available via `mvn cnav:<goal>`
- Restructure source layout to separate roots: `src/core/kotlin/` (shared), `src/gradle/kotlin/`, `src/maven/kotlin/`
- Extract shared Config data classes for all tasks (used by both Gradle and Maven parameter parsing)
- Extract `ClassDetailScanner` from `FindClassDetailTask` for reuse across build tools
- Configure Maven Central publishing with GPG signing, source jars, and Dokka javadoc
- Update release process in AGENTS.md for dual Gradle + Maven publishing

## 0.1.9

- Fix: cnavDsm returning empty results — rename `-Pdepth` to `-Pdsm-depth` to avoid Gradle built-in property collision
- Fix: stale `-Pdepth` references in README for cnavCallers/cnavCallees (should be `-Pmaxdepth`)
- Add integration test for DsmDependencyExtractor against real compiled Kotlin classes

## 0.1.8

- Port DSM (Dependency Structure Matrix) from dsm-plugin into `navigation` package
  - Bytecode scanning with `DsmDependencyExtractor` (ASM-based)
  - `DsmMatrixBuilder` with cyclic dependency detection
  - Text, HTML, JSON, and LLM output formats
  - `cnavDsm` task with `-Proot-package=`, `-Pdsm-depth=`, `-Pdsm-html=` properties
- Enable git rename tracking by default (`-M` flag), opt out with `-Pno-follow`
  - `GitLogParser` handles both full-path and brace rename syntax
- Add `cnavHelpConfig` task listing all `-P` configuration parameters with defaults
- Update HelpText, AgentHelpText, README, and AGENTS.md

## 0.1.7

- Add 5 git history analysis tasks (no compilation required):
  - `cnavHotspots` — files ranked by revision count and churn
  - `cnavCoupling` — temporal coupling between files
  - `cnavAge` — time since last change per file
  - `cnavAuthors` — distinct contributors per file
  - `cnavChurn` — lines added/deleted per file
- Add shared git infrastructure: `GitLogParser`, `GitLogRunner`
- Reorganize codebase into `navigation` (bytecode) and `analysis` (git history) subpackages
- Update JSON and LLM formatters with analysis output support
- Update `cnavHelp` and `cnavAgentHelp` with git task documentation

## 0.1.6

- Update README with `cnavAgentHelp` as primary agent entry point
- Add skill mention: agentHelp output can be used as starting point for a custom agent skill
- Add Maven plugin support to plan.md

## 0.1.5

- Add compact LLM output format (`-Pllm=true`) for token-efficient output across all tasks
- Wrap output with `---CNAV_BEGIN---` / `---CNAV_END---` markers for reliable extraction from Gradle stdout

## 0.1.4

- Wrap JSON output with markers to separate it from Gradle lifecycle noise

## 0.1.3

- Update AGENTS.md release process to include Gradle Plugin Portal publishing

## 0.1.2

- Add JSON output format (`-Pformat=json`) for all tasks
- Add `cnavAgentHelp` task with workflow guidance, JSON schemas, and jq examples
- Add `-Pprojectonly=true` flag to filter stdlib/JDK noise in cnavCallers, cnavCallees, cnavDeps
- Add reverse dependency view (`-Preverse=true`) for cnavDeps
- Add test source set support (`-Pincludetest=true`) for cnavInterfaces
- Fix: rename `-Pdepth` to `-Pmaxdepth` to avoid Gradle built-in property collision
- Refactor: extract CallTreeBuilder to separate tree resolution from formatting
- Add AGENTS.md with code structure principles
- Add plan.md with feature roadmap

## 0.1.1

- Refactor cache layer: atomic writes, corruption safety, shared freshness checking
- Add disk caching for call graph, symbol index, and interface registry
