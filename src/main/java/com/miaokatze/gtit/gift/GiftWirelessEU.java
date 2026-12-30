// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.gift;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.world.storage.ISaveHandler;

import gregtech.common.misc.GlobalEnergyWorldSavedData;
import gregtech.common.misc.GlobalVariableStorage;

/**
 * Credits and idempotency receipts share GT5U's single serialized energy map. A separate receipt
 * file would permit duplication or loss when the server stops between the two saves.
 */
public final class GiftWirelessEU {

    private static GlobalEnergyWorldSavedData awaitingSave;
    private static ISaveHandler storage;
    private static long priorModified;
    private final UUID receipt, target;
    private final BigInteger amount;

    GiftWirelessEU(String token, UUID target, BigInteger amount) {
        if (target == null || amount.signum() < 0
            || amount.toString()
                .length() > 128)
            throw new IllegalArgumentException("Invalid wireless transaction");
        this.receipt = receiptKey(token);
        if (receipt.equals(target)) throw new IllegalArgumentException("Invalid wireless target");
        this.target = target;
        this.amount = amount;
    }

    public static UUID receiptKey(String token) {
        UUID.fromString(token);
        return UUID.nameUUIDFromBytes(("gtit:gift:wireless-eu:" + token).getBytes(StandardCharsets.UTF_8));
    }

    void credit() {
        if (amount.signum() == 0) return;
        GlobalEnergyWorldSavedData data = GlobalEnergyWorldSavedData.INSTANCE;
        if (data == null) throw new IllegalStateException("Wireless energy is unavailable");
        if (!apply(GlobalVariableStorage.GlobalEnergy)) return;
        boolean first = data != awaitingSave || !data.isDirty();
        data.markDirty();
        if (first && storage != null) {
            awaitingSave = data;
            File file = storage.getMapFileFromName(data.mapName);
            priorModified = file == null ? 0 : file.lastModified();
        }
    }

    /** Server-thread only. The target is captured in the immutable grant, before any team changes. */
    boolean apply(Map<UUID, BigInteger> energy) {
        if (amount.signum() == 0 || energy.containsKey(receipt)) return false;
        BigInteger previous = energy.getOrDefault(target, BigInteger.ZERO);
        energy.put(target, previous.add(amount));
        energy.put(receipt, BigInteger.ZERO);
        return true;
    }

    static void bind(ISaveHandler handler) {
        storage = handler;
        awaitingSave = null;
    }

    // MapStorage also clears dirty after a failed write. Check only the first overworld save after
    // a real credit, never individual grants. The GT payload stays opaque; no second energy ledger.
    static void afterSave() {
        GlobalEnergyWorldSavedData data = awaitingSave;
        if (data == null || data != GlobalEnergyWorldSavedData.INSTANCE || data.isDirty()) return;
        File file = storage.getMapFileFromName(data.mapName);
        if (file != null && file.lastModified() != priorModified) {
            try (FileInputStream input = new FileInputStream(file)) {
                if (CompressedStreamTools.readCompressed(input)
                    .getCompoundTag("data")
                    .getByteArray("GregTech_GlobalEnergy_MapNBTTag").length > 0) {
                    awaitingSave = null;
                    return;
                }
            } catch (IOException | RuntimeException ignored) {
                // Missing, incomplete or unreadable save: let GT5U retry the entire native map.
            }
        }
        data.markDirty();
    }
}
