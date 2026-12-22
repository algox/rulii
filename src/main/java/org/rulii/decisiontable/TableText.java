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

import org.rulii.lib.spring.util.Assert;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A table written as text, read exactly as {@link DecisionTableBuilder#rows(String)} reads the rows of a decision
 * table: a pipe grid (as a Markdown table is written) or CSV. The first row is the header; every row keeps the line
 * it is on. For tools that take tables in the same form, such as test scenarios.
 * <p>A pipe grid is the first run of lines that start with {@code |}; text before it is ignored (a title in a
 * {@code .md} file), and a Markdown separator row ({@code |---|:---:|}: at least three dashes per cell, so a row of
 * lone {@code -} cells is a row) under the header is skipped. Cells are
 * trimmed; {@code \|} is a pipe inside a cell; a closing {@code |} is optional. A line starting with {@code |}
 * after a gap is an error.</p>
 * <p>CSV is RFC 4180: quoted fields with {@code ""} for a quote, line breaks inside quotes allowed. The separator
 * is {@code ;} when the header holds more semicolons than commas, else {@code ,}. Blank lines are skipped. A byte
 * order mark is dropped.</p>
 * <p>Cells are returned as text; reading them is up to the caller ({@link CellTest}, {@link CellValue}).</p>
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class TableText {

    /**
     * One row of the table.
     *
     * @param line  the line the row starts on.
     * @param cells the row's cells, trimmed (a quoted CSV field is kept as it is); unmodifiable.
     */
    public record Row(int line, List<String> cells) {

        /**
         * @param line  the line the row starts on.
         * @param cells the row's cells; copied.
         */
        public Row {
            cells = List.copyOf(cells);
        }
    }

    private final String source;
    private final Row header;
    private final List<Row> rows;

    private TableText(GridReader.Grid grid) {
        super();
        this.source = grid.source();
        this.header = row(grid.header());
        List<Row> result = new ArrayList<>(grid.rows().size());
        for (GridReader.Row row : grid.rows()) result.add(row(row));
        this.rows = Collections.unmodifiableList(result);
    }

    /**
     * Reads a pipe grid whose first line is line 1, with no source name.
     *
     * @param text the text holding the grid.
     * @return the table.
     * @throws IllegalArgumentException when no grid is found or the grid is interrupted; the message names the line.
     */
    public static TableText pipes(String text) {
        return pipes(text, null, 1);
    }

    /**
     * Reads a pipe grid.
     *
     * @param text      the text holding the grid.
     * @param source    the name messages give for the text, such as its file; may be null.
     * @param firstLine the line number of the text's first line (1 for a whole file).
     * @return the table.
     * @throws IllegalArgumentException when no grid is found or the grid is interrupted; the message names the
     *                                  source and line, as {@code [source:line] ...}.
     */
    public static TableText pipes(String text, String source, int firstLine) {
        Assert.notNull(text, "text cannot be null.");
        return new TableText(GridReader.read(text, source, firstLine, false));
    }

    /**
     * Reads CSV whose first line is line 1, with no source name.
     *
     * @param text the CSV text.
     * @return the table.
     * @throws IllegalArgumentException when the text is empty or a quoted field is not closed.
     */
    public static TableText csv(String text) {
        return csv(text, null, 1);
    }

    /**
     * Reads CSV.
     *
     * @param text      the CSV text.
     * @param source    the name messages give for the text, such as its file; may be null.
     * @param firstLine the line number of the text's first line (1 for a whole file).
     * @return the table.
     * @throws IllegalArgumentException when the text is empty or a quoted field is not closed; the message names
     *                                  the source and line, as {@code [source:line] ...}.
     */
    public static TableText csv(String text, String source, int firstLine) {
        Assert.notNull(text, "text cannot be null.");
        return new TableText(GridReader.read(text, source, firstLine, true));
    }

    /**
     * Returns how a message names a place in this table, as the readers' own messages do: {@code [source:line] }
     * or, with no source, {@code [line n] }.
     *
     * @param line the line.
     * @return the prefix, ending in a space.
     */
    public String where(int line) {
        return GridReader.where(source, line);
    }

    /** @return the name the text was given; may be null. */
    public String getSource() {
        return source;
    }

    /** @return the header: the first row. */
    public Row getHeader() {
        return header;
    }

    /** @return the rows under the header, in order; unmodifiable, may be empty. */
    public List<Row> getRows() {
        return rows;
    }

    @Override
    public String toString() {
        return "TableText{source=" + source + ", header=" + header.cells() + ", rows=" + rows.size() + "}";
    }

    private static Row row(GridReader.Row row) {
        return new Row(row.line(), row.cells());
    }
}
