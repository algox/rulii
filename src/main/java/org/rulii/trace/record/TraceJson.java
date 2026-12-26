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

import org.rulii.lib.json.JsonWriter;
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

    static String write(RuleTrace trace, MaskedTexts masks) {
        Json json = new Json(masks);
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
                for (Exception e : run.getHandledExceptions()) {
                    json.element();
                    json.exception(e);
                }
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
            json.optString("message", MaskedTexts.hide(json.masks, violation.getErrorMessage()));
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
            json.field("value");
            json.value(argument.value());
            json.close('}');
        }
        json.close(']');
    }

    /** Adds what a trace holds; the {@code opt} methods leave out empty fields. */
    private static final class Json extends JsonWriter {

        private final MaskedTexts masks;

        Json(MaskedTexts masks) {
            super();
            this.masks = masks;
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
            if (e == null) return;
            field(name);
            exception(e);
        }

        void optValue(String name, RecordedValue value) {
            if (value == null) return;
            field(name);
            value(value);
        }

        void optValues(String name, Map<String, RecordedValue> values) {
            if (values == null || values.isEmpty()) return;
            field(name).open('{');
            for (Map.Entry<String, RecordedValue> entry : values.entrySet()) {
                field(entry.getKey());
                value(entry.getValue());
            }
            close('}');
        }

        void exception(Throwable e) {
            open('{');
            field("type").string(e.getClass().getName());
            optString("message", MaskedTexts.hide(masks, e.getMessage()));
            field("description").string(TraceText.describe(e, masks));
            close('}');
        }

        void value(RecordedValue value) {
            open('{');
            optString("type", value.getTypeName());
            field("text").string(value.getText());
            optTrue("truncated", value.isTruncated());
            optTrue("masked", value.isMasked());
            optTrue("toStringFailed", value.isToStringFailed());
            close('}');
        }
    }
}
