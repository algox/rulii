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

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Writes a {@link CoverageReport} as text.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class CoverageText {

    private static final String NL = System.lineSeparator();
    private static final String DASH = "-";
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private CoverageText() {
        super();
    }

    static String print(CoverageReport report) {
        StringBuilder text = new StringBuilder();
        text.append("rulii rule coverage").append(report.getName() != null ? " [" + report.getName() + "]" : "")
                .append("   ").append(WHEN.format(report.getTaken()))
                .append("   ").append(String.format(Locale.ROOT, "%,d", report.getRunsSeen())).append(" runs seen")
                .append(report.isRunning() ? "   (running)" : "").append(NL);
        text.append("Measured: ").append(report.getMeasured());
        if (!report.getExcluded().isEmpty()) text.append("   Excluded: ").append(report.getExcluded().stream()
                .map(e -> e.name() + " (" + e.reason() + ")").collect(Collectors.joining(", ")));
        if (!report.isBranches()) text.append("   Branches: off");
        text.append(NL);
        if (report.getNotMeasured() > 0) {
            text.append("Not measured: ").append(report.getNotMeasured()).append(report.getNotMeasured() == 1 ? " run" : " runs")
                    .append(" (").append(String.join(", ", report.getNotMeasuredNames()))
                    .append(report.getNotMeasuredNames().size() == Collector.MAX_NAMES ? ", ..." : "").append(")").append(NL);
        }

        text.append(NL).append("Summary").append(NL);
        Grid summary = new Grid();
        for (Metric metric : report.getMetrics().values()) {
            summary.row("  " + metric.measure().getLabel(), metric.covered() + " / " + metric.total(),
                    metric.isEmpty() ? DASH : percent(metric));
        }
        summary.print(text);

        if (!report.getRules().isEmpty()) {
            text.append(NL);
            Grid rules = new Grid();
            rules.row("Rules", "runs", "pass", "fail", "skip", "error", "then", "otherwise", "");
            for (RuleItem rule : report.getRules()) {
                rules.row("  " + rule.label(), n(rule.runs()), n(rule.passed()), n(rule.failed()), n(rule.skipped()),
                        n(rule.errors()), rule.hasThen() ? n(rule.passed()) : DASH,
                        rule.hasOtherwise() ? n(rule.failed()) : DASH, rule.reach().getLabel());
            }
            rules.print(text);
        }

        if (!report.getRuleSets().isEmpty()) {
            text.append(NL);
            Grid sets = new Grid();
            sets.row("Rule sets", "runs", "stopped early", "skipped", "errors", "");
            for (RuleSetItem set : report.getRuleSets()) {
                sets.row("  " + set.name(), n(set.runs()), n(set.stoppedEarly()), n(set.skipped()), n(set.errors()),
                        set.runs() == 0 ? "never ran" : "");
                for (MemberItem member : set.members()) {
                    if (inSeveralSets(report, member)) {
                        sets.row("    " + member.label(), n(member.runs()), "pass " + member.passed(),
                                "fail " + member.failed(), "", member.reach().getLabel());
                    }
                }
            }
            sets.print(text);
        }

        if (!report.getTables().isEmpty()) {
            text.append(NL);
            Grid tables = new Grid();
            tables.row("Decision tables", "runs", "no match", "default", "skipped", "errors", "");
            for (TableItem table : report.getTables()) {
                tables.row("  " + table.name(), n(table.runs()), table.hasDefault() ? DASH : n(table.noMatch()),
                        table.hasDefault() ? n(table.defaultUsed()) : DASH, n(table.skipped()), n(table.errors()),
                        table.runs() == 0 ? "never ran" : "");
                for (RowItem row : table.rows()) {
                    tables.row("    " + row.label(), n(row.matched()), "", "", "", "",
                            row.covered() ? "covered" : "never matched");
                }
            }
            tables.print(text);
        }

        if (!report.getFlows().isEmpty()) {
            text.append(NL);
            Grid flows = new Grid();
            flows.row("Rule flows", "runs", "ways", "");
            for (FlowItem flow : report.getFlows()) {
                flows.row("  " + flow.name(), n(flow.runs()), flowNotes(flow), flow.runs() == 0 ? "never ran" : "");
                List<Object> parts = new ArrayList<>();
                parts.addAll(flow.steps());
                for (BranchItem branch : flow.branches()) {
                    if (flow.steps().stream().noneMatch(s -> s.path().equals(branch.path()))) parts.add(branch);
                }
                parts.sort((a, b) -> comparePaths(path(a), path(b)));
                for (Object part : parts) {
                    if (part instanceof StepItem step) {
                        BranchItem branch = flow.branches().stream().filter(b -> b.path().equals(step.path()))
                                .findFirst().orElse(null);
                        flows.row("    " + step.path() + " " + step.label(), n(step.reached()),
                                branch != null ? ways(branch) : "",
                                stepStatus(step, branch));
                    } else {
                        BranchItem branch = (BranchItem) part;
                        flows.row("    " + branch.path() + " " + branch.label(), "", ways(branch), branchStatus(branch));
                    }
                }
            }
            flows.print(text);
        }

        List<String> missing = new ArrayList<>();
        missingLine(missing, "Never ran:", report.getMissing(Measure.RULES_RAN));
        missingLine(missing, "Never failed:", report.getRules().stream()
                .filter(r -> r.reach() == Reach.NEVER_FAILED).map(RuleItem::label).toList());
        missingLine(missing, "Never passed:", report.getRules().stream()
                .filter(r -> r.reach() == Reach.NEVER_PASSED).map(RuleItem::label).toList());
        missingLine(missing, "No outcome:", report.getRules().stream()
                .filter(r -> r.reach() == Reach.NO_OUTCOME).map(RuleItem::label).toList());
        missingLine(missing, "Rows never matched:", report.getMissing(Measure.ROWS));
        missingLine(missing, "Steps never reached:", report.getMissing(Measure.FLOW_STEPS));
        missingLine(missing, "Branches:", report.getMissing(Measure.FLOW_BRANCHES));
        if (!missing.isEmpty()) {
            text.append(NL).append("Missing").append(NL);
            missing.forEach(line -> text.append(line).append(NL));
        }

        if (!report.getWarnings().isEmpty()) {
            text.append(NL).append("Warnings").append(NL);
            report.getWarnings().forEach(w -> text.append("  ").append(w).append(NL));
        }
        return text.toString();
    }

    /** A share in whole percent, rounded down so that short of everything never reads 100%. */
    static String percent(Metric metric) {
        return metric.isEmpty() ? "100%" : percent(Math.floor(metric.percent()));
    }

    static String percent(double value) {
        return (value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.ROOT, "%.1f", value)) + "%";
    }

    /** The way a branch never went: {@code never true}, {@code never had items} ... */
    static String never(BranchItem branch) {
        boolean when = branch.kind() == BranchItem.Kind.WHEN;
        if (branch.taken() == 0 && branch.notTaken() == 0) return "never ran";
        if (branch.taken() == 0) return when ? "never true" : "never had items";
        if (branch.notTaken() == 0) return when ? "never false" : "never empty";
        return "covered";
    }

    private static String ways(BranchItem branch) {
        if (!branch.measured()) return "not measured";
        return branch.kind() == BranchItem.Kind.WHEN
                ? "true " + branch.taken() + "  false " + branch.notTaken()
                : "items " + branch.taken() + "  empty " + branch.notTaken();
    }

    private static String branchStatus(BranchItem branch) {
        return branch.measured() ? never(branch) : branch.note();
    }

    private static String stepStatus(StepItem step, BranchItem branch) {
        if (!step.covered()) return "never reached";
        return branch != null ? branchStatus(branch) : "covered";
    }

    private static String flowNotes(FlowItem flow) {
        List<String> notes = new ArrayList<>();
        if (flow.errors() > 0) notes.add("errors " + flow.errors());
        if (flow.earlyExits() > 0) notes.add("early exits " + flow.earlyExits());
        if (flow.handledInStep() > 0) notes.add("handled in step " + flow.handledInStep());
        if (flow.handledByFlow() > 0) notes.add("handled by flow " + flow.handledByFlow());
        return String.join(", ", notes);
    }

    private static boolean inSeveralSets(CoverageReport report, MemberItem member) {
        return report.getRules().stream().anyMatch(r -> r.name().equals(member.ruleName()) && r.sets().size() > 1);
    }

    private static String path(Object part) {
        return part instanceof StepItem step ? step.path() : ((BranchItem) part).path();
    }

    /** Orders {@code 2} before {@code 2.then.1} before {@code 2.else.1} before {@code 10}. */
    static int comparePaths(String a, String b) {
        String[] left = a.split("\\.");
        String[] right = b.split("\\.");
        for (int i = 0; i < Math.min(left.length, right.length); i++) {
            int result = comparePart(left[i], right[i]);
            if (result != 0) return result;
        }
        return Integer.compare(left.length, right.length);
    }

    private static int comparePart(String a, String b) {
        boolean leftNumber = !a.isEmpty() && a.chars().allMatch(Character::isDigit);
        boolean rightNumber = !b.isEmpty() && b.chars().allMatch(Character::isDigit);
        if (leftNumber && rightNumber) return Integer.compare(Integer.parseInt(a), Integer.parseInt(b));
        return Integer.compare(order(a), order(b)) != 0 ? Integer.compare(order(a), order(b)) : a.compareTo(b);
    }

    private static int order(String part) {
        return switch (part) {
            case "then" -> 0;
            case "else" -> 1;
            default -> 2;
        };
    }

    private static void missingLine(List<String> lines, String label, List<String> items) {
        if (items.isEmpty()) return;
        lines.add(String.format(Locale.ROOT, "  %-22s%s", label, String.join(", ", items)));
    }

    private static String n(long value) {
        return String.valueOf(value);
    }

    /** Columns: the first left-aligned, numbers right-aligned, the last (a note) left-aligned. */
    private static final class Grid {

        private final List<String[]> rows = new ArrayList<>();

        Grid() {
            super();
        }

        void row(String... cells) {
            rows.add(cells);
        }

        void print(StringBuilder text) {
            int columns = rows.stream().mapToInt(r -> r.length).max().orElse(0);
            int[] widths = new int[columns];
            for (String[] row : rows) for (int i = 0; i < row.length; i++) widths[i] = Math.max(widths[i], row[i].length());
            for (String[] row : rows) {
                StringBuilder line = new StringBuilder();
                for (int i = 0; i < row.length; i++) {
                    String cell = row[i];
                    if (i == 0) line.append(cell).append(" ".repeat(widths[0] - cell.length()));
                    else if (i == row.length - 1 && i > 1) line.append("   ").append(cell);
                    else line.append("  ").append(" ".repeat(widths[i] - cell.length())).append(cell);
                }
                text.append(line.toString().stripTrailing()).append(NL);
            }
        }
    }
}
