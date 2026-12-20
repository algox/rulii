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
package org.rulii.tests.ruleset;

import org.junit.jupiter.api.Test;
import org.rulii.model.UnrulyException;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleResult;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleset.RuleSet;
import org.rulii.ruleset.RuleSetExecutionStatus;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.rulii.model.condition.Conditions.condition;

/**
 * Tests a required typed input parameter of a rule set and a rule flow given its value through {@code run(Map)},
 * whose bindings are declared {@code Object}: the input check accepts a value that fits the parameter's type.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public class InputParameterMapTest {

    public InputParameterMapTest() {
        super();
    }

    private static Rule adult() {
        return Rule.builder().name("adult").given(condition((Integer age) -> age >= 18)).build();
    }

    private static Map<String, Object> map(Object age) {
        Map<String, Object> result = new HashMap<>();
        result.put("age", age);
        return result;
    }

    private static RuleSet<RuleSetExecutionStatus> ruleSet(Class<?> type) {
        return RuleSet.builder().with("ages").param("age", type).rule(adult()).build();
    }

    private static RuleFlow<RuleResult> flow() {
        return RuleFlow.builder().name("ageFlow").param("age", Integer.class).run(adult()).build();
    }

    @Test
    public void aRuleSetTakesAMapValueOfTheParametersType() {
        RuleSetExecutionStatus status = ruleSet(Integer.class).run(map(21));
        assertEquals(1, status.getPassed().size());
    }

    @Test
    public void aRuleFlowTakesAMapValueOfTheParametersType() {
        assertDoesNotThrow(() -> { flow().run(map(21)); });
    }

    @Test
    public void aPrimitiveParameterTakesAMapValueOfItsWrapper() {
        RuleSetExecutionStatus status = ruleSet(int.class).run(map(21));
        assertEquals(1, status.getPassed().size());
    }

    @Test
    public void aMapValueOfAnotherTypeIsStillRefused() {
        UnrulyException e = assertThrows(UnrulyException.class, () -> ruleSet(Integer.class).run(map("21")));
        assertEquals("RuleSet [ages] requires input parameter [age] type [class java.lang.Integer]", e.getMessage());
        UnrulyException f = assertThrows(UnrulyException.class, () -> flow().run(map("21")));
        assertEquals("RuleFlow [ageFlow] requires input parameter [age] type [class java.lang.Integer]", f.getMessage());
    }

    @Test
    public void aMissingKeyIsStillRefused() {
        Map<String, Object> other = new HashMap<>();
        other.put("name", "Ann");
        assertThrows(UnrulyException.class, () -> ruleSet(Integer.class).run(other));
        assertThrows(UnrulyException.class, () -> flow().run(other));
    }
}
