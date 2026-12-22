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
package org.rulii.ruleset;

import org.rulii.bind.ReservedBindings;
import org.rulii.bind.match.MatchByNameThenTypeMatchingStrategy;
import org.rulii.bind.match.MatchByTypeMatchingStrategy;
import org.rulii.context.RuleContext;
import org.rulii.model.condition.Condition;
import org.rulii.rule.Rule;

import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * Represents a utility class that provides various conditions commonly used in RuleSet implementations.
 * This class contains static methods to create different types of conditions, such as stopping conditions based on pass count, fail count, or skip count,
 * as well as conditions where all rules must pass, one rule must pass, none can pass, or only one can pass.
 *
 * <p>Each condition reads the RuleSet it belongs to: the reserved {@code ruleSetStatus} and {@code ruleSet}
 * bindings are resolved by name, so in a RuleSet run inside another RuleSet's run the innermost run's
 * wins (since 2.4; they were resolved by type before, which failed with "Multiple matches found" there).</p>
 *
 * @author Max Arulananthan
 * @since 1.0
 */
public final class RuleSetConditions {

    private RuleSetConditions() {
        super();
    }

    /**
     * Creates a Condition that stops when the passed count exceeds a specified threshold.
     *
     * @param count the threshold value for the number of passed conditions to stop
     * @return the Condition instance that stops the execution when the passed count reaches or exceeds the given threshold
     */
    public static Condition stopOnPassCount(int count) {
        return statusCondition(ruleSetStatus -> ruleSetStatus.getPassed().size() >= count);
    }

    /**
     * Returns a Condition instance that stops the execution when the number of passed conditions reaches or exceeds one.
     *
     * @return the Condition instance that stops the execution when the passed count reaches or exceeds one
     */
    public static Condition stopWhenOnePasses() {
        return stopOnPassCount(1);
    }

    /**
     * Creates a Condition that stops when the number of failed conditions reached or exceeds a specified count threshold.
     *
     * @param count the threshold value for the number of failed conditions to trigger the stop
     * @return the Condition instance representing the behavior to stop when the failed count exceeds the given threshold
     */
    public static Condition stopOnFailCount(int count) {
        return statusCondition(ruleSetStatus -> ruleSetStatus.getFailed().size() >= count);
    }

    /**
     * Returns a Condition instance that stops the execution when at least one condition fails.
     *
     * @return the Condition instance that stops the execution when at least one condition fails
     */
    public static Condition stopWhenOneFails() {
       return stopOnFailCount(1);
    }

    /**
     * Creates a Condition that stops the execution when the number of skipped items exceeds a specified count threshold.
     *
     * @param count the threshold value for the number of skipped items to trigger the stop
     * @return the Condition instance that stops the execution when the skipped count reaches or exceeds the given threshold
     */
    public static Condition stopOnSkipCount(int count) {
        return statusCondition(ruleSetStatus -> ruleSetStatus.getSkipped().size() >= count);
    }

    /**
     * Creates a Condition that stops the execution when at least one condition fails or when the number of skipped items exceeds a specified count threshold.
     * This Condition is a combination of stopping on the failure of one condition and stopping when skipped items reach a certain count.
     *
     * @return the Condition instance representing the behavior to stop when at least one condition fails or skipped items exceed the given threshold
     */
    public static Condition stopWhenOneFailsOrSkipped() {
        return stopOnFailCount(1).or(stopOnSkipCount(1));
    }

    /**
     * Creates a Condition that checks if all rules in the RuleSet pass.
     *
     * <p>Each rule is evaluated live via {@link org.rulii.rule.Rule#isTrue(org.rulii.context.RuleContext)}
     * (not read from recorded execution results), which checks the pre-condition before the
     * condition. A rule whose pre-condition does not hold — e.g. skipped due to an unsupported
     * type or a null value with {@code failOnNull(false)} — counts as <b>not</b> passing: this
     * Condition requires every rule to be both applicable and passing.</p>
     *
     * @return the Condition instance that checks if all rules pass
     */
    public static Condition allMustPass() {
        return rulesCondition((ruleContext, ruleSet) -> {
            boolean result = true;

            for (Rule rule : ruleSet) {
                if (!rule.isTrue(ruleContext)) {
                    result = false;
                    break;
                }
            }

            return result;
        });
    }

    /**
     * Creates a Condition that checks if at least one rule in the RuleSet passes.
     *
     * @return the Condition instance representing the logic to determine if at least one rule passes
     */
    public static Condition oneMustPass() {
        return rulesCondition((ruleContext, ruleSet) -> {
            boolean result = false;

            for (Rule rule : ruleSet) {
                if (rule.isTrue(ruleContext)) {
                    result = true;
                    break;
                }
            }

            return result;
        });
    }

    /**
     * Returns a Condition instance that checks if none of the rules in the RuleSet can pass.
     *
     * @return the Condition instance that checks if none of the rules can pass
     */
    public static Condition noneCanPass() {
        return rulesCondition((ruleContext, ruleSet) -> {
            int count = 0;

            for (Rule rule : ruleSet) {
                if (rule.isTrue(ruleContext)) {
                    count++;
                    break;
                }
            }

            return count == 0;
        });
    }

    /**
     * Creates a Condition that allows only one rule to pass in the RuleSet.
     *
     * @return the Condition instance that evaluates to true if only one rule passes in the RuleSet
     */
    public static Condition onlyOneCanPass() {
        return rulesCondition((ruleContext, ruleSet) -> {
            int count = 0;

            for (Rule rule : ruleSet) {
                if (rule.isTrue(ruleContext)) {
                    count++;
                }
            }

            return count == 1;
        });
    }

    /**
     * A Condition on the status of the RuleSet it belongs to. The status is the reserved
     * {@code ruleSetStatus} binding, found by name first: in a RuleSet run inside another RuleSet's
     * run, the innermost run's. With no binding of that name (a status bound under another name, outside
     * a run), it is found by type, as before 2.4.
     *
     * @param test the test on the status.
     * @return the Condition.
     */
    private static Condition statusCondition(Predicate<RuleSetExecutionStatus> test) {
        return Condition.builder().with((RuleSetExecutionStatus ruleSetStatus) -> test.test(ruleSetStatus))
                .param(0)
                    .name(ReservedBindings.RULE_SET_STATUS.getName())
                    .matchUsing(MatchByNameThenTypeMatchingStrategy.class)
                .build()
                .build();
    }

    /**
     * A Condition on the rules of the RuleSet it belongs to. The RuleSet is the reserved {@code ruleSet}
     * binding, found by name first, so the innermost run's in a nested run; with no binding of that name
     * (a RuleSet bound under another name), it is found by type, as before 2.4. The RuleContext is
     * matched by type, as a nested run shares its caller's context.
     *
     * @param test the test on the context and the RuleSet.
     * @return the Condition.
     */
    private static Condition rulesCondition(BiPredicate<RuleContext, RuleSet<?>> test) {
        return Condition.builder().with((RuleContext ruleContext, RuleSet<?> ruleSet) -> test.test(ruleContext, ruleSet))
                .param(0)
                    .matchUsing(MatchByTypeMatchingStrategy.class)
                .build()
                .param(1)
                    .name(ReservedBindings.RULE_SET.getName())
                    .matchUsing(MatchByNameThenTypeMatchingStrategy.class)
                .build()
                .build();
    }
}
