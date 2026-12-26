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

import org.rulii.lib.spring.core.NestedExceptionUtils;
import org.rulii.validation.RuleViolation;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Prints a {@link RuleTrace} as an indented tree.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class TraceText {

    private static final String NL = System.lineSeparator();

    private TraceText() {
        super();
    }

    static String print(RuleTrace trace, MaskedTexts masks) {
        StringBuilder text = new StringBuilder();
        List<TraceNode> roots = trace.getRoots();
        String mainThread = roots.isEmpty() ? trace.getInfo().threadName() : roots.get(0).getThreadName();
        printBindings("bindings at start", trace.getStartBindings(), text);
        if (roots.isEmpty()) text.append("(nothing ran)").append(NL);
        for (TraceNode node : roots) print(node, 0, mainThread, masks, text);
        printBindings("bindings at end", trace.getEndBindings(), text);
        if (trace.getException() != null) text.append("exception: ").append(describe(trace.getException(), masks)).append(NL);

        List<RuleViolation> violations = trace.getViolations();
        if (violations != null && !violations.isEmpty()) {
            text.append("violations:").append(NL);
            for (RuleViolation violation : violations) {
                text.append("  ").append(violation.getErrorCode()).append(" (").append(violation.getRuleName())
                        .append(")").append(NL);
            }
        }

        if (trace.isTruncated()) text.append("(truncated: a limit was reached)").append(NL);
        return text.toString();
    }

    private static void print(TraceNode node, int depth, String mainThread, MaskedTexts masks,
                              StringBuilder text) {
        String indent = "  ".repeat(depth);
        text.append(indent);

        if (node instanceof Call call) {
            printCall(call, masks, text);
        } else if (node instanceof RuleRun run) {
            String status = run.getStatus() == null ? "?" : run.getStatus().name();
            text.append(run.getPosition()).append(' ').append(String.format("%-8s", status)).append(' ')
                    .append(run.getName());
        } else {
            text.append(((TraceEntry) node).getKind()).append(' ').append(node.getName());
        }

        String details = node.details(masks);
        if (!details.isEmpty()) text.append("  (").append(details).append(')');
        if (mainThread != null && !mainThread.equals(node.getThreadName())) {
            text.append("  [").append(node.getThreadName()).append(']');
        }
        text.append(NL);

        printExtras(node, indent + "  ", masks, text);
        for (TraceNode child : node.getChildren()) print(child, depth + 1, mainThread, masks, text);
    }

    private static void printCall(Call call, MaskedTexts masks, StringBuilder text) {
        String arguments = call.getArguments().stream().map(Argument::toString).collect(Collectors.joining(", "));
        // A bind step or an iteration has no runnable: its kind is its name.
        if (call.getRunnable() == null) text.append(call.getName()).append(arguments.isEmpty() ? "" : "(" + arguments + ")");
        else text.append(call.getKind().label()).append(' ').append(call.getName()).append('(').append(arguments).append(')');
        if (call.getException() != null) text.append(" threw ").append(describe(call.getException(), masks));
        else if (call.getResult() != null) text.append(" -> ").append(call.getResult());
        else if (!call.isFinished()) text.append(" (did not finish)");
    }

    private static void printExtras(TraceNode node, String indent, MaskedTexts masks, StringBuilder text) {
        if (node instanceof Call call) {
            if (call.getScriptLanguage() != null) {
                text.append(indent).append(call.getScriptLanguage()).append(": ").append(firstLine(call.getScriptText()))
                        .append(NL);
                if (!call.getScriptReads().isEmpty()) {
                    text.append(indent).append("read ").append(join(call.getScriptReads())).append(NL);
                }
            }
            for (Change change : call.getChanges()) text.append(indent).append(change).append(NL);
        } else if (node instanceof DecisionTableRun run) {
            if (!run.getInputs().isEmpty()) text.append(indent).append("inputs ").append(join(run.getInputs())).append(NL);
            for (DecisionTableRun.MatchedRow row : run.getMatchedRows()) {
                if (!row.outputs().isEmpty()) {
                    text.append(indent).append(row.name()).append(" -> ").append(join(row.outputs())).append(NL);
                }
            }
            printInputCheck(run.getInputCheck(), indent, masks, text);
        } else if (node instanceof RuleSetRun run) {
            printInputCheck(run.getInputCheck(), indent, masks, text);
        } else if (node instanceof RuleFlowRun run) {
            printInputCheck(run.getInputCheck(), indent, masks, text);
            if (run.getEarlyExitResult() != null) text.append(indent).append("exit result ").append(run.getEarlyExitResult()).append(NL);
        }
    }

    private static void printBindings(String label, Map<String, RecordedValue> bindings, StringBuilder text) {
        if (bindings == null) return;
        text.append(label).append(": ").append(bindings.isEmpty() ? "(none)" : join(bindings)).append(NL);
    }

    private static void printInputCheck(InputCheck check, String indent, MaskedTexts masks, StringBuilder text) {
        if (check == null || check.inputs().isEmpty() && check.passed()) return;
        text.append(indent).append("input check ").append(check.passed() ? "passed" : "failed");
        if (!check.inputs().isEmpty()) {
            text.append(": ").append(check.inputs().stream().map(Argument::toString).collect(Collectors.joining(", ")));
        }
        if (!check.passed()) text.append(" (").append(describe(check.failure(), masks)).append(')');
        text.append(NL);
    }

    private static String join(Map<String, RecordedValue> values) {
        return values.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining(", "));
    }

    /**
     * @param masks the masked values to hide in the messages; null for none.
     * @return the exception's class and message, then the same for its root cause when that is another exception.
     */
    static String describe(Throwable e, MaskedTexts masks) {
        Throwable root = NestedExceptionUtils.getRootCause(e);
        String text = e.getClass().getSimpleName() + ": " + firstLine(MaskedTexts.hide(masks, e.getMessage()));
        if (root != null) text += " <- " + root.getClass().getSimpleName() + ": " + firstLine(MaskedTexts.hide(masks, root.getMessage()));
        return text;
    }

    static String firstLine(String message) {
        if (message == null) return "";
        int end = message.indexOf('\n');
        return (end < 0 ? message : message.substring(0, end)).strip();
    }
}
