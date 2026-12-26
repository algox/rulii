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
package org.rulii.decisiontable;

import org.rulii.context.RuleContext;
import org.rulii.model.ExpressionInfo;
import org.rulii.model.condition.Condition;
import org.rulii.script.Script;

import java.util.List;

/**
 * What an input cell tests (DMN's unary tests): any value, equality, a comparison, a range, any one of a
 * list, a negation, null, or a script. Every test but a script or a condition is plain Java on values
 * parsed when the table was built. A comparison, a range and equality never hold for null; {@code not(x)}
 * holds whenever {@code x} does not, null included.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
sealed interface InputTest {

    /**
     * @param value       the column's value for this run, already of the column's type; may be null.
     * @param ruleContext the run's context, for scripts and conditions.
     * @return whether the cell holds.
     */
    boolean test(Object value, RuleContext ruleContext);

    /** @return whether the test holds no script or condition, so a table can be analysed without running it. */
    default boolean literal() {
        return true;
    }

    /** @return what a cell that is not a literal runs; null for a literal. */
    default ExpressionInfo expression() {
        return null;
    }

    /** {@code -} or an empty cell. */
    record Any() implements InputTest {
        @Override
        public boolean test(Object value, RuleContext ruleContext) {
            return true;
        }
    }

    record Equals(Object expected) implements InputTest {
        @Override
        public boolean test(Object value, RuleContext ruleContext) {
            return value != null && Values.equal(value, expected);
        }
    }

    enum Operator {
        LT("<"), LE("<="), GT(">"), GE(">=");

        final String symbol;

        Operator(String symbol) {
            this.symbol = symbol;
        }
    }

    record Compare(Operator operator, Object bound) implements InputTest {
        @Override
        public boolean test(Object value, RuleContext ruleContext) {
            if (value == null) return false;
            int c = Values.compare(value, bound);
            return switch (operator) {
                case LT -> c < 0;
                case LE -> c <= 0;
                case GT -> c > 0;
                case GE -> c >= 0;
            };
        }
    }

    /** {@code [low..high]}; a square bracket includes its end, a round one excludes it. */
    record Range(Object low, boolean lowInclusive, Object high, boolean highInclusive) implements InputTest {
        @Override
        public boolean test(Object value, RuleContext ruleContext) {
            if (value == null) return false;
            int lo = Values.compare(value, low);
            int hi = Values.compare(value, high);
            return (lowInclusive ? lo >= 0 : lo > 0) && (highInclusive ? hi <= 0 : hi < 0);
        }
    }

    /** {@code a, b, c}: any one of the items. */
    record AnyOf(List<InputTest> items) implements InputTest {
        @Override
        public boolean test(Object value, RuleContext ruleContext) {
            for (InputTest item : items) if (item.test(value, ruleContext)) return true;
            return false;
        }

        @Override
        public boolean literal() {
            return items.stream().allMatch(InputTest::literal);
        }
    }

    record Not(InputTest negated) implements InputTest {
        @Override
        public boolean test(Object value, RuleContext ruleContext) {
            return !negated.test(value, ruleContext);
        }

        @Override
        public boolean literal() {
            return negated.literal();
        }
    }

    record IsNull() implements InputTest {
        @Override
        public boolean test(Object value, RuleContext ruleContext) {
            return value == null;
        }
    }

    /** {@code = script}: the script's result, which must be a Boolean, decides. */
    record ScriptTest(Script<?> script) implements InputTest {
        @Override
        public ExpressionInfo expression() {
            return ExpressionInfo.script(script.getLanguageName(), script.getSourceText(), script.getScript());
        }

        @Override
        public boolean test(Object value, RuleContext ruleContext) {
            Object result = script.run(ruleContext);
            if (result instanceof Boolean b) return b;
            throw new IllegalStateException("the script [" + script.getScript() + "] returned ["
                    + result + "], not true or false");
        }

        @Override
        public boolean literal() {
            return false;
        }
    }

    /** A {@link Condition} given in Java. */
    record ConditionTest(Condition condition) implements InputTest {
        @Override
        public ExpressionInfo expression() {
            return condition.getExpression();
        }

        @Override
        public boolean test(Object value, RuleContext ruleContext) {
            return condition.isTrue(ruleContext);
        }

        @Override
        public boolean literal() {
            return false;
        }
    }
}
