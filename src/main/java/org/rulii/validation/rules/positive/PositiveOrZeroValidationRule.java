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
package org.rulii.validation.rules.positive;

import org.rulii.annotation.Description;
import org.rulii.annotation.Rule;
import org.rulii.context.RuleContext;
import org.rulii.model.function.Function;
import org.rulii.util.NumberComparator;
import org.rulii.validation.Severity;
import org.rulii.validation.ValidationRuleException;
import org.rulii.validation.ValueValidationRule;

import java.util.List;

/**
 * Validation Rule to make sure the value is greater than or equal 0.
 *
 * @author Max Arulananthan
 * @since 1.0
 *
 */
@Rule
@Description("Value is greater than or equal 0.")
public class PositiveOrZeroValidationRule extends ValueValidationRule {

    public static final List<Class<?>> SUPPORTED_TYPES = List.of(Number.class, CharSequence.class);

    public static final String ERROR_CODE       = "positiveOrZeroValidationRule.errorCode";
    public static final String DEFAULT_MESSAGE  = "Value {0} must be greater than or equal to 0.";

    /**
     * Creates a new builder for this validation rule.
     *
     * @param function the function that supplies the value to validate
     * @return a new {@link PositiveOrZeroValidationRuleBuilder}
     */
    public static PositiveOrZeroValidationRuleBuilder builder(Function<?> function) {
        return new PositiveOrZeroValidationRuleBuilder(function);
    }

    PositiveOrZeroValidationRule(Function<?> valueFunction, String errorCode, Severity severity, String errorMessage, String valueName) {
        super(valueFunction, errorCode, severity, errorMessage, DEFAULT_MESSAGE, valueName);
    }

    @Override
    protected boolean isValid(RuleContext ruleContext, Object value) {
        if (value == null) return false;

        Number number = toNumber(value);

        if (number == null) {
            if (value instanceof CharSequence) return false;
            throw new ValidationRuleException("PositiveOrZeroValidationRule only applies to Numbers/CharSequences."
                    + "Supplied Class [" + value.getClass() + "] value [" + value + "]");
        }

        Integer result = NumberComparator.signum(number);
        return result != null && result >= 0;   // NaN (null) is not in range
    }

    @Override
    public List<Class<?>> getSupportedTypes() {
        return SUPPORTED_TYPES;
    }

    @Override
    public String describe() {
        return getValueName() + " must be greater than or equal to 0";
    }

    @Override
    public String toString() {
        return "PositiveOrZeroValidationRule";
    }
}
