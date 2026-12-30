// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.util;

import java.util.List;
import java.util.function.BiConsumer;

import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import com.miaokatze.miaokatzecore.api.tooltip.component.NativeTooltipPage;
import com.miaokatze.miaokatzecore.api.tooltip.component.TooltipCatalog;

/** Item classes supply live state to the authored Core page. */
public final class AuthoredTooltips {

    private static final TooltipCatalog PAGES = new TooltipCatalog("gtit");

    private AuthoredTooltips() {}

    public static boolean append(ItemStack stack, List<String> lines, String id) {
        return append(stack, lines, id, (binding, page) -> {});
    }

    public static boolean append(ItemStack stack, List<String> lines, String id,
        BiConsumer<String, NativeTooltipPage> dynamic) {
        NativeTooltipPage page = page(stack, id, dynamic);
        return page.appendTo(stack, lines);
    }

    public static NativeTooltipPage page(ItemStack stack, String id) {
        return page(stack, id, (binding, page) -> {});
    }

    public static NativeTooltipPage page(ItemStack stack, String id, BiConsumer<String, NativeTooltipPage> dynamic) {
        return PAGES.page(
            stack,
            StatCollector.translateToLocal("gtit.tooltip.authored_locale"),
            id,
            (block, page) -> dynamic.accept(
                block.get("binding")
                    .getAsString(),
                page));
    }
}
