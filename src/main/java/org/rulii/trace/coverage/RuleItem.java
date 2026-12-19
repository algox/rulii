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
package org.rulii.trace.coverage;

import java.util.List;

/**
 * A measured rule and its counts. A rule of a rule set counts its runs in every set (and outside any); the runs
 * in each set are in that set's {@link RuleSetItem#members()}.
 *
 * @param name the rule's name.
 * @param label the name the report shows: {@code Set.rule} for a rule of one measured set, else the name.
 * @param sets the measured rule sets the rule is in, by name.
 * @param runs how many times it ran.
 * @param passed how many runs passed.
 * @param failed how many runs failed.
 * @param skipped how many runs were skipped (its pre-condition did not hold).
 * @param errors how many runs ended in an error.
 * @param hasThen whether it has then actions.
 * @param hasOtherwise whether it has an otherwise action.
 * @author Max Arulananthan
 * @since 2.4
 */
public record RuleItem(String name, String label, List<String> sets, long runs, long passed, long failed,
                       long skipped, long errors, boolean hasThen, boolean hasOtherwise) {

    public RuleItem {
        sets = List.copyOf(sets);
    }

    /**
     * How far it was covered.
     *
     * @return reach.
     */
    public Reach reach() {
        return Reach.of(runs, passed, failed);
    }

    /**
     * Whether it ran at least once.
     *
     * @return true when it ran.
     */
    public boolean ran() {
        return runs > 0;
    }

    /**
     * Whether it both passed and failed.
     *
     * @return true when it did.
     */
    public boolean bothOutcomes() {
        return passed > 0 && failed > 0;
    }
}
