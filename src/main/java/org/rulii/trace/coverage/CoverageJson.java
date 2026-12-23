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

import org.rulii.lib.json.JsonWriter;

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
        JsonWriter json = new JsonWriter();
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
            json.field("kind").string(switch (item.kind()) {
                case RULE -> "rule";
                case RULE_SET -> "ruleSet";
                case DECISION_TABLE -> "decisionTable";
                case RULE_FLOW -> "ruleFlow";
            });
            json.field("reason").string(item.reason());
            json.close('}');
        }
        json.close(']');
        strings(json, "warnings", report.getWarnings());
        json.close('}');
        return json.toString();
    }

    private static void strings(JsonWriter json, String name, List<String> values) {
        json.field(name).open('[');
        for (String value : values) json.element().string(value);
        json.close(']');
    }
}
