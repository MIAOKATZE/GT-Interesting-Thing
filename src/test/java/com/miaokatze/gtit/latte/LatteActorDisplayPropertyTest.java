// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.testutil.ReflectTestHelper.*;
import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.entity.DataWatcher;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteActor.Beat;
import com.miaokatze.gtit.latte.LatteActor.Grip;
import com.miaokatze.gtit.latte.LatteWeapons.Kind;

class LatteActorDisplayPropertyTest {

    private static final String GTMD = "gtmd:modern_kinetic_gun";

    @Test
    void nativeClocksAndRemovedPartsSurviveWithoutSendingItemsOrReserveData() {
        NBTTagCompound root = new NBTTagCompound(), data = new NBTTagCompound(), parts = new NBTTagCompound(),
            rails = new NBTTagCompound();
        root.setString("GunId", "studio.pack:series-2/weapon");
        root.setBoolean("gttaczPartsInitialized", true);
        parts.setString("stock", "");
        parts.setString("scope", "studio.pack:parts/optic_2");
        rails.setString("scope", "upper_rail");
        root.setTag("Attachments", parts);
        root.setTag("SlotAdapters", rails);
        root.setString("gtmdRound", "studio.pack:round/tracer");
        root.setInteger("LaserColor", 0x5577aa);
        data.setString("mode", "BURST");
        data.setString("heldReloadClip", "reload_empty");
        data.setBoolean("reloading", true);
        data.setLong("heldReloadTick", 1L << 49);
        data.setInteger("heldReloadOwner", 78);
        data.setByte("roundPhase", (byte) 3);
        data.setLong("roundStarted", 1L << 50);
        data.setInteger("roundTicks", 9);
        data.setFloat("steamDrawFraction", .375F);
        data.setDouble("heat", .875);
        root.setTag("gttaczCombat", data);
        NBTTagCompound visible = (NBTTagCompound) root.copy();
        root.setTag("AttachmentItems", new NBTTagCompound());
        root.setTag("gtmdReserve", new NBTTagCompound());
        parts.setTag("laser", new NBTTagCompound());
        parts.setString("muzzle", "foo:../not_a_part");
        parts.setString("unrecognized", "private:token");
        data.setTag("manualCycleOwner", new NBTTagCompound());
        data.setString("owner", "private");
        data.setDouble("charge", Double.POSITIVE_INFINITY);
        NBTTagCompound live = (NBTTagCompound) root.copy();
        NBTTagCompound copy = LatteActor.gunAppearance(GTMD, root);
        assertEquals(visible, copy);
        assertEquals(live, root);
        data.removeTag("roundStarted");
        parts.removeTag("scope");
        assertEquals(visible, copy);
    }

    @Test
    void malformedPathsAndForeignRegistriesCannotSupplyNativeModels() {
        NBTTagCompound tag = new NBTTagCompound();
        for (String id : new String[] { "", ":foo", "bad:part/..", "bad:./part", "bad:double//slash", "bad:/absolute",
            "bad:trailing/", "bad:part/../nested", "bad:../foo", "bad:foo:bar" }) {
            tag.setString("GunId", id);
            assertNull(LatteActor.gunAppearance(GTMD, tag), id);
        }
        tag.setString("GunId", "miaokatze:valid");
        tag.setTag("gtsr.weapon", new NBTTagCompound());
        assertNull(LatteActor.gunAppearance("other:modern_kinetic_gun", tag));
        assertNull(LatteActor.gunAppearance("gtsr_fake:Portable", tag));
    }

    @Test
    void allSteamModesKeepTheirPhysicalFeedAndTransientStateWithoutPrivateReceipts() {
        for (Kind kind : Kind.values()) if (kind.gun()) assertSame(Grip.GUN, LatteActor.grip(kind));
        for (int mode = 0; mode <= 2; mode++) {
            NBTTagCompound root = new NBTTagCompound(), state = new NBTTagCompound();
            state.setInteger("mode", mode);
            state.setInteger("loadedType", 1);
            state.setInteger("ammoType", 0);
            state.setFloat("spin", .625F);
            state.setBoolean("hot", true);
            state.setBoolean("inFlight", true);
            state.setBoolean("spentCell", true);
            state.setInteger("beamTicks", 81);
            state.setInteger("shotInterval", 4);
            root.setTag("gtsr.weapon", state);
            NBTTagCompound expected = (NBTTagCompound) root.copy();
            state.setInteger("paidMagazine", 23);
            state.setString("loadedPack", "private");
            state.setTag("heat", new NBTTagCompound());
            assertEquals(expected, LatteActor.gunAppearance("gtsr:Portable", root));
        }
    }

    @Test
    void oneActionCanRefreshOnlyItsOwnHeldSnapshotWithoutRetriggering() {
        LatteActor actor = allocate(LatteActor.class);
        DataWatcher watcher = new DataWatcher(actor);
        set(actor, "dataWatcher", watcher);
        actor.entityInit();
        int signal = 941 << 16 | 37 << 8 | Grip.GUN.ordinal() << 4 | Beat.LOAD.ordinal();
        watcher.updateObject((int) get(LatteActor.class, "COMBAT"), signal);
        ItemStack gun = new ItemStack(new Item());
        set(actor, "showing", gun);
        actor.syncGun(gun.copy());
        assertNull(actor.combatItem());
        actor.syncGun(gun);
        ItemStack first = actor.combatItem();
        assertNotNull(first);
        assertNotSame(gun, first);
        actor.syncGun(gun);
        assertSame(first, actor.combatItem());
        assertEquals(signal, actor.combatSignal());
    }
}
