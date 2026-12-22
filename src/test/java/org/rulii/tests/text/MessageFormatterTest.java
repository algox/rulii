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
package org.rulii.tests.text;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.rulii.text.*;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleResult;
import org.rulii.validation.RuleViolation;
import org.rulii.validation.RuleViolations;
import org.rulii.validation.rules.Validators;

import java.util.List;
import java.util.Locale;

/**
 * Test class for MessageFormatter and FormattedTextParser.
 *
 * @author Max Arulananthan
 * @since 1.0
 */
public class MessageFormatterTest {

    public MessageFormatterTest() {
        super();
    }

    @Test
    public void testParseNormalString() {
        String template = "Name: ${name}, Age: ${age}";
        FormattedText formattedText = FormattedTextParser.parse(template);
        List<Placeholder> placeholders = formattedText.getPlaceholder("name");
        Assertions.assertEquals(1, placeholders.size());
        Placeholder namePlaceholder = placeholders.get(0);
        Assertions.assertEquals("name", namePlaceholder.getName());
        Assertions.assertEquals(6, namePlaceholder.getStartPosition());
        Assertions.assertEquals(13, namePlaceholder.getEndPosition());

        placeholders = formattedText.getPlaceholder("age");
        Assertions.assertEquals(1, placeholders.size());
        Placeholder agePlaceholder = placeholders.get(0);
        Assertions.assertEquals("age", agePlaceholder.getName());
        Assertions.assertEquals(20, agePlaceholder.getStartPosition());
        Assertions.assertEquals(26, agePlaceholder.getEndPosition());
    }

    @Test
    public void testParseNonExistentPlaceholder() {
        String template = "Name: ${name}, Age: ${age}";
        FormattedText formattedText = FormattedTextParser.parse(template);
        List<Placeholder> placeholders = formattedText.getPlaceholder("non-existent");
        Assertions.assertEquals(0, placeholders.size());
    }

    @Test
    public void testParseEmptyString() {
        String template = "";
        FormattedText formattedText = FormattedTextParser.parse(template);
        Assertions.assertFalse(formattedText.hasPlaceholders());
    }

    @Test
    public void testParseNullString() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> FormattedTextParser.parse(null));
    }

    @Test
    public void testMessageFormatter1() {
        MessageFormatter formatter = MessageFormatter.builder().build();
        String formatted = formatter.format(Locale.getDefault(), "this is a test");
        Assertions.assertEquals("this is a test", formatted);
    }

    @Test
    public void testMessageFormatter2() {
        MessageFormatter formatter = MessageFormatter.builder().build();
        ParameterInfo[] args = new ParameterInfo[3];
        args[0] = new ParameterInfo(0, "a", "oh");
        args[1] = new ParameterInfo(1, "b", "hello");
        args[2] = new ParameterInfo(2, "c", "there");
        String formatted = formatter.format(Locale.getDefault(), "Test: {0} {1} {2}", args);
        Assertions.assertEquals("Test: oh hello there", formatted);
    }

    @Test
    public void testMessageFormatter3() {
        MessageFormatter formatter = MessageFormatter.builder().build();
        ParameterInfo[] args = new ParameterInfo[2];
        args[0] = new ParameterInfo(0, "a", "oh");
        args[1] = new ParameterInfo(1, "b", 123);
        String formatted = formatter.format(Locale.getDefault(), "Test: {0} {1,number, integer }", args);
        Assertions.assertEquals("Test: oh 123", formatted);
    }

    @Test
    public void testMessageFormatter4() {
        MessageFormatter formatter = MessageFormatter.builder().build();
        ParameterInfo[] args = new ParameterInfo[2];
        args[0] = new ParameterInfo(0, "a", "oh");
        args[1] = new ParameterInfo(1, "b", 123);
        String formatted = formatter.format(Locale.getDefault(), "Test: ${a}  ${b,number, integer } ${a} ${b}", args);
        Assertions.assertEquals("Test: oh  123 oh 123", formatted);
    }

    @Test
    public void testMessageFormatter5() {
        MessageFormatter formatter = MessageFormatter.builder().build();
        ParameterInfo[] args = new ParameterInfo[2];
        args[0] = new ParameterInfo(0, "a", "oh");
        args[1] = new ParameterInfo(1, "b", 123);
        String formatted = formatter.format(Locale.getDefault(), "Test: ${a}  ${b,number, integer } ${a} ${b} {0} {1}", args);
        Assertions.assertEquals("Test: oh  123 oh 123 oh 123", formatted);
    }

    @Test
    public void testMessageFormatter_formatStyleWithGroupingComma_isNotMisparsed() {
        MessageFormatter formatter = MessageFormatter.builder().build();
        ParameterInfo[] args = new ParameterInfo[1];
        args[0] = new ParameterInfo(0, "amount", 1234.5);
        // "#,##0.00" is an ordinary DecimalFormat pattern using a comma as the grouping
        // separator - the placeholder's FormatStyle option, not a 4th top-level field.
        String formatted = formatter.format(Locale.US, "Total: ${amount,number,#,##0.00}", args);
        Assertions.assertEquals("Total: 1,234.50", formatted);
    }

    @Test
    public void testMessageFormatter_argumentsPlacedByDeclaredIndex_notArrayPosition() {
        MessageFormatter formatter = MessageFormatter.builder().build();
        ParameterInfo[] args = new ParameterInfo[2];
        // Deliberately out of array-position order: args[0] declares index 1, args[1] declares index 0.
        args[0] = new ParameterInfo(1, "b", "second");
        args[1] = new ParameterInfo(0, "a", "first");
        String formatted = formatter.format(Locale.getDefault(), "Test: {0} {1}", args);
        Assertions.assertEquals("Test: first second", formatted);
    }

    @Test
    public void testMessageFormatter6() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> {
            MessageFormatter formatter = MessageFormatter.builder().build();
            ParameterInfo[] args = new ParameterInfo[2];
            args[0] = new ParameterInfo(0, "a", "oh");
            args[1] = new ParameterInfo(1, "b", 123);
            formatter.format(Locale.getDefault(), "Test: ${a}  ${b,number, integer ${a} ${b} {0} {1}", args);
        });
    }

    @Test
    public void testFormatWithOptionalArguments() {
        MessageFormatter formatter = MessageFormatter.builder().build();
        Locale locale = new Locale("en", "US");
        String message = "Hello, {0}!";
        String arg = "World";
        String formattedMessage = formatter.format(locale, message, arg);
        // Assuming the formatter actually replaces "{0}" with "World"
        Assertions.assertEquals("Hello, World!", formattedMessage);
    }

    @Test
    public void testFormatIndexWithParameterInfo() {
        MessageFormatter formatter = MessageFormatter.builder().build();
        Locale locale = new Locale("en", "US");
        String message = "Hello, {0}!";
        ParameterInfo parameter = new ParameterInfo(0, "param", "World");  // hypothetical ParameterInfo class
        String formattedMessage = formatter.format(locale, message, parameter);
        // Assuming the formatter actually replaces "{0}" with "World"
        Assertions.assertEquals("Hello, World!", formattedMessage);
    }

    @Test
    void testFormatWithArgs() {
        MessageFormatter messageFormatter = MessageFormatter.builder().build();
        String message = "Hello, {0}! You have {1} new messages.";
        String expectedMessage = "Hello, Alice! You have 5 new messages.";
        String actualMessage = messageFormatter.format(Locale.US, message, "Alice", 5);
        Assertions.assertEquals(expectedMessage, actualMessage);
    }

    @Test
    void testFormatWithoutArgs() {
        MessageFormatter messageFormatter = MessageFormatter.builder().build();
        String message = "Hello, World!";
        String expectedMessage = "Hello, World!";
        String actualMessage = messageFormatter.format(Locale.US, message);
        Assertions.assertEquals(expectedMessage, actualMessage);
    }

    @Test
    public void testFormat_sameTemplateReusedAcrossCalls_eachCallGetsItsOwnValues() {
        // The same DefaultMessageFormatter instance is reused across many rule executions in
        // practice; a cached parse of the template must not leak substituted values between calls.
        MessageFormatter formatter = MessageFormatter.builder().build();
        String template = "Hello, ${name}!";

        String first = formatter.format(Locale.US, template, new ParameterInfo(0, "name", "Alice"));
        String second = formatter.format(Locale.US, template, new ParameterInfo(0, "name", "Bob"));

        Assertions.assertEquals("Hello, Alice!", first);
        Assertions.assertEquals("Hello, Bob!", second);
    }

    @Test
    void testFormatWithParameterInfo() {
        MessageFormatter messageFormatter = MessageFormatter.builder().build();
        String message = "Hello, ${name}! You have ${num} new messages.";
        String expectedMessage = "Hello, Bob! You have 7 new messages.";
        ParameterInfo p1 = new ParameterInfo(0,"name", "Bob");
        ParameterInfo p2 = new ParameterInfo(1,"num", 7);
        String actualMessage = messageFormatter.format(Locale.US, message, p1, p2);
        Assertions.assertEquals(expectedMessage, actualMessage);
    }

    @Test
    void aPlaceholderWithNoMatchIsNotFoundWithParameters() {
        MessageFormatter messageFormatter = MessageFormatter.builder().build();
        Assertions.assertEquals("Age 17 below [missing not found]",
                messageFormatter.format(Locale.US, "Age ${age} below ${missing}", new ParameterInfo(0, "age", 17)));
    }

    @Test
    void aPlaceholderWithNoParametersIsNotFound() {
        // Used to throw IllegalArgumentException ("can't parse argument number: missing") from MessageFormat.
        MessageFormatter messageFormatter = MessageFormatter.builder().build();
        Assertions.assertEquals("Value [missing not found] bad",
                messageFormatter.format(Locale.US, "Value ${missing} bad"));
        Assertions.assertEquals("Value [missing not found] bad",
                messageFormatter.format(Locale.US, "Value ${missing} bad", new ParameterInfo[0]));
        Assertions.assertEquals("Value [missing not found] bad",
                messageFormatter.format(Locale.US, "Value ${missing} bad", (ParameterInfo[]) null));
    }

    @Test
    void aMessageWithoutPlaceholdersIsUnchangedWithNoParameters() {
        MessageFormatter messageFormatter = MessageFormatter.builder().build();
        Assertions.assertEquals("Value is bad", messageFormatter.format(Locale.US, "Value is bad"));
    }

    // -----------------------------------------------------------------------
    // Apostrophes: text, not MessageFormat quotes ('' '{' '}' keep their meaning)
    // -----------------------------------------------------------------------

    private static String formatAB(String message) {
        return MessageFormatter.builder().build().format(Locale.US, message,
                new ParameterInfo(0, "a", "A"), new ParameterInfo(1, "b", "B"));
    }

    @Test
    void anApostropheIsTextAndThePlaceholdersAfterItAreFilled() {
        // Used to give "Customers age {0} is too low": the quote hid the value too.
        Assertions.assertEquals("Customer's age A is too low", formatAB("Customer's age {0} is too low"));
        Assertions.assertEquals("Customer's age A is too low", formatAB("Customer's age ${a} is too low"));
        Assertions.assertEquals("Can't be A, don't use B", formatAB("Can't be {0}, don't use {1}"));
        Assertions.assertEquals("Can't be A, don't use B", formatAB("Can't be ${a}, don't use ${b}"));
    }

    @Test
    void aQuotedPlaceholderPrintsItsQuotes() {
        // Used to give "Value {0} is bad".
        Assertions.assertEquals("Value 'A' is bad", formatAB("Value '{0}' is bad"));
        Assertions.assertEquals("Value 'A' is bad", formatAB("Value '${a}' is bad"));
    }

    @Test
    void theMessageFormatEscapesKeepTheirMeaning() {
        Assertions.assertEquals("it's A", formatAB("it''s {0}"));
        Assertions.assertEquals("Use { and } for A", formatAB("Use '{' and '}' for {0}"));
        Assertions.assertEquals("ends with '", formatAB("ends with ''"));
    }

    @Test
    void quotedBracesThatAreNotAnArgumentKeepWorking() {
        // MessageFormat quoting around braces that hold no argument index is kept, as before.
        Assertions.assertEquals("{literal} A", formatAB("'{literal}' {0}"));
        Assertions.assertEquals("Use {x} and it's A", formatAB("Use '{x}' and it's {0}"));
        Assertions.assertEquals("{it's} A", formatAB("'{it''s}' {0}"));
        Assertions.assertEquals("{a, b} A", formatAB("'{a, b}' {0}"));
    }

    @Test
    void aQuotedArgumentWithOptionsIsFilled() {
        Assertions.assertEquals("Total '42'", MessageFormatter.builder().build().format(Locale.US,
                "Total '{0,number,integer}'", new ParameterInfo(0, "n", 42)));
    }

    @Test
    void anApostropheAtEitherEndIsText() {
        Assertions.assertEquals("'A", formatAB("'{0}"));
        Assertions.assertEquals("A'", formatAB("{0}'"));
        Assertions.assertEquals("'", formatAB("'"));
        Assertions.assertEquals("rules' A", formatAB("rules' {0}"));
    }

    @Test
    void aQuoteInsideAPlaceholdersOptionsIsLeftAlone() {
        MessageFormatter messageFormatter = MessageFormatter.builder().build();
        ParameterInfo amount = new ParameterInfo(0, "amount", 42);
        Assertions.assertEquals("It's #42", messageFormatter.format(Locale.US, "It's {0,number,'#'0}", amount));
        Assertions.assertEquals("It's #42", messageFormatter.format(Locale.US, "It's ${amount,number,'#'0}", amount));
    }

    @Test
    void anApostropheWithNoParametersIsText() {
        MessageFormatter messageFormatter = MessageFormatter.builder().build();
        Assertions.assertEquals("It's done", messageFormatter.format(Locale.US, "It's done", new ParameterInfo[0]));
        Assertions.assertEquals("It's [missing not found]", messageFormatter.format(Locale.US, "It's ${missing}", new ParameterInfo[0]));
    }

    @Test
    void aMessageWithoutApostrophesIsUnchanged() {
        Assertions.assertEquals("Value A must be B", formatAB("Value {0} must be ${b}"));
    }

    @Test
    void theSameMessageFormatsTheSameEachTime() {
        MessageFormatter messageFormatter = MessageFormatter.builder().build();
        for (int i = 0; i < 3; i++) {
            Assertions.assertEquals("Can't be 7", messageFormatter.format(Locale.US, "Can't be ${n}", new ParameterInfo(0, "n", 7)));
        }
    }

    @Test
    void theRawOverloadIsStillPlainMessageFormat() {
        MessageFormatter messageFormatter = MessageFormatter.builder().build();
        // format(Locale, String, Object...) is documented as MessageFormat: its quoting is unchanged.
        Assertions.assertEquals("Cant be {0}", messageFormatter.format(Locale.US, "Can't be {0}", (Object) "A"));
    }

    @Test
    void aViolationMessageKeepsItsApostrophe() {
        RuleViolation violation = RuleViolation.builder().with("ageRule", "age.low")
                .errorMessage("Customer's age ${age} is too low")
                .param("age", 17)
                .build(null, MessageFormatter.builder().build(), Locale.US);
        Assertions.assertEquals("Customer's age 17 is too low", violation.getErrorMessage());
    }

    @Test
    void aBundleMessageKeepsItsApostrophe() {
        RuleViolation violation = RuleViolation.builder().with("ageRule", "test.apostrophe")
                .param("age", 17)
                .build(MessageResolver.builder("message-resolver").build(), MessageFormatter.builder().build(), Locale.US);
        Assertions.assertEquals("Customer's age 17 is too low", violation.getErrorMessage());
    }

    @Test
    void aQuoteAroundBracesThatAreNotAPlaceholderPrintsThemAsBefore24() {
        // 2.3.0 printed these; the first 2.4 rule threw (the first two) or printed the quotes (the third).
        MessageFormatter messageFormatter = MessageFormatter.builder().build();
        Assertions.assertEquals("Use the form key={value}",
                messageFormatter.format(Locale.US, "Use the form 'key={value}'", new ParameterInfo[0]));
        Assertions.assertEquals("Code must match [A-Z]{2,4}",
                messageFormatter.format(Locale.US, "Code must match '[A-Z]{2,4}'", new ParameterInfo[0]));
        Assertions.assertEquals("Close with }}", messageFormatter.format(Locale.US, "Close with '}}'", new ParameterInfo[0]));
        Assertions.assertEquals("It's A, use [0-9]{2,4} for B",
                formatAB("It's ${a}, use '[0-9]{2,4}' for {1}"));
    }

    @Test
    void aQuoteAroundAPlaceholderWithItsOptionsIsText() {
        Assertions.assertEquals("Value 'A' is bad", formatAB("Value '${a}' is bad"));
        Assertions.assertEquals("Value 'A', and B", formatAB("Value '{0}', and {1}"));
    }

    @Test
    void apostrophesAroundBracesThatAreNotPlaceholdersPairUpAsBefore24() {
        // Documented limit: read as text, {x} could not be formatted; read as a quote it prints as in 2.3.0.
        Assertions.assertEquals("Its {x}, isnt it", formatAB("It's {x}, isn't it"));
        // A brace holding a lone number is an argument, also between apostrophes: write '[0-9]{3,3}'.
        Assertions.assertEquals("Code must match '[0-9]{3}'", formatAB("Code must match '[0-9]{3}'"));
    }

    @Test
    void aValidatorMessageWithQuotedBracesProducesItsViolation() {
        // The first 2.4 rule failed the rule's otherwise action with IllegalArgumentException.
        Rule rule = Validators.notNull(Validators.binding("value")).message("Use the form 'key={value}'").build();
        RuleViolations errors = new RuleViolations();

        RuleResult result = rule.run(ruleViolations -> errors, value -> (Object) null);
        Assertions.assertTrue(result.status().isFail());
        Assertions.assertEquals("Use the form key={value}", errors.getViolations().get(0).getErrorMessage());
    }
}
