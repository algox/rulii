/*
 * This software is licensed under the Apache 2 license, quoted below.
 *
 * Copyright (c) 1999-2026, Algorithmx Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.rulii.tests.validation;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleExecutionStatus;
import org.rulii.util.NumberComparator;
import org.rulii.validation.RuleViolations;
import org.rulii.validation.rules.Validators;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.rulii.validation.rules.Validators.binding;

/**
 * NaN is not a number in range: the eight bound and sign rules fail it (min, max, decimalMin, decimalMax used to
 * pass it; positive, positiveOrZero, negative, negativeOrZero threw a NullPointerException from
 * {@link NumberComparator#signum(Number)}).
 */
public class NaNValidationTest {

    public NaNValidationTest() {
        super();
    }

    private static Map<String, Rule> rules() {
        Map<String, Rule> rules = new LinkedHashMap<>();
        rules.put("min", Validators.min(binding("value"), 5L).build());
        rules.put("max", Validators.max(binding("value"), 5L).build());
        rules.put("decimalMin", Validators.decimalMin(binding("value"), BigDecimal.valueOf(5)).build());
        rules.put("decimalMax", Validators.decimalMax(binding("value"), BigDecimal.valueOf(5)).build());
        rules.put("positive", Validators.positive(binding("value")).build());
        rules.put("positiveOrZero", Validators.positiveOrZero(binding("value")).build());
        rules.put("negative", Validators.negative(binding("value")).build());
        rules.put("negativeOrZero", Validators.negativeOrZero(binding("value")).build());
        return rules;
    }

    private static RuleExecutionStatus run(Rule rule, Object value, RuleViolations violations) {
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("value", value);
        bindings.bind("ruleViolations", violations);
        return rule.run(RuleContext.builder().with(bindings).build()).status();
    }

    @Test
    public void signumOfNaNIsNull() {
        Assertions.assertNull(NumberComparator.signum((Number) Double.NaN));
        Assertions.assertNull(NumberComparator.signum((Number) Float.NaN));
        Assertions.assertEquals(1, NumberComparator.signum((Number) 2.5d));
        Assertions.assertEquals(-1, NumberComparator.signum((Number) Double.NEGATIVE_INFINITY));
    }

    @Test
    public void everyBoundAndSignRuleFailsNaN() {
        for (Object nan : new Object[] {Double.NaN, Float.NaN}) {
            rules().forEach((name, rule) -> {
                RuleViolations violations = new RuleViolations();
                Assertions.assertEquals(RuleExecutionStatus.FAIL, run(rule, nan, violations), name + " " + nan.getClass().getSimpleName());
                Assertions.assertEquals(1, violations.size(), name + " " + nan.getClass().getSimpleName());
            });
        }
    }

    @Test
    public void nanAsTextStillFails() {
        RuleViolations violations = new RuleViolations();
        Assertions.assertEquals(RuleExecutionStatus.FAIL, run(rules().get("min"), "NaN", violations));
        Assertions.assertEquals(1, violations.size());
    }

    @Test
    public void infinityIsUnchanged() {
        Map<String, Rule> rules = rules();
        Assertions.assertEquals(RuleExecutionStatus.PASS, run(rules.get("positive"), Double.POSITIVE_INFINITY, new RuleViolations()));
        Assertions.assertEquals(RuleExecutionStatus.PASS, run(rules.get("min"), Double.POSITIVE_INFINITY, new RuleViolations()));
        Assertions.assertEquals(RuleExecutionStatus.FAIL, run(rules.get("max"), Double.POSITIVE_INFINITY, new RuleViolations()));
        Assertions.assertEquals(RuleExecutionStatus.PASS, run(rules.get("negative"), Double.NEGATIVE_INFINITY, new RuleViolations()));
    }

    @Test
    public void numbersInAndOutOfRangeAreUnchanged() {
        Map<String, Rule> rules = rules();
        Assertions.assertEquals(RuleExecutionStatus.PASS, run(rules.get("min"), 7.5d, new RuleViolations()));
        Assertions.assertEquals(RuleExecutionStatus.FAIL, run(rules.get("min"), 4.5f, new RuleViolations()));
        Assertions.assertEquals(RuleExecutionStatus.PASS, run(rules.get("positiveOrZero"), 0d, new RuleViolations()));
        Assertions.assertEquals(RuleExecutionStatus.FAIL, run(rules.get("positive"), 0d, new RuleViolations()));
    }

    @Test
    public void startsWithNamesItselfInToString() {
        Assertions.assertEquals("StartsWithValidationRule{prefixes=[ab, cd]}",
                Validators.startsWith(binding("value"), "ab", "cd").build().getTarget().toString());
    }
}
