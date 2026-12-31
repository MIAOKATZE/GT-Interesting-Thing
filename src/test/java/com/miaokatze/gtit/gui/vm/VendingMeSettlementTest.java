// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.vm;

import static com.miaokatze.gtit.testutil.ReflectTestHelper.allocate;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.constructor;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.field;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.get;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.method;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.set;
import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.Deque;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import com.miaokatze.gtit.common.machine.v2.MTENekoVendingMachineV2;
import com.miaokatze.gtit.common.machine.v2.NekoMeTransferQueue;
import com.miaokatze.gtit.common.machine.v2.NekoTvStructureTest;
import com.miaokatze.gtit.lottery.LotteryEntry;
import com.miaokatze.gtit.lottery.LotteryManager;
import com.miaokatze.gtit.lottery.LotteryPool;
import com.miaokatze.gtit.lottery.LotteryRarity;
import com.miaokatze.gtit.lottery.PityConfig;
import com.miaokatze.gtit.trade.NekoWallet;
import com.miaokatze.gtit.trade.NekoWalletManager;
import com.miaokatze.gtit.trade.v2.NekoTradeExecutor;

import appeng.api.config.Actionable;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.IMEMonitorHandlerReceiver;
import appeng.api.storage.data.IAEItemStack;
import appeng.me.cache.NetworkMonitor;
import appeng.me.helpers.AENetworkProxy;
import appeng.util.item.AEItemStackType;

/** Native AE calls a listener after storage changes but before returning the receipt. */
final class VendingMeSettlementTest extends AENetworkProxy {

    private enum Operation {
        EXTRACT,
        REFUND,
        OUTPUT,
        IMPORT
    }

    private int writes, delta, notifications;
    private boolean offline;
    private boolean active = true;
    private IMEMonitor<IAEItemStack> coins;
    private final NetworkMonitor<IAEItemStack> monitor = new NetworkMonitor<IAEItemStack>(
        null,
        AEItemStackType.ITEM_STACK_TYPE) {

        @Override
        @SuppressWarnings("unchecked")
        public IMEInventoryHandler<IAEItemStack> getHandler() {
            return proxy(IMEInventoryHandler.class, (p, method, args) -> {
                boolean extract = method.getName()
                    .equals("extractItems");
                IAEItemStack item = (IAEItemStack) args[0];
                if (args[1] == Actionable.MODULATE) {
                    writes++;
                    delta += (extract ? -1 : 1) * item.getStackSize();
                }
                return extract ? item.copy() : null;
            });
        }
    };

    private VendingMeSettlementTest() {
        super(null, "settlement", null, false);
        monitor.addListener(proxy(IMEMonitorHandlerReceiver.class, (p, method, args) -> {
            switch (method.getName()) {
                case "hashCode":
                    return System.identityHashCode(p);
                case "isValid":
                    return true;
                case "postChange":
                    notifications++;
                    throw new IllegalStateException("intentional listener failure after storage mutation");
                default:
                    throw new AssertionError(method);
            }
        }), this);
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, handler));
    }

    @Override
    public boolean isActive() {
        return active;
    }

    @Override
    public IEnergyGrid getEnergy() {
        return proxy(IEnergyGrid.class, (p, m, args) -> args[0]);
    }

    @Override
    public IStorageGrid getStorage() {
        return offline ? null : proxy(IStorageGrid.class, (p, m, args) -> coins == null ? monitor : coins);
    }

    static void run() throws Exception {
        new VendingMeSettlementTest().lottery();
        for (Operation operation : Operation.values()) {
            VendingMeSettlementTest grid = new VendingMeSettlementTest();
            try {
                grid.verify(operation);
            } finally {
                // AE1104 leaves the failing monitor on its recursion stack when a listener throws.
                ((Deque<?>) get(NetworkMonitor.class, "GLOBAL_DEPTH")).remove(grid.monitor);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private void lottery() throws Exception {
        MTENekoVendingMachineV2 machine = new MTENekoVendingMachineV2("lottery");
        Object hatch = allocate(field(machine.getClass(), "uplinkHatch").getType());
        set(hatch, "gridProxy", this);
        set(machine, "uplinkHatch", hatch);
        LotteryManager manager = constructor(LotteryManager.class).newInstance();
        set(manager, "sessionUnavailable", false);
        LotteryPool pool = new LotteryPool("test", "test", "neko", 5, PityConfig.createDefault());
        pool.synthesizeCostItemsFromLegacy();
        pool.getEntries()
            .add(LotteryEntry.createNekoPrize("coin", "neko", 1, 1, 1, LotteryRarity.COMMON));
        ((Map<String, LotteryPool>) get(manager, "pools")).put("test", pool);
        UUID player = UUID.randomUUID();
        Map<UUID, NekoWallet> wallets = (Map<UUID, NekoWallet>) get(NekoWalletManager.INSTANCE, "personalWallets");
        NekoWallet wallet = new NekoWallet();
        wallets.put(player, wallet);
        wallet.addCount("neko", 48);
        coins = proxy(IMEMonitor.class, (p, method, args) -> {
            IAEItemStack item = ((IAEItemStack) args[0]).copy();
            check(
                item.getItemStack()
                    .getItem() == Items.emerald,
                "only the configured coin can be withdrawn");
            item.setStackSize(Math.min(16 + delta, item.getStackSize()));
            if (args[1] == Actionable.MODULATE) delta -= item.getStackSize();
            return item;
        });
        try {
            active = false;
            check(
                machine.getUplinkCurrencyAmount("neko") == 0 && !manager.canAfford(player, pool, 10, machine),
                "inactive hatch with visible storage cannot fund a draw");
            active = true;
            check(
                machine.getUplinkCurrencyAmount("neko") == 16 && manager.canAfford(player, pool, 10, machine),
                "wallet and accessible ME can fund ten draws");
            try (var held = machine.reserveOutputCapacity(machine.getAvailableOutputCapacity())) {
                check(
                    manager.drawLottery(player, "test", 10, machine)
                        .isEmpty(),
                    "full queue rejects draws");
                check(
                    delta == 0 && wallet.getCount("neko") == 48 && manager.getPityCounter(player, "test") == 0,
                    "no charge or pity when full");
            }
            check(
                manager.drawLottery(player, "test", 10, machine)
                    .size() == 10,
                "draw all ten");
            check(
                wallet.getCount("neko") == 0 && machine.getUplinkCurrencyAmount("neko") == 14,
                "48 in wallet plus two from ME");
            check(
                machine.getOutputBufferSize() == 10 && manager.getPityCounter(player, "test") == 10,
                "queue and pity advance exactly once per paid draw");
            // Native AE listener fails after mutating storage. No receipt means no prize or second debit.
            coins = null;
            check(
                manager.drawLottery(player, "test", 1, machine)
                    .isEmpty(),
                "ambiguous receipt rejected");
            check(
                machine.getOutputBufferSize() == 10 && manager.getPityCounter(player, "test") == 10,
                "failed payment rolls back tentative pity");
            check(
                player.toString()
                    .equals(
                        machine.getPendingMeTransfer()
                            .getString("player")),
                "pending withdrawal identifies the drawer");
        } finally {
            wallets.remove(player);
            ((Deque<?>) get(NetworkMonitor.class, "GLOBAL_DEPTH")).remove(monitor);
        }
    }

    private void verify(Operation operation) throws Exception {
        MTENekoVendingMachineV2 machine = new MTENekoVendingMachineV2("me_settlement");
        Object hatch = allocate(field(machine.getClass(), "uplinkHatch").getType());
        set(hatch, "gridProxy", this);
        set(machine, "uplinkHatch", hatch);
        NekoTradeExecutor.InputSlotAccessor input = machine.createInputSlotAccessor();
        // Extraction can exceed the one-byte Count field of a vanilla ItemStack.
        int count = operation == Operation.EXTRACT ? 129 : 4;
        ItemStack item = new ItemStack(operation == Operation.IMPORT ? Items.emerald : Items.iron_ingot, count);
        item.setTagCompound(new NBTTagCompound());
        item.getTagCompound()
            .setString("owner", "paid");
        if (operation == Operation.EXTRACT) {
            check(input.extractExactFromME(item.copy()) == null, "uncertain extraction cannot fund a purchase");
        } else if (operation == Operation.IMPORT) {
            UUID actor = UUID.randomUUID();
            check(
                machine.extractFromUplink(item, actor) == count && machine.extractFromUplink(item, actor) == count,
                "an ambiguous import cannot credit the wallet or debit ME again");
            check(
                actor.toString()
                    .equals(
                        machine.getPendingMeTransfer()
                            .getString("player")),
                "import records its owner");
        } else if (operation == Operation.REFUND) {
            input.refundME(item.copy());
        } else {
            machine.outputItems.setStackInSlot(0, item.copy());
            machine.setMeOutputMode(true);
            NekoMeTransferQueue queue = (NekoMeTransferQueue) get(machine, "meTransferQueue");
            long now = System.currentTimeMillis();
            queue.visible(
                machine.getOutputLedger()
                    .slot(0).dropId,
                now);
            offline = true;
            queue.tick(now + 10000);
            check(
                !machine.hasPendingMeTransfer() && machine.outputItems.getStackInSlot(0).stackSize == count,
                "offline simulation leaves the paid stack retryable");
            offline = false;
            queue.tick(now + 20000);
            check(queue.isEmpty() && !machine.retrieveEarliestMeTransferItem(), "uncertain output cannot be claimed");
            machine.setMeOutputMode(false);
            machine.setMeOutputMode(true);
            queue.tick(now + 30000);
            check(
                queue.isEmpty() && machine.outputItems.getStackInSlot(0) == null,
                "mode switches cannot replay output");
        }
        boolean debit = operation == Operation.EXTRACT || operation == Operation.IMPORT;
        check(notifications == 1 && delta == (debit ? -count : count), "real postChange failure");
        check(machine.hasPendingMeTransfer() && machine.getOutputBufferSize() == 0, "keep evidence without reissuing");
        NBTTagCompound receipt = machine.getPendingMeTransfer();
        ItemStack saved = ItemStack.loadItemStackFromNBT(receipt.getCompoundTag("item"));
        String id = receipt.getString("id");
        check(
            !id.isEmpty() && !receipt.getString("action")
                .isEmpty()
                && receipt.getInteger("count") == count
                && item.isItemEqual(saved)
                && ItemStack.areItemStackTagsEqual(item, saved),
            "exact pending receipt");
        input.refundME(new ItemStack(Items.gold_ingot, 2));
        ItemStack known = (ItemStack) ((Queue<?>) get(machine, "outputBuffer")).peek();
        check(
            writes == 1 && known != null && known.getItem() == Items.gold_ingot && known.stackSize == 2,
            "a different confirmed debit still returns locally during the freeze");

        NBTTagCompound dropped = new NBTTagCompound();
        machine.setItemNBT(dropped);
        NBTTagCompound tag = new NBTTagCompound();
        machine.saveNBTData(tag);
        MTENekoVendingMachineV2 copy = new MTENekoVendingMachineV2("me_reload");
        Object tile = method(NekoTvStructureTest.class, "tileFixture", Object.class).invoke(null, copy);
        set(tile, "mFacing", ForgeDirection.NORTH);
        copy.loadNBTData(dropped);
        check(
            receipt.equals(copy.getPendingMeTransfer()) && copy.getOutputBufferSize() == 0,
            "only the receipt follows the harvested controller");
        copy.loadNBTData(tag);
        check(
            receipt.equals(copy.getPendingMeTransfer()) && copy.getOutputBufferSize() == 1
                && copy.outputItems.getStackInSlot(0) == null
                && copy.getMeTransferQueueSize() == 0,
            "reload keeps only confirmed stock");
        check(
            !copy.acceptMeTransfer("wrong") && copy.acceptMeTransfer(id)
                && !copy.acceptMeTransfer(id)
                && !copy.hasPendingMeTransfer()
                && copy.getOutputBufferSize() == 1,
            "one exact acceptance, no compensation");
        copy.saveNBTData(tag);
        check(!tag.hasKey("pendingMeTransfer"), "acceptance also retires the receipt in a reused tag");
    }
}
