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

import org.rulii.lib.apache.commons.logging.Log;
import org.rulii.lib.apache.commons.logging.LogFactory;

import java.math.BigInteger;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Looks at the rows of a decision table whose cells are all literal (no script, no condition) before it runs:
 * under {@link HitPolicy#UNIQUE}, two rows that some input could match together fail the build; under
 * {@link HitPolicy#FIRST}, a row that one earlier row matches in every case can never win, and is logged as a
 * warning. A row with a script or condition cell is left out. Coverage of a row by several earlier rows together
 * is not looked for.
 *
 * <p>Each cell is read as the set of values it matches: for an enum or Boolean column the values themselves
 * (each is tested), for another ordered type a set of intervals (integral types and dates as discrete, so that
 * {@code (4..5)} holds nothing), and otherwise a finite set or the complement of one. Null is tracked apart.</p>
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class TableAnalyzer {

    private static final Log logger = LogFactory.getLog(TableAnalyzer.class);

    private TableAnalyzer() {
        super();
    }

    static void check(String table, HitPolicy hitPolicy, List<InputColumn<?>> inputs, List<DecisionRow> rows) {
        if (hitPolicy == HitPolicy.COLLECT) return;

        List<CellSet[]> sets = new ArrayList<>(rows.size());
        for (DecisionRow row : rows) sets.add(sets(row, inputs));

        for (int j = 1; j < rows.size(); j++) {
            CellSet[] later = sets.get(j);
            if (later == null) continue;
            for (int i = 0; i < j; i++) {
                CellSet[] earlier = sets.get(i);
                if (earlier == null) continue;
                if (hitPolicy == HitPolicy.UNIQUE && overlap(earlier, later)) {
                    throw new DecisionTableException("Decision table [" + table + "] is UNIQUE but rows " + name(rows.get(i))
                            + " and " + name(rows.get(j)) + " can match the same inputs.");
                }
                if (hitPolicy == HitPolicy.FIRST && covers(earlier, later)) {
                    logger.warn("Decision table [" + table + "] row " + name(rows.get(j)) + " can never win: row "
                            + name(rows.get(i)) + " matches every input it does and comes first.");
                    break;
                }
            }
        }
    }

    private static String name(DecisionRow row) {
        return row.getNumber() + " (" + row.getRuleName() + ")";
    }

    private static boolean overlap(CellSet[] a, CellSet[] b) {
        for (int c = 0; c < a.length; c++) if (a[c].intersect(b[c]).isEmpty()) return false;
        return true;
    }

    /** Whether every input {@code later} matches, {@code earlier} matches too. */
    private static boolean covers(CellSet[] earlier, CellSet[] later) {
        for (int c = 0; c < earlier.length; c++) if (!later[c].intersect(earlier[c].complement()).isEmpty()) return false;
        return true;
    }

    /** The sets of a row's cells; null when a cell is a script or condition. */
    private static CellSet[] sets(DecisionRow row, List<InputColumn<?>> inputs) {
        CellSet[] result = new CellSet[inputs.size()];
        for (int c = 0; c < inputs.size(); c++) {
            InputTest test = row.tests().get(c);
            if (!test.literal()) return null;
            result[c] = of(test, Values.boxed(inputs.get(c).getType()));
        }
        return result;
    }

    static CellSet of(InputTest test, Class<?> type) {
        Object[] universe = universe(type);
        if (universe != null) return Enumerated.of(test, universe);
        if (Values.comparable(type)) return Intervals.of(test, type);
        return Finite.of(test);
    }

    private static Object[] universe(Class<?> type) {
        if (type.isEnum()) return type.getEnumConstants();
        if (type == Boolean.class) return new Object[] {Boolean.TRUE, Boolean.FALSE};
        return null;
    }

    /** The values a cell matches, over one column's type. */
    interface CellSet {
        CellSet intersect(CellSet other);

        CellSet complement();

        boolean isEmpty();
    }

    /** A column with few values (enum, Boolean): the values the cell matches, found by testing each. */
    record Enumerated(Object[] universe, boolean[] members, boolean withNull) implements CellSet {

        static Enumerated of(InputTest test, Object[] universe) {
            boolean[] members = new boolean[universe.length];
            for (int i = 0; i < universe.length; i++) members[i] = test.test(universe[i], null);
            return new Enumerated(universe, members, test.test(null, null));
        }

        @Override
        public CellSet intersect(CellSet other) {
            Enumerated o = (Enumerated) other;
            boolean[] result = new boolean[members.length];
            for (int i = 0; i < members.length; i++) result[i] = members[i] && o.members[i];
            return new Enumerated(universe, result, withNull && o.withNull);
        }

        @Override
        public CellSet complement() {
            boolean[] result = new boolean[members.length];
            for (int i = 0; i < members.length; i++) result[i] = !members[i];
            return new Enumerated(universe, result, !withNull);
        }

        @Override
        public boolean isEmpty() {
            if (withNull) return false;
            for (boolean member : members) if (member) return false;
            return true;
        }
    }

    /** An interval of an ordered type; a null bound is unbounded. */
    record Interval(Object low, boolean lowInclusive, Object high, boolean highInclusive) {

        boolean isEmpty() {
            if (low == null || high == null) return false;
            int c = Values.compare(low, high);
            return c > 0 || (c == 0 && !(lowInclusive && highInclusive));
        }
    }

    /** An ordered type: disjoint intervals in order, and whether null is matched. */
    record Intervals(List<Interval> intervals, boolean withNull, Class<?> type) implements CellSet {

        /** An interval holding no value, of any type (dropped by {@link #make}). */
        private static final Interval EMPTY = new Interval(0, false, 0, false);

        static Intervals of(InputTest test, Class<?> type) {
            if (test instanceof InputTest.Any) return all(type);
            if (test instanceof InputTest.IsNull) return new Intervals(List.of(), true, type);
            if (test instanceof InputTest.Equals equals) return make(List.of(new Interval(equals.expected(), true, equals.expected(), true)), false, type);
            if (test instanceof InputTest.Compare compare) {
                Object v = compare.bound();
                Interval interval = switch (compare.operator()) {
                    case LT -> new Interval(null, false, v, false);
                    case LE -> new Interval(null, false, v, true);
                    case GT -> new Interval(v, false, null, false);
                    case GE -> new Interval(v, true, null, false);
                };
                return make(List.of(interval), false, type);
            }
            if (test instanceof InputTest.Range r) return make(List.of(new Interval(r.low(), r.lowInclusive(), r.high(), r.highInclusive())), false, type);
            if (test instanceof InputTest.AnyOf anyOf) {
                List<Interval> all = new ArrayList<>();
                boolean withNull = false;
                for (InputTest item : anyOf.items()) {
                    Intervals set = of(item, type);
                    all.addAll(set.intervals);
                    withNull |= set.withNull;
                }
                return make(all, withNull, type);
            }
            if (test instanceof InputTest.Not not) return (Intervals) of(not.negated(), type).complement();
            throw new IllegalStateException("not a literal test: " + test);
        }

        static Intervals all(Class<?> type) {
            return new Intervals(List.of(new Interval(null, false, null, false)), true, type);
        }

        /** Discrete bounds made closed, empty intervals dropped, the rest sorted and merged. */
        static Intervals make(List<Interval> intervals, boolean withNull, Class<?> type) {
            List<Interval> closed = new ArrayList<>();
            for (Interval interval : intervals) {
                Interval i = discrete(interval, type);
                if (!i.isEmpty()) closed.add(i);
            }
            // On equal low ends the inclusive one first ([5.. before (5..), so the merge keeps the end.
            closed.sort(Comparator.comparing(Interval::low, (Object a, Object b) -> a == null ? (b == null ? 0 : -1) : b == null ? 1 : Values.compare(a, b))
                    .thenComparing(i -> !i.lowInclusive()));

            List<Interval> merged = new ArrayList<>();
            for (Interval next : closed) {
                if (merged.isEmpty()) {
                    merged.add(next);
                    continue;
                }
                Interval last = merged.get(merged.size() - 1);
                boolean touches = last.high() == null || next.low() == null
                        || Values.compare(next.low(), last.high()) < 0
                        || (Values.compare(next.low(), last.high()) == 0 && (last.highInclusive() || next.lowInclusive()));
                if (!touches) {
                    merged.add(next);
                    continue;
                }
                boolean nextHigher = last.high() != null && (next.high() == null || Values.compare(next.high(), last.high()) > 0
                        || (Values.compare(next.high(), last.high()) == 0 && next.highInclusive()));
                boolean sameLow = last.low() != null && next.low() != null && Values.compare(next.low(), last.low()) == 0;
                boolean lowInclusive = last.lowInclusive() || (sameLow && next.lowInclusive());
                merged.set(merged.size() - 1, nextHigher
                        ? new Interval(last.low(), lowInclusive, next.high(), next.highInclusive())
                        : new Interval(last.low(), lowInclusive, last.high(), last.highInclusive()));
            }
            return new Intervals(List.copyOf(merged), withNull, type);
        }

        private static Interval discrete(Interval interval, Class<?> type) {
            if (!discreteType(type)) return interval;
            Object low = interval.low();
            Object high = interval.high();
            boolean lowInclusive = interval.lowInclusive();
            boolean highInclusive = interval.highInclusive();
            if (low != null && !lowInclusive) {
                low = step(low, 1);
                if (low == null) return EMPTY;                  // > MAX matches nothing
                lowInclusive = true;
            }
            if (high != null && !highInclusive) {
                high = step(high, -1);
                if (high == null) return EMPTY;                 // < MIN matches nothing
                highInclusive = true;
            }
            return new Interval(low, lowInclusive, high, highInclusive);
        }

        private static boolean discreteType(Class<?> type) {
            return type == Integer.class || type == Long.class || type == Short.class || type == Byte.class
                    || type == BigInteger.class || type == LocalDate.class;
        }

        /** The next value up ({@code by} 1) or down (-1); null past the type's limit, where there is none. */
        private static Object step(Object value, int by) {
            boolean up = by > 0;
            if (value instanceof Integer v) return v == (up ? Integer.MAX_VALUE : Integer.MIN_VALUE) ? null : v + by;
            if (value instanceof Long v) return v == (up ? Long.MAX_VALUE : Long.MIN_VALUE) ? null : v + by;
            if (value instanceof Short v) return v == (up ? Short.MAX_VALUE : Short.MIN_VALUE) ? null : (Object) (short) (v + by);
            if (value instanceof Byte v) return v == (up ? Byte.MAX_VALUE : Byte.MIN_VALUE) ? null : (Object) (byte) (v + by);
            if (value instanceof BigInteger v) return v.add(BigInteger.valueOf(by));
            if (value instanceof LocalDate v) return v.equals(up ? LocalDate.MAX : LocalDate.MIN) ? null : v.plusDays(by);
            return value;
        }

        @Override
        public CellSet intersect(CellSet other) {
            Intervals o = (Intervals) other;
            List<Interval> result = new ArrayList<>();
            for (Interval a : intervals) {
                for (Interval b : o.intervals) {
                    Object low;
                    boolean lowInclusive;
                    if (a.low() == null) { low = b.low(); lowInclusive = b.lowInclusive(); }
                    else if (b.low() == null) { low = a.low(); lowInclusive = a.lowInclusive(); }
                    else {
                        int c = Values.compare(a.low(), b.low());
                        low = c >= 0 ? a.low() : b.low();
                        lowInclusive = c > 0 ? a.lowInclusive() : c < 0 ? b.lowInclusive() : a.lowInclusive() && b.lowInclusive();
                    }
                    Object high;
                    boolean highInclusive;
                    if (a.high() == null) { high = b.high(); highInclusive = b.highInclusive(); }
                    else if (b.high() == null) { high = a.high(); highInclusive = a.highInclusive(); }
                    else {
                        int c = Values.compare(a.high(), b.high());
                        high = c <= 0 ? a.high() : b.high();
                        highInclusive = c < 0 ? a.highInclusive() : c > 0 ? b.highInclusive() : a.highInclusive() && b.highInclusive();
                    }
                    result.add(new Interval(low, lowInclusive, high, highInclusive));
                }
            }
            return make(result, withNull && o.withNull, type);
        }

        @Override
        public CellSet complement() {
            List<Interval> gaps = new ArrayList<>();
            Object low = null;
            boolean lowInclusive = false;
            boolean unboundedBelow = true;
            for (Interval interval : intervals) {
                if (interval.low() != null) {
                    gaps.add(new Interval(unboundedBelow ? null : low, lowInclusive, interval.low(), !interval.lowInclusive()));
                }
                if (interval.high() == null) {
                    return make(gaps, !withNull, type);
                }
                low = interval.high();
                lowInclusive = !interval.highInclusive();
                unboundedBelow = false;
            }
            gaps.add(new Interval(unboundedBelow ? null : low, lowInclusive, null, false));
            return make(gaps, !withNull, type);
        }

        @Override
        public boolean isEmpty() {
            return intervals.isEmpty() && !withNull;
        }
    }

    /** A type with no order: a finite set of values, or the complement of one. */
    record Finite(List<Object> values, boolean complemented, boolean withNull) implements CellSet {

        static Finite of(InputTest test) {
            if (test instanceof InputTest.Any) return new Finite(List.of(), true, true);
            if (test instanceof InputTest.IsNull) return new Finite(List.of(), false, true);
            if (test instanceof InputTest.Equals equals) return new Finite(List.of(equals.expected()), false, false);
            if (test instanceof InputTest.Not not) return (Finite) of(not.negated()).complement();
            if (test instanceof InputTest.AnyOf anyOf) {
                CellSet result = new Finite(List.of(), false, false);
                for (InputTest item : anyOf.items()) result = union((Finite) result, of(item));
                return (Finite) result;
            }
            throw new IllegalStateException("not a literal test on an unordered type: " + test);
        }

        private static Finite union(Finite a, Finite b) {
            // a ∪ b = not(not a ∩ not b)
            return (Finite) ((Finite) a.complement()).intersect(b.complement()).complement();
        }

        @Override
        public CellSet intersect(CellSet other) {
            Finite o = (Finite) other;
            boolean withBoth = withNull && o.withNull;
            if (!complemented && !o.complemented) return new Finite(keep(values, o.values, true), false, withBoth);
            if (!complemented) return new Finite(keep(values, o.values, false), false, withBoth);
            if (!o.complemented) return new Finite(keep(o.values, values, false), false, withBoth);
            List<Object> union = new ArrayList<>(values);
            for (Object v : o.values) if (!contains(union, v)) union.add(v);
            return new Finite(union, true, withBoth);
        }

        private static List<Object> keep(List<Object> from, List<Object> other, boolean inOther) {
            List<Object> result = new ArrayList<>();
            for (Object v : from) if (contains(other, v) == inOther) result.add(v);
            return result;
        }

        private static boolean contains(List<Object> values, Object value) {
            for (Object v : values) if (Values.equal(v, value)) return true;
            return false;
        }

        @Override
        public CellSet complement() {
            return new Finite(values, !complemented, !withNull);
        }

        @Override
        public boolean isEmpty() {
            return !complemented && values.isEmpty() && !withNull;
        }

        @Override
        public String toString() {
            return (complemented ? "not" : "") + values + (withNull ? "+null" : "");
        }
    }
}
