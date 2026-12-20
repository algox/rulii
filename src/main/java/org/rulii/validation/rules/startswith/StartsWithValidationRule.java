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
package org.rulii.validation.rules.startswith;

import org.rulii.annotation.Description;
import org.rulii.annotation.Rule;
import org.rulii.context.RuleContext;
import org.rulii.lib.spring.util.Assert;
import org.rulii.model.function.Function;
import org.rulii.validation.RuleViolationBuilder;
import org.rulii.validation.Severity;
import org.rulii.validation.ValidationRuleException;
import org.rulii.validation.ValueValidationRule;

import java.util.Arrays;
import java.util.List;

/**
 * Validation Rule to make sure the value must start with one of the given prefixes.
 *
 * @author Max Arulananthan
 * @since 1.0
 *
 */
@Rule
@Description("Value must start with one of the given prefixes.")
public class StartsWithValidationRule extends ValueValidationRule {

    public static final List<Class<?>> SUPPORTED_TYPES = List.of(CharSequence.class);

    public static final String ERROR_CODE       = "startsWithValidationRule.errorCode";
    public static final String DEFAULT_MESSAGE  = "Value {0} must start with one of the given prefixes {1}.";

    private final String[] prefixes;

    /**
     * Creates a new builder for this validation rule.
     *
     * @param function the function that supplies the value to validate
     * @param prefixes one or more prefixes that the value must start with
     * @return a new {@link StartsWithValidationRuleBuilder}
     */
    public static StartsWithValidationRuleBuilder builder(Function<?> function, String... prefixes) {
        return new StartsWithValidationRuleBuilder(function, prefixes);
    }

    StartsWithValidationRule(Function<?> valueFunction, String errorCode, Severity severity,
                             String errorMessage, String valueName, String... prefixes) {
        super(valueFunction, errorCode, severity, errorMessage, DEFAULT_MESSAGE, valueName);
        Assert.notNull(prefixes, "prefixes cannot be null.");
        this.prefixes = prefixes;
    }

    @Override
    protected boolean isValid(RuleContext ruleContext, Object value) {
        if (value == null) return false;

        if (!(value instanceof CharSequence))
            throw new ValidationRuleException("StartsWithValidationRule only applies to CharSequences."
                    + "Supplied Class [" + value.getClass() + "] value [" + value + "]");

        boolean result = false;
        String stringValue = value.toString();

        for (String prefix : prefixes) {
            if (stringValue.startsWith(prefix)) {
                result = true;
                break;
            }
        }

        return result;
    }

    @Override
    protected void customizeViolation(RuleContext ruleContext, RuleViolationBuilder builder) {
        builder.param("prefixes", Arrays.toString(prefixes));
    }

    @Override
    public List<Class<?>> getSupportedTypes() {
        return SUPPORTED_TYPES;
    }

    public String[] getPrefixes() {
        return prefixes;
    }

    @Override
    public String describe() {
        return getValueName() + " must start with one of " + String.join(", ", prefixes);
    }

    @Override
    public String toString() {
        return "StartsWithValidationRule{"
                + "prefixes=" + Arrays.toString(prefixes)
                + "}";
    }
}
