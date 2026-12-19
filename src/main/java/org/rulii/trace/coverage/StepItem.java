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
 * A top-level step of a measured rule flow and how often it completed. A step that failed (handled or not) or
 * ended the flow early did not complete. Steps inside a when or for-each are covered through that step's
 * {@link BranchItem}.
 *
 * @param path the step's position, from 1.
 * @param label what the step does, for example {@code run Shipping} or {@code when(expired)}.
 * @param reached how many runs it completed in.
 * @author Max Arulananthan
 * @since 2.4
 */
public record StepItem(String path, String label, long reached) {

    /**
     * Whether it completed at least once.
     *
     * @return true when it did.
     */
    public boolean covered() {
        return reached > 0;
    }
}
