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
 * A measured rule flow and its counts. Exception handlers are counted per flow: the engine's event does not say
 * which handler ran.
 *
 * @param name the flow's name.
 * @param runs how many times it ran.
 * @param errors how many runs ended in an error.
 * @param earlyExits how many runs an exit step ended.
 * @param handledInStep how many failures a step's own handler handled.
 * @param handledByFlow how many failures the flow's handler handled.
 * @param steps its top-level steps, an exit step left out.
 * @param branches its when and for-each steps, at any depth, in order.
 * @author Max Arulananthan
 * @since 2.4
 */
public record FlowItem(String name, long runs, long errors, long earlyExits, long handledInStep,
                       long handledByFlow, List<StepItem> steps, List<BranchItem> branches) {

    public FlowItem {
        steps = List.copyOf(steps);
        branches = List.copyOf(branches);
    }
}
