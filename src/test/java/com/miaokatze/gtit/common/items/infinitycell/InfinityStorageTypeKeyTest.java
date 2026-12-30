// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.items.infinitycell;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtit.testutil.SimpleAssert;
import com.miaokatze.gtit.testutil.TestRunner;

public class InfinityStorageTypeKeyTest {

    public static void main(String[] args) {
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("同一UUID不同通道分桶", InfinityStorageTypeKeyTest::channelKeysAreDistinct);
        cases.put("元件身份只分配一次", InfinityStorageTypeKeyTest::uuidAllocatedOnceThenStable);
        cases.put("客户端不写身份", InfinityStorageTypeKeyTest::clientNeverPersistsUuid);
        TestRunner.run(InfinityStorageTypeKeyTest.class, cases);
    }

    /**
     * 「流体存不进去」的根因回归：空 diskuuid 若不在首次服务端取用时固定下来，
     * 每次构造 handler 都会换一个随机空桶，写入的内容随即成孤儿。
     */
    private static void uuidAllocatedOnceThenStable() {
        final NBTTagCompound data = new NBTTagCompound();
        final String first = StorageManager.allocateOrReadUuid(data, true);
        SimpleAssert.that(!first.isEmpty(), "服务端首次取用必须分配出身份");
        SimpleAssert.eq(first, data.getString(InfinityCellConstants.DISKUUID), "分配结果必须落进元件 NBT");
        SimpleAssert.eq(first, StorageManager.allocateOrReadUuid(data, true), "第二次取用必须拿到同一个身份");
        SimpleAssert.eq(first, StorageManager.allocateOrReadUuid(data, false), "客户端读到的也是同一身份");
    }

    private static void clientNeverPersistsUuid() {
        final NBTTagCompound data = new NBTTagCompound();
        SimpleAssert.eq("", StorageManager.allocateOrReadUuid(data, false), "客户端不得分配");
        SimpleAssert.that(!data.hasKey(InfinityCellConstants.DISKUUID), "客户端不得写元件 NBT（会与保存期遍历竞争）");
    }

    private static void channelKeysAreDistinct() {
        final String uuid = UUID.randomUUID()
            .toString();
        final String item = StorageManager.keyOf(uuid, "item");
        final String fluid = StorageManager.keyOf(uuid, "fluid");
        final String essentia = StorageManager.keyOf(uuid, "essentia");
        SimpleAssert.that(!item.equals(fluid), "物品桶与流体桶必须分开");
        SimpleAssert.that(!fluid.equals(essentia), "流体桶与第三方桶必须分开");
        SimpleAssert.eq(item, StorageManager.keyOf(uuid, "item"), "键派生必须稳定");
        SimpleAssert.that(item.startsWith(uuid), "键以 UUID 打头，便于按元件聚合");
    }
}
