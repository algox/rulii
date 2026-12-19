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
package org.rulii.trace.record;

import org.rulii.ruleflow.command.RuleFlowCommand;
import org.rulii.validation.RuleViolation;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Writes a {@link RuleTrace} as JSON (format {@value RuleTrace#JSON_FORMAT}), without a JSON library.
 *
 * <p>A field that is null, false or empty is left out: a reader takes a missing field as null, false or empty. The
 * trace always has {@code format}, {@code id}, {@code mode}, {@code startTime}, {@code thread},
 * {@code durationNanos} and {@code nodes}; and when there is one, {@code name}, {@code valuesRecorded},
 * {@code truncated}, {@code startBindings} and {@code endBindings} (name to value), {@code result},
 * {@code exception} and {@code violations}. Each node always has {@code type} ({@code rule}, {@code ruleSet},
 * {@code decisionTable}, {@code ruleFlow} or {@code call}), {@code name}, {@code thread} and
 * {@code startOffsetNanos}; {@code durationNanos} once it finished, else {@code "unfinished": true}; then
 * {@code exception}, its own fields and {@code children}. A value is {@code {"type", "text"}} plus
 * {@code "truncated"}, {@code "masked"} or {@code "toStringFailed"} when true; the value null is
 * {@code {"text": "null"}}.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class TraceJson {

    private TraceJson() {
        super();
    }

    static String write(RuleTrace trace) {
        Json json = new Json();
        json.open('{');
        json.field("format").string(RuleTrace.JSON_FORMAT);
        json.field("id").raw(Long.toString(trace.getInfo().id()));
        json.field("mode").string(trace.getInfo().mode().name());
        json.field("startTime").string(trace.getInfo().startTime().toString());
        json.field("thread").string(trace.getInfo().threadName());
        json.optString("name", trace.getInfo().name());
        json.field("durationNanos").raw(Long.toString(trace.getDuration().toNanos()));
        json.optTrue("valuesRecorded", trace.isValuesRecorded());
        json.optTrue("truncated", trace.isTruncated());
        json.optValues("startBindings", trace.getStartBindings());
        json.optValues("endBindings", trace.getEndBindings());
        json.optValue("result", trace.getResultValue());
        json.optException("exception", trace.getException());
        violations(json, "violations", trace.getViolations());
        json.field("nodes");
        nodes(json, trace.getRoots());
        json.close('}');
        return json.toString();
    }

    private static void nodes(Json json, List<TraceNode> nodes) {
        json.open('[');
        for (TraceNode node : nodes) {
            json.element();
            node(json, node);
        }
        json.close(']');
    }

    private static void node(Json json, TraceNode node) {
        json.open('{');
        json.field("type").string(node instanceof TraceEntry entry ? entry.getKind() : "call");
        json.field("name").string(node.getName());
        json.field("thread").string(node.getThreadName());
        json.field("startOffsetNanos").raw(Long.toString(node.getStartOffset().toNanos()));
        Duration duration = node.getDuration();
        if (duration != null) json.field("durationNanos").raw(Long.toString(duration.toNanos()));
        else json.field("unfinished").raw("true");
        json.optException("exception", node.getException());

        if (node instanceof Call call) {
            json.field("kind").string(call.getKind().name());
            arguments(json, "arguments", call.getArguments());
            json.optString("scriptLanguage", call.getScriptLanguage());
            json.optString("script", call.getScriptText());
            json.optValues("scriptReads", call.getScriptReads());
            json.optValue("result", call.getResult());

            if (!call.getChanges().isEmpty()) {
                json.field("changes").open('[');
                for (Change change : call.getChanges()) {
                    json.element().open('{');
                    json.field("name").string(change.name());
                    json.optTrue("argument", change.argument());
                    json.optValue("before", change.before());
                    json.optValue("after", change.after());
                    json.close('}');
                }
                json.close(']');
            }
        } else if (node instanceof RuleRun run) {
            json.field("position").raw(Integer.toString(run.getPosition()));
            json.optString("status", run.getStatus() == null ? null : run.getStatus().name());
            json.optBoolean("preCondition", run.getPreCondition());
            json.optBoolean("condition", run.getCondition());
            json.optTrue("thenRun", run.isThenRun());
            json.optTrue("otherwiseRun", run.isOtherwiseRun());
            violations(json, "violations", run.getViolations());
        } else if (node instanceof RuleSetRun run) {
            inputCheck(json, run.getInputCheck());
            json.optBoolean("preCondition", run.getPreCondition());
            json.optTrue("initializerRun", run.isInitializerRun());
            json.optString("stoppedAfter", run.getStoppedAfter() == null ? null : run.getStoppedAfter().getName());
            json.optTrue("finalizerRun", run.isFinalizerRun());
            json.optTrue("resultExtracted", run.isResultExtracted());
            json.optString("status", run.getStatus() == null ? null : String.valueOf(run.getStatus()));

            if (run instanceof DecisionTableRun table) {
                json.optTrue("decided", table.isDecided());
                json.optTrue("defaultUsed", table.isDefaultUsed());
                json.optValues("inputs", table.getInputs());

                if (!table.getMatchedRows().isEmpty()) {
                    json.field("matchedRows").open('[');
                    for (DecisionTableRun.MatchedRow row : table.getMatchedRows()) {
                        json.element().open('{');
                        json.field("number").raw(Integer.toString(row.number()));
                        json.optString("id", row.id());
                        json.field("ruleName").string(row.ruleName());
                        json.optValues("outputs", row.outputs());
                        json.close('}');
                    }
                    json.close(']');
                }
            }
        } else if (node instanceof RuleFlowRun run) {
            inputCheck(json, run.getInputCheck());

            if (!run.getCommands().isEmpty()) {
                json.field("commands").open('[');
                for (RuleFlowCommand command : run.getCommands()) json.element().string(command.getClass().getSimpleName());
                json.close(']');
            }

            if (!run.getHandledExceptions().isEmpty()) {
                json.field("handledExceptions").open('[');
                for (Exception e : run.getHandledExceptions()) json.element().exception(e);
                json.close(']');
            }

            json.optTrue("earlyExit", run.isEarlyExit());
            json.optValue("earlyExitResult", run.getEarlyExitResult());
            json.optTrue("finalizerRun", run.isFinalizerRun());
            json.optTrue("resultExtracted", run.isResultExtracted());
        }

        List<TraceNode> children = node.getChildren();
        if (!children.isEmpty()) {
            json.field("children");
            nodes(json, children);
        }
        json.close('}');
    }

    private static void violations(Json json, String name, List<RuleViolation> violations) {
        if (violations == null || violations.isEmpty()) return;
        json.field(name).open('[');
        for (RuleViolation violation : violations) {
            json.element().open('{');
            json.field("ruleName").string(violation.getRuleName());
            json.field("errorCode").string(violation.getErrorCode());
            json.optString("severity", violation.getSeverity() == null ? null : String.valueOf(violation.getSeverity()));
            json.optString("message", violation.getErrorMessage());
            json.close('}');
        }
        json.close(']');
    }

    private static void inputCheck(Json json, InputCheck check) {
        if (check == null) return;
        json.field("inputCheck").open('{');
        json.field("passed").raw(Boolean.toString(check.passed()));
        json.optException("failure", check.failure());
        arguments(json, "inputs", check.inputs());
        json.close('}');
    }

    private static void arguments(Json json, String name, List<Argument> arguments) {
        if (arguments.isEmpty()) return;
        json.field(name).open('[');
        for (Argument argument : arguments) {
            json.element().open('{');
            json.field("name").string(argument.name());
            json.field("type").string(argument.typeName());
            json.optString("binding", argument.bindingName());
            json.field("value").value(argument.value());
            json.close('}');
        }
        json.close(']');
    }

    /** A small JSON writer: tracks whether a comma is due; the {@code opt} methods leave out empty fields. */
    private static final class Json {

        private final StringBuilder text = new StringBuilder();
        private boolean first = true;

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

        void optString(String name, String value) {
            if (value != null) field(name).string(value);
        }

        void optTrue(String name, boolean value) {
            if (value) field(name).raw("true");
        }

        /** A yes/no that may be unknown: written when known, false included. */
        void optBoolean(String name, Boolean value) {
            if (value != null) field(name).raw(value.toString());
        }

        void optException(String name, Throwable e) {
            if (e != null) field(name).exception(e);
        }

        void optValue(String name, RecordedValue value) {
            if (value != null) field(name).value(value);
        }

        void optValues(String name, Map<String, RecordedValue> values) {
            if (values == null || values.isEmpty()) return;
            field(name).open('{');
            for (Map.Entry<String, RecordedValue> entry : values.entrySet()) field(entry.getKey()).value(entry.getValue());
            close('}');
        }

        Json exception(Throwable e) {
            open('{');
            field("type").string(e.getClass().getName());
            optString("message", e.getMessage());
            field("description").string(TraceText.describe(e));
            return close('}');
        }

        Json value(RecordedValue value) {
            open('{');
            optString("type", value.getTypeName());
            field("text").string(value.getText());
            optTrue("truncated", value.isTruncated());
            optTrue("masked", value.isMasked());
            optTrue("toStringFailed", value.isToStringFailed());
            return close('}');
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
