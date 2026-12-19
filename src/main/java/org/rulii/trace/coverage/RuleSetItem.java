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
 * A measured rule set (not a decision table: see {@link TableItem}) and its counts.
 *
 * @param name the rule set's name.
 * @param runs how many times it ran.
 * @param stoppedEarly how many runs its stop condition ended.
 * @param skipped how many runs its pre-condition skipped.
 * @param errors how many runs ended in an error the engine reported: one its default error handler passed on (a
 *               custom error handler's runs, and validation failures, are not seen as errors).
 * @param members its rules, in order, with their counts in this set.
 * @author Max Arulananthan
 * @since 2.4
 */
public record RuleSetItem(String name, long runs, long stoppedEarly, long skipped, long errors,
                          List<MemberItem> members) {

    public RuleSetItem {
        members = List.copyOf(members);
    }
}
