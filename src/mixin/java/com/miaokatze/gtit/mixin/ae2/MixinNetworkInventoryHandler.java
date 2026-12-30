// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.mixin.ae2;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.miaokatze.gtit.common.items.infinitycell.NetworkStockMerge;

import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.me.storage.NetworkInventoryHandler;

@Mixin(value = NetworkInventoryHandler.class, remap = false)
public abstract class MixinNetworkInventoryHandler {

    @WrapOperation(
        method = {
            "getAvailableItems(Lappeng/api/storage/data/IItemList;ILjava/util/Optional;)Lappeng/api/storage/data/IItemList;",
            "getAvailableItemsWithPriority(I)Lappeng/util/item/PrioritizedNetworkItemList;" },
        at = @At(
            value = "INVOKE",
            target = "Lappeng/api/storage/data/IItemList;add(Lappeng/api/storage/data/IAEStack;)V"),
        require = 2,
        allow = 2,
        remap = false)
    private <T extends IAEStack<T>> void gtit$saturateStock(IItemList<T> list, T stack, Operation<Void> original) {
        original.call(list, NetworkStockMerge.contribution(list, stack));
    }
}
