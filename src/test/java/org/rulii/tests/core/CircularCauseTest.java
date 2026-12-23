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
package org.rulii.tests.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.rulii.decisiontable.DecisionTable;
import org.rulii.lib.spring.core.NestedExceptionUtils;
import org.rulii.model.UnrulyException;
import org.rulii.rule.Rule;
import org.rulii.ruleset.RuleSet;
import org.rulii.trace.record.RuleTrace;
import org.rulii.trace.record.TraceRecorder;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.rulii.model.condition.Conditions.condition;

/**
 * An exception whose causes lead back to it (a caused by b, b caused by a) must not hang whatever looks for the
 * root cause.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public class CircularCauseTest {

    public CircularCauseTest() {
        super();
    }

    private static RuntimeException circular() {
        RuntimeException a = new RuntimeException("a");
        a.initCause(new RuntimeException("b", a));
        return a;
    }

    private static Rule failing() {
        return Rule.builder().name("failing").given(condition(() -> { throw circular(); })).build();
    }

    private static void inTime(Executable work) {
        assertTimeoutPreemptively(Duration.ofSeconds(5), work);
    }

    @Test
    void aRuleSetReportsACircularCause() {
        RuleSet<?> ruleSet = RuleSet.builder().with("circular").rule(failing()).build();
        inTime(() -> {
            UnrulyException e = assertThrows(UnrulyException.class, ruleSet::run);
            assertTrue(e.getMessage().contains("Error trying to run RuleSet [circular]"), e.getMessage());
        });
    }

    @Test
    void aDecisionTableReportsACircularCause() {
        DecisionTable table = DecisionTable.builder().with("circularTable")
                .input("tier", String.class).output("rate", Integer.class).row("GOLD", "20")
                .preCondition(condition(() -> { throw circular(); }))
                .build();
        inTime(() -> {
            UnrulyException e = assertThrows(UnrulyException.class, () -> table.run(tier -> "GOLD"));
            assertTrue(e.getMessage().contains("Error trying to run RuleSet [circularTable]"), e.getMessage());
        });
    }

    @Test
    void aTraceShowsACircularCause() {
        RuleTrace trace = TraceRecorder.builder().standard().build().run(failing());
        inTime(() -> {
            assertTrue(trace.toString().contains("RuntimeException: b"), trace.toString());
            assertTrue(trace.toJson().contains("RuntimeException: b"), trace.toJson());
        });
    }

    @Test
    void anOrdinaryChainHasTheSameRootCause() {
        IllegalStateException root = new IllegalStateException("root");
        RuntimeException middle = new RuntimeException("middle", root);
        assertSame(root, NestedExceptionUtils.getRootCause(new RuntimeException("top", middle)));
        assertSame(root, NestedExceptionUtils.getRootCause(middle));
        assertNull(NestedExceptionUtils.getRootCause(root), "no cause, no root cause");
        assertNull(NestedExceptionUtils.getRootCause(null));
    }
}
