// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.mixin.ae2;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.miaokatze.gtit.common.items.infinitycell.NetworkStockMerge;

import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.me.cache.NetworkMonitor;

@Mixin(value = NetworkMonitor.class, remap = false)
public abstract class MixinNetworkMonitor {

    @WrapOperation(
        method = "getStorageList()Lappeng/api/storage/data/IItemList;",
        at = @At(
            value = "INVOKE",
            target = "Lappeng/api/storage/data/IItemList;add(Lappeng/api/storage/data/IAEStack;)V"),
        require = 1,
        remap = false)
    private <T extends IAEStack<T>> void gtit$saturateStock(IItemList<T> list, T stack, Operation<Void> original) {
        original.call(list, NetworkStockMerge.contribution(list, stack));
    }
}
