// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.latte.LatteChannel.Visit;
import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LatteLedger.Bond;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

class LatteVisitPropertyTest {

    @Property(tries = 180)
    void onlyPublicDetailsReachGuests(@ForAll Form form, @ForAll Form appearance, @ForAll boolean online,
        @ForAll boolean stay, @ForAll boolean fighting, @ForAll int id) {
        Bond bond = new LatteLedger("test").adopt(new UUID(id, ~id));
        bond.ownerName = "Latte_主人";
        bond.stay = stay;
        bond.growth.training = form;
        bond.growth.unlocked = LatteGrowth.ALL;
        bond.growth.pinned = appearance.ordinal();
        ByteBuf before = Unpooled.buffer(), after = Unpooled.buffer();
        try {
            new Visit(id, bond, online, fighting).toBytes(before);
            bond.place(id, 7, 68, -9);
            bond.growth.bond = 123;
            bond.growth.experience = 73;
            bond.pack.set(LattePack.CARGO, new ItemStack(new Item()).setStackDisplayName("private"));
            new Visit(id, bond, online, fighting).toBytes(after);
            assertEquals(before, after);
            Visit card = new Visit();
            card.fromBytes(after);
            assertFalse(after.isReadable());
            assertEquals(id, card.entityId);
            assertEquals(bond.ownerName, card.owner);
            assertEquals(form, card.form);
            assertEquals(appearance, card.appearance);
            assertEquals(online, card.online);
            assertEquals(!online || stay, card.stay);
            assertEquals(fighting, card.fighting);
        } finally {
            before.release();
            after.release();
        }
    }
}
