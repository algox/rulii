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

import java.util.ArrayList;
import java.util.List;

/**
 * Reads the rows of a decision table written as text: a pipe grid (as a Markdown table is written) or CSV.
 * The first row is the header, naming the columns. Every row keeps the line it is on, for errors.
 *
 * <p>A pipe grid is the first run of lines that start with {@code |}; text before it is ignored (a title in a
 * {@code .md} file), and a Markdown separator row ({@code |---|:---:|}: at least three dashes per cell, so a row of
 * lone {@code -} cells is a row) under the header is skipped. Cells are
 * trimmed; {@code \|} is a pipe inside a cell. A line starting with {@code |} after a gap is an error, so a blank
 * line cannot cut a table in two unnoticed.</p>
 *
 * <p>CSV is RFC 4180: quoted fields with {@code ""} for a quote, line breaks inside quotes allowed. The separator
 * is {@code ;} when the header holds more semicolons than commas (as Excel writes in some locales), else
 * {@code ,}. Blank lines are skipped. A byte order mark is dropped.</p>
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class GridReader {

    /** One row: its cells and the line it is on. */
    record Row(int line, List<String> cells) { }

    /** A read table: the header and the rows under it. */
    record Grid(String source, Row header, List<Row> rows) { }

    private GridReader() {
        super();
    }

    static Grid read(String text, String source, int firstLine, boolean csv) {
        String body = text.startsWith("﻿") ? text.substring(1) : text;
        return csv ? csv(body, source, firstLine) : pipes(body, source, firstLine);
    }

    private static Grid pipes(String text, String source, int firstLine) {
        String[] lines = text.split("\r?\n", -1);
        List<Row> rows = new ArrayList<>();
        int i = 0;
        while (i < lines.length && !lines[i].strip().startsWith("|")) i++;
        while (i < lines.length && lines[i].strip().startsWith("|")) {
            rows.add(new Row(firstLine + i, cells(lines[i].strip())));
            i++;
        }
        for (; i < lines.length; i++) {
            if (lines[i].strip().startsWith("|")) {
                throw new IllegalArgumentException(where(source, firstLine + i) + "the table is interrupted before this line;"
                        + " a table is one run of lines starting with |");
            }
        }
        if (rows.isEmpty()) throw new IllegalArgumentException(where(source, firstLine) + "no table found: no line starts with |");

        Row header = rows.remove(0);
        if (!rows.isEmpty() && separator(rows.get(0))) rows.remove(0);
        return new Grid(source, header, rows);
    }

    private static List<String> cells(String line) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        // the line starts with |; a closing | is optional
        for (int i = 1; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\\' && i + 1 < line.length() && line.charAt(i + 1) == '|') {
                current.append('|');
                i++;
            } else if (c == '|') {
                result.add(current.toString().strip());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        String last = current.toString().strip();
        if (!last.isEmpty()) result.add(last);
        return result;
    }

    private static boolean separator(Row row) {
        if (row.cells().isEmpty()) return false;
        // Three dashes at least, as Markdown tables are written (|---|:---:|): a lone "-" is a cell (any value, none).
        for (String cell : row.cells()) if (!cell.matches(":?-{3,}:?")) return false;
        return true;
    }

    private static Grid csv(String text, String source, int firstLine) {
        char separator = separatorOf(text);
        List<Row> rows = new ArrayList<>();
        List<String> cells = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        boolean wasQuoted = false;
        int line = firstLine;
        int rowLine = firstLine;

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    if (c == '\n') line++;
                    field.append(c);
                }
            } else if (c == '"' && field.toString().isBlank()) {
                quoted = true;
                wasQuoted = true;
                field.setLength(0);
            } else if (c == separator) {
                cells.add(wasQuoted ? field.toString() : field.toString().strip());
                field.setLength(0);
                wasQuoted = false;
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                cells.add(wasQuoted ? field.toString() : field.toString().strip());
                if (!(cells.size() == 1 && cells.get(0).isEmpty() && !wasQuoted)) rows.add(new Row(rowLine, List.copyOf(cells)));
                cells.clear();
                field.setLength(0);
                wasQuoted = false;
                line++;
                rowLine = line;
            } else {
                field.append(c);
            }
        }
        if (quoted) throw new IllegalArgumentException(where(source, rowLine) + "a quoted field is not closed");
        cells.add(wasQuoted ? field.toString() : field.toString().strip());
        if (!(cells.size() == 1 && cells.get(0).isEmpty() && !wasQuoted)) rows.add(new Row(rowLine, List.copyOf(cells)));

        if (rows.isEmpty()) throw new IllegalArgumentException(where(source, firstLine) + "the file is empty");
        Row header = rows.remove(0);
        return new Grid(source, header, rows);
    }

    private static char separatorOf(String text) {
        int commas = 0;
        int semicolons = 0;
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"') quoted = !quoted;
            else if (!quoted && (c == '\n' || c == '\r')) break;
            else if (!quoted && c == ',') commas++;
            else if (!quoted && c == ';') semicolons++;
        }
        return semicolons > commas ? ';' : ',';
    }

    static String where(String source, int line) {
        return source != null ? "[" + source + ":" + line + "] " : "[line " + line + "] ";
    }
}
