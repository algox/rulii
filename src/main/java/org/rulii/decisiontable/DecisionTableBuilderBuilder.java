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
package org.rulii.decisiontable;

/**
 * The entry point {@link DecisionTable#builder()} returns: names the table and hands back its builder.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class DecisionTableBuilderBuilder {

    private static final DecisionTableBuilderBuilder instance = new DecisionTableBuilderBuilder();

    private DecisionTableBuilderBuilder() {
        super();
    }

    public static DecisionTableBuilderBuilder getInstance() {
        return instance;
    }

    /**
     * @param name the table's name.
     * @return a builder for a table of that name.
     */
    public DecisionTableBuilder with(String name) {
        return new DecisionTableBuilder(name);
    }

    /**
     * @param name        the table's name.
     * @param description the table's description.
     * @return a builder for a table of that name and description.
     */
    public DecisionTableBuilder with(String name, String description) {
        return new DecisionTableBuilder(name).description(description);
    }
}
