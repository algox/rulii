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
 * A measured decision table and its counts.
 *
 * @param name the table's name.
 * @param runs how many times it ran.
 * @param skipped how many runs its pre-condition skipped.
 * @param errors how many runs ended in an error (a failure its error handler passed on), the table's own included:
 *               a run with no match under {@code NoMatchPolicy.ERROR} is an error and a no match, one with two
 *               matches under UNIQUE is an error and counts both rows, one that could not read its inputs is an
 *               error only.
 * @param noMatch how many runs tried every row, no row matched and the table had no defaults (whatever its no-match
 *                policy).
 * @param defaultUsed how many runs no row matched in and the table's defaults were the decision.
 * @param hasDefault whether the table has defaults (under any hit policy but COLLECT).
 * @param rows its rows, in order.
 * @author Max Arulananthan
 * @since 2.4
 */
public record TableItem(String name, long runs, long skipped, long errors, long noMatch, long defaultUsed,
                        boolean hasDefault, List<RowItem> rows) {

    public TableItem {
        rows = List.copyOf(rows);
    }
}
