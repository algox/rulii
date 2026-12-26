---
name: new-decision-table
description: Guide for creating a decision table in rulii — when a table beats separate rules, cell syntax, hit policies, defaults and no match, rows from Markdown or CSV files, scripts in cells, reading the Decision, and testing the bands
user-invocable: true
---

# Creating a decision table in rulii

Use this guide when the user asks for a decision table, or for logic that is a list of cases: rates by band,
fees by country and weight, tiers, eligibility lists, routing. Decision tables need rulii 2.4.

## 1. A table or rules?

| The cases... | Use |
|---|---|
| look at the same facts together, and one of them decides: eligibility, routing, approvals, tiers, rates | a **decision table**: one row per case |
| each ask a question of their own, or do something of their own | **rules** in a RuleSet (`/new-rule`, `/new-ruleset`) |
| are values somebody outside the code has to read or change | a **decision table** with its rows in a file |

Signs in existing code that a table is hiding: a `switch` or a chain of `if` on the same variables, a `List` or `Map`
of bands inside a rule, several rules that test the same bindings.

Put the rows in a CSV or Markdown file (section 6) unless the table is small and belongs to the code: that is the usual case,
and the people who own the decision can then change it.

A rule can look its numbers up in a table: keep the rule when something else (a quote line, an audit) refers to it by name.

---

## 2. Minimal table

```java
DecisionTable shippingFee = DecisionTable.builder()
        .with("shippingFee")
        .description("What a parcel costs to ship.")
        .input("country", String.class)
        .input("weight", BigDecimal.class)
        .output("fee", BigDecimal.class)
        .rows("""
              | id      | country | weight  | fee   |
              | caLight | CA      | <= 2    | 9.90  |
              | caHeavy | CA      | (2..30] | 19.90 |
              | us      | US      | <= 30   | 29.90 |
              """)
        .build();

Decision decision = shippingFee.run(country -> "CA", weight -> new BigDecimal("1.5"));
BigDecimal fee = decision.get("fee");              // 9.90
String row = decision.getMatch().getRowId();       // caLight
```

- An **input** reads the binding of its name and converts it to the column's type. A binding that is missing fails the run.
- The **header** names the columns. `id` and `description` are optional extra columns: give every row an `id`, it names the
  row in the trace, the metrics, the explorer and in `getRowId()`.
- Build a table **once** (a constant, a bean) and run it from any number of threads.
- Import `org.rulii.decisiontable.*`.

---

## 3. Cells

| Input cell | Matches |
|---|---|
| `CA` | equal to |
| `US, CA` | any of them |
| `not(US, CA)` | anything else, `null` included |
| `< 10`, `<= 10`, `> 10`, `>= 10` | comparison (numbers, dates and other ordered types) |
| `[10..20)` | from 10 up to but not including 20; `[`/`]` include the end, `(`/`)` leave it out |
| `< 10, [50..60]` | any of several tests |
| `null` | no value |
| `-` or empty | anything, `null` included |
| `"a, b"` | text with a comma or an operator in it, in double quotes; `""` is the empty text |
| `= script` | whatever the script says, true or false |

An **output cell** is a value, `= script`, or empty (`null`). It is never a test: `>= 5` in a text output is just that text.

Column types can be `String`, `Boolean`, enums, numbers, dates and anything a converter reads from text. `"!="` is not a
test; write `not(...)`.

---

## 4. Hit policy: which matching rows count

| Policy | Use it when | The result |
|---|---|---|
| `FIRST` (default) | the rows are ordered from special to general | the first match |
| `UNIQUE` | bands and rate sheets: exactly one row may fit | the one match; rows that overlap are refused by `build()` |
| `COLLECT` | discounts, surcharges, warnings: they add up | every match, in row order: `getMatches()` |

```java
DecisionTable surcharges = DecisionTable.builder()
        .with("surcharges")
        .hitPolicy(HitPolicy.COLLECT)
        .input("age", Integer.class)
        .input("claims", Integer.class)
        .output("percent", Integer.class)
        .rows("""
              | id     | age  | claims | percent | description     |
              | young  | < 25 | -      | 35      | Driver under 25 |
              | claims | -    | >= 1   | 15      | Earlier claims  |
              """)
        .build();

int total = 0;
for (Match match : surcharges.run(age -> 22, claims -> 1).getMatches()) {
    int percent = match.get("percent");
    total += percent;                              // 35 + 15
}
```

Under `COLLECT`, `decision.get(...)` throws when several rows matched. Prefer `UNIQUE` for bands: it finds the mistake
of `[0..10]` next to `[10..20]` when the table is built.

---

## 5. When no row matches

```java
// A default for every output: the decision has one match, isDefault() is true
DecisionTable tier = DecisionTable.builder().with("tier")
        .input("total", Integer.class)
        .output("tier", String.class, "STANDARD")
        .rows("""
              | total  | tier |
              | >= 500 | GOLD |
              """)
        .build();
boolean usedDefault = tier.run(total -> 10).isDefault();

// A gap is a mistake: fail
DecisionTable rate = DecisionTable.builder().with("rate").hitPolicy(HitPolicy.UNIQUE)
        .noMatch(NoMatchPolicy.ERROR)
        .input("months", Integer.class)
        .output("basisPoints", Integer.class)
        .rows("""
              | months   | basisPoints |
              | [1..36]  | 525         |
              | [37..84] | 699         |
              """)
        .build();
```

With neither, the decision is empty: `matched()` is false and `get(...)` returns `null`. Choose on purpose: a price table
should fail rather than return `null`.

---

## 6. Rows in a file

```java
.rowsFrom("classpath:pricing/base-rate.md")   // a pipe table; text around it is ignored
.rowsFrom("classpath:pricing/adjustments.csv")  // CSV, for a spreadsheet; quote a cell that holds a comma
```

The first line of the table (or of the CSV) is the header. The file is read once, when the table is built. Mistakes name
the file and the line: `[classpath:pricing/base-rate.md:9] column [months] cell [lots]: [lots] is not a Integer`.

---

## 7. Scripts

A cell that starts with `=` is a script, in the table's `language`. It reads the inputs (and other bindings) through
`ctx`. An input can be a script too:

```java
DecisionTable premium = DecisionTable.builder()
        .with("premium")
        .language("java")
        .input(InputColumn.of("month", Integer.class).expr("ctx.start.getMonthValue()"))
        .input("value", BigDecimal.class)
        .output("premium", BigDecimal.class)
        .rows("""
              | month | value     | premium                      |
              | 12    | -         | 500                          |
              | -     | >= 100000 | = ctx.value.movePointLeft(2) |
              | -     | -         | 420                          |
              """)
        .build();
```

`java` needs `org.codehaus.janino:janino`, `js` needs GraalJS. In a `java` cell, money is a `BigDecimal`: call its methods,
`ctx.value * 0.01` does not compile. Without `language`, the default script language applies, if one is set. Keep scripts
for the odd cell: a table of scripts is a program in disguise.

---

## 8. A table is a RuleSet

It takes `param(...)`, `preCondition(...)`, `initializer(...)`, `finalizer(...)`, `errorHandler(...)`, `category(...)` and
`tags(...)`, goes into a `RuleRegistry`, and runs in a flow like any step:

```java
RuleFlow<BigDecimal> quote = RuleFlow.builder()
        .name("quote")
        .run(shippingFee, step -> step.as("decision"))
        .returning(function((Decision decision) -> decision.<BigDecimal>get("fee")))
        .build();
```

The stop condition and the result extractor belong to the hit policy and cannot be set.

---

## 9. Test it at the edges

Test both sides of every band, one case per row, and the case no row fits. With `rulii-test`, cases are a table too:

```java
@TestFactory
Stream<DynamicTest> fees() {
    return Scenarios.of(ShippingTables.SHIPPING_FEE).table("""
            | scenario      | country | weight | fee?  | row?    |
            | at the edge   | CA      | 2      | 9.90  | caLight |
            | just above it | CA      | 2.01   | 19.90 | caHeavy |
            """).tests();
}
```

---

## Common Mistakes

| Mistake | Fix |
|---------|-----|
| `Decision table [T] is UNIQUE but rows 1 (...) and 2 (...) can match the same inputs.` | Two bands share a value: `[0..10]` and `[10..20]` both hold 10. Write `[0..10)` |
| A general row above a special one under `FIRST` | The special row never wins (logged as a warning). Order rows from special to general |
| `[0..5000] is not a BigDecimal` for a cell `0..5000` | A range needs its brackets: `[0..5000]` |
| `decision.get("fee")` is `null` | No row matched. Add a default, or `noMatch(NoMatchPolicy.ERROR)` |
| `matched 2 rows; read them with getMatches()` | `COLLECT` can have several results |
| A row with an amount that has a comma, `1,000` | A comma separates alternatives. Write `1000` |
| Lambda parameters with other names than the inputs | The parameter name is the binding: `run(weight -> ...)` for the input `weight` |
