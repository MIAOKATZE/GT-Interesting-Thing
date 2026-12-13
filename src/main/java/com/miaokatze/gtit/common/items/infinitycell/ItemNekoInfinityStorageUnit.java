// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.infinitycell;

import static appeng.util.item.AEItemStackType.ITEM_STACK_TYPE;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import com.miaokatze.gtit.common.util.AuthoredTooltips;
import com.miaokatze.gtit.common.util.GTITUtils;
import com.miaokatze.gtit.main.GTInterestingThing;

import appeng.api.AEApi;
import appeng.api.config.FuzzyMode;
import appeng.api.config.IncludeExclude;
import appeng.api.exceptions.AppEngException;
import appeng.api.implementations.items.IItemGroup;
import appeng.api.implementations.items.IStorageCell;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.ISaveProvider;
import appeng.api.storage.StorageChannel;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.core.localization.GuiText;
import appeng.items.contents.CellConfig;
import appeng.items.contents.CellConfigLegacy;
import appeng.items.contents.CellUpgrades;
import appeng.util.Platform;

public class ItemNekoInfinityStorageUnit extends Item implements IInfinityCellItem, IStorageCell, IItemGroup {

    private final int perType = 1;
    private final double idleDrain = 1D;

    public ItemNekoInfinityStorageUnit() {
        this.setMaxStackSize(1);
        this.setUnlocalizedName("gtit.neko_infinity_unit");
        this.setTextureName(GTInterestingThing.MODID + ":neko_infinity_unit");
    }

    @Override
    public String getUnlocalizedGroupName(Set<ItemStack> otherItems, ItemStack is) {
        return GuiText.StorageCells.getUnlocalized();
    }

    @Override
    public void addInformation(final ItemStack stack, final EntityPlayer player, final List<String> lines,
        final boolean displayMoreInfo) {
        if (AuthoredTooltips.append(
            stack,
            lines,
            "gtit:gtit.neko_infinity_unit",
            (binding, page) -> { if ("cell".equals(binding)) appendCellState(stack, page::line); })) return;
        lines.add(StatCollector.translateToLocal("item.gtit.neko_infinity_unit.tooltip.channel"));
        appendCellState(stack, lines::add);
        lines.add(GTITUtils.getAddedByLine());
    }

    private void appendCellState(ItemStack stack, Consumer<String> line) {
        final IMEInventoryHandler<?> inventory = AEApi.instance()
            .registries()
            .cell()
            .getCellInventory(stack, null, StorageChannel.ITEMS);

        if (inventory instanceof InfinityCellInventoryHandler handler) {
            final ITCellInventory cellInventory = handler.getCellInv();
            if (cellInventory != null) {
                String uid = cellInventory.getUUID();
                if (!uid.isEmpty()) line.accept(uid);
                if (handler.isPreformatted()) {
                    String filter = cellInventory.getOreFilter();
                    if (filter.isEmpty()) {
                        final String list = (handler.getIncludeExcludeMode() == IncludeExclude.WHITELIST
                            ? GuiText.Included
                            : GuiText.Excluded).getLocal();
                        if (handler.isFuzzy()) {
                            line.accept(GuiText.Partitioned.getLocal() + " - " + list + ' ' + GuiText.Fuzzy.getLocal());
                        } else {
                            line.accept(
                                GuiText.Partitioned.getLocal() + " - " + list + ' ' + GuiText.Precise.getLocal());
                        }
                        if (GuiScreen.isShiftKeyDown()) {
                            line.accept(GuiText.Filter.getLocal() + ": ");
                            for (int i = 0; i < cellInventory.getConfigInventory()
                                .getSizeInventory(); ++i) {
                                ItemStack s = cellInventory.getConfigInventory()
                                    .getStackInSlot(i);
                                if (s != null) line.accept(s.getDisplayName());
                            }
                        }
                    } else {
                        line.accept(GuiText.PartitionedOre.getLocal() + " : " + filter);
                    }
                    if (handler.getSticky()) {
                        line.accept(GuiText.Sticky.getLocal());
                    }
                }
            }
        }
    }

    @Override
    public int getBytes(ItemStack cellItem) {
        return Integer.MAX_VALUE;
    }

    @Override
    public long getBytesLong(final ItemStack cellItem) {
        return Integer.MAX_VALUE;
    }

    @Override
    public int BytePerType(ItemStack cellItem) {
        return this.perType;
    }

    @Override
    public int getBytesPerType(ItemStack cellItem) {
        return this.perType;
    }

    @Override
    public int getTotalTypes(ItemStack cellItem) {
        return Integer.MAX_VALUE;
    }

    @Override
    public boolean isBlackListed(ItemStack cellItem, IAEItemStack requestedAddition) {
        return false;
    }

    @Override
    public boolean storableInStorageCell() {
        return false;
    }

    @Override
    public boolean isStorageCell(ItemStack i) {
        return false;
    }

    @Override
    public double getIdleDrain() {
        return this.idleDrain;
    }

    @Override
    public boolean isEditable(ItemStack is) {
        return true;
    }

    @Override
    public IInventory getUpgradesInventory(ItemStack is) {
        return new CellUpgrades(is, 2);
    }

    @Override
    public IInventory getConfigInventory(ItemStack is) {
        return new CellConfigLegacy(new CellConfig(is), ITEM_STACK_TYPE);
    }

    @Override
    public FuzzyMode getFuzzyMode(ItemStack is) {
        return FuzzyMode.fromItemStack(is);
    }

    @Override
    public void setFuzzyMode(ItemStack is, FuzzyMode fzMode) {
        Platform.openNbtData(is)
            .setString("FuzzyMode", fzMode.name());
    }

    public String getOreFilter(ItemStack is) {
        return Platform.openNbtData(is)
            .getString("OreFilter");
    }

    @Override
    public StorageChannel getChannel() {
        return StorageChannel.ITEMS;
    }

    @Override
    public IMEInventoryHandler<IAEItemStack> getInventoryHandler(ItemStack o, ISaveProvider container,
        EntityPlayer player) throws AppEngException {
        return new InfinityCellInventoryHandler(new InfinityItemStorageCellInventory(o, container, player));
    }

    @Override
    public Collection<IAEStackType<?>> getSupportedStackTypes() {
        return InfinityStackTypes.allSupportedTypes();
    }

    @Override
    public IMEInventoryHandler<?> getInventoryHandler(ItemStack o, ISaveProvider container, EntityPlayer player,
        IAEStackType<?> type) throws AppEngException {
        if (type == InfinityStackTypes.ITEM_STACK_TYPE) {
            return this.getInventoryHandler(o, container, player);
        }
        return this.createTypedHandler(o, container, type);
    }

    private <T extends IAEStack<T>> IMEInventoryHandler<T> createTypedHandler(ItemStack stack, ISaveProvider host,
        IAEStackType<T> type) throws AppEngException {
        return new InfinityTypedCellHandler<>(
            new InfinityTypedCellInventory<>(stack, host, type, getBytesPerType(stack), getIdleDrain()),
            type);
    }
}
