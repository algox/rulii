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
 * Something left out of the measure by an exclusion. Its runs are not counted anywhere.
 *
 * @param name its name.
 * @param kind {@code rule}, {@code ruleSet}, {@code decisionTable} or {@code ruleFlow}.
 * @param reason why: {@code name}, {@code category <c>} or {@code tag <t>}.
 * @author Max Arulananthan
 * @since 2.4
 */
public record ExcludedItem(String name, String kind, String reason) {
}
