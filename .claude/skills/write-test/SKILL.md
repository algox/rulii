---
name: write-test
description: Guide for testing rulii rules with JUnit 6 — recorded runs with assertions, tables of cases and rule coverage (rulii-test), test structure, known JUnit overload ambiguities, PASS/FAIL/SKIPPED patterns, ValidationRule test patterns, and missing-binding test patterns
user-invocable: true
---

# Writing Tests in rulii

Use this guide when writing JUnit 6 tests for rules, validation rules, RuleSets, bindings, or any other rulii component.

In the rulii project, tests live in `src/test/java/org/rulii/tests/`.

---

## Which kind of test?

| You want to test | Use |
|---|---|
| rules of an application | `rulii-test` (2.4), below: a recorded run with assertions, or a table of cases |
| one condition, action or plain rule | `run(...)` and JUnit, from section 1 on |
| rulii itself | sections 1 to 8: rulii cannot depend on its test kit |

```xml
<dependency>
    <groupId>org.rulii</groupId>
    <artifactId>rulii-test</artifactId>
    <version>${rulii.version}</version>
    <scope>test</scope>
</dependency>
```

### One case, and what happened inside

`Ruler.run` runs a rule, rule set, decision table or flow and records it. It does not throw what the rules throw.

```java
import static org.rulii.test.RuliiAssertions.assertThat;

RuleTrace trace = Ruler.run(leaveChecks, days -> 7, balance -> 3);

assertThat(trace).threw(ValidationException.class).hasViolation("leave.balance");
assertThat(trace).rule("balanceCovers").failed().ranOtherwise();
assertThat(trace).passed("atLeastOneDay").didNotRun("managerApproves");
```

Also: `skipped(...)`, `ran("a", "b").inOrder()`, `hasNoViolations()`, `violation("code").fromRule("r").hasMessage("...")`,
`result().isEqualTo(x)`, `binding("n").isEqualTo(x)`, `ruleSet("s").stoppedAfter("r")`, `ruleFlow("f").exitedEarly()`. For a
decision: `assertThat(decision).matchedRow("gold").output("rate", 3.9)`. Rules your own code runs:
`Ruler.capture(() -> service.price(order))`.
### Many cases: a table

Prefer this as soon as there are three cases of a kind, and for every decision table: both sides of each edge.

```java
@TestFactory
Stream<DynamicTest> whoApproves() {
    return Scenarios.of(approver).table("""
            | scenario          | days | teamAway | approver? | row?     |
            | two days          | 2    | 0        | NOBODY    | short    |
            | three days        | 3    | 0        | MANAGER   | ordinary |
            """).tests();                    // or .file("classpath:scenarios/leave.md").tests()
}
```

A plain column is an input (a binding). A column ending in `?` is expected: an output or a binding by its name, `result?`,
`status?` (of a rule), `violations?` (codes), `throws?`, `row?`. Expected cells take the tests of a decision table: `>= 5`, `[1..5)`,
`not(X)`; blank is not checked, `-` in `violations?`, `row?` and `throws?` means none.

### Did the tests reach every rule?

Line coverage does not see rows of a table or outcomes of a rule. In `src/test/resources/junit-platform.properties`:

```properties
rulii.coverage.enabled=true
rulii.coverage.targets=com.acme.rules.CoverageTargets
rulii.coverage.minimum.bothOutcomes=100
rulii.coverage.minimum.rows=100
```

`CoverageTargets` implements `Supplier<RuleRegistry>`. The report is `target/rulii-coverage/coverage.txt`. To fail the build, call
`RuliiCoverage.verify()` from the `@AfterSuite` method of a JUnit `@Suite` that runs all tests.

---

## 1. Standard test class structure

```java
/*
 * This software is licensed under the Apache 2 license, quoted below.
 * ... (copy the full header from any existing test, e.g. validation/DescribeTest.java)
 */
package org.rulii.tests.<package>;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.model.UnrulyException;
import org.rulii.rule.Rule;
import org.rulii.validation.RuleViolations;

import static org.rulii.model.condition.Conditions.condition;
import static org.rulii.model.action.Actions.action;
import static org.rulii.validation.rules.Validators.binding;

public class MyFeatureTests {

    @Test
    public void testSomething() {
        // arrange
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("age", Integer.class, 25);
        RuleContext ctx = RuleContext.builder().build(bindings);

        // act
        Rule rule = Rule.builder()
                .name("AgeRule")
                .given(condition((Integer age) -> age >= 18))
                .build();
        var result = rule.run(ctx);

        // assert
        Assertions.assertEquals(org.rulii.rule.RuleExecutionStatus.PASS, result.status());
    }
}
```

---

## 2. JUnit 6.1.3: Known Ambiguity Issues

These cause **compile errors**, not runtime errors. Fix them as shown.

### 2a. `assertEquals` with an int literal and a generic result

```java
// AMBIGUOUS: getValue(String) returns <T> T, so int/Integer, long/Long, float/Float ... all match
assertEquals(5, bindings.getValue("count"), "message");
assertEquals(5, bindings.getValue("count"));          // also ambiguous without the message

// FIX: say which type is meant
assertEquals(5, bindings.getValue("count", Integer.class), "message");
assertEquals(5, (int) bindings.getValue("count"), "message");

// A variable declared as Object is not ambiguous
Object someObject = bindings.getValue("count");
assertEquals(5, someObject, "message");
```

### 2b. `assertDoesNotThrow` with method reference returning `Void`

```java
// AMBIGUOUS — Void return creates overload conflict
assertDoesNotThrow(action::run);

// FIX — use block lambda
assertDoesNotThrow(() -> { action.run(); });
```

### 2c. `Validators` method name clash with JUnit static imports

`Validators.assertEquals`, `Validators.assertFalse`, `Validators.assertTrue`, `Validators.assertNotEquals`
clash with JUnit's static imports.

```java
// Option 1 — explicit class prefix (most readable)
import org.rulii.validation.rules.Validators;
import static org.rulii.validation.rules.Validators.binding;
// Then call:
Validators.assertEquals(binding("value"), 42)   // unqualified assertEquals(...) stays JUnit's

// Option 2 — wildcard Validators import, explicit JUnit imports
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.rulii.validation.rules.Validators.*;
// JUnit explicit imports take precedence over Validators wildcard
```

---

## 3. Testing PASS / FAIL / SKIP

### PASS
```java
Bindings bindings = Bindings.builder().standard();
bindings.bind("value", String.class, "hello");
bindings.bind("ruleViolations", RuleViolations.class, new RuleViolations());
RuleContext ctx = RuleContext.builder().build(bindings);

Rule rule = NotNullValidationRule.builder(binding("value")).build();
var result = rule.run(ctx);

Assertions.assertEquals(RuleExecutionStatus.PASS, result.status());
Assertions.assertTrue(bindings.getValue("ruleViolations", RuleViolations.class).isEmpty());
```

### FAIL (violation recorded)
```java
Bindings bindings = Bindings.builder().standard();
bindings.bind("value", String.class, null);                         // null → FAIL
bindings.bind("ruleViolations", RuleViolations.class, new RuleViolations());
RuleContext ctx = RuleContext.builder().build(bindings);

Rule rule = NotNullValidationRule.builder(binding("value")).build();
rule.run(ctx);

RuleViolations violations = bindings.getValue("ruleViolations", RuleViolations.class);
Assertions.assertFalse(violations.isEmpty());
Assertions.assertEquals(NotNullValidationRule.ERROR_CODE, violations.getViolation(0).getErrorCode());
```

### SKIP (type mismatch — no violation, no otherwise)
```java
// Pass a Boolean where the rule expects CharSequence → checkType() returns false → SKIP
Bindings bindings = Bindings.builder().standard();
bindings.bind("value", Boolean.class, true);
bindings.bind("ruleViolations", RuleViolations.class, new RuleViolations());
RuleContext ctx = RuleContext.builder().build(bindings);

Rule rule = NotEmptyValidationRule.builder(binding("value")).build();
var result = rule.run(ctx);

Assertions.assertEquals(RuleExecutionStatus.SKIPPED, result.status());
Assertions.assertTrue(bindings.getValue("ruleViolations", RuleViolations.class).isEmpty());
```

> **Prefer type-mismatch SKIP over missing-binding** when testing SKIP inside a RuleSet.
> Missing bindings throw `UnrulyException`, which is harder to isolate.

---

## 4. Testing missing bindings

For a validation rule built with `binding("name")`, a missing binding propagates `NoSuchBindingException` → wrapped in `UnrulyException`:

```java
Bindings bindings = Bindings.builder().standard();
// "value" binding is intentionally absent
RuleContext ctx = RuleContext.builder().build(bindings);

Rule rule = NotNullValidationRule.builder(binding("value")).build();

// Assert UnrulyException — NOT NoSuchBindingException
Assertions.assertThrows(UnrulyException.class, () -> rule.run(ctx));
```

An ordinary rule does not throw: an unmatched parameter gets `null` or its `@Param` default. Test that with a condition that does not dereference the value.

---

## 5. Testing null values (FAIL, not SKIP)

Most rules return `false` from `isValid(null)` → FAIL (not SKIP — null passes `checkType()`).
`RuleViolations` must be present or `otherwise()` throws:

```java
Bindings bindings = Bindings.builder().standard();
bindings.bind("value", String.class, null);
bindings.bind("ruleViolations", RuleViolations.class, new RuleViolations());  // required
RuleContext ctx = RuleContext.builder().build(bindings);

Rule rule = NotEmptyValidationRule.builder(binding("value")).build();
rule.run(ctx);

Assertions.assertFalse(bindings.getValue("ruleViolations", RuleViolations.class).isEmpty());
```

---

## 6. Testing a ValidationException from a validating RuleSet

```java
RuleSet<?> ruleSet = RuleSet.builder()
        .with("MyValidation")
        .param("email", String.class)
        .rule(NotNullValidationRule.builder(binding("email")).build())
        .rule(EmailValidationRule.builder(binding("email")).build())
        .validating()
        .build();

ValidationException ex = Assertions.assertThrows(
        ValidationException.class,
        () -> ruleSet.run(email -> "not-an-email")
);

Assertions.assertEquals(1, ex.getViolations().size());
Assertions.assertEquals(EmailValidationRule.ERROR_CODE, ex.getViolations().getViolation(0).getErrorCode());
```

---

## 7. Testing conditions in isolation

```java
Condition condition = Condition.builder().with((Integer age) -> age >= 18).build();

// Direct lambda test — no RuleContext needed
Assertions.assertTrue(condition.isTrue(age -> 25));
Assertions.assertFalse(condition.isTrue(age -> 16));
```

---

## 8. Quick reference — common imports

```java
// Assertions
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

// Core builders
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleExecutionStatus;
import org.rulii.ruleset.RuleSet;

// Validation
import org.rulii.validation.RuleViolations;
import org.rulii.validation.ValidationException;
import org.rulii.model.UnrulyException;

// Static helpers
import static org.rulii.model.condition.Conditions.condition;
import static org.rulii.model.action.Actions.action;
import static org.rulii.validation.rules.Validators.binding;
import static org.rulii.validation.rules.Validators.value;

// Conditions
import org.rulii.model.condition.Condition;

// Validation rule classes live one package per rule
import org.rulii.validation.rules.notnull.NotNullValidationRule;
import org.rulii.validation.rules.notempty.NotEmptyValidationRule;
import org.rulii.validation.rules.email.EmailValidationRule;
// or avoid them: Validators.notNull(binding("value")).build()
```
