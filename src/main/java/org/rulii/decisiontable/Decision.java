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

import java.util.List;

/**
 * The result of a run of a {@link DecisionTable}, for every hit policy: the rows that decided it, each with its
 * outputs. Under {@link HitPolicy#FIRST} and {@link HitPolicy#UNIQUE} there is at most one; when none matched
 * and the table declares defaults, there is one made of them ({@link #isDefault()}). Under
 * {@link HitPolicy#COLLECT} there is one per matching row, in row order.
 *
 * <pre>{@code
 * Decision decision = table.run(tier -> "GOLD", total -> new BigDecimal("250"));
 * BigDecimal discount = decision.get("discount", BigDecimal.class);
 * }</pre>
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class Decision {

    private final String tableName;
    private final HitPolicy hitPolicy;
    private final List<Match> matches;

    Decision(String tableName, HitPolicy hitPolicy, List<Match> matches) {
        super();
        this.tableName = tableName;
        this.hitPolicy = hitPolicy;
        this.matches = List.copyOf(matches);
    }

    /** @return the decision table's name. */
    public String getTableName() {
        return tableName;
    }

    /** @return the table's hit policy. */
    public HitPolicy getHitPolicy() {
        return hitPolicy;
    }

    /** @return whether a row matched (the defaults do not count). */
    public boolean matched() {
        return !matches.isEmpty() && !isDefault();
    }

    /** @return whether no row matched and the result is the table's defaults. */
    public boolean isDefault() {
        return matches.size() == 1 && matches.get(0).isDefault();
    }

    /** @return the number of matches, the defaults counting as one. */
    public int size() {
        return matches.size();
    }

    /** @return the matches in row order; empty when no row matched and there are no defaults. */
    public List<Match> getMatches() {
        return matches;
    }

    /**
     * @return the one match, or the defaults; null when there is none.
     * @throws IllegalStateException when several rows matched ({@link HitPolicy#COLLECT}).
     */
    public Match getMatch() {
        if (matches.size() > 1) {
            throw new IllegalStateException("Decision table [" + tableName + "] matched " + matches.size()
                    + " rows; read them with getMatches()");
        }
        return matches.isEmpty() ? null : matches.get(0);
    }

    /**
     * @param output an output column's name.
     * @param <T>    the value's type.
     * @return the value of the one match, or the default; null when there is no match.
     * @throws IllegalStateException when several rows matched ({@link HitPolicy#COLLECT}).
     */
    public <T> T get(String output) {
        Match match = getMatch();
        return match != null ? match.get(output) : null;
    }

    /**
     * As {@link #get(String)}, with the value's type stated.
     *
     * @param output an output column's name.
     * @param type   the value's type.
     * @param <T>    the value's type.
     * @return the value of the one match, or the default; null when there is no match.
     * @throws IllegalStateException when several rows matched ({@link HitPolicy#COLLECT}).
     * @throws ClassCastException    when the value is of another type.
     */
    public <T> T get(String output, Class<T> type) {
        return type.cast(get(output));
    }

    @Override
    public String toString() {
        return "Decision{" + tableName + ", " + hitPolicy + ", " + matches + "}";
    }
}
