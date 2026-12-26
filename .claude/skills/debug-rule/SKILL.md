---
name: debug-rule
description: Diagnostic guide for troubleshooting rulii rules that aren't firing, returning unexpected PASS/FAIL/SKIP, or throwing exceptions — start from a recorded trace; covers bindings, types, scope, listeners, and validation violations
user-invocable: true
---

# Debugging a Rule in rulii

Use this guide when a rule is not behaving as expected: wrong result, unexpected SKIP, missing violation, or an exception.

---

## Start here — record the run and read it

Do not guess and do not add print statements first. Run the same thing through a `TraceRecorder` (rulii 2.4) and read what
happened, with every value:

```java
import org.rulii.trace.record.RuleTrace;
import org.rulii.trace.record.TraceRecorder;

TraceRecorder recorder = TraceRecorder.builder().standard().values(true).build();

RuleTrace trace = recorder.run(ruleSet, age -> 17, email -> "ann");    // a rule, rule set, decision table or flow
System.out.println(trace);

RuleTrace fromService = recorder.capture(() -> orderService.price(order));   // whatever rules your own code runs
```

`run(...)` does not throw what the rules throw: it is in `trace.getException()`, and in the printed trace. Then look for these:

| In the trace | What it means | Go to |
|---|---|---|
| `SKIPPED  emailValid  (pre-condition false)`, `preCondition checkType(...) -> false` | the value has a type the validator does not check | Step 2 |
| `condition apply(age=17) -> false` | the condition saw 17: the value is wrong, or the rule is | Step 3 |
| `condition apply(age=null (default))` | no binding for the parameter `age`, by name or by type | Step 4 |
| `condition apply(age=20 (from agee))` | matched **by type** with a binding of another name. It works until a second binding of that type appears | Step 4 |
| `Multiple matches found for (Integer age)` | several bindings of the type and none of the name | Step 4 |
| `ERROR  boom  (error: ... <- IllegalStateException: down)` | the last cause is the real one | the code it names |
| `ruleFlow flow  (handled 1 exception)`, and more steps after it | a flow goes on after its exception handler: end the handler with `exit()` | the flow |
| the rule is not in the trace | the rule set stopped before it (`stopped after ...`), its pre-condition was false, or it is not a member | the rule set |
| a value `bound` inside a rule set or flow, and missing in `bindings at end` | it lived in the scope of that run. Bind the name before the run, or return it as the result | the caller |

For a decision table the trace has the inputs as read, each row's result and `matched <row>`.

---

## Step 1 — Identify the result status

Every `rule.run(ctx)` returns a `RuleResult`. Check it first:

```java
RuleResult result = rule.run(ctx);
System.out.println(result.status()); // PASS, FAIL or SKIPPED (an error is thrown as UnrulyException, not returned)
```

| Status | What happened |
|--------|--------------|
| `PASS` | preCondition ✓, condition ✓, then-actions ran |
| `FAIL` | preCondition ✓, condition ✗, otherwise ran |
| `SKIPPED` | preCondition returned `false`, so the rule was bypassed entirely |
| `ERROR` | A condition or action threw. `run()` never returns this status: it throws `UnrulyException`. A `RuleListener` sees it in `onRuleEnd` |

---

## Step 2 — Diagnose SKIPPED

SKIPPED means the **preCondition** returned false. For `ValueValidationRule` subclasses (all 48 built-ins) the preCondition is `checkType()`. It returns false for a value of an unsupported type. It also returns false for a `null` value when the rule was built with `.failOnNull(false)`. `MustBeDefinedRule` and `MustNotBeDefinedRule` have no preCondition and never skip.

**Common cause: type mismatch.**
```java
// Rule expects CharSequence, but binding holds a Boolean
bindings.bind("value", Boolean.class, true);
// → checkType() returns false → SKIP (no violation, no otherwise call)
```

**Fix:** Ensure the binding type matches `getSupportedTypes()` for the rule:
```java
// Check supported types (the validation rule object is the Rule's target)
ValueValidationRule target = rule.getTarget();
System.out.println(target.getSupportedTypes());  // e.g. [interface java.lang.CharSequence]

// Fix the binding type
bindings.bind("value", String.class, "hello");
```

**Custom rules:** If you have a `@PreCondition` method, add a print or debugger breakpoint there.

---

## Step 3 — Diagnose FAIL (unexpected)

Condition returned `false`. Verify what value is actually being seen:

```java
// 1. Print the binding value directly
System.out.println(bindings.getValue("fieldName", Object.class));

// 2. Test the condition in isolation
boolean result = rule.getCondition().isTrue(fieldName -> actualValue);
System.out.println("Condition result: " + result);

// 3. For validation rules: ask the rule object itself (it is the Rule's target)
ValueValidationRule vr = rule.getTarget();
System.out.println(vr.check(ctx, bindings.getValue("fieldName")));  // PASS, FAIL or SKIPPED; records no violation
```

**Null value:** Most rules return `false` from `isValid(null)` → FAIL. Check for nulls:
```java
Object val = bindings.getValue("fieldName");
System.out.println("Value is: " + val + " / type: " + (val == null ? "null" : val.getClass()));
```

---

## Step 4 — Diagnose missing binding (`UnrulyException`)

If you see `UnrulyException` wrapping `NoSuchBindingException`:

```
org.rulii.model.UnrulyException: Rule(notNullValidationRule) Pre-condition failed.
Caused by: org.rulii.bind.NoSuchBindingException: Binding with name [fieldName] does not exist
```

**Checklist:**
1. Is the binding name spelled exactly right? Bindings are case-sensitive.
2. Is it in the right scope? Check the active scope:
   ```java
   System.out.println(ctx.getBindings().getNames());
   ```
3. Was the binding added to the right `Bindings` instance? (Scoped vs standard)
4. For `Validators.binding("name")` — is the string the same as the binding name?

**Ordinary (non-validation) rules do not throw for a missing binding.** A parameter with no matching binding gets a default (`null`, or the `@Param(defaultValue = ...)`). So `condition((String name) -> name != null)` quietly FAILs. `condition((Integer age) -> age >= 18)` throws `UnrulyException` whose root cause is a `NullPointerException`, not `NoSuchBindingException`. In a class-based rule, an `Object`-typed parameter with no binding of that name matches every binding by type and fails with `BindingException: Multiple matches found`. In a lambda rule the same parameter gets `null`.

---

## Step 5 — Diagnose missing violation (ValidationRule ran but no violation recorded)

**Cause A:** You are reading a different `RuleViolations` than the one the rule wrote to. The rule's `otherwise()` takes the `RuleViolations` binding by name (`ruleViolations`), else by type. A `.validating()` RuleSet supplies its own when the caller bound none, and reports through the `ValidationException` it throws. If no `RuleViolations` is bound at all, the rule does not stay silent. It throws `UnrulyException` ("RuleViolations not defined..."):
```java
bindings.bind("ruleViolations", RuleViolations.class, new RuleViolations());
```

**Cause B:** The rule SKIPped (type mismatch) — see Step 2.

**Cause C:** The rule PASSed — the value actually satisfied the condition.

**Inspect violations after run:**
```java
RuleViolations violations = bindings.getValue("ruleViolations", RuleViolations.class);
violations.getViolations().forEach(v ->
    System.out.println(v.getErrorCode() + ": " + v.getErrorMessage()));
```

---

## Step 6 — Listen while the application runs

Add a listener to the `RuleContext` to trace every lifecycle event:

```java
Tracer tracer = Tracer.builder().build();
tracer.addListener(new RuleListener() {
    @Override
    public void onPreConditionCheck(Rule rule, Condition c, boolean result) {
        System.out.printf("[%s] preCondition = %b%n", rule.getName(), result);
    }
    @Override
    public void onGiven(Rule rule, Condition c, boolean result) {
        System.out.printf("[%s] condition = %b%n", rule.getName(), result);
    }
    @Override
    public void onRuleEnd(Rule rule, RuleResult result) {
        System.out.printf("[%s] result = %s%n", rule.getName(), result.status());
    }
    @Override
    public void onRuleError(Rule rule, Exception e) {
        System.out.printf("[%s] ERROR: %s%n", rule.getName(), e.getMessage());
    }
});

RuleContext ctx = RuleContext.builder()
        .with(bindings)
        .traceUsing(tracer)
        .build();
```

For a problem that only shows in production, watch for it instead: a `TraceWatch` records the runs you choose and hands
them to a listener.

```java
TraceRecorder live = TraceRecorder.builder().standard()
        .mask("password")                                       // recorded as ****
        .listener(new TraceListener() {
            @Override
            public void onTraceEnd(RuleTrace trace) {
                log.warn("{}", trace);
            }
        })
        .build();

TraceWatch watch = live.watch()
        .when(condition((String runName) -> runName.equals("pricingRules")))   // which runs to record
        .keepIf(condition((Exception exception) -> exception != null))         // which traces to keep
        .start();
// ... watch.close() when done
```

`mask` hides a value by its name, in the messages of exceptions and violations too. It does not recognise a part of the value or a
field of a masked object, and `trace.getException()` is the original exception: log the trace, not the exception.

While a recording or a watch is on, every rule call in the JVM is a little slower. Close it when the case is found.

---

## Step 7 — Inspect the rule definition

Print what the framework thinks the rule looks like:

```java
RuleDefinition def = rule.getDefinition();
System.out.println("Name:        " + def.getName());
System.out.println("Condition:   " + def.getConditionDefinition());
System.out.println("PreCond:     " + def.getPreConditionDefinition());
System.out.println("Parameters:  " + def.getConditionDefinition().getParameterDefinitions());
```

Parameter names come from the **LocalVariableTable** in bytecode. If names show as `arg0`, `arg1`, the class was compiled without debug info — check that `maven-compiler-plugin` does not have `<debuglevel>none</debuglevel>`.

---

## Decision Tree

```
Rule result is unexpected → record the run first (start here)
│
├─ SKIPPED?
│   └─ preCondition returned false
│       ├─ ValidationRule → type mismatch (checkType) → fix binding type
│       └─ Custom rule    → debug @PreCondition method
│
├─ FAIL (expected PASS)?
│   ├─ Check the actual binding value — null? wrong value?
│   ├─ Test condition in isolation: rule.getCondition().isTrue(x -> val)
│   └─ Multi-binding rule? Confirm ALL bindings are present and correct
│
├─ PASS (expected FAIL)?
│   └─ Condition logic may be inverted — test isValid() directly
│
├─ No violation recorded?
│   ├─ Rule SKIPped? → see SKIP branch
│   ├─ Reading a different RuleViolations than the rule wrote to? (none bound at all → UnrulyException, not silence)
│   └─ Rule PASSed? → value satisfied the condition
│
└─ UnrulyException?
    ├─ Caused by NoSuchBindingException → binding name wrong or missing (validation rules)
    ├─ Root cause NullPointerException → a parameter had no matching binding and got null
    ├─ "Multiple matches found" (BindingException) → parameter matched several bindings by type; name it after the binding
    ├─ "RuleViolations not defined" → bind a RuleViolations or use .validating()
    └─ Other cause → record the run (start here) and read the last cause
```
