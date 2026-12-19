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
 * A rule of a measured rule set, with its counts in that set only.
 *
 * @param ruleName the rule's name.
 * @param label {@code Set.rule}.
 * @param runs how many times it ran in the set.
 * @param passed how many of those passed.
 * @param failed how many failed.
 * @param skipped how many were skipped.
 * @param errors how many ended in an error.
 * @author Max Arulananthan
 * @since 2.4
 */
public record MemberItem(String ruleName, String label, long runs, long passed, long failed, long skipped,
                         long errors) {

    /**
     * How far it was covered in the set.
     *
     * @return reach.
     */
    public Reach reach() {
        return Reach.of(runs, passed, failed);
    }
}
