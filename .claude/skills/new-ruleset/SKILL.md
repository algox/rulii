---
name: new-ruleset
description: Guide for creating a RuleSet in rulii — covers builder API, lifecycle hooks, input params, stop conditions, validating mode, async execution, and error handling
user-invocable: true
---

# Creating a RuleSet in rulii

Use this guide when the user asks to create, design, or explain a RuleSet.

If the rules look at the same facts and one of them decides (eligibility, routing, approvals, rates), write a decision table
instead, with its rows in a CSV or Markdown file: `/new-decision-table`.

## 1. Minimal RuleSet

```java
RuleSet<?> ruleSet = RuleSet.builder()
        .with("MyRuleSet")
        .rule(Rule.builder().name("Rule1").given(condition((Integer age) -> age >= 18)).build())
        .rule(Rule.builder().name("Rule2").given(condition((String email) -> email.contains("@"))).build())
        .build();

// Run with Bindings
Bindings bindings = Bindings.builder().standard();
bindings.bind(age -> 21);
bindings.bind(email -> "user@example.com");
RuleContext ctx = RuleContext.builder().build(bindings);
ruleSet.run(ctx);

// Or run with inline BindingDeclaration lambdas (parameter name becomes binding name)
ruleSet.run(age -> 21, email -> "user@example.com");
```

---

## 2. Builder API

```
RuleSet.builder()
  .with(name)                     // required — name must match [a-zA-Z$_][a-zA-Z0-9$_]*
  .with(name, description)        // optional description
  .description(...)               // set/override description after .with()
  .category("Pricing").tags("a")  // to find it in the registry
  .param(name, Type.class)        // declare required input (validated before run)
  .param(name, Type.class, false) // optional input
  .param(name, Type.class, defaultValueFunction) // optional with default
  .preCondition(condition)        // skip entire RuleSet if false
  .initializer(action)            // runs before any rule
  .rule(rule)                     // add a Rule or ValidationRule
  .rules(rule1, rule2, ...)       // add multiple at once
  .rule(index, rule)              // insert at position
  .stopCondition(condition)       // halt mid-execution when true
  .finalizer(action)              // runs after the rules, also when a rule throws; not when the preCondition is false
  .resultExtractor(function)      // customize what run() returns
  .errorHandler(function)         // handle any exception thrown once the RuleSet has started (section 8)
  .validating()                   // shortcut: adds RuleViolations param + throwing finalizer
  .build()
```

---

## 3. Lifecycle execution order

```
preCondition?  →  (false = no initializer, no rules, no finalizer; the resultExtractor still runs)
initializer?
  for each Rule:
    Rule.run(ctx)
    stopCondition?  →  (true = halt loop)
finalizer?
resultExtractor  →  (returns result to caller)
```

If any lifecycle step throws, the **errorHandler** is invoked instead of propagating directly.

---

## 4. Input Parameters

Declare expected bindings explicitly — the framework validates they exist before running:

```java
RuleSet<?> ruleSet = RuleSet.builder()
        .with("UserValidation")
        .param("name", String.class)               // required
        .param("age", Integer.class)               // required
        .param("email", String.class, false)       // optional, may be absent
        .param("role", String.class,               // optional with computed default
               Functions.function(() -> "GUEST"))
        .rule(...)
        .build();

// Pass values as BindingDeclaration lambdas — no Bindings object needed
ruleSet.run(name -> "Alice", age -> 30, email -> "alice@example.com");
```

---

## 5. Stop Conditions — `RuleSetConditions`

Use built-in stop conditions to control short-circuit behaviour:

```java
import org.rulii.ruleset.RuleSetConditions;

// Stop after first rule fails
.stopCondition(RuleSetConditions.stopWhenOneFails())

// Stop after first rule passes
.stopCondition(RuleSetConditions.stopWhenOnePasses())

// Stop after first fail OR first skip
.stopCondition(RuleSetConditions.stopWhenOneFailsOrSkipped())

// Stop after N passes / fails / skips
.stopCondition(RuleSetConditions.stopOnPassCount(2))
.stopCondition(RuleSetConditions.stopOnFailCount(3))
.stopCondition(RuleSetConditions.stopOnSkipCount(1))
```

Custom stop condition. Name the parameter `ruleSetStatus`, the reserved binding the status is bound under:

```java
.stopCondition(condition((RuleSetExecutionStatus ruleSetStatus) -> ruleSetStatus.getFailed().size() >= 1))
```

> With another parameter name the status is found by type. In a RuleSet that runs inside another RuleSet (a rule action
> calling `inner.run(ruleContext)`) two statuses are visible, and that fails with "Multiple matches found". The built-in
> `stopWhen...`/`stopOn...` conditions work there since 2.4.

Use `RuleSetConditions` as **preConditions** too:

```java
// Only run the RuleSet if all contained rules would pass
.preCondition(RuleSetConditions.allMustPass())

// Exactly one rule must pass (mutual exclusion)
.preCondition(RuleSetConditions.onlyOneCanPass())

// At least one must pass
.preCondition(RuleSetConditions.oneMustPass())

// None can pass
.preCondition(RuleSetConditions.noneCanPass())
```

---

## 6. Validation RuleSet — `.validating()`

The `.validating()` shortcut is the standard pattern for field-level validation:
- Adds a `ruleViolations` param with a `RuleViolations` default
- Installs a finalizer that throws `ValidationException` if any severe violations exist
- The default collector lives in the RuleSet's own scope and is gone when `run()` returns (2.3.0). It reaches you only through the `ValidationException`. WARNING and INFO violations do not throw. To read them, or to collect without an exception, pass your own collector: `ruleSet.run(..., ruleViolations -> myViolations)`.

```java
RuleSet<?> ruleSet = RuleSet.builder()
        .with("UserValidation")
        .param("name", String.class)
        .param("age", Integer.class)
        .rule(NotNullValidationRule.builder(binding("name")).build())
        .rule(MinValidationRule.builder(binding("age"), 18L).message("Must be 18+").build())
        .validating()    // <-- wires up RuleViolations + throwing finalizer
        .build();

try {
    ruleSet.run(name -> null, age -> 15);
} catch (ValidationException e) {
    List<RuleViolation> violations = e.getViolations().getViolations();
}
```

> **Note**: `ValidationRule` instances added via `.rule(validationRule)` automatically wrap in a `Rule`
> and write violations to the `ruleViolations` binding. Type mismatches → SKIP (no violation written).

---

## 7. Custom Result Extractor

By default `run()` returns the `RuleSetExecutionStatus` (pass/fail/skip lists). Override to return domain data:

```java
RuleSet<String> ruleSet = RuleSet.builder()
        .with("ClassifyRuleSet")
        .rule(...)
        .resultExtractor(Functions.function(
                (RuleSetExecutionStatus ruleSetStatus) -> ruleSetStatus.getPassed().isEmpty() ? "REJECTED" : "APPROVED"
        ))
        .build();

String decision = ruleSet.run(ctx);
```

---

## 8. Error Handling

Any exception thrown once the RuleSet has started triggers the error handler. It can come from the preCondition, the initializer, a rule (its condition or its actions), the stopCondition, the finalizer or the resultExtractor. A rule that returns `false` is a FAIL result, not an error. A missing required `param(...)` and a failing default value are raised before the handler applies. They always propagate as `UnrulyException`.

### Default behaviour
- `ValidationException` root cause → rethrown as-is
- Everything else → wrapped in `UnrulyException`

### Custom error handler
```java
.errorHandler(Functions.function((RuleContext ruleContext, RuleSet<?> ruleSet, RuleSetExecutionStatus ruleSetStatus, Exception ex) -> {
    log.error("RuleSet [{}] failed: {}", ruleSet.getName(), ex.getMessage());
    return null;   // swallow; return a value; or rethrow
}))
```

The handler can receive any subset of `(RuleContext, RuleSet<?>, RuleSetExecutionStatus, Exception)`.
Parameters are matched by name first, then by type. Declare only the ones you need and give them the
reserved names `ruleContext`, `ruleSet`, `ruleSetStatus`, `ex`. A parameter with another name is found by
type only, which fails with "Multiple matches found" when this RuleSet runs inside another RuleSet:

```java
// Minimal — just the exception
.errorHandler(Functions.function((Exception ex) -> {
    log.warn("Handled: {}", ex.getMessage());
    return "fallback";
}))
```

The exception is also accessible as the `"ex"` binding inside the handler's `RuleContext`.

---

## 9. Async Execution

```java
// runAsync returns CompletableFuture<T> of the RuleSet's own type: declare the result type, not RuleSet<?>
RuleSet<RuleSetExecutionStatus> ruleSet = RuleSet.builder().with("MyRuleSet").rule(...).build();

// Fire and forget
CompletableFuture<RuleSetExecutionStatus> future = ruleSet.runAsync(ctx);

// With timeout: the future then fails with TimeoutException
CompletableFuture<RuleSetExecutionStatus> bounded = ruleSet.runAsync(ctx, 5, TimeUnit.SECONDS);

future.thenAccept(status -> System.out.println("Passed: " + status.getPassed().size()));
```

---

## 10. Copy / Mutate an existing RuleSet

```java
// Build from an existing RuleSet. Copies name, description, params, hooks, result extractor,
// error handler and rules, and since 2.4 category and tags (tags(...) adds to them).
RuleSetBuilder copy = RuleSet.builder().with(existingRuleSet);

// Add or replace rules, then rebuild
copy.rule(newRule).build();
```

---

## Common Mistakes

| Mistake | Fix |
|---------|-----|
| Condition returning `false` triggers error handler | It does NOT. `false` is a FAIL result. Only an exception does: from a rule, the preCondition, initializer, stopCondition, finalizer or resultExtractor |
| Forgetting `.validating()` when using `ValidationRule` | Without it there is no `ruleViolations` binding: the first failing validation rule throws `UnrulyException` ("RuleViolations not defined"). Add `.validating()`, or pass your own collector (`run(..., ruleViolations -> myViolations)`) to collect without throwing |
| Passing a `Bindings` object as a single lambda arg | Pass individual `BindingDeclaration` lambdas: `run(age -> 21, name -> "x")` |
| Wrong-type binding for a `ValidationRule` | Type mismatch → SKIP (no violation). Use correct type or the rule silently skips |
| Missing binding for a `ValidationRule` | `NoSuchBindingException` → wrapped in `UnrulyException`. Use `param()` to declare required inputs |
