// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.items.pocket;

import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.common.util.AuthoredTooltips;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.gtit.register.CreativeTabManager;

/**
 * 口袋升级插件物品（R95 升级插件体系，S2b）。
 * <p>
 * 五个实例对应 {@link PocketUpgradeType} 的五个效果，<b>一型一件、零元数据</b>：
 * 每实例的 unlocalized / 注册名 / 贴图名全部由该实例的 type 派生（ID 单源风格同
 * {@code ItemNekoDimensionPocket#ID}：全类只有 {@link #ID_PREFIX} 一处前缀字面量）。
 * <p>
 * ★<b>注册名禁家族号后缀</b>（R54c 的 missing-texture 坑）：注册名就是
 * {@code neko_pocket_upgrade_<token>}，与 {@code setTextureName(MODID + ":" + ID)} 派生出的
 * 贴图路径 {@code assets/gtit/textures/items/<ID>.png} 天然一致；家族号只允许出现在
 * {@code tools/artgen_catalog/**} 的 {@code out/} 候选侧。
 * <p>
 * <b>槽位即类型</b>：{@link PocketConstants#UPGRADE_SLOTS} 个插件格的第 N 格只收
 * {@code type().ordinal() == N} 的那一件（判据单源 {@link PocketInventory#acceptsUpgradeCell}）；
 * 放入对应格的那一次手势同时置位效果位图（{@link PocketUpgrades#install}，固化不可逆——
 * 调用点在 GUI 装配片 S4 的服务端槽变更回调，见 {@code PocketInventory#newUpgradeGroup} javadoc）。
 * <p>
 * 物品本体<b>零行为</b>：效果判定全部走 {@code PocketUpgrades#hasUpgrade} 读口袋 NBT 的位图，
 * 本类不持任何驱动逻辑（磁力/通道/蒸馏的驱动归行为层）。
 */
public class ItemPocketUpgrade extends Item {

    /** 注册名（= unlocalized = 贴图基名）的族前缀：全类唯一的名字面量。 */
    private static final String ID_PREFIX = "neko_pocket_upgrade_";

    /**
     * type → 注册名 token（<b>下标 = {@link PocketUpgradeType#ordinal()}</b>，同
     * {@code ItemNekoDimensionPocket#ICON_SUFFIXES} 的"顺序即分派"先例）。
     * <p>
     * ★与 lang 键前缀 {@code item.<token>.name} 天然一致；改 token = 改注册名 = 破档，落档后不可再改。
     * <p>
     * ★R96 S8 是本条纪律唯一一次<b>带防护</b>的破档：下标 4 由 {@code distill_fast} 换成 {@code mage}，
     * 旧注册名不由 Forge 释放，而是被 {@code ItemRegistrar#registerNekoPocketUpgrades} 的<b>影子注册</b>
     * （同一 {@link PocketUpgradeType#MAGE} 实例、裸 {@code GameRegistry.registerItem}、不进创造栏）钉住
     * ⇒ 旧存档那一栈读回来仍是"这一型插件"，只是名字与像素都显示成魔法使。
     */
    private static final String[] TOKENS = { "capacity", "stack", "magnet", "channel_persist", "mage" };

    /**
     * /** 本实例代表的效果（构造期注入，不可变）。
     */
    private final PocketUpgradeType type;

    public ItemPocketUpgrade(PocketUpgradeType type) {
        this.type = type;
        setUnlocalizedName(unlocalizedNameOf(type));
        setTextureName(GTInterestingThing.MODID + ":" + unlocalizedNameOf(type));
        setMaxStackSize(
            (type == PocketUpgradeType.STACK || type == PocketUpgradeType.CAPACITY)
                ? PocketConstants.STACK_UPGRADE_MAX_COUNT
                : 1);
        setCreativeTab(CreativeTabManager.CREATIVE_TAB);
    }

    /**
     * 注册名/unlocalized 基名（{@code neko_pocket_upgrade_<token>}，单源 {@link #TOKENS}）。
     * <p>
     * ★R101.2：影子注册（{@code ItemRegistrar} 的旧注册名防护腿）注册后要用它<b>回填</b>翻译键
     * ——{@code GameRegistry.registerItem} 会把键改写成注册名，影子件因此裸键显示过
     * （{@code gtit.neko_pocket_upgrade_distill_fast}，用户实机判"两个魔法使插件"）。
     */
    public static String unlocalizedNameOf(PocketUpgradeType type) {
        return ID_PREFIX + tokenOf(type);
    }

    /** 本实例的效果类型（{@code final} 字段读取，无推导）。 */
    public PocketUpgradeType type() {
        return type;
    }

    /**
     * 静态反查：这一栈是什么效果的插件。
     *
     * @return 对应的 {@link PocketUpgradeType}；{@code stack} 为 {@code null} 或物品不是插件 ⇒ {@code null}
     */
    public static PocketUpgradeType getType(ItemStack stack) {
        return stack != null && stack.getItem() instanceof ItemPocketUpgrade
            ? ((ItemPocketUpgrade) stack.getItem()).type
            : null;
    }

    /** type → 注册名 token（唯一派生点；越界入参直接炸，注册表是闭集）。 */
    private static String tokenOf(PocketUpgradeType type) {
        return TOKENS[type.ordinal()];
    }

    @Override
    public void addInformation(ItemStack stack, EntityPlayer player, List tooltip, boolean showAdvanced) {
        AuthoredTooltips.append(stack, tooltip, "gtit:" + ID_PREFIX + tokenOf(type));
    }

}
