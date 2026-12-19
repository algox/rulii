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

/**
 * A row of a measured decision table and how often it matched.
 *
 * @param number the row's number, from 1.
 * @param id the row's id, or null.
 * @param ruleName the name of the row's rule.
 * @param label the row as the report names it: its id, else {@code row<number>}.
 * @param matched how many runs it matched in.
 * @author Max Arulananthan
 * @since 2.4
 */
public record RowItem(int number, String id, String ruleName, String label, long matched) {

    /**
     * Whether it matched at least once.
     *
     * @return true when it matched.
     */
    public boolean covered() {
        return matched > 0;
    }
}
