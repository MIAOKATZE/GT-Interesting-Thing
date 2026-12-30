// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.loader;

import com.miaokatze.gtit.register.BlockRegistrar;
import com.miaokatze.gtit.register.ItemRegistrar;

/**
 * 物品加载器
 * 负责在模组初始化的正确阶段触发物品注册流程
 */
public class ItemLoader {

    /**
     * 初始化物品
     * 建议在 PreInit 阶段调用
     */
    public static void initItems() {
        BlockRegistrar.init();
        ItemRegistrar.init();
    }
}
