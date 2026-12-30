// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.items.infinitycell;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.main.GTInterestingThing;

import appeng.api.config.AccessRestriction;
import appeng.api.config.FuzzyMode;
import appeng.api.exceptions.AppEngException;
import appeng.api.implementations.items.IStorageCell;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.ISaveProvider;
import appeng.api.storage.StorageChannel;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.items.contents.CellConfig;
import appeng.items.contents.CellConfigLegacy;
import appeng.items.contents.CellUpgrades;
import cpw.mods.fml.common.registry.GameRegistry;

/** 2.1.x 注册表和未取空的单通道载体。原 UUID 只读出原通道，不转换成新单元。 */
public final class RetiredInfinityCell extends Item implements IInfinityCellItem, IStorageCell {

    private final StorageChannel channel;

    public static Item[] register() {
        Item items = new RetiredInfinityCell(StorageChannel.ITEMS);
        Item fluids = new RetiredInfinityCell(StorageChannel.FLUIDS);
        GameRegistry.registerItem(items, "gtit.infinity_cell");
        GameRegistry.registerItem(fluids, "gtit.infinity_fluid_cell");
        return new Item[] { items, fluids };
    }

    RetiredInfinityCell(StorageChannel channel) {
        this.channel = channel;
        setMaxStackSize(1);
        setUnlocalizedName(channel == StorageChannel.ITEMS ? "gtit.infinity_cell" : "gtit.infinity_fluid_cell");
        setTextureName(GTInterestingThing.MODID + ":neko_infinity_unit");
    }

    @Override
    public StorageChannel getChannel() {
        return channel;
    }

    @Override
    public IAEStackType<?> getStackType() {
        return InfinityStackTypes.of(channel);
    }

    @Override
    public IMEInventoryHandler<?> getInventoryHandler(ItemStack stack, ISaveProvider host, EntityPlayer player)
        throws AppEngException {
        if (stack.getItem() != this || !stack.hasTagCompound()
            || stack.getTagCompound()
                .getString(InfinityCellConstants.DISKUUID)
                .isEmpty())
            return null;
        return reader(stack, host, getStackType());
    }

    private <T extends IAEStack<T>> IMEInventoryHandler<T> reader(ItemStack stack, ISaveProvider host,
        IAEStackType<T> type) throws AppEngException {
        InfinityTypedCellHandler<T> handler = new InfinityTypedCellHandler<>(
            new InfinityTypedCellInventory<>(stack, host, type, 1, getIdleDrain()),
            type);
        handler.setBaseAccess(AccessRestriction.READ);
        return handler;
    }

    // IStorageCell 保持非空嵌套检测及工作台取卡。禁止 AE 的普通元件处理器另开一个可写库存。
    @Override
    public boolean isStorageCell(ItemStack stack) {
        return false;
    }

    @Override
    public boolean storableInStorageCell() {
        return false;
    }

    @Override
    public boolean isEditable(ItemStack stack) {
        return channel == StorageChannel.ITEMS && stack.hasTagCompound()
            && stack.getTagCompound()
                .hasKey("upgrades");
    }

    @Override
    public IInventory getUpgradesInventory(ItemStack stack) {
        return new CellUpgrades(stack, channel == StorageChannel.ITEMS ? 2 : 0);
    }

    @Override
    public IInventory getConfigInventory(ItemStack stack) {
        return new CellConfigLegacy(new CellConfig(stack), getStackType());
    }

    @Override
    public FuzzyMode getFuzzyMode(ItemStack stack) {
        return FuzzyMode.fromItemStack(stack);
    }

    @Override
    public void setFuzzyMode(ItemStack stack, FuzzyMode mode) {}

    @Override
    public int getBytes(ItemStack stack) {
        return 0;
    }

    @Override
    public int BytePerType(ItemStack stack) {
        return 1;
    }

    @Override
    public int getBytesPerType(ItemStack stack) {
        return 1;
    }

    @Override
    public int getTotalTypes(ItemStack stack) {
        return 0;
    }

    @Override
    public double getIdleDrain() {
        return 1D;
    }
}
