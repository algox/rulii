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
package org.rulii.tests.ruleset;

import org.junit.jupiter.api.Test;
import org.rulii.registry.DefaultRuleRegistry;
import org.rulii.rule.Rule;
import org.rulii.ruleset.RuleSet;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.rulii.model.condition.Conditions.condition;

/**
 * Tests copying a rule set with {@code RuleSet.builder().with(ruleSet)}.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public class RuleSetCopyTest {

    public RuleSetCopyTest() {
        super();
    }

    private static RuleSet<?> original() {
        return RuleSet.builder().with("pricingSet", "Prices orders")
                .category("Pricing/Discounts")
                .tags("vip", "b2b")
                .rule(Rule.builder().name("discountRule").given(condition(() -> true)).build())
                .build();
    }

    @Test
    public void aCopyKeepsTheCategoryAndTags() {
        RuleSet<?> copy = RuleSet.builder().with(original()).build();

        assertEquals("pricingSet", copy.getName());
        assertEquals("Prices orders", copy.getDescription());
        assertEquals("Pricing/Discounts", copy.getDefinition().getCategory());
        assertEquals(List.of("vip", "b2b"), copy.getDefinition().getTags());
        assertEquals(1, copy.getRules().size());
    }

    @Test
    public void theCopysBuilderCanChangeThem() {
        RuleSet<?> copy = RuleSet.builder().with(original()).category("Shipping").tags("eu").build();

        assertEquals("Shipping", copy.getDefinition().getCategory());
        assertEquals(List.of("vip", "b2b", "eu"), copy.getDefinition().getTags(), "tags add to the copied ones");
    }

    @Test
    public void aCopyWithoutCategoryOrTagsHasNone() {
        RuleSet<?> plain = RuleSet.builder().with("plainSet").build();
        RuleSet<?> copy = RuleSet.builder().with(plain).build();

        assertNull(copy.getDefinition().getCategory());
        assertTrue(copy.getDefinition().getTags().isEmpty());
    }

    @Test
    public void theRegistryFindsACopyByCategoryAndTags() {
        DefaultRuleRegistry registry = new DefaultRuleRegistry();
        registry.register(RuleSet.builder().with(original()).build());

        assertEquals(1, registry.getByCategory("Pricing").size());
        assertEquals(1, registry.getByTags("vip", "b2b").size());
    }
}
