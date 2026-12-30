// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.items.infinitycell;

import static appeng.util.item.AEItemStackType.ITEM_STACK_TYPE;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

import appeng.api.AEApi;
import appeng.api.config.FuzzyMode;
import appeng.api.config.IncludeExclude;
import appeng.api.config.Upgrades;
import appeng.api.implementations.items.IUpgradeModule;
import appeng.api.storage.ICellCacheRegistry;
import appeng.api.storage.IMEInventory;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IItemList;
import appeng.me.storage.MEInventoryHandler;
import appeng.me.storage.MEPassThrough;
import appeng.util.item.AEItemStack;
import appeng.util.prioitylist.FuzzyPriorityList;
import appeng.util.prioitylist.OreFilteredList;
import appeng.util.prioitylist.PrecisePriorityList;

public class InfinityCellInventoryHandler extends MEInventoryHandler<IAEItemStack> implements ICellCacheRegistry {

    public InfinityCellInventoryHandler(IMEInventory<IAEItemStack> i) {
        super(i, ITEM_STACK_TYPE);
        init(this.getCellInv());
    }

    public void init(ITCellInventory ci) {
        if (ci != null) {
            final IInventory upgrades = ci.getUpgradesInventory();
            final IInventory config = ci.getConfigInventory();
            final FuzzyMode fzMode = ci.getFuzzyMode();
            final String filter = ci.getOreFilter();

            boolean hasInverter = false;
            boolean hasFuzzy = false;
            boolean hasOreFilter = false;
            boolean hasSticky = false;

            for (int x = 0; x < upgrades.getSizeInventory(); x++) {
                final ItemStack is = upgrades.getStackInSlot(x);
                if (is != null && is.getItem() instanceof IUpgradeModule) {
                    final Upgrades u = ((IUpgradeModule) is.getItem()).getType(is);
                    if (u != null) {
                        switch (u) {
                            case FUZZY -> hasFuzzy = true;
                            case INVERTER -> hasInverter = true;
                            case ORE_FILTER -> hasOreFilter = true;
                            case STICKY -> hasSticky = true;
                            default -> {}
                        }
                    }
                }
            }
            this.setWhitelist(hasInverter ? IncludeExclude.BLACKLIST : IncludeExclude.WHITELIST);

            if (hasSticky) {
                setSticky(true);
            }

            if (hasOreFilter && !filter.isEmpty()) {
                this.setPartitionList(new OreFilteredList(filter));
            } else {
                final IItemList<IAEItemStack> priorityList = AEApi.instance()
                    .storage()
                    .createItemList();
                for (int x = 0; x < config.getSizeInventory(); x++) {
                    final ItemStack is = config.getStackInSlot(x);
                    if (is != null) {
                        priorityList.add(AEItemStack.create(is));
                    }
                }
                if (!priorityList.isEmpty()) {
                    if (hasFuzzy) {
                        this.setPartitionList(new FuzzyPriorityList<>(priorityList, fzMode));
                    } else {
                        this.setPartitionList(new PrecisePriorityList<>(priorityList));
                    }
                }
            }
        }
    }

    @Override
    public boolean canGetInv() {
        return this.getCellInv() != null;
    }

    public long getTotalBytes() {
        return this.getCellInv()
            .getTotalBytes();
    }

    public long getFreeBytes() {
        return this.getCellInv()
            .getFreeBytes();
    }

    public long getUsedBytes() {
        return this.getCellInv()
            .getUsedBytes();
    }

    public long getTotalTypes() {
        return this.getCellInv()
            .getTotalItemTypes();
    }

    public long getFreeTypes() {
        return this.getCellInv()
            .getRemainingItemTypes();
    }

    public long getUsedTypes() {
        return this.getCellInv()
            .getStoredItemTypes();
    }

    public int getCellStatus() {
        return this.getStatusForCell();
    }

    public TYPE getCellType() {
        return TYPE.ITEM;
    }

    public ITCellInventory getCellInv() {
        Object o = this.getInternal();
        if (o instanceof MEPassThrough<?>mpt) {
            o = mpt.getInternal();
        }
        return (o instanceof ITCellInventory) ? (ITCellInventory) o : null;
    }

    public boolean isPreformatted() {
        return !getPartitionList().isEmpty();
    }

    public boolean isFuzzy() {
        return getPartitionList() instanceof FuzzyPriorityList;
    }

    public IncludeExclude getIncludeExcludeMode() {
        return this.getWhitelist();
    }

    public int getStatusForCell() {
        int val = this.getCellInv()
            .getStatusForCell();
        if (val == 1 && this.isPreformatted()) {
            val = 2;
        }
        return val;
    }

}
