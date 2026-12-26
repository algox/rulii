[rulii Maven Central]:https://central.sonatype.com/artifact/org.rulii/rulii
[Apache 2.0 License]:https://opensource.org/licenses/Apache-2.0

# _rulii_
**A lightweight, lambda-based business rule engine for Java 17+** <br/>
<sub> _100% Java_ &middot; _Zero dependencies_ &middot; _Declarative & Functional_ &middot; _Decision tables_ &middot; _RuleFlow orchestration_ &middot; _48 built-in validators_ &middot; _Scripting support_ &middot; _Spring support_ </sub>

---

[![License](https://img.shields.io/badge/license-Apache%202.0-orange.svg)][Apache 2.0 License]
[![Maven Central Version](https://img.shields.io/maven-central/v/org.rulii/rulii)][rulii Maven Central]
[![Javadoc](https://javadoc.io/badge2/org.rulii/rulii/javadoc.svg)](https://javadoc.io/doc/org.rulii/rulii/latest)
![Build](https://github.com/algox/rulii/actions/workflows/maven.yml/badge.svg)
[![codecov](https://codecov.io/gh/algox/rulii/branch/develop/graph/badge.svg)](https://codecov.io/gh/algox/rulii)

---

**📖 Official documentation at [rulii.org](https://rulii.org)**

**🧪 Sample projects at [rulii-samples](https://github.com/algox/rulii-samples)**

**🔎 See every rule of a running application in the [explorer demo](https://rulii.org/demo/index.html)**

---

## Quick Start

Add `org.rulii:rulii:2.3.0` to your build ([Maven and Gradle](#getting-started)), then write a rule and run it:

```java
import org.rulii.rule.Rule;
import org.rulii.rule.RuleResult;

import static org.rulii.model.action.Actions.action;
import static org.rulii.model.condition.Conditions.condition;

public class Quickstart {

    public static void main(String[] args) {
        Rule freeShipping = Rule.builder()
                .name("FreeShippingRule")
                .description("Orders of 100 or more ship free.")
                .given(condition((Double total) -> total >= 100))
                .then(action((Double total) -> System.out.println("Free shipping on " + total)))
                .otherwise(action(() -> System.out.println("Standard shipping")))
                .build();

        RuleResult result = freeShipping.run(total -> 120.0);

        System.out.println(result.status());   // PASS
    }
}
```

It prints `Free shipping on 120.0` and `PASS`. The rule finds its `total` by parameter name, and the only jar on
the classpath is rulii.

---

## Table of Contents

- [Quick Start](#quick-start)
- [What is it?](#what-is-it)
- [Why rulii?](#why-rulii)
- [What's New in 2.4.0](#whats-new-in-240)
- [Getting Started](#getting-started)
- [Writing Rules](#writing-rules)
- [Writing RuleSets](#writing-rulesets)
- [Writing Decision Tables](#writing-decision-tables)
- [Writing RuleFlows](#writing-ruleflows)
- [Built-in Validators](#built-in-validators)
- [Scripting Support](#scripting-support)
- [Testing Rules](#testing-rules)
- [Spring Integration](#spring-integration)
- [Claude Code Skills](#claude-code-skills)
- [Documentation](#documentation)
- [Contributing](#contributing)

---

## What is it?

_rulii_ is a rule engine that organizes business logic through a set of rules, each consisting of a condition and
one or more actions. Rules run against named, typed data (Bindings), evaluate their conditions, and trigger actions
when those conditions are met.

This promotes a clean separation between business logic and data — making rules easy to test, reuse, and change
independently of application code. It is particularly useful for data validation, qualification workflows,
pricing logic, and any scenario where decisions are driven by a configurable set of conditions.

---

## Why rulii?

Business rules are the code that changes most, and they usually end up buried in the business tier, where a small
change has a large blast radius. rulii gives them a place of their own.

- **Rules are first-class citizens.** Each rule is isolated, so it can be found, changed and tested on its own.
- **Plain Java.** A rule is a class or a few lambdas. The compiler checks it, the debugger steps through it and
  JUnit tests it. There is no rule language to learn and no server to run.
- **Predictable.** Rules run in the order you give them. No inference engine decides what fires next.
- **One engine for rules, flows and validation.** Rule sets, rule flows and Bean Validation constraints all run on
  the same engine.
- **Visible.** [rulii-explorer](https://github.com/algox/rulii-explorer) shows every rule, rule set, decision table and
  flow of a running application in plain English.

rulii does not do inference, and it does not read DMN models. If you need those, Drools is the right tool.

The full story, and how rulii compares with plain Java, Drools, Easy Rules and Hibernate Validator, is on the
[Why rulii](https://rulii.org/why/) page.

---

## What's New in 2.4.0

- **Decision tables.** When several facts together decide the answer, write the cases as rows, and keep them in a CSV or
  Markdown file. See [Writing Decision Tables](#writing-decision-tables).
- **A test kit.** [rulii-test](https://github.com/algox/rulii-test) is a new library: assertions on what happened inside
  a run, test cases as a table, and which rules your tests never tried. See [Testing Rules](#testing-rules).
- **A trace recorder.** `TraceRecorder` records a run as a tree: what ran, with which values, and what it changed. A watch
  records only the runs you choose, for production.
- **Rules in YAML and metrics**, with [rulii-spring](https://github.com/algox/rulii-spring).
- **Functions that scripts share**, declared once with `ScriptProcessorManager.init(...)`, and `import` in Java scripts.

A few things behave differently: `NaN` fails the numeric validators, an apostrophe in a message is just text, and
`ctx.x += 5` in a Java script no longer compiles (it used to set `x` to 5). The [changelog](change-log.md) lists them all.

> **Coming from 2.2 or earlier?** A rule flow goes on after its flow-level exception handler (since 2.3.0). Nothing
> fails: the flow returns a result worked out without the step that failed. Look at your handlers, and end them with
> `exit()` where the next steps make no sense.

---

## Getting Started

**Maven**
```xml
<dependency>
    <groupId>org.rulii</groupId>
    <artifactId>rulii</artifactId>
    <version>2.3.0</version>
</dependency>
```

**Gradle**
```groovy
implementation 'org.rulii:rulii:2.3.0'
```

**Using more than one rulii library?** Import the [rulii-bom](https://github.com/algox/rulii-bom) once and
drop the versions. It pins a matching set of all the rulii libraries:

```xml
<dependencyManagement>
    <dependencies>
        <dependency>
            <groupId>org.rulii</groupId>
            <artifactId>rulii-bom</artifactId>
            <version>2.3.0</version>
            <type>pom</type>
            <scope>import</scope>
        </dependency>
    </dependencies>
</dependencyManagement>
```

---

## Writing Rules

Rules can be written declaratively (annotation-based) or functionally (lambda-based). Both styles are fully supported.

**[More examples here](https://github.com/algox/rulii-samples)**

### Declaratively

```java
@Rule
@Description("Validates that fromDate is before toDate.")
public class ConsistentDateRule {

    @PreCondition
    public boolean check(LocalDate fromDate, LocalDate toDate) {
        return fromDate != null && toDate != null;
    }

    @Given
    public boolean isValid(LocalDate fromDate, LocalDate toDate) {
        return fromDate.isBefore(toDate);
    }

    @Otherwise
    public void otherwise(LocalDate fromDate, LocalDate toDate, RuleViolations violations) {
        violations.add(RuleViolation.builder().build("consistentDateRule", "errorCode.100",
                "fromDate [" + fromDate + "] must be before toDate [" + toDate + "]"));
    }
}

Rule rule = Rule.builder().build(ConsistentDateRule.class);
```

### Functionally

```java
Rule rule = Rule.builder()
        .name("consistentDateRule")
        .description("Validates that fromDate is before toDate.")
        .preCondition(condition((LocalDate fromDate, LocalDate toDate) -> fromDate != null && toDate != null))
        .given(condition((LocalDate fromDate, LocalDate toDate) -> fromDate.isBefore(toDate)))
        .otherwise(action((LocalDate fromDate, LocalDate toDate, RuleViolations violations) ->
                violations.add(RuleViolation.builder().build("consistentDateRule", "errorCode.100",
                        "fromDate [" + fromDate + "] must be before toDate [" + toDate + "]"))))
        .build();
```

### Running a Rule

```java
Bindings bindings = Bindings.builder().standard();
bindings.bind("fromDate", LocalDate.of(1980, Month.JANUARY, 1));
bindings.bind("toDate", LocalDate.now());
bindings.bind("violations", new RuleViolations());

RuleResult result = rule.run(bindings);

if (result.status().isPass()) {
    // Rule passed
} else {
    // Rule failed
}
```

---

## Writing RuleSets

Group related rules into a `RuleSet` for reuse and clean execution:

```java
import static org.rulii.validation.rules.Validators.*;

RuleSet<RuleViolations> ruleSet = RuleSet.builder()
        .with("userValidation")
        .rule(notNull(binding("username")).build())
        .rule(notBlank(binding("username")).build())
        .rule(size(binding("username"), 3, 50).build())
        .rule(email(binding("email")).build())
        .rule(min(binding("age"), 18L).message("Must be 18 or older").build())
        .rule(Rule.builder().build(ConsistentDateRule.class))
        .resultExtractor(RuleViolations.class, function((RuleViolations violations) -> violations))
        .build();

Bindings bindings = Bindings.builder().standard();
bindings.bind("username", "alice");
bindings.bind("email", "alice@example.com");
bindings.bind("age", 25);
bindings.bind("fromDate", LocalDate.of(1999, Month.JANUARY, 1));
bindings.bind("toDate", LocalDate.now());
bindings.bind("violations", new RuleViolations());

RuleViolations violations = ruleSet.run(bindings);

if (violations.hasErrors()) {
    throw new ValidationException(violations);
}
```

The result type is part of the rule set's definition (`getDefinition().getResultType()`), next to its input
parameters. State it with `resultExtractor(Class, Function)` or `resultType(Type)`; when you don't, it is derived
from the extractor's declared return type, a rule set without an extractor returns its `RuleSetExecutionStatus`,
and a script or generic lambda leaves it unknown. The type is a declaration, not a cast: nothing is converted at
run time, but a stated type that contradicts the extractor fails at `build()`.

---

## Writing Decision Tables

**New in 2.4.0** — a `DecisionTable` holds one row for each case, the conditions on the left and the results on the right.
The builder has the columns, a file has the rows:

```java
DecisionTable shipping = DecisionTable.builder()
    .with("shipping")
    .hitPolicy(HitPolicy.UNIQUE)
    .input("country", String.class)
    .input("member", Boolean.class)
    .input("total", BigDecimal.class)
    .output("carrier", String.class)
    .output("fee", BigDecimal.class)
    .rowsFrom("classpath:pricing/shipping.md")      // or a .csv
    .build();

Decision decision = shipping.run(country -> "CA", member -> false, total -> new BigDecimal("150"));
decision.get("carrier");                            // "GROUND"
```

`shipping.md`:

```markdown
| id     | country     | member | total  | carrier | fee   |
|--------|-------------|--------|--------|---------|-------|
| member | CA, US      | true   | -      | EXPRESS | 0.00  |
| free   | CA, US      | false  | >= 100 | GROUND  | 0.00  |
| home   | CA, US      | false  | < 100  | GROUND  | 9.90  |
| abroad | not(CA, US) | -      | -      | AIR     | 24.90 |
```

Mistakes in a cell, and rows that overlap, are found when the table is built. A table is a `RuleSet`, so it runs in a flow
and is listed in the registry like one. The [documentation](https://rulii.org/core/decision-tables/) has the cells, the hit
policies and what happens when no row matches.

---

## Writing RuleFlows

**New in 2.0.0** — a `RuleFlow` orchestrates Rules, RuleSets, and other RuleFlows into a single executable
pipeline. Flows support conditional branches, loops, scoped bindings, exception handling, and a returned result:

```java
RuleFlow<BigDecimal> flow = RuleFlow.builder()
        .name("orderFlow")
        .bind(price -> BigDecimal.ZERO)
        .run(userValidationRuleSet, spec -> spec.as("violations"))
        .when(condition((RuleViolations violations) -> !violations.hasErrors()), body -> body
                .run(pricingRuleSet, spec -> spec.as("price")))
        .forEach(function((Order order) -> order.getItems()), "item", body -> body
                .run(itemDiscountRule))
        .onException(UnrulyException.class, handler -> handler
                .bind(price -> BigDecimal.ZERO))
        .returning(BigDecimal.class, function((BigDecimal price) -> price))
        .build();

BigDecimal price = flow.run(bindings);
```

As for a rule set, the result type is part of the flow's definition: `returning(Class, Function)` states it,
`resultType(Type)` states it on its own (for a script extractor, or a flow whose result comes from `exit` steps),
and `returning(Function)` derives it from the extractor. A flow without `returning` returns its `RuleContext` and
has no result type. A stated type that contradicts the extractor or an `exit` extractor fails at `build()`.

Steps can be configured individually — bind the result to a name (`as`), pass step-scoped parameters (`with`),
or attach a step-level exception handler (`onException`):

```java
.run(rule, spec -> spec.as("result")
                       .with(threshold -> 10)
                       .onException(UnrulyException.class, b -> b.bind(result -> false)))
```

Long-running steps can run concurrently with `asyncRun` — results are bound as `CompletableFuture`s and
awaited with `await` / `awaitAll` / `awaitAny`:

```java
RuleFlow<?> flow = RuleFlow.builder()
        .name("parallelChecks")
        .asyncRun(creditCheckRuleSet, spec -> spec.as("creditFuture"))
        .asyncRun(fraudCheckRuleSet, spec -> spec.as("fraudFuture"))
        .awaitAll("creditFuture", "fraudFuture")
        .build();
```

See the [changelog](change-log.md) for the full RuleFlow feature list.

---

## Built-in Validators

rulii ships with **48 built-in validation rules** accessible via the `Validators` static factory.
Use `Validators.binding("name")` to reference a named binding, or `Validators.value(obj)` for a constant.

```java
import static org.rulii.validation.rules.Validators.*;

// String validators
alpha(binding("code")).build()
alphaNumeric(binding("username")).build()
notBlank(binding("name")).build()
size(binding("bio"), 0, 500).build()
email(binding("email")).build()
pattern(binding("zip"), "\\d{5}").build()
upperCase(binding("countryCode")).build()

// Numeric validators
min(binding("age"), 18L).message("Must be 18 or older").build()
max(binding("quantity"), 100L).build()
positive(binding("price")).build()
digits(binding("score"), 3, 2).build()   // max 3 integer digits, 2 fractional

// Date/time validators
past(binding("birthDate")).build()
future(binding("expiryDate")).build()
futureOrPresent(binding("startDate")).build()

// Collection validators
notEmpty(binding("items")).build()
size(binding("tags"), 1, 10).build()
in(binding("status"), List.of("ACTIVE", "PENDING", "CLOSED")).build()

// Null / equality validators
notNull(binding("id")).build()
assertEquals(binding("confirmPassword"), binding("password")).build()
```

Full validator reference:

| Method | Description |
|---|---|
| `alpha(fn)` | Only alphabetic characters |
| `alphaNumeric(fn)` | Only alphanumeric characters |
| `ascii(fn)` | Only ASCII characters |
| `assertTrue(fn)` | Must be `true` |
| `assertFalse(fn)` | Must be `false` |
| `assertEquals(fn, expected)` | Must equal expected value |
| `assertNotEquals(fn, unexpected)` | Must not equal value |
| `blank(fn)` | Must be blank (null or whitespace) |
| `codePointLength(fn, min, max)` | Number of Unicode code points within [min, max] (2.2) |
| `decimal(fn)` | Must be a valid decimal number |
| `digits(fn, maxInt, maxFrac)` | Max integer and fractional digit counts |
| `durationMin(fn, min)` | `Duration` must be ≥ min (2.2) |
| `durationMax(fn, max)` | `Duration` must be ≤ max (2.2) |
| `ean(fn)` | Must be an EAN-13 or EAN-8 barcode number (2.2) |
| `email(fn)` | Must be a valid email address |
| `endsWith(fn, suffixes...)` | Must end with one of the given suffixes |
| `fileExists(fn)` | Must be a path to an existing file |
| `future(fn)` | Date/time must be in the future |
| `futureOrPresent(fn)` | Date/time must be in the future or present |
| `in(fn, collection)` | Must be contained in the collection |
| `isbn(fn)` | Must be an ISBN-10 or ISBN-13 (2.2) |
| `lowerCase(fn)` | Must be all lower-case |
| `luhnCheck(fn)` | Digits must pass the Luhn check (2.2) |
| `max(fn, max)` | Numeric value must be ≤ max |
| `decimalMax(fn, max)` | Decimal value must be ≤ max |
| `min(fn, min)` | Numeric value must be ≥ min |
| `decimalMin(fn, min)` | Decimal value must be ≥ min |
| `mod10Check(fn)` | Digits must pass a modulo 10 check (2.2) |
| `mod11Check(fn)` | Digits must pass a modulo 11 check (2.2) |
| `negative(fn)` | Must be strictly negative |
| `negativeOrZero(fn)` | Must be negative or zero |
| `normalized(fn)` | Must be in a Unicode normalization form, NFC by default (2.2) |
| `notBlank(fn)` | Must not be blank |
| `notEmpty(fn)` | Collection/String/Array must not be empty |
| `notNull(fn)` | Must not be null |
| `isNull(fn)` | Must be null |
| `numeric(fn)` | Must be a numeric string |
| `past(fn)` | Date/time must be in the past |
| `pastOrPresent(fn)` | Date/time must be in the past or present |
| `pattern(fn, regex)` | Must match the given regex |
| `positive(fn)` | Must be strictly positive |
| `positiveOrZero(fn)` | Must be positive or zero |
| `size(fn, min, max)` | Size must be within [min, max] |
| `startsWith(fn, prefixes...)` | Must start with one of the given prefixes |
| `uniqueElements(fn)` | Collection must hold no element twice (2.2) |
| `upperCase(fn)` | Must be all upper-case |
| `url(fn)` | Must be a valid URL; `protocol`, `host`, `port` and `regexp` options since 2.2 |
| `uuid(fn)` | Must be a UUID in its canonical form (2.2) |

Every value rule can say what it checks: `Validators.size(binding("code"), 3, 20).describe()` returns
`code size must be between 3 and 20`, and a rule built without a description uses that text.

---

## Scripting Support

As of **1.2.0**, rules can be backed by scripts via any JSR-223 compatible engine (JavaScript, Groovy, etc.).

```java
// Build a script
Script<Boolean> script = Script.builder()
        .with("js", "age >= 18")
        .param("age", Integer.class)
        .build();

// Wrap it in a Condition
Condition condition = Condition.builder().build(script);

// Run it
Bindings bindings = Bindings.builder().standard();
bindings.bind("age", 21);

RuleContext ctx = RuleContext.builder().build(bindings);
boolean result = condition.isTrue(age -> 21);  // true
```

Scripts have full access to all named bindings and integrate seamlessly with Rules and RuleSets.
The bindings are exposed to the script as `ctx` (configurable through `ScriptOptions`).

With GraalJS, Java bean properties read as plain properties since **2.1.0**: `ctx.person.name` instead of
`ctx.person.getName()`, `ctx.person.active` for `isActive()`, and assignment calls the setter.
`Script.getSourceText()` returns the text as written, before any `${...}` placeholders were resolved;
`getScript()` is the text the compiler saw.

**Jakarta Expression Language** is a scripting language since **2.2.0**, registered as `jakarta-el` (alias
`jel`) when the EL API and an implementation such as Expressly or Tomcat's `tomcat-embed-el` are on the
classpath. Scripts use EL's own delimiters, and bindings are reachable through `ctx` or as bare identifiers:

```java
Script<Boolean> script = Script.builder().with("jakarta-el", "#{ctx.age >= 18}").build();
```

The plain `el` name stays what rulii-spring registers under it, Spring Expression Language, so XML rules
declared with `language="el"` keep their meaning.

**Default language.** A script that names no language is compiled in the process-wide default, declared with
`ScriptProcessorManager.setDefaultLanguage("js")` or the system property `rulii.script.defaultLanguage`; with
neither set, `Script.builder().build("age >= 18")` fails naming both. `ScriptProcessorManager.getAvailableLanguages()`
lists what can be compiled right now.

**GraalJS context reuse** (since **2.3.0**, opt-in). Every JavaScript evaluation runs in a JavaScript context of
its own, created for it and closed after it; creating the context is nearly all of what the evaluation costs
(about 127 µs against a few microseconds for the script). A `GraalJsScriptProcessorFactory` given
`GraalJsPoolOptions`, or any GraalJS factory when `-Drulii.script.graaljs.reuseContexts=true`, keeps a pool of
contexts instead and an evaluation costs about 6 µs:

```java
ScriptProcessorManager.getInstance().register(
        new GraalJsScriptProcessorFactory("js", "ctx", GraalJsPoolOptions.DEFAULT));
```

Scripts give what they give without reuse: what a script declares ends with it, and a global it leaves behind
is removed before the context is used again. The one thing not undone is a change made inside a built-in
(`String.prototype.shout = ...`), which later scripts in that context see until it is retired; that is why
reuse is not the default. `GraalJsPoolOptions` sets how many contexts are kept and when one is retired (idle
time, age, number of uses), `discardContexts()` on the factory retires them all at once, and
`getPoolStatistics()` reports what the pool has done.

**Optimising another script engine.** Any JSR-223 engine works through `JSR223ScriptProcessor`, which asks the
engine for new bindings (`ScriptEngine.createBindings()`) for every evaluation, so that no script sees what
another left behind. For an engine whose bindings are a plain map that costs nothing. For an engine whose
bindings carry a whole language environment it is most of the bill: on Nashorn 15.4 an evaluation costs about
33 µs, about 30 µs of it the new bindings, while the compiled script alone runs in well under a microsecond when
the bindings are kept. Keeping bindings between evaluations is therefore where the speed is, and the pool that
does it for GraalJS (`GraalJsContextPool`) is ordinary bookkeeping that would suit any engine. What does not
carry over, and has to be answered per engine before bindings are kept:

- **What a script leaves behind.** In both Nashorn and GraalJS a top-level `var` or function of a compiled script
  stays in kept bindings and cannot be removed through the JSR-223 API, and in GraalJS a top-level `let` or
  `const` makes the script fail the second time. GraalJS reuse runs the script through `eval` inside a function
  to keep declarations local; on an engine that compiles to bytecode that gives the compiled script away.
- **Threads.** JSR-223 leaves thread safety to the engine. GraalJS allows one thread at a time in a context;
  Nashorn ran several threads on one engine with bindings each.
- **Results that belong to the bindings.** A script can hand back an object of its language (a function, say)
  that stops working when its bindings are closed or reused; see `JSR223ScriptProcessor.isContextReleasable`.

To do it for an engine, subclass `JSR223ScriptProcessor` (`buildContext`, `releaseContext`,
`isContextReleasable`) and register a `ScriptProcessorFactory` that hands it out; `GraalJsScriptProcessor` is
the worked example.

---

## Testing Rules

A rule set can return the right answer for the wrong reason. [rulii-test](https://github.com/algox/rulii-test) runs your rules
and records what each of them did:

```java
RuleTrace trace = Ruler.run(leaveRequest, days -> 7, balance -> 3, noticeDays -> 30, teamAway -> 0);

assertThat(trace).threw(ValidationException.class).hasViolation("leave.balance");
assertThat(trace).rule("balanceCovers").failed().ranOtherwise();
```

The recording is part of rulii itself. When a rule says something you did not expect, print the run:

```java
TraceRecorder recorder = TraceRecorder.builder().standard().values(true).build();
System.out.println(recorder.run(shipping, country -> "CA", member -> false, total -> new BigDecimal("150")));
```

See [Testing](https://rulii.org/testing/recorded-runs/) and the [trace recorder](https://rulii.org/advanced/trace-recorder/).

---

## Spring Integration

[rulii-spring](https://github.com/algox/rulii-spring) brings rulii into the Spring ecosystem:

- Auto-configuration of rulii options
- Automatic rule discovery via `@RuleScan`
- Spring-managed beans injected directly into rules
- Externalize rule messages via `application.yaml` / `application.properties`
- Default parameter values using Spring's conversion system
- Rules, RuleSets, decision tables and RuleFlows declared in YAML, JSON or XML, with SpEL, JavaScript or Java expressions,
  `${property:default}` placeholders, categories and tags
- Metrics of your rules through Micrometer

[rulii-explorer](https://github.com/algox/rulii-explorer) adds a read-only Actuator endpoint and a browser UI that
browses, searches and visualises the rules, rule sets, decision tables and rule flows of a running application. It can also
be served without Spring Boot.

**Maven**
```xml
<dependency>
    <groupId>org.rulii</groupId>
    <artifactId>rulii-spring</artifactId>
    <version>2.3.0</version>
</dependency>
```

**Gradle**
```groovy
implementation 'org.rulii:rulii-spring:2.3.0'
```

```java
@Configuration
@RuleScan(scanBasePackages = "com.example.rules")
public class RuleConfig {

    @Bean
    public RuleSet<?> validationRules(RuleRegistry ruleRegistry) {
        return RuleSet.builder()
                .with("validationRules")
                .rule(ruleRegistry.getRule(ConsistentDateRule.class))
                .build();
    }
}
```

See the [rulii-spring repository](https://github.com/algox/rulii-spring) and the
[Spring Boot sample](https://github.com/algox/rulii-samples/tree/develop/spring-boot-sample) for full details.

---

## Claude Code Skills

This project ships with [Claude Code](https://claude.ai/code) skills that assist with common development tasks.
If you have Claude Code installed, invoke any skill with its slash command from within the project directory.

| Skill | Command | What it does |
|---|---|---|
| New Rule | `/new-rule` | Step-by-step guide for creating a Rule — lambda and class-based styles, conditions, actions, preConditions, and running rules manually |
| New RuleSet | `/new-ruleset` | Full RuleSet builder API — lifecycle hooks, input params, stop conditions, `.validating()` mode, async execution, and error handling |
| New Decision Table | `/new-decision-table` | When a table beats separate rules, cell syntax, hit policies, defaults, rows from Markdown or CSV files, scripts in cells, and testing the bands |
| New RuleFlow | `/new-ruleflow` | Full RuleFlow pipeline API — bind/run/apply/execute steps, step specs (`as`/`with`/`onException`), `when`/`forEach`/`scope` containers, early exit, async steps (`asyncRun`/`await`), exception handling, and custom containers |
| New Validation Rule | `/new-validation-rule` | Creates a custom `ValueValidationRule` with its companion builder — covers supported types, `isValid()` logic, violation customisation, and the full checklist |
| Write Test | `/write-test` | Testing rules with JUnit 6: recorded runs with assertions, tables of cases and rule coverage (`rulii-test`), PASS/FAIL/SKIP scenarios, missing-binding cases, validation exceptions, and JUnit ambiguity workarounds |
| Debug Rule | `/debug-rule` | Diagnostic guide for rules that produce the wrong result — records the run and reads the trace, then walks through SKIP (type mismatch), missing bindings, missing violations, and listeners |

### Using the skills in your own project

Since you'll typically reference rulii as a dependency rather than working in this repo directly,
copy the skills into your own project's `.claude/skills/` directory:

```bash
cp -r <path-to-rulii>/.claude/skills/new-rule        .claude/skills/
cp -r <path-to-rulii>/.claude/skills/new-ruleset      .claude/skills/
cp -r <path-to-rulii>/.claude/skills/new-decision-table .claude/skills/
cp -r <path-to-rulii>/.claude/skills/new-ruleflow     .claude/skills/
cp -r <path-to-rulii>/.claude/skills/new-validation-rule .claude/skills/
cp -r <path-to-rulii>/.claude/skills/write-test       .claude/skills/
cp -r <path-to-rulii>/.claude/skills/debug-rule       .claude/skills/
```

Once copied, run `claude` from your project root — skills in `.claude/skills/` are discovered automatically.

### Prerequisites

Install Claude Code:
```bash
npm install -g @anthropic-ai/claude-code
```

---

## Documentation

**[Full documentation at rulii.org](https://rulii.org)**

- [Getting Started](https://rulii.org/getting-started/introduction/)
- [What's New](https://rulii.org/getting-started/whats-new/) · [Release history](https://rulii.org/getting-started/release-history/) · [Changelog](change-log.md)
- [Spring integration docs](https://rulii.org/spring/introduction/)
- [Javadoc](https://javadoc.io/doc/org.rulii/rulii/latest)
- [Sample projects](https://github.com/algox/rulii-samples)

| Section | Pages |
|---|---|
| **Getting Started** | [Introduction](https://rulii.org/getting-started/introduction/) · [Installation](https://rulii.org/getting-started/installation/) · [Core Concepts](https://rulii.org/getting-started/core-concepts/) · [What's New](https://rulii.org/getting-started/whats-new/) |
| **Core** | [Bindings](https://rulii.org/core/bindings/) · [Rules (Functional)](https://rulii.org/core/lambda-rules/) · [Rules (Declarative)](https://rulii.org/core/annotation-rules/) · [RuleSets](https://rulii.org/core/rulesets/) · [Decision Tables](https://rulii.org/core/decision-tables/) · [RuleFlows](https://rulii.org/core/ruleflow/) |
| **Validation** | [Built-in Validators](https://rulii.org/validation/validation-rules/) · [RuleViolations](https://rulii.org/validation/rule-violations/) · [Custom Validation](https://rulii.org/validation/custom-validation/) |
| **Advanced** | [Condition Composition](https://rulii.org/advanced/condition-composition/) · [Scripting](https://rulii.org/advanced/scripting/) · [Async Execution](https://rulii.org/advanced/async-execution/) · [Rule Tracing](https://rulii.org/advanced/rule-tracing/) · [Trace Recorder](https://rulii.org/advanced/trace-recorder/) |
| **Testing** | [Recorded Runs](https://rulii.org/testing/recorded-runs/) · [Scenario Tables](https://rulii.org/testing/scenario-tables/) · [Rule Coverage](https://rulii.org/testing/rule-coverage/) |
| **Spring** | [Spring Introduction](https://rulii.org/spring/introduction/) · [Auto-Configuration](https://rulii.org/spring/auto-configuration/) · [Rule Scanning](https://rulii.org/spring/rule-scanning/) · [Rules in YAML](https://rulii.org/spring/yaml-rules/) · [Metrics](https://rulii.org/spring/metrics/) |

---

## Contributing

Contributions are welcome! Please open an issue first to discuss what you'd like to change.

1. Fork the repo
2. Create a feature branch (`git checkout -b feature/my-feature`)
3. Commit your changes
4. Push and open a pull request against `develop`

All PRs must pass the full test suite (`mvn test`) before review.

The details are in [CONTRIBUTING.md](CONTRIBUTING.md). Questions go in
[Discussions](https://github.com/algox/rulii/discussions); security problems are reported privately, see
[SECURITY.md](SECURITY.md).

---

_Licensed under the [Apache 2.0 License]._
