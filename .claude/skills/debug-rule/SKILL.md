---
name: debug-rule
description: Diagnostic guide for troubleshooting rulii rules that aren't firing, returning unexpected PASS/FAIL/SKIP, or throwing exceptions — covers bindings, types, scope, tracing, and validation violations
user-invocable: true
---

# Debugging a Rule in rulii

Use this guide when a rule is not behaving as expected: wrong result, unexpected SKIP, missing violation, or an exception.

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

## Step 6 — Enable tracing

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
Rule result is unexpected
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
    └─ Other cause → enable tracing to find exact failure point
```
