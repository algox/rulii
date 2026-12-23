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
import org.rulii.ruleset.RuleSet;
import org.rulii.validation.RuleViolation;
import org.rulii.validation.RuleViolations;
import org.rulii.validation.ValidationRuleBuilder;
import org.rulii.validation.rules.binding.MustBeDefinedRule;
import org.rulii.validation.rules.binding.MustNotBeDefinedRule;
import org.rulii.validation.rules.future.FutureValidationRule;
import org.rulii.validation.rules.max.MaxValidationRule;
import org.rulii.validation.rules.min.MinValidationRule;
import org.rulii.validation.rules.notblank.NotBlankValidationRule;
import org.rulii.validation.rules.notnull.NotNullValidationRule;
import org.rulii.validation.rules.nulll.NullValidationRule;
import org.rulii.validation.rules.past.PastValidationRule;
import org.rulii.validation.rules.pattern.PatternValidationRule;
import org.rulii.validation.rules.size.SizeValidationRule;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.rulii.model.condition.Conditions.condition;
import static org.rulii.validation.rules.Validators.binding;

/**
 * Test cases for the various Validation Rules.
 *
 * @author Max Arulananthan.
 * @since 1.0
 */
public class ValidationTest {

    public ValidationTest() {
        super();
    }

    @Test
    public void test1() {
        RuleSet<?> rules = RuleSet.builder()
                .with("RuleSet1", "Test Rule Set")
                    .rule(Rule.builder().build(TestRule1.class))
                    .rule(Rule.builder().build(TestRule2.class))
                    .rule(Rule.builder().build(TestRule3.class))
                    .rule(Rule.builder().build(TestRule4.class))
                    .rule(Rule.builder().build(TestRule5.class))
                .build();

        Bindings bindings = Bindings.builder().standard();
        bindings.bind("value", Integer.class, 1);
        bindings.bind("errors", RuleViolations.class, new RuleViolations());

        rules.run(RuleContext.builder().with(bindings).build());
    }

    @Test
    public void test2() {
        RuleSet<?> rules = RuleSet.builder()
                .with("RuleSet2", "Test Rule Set")
                    .rule(Rule.builder().build(TestRule1.class))
                    .rule(Rule.builder().build(TestRule2.class))
                    .rule(Rule.builder().build(TestRule3.class))
                    .rule(Rule.builder().build(TestRule4.class))
                    .rule(Rule.builder().build(TestRule5.class))
                .build();

        rules.run(RuleContext.builder().
                with(Bindings.builder().standard(value -> 75, errors -> new RuleViolations())).build());
    }

    @Test
    public void testNotNullRule() {
        RuleViolations errors = new RuleViolations();
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("value",1);
        bindings.bind("e", errors);

        RuleSet<?> rules = RuleSet.builder()
                .with("RuleSet2", "Test Rule Set")
                    .rule(NotNullValidationRule.builder(binding("value")).build())
                .build();

        RuleContext context = RuleContext.builder().with(bindings).build();
        rules.run(context);
        Assertions.assertEquals(0, errors.size());
    }

    @Test
    public void testNullRule() {
        RuleViolations errors = new RuleViolations();
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("b", String.class, null);
        bindings.bind("e", errors);

        RuleSet<?> rules = RuleSet.builder()
                .with("RuleSet2", "Test Rule Set")
                    .rule(NullValidationRule.builder(binding("b")).build())
                .build();

        rules.run(RuleContext.builder().with(bindings).build());
        Assertions.assertEquals(0, errors.size());
    }

    @Test
    public void testStringLengthRule() {
        RuleViolations errors = new RuleViolations();
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("value", String.class, "  ");
        bindings.bind("e", errors);

        RuleSet<?> rules = RuleSet.builder()
                .with("RuleSet2", "Test Rule Set")
                    .rule(SizeValidationRule.builder(binding("value"), 1, Integer.MAX_VALUE).build())
                .build();

        rules.run(RuleContext.builder().with(bindings).build());
        Assertions.assertEquals(0, errors.size());
    }

    @Test
    public void testStringTextRule() {
        RuleViolations errors = new RuleViolations();
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("value", String.class, "  a");
        bindings.bind("e", errors);

        RuleSet<?> rules = RuleSet.builder()
                .with("RuleSet2", "Test Rule Set")
                    .rule(NotBlankValidationRule.builder(binding("value")).build())
                .build();

        rules.run(RuleContext.builder().with(bindings).build());
        Assertions.assertEquals(0, errors.size());
    }

    @Test
    public void testStringPatternRule() {
        RuleViolations errors = new RuleViolations();
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("value", String.class, "ababab");
        bindings.bind("e", errors);

        RuleSet<?> rules = RuleSet.builder()
                .with("RuleSet2", "Test Rule Set")
                    .rule(PatternValidationRule.builder(binding("value"), "[z]*").build())
                .build();

        rules.run(RuleContext.builder().with(bindings).build());
        Assertions.assertEquals(1, errors.size());
    }


    @Test
    public void testFutureDateRule() {
        RuleViolations errors = new RuleViolations();
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("value", new Date());
        bindings.bind("e", errors);

        RuleSet<?> rules = RuleSet.builder()
                .with("RuleSet", "Test Rule Set")
                    .rule(FutureValidationRule.builder(binding("value")).build())
                .build();

        rules.run(RuleContext.builder().with(bindings).build());
    }

    @Test
    public void tesPastDateRule() {
        RuleViolations errors = new RuleViolations();
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("value", new Date());
        bindings.bind("e", errors);

        RuleSet<?> rules = RuleSet.builder()
                .with("RuleSet", "Test Rule Set")
                    .rule(PastValidationRule.builder(binding("value")).build())
                .build();

        rules.run(RuleContext.builder().with(bindings).build());
        Assertions.assertEquals(0, errors.size());
    }


    @Test
    public void testMaxRule() {
        RuleViolations errors = new RuleViolations();
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("value", 25);
        bindings.bind("e", errors);

        RuleSet<?> rules = RuleSet.builder()
                .with("RuleSet", "Test Rule Set")
                    .rule(MaxValidationRule.builder(binding("value"), 50L).build())
                    .rule(MaxValidationRule.builder(binding("value"), 20L).build())
                .build();

        rules.run(RuleContext.builder().with(bindings).build());
        Assertions.assertEquals(1, errors.size());
    }

    @Test
    public void testMinRule() {
        RuleViolations errors = new RuleViolations();
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("value", 10);
        bindings.bind("e", errors);

        RuleSet<?> rules = RuleSet.builder()
                .with("RuleSet", "Test Rule Set")
                    .rule(MinValidationRule.builder(binding("value"), 11L).build())
                    .rule(MinValidationRule.builder(binding("value"), 5L).build())
                    .rule(MinValidationRule.builder(binding("value"), 25L).build())
                    .rule(MinValidationRule.builder(binding("value"), 25L).build())
                .build();

        rules.run(RuleContext.builder().with(bindings).build());
        Assertions.assertEquals(3, errors.size());
    }

    @Test
    public void testMustBeDefinedRule() {
        RuleViolations errors = new RuleViolations();
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("a", 22);
        bindings.bind("e", errors);

        RuleSet<?> rules = RuleSet.builder()
                .with("RuleSet", "Test Rule Set")
                    .preCondition(condition(() -> true))
                    .rule(Rule.builder().build(new MustBeDefinedRule("c")))
                    .rule(Rule.builder().build(new MustBeDefinedRule("a")))
                .build();

        rules.run(RuleContext.builder().with(bindings).build());
        Assertions.assertEquals(1, errors.size());
    }

    @Test
    public void testMustNotBeDefinedRule() {
        RuleViolations errors = new RuleViolations();
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("a", 22);
        bindings.bind("e", errors);

        RuleSet<?> rules = RuleSet.builder()
                .with("RuleSet", "Test Rule Set")
                    .rule(Rule.builder().build(new MustNotBeDefinedRule("a")))
                    .rule(Rule.builder().build(new MustNotBeDefinedRule("c")))
                .build();

        rules.run(RuleContext.builder().with(bindings).build());
        Assertions.assertEquals(1, errors.size());
    }

    @Test
    public void testLambdaValidationRule() {
        RuleViolations errors = new RuleViolations();
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("a", 22);
        bindings.bind("e", errors);

        Rule rule = Rule.builder()
                .validationRule("testRule", "errorCode.100", condition((Integer a) -> a < 20)).build();

        rule.run(RuleContext.builder().with(bindings).build());
        Assertions.assertEquals(1, errors.size());
    }

    /**
     * A condition may take the engine's own objects; the violation lists the values that were checked. The message
     * still counts every parameter, so {1} is the second one.
     */
    @Test
    public void aViolationLeavesOutTheEnginesObjects() {
        Rule rule = new ValidationRuleBuilder("adultCheck", condition(
                (RuleContext ctx, Bindings all, RuleViolations soFar, Integer age, String name) -> age >= 18))
                .errorCode("age.min").errorMessage("${age} is below 18, {3}").build();

        RuleViolations violations = new RuleViolations();
        rule.run(age -> 17, name -> null, ruleViolations -> violations);

        RuleViolation violation = violations.getViolation(0);
        Map<String, Object> expected = new LinkedHashMap<>();
        expected.put("age", 17);
        expected.put("name", null);
        Assertions.assertEquals(expected, violation.getParameterValues());
        Assertions.assertEquals("17 is below 18, 17", violation.getErrorMessage());
        Assertions.assertEquals("adultCheck", violation.getRuleName());
        Assertions.assertEquals("age.min", violation.getErrorCode());
    }
}
