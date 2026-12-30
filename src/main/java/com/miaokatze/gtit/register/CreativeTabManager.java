// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.register;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * 创造模式物品栏管理器
 * 负责管理模组专属的创造模式标签页，包括图标设置、名称显示以及物品列表的维护。
 */
public class CreativeTabManager {

    /** 统一 logger（O2-B02 去中心化：与主类同用 "gtit" logger 名，日志过滤口径不变） */
    private static final Logger LOG = LogManager.getLogger("gtit");

    /**
     * 模组专属的创造模式标签页实例
     */
    public static final CreativeTabs CREATIVE_TAB = new CreativeTabs("gtit") {

        /**
         * 获取标签页的图标物品
         * 使用测试硬币作为默认图标
         */
        @Override
        public Item getTabIconItem() {
            if (com.miaokatze.gtit.common.api.enums.GTITItemList.NekoCoin.hasBeenSet()) {
                return com.miaokatze.gtit.common.api.enums.GTITItemList.NekoCoin.getItem();
            }
            return net.minecraft.init.Items.diamond;
        }

        /**
         * 获取标签页的显示名称（未本地化）
         */
        @Override
        public String getTranslatedTabLabel() {
            return "GT Interesting Thing";
        }

        /**
         * 向标签页中添加所有相关物品
         * 注意：Minecraft 1.7.10 中该方法名拼写为 displayAllReleventItems
         */
        @Override
        @SuppressWarnings({ "rawtypes", "unchecked" })
        public void displayAllReleventItems(List list) {
            for (ItemStack item : getItemsToAdd()) {
                if (item != null) {
                    list.add(item);
                }
            }
        }
    };

    private static final List<ItemStack> itemsToAdd = new ArrayList<>();

    public static void addItemToTab(ItemStack itemStack) {
        if (itemStack != null) {
            itemsToAdd.add(itemStack.copy());
            GTITItemOrderCatalog.invalidate();
        }
    }

    public static void initCreativeTab() {
        GTITItemOrderCatalog.register();
        LOG.info("正在初始化创造模式物品栏，当前包含 " + itemsToAdd.size() + " 个物品");
    }

    public static List<ItemStack> getItemsToAdd() {
        return GTITItemOrderCatalog.orderedItems();
    }

    /** Unsorted live registration snapshot for the domain catalog and coverage audits. */
    public static List<ItemStack> getRegisteredItems() {
        List<ItemStack> result = new ArrayList<>(itemsToAdd.size());
        for (ItemStack stack : itemsToAdd) result.add(stack.copy());
        return result;
    }
}
