// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.mixin.ae2;

import java.util.function.Consumer;
import java.util.stream.Stream;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.miaokatze.gtit.common.items.infinitycell.NetworkStockMerge;

import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.util.item.NetworkItemList;

@Mixin(value = NetworkItemList.class, remap = false)
public abstract class MixinNetworkItemList {

    @WrapOperation(
        method = "buildFinalItemList(Lappeng/api/storage/data/IItemList;)Lappeng/api/storage/data/IItemList;",
        at = @At(value = "INVOKE", target = "Ljava/util/stream/Stream;forEach(Ljava/util/function/Consumer;)V"),
        require = 1,
        remap = false)
    private <T extends IAEStack<T>> void gtit$saturateStock(Stream<T> items, Consumer<T> add, Operation<Void> original,
        @Local(argsOnly = true) IItemList<T> out) {
        final Consumer<T> addStock = item -> add.accept(NetworkStockMerge.contribution(out, item));
        original.call(items, addStock);
    }
}
