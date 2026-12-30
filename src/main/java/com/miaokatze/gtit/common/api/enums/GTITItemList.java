// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.api.enums;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.miaokatze.gtit.register.CreativeTabManager;
import com.miaokatze.gtit.register.IItemContainer;

import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;

/**
 * 模组物品统一索引枚举
 * 实现了 IItemContainer 接口，用于在代码中安全、统一地引用模组内的物品和方块。
 * 这种设计模式可以避免因游戏加载顺序导致的空指针问题，并提供便捷的物品堆栈操作方法。
 */
public enum GTITItemList implements IItemContainer {

    // 浮空核心
    FloatCore,
    // 电力浮空核心
    ElectricFloatCore,
    // 念力共振探矿核心
    TelekinesisOreScannerCore,

    // 戒指系列
    RingDistantGrasp,
    RingSkywalk,
    RingWindrider,
    RingGluttony,
    RingIronheart,
    RingDragonBreath,
    RingMountainbreaker,
    RingTempest,

    // 新手宝箱
    StarterGift,

    // 猫猫币
    NekoCoin,
    // 闪烁猫猫币
    ShimmeringNekoCoin,

    // 猫猫售货机 (独立化多方块机器，继承 GT5U 的 MTEEnhancedMultiBlockBase)
    // V2 接管 V1 的 ID 14610，统一使用此容器
    NekoVendingMachine,

    // 猫猫自动售货机机械方块（独立木质外壳）
    NekoVendingCasing,
    LatteBox,
    LatteBell,
    LatteRibbon,
    LatteStar,
    LatteCookie,
    LatteTreat,
    LattePack,
    LatteFrame,
    LatteSentinel,
    LatteMagnet,
    LattePlume,
    LatteKnot,
    LatteBasket,
    LatteDew,
    LattePearl,
    LatteLens,
    LatteClover,
    LatteScarf,
    LatteMaple,
    LattePouch,
    LatteHoney,
    LatteShield,
    LatteBrewer,
    LatteGrinder,
    LatteFrother,
    LatteFlask,
    LattePreserve,
    LatteReserve,
    LatteRoast,
    LatteCream,
    LatteDried,
    LatteFillet,
    LatteCustard,
    LatteRoll,
    LatteOnigiri,
    LatteWafer,

    NekoVendingUplinkHatch,

    // 猫猫无限存储单元（自有，单槽多通道：物品/流体/已注册第三方通道）
    NekoInfinityStorageUnit,

    // 轮回水晶（周目系统）
    ReincarnationCrystal,

    // 猫猫次元口袋（128 格随身容器 + 流体条 + 源质蒸馏 + 次元通道绑定，需求 1–5）
    NekoDimensionPocket,

    // 猫猫全息投影仪（多方块结构预览）

    // 口袋升级插件 ×5（R95 升级插件体系）：一型一件，枚举序 = PocketUpgradeType 的 ordinal
    // = 插件槽号 = 效果位图位；注册名 neko_pocket_upgrade_<token>（禁家族号后缀，R54c）
    NekoPocketUpgradeCapacity,
    NekoPocketUpgradeStack,
    NekoPocketUpgradeMagnet,
    NekoPocketUpgradeChannelPersist,
    NekoPocketUpgradeMage,

    NekoVendingTerminal;

    /** 统一 logger（O2-B02 去中心化：与主类同用 "gtit" logger 名，日志过滤口径不变） */
    private static final Logger LOG = LogManager.getLogger("gtit");

    // 存储对应的物品堆栈实例
    private ItemStack mStack;
    // 标记该条目是否已经被初始化赋值
    private boolean mHasNotBeenSet = true;
    // 警告标志，防止重复输出警告
    private boolean mWarned = false;

    /**
     * 通过 Item 对象设置当前枚举对应的物品
     * <p>
     * 该方法会创建一个数量为 1、元数据为 0 的标准物品堆栈，并标记该枚举项已初始化。
     *
     * @param aItem 要绑定的 Minecraft Item 对象
     * @return 当前枚举实例，支持链式调用
     */
    @Override
    public IItemContainer set(Item aItem) {
        mHasNotBeenSet = false;
        if (aItem == null) return this;
        ItemStack aStack = new ItemStack(aItem, 1, 0);
        mStack = gregtech.api.util.GTUtility.copyAmount(1, aStack);
        return this;
    }

    /**
     * 通过 ItemStack 对象设置当前枚举对应的物品
     * <p>
     * 直接引用给定的物品堆栈，通常用于需要保留特定 NBT 或元数据的场景。
     *
     * @param aStack 要绑定的物品堆栈
     * @return 当前枚举实例，支持链式调用
     */
    @Override
    public IItemContainer set(ItemStack aStack) {
        mHasNotBeenSet = false;
        mStack = gregtech.api.util.GTUtility.copyAmount(1, aStack);
        return this;
    }

    /**
     * 通过元机器实体 (MTE) 设置当前枚举对应的物品
     * <p>
     * 这是 GregTech 机器注册时最常用的方式。它会调用 MTE 的 `getStackForm` 方法获取带有正确显示名称和 Lore 的物品堆栈。
     *
     * @param aMetaTileEntity 要绑定的机器实体实例
     * @return 当前枚举实例，支持链式调用
     */
    @Override
    public IItemContainer set(IMetaTileEntity aMetaTileEntity) {
        mHasNotBeenSet = false;
        if (aMetaTileEntity != null) {
            mStack = aMetaTileEntity.getStackForm(1);
        }
        return this;
    }

    /**
     * 获取底层的 Item 对象
     * 
     * @throws IllegalAccessError 如果该枚举项尚未被初始化
     */
    @Override
    public Item getItem() {
        if (mHasNotBeenSet)
            throw new IllegalAccessError("The Enum '" + name() + "' has not been set to an Item at this time!");
        if (gregtech.api.util.GTUtility.isStackInvalid(mStack)) return null;
        return mStack.getItem();
    }

    /**
     * 获取底层的 Block 对象
     */
    @Override
    public Block getBlock() {
        if (mHasNotBeenSet)
            throw new IllegalAccessError("The Enum '" + name() + "' has not been set to an Item at this time!");
        return gregtech.api.util.GTUtility.getBlockFromItem(getItem());
    }

    /**
     * 获取物品的元数据 (Damage Value)
     */
    @Override
    public int getMeta() {
        if (mHasNotBeenSet)
            throw new IllegalAccessError("The Enum '" + name() + "' has not been set to an Item at this time!");
        return mStack.getItemDamage();
    }

    /**
     * 检查该枚举项是否已经完成初始化
     */
    @Override
    public final boolean hasBeenSet() {
        return !mHasNotBeenSet;
    }

    @Override
    public IItemContainer setAndRegister(Item item, String registerName, boolean shouldRegister) {
        if (!shouldRegister || item == null) return this;
        // 注册物品
        if (registerName == null) {
            registerName = item.getUnlocalizedName()
                .replace("item.", "");
        }
        GameRegistry.registerItem(item, registerName);
        // 设置物品索引
        set(item);
        // 添加到创造模式标签页
        CreativeTabManager.addItemToTab(get(1));
        return this;
    }

    @Override
    public void sanityCheck() {
        if (mHasNotBeenSet && !mWarned) {
            LOG.warn("Warning: Item '" + name() + "' has not been set!");
            mWarned = true;
        }
    }

    /**
     * 判断给定的物品堆栈是否与此枚举项代表的物品相等
     */
    @Override
    public boolean isStackEqual(Object aStack) {
        return isStackEqual(aStack, false, false);
    }

    /**
     * 判断给定的物品堆栈是否与此枚举项代表的物品相等（支持通配符和忽略 NBT）
     */
    @Override
    public boolean isStackEqual(Object aStack, boolean aWildcard, boolean aIgnoreNBT) {
        if (gregtech.api.util.GTUtility.isStackInvalid(aStack)) return false;
        return gregtech.api.util.GTUtility
            .areUnificationsEqual((ItemStack) aStack, aWildcard ? getWildcard(1) : get(1), aIgnoreNBT);
    }

    /**
     * 获取指定数量的物品堆栈
     */
    @Override
    public ItemStack get(long aAmount, Object... aReplacements) {
        if (mHasNotBeenSet)
            throw new IllegalAccessError("The Enum '" + name() + "' has not been set to an Item at this time!");
        if (gregtech.api.util.GTUtility.isStackInvalid(mStack))
            return gregtech.api.util.GTUtility.copyAmount(aAmount, aReplacements);
        return gregtech.api.util.GTUtility.copyAmount(aAmount, gregtech.api.util.GTUtility.updateItemStack(mStack));
    }

    /**
     * 获取指定数量的物品堆栈 (int 重载)
     */
    @Override
    public ItemStack get(int aAmount) {
        return get((long) aAmount);
    }

    /**
     * 获取通配符元数据的物品堆栈（常用于配方输入，匹配任意耐久度）
     */
    public ItemStack getWildcard(long aAmount, Object... aReplacements) {
        if (mHasNotBeenSet)
            throw new IllegalAccessError("The Enum '" + name() + "' has not been set to an Item at this time!");
        if (gregtech.api.util.GTUtility.isStackInvalid(mStack))
            return gregtech.api.util.GTUtility.copyAmount(aAmount, aReplacements);
        return gregtech.api.util.GTUtility.copyMetaData(
            gregtech.api.enums.GTValues.W,
            gregtech.api.util.GTUtility.copyAmount(aAmount, gregtech.api.util.GTUtility.updateItemStack(mStack)));
    }

    /**
     * 获取耐久度为满的物品堆栈
     */
    public ItemStack getUndamaged(long aAmount, Object... aReplacements) {
        if (mHasNotBeenSet)
            throw new IllegalAccessError("The Enum '" + name() + "' has not been set to an Item at this time!");
        if (gregtech.api.util.GTUtility.isStackInvalid(mStack))
            return gregtech.api.util.GTUtility.copyAmount(aAmount, aReplacements);
        return gregtech.api.util.GTUtility.copyMetaData(
            0,
            gregtech.api.util.GTUtility.copyAmount(aAmount, gregtech.api.util.GTUtility.updateItemStack(mStack)));
    }

    /**
     * 获取耐久度即将耗尽的物品堆栈
     */
    public ItemStack getAlmostBroken(long aAmount, Object... aReplacements) {
        if (mHasNotBeenSet)
            throw new IllegalAccessError("The Enum '" + name() + "' has not been set to an Item at this time!");
        if (gregtech.api.util.GTUtility.isStackInvalid(mStack))
            return gregtech.api.util.GTUtility.copyAmount(aAmount, aReplacements);
        return gregtech.api.util.GTUtility.copyMetaData(
            mStack.getMaxDamage() - 1,
            gregtech.api.util.GTUtility.copyAmount(aAmount, gregtech.api.util.GTUtility.updateItemStack(mStack)));
    }

    /**
     * 获取带有自定义显示名称的物品堆栈
     */
    public ItemStack getWithName(long aAmount, String aDisplayName, Object... aReplacements) {
        ItemStack rStack = get(1, aReplacements);
        if (gregtech.api.util.GTUtility.isStackInvalid(rStack)) return null;
        rStack.setStackDisplayName(aDisplayName);
        return gregtech.api.util.GTUtility.copyAmount(aAmount, rStack);
    }

    /**
     * 获取充能后的物品堆栈（目前未实现逻辑）
     */
    public ItemStack getWithCharge(long aAmount, int aEnergy, Object... aReplacements) {
        ItemStack rStack = get(1, aReplacements);
        return null;
    }

    /**
     * 获取指定元数据值的物品堆栈
     */
    public ItemStack getWithDamage(long aAmount, long aMetaValue, Object... aReplacements) {
        if (mHasNotBeenSet)
            throw new IllegalAccessError("The Enum '" + name() + "' has not been set to an Item at this time!");
        if (gregtech.api.util.GTUtility.isStackInvalid(mStack))
            return gregtech.api.util.GTUtility.copyAmount(aAmount, aReplacements);
        return gregtech.api.util.GTUtility.copyMetaData(
            (int) aMetaValue,
            gregtech.api.util.GTUtility.copyAmount(aAmount, gregtech.api.util.GTUtility.updateItemStack(mStack)));
    }

    /**
     * 将该物品注册到矿物词典 (OreDictionary)
     */
    @Override
    public IItemContainer registerOre(Object... aOreNames) {
        return this;
    }

    /**
     * 将该物品的通配符版本注册到矿物词典
     */
    public IItemContainer registerWildcardAsOre(Object... aOreNames) {
        return this;
    }
}
