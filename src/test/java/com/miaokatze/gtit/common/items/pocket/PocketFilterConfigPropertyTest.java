// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.EssenceFilter;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.Filter;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.ItemFilter;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.Kind;

class PocketFilterConfigPropertyTest {

    @Property(tries = 100)
    void revisionTracksOnlyChanges(
        @ForAll @IntRange(min = 0, max = PocketConstants.GHOST_FLUID_SLOT_LIMIT - 1) int slot,
        @ForAll @IntRange(min = 1, max = Integer.MAX_VALUE) int limit) {
        PocketFilterConfig config = new PocketFilterConfig();
        ItemFilter item = new ItemFilter(slot, 123, 7, "{display:{Name:\"x:y\"}}");
        assertTrue(config.add(slot, item));
        List<Filter> first = config.filters();
        assertFalse(config.add(slot, item.withCap(item.cap())));
        assertSame(first, config.filters());
        assertFalse(config.removeAt(Kind.FLUID, slot));
        assertFalse(config.setUploadBlocked(Kind.ITEM, slot, false));
        assertFalse(
            config.setAttr(Kind.FLUID, PocketConstants.GHOST_FLUID_SLOT_LIMIT, PocketConstants.GHOST_ATTR_BIND));
        assertEquals(1, config.revision());

        assertFalse(config.add(slot, item.withCap(limit)));
        assertEquals(2, config.revision());
        assertEquals(
            PocketConstants.FILTER_CAP_UNSET,
            first.get(0)
                .cap());
        assertEquals(
            limit,
            config.at(Kind.ITEM, slot)
                .cap());
        assertTrue(config.setUploadBlocked(Kind.ITEM, slot, true));
        assertTrue(config.setAttr(Kind.FLUID, slot, PocketConstants.GHOST_ATTR_MEMORY));
        assertFalse(config.setUploadBlocked(Kind.ITEM, slot, true));
        assertFalse(config.setAttr(Kind.FLUID, slot, PocketConstants.GHOST_ATTR_MEMORY));
        assertEquals(4, config.revision());

        config.clearFlags();
        config.clearFlags();
        assertEquals(5, config.revision());
        assertTrue(config.contains(item.key()));
        config.clear();
        config.clear();
        assertEquals(6, config.revision());
        assertFalse(config.contains(item.key()));
    }

    @Test
    void sharedSourcesKeepTheirIdentityAndRefillOrder() {
        PocketFilterConfig config = new PocketFilterConfig();
        config.add(3, new EssenceFilter(3, "mod:channel", "aer"));
        config.add(2, new EssenceFilter(2, "mod:channel", "aer"));
        assertTrue(config.containsEssence("aer"));
        assertTrue(config.contains("e:mod:channel:aer"));
        config.add(3, new EssenceFilter(3, "mod:channel", "ignis"));
        assertEquals(
            "e:mod:channel:ignis",
            config.filters()
                .get(0)
                .key());
        assertTrue(config.containsEssence("ignis"));
        assertTrue(config.containsEssence("aer"));
        config.removeAt(Kind.ESSENCE, 2);
        assertFalse(config.containsEssence("aer"));
        assertFalse(config.contains("e:mod:channel:aer"));
        config.clear();
        assertFalse(config.containsEssence("ignis"));
    }

    private static NBTTagCompound legacy() {
        NBTTagCompound root = new NBTTagCompound();
        NBTTagCompound filters = new NBTTagCompound();
        root.setTag(PocketConstants.FILTERS, filters);
        filters.setByteArray("extension", new byte[] { 2, 4, 8 });
        NBTTagCompound row = new NBTTagCompound();
        row.setInteger("slotIndex", 5);
        row.setInteger("itemId", 42);
        row.setInteger("meta", 12);
        row.setString("nbt", "x|y;z");
        row.setLong("unknown", Long.MAX_VALUE);
        NBTTagList items = new NBTTagList();
        items.appendTag(row);
        filters.setTag("items", items);
        filters.setTag("fluids", new NBTTagList());
        filters.setTag("essentia", new NBTTagList());
        NBTTagCompound flag = new NBTTagCompound();
        flag.setInteger("slotIndex", 5);
        flag.setString("kind", "ITEM");
        flag.setInteger("uploadBlock", 1);
        flag.setString("source", "othermod");
        NBTTagList flags = new NBTTagList();
        flags.appendTag(flag);
        filters.setTag("flags", flags);
        return root;
    }

    @Test
    void preservesNestedUnknownFieldsAndLegacyUnsetCapWithoutAliasing() {
        NBTTagCompound root = legacy();
        NBTTagCompound original = (NBTTagCompound) root.copy();
        PocketFilterConfig config = PocketFilterConfig.tryLoad(root);
        assertNotNull(config);
        assertEquals(0, config.revision());
        assertTrue(config.uploadBlockedAt(Kind.ITEM, 5));
        assertEquals(
            PocketConstants.FILTER_CAP_UNSET,
            config.at(Kind.ITEM, 5)
                .cap());
        root.getCompoundTag(PocketConstants.FILTERS)
            .getByteArray("extension")[0] = 0;
        NBTTagCompound output = new NBTTagCompound();
        config.writeTo(output);
        assertEquals(original, output);
        config.add(
            5,
            config.at(Kind.ITEM, 5)
                .withCap(27));
        config.setAttr(Kind.ITEM, 5, PocketConstants.GHOST_ATTR_MEMORY);
        config.writeTo(output);
        NBTTagCompound domain = output.getCompoundTag(PocketConstants.FILTERS);
        assertEquals(
            Long.MAX_VALUE,
            domain.getTagList("items", 10)
                .getCompoundTagAt(0)
                .getLong("unknown"));
        assertEquals(
            "othermod",
            domain.getTagList("flags", 10)
                .getCompoundTagAt(0)
                .getString("source"));
        NBTTagCompound second = new NBTTagCompound();
        PocketFilterConfig.tryLoad(output)
            .writeTo(second);
        assertEquals(output, second);
    }

    @Test
    void malformedListsNeverSilentlyBecomeEmptyOrBindToSlotZero() {
        for (String list : new String[] { "items", "flags" }) {
            for (int problem = 0; problem < 5; problem++) {
                NBTTagCompound root = legacy();
                NBTTagCompound domain = root.getCompoundTag(PocketConstants.FILTERS);
                NBTTagList rows = domain.getTagList(list, 10);
                NBTTagCompound entry = rows.getCompoundTagAt(0);
                switch (problem) {
                    case 0 -> entry.removeTag("slotIndex");
                    case 1 -> entry.setString("slotIndex", "0");
                    case 2 -> rows.appendTag(entry.copy());
                    case 3 -> domain.setString(list, "bad");
                    default -> {
                        NBTTagList invalid = new NBTTagList();
                        invalid.appendTag(new NBTTagString("invalid"));
                        domain.setTag(list, invalid);
                    }
                }
                NBTTagCompound original = (NBTTagCompound) root.copy();
                assertNull(PocketFilterConfig.tryLoad(root));
                PocketFilterConfig inspect = PocketFilterConfig.readFrom(root);
                assertNull(inspect.at(Kind.ITEM, 0));
                assertFalse(inspect.uploadBlockedAt(Kind.ITEM, 0));
                assertThrows(IllegalStateException.class, () -> inspect.writeTo(root));
                assertEquals(original, root);
            }
        }
    }
}
