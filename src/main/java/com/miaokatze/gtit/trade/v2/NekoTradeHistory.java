// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.v2;

import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

/**
 * 交易历史记录，记录玩家对某交易组的交易次数和冷却
 * <p>
 * 每个玩家对每个交易组维护一份历史记录，包含：
 * <ul>
 * <li>lastTradeTime：上次交易时间（系统毫秒）</li>
 * <li>tradeCount：累计交易次数</li>
 * <li>cooldownTradeCount：冷却周期内的交易次数</li>
 * <li>visitShift 和 visitCount：最近一趟商队的班次和成交次数，独立于滚动冷却</li>
 * </ul>
 */
public class NekoTradeHistory {

    /** Only consume/copy merges acquire more than one history monitor. */
    private static final Object MERGE_LOCK = new Object();
    /** A completed in-flight trade still belongs to the team surviving a merge. */
    private NekoTradeHistory successor;

    /** 上次交易时间（系统毫秒），-1 表示从未交易 */
    private long lastTradeTime = -1;
    // Both counters share the same prefixes until the first cooldown expires.
    private HistoryCounter lifetime = new HistoryCounter();
    private HistoryCounter window = lifetime;
    // Ordinary histories allocate no visit ledger. A shift is an absolute server interval, not a recurring slot.
    private long visitShift;
    private HistoryCounter visit;
    // v1.6.28: 冷却完毕播报标记，true 表示有待发出的冷却完毕通知
    private boolean notificationQueued = false;

    private Runnable notificationChanged;
    private Runnable persistenceChanged;
    private long revision;

    public NekoTradeHistory() {}

    synchronized void observePersistence(Runnable listener) {
        persistenceChanged = listener;
    }

    synchronized void observeNotification(Runnable listener) {
        notificationChanged = listener;
        if (notificationQueued) listener.run();
    }

    synchronized boolean hasLocalNotification() {
        return successor == null && notificationQueued;
    }

    synchronized long revision() {
        return revision;
    }

    synchronized boolean acknowledge(long delivered) {
        if (successor != null || !notificationQueued || revision != delivered) return false;
        // The dispatched entry has already left the deadline index.
        notificationQueued = false;
        changed(false);
        return true;
    }

    private void changed(boolean previouslyQueued) {
        revision++;
        if (persistenceChanged != null) persistenceChanged.run();
        if ((previouslyQueued || notificationQueued) && notificationChanged != null) notificationChanged.run();
    }

    /**
     * 检查是否可以进行交易
     *
     * @param cooldown            冷却时间（秒）；-1 表示仅允许一次成功交易
     * @param maxTradesInCooldown 冷却周期内最大交易次数
     * @param maxTrades           总最大交易次数，-1 表示不限
     * @return 可以交易返回 true
     */
    public synchronized boolean canTrade(int cooldown, int maxTradesInCooldown, int maxTrades) {
        if (successor != null) return successor.canTrade(cooldown, maxTradesInCooldown, maxTrades);
        com.miaokatze.gtit.trade.NekoTradeEntry.validateCooldown(cooldown);
        // Lifetime success count is already shared/persisted by the personal or team history owner.
        if (cooldown == -1 && lifetime.total() > 0) return false;
        // 检查总交易次数限制
        if (maxTrades != -1 && lifetime.total() >= maxTrades) {
            return false;
        }
        // 检查冷却期内的交易次数限制
        if (cooldown > 0 && lastTradeTime > 0) {
            long elapsed = (System.currentTimeMillis() - lastTradeTime) / 1000;
            if (elapsed < cooldown && window.total() >= maxTradesInCooldown) {
                return false;
            }
        }
        return true;
    }

    /**
     * 获取剩余冷却时间
     *
     * @param cooldown 冷却时间（秒）
     * @return 剩余冷却时间（秒），已过冷却返回 0
     */
    public synchronized long getCooldownRemaining(int cooldown) {
        if (successor != null) return successor.getCooldownRemaining(cooldown);
        com.miaokatze.gtit.trade.NekoTradeEntry.validateCooldown(cooldown);
        if (cooldown <= 0 || lastTradeTime <= 0) {
            return 0;
        }
        long elapsed = (System.currentTimeMillis() - lastTradeTime) / 1000;
        long remaining = cooldown - elapsed;
        return remaining > 0 ? remaining : 0;
    }

    /**
     * 记录一次交易
     *
     * @param cooldown 冷却时间（秒），用于判断是否需要重置冷却计数
     */
    public synchronized void recordTrade(int cooldown) {
        if (successor != null) {
            successor.recordTrade(cooldown);
            return;
        }
        recordPurchase(cooldown);
        changed(false);
    }

    /** Charge both limits on one successful order, publishing a single consistent revision. */
    public synchronized void recordMarketTrade(int cooldown, long shiftId) {
        if (successor != null) {
            successor.recordMarketTrade(cooldown, shiftId);
            return;
        }
        recordPurchase(cooldown);
        // A delayed completion from a previous visit must never clear a newer team's usage.
        if (visit == null || shiftId > visitShift) {
            visitShift = shiftId;
            visit = new HistoryCounter();
        }
        if (shiftId == visitShift) visit.increment();
        changed(false);
    }

    private void recordPurchase(int cooldown) {
        com.miaokatze.gtit.trade.NekoTradeEntry.validateCooldown(cooldown);
        long now = System.currentTimeMillis();
        if (expired(cooldown, now)) window = new HistoryCounter();
        lastTradeTime = now;
        lifetime.increment();
        if (window != lifetime) window.increment();
    }

    /**
     * 重置所有历史记录
     */
    public synchronized void reset() {
        if (successor != null) {
            successor.reset();
            return;
        }
        if (lastTradeTime == -1 && lifetime.total() == 0 && !notificationQueued) return;
        lastTradeTime = -1;
        lifetime = window = new HistoryCounter();
        visit = null;
        boolean queued = notificationQueued;
        notificationQueued = false;
        changed(queued);
    }

    /**
     * Creates a consistent deep copy of this history.
     */
    public synchronized NekoTradeHistory copy() {
        if (successor != null) return successor.copy();
        NekoTradeHistory result = new NekoTradeHistory();
        result.lastTradeTime = lastTradeTime;
        result.lifetime = lifetime.fork();
        result.window = window == lifetime ? result.lifetime : window.fork();
        result.visitShift = visitShift;
        result.visit = visit == null ? null : visit.fork();
        result.notificationQueued = notificationQueued;
        return result;
    }

    /**
     * Replaces this history with a consistent copy of another history.
     */
    public void copyFrom(NekoTradeHistory other) {
        if (other == this) {
            return;
        }
        if (other == null) {
            reset();
            return;
        }

        NekoTradeHistory snapshot = other.copy();
        synchronized (this) {
            if (successor != null) {
                successor.copyFrom(snapshot);
                return;
            }
            lastTradeTime = snapshot.lastTradeTime;
            lifetime = snapshot.lifetime;
            window = snapshot.window;
            visitShift = snapshot.visitShift;
            visit = snapshot.visit;
            boolean queued = notificationQueued;
            notificationQueued = snapshot.notificationQueued;
            changed(queued);
        }
    }

    public void mergeFrom(NekoTradeHistory other) {
        mergeFrom(other, null);
    }

    /** Inherit restrictions on member movement, leaving both ledgers independently writable. */
    public void mergeFrom(NekoTradeHistory other, UUID groupId) {
        if (other == null) return;
        synchronized (MERGE_LOCK) {
            NekoTradeHistory source = other.root(), target = root();
            if (source == target) return;
            NekoTradeHistory snapshot = source.copy();
            synchronized (target) {
                target.mergeSnapshot(snapshot, groupId);
            }
        }
    }

    /** Consume once, forwarding late completions; call without either history monitor held. */
    public void transferAllTo(NekoTradeHistory destination) {
        transferAllTo(destination, null);
    }

    public void transferAllTo(NekoTradeHistory destination, UUID groupId) {
        if (destination == null) throw new IllegalArgumentException("destination");
        synchronized (MERGE_LOCK) {
            synchronized (this) {
                if (successor != null) return;
            }
            NekoTradeHistory target = destination.root();
            if (target == this) return;
            synchronized (this) {
                synchronized (target) {
                    target.mergeSnapshot(this, groupId);
                    lastTradeTime = -1;
                    lifetime = window = new HistoryCounter();
                    visit = null;
                    notificationQueued = false;
                    successor = target;
                    changed(true);
                    notificationChanged = null;
                    persistenceChanged = null;
                }
            }
        }
    }

    private boolean expired(int cooldown, long now) {
        return cooldown > 0 && lastTradeTime > 0 && now - lastTradeTime >= cooldown * 1000L;
    }

    private void mergeSnapshot(NekoTradeHistory source, UUID groupId) {
        // Evaluate each window before taking the later timestamp. Otherwise a recent purchase on
        // one branch can revive expired restrictions from another. Preserve unknown groups.
        NekoTradeGroup group = groupId == null ? null : NekoTradeDatabase.INSTANCE.getTradeGroup(groupId);
        int cooldown = group == null ? 0 : group.getCooldown();
        long now = System.currentTimeMillis();
        boolean incoming = !source.expired(cooldown, now);
        if (expired(cooldown, now)) window = new HistoryCounter();
        else if (window == lifetime && (!incoming || source.window != source.lifetime)) window = lifetime.fork();
        if (window != lifetime && incoming) window.merge(source.window);
        lifetime.merge(source.lifetime);
        if (source.visit != null) {
            if (visit == null || source.visitShift > visitShift) {
                visitShift = source.visitShift;
                visit = source.visit.fork();
            } else if (source.visitShift == visitShift) visit.merge(source.visit);
        }
        lastTradeTime = Math.max(lastTradeTime, source.lastTradeTime);
        notificationQueued |= source.notificationQueued;
        changed(false);
    }

    /** Called only while MERGE_LOCK prevents successor installation. */
    private synchronized NekoTradeHistory root() {
        return successor == null ? this : successor.root();
    }

    /**
     * 序列化到 NBT
     *
     * @return NBT 标签化合物
     */
    public synchronized NBTTagCompound writeToNBT() {
        NBTTagCompound nbt = new NBTTagCompound();
        nbt.setLong("lastTradeTime", lastTradeTime);
        nbt.setLong("tradeCount", lifetime.total());
        nbt.setLong("cooldownTradeCount", window.total());
        lifetime.write(nbt, "tradeOrigins");
        if (window != lifetime) window.write(nbt, "cooldownOrigins");
        if (visit != null) {
            nbt.setLong("visitShift", visitShift);
            nbt.setLong("visitCount", visit.total());
            visit.write(nbt, "visitOrigins");
        }
        // v1.6.28: 持久化冷却完毕通知标记
        nbt.setBoolean("notificationQueued", notificationQueued);
        return nbt;
    }

    /**
     * 从 NBT 反序列化
     *
     * @param nbt NBT 标签化合物
     */
    public synchronized void loadFromNBT(NBTTagCompound nbt) {
        if (successor != null) throw new IllegalStateException("Cannot reload a consumed team history");
        if (nbt == null) {
            return;
        }
        for (String key : new String[] { "lastTradeTime", "tradeCount", "cooldownTradeCount" }) {
            if (!nbt.hasKey(key, 3) && !nbt.hasKey(key, 4))
                throw new IllegalArgumentException("Invalid history " + key);
        }
        long time = nbt.getLong("lastTradeTime"), count = nbt.getLong("tradeCount");
        long cooldownCount = nbt.getLong("cooldownTradeCount");
        if (time < -1 || count < 0 || cooldownCount < 0 || cooldownCount > count || (count > 0 && time < 0)) {
            throw new IllegalArgumentException("Invalid history counters");
        }
        if (nbt.hasKey("notificationQueued") && !nbt.hasKey("notificationQueued", 1)) {
            throw new IllegalArgumentException("Invalid history notification marker");
        }
        boolean distinctWindow = nbt.hasKey("cooldownOrigins");
        if (distinctWindow && !nbt.hasKey("tradeOrigins")
            || nbt.hasKey("tradeOrigins") && !distinctWindow && cooldownCount > 0 && cooldownCount != count) {
            throw new IllegalArgumentException("Incomplete trade origins");
        }
        HistoryCounter loaded = HistoryCounter.read(nbt, "tradeOrigins", count);
        HistoryCounter active = cooldownCount == count && !distinctWindow ? loaded
            : HistoryCounter.read(nbt, "cooldownOrigins", cooldownCount);
        HistoryCounter currentVisit = null;
        if (nbt.hasKey("visitShift") || nbt.hasKey("visitCount") || nbt.hasKey("visitOrigins")) {
            if (!nbt.hasKey("visitShift", 4) || !nbt.hasKey("visitCount", 4)
                || !nbt.hasKey("visitOrigins", 10)
                || !nbt.hasKey("tradeOrigins", 10)) throw new IllegalArgumentException("Incomplete market visit");
            long purchases = nbt.getLong("visitCount");
            if (purchases <= 0 || purchases > count) throw new IllegalArgumentException("Invalid market visit count");
            currentVisit = HistoryCounter.read(nbt, "visitOrigins", purchases);
        }
        lastTradeTime = time;
        lifetime = loaded;
        window = active;
        visitShift = nbt.getLong("visitShift");
        visit = currentVisit;
        boolean queued = notificationQueued;
        notificationQueued = nbt.getBoolean("notificationQueued");
        changed(queued);
    }

    public synchronized long getLastTradeTime() {
        if (successor != null) return successor.getLastTradeTime();
        return lastTradeTime;
    }

    public synchronized long getTradeCount() {
        if (successor != null) return successor.getTradeCount();
        return lifetime.total();
    }

    public synchronized long getCooldownTradeCount() {
        if (successor != null) return successor.getCooldownTradeCount();
        return window.total();
    }

    /** Merely viewing an upcoming visit does not reset usage or dirty the history. */
    public synchronized long getVisitCount(long shiftId) {
        if (successor != null) return successor.getVisitCount(shiftId);
        return visit != null && visitShift == shiftId ? visit.total() : 0;
    }

    /** A server clock rollback must not reopen a visit whose ledger has already been retired. */
    public synchronized boolean isPastVisit(long shiftId) {
        if (successor != null) return successor.isPastVisit(shiftId);
        return visit != null && shiftId < visitShift;
    }

    /** v1.6.28: 是否有待发出的冷却完毕通知 */
    public synchronized boolean isNotificationQueued() {
        if (successor != null) return successor.isNotificationQueued();
        return notificationQueued;
    }

    /** v1.6.28: 设置冷却完毕通知标记 */
    public synchronized void setNotificationQueued(boolean queued) {
        if (successor != null) {
            successor.setNotificationQueued(queued);
            return;
        }
        if (notificationQueued == queued) {
            // A callback can renew the marker while an older delivery is in progress.
            if (queued) {
                revision++;
                if (notificationChanged != null) notificationChanged.run();
            }
            return;
        }
        boolean previous = notificationQueued;
        this.notificationQueued = queued;
        changed(previous);
    }
}
