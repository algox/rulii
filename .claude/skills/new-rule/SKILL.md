---
name: new-rule
description: Guide for creating a Rule in rulii — lambda-based and class-based styles, conditions, actions, otherwise, preCondition, and running rules manually
user-invocable: true
---

# Creating a Rule in rulii

Use this guide when the user asks to create, compose, or explain a Rule.

A Rule is an **if / then / otherwise** construct: a Condition that is tested, one or more Actions run when it passes, and an optional otherwise Action run when it fails.

---

Before writing several rules, look at what they have in common:

- **They look at the same facts, and one of them decides** (eligibility, routing, approvals, rates): write a decision table
  instead, with its rows in a CSV or Markdown file, `/new-decision-table`.
- **They check input and report what is wrong**: use the built-in validators, or `/new-validation-rule` for one of your own.
- **They have to run in an order, with branches**: put them in a flow, `/new-ruleflow`.

---

## 1. Minimal Rule (lambda-based)

```java
Rule rule = Rule.builder()
        .name("AgeCheck")
        .given(condition((Integer age) -> age >= 18))
        .build();
```

- `Rule.builder()` returns the singleton `RuleBuilder`.
- `.name(String)` is required for lambda-based rules.
- `.given(Condition)` sets the main condition. A rule with no condition defaults to always-true (with a warning).

---

## 2. Full builder API

```
Rule.builder()
  .name("RuleName")             // required for lambda rules; must match [a-zA-Z$_][a-zA-Z0-9$_]*
  .name("RuleName", "desc")     // name + description shorthand
  .description("...")           // optional description
  .preCondition(condition)      // skip this rule entirely if false (no then/otherwise called)
  .given(condition)             // main condition; left out, the rule always passes (a warning is logged)
  .then(action)                 // action(s) when condition is true (chainable)
  .then(action2)
  .otherwise(action)            // action when condition is false
  .build()
```

---

## 3. Condition and Action factories

Import the static helpers for concise lambda syntax:

```java
import static org.rulii.model.condition.Conditions.condition;
import static org.rulii.model.action.Actions.action;
```

**Condition examples:**
```java
// Single binding resolved by parameter name
condition((Integer age) -> age >= 18)

// Multiple bindings
condition((String firstName, String lastName) -> firstName != null && lastName != null)

// Always true / false
Conditions.TRUE()
Conditions.FALSE()

// Combine with .and() / .or() / .xor() / .not()
condition((Integer age) -> age >= 18).and(condition((String email) -> email.contains("@")))
```

**Action examples:**
```java
// Mutation via Binding<T>
action((Binding<Integer> count) -> count.setValue(count.getValue() + 1))

// Side effect with a plain value
action((String name) -> System.out.println("Hello " + name))

// Access the full Bindings
action((Bindings bindings) -> bindings.bind(result -> "done"))

// No-op
Actions.EMPTY_ACTION()
```

Conditions are read-only: a `Binding<T>` or `Bindings` parameter of a condition or pre-condition is an immutable view, and writing through it throws. Do the writing in a `then`/`otherwise` action.

---

## 4. PreCondition vs. main Condition

| | PreCondition | Condition |
|--|--|--|
| **Fails → result** | SKIPPED (no then/otherwise) | FAIL; otherwise action runs (if set) |
| **Typical use** | Guard — wrong type, missing context | Business logic |
| **Class-based** | `@PreCondition` annotation | `@Given` annotation |

```java
Rule rule = Rule.builder()
        .name("NumericCheck")
        .preCondition(condition((Object value) -> value instanceof String))  // SKIP if not a String
        .given(condition((String value) -> value.matches("\\d+")))
        .otherwise(action((RuleViolations rv) -> rv.add(...)))
        .build();
```

---

## 5. Class-based Rules

Annotate a plain class — rulii discovers `@Given`, `@Then`, `@Otherwise`, `@PreCondition` by annotation:

```java
@org.rulii.annotation.Rule
@Description("User must be of legal age")
public class AgeCheckRule {

    @PreCondition
    public boolean isApplicable(Object age) {
        return age instanceof Integer;
    }

    @Given
    public boolean isValid(Integer age) {
        return age >= 18;
    }

    @Then
    public void onPass(Bindings bindings) {
        // runs when condition is true
    }

    @Otherwise
    public void onFail(RuleViolations violations) {
        // runs when condition is false
    }
}

// Build from class
Rule rule = Rule.builder().build(AgeCheckRule.class);

// Build from instance (useful when constructor arguments are needed)
Rule rule = Rule.builder().build(new AgeCheckRule());
```

A condition that needs to hand a value to the actions declares a `LocalBindings` parameter (class-based rules only; a lambda rule declaring one fails at `build()`). It is fresh for each run and nothing in it reaches the caller:

```java
@org.rulii.annotation.Rule
public class DiscountRule {

    @Given
    public boolean isEligible(Integer total, LocalBindings localBindings) {
        localBindings.bind("rate", Integer.class, total >= 100 ? 10 : 0);
        return total >= 100;
    }

    @Then
    public void apply(Binding<Integer> discount, LocalBindings localBindings) {
        discount.setValue(localBindings.getValue("rate", Integer.class));
    }
}
```

---

## 6. Running a Rule

**Via RuleContext (normal path — used in RuleSets):**
```java
Bindings bindings = Bindings.builder().standard();
bindings.bind(age -> 25);
RuleContext ctx = RuleContext.builder().build(bindings);

RuleResult result = rule.run(ctx);
// result.status() → PASS, FAIL or SKIPPED (an error is thrown as UnrulyException, not returned)
```

**Manually testing the condition (no actions fired):**
```java
// Pass BindingDeclaration lambdas — parameter name becomes binding name
boolean passes = rule.getCondition().isTrue(age -> 25);
boolean passes = rule.getCondition().isTrue(age -> 25, email -> "a@b.com");

// Or with a RuleContext
boolean passes = rule.isTrue(ctx);
```

**Shorthand run with inline bindings:**
```java
rule.run(age -> 25, name -> "Alice");
```

---

## 7. RuleResult status values

| Status | Meaning |
|--------|---------|
| `PASS` | preCondition passed, condition returned `true`, then-actions ran |
| `FAIL` | preCondition passed, condition returned `false`, otherwise ran |
| `SKIPPED` | preCondition returned `false`, so the rule was bypassed entirely |
| `ERROR` | A condition or action threw. `run()` never returns this status: it throws `UnrulyException`. A `RuleListener` sees it in `onRuleEnd` |

---

## 8. Conditions and actions from a script

```java
Condition fromScript = Condition.builder().build(
        Script.builder().<Boolean>build("java", "import java.time.LocalDate; !ctx.day.isBefore(LocalDate.of(2027, 1, 1))"));

Rule rule = Rule.builder().name("fromNewYear").given(fromScript).build();
rule.run(day -> LocalDate.of(2027, 2, 1));      // PASS
```

A script reads the bindings under `ctx`. `java` needs Janino on the classpath, `js` GraalJS. A `java` script may start with
`import` declarations (2.4). Functions that several `js` scripts share are declared once, before the scripts run (2.4):

```java
ScriptProcessorManager.getInstance().init("js", "function percentOf(v, p) { return v * p / 100; }");

Condition large = Condition.builder().build(Script.builder().<Boolean>build("js", "percentOf(ctx.total, 10) > 50"));
```

---

## 9. Adding tracing

To see what a rule did and with which values, record the run: `/debug-rule`. A listener is for following an application while it runs:

```java
Tracer tracer = Tracer.builder().build();
tracer.addListener(new RuliiListener() {
    @Override
    public void onGiven(Rule rule, Condition condition, boolean result) {
        System.out.println(rule.getName() + " condition = " + result);
    }
});

RuleContext ctx = RuleContext.builder()
        .with(bindings)
        .traceUsing(tracer)
        .build();
```

---

## Common Mistakes

| Mistake | Fix |
|---------|-----|
| No `.name()` on a lambda rule | Does not compile: `Rule.builder()` has no `given(...)`, the chain starts with `.name(...)`. A null or invalid name throws `IllegalArgumentException` |
| Building a `RuleContext` by hand just to run a rule | Not needed. `rule.run(bindings)` and `rule.run(age -> 25)` build the context themselves. Build one only to configure it (tracer, clock, locale) |
| Expecting `otherwise` to fire on SKIP | It doesn't — only fires when condition is `false`, not when preCondition is `false` |
| Passing a `Bindings` container as a single lambda to `isTrue()` | Pass individual `BindingDeclaration` lambdas: `isTrue(age -> 25, name -> "x")` |
