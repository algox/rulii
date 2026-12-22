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
import java.util.Locale;

/**
 * Writes a {@link CoverageReport} as JSON, format {@value CoverageReport#FORMAT}.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class CoverageJson {

    private CoverageJson() {
        super();
    }

    static String write(CoverageReport report) {
        Json json = new Json();
        json.open('{');
        json.field("format").string(CoverageReport.FORMAT);
        if (report.getName() != null) json.field("name").string(report.getName());
        json.field("measured").string(report.getMeasured());
        json.field("started").string(report.getStarted().toString());
        json.field("since").string(report.getSince().toString());
        json.field("taken").string(report.getTaken().toString());
        json.field("running").raw(String.valueOf(report.isRunning()));
        json.field("branches").raw(String.valueOf(report.isBranches()));
        json.field("runsSeen").raw(String.valueOf(report.getRunsSeen()));
        json.field("notMeasured").raw(String.valueOf(report.getNotMeasured()));
        strings(json, "notMeasuredNames", report.getNotMeasuredNames());

        json.field("summary").open('{');
        for (Metric metric : report.getMetrics().values()) {
            json.field(metric.measure().getKey()).open('{');
            json.field("covered").raw(String.valueOf(metric.covered()));
            json.field("total").raw(String.valueOf(metric.total()));
            // Rounded down, as the text is: short of everything never reads 100.
            double tenths = metric.total() == 0 ? 100.0 : Math.floorDiv(metric.covered() * 1000L, (long) metric.total()) / 10.0;
            json.field("percent").raw(String.format(Locale.ROOT, "%.1f", tenths));
            json.close('}');
        }
        json.close('}');

        json.field("rules").open('[');
        for (RuleItem rule : report.getRules()) {
            json.element().open('{');
            json.field("name").string(rule.name());
            json.field("label").string(rule.label());
            strings(json, "in", rule.sets());
            json.field("runs").raw(String.valueOf(rule.runs()));
            json.field("pass").raw(String.valueOf(rule.passed()));
            json.field("fail").raw(String.valueOf(rule.failed()));
            json.field("skip").raw(String.valueOf(rule.skipped()));
            json.field("error").raw(String.valueOf(rule.errors()));
            json.field("then").raw(rule.hasThen() ? String.valueOf(rule.passed()) : "null");
            json.field("otherwise").raw(rule.hasOtherwise() ? String.valueOf(rule.failed()) : "null");
            json.field("status").string(rule.reach().getKey());
            json.close('}');
        }
        json.close(']');

        json.field("ruleSets").open('[');
        for (RuleSetItem set : report.getRuleSets()) {
            json.element().open('{');
            json.field("name").string(set.name());
            json.field("runs").raw(String.valueOf(set.runs()));
            json.field("stoppedEarly").raw(String.valueOf(set.stoppedEarly()));
            json.field("skipped").raw(String.valueOf(set.skipped()));
            json.field("errors").raw(String.valueOf(set.errors()));
            json.field("rules").open('[');
            for (MemberItem member : set.members()) {
                json.element().open('{');
                json.field("name").string(member.ruleName());
                json.field("runs").raw(String.valueOf(member.runs()));
                json.field("pass").raw(String.valueOf(member.passed()));
                json.field("fail").raw(String.valueOf(member.failed()));
                json.field("skip").raw(String.valueOf(member.skipped()));
                json.field("error").raw(String.valueOf(member.errors()));
                json.close('}');
            }
            json.close(']');
            json.close('}');
        }
        json.close(']');

        json.field("decisionTables").open('[');
        for (TableItem table : report.getTables()) {
            json.element().open('{');
            json.field("name").string(table.name());
            json.field("runs").raw(String.valueOf(table.runs()));
            json.field("noMatch").raw(table.hasDefault() ? "null" : String.valueOf(table.noMatch()));
            json.field("default").raw(table.hasDefault() ? String.valueOf(table.defaultUsed()) : "null");
            json.field("skipped").raw(String.valueOf(table.skipped()));
            json.field("errors").raw(String.valueOf(table.errors()));
            json.field("rows").open('[');
            for (RowItem row : table.rows()) {
                json.element().open('{');
                json.field("number").raw(String.valueOf(row.number()));
                if (row.id() != null) json.field("id").string(row.id());
                json.field("rule").string(row.ruleName());
                json.field("matched").raw(String.valueOf(row.matched()));
                json.close('}');
            }
            json.close(']');
            json.close('}');
        }
        json.close(']');

        json.field("ruleFlows").open('[');
        for (FlowItem flow : report.getFlows()) {
            json.element().open('{');
            json.field("name").string(flow.name());
            json.field("runs").raw(String.valueOf(flow.runs()));
            json.field("errors").raw(String.valueOf(flow.errors()));
            json.field("earlyExits").raw(String.valueOf(flow.earlyExits()));
            json.field("handledInStep").raw(String.valueOf(flow.handledInStep()));
            json.field("handledByFlow").raw(String.valueOf(flow.handledByFlow()));
            json.field("steps").open('[');
            for (StepItem step : flow.steps()) {
                json.element().open('{');
                json.field("path").string(step.path());
                json.field("step").string(step.label());
                json.field("reached").raw(String.valueOf(step.reached()));
                json.close('}');
            }
            json.close(']');
            json.field("branches").open('[');
            for (BranchItem branch : flow.branches()) {
                boolean when = branch.kind() == BranchItem.Kind.WHEN;
                json.element().open('{');
                json.field("path").string(branch.path());
                json.field("step").string(branch.label());
                json.field("kind").string(when ? "when" : "forEach");
                json.field("measured").raw(String.valueOf(branch.measured()));
                if (branch.measured()) {
                    json.field(when ? "true" : "items").raw(String.valueOf(branch.taken()));
                    json.field(when ? "false" : "empty").raw(String.valueOf(branch.notTaken()));
                } else {
                    json.field("note").string(branch.note());
                }
                json.close('}');
            }
            json.close(']');
            json.close('}');
        }
        json.close(']');

        json.field("excluded").open('[');
        for (ExcludedItem item : report.getExcluded()) {
            json.element().open('{');
            json.field("name").string(item.name());
            json.field("kind").string(item.kind());
            json.field("reason").string(item.reason());
            json.close('}');
        }
        json.close(']');
        strings(json, "warnings", report.getWarnings());
        json.close('}');
        return json.toString();
    }

    private static void strings(Json json, String name, List<String> values) {
        json.field(name).open('[');
        for (String value : values) json.element().string(value);
        json.close(']');
    }

    private static final class Json {

        private final StringBuilder text = new StringBuilder();
        private boolean first = true;

        Json() {
            super();
        }

        Json open(char c) {
            text.append(c);
            first = true;
            return this;
        }

        Json close(char c) {
            text.append(c);
            first = false;
            return this;
        }

        Json field(String name) {
            if (!first) text.append(',');
            first = false;
            quote(name);
            text.append(':');
            return this;
        }

        Json element() {
            if (!first) text.append(',');
            first = false;
            return this;
        }

        Json raw(String value) {
            text.append(value);
            first = false;
            return this;
        }

        Json string(String value) {
            if (value == null) return raw("null");
            quote(value);
            first = false;
            return this;
        }

        private void quote(String value) {
            text.append('"');
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                switch (c) {
                    case '"' -> text.append("\\\"");
                    case '\\' -> text.append("\\\\");
                    case '\n' -> text.append("\\n");
                    case '\r' -> text.append("\\r");
                    case '\t' -> text.append("\\t");
                    case '\b' -> text.append("\\b");
                    case '\f' -> text.append("\\f");
                    default -> {
                        if (c < 0x20) text.append(String.format("\\u%04x", (int) c));
                        else text.append(c);
                    }
                }
            }
            text.append('"');
        }

        @Override
        public String toString() {
            return text.toString();
        }
    }
}
