// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.items.pocket;

import java.util.Collections;

import net.minecraft.item.ItemStack;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.miaokatze.gtit.common.items.infinitycell.InfinityStackTypes;
import com.miaokatze.gtit.crossmod.taum.TaumAspectAmounts;
import com.miaokatze.gtit.crossmod.taum.TaumCompat;
import com.miaokatze.gtit.crossmod.taum.TaumDistillRules;
import com.miaokatze.gtit.main.GTInterestingThing;

import appeng.api.config.AccessRestriction;
import appeng.api.config.Actionable;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;

/**
 * 口袋通道的<b>源质支</b>（注入 + 抽取 + 通道单位换算）。
 * <p>
 * ★R87-A：从 {@code PocketAeChannelOps} 整体<b>纯搬移</b>而来（该类超非 UI 类 ~1000 行警戒线；
 * 源质支是其中自洽的一段——只依赖会话、批级元件/handler 缓存与动作源）。搬移不改任何行为：
 * 方法体逐字保留，只把宿主引用改成显式的 {@code PocketAeChannelOps ops} 首参（经该类新增的
 * 同包访问口 {@code session()} / {@code foundOfCached} / {@code handlerOfCached} /
 * {@code rememberPrototype} / {@code actionSource()}），{@code PocketAeChannelOps} 的
 * {@code inject}/{@code extract} 分派口委派过来。世界触点仍只在服务端一侧，本类不直接碰 tile。
 * <p>
 * ★★<b>R88 载体改判（用户裁定）：搬运载体 = TC 安瓿瓶 {@code ItemEssence}，一瓶 8 点</b>；
 * ★★<b>R90 E2（AUQ-①=B）：上传永不产瓶</b>——盘内源质的上传只允许走「源质原生通道」
 * （运行时探针判定，单源在 {@link EssenceNativeChannels}），无源质原生通道 ⇒ {@code NO_CHANNEL}
 * 拒收回执；<b>任何形态的「物化成瓶塞进物品通道」的兜底都已删除</b>。瓶只存在于玩家手动取用
 * （取出口径另一片）与 GUI 游标。本类的两条路与三段算术都按此换档，三条硬口径现在是：
 * <ul>
 * <li><b>不猜第三方 mod 的私有栈格式</b>（R31/R44a）：走 AE2 的<b>容器契约</b>（★R91-① 改口：
 * {@code isContainerItemForType} 认门 + {@code getStackFromContainerItem} 换算，单源在
 * {@link EssenceNativeChannels#channelStackFromContainer}）以<b>自家装满的源质瓶</b>为探针反算
 * "1 瓶 = 多少通道单位"；换不到 ⇒ 不是源质原生通道（上传侧 {@code NO_CHANNEL} 拒收、抽取侧一次性
 * INFO 后 {@code NO_CHANNEL}），绝不 {@code instanceof} 具体物品类。</li>
 * <li><b>单位语义</b>：口袋里"一点源质"经这条通道出去时折多少<b>通道单位</b>，由对应 mod 的<b>容器换算</b>
 * 决定（一只装满的瓶实测多少单位 ÷ {@link PocketConstants#ESSENCE_OUT_UNIT_POINTS}），本仓不写死。★R90 起
 * <b>只有源质原生通道有"单位"可言</b>——物品通道的"1 单位 = 1 只瓶"口径随兜底一起删除。</li>
 * <li><b>★R92-① 通道档粒度 = {@link PocketConstants#ESSENCE_CHANNEL_UNIT_POINTS} 点</b>：上传与下传的点数
 * 按<b>点</b>量化，量化与换算单源在 {@link #channelUnitsForPoints}，★本类已不再出现
 * {@code floorToPhialUnits} ⇒ 组上限停在任意点数都搬得动。<b>零头仍留在原侧</b>（上传侧留盘、下传侧留元件），
 * 这条纪律换档不换。★R88 裁定 C1 的"整瓶粒度"自本号起<b>只对取瓶路（面向玩家）继续有效</b>——TC 的瓶没有
 * 半瓶语义，两档并立的口径见 {@link PocketConstants} 里那两条常量各自的 javadoc，<b>不是翻 R88 的案</b>。
 * ★<b>唯一例外</b>（P1 保守档）：某第三方通道"一只瓶折多少单位"不是瓶档点数的整数倍 ⇒ 按点换算会丢精度，
 * 这一条通道<b>整体退回瓶档</b>并留一行 INFO（宁可少搬，绝不静默丢点），见 {@link #channelTierExact}。</li>
 * </ul>
 * ★★<b>下传的落点也改了</b>（同一裁定第 2 条）：从"物化成整晶 → {@code session().depositItem} 进物品栏"
 * 改成"<b>读出容器点数 → 加回 72 格源质盘 → 容器就地消耗</b>"，因此本类不再向物品栏喷东西，
 * 也不再有任何产出晶的调用（裁定 C2）。
 * <p>
 * 纯 JVM 可测面只有那几段换算算术（{@link #channelUnitsForPoints}/{@link #pointsFromUnits}/
 * {@link #carriersFromUnits}/{@link #unitsForCarriers}）；其余属实机项（AE2 handler 拿不到），
 * 与 {@code PocketAeChannelOps} 同一条可测边界。
 */
final class PocketEssenceChannelOps {

    private static final Logger LOG = LogManager.getLogger("gtit");

    /** 实验 E3 的降级日志去重集（"通道 × aspect tag"一条一行，随源质支搬来）。 */
    private static final java.util.Set<String> LOG_UNMATERIALIZED = new java.util.LinkedHashSet<>();

    private PocketEssenceChannelOps() {}

    /**
     * ★R86（缺陷 3）：口袋源质表 → 元件的<b>第三方源质</b>通道（推送向）。
     * <p>
     * ★R90 E2（AUQ-①=B，路由修复）：<b>只允许走「源质原生通道」</b>——方法一进来就用
     * {@link EssenceNativeChannels#nativeProbe}（★R91-①：满瓶探针 + AE2 <b>容器契约</b>，单源）
     * 判这条 (通道, tag) 对；判不是（内建物品/流体、换不动的第三方、TC 缺席）⇒ 直接
     * {@code NO_CHANNEL} 拒收，由 Runner 的 {@code essenceNoChannel} 计数进既有回执链
     * （面板 {@code receiptOfReport} → {@code gtit.pocket.receipt.no_channel}）<b>非静默</b>面呈。
     * <b>物品通道兜底（AEItemStack.create(瓶)）已彻底删除：上传永不产瓶</b>——上载链路里不再出现
     * 任何瓶形态，瓶只存在于玩家手动取用（取出口径另一片）与 GUI 游标。
     * <p>
     * ★<b>单趟探针</b>：同一只探针栈既当"路由门"又当倍率源（{@code unit}），不再像旧形状那样
     * 造两次满瓶各探一遍。★<b>单位语义</b>：出去的是按该通道容器换算折出的通道单位，倍率由对应 mod
     * 决定、本仓不写死；★<b>R92-① 通道档粒度</b>：本轮要搬的点数按
     * {@link PocketConstants#ESSENCE_CHANNEL_UNIT_POINTS} 量化（现役 1 点 ⇒ 不再向下取整到整瓶），
     * <b>元件收不下的零头留在盘里且不扣点</b>。
     */
    static PocketChannelOps.Outcome injectEssenceSource(PocketAeChannelOps ops, PocketChannelOps.SourceSlot source,
        String diskuuid, String typeId) {
        final IAEStackType<?> type = InfinityStackTypes.byId(typeId);
        if (type == null || ops.session() == null) {
            return new PocketChannelOps.Outcome(PocketReceipt.OK, 0);
        }
        final PocketFilterConfig.Filter payload = PocketFilterConfig.parseKey(source.contentKey);
        if (!(payload instanceof PocketFilterConfig.EssenceFilter)) {
            return new PocketChannelOps.Outcome(PocketReceipt.OK, 0);
        }
        final String tag = ((PocketFilterConfig.EssenceFilter) payload).tag;
        final Integer stock = ops.session()
            .essenceStock()
            .get(tag);
        if (stock == null || stock <= 0) {
            // 该 tag 已被玩家取空（快照之后就变了）⇒ 跳过，不搬不扣
            return new PocketChannelOps.Outcome(PocketReceipt.OK, 0);
        }
        // ★R90 E2（AUQ-①=B）：路由门在 handler 解析之前——不是源质原生通道就没有"能不能收"可问，
        // 直接 NO_CHANNEL 拒收（回执链在 Runner/Panel 侧非静默），绝不落回任何物品形态的兜底。
        final IAEStack<?> probe = EssenceNativeChannels.nativeProbe(type, tag);
        if (probe == null || probe.getStackSize() <= 0L) {
            logRouteReading(type.getId(), tag, false);
            return new PocketChannelOps.Outcome(PocketReceipt.NO_CHANNEL, 0);
        }
        logRouteReading(type.getId(), tag, true);
        final PocketAeChannelOps.Found found = ops.foundOfCached(diskuuid);
        final IMEInventoryHandler handler = ops.handlerOfCached(found, type, diskuuid);
        if (handler == null) {
            return new PocketChannelOps.Outcome(PocketReceipt.NO_CHANNEL, 0);
        }
        // ★单趟：门与倍率同源（同一只探针），不再二次造瓶二次换算
        final long unit = probe.getStackSize();
        // ★R92-①：想搬的点数按<b>通道档</b>量化（现役 1 点），换算单源 = channelUnitsForPoints。
        // 扣点账必须以<b>换算取整之后</b>的读数为准（P1 降级档会掉到整瓶），拿原始请求点数扣就是净吞点数。
        final long requestedUnits = channelUnitsForPoints(Math.min(stock, source.count), unit);
        final int wantPoints = pointsFromUnits(requestedUnits, unit);
        if (wantPoints <= 0) {
            // 不足一个通道档（或降级档下不足一瓶）⇒ 这一轮整条跳过：不扣点、不动元件
            return new PocketChannelOps.Outcome(PocketReceipt.OK, 0);
        }
        if (!channelTierExact(unit)) {
            logChannelDegradeOnce(type.getId(), unit);
        }
        probe.setStackSize(requestedUnits);
        ops.rememberPrototype(source.contentKey, probe);
        final boolean writable = handler.getAccess()
            .hasPermission(AccessRestriction.WRITE);
        final boolean acceptable = handler.canAccept(probe);
        if (!writable || !acceptable) return new PocketChannelOps.Outcome(
            PocketReceipt.classify(true, writable, acceptable, requestedUnits, requestedUnits),
            0);
        if (!(ops.session() instanceof PocketRuntimeSession runtime))
            return new PocketChannelOps.Outcome(PocketReceipt.NO_ACCESS, 0);
        PocketTransferReservation ticket = runtime.reserveOutgoingEssence(tag, wantPoints, diskuuid + "#" + typeId);
        if (ticket == null) return new PocketChannelOps.Outcome(PocketReceipt.NO_ACCESS, 0);
        try {
            final IAEStack<?> leftover = handler
                .injectItems(probe, Actionable.MODULATE, PocketAeChannelOps.actionSource());
            final long left = leftover == null ? 0L : leftover.getStackSize();
            final int refusedPoints = pointsFromUnits(left, unit);
            if (left < 0 || left > requestedUnits
                || (leftover != null && !leftover.isSameType(probe))
                || channelUnitsForPoints(refusedPoints, unit) != left)
                throw new IllegalStateException("Invalid or inexact essence transfer remainder");
            runtime.completeOutgoing(ticket, refusedPoints);
            return new PocketChannelOps.Outcome(
                PocketReceipt.classify(true, writable, acceptable, requestedUnits, left),
                wantPoints - refusedPoints);
        } catch (RuntimeException | LinkageError failure) {
            runtime.retainUnknownOutgoing(ticket, failure);
            return new PocketChannelOps.Outcome(PocketReceipt.NO_ACCESS, 0);
        }
    }

    /**
     * ★R90 E2（债①收口）：本类<b>不再有"造一只装满的瓶"的私有出件函数</b>——通道侧的满瓶容器只余
     * <b>只读探针/读回</b>用途（下传的倍率换算与容器读回校验），探针构造单源在
     * {@link EssenceNativeChannels}；面向玩家的取瓶物化归<b>取出口径</b>（另一片）单源负责。
     * <p>
     * 把"已经在元件侧但口袋里没扣成"的点数按<b>通道档</b>（★R92-①，旧形状是"整瓶"）折算注回该通道。
     * <p>
     * ★R92-① 之后这条腿在<b>精确档</b>（{@link #channelTierExact}）下是<b>无损</b>的：点数 ↔ 通道单位
     * 一一对应，回补多少点就注回多少点，下面的 INFO 天然不可达。它仍然必须留在原位，因为<b>降级档</b>
     * （某第三方通道的倍率不是瓶档整数倍）会退回整瓶算式 ⇒ 不足一瓶的零头<b>无法</b>用一只瓶表达
     * （C1 不许半瓶），这部分只能显式承认，所以这里在回补之外必须留下一行 INFO（守恒类事件不得静默，
     * 但也不该每拍刷）。
     */
    private static void refundUnits(IMEInventoryHandler handler, IAEStackType<?> type, String tag, int points,
        long unitPerCarrier) {
        if (handler == null || points <= 0) {
            return;
        }
        final long refundUnits = channelUnitsForPoints(points, unitPerCarrier);
        if (refundUnits > 0L) {
            final IAEStack<?> back = essenceStackFor(
                type,
                TaumCompat.newFilledContainer(tag, PocketConstants.ESSENCE_OUT_UNIT_POINTS));
            if (back != null) {
                back.setStackSize(refundUnits);
                handler.injectItems(back, Actionable.MODULATE, PocketAeChannelOps.actionSource());
            }
        }
        final int lost = points - pointsFromUnits(refundUnits, unitPerCarrier);
        if (lost > 0) {
            LOG.info(
                "[gtit] 口袋源质支：通道 {} 回补 {} 点时不足一个可折算档（tag={}，本轮剩 {} 点无处回补），" + "已按该通道的粒度向下取整",
                type == null ? "?" : type.getId(),
                points,
                tag,
                lost);
        }
    }

    /**
     * ★源质支（R45b 缺口之二，需求 4 的源质声明 + R15 的第三条路径之一）。
     * <p>
     * 元件侧的源质栈格式属对应 mod 私有（实验 E3 保留），因此<b>不猜格式</b>：
     * 走 AE2 的<b>容器契约</b>（★R91-① 改口：{@code isContainerItemForType} +
     * {@code getStackFromContainerItem}，AE2 为「容器」开的那一口，单源在
     * {@link EssenceNativeChannels#channelStackFromContainer}）以<b>一只装满的自家源质瓶</b>为探针反算数额，★R88 起 <b>1 只瓶 =
     * {@value TaumDistillRules#PHIAL_CAPACITY} 点</b>（旧形状是 1 点 = 1 晶，
     * {@code TaumDistillRules.CRYSTAL_CAPACITY}，按裁定 C2 只保留"读得回旧晶"的识别，不再有产出）。
     * 换算拿不到 ⇒ 判"该通道不可物化"，一次性 INFO 后按 {@code NO_CHANNEL} 收口
     * （R31/R44a：不 {@code instanceof} 任何具体物品类）。
     * ★R90 E2（下传对称）：消费侧同样只认<b>源质原生通道</b>——{@code essenceStackFor} 的物品通道
     * 特判删除后，旧档的 {@code e:item:<tag>} 声明换不出探针 ⇒ 每次 {@code NO_CHANNEL}，经 Runner
     * 的 {@code essenceNoChannel} 计数进面板回执（<b>非静默</b>）；声明侧已不再写出这种键。
     * <p>
     * ★★<b>R88 改判：落点不再是物品栏</b>。旧实现在这里 {@code newCrystalStack(...)} 物化整晶后调
     * {@code session().depositItem(...)}（＝用户报的"下传变成结晶落在格子里"）。现在是
     * <b>读出容器点数 → 加回 72 格源质盘 → 容器就地消耗</b>：容器是本地临时栈，读完即弃，
     * 全程不进任何库存、不掉脚下，所以也没有"放不下就注回"的物品槽那一层——<b>放得下的判据换成了
     * 源质盘自己的落点余量</b>（★R92-①：{@code PocketEssenceStore.roomFor}，与 R29 那条全有全无预检
     * 在单 tag 情形下同一条判据），余量为 0 ⇒ 一克都不从元件抽、回执 {@code TARGET_FULL}。
     * <p>
     * 其余口径与流体支同源："先问、后抽、抽了必须落得下、落不下就注回"。
     */
    static PocketChannelOps.Outcome extractEssence(PocketAeChannelOps ops, PocketFilterConfig.EssenceFilter filter,
        String diskuuid, int count) {
        final IAEStackType<?> type = InfinityStackTypes.byId(filter.typeId);
        if (type == null) {
            return new PocketChannelOps.Outcome(PocketReceipt.NO_CHANNEL, 0);
        }
        final PocketAeChannelOps.Found found = ops.foundOfCached(diskuuid);
        final IMEInventoryHandler handler = ops.handlerOfCached(found, type, diskuuid);
        if (handler == null) {
            return new PocketChannelOps.Outcome(PocketReceipt.NO_CHANNEL, 0); // ★R84：没有该通道 ≠ 元件失联
        }
        if (ops.session() == null) {
            // 源质支的落点是口袋的源质盘（挂在活会话上），没有活会话就没有落点 ⇒ 根本不抽
            return new PocketChannelOps.Outcome(PocketReceipt.NO_CHANNEL, 0);
        }
        final PocketEssenceStore store = ops.session()
            .essence();
        if (store == null) {
            return new PocketChannelOps.Outcome(PocketReceipt.NO_CHANNEL, 0);
        }
        // 一次一条声明至多补满该条声明的组上限（未设时 = FILTER_CAP_CEILING_ESSENCE 点），剩下的顺延下一拍
        // ★R92-①：按<b>通道档</b>（现役 1 点）量化，不再向下取整到整瓶 ⇒ 组上限停在任意点数都搬得动。
        // 这里<b>不</b>先做换算取整：落点余量还没收口，收口之后那一步（下面的 channelUnitsForPoints）才是唯一量化点。
        // ★R95 S5：未设的回落换 stack-aware 版（STACK 位在 ⇒ 4096，与源质盘每格上限同一把尺）。
        final int wantPoints = Math.min(
            count,
            PocketFilterConfig.resolveCapStackAware(
                filter,
                0,
                ops.session()
                    .storageStackUpgraded()));
        if (wantPoints <= 0) {
            return new PocketChannelOps.Outcome(PocketReceipt.OK, 0);
        }
        final ItemStack carrier = TaumCompat.newFilledContainer(filter.tag, PocketConstants.ESSENCE_OUT_UNIT_POINTS);
        final IAEStack<?> perCarrier = essenceStackFor(type, carrier);
        if (perCarrier == null || perCarrier.getStackSize() <= 0L) {
            logUnmaterializableOnce(type.getId(), filter.tag);
            return new PocketChannelOps.Outcome(PocketReceipt.NO_CHANNEL, 0);
        }
        final long unit = perCarrier.getStackSize();
        if (!channelTierExact(unit)) {
            logChannelDegradeOnce(type.getId(), unit);
        }
        // ★落点预检在抽取<b>之前</b>：先把本轮点数收口到"盘里这个 tag 还塞得下多少"，才去问元件有多少 ——
        // 反过来的话"抽出来了却放不下"就只能把点扔掉或喷进物品栏，两条都是销毁价值。
        // ★R92-① 顺带收口一处旧形状：旧写法是"逐瓶回退 + 每退一次重跑 {@code canAcceptAll}"，瓶数上界抬到
        // 32 就是 32 次循环；{@code roomFor} 一次收口，且单 tag 情形下与那条全有全无预检<b>同一条判据</b>。
        final int room = store.roomFor(filter.tag);
        if (room <= 0) {
            return new PocketChannelOps.Outcome(PocketReceipt.TARGET_FULL, 0);
        }
        final long requestedUnits = channelUnitsForPoints(Math.min(wantPoints, room), unit);
        final int wantActual = pointsFromUnits(requestedUnits, unit);
        if (wantActual <= 0) {
            return new PocketChannelOps.Outcome(PocketReceipt.OK, 0);
        }
        final IAEStack<?> probe = essenceStackFor(
            type,
            TaumCompat.newFilledContainer(filter.tag, PocketConstants.ESSENCE_OUT_UNIT_POINTS));
        if (probe == null) {
            return new PocketChannelOps.Outcome(PocketReceipt.NO_CHANNEL, 0);
        }
        probe.setStackSize(requestedUnits);
        ops.rememberPrototype(filter.key(), probe);
        final IAEStack<?> simulated = handler
            .extractItems(probe, Actionable.SIMULATE, PocketAeChannelOps.actionSource());
        final long available = simulated == null ? 0L : simulated.getStackSize();
        // ★零头<b>留在元件侧</b>：把可得量向下折回点数（换档不换这条纪律），再与本轮请求取小
        final long wantUnits = channelUnitsForPoints(Math.min(wantActual, pointsFromUnits(available, unit)), unit);
        if (wantUnits <= 0L) {
            // 元件里没有该 tag，或零头不足一个通道档：不动，避免"抽得出通道单位、却落不进盘"
            return new PocketChannelOps.Outcome(PocketReceipt.OK, 0);
        }
        probe.setStackSize(wantUnits);
        final IAEStack<?> taken = handler.extractItems(probe, Actionable.MODULATE, PocketAeChannelOps.actionSource());
        final int takenPoints = pointsFromUnits(taken == null ? 0L : taken.getStackSize(), unit);
        if (takenPoints <= 0) {
            return new PocketChannelOps.Outcome(PocketReceipt.OK, 0);
        }
        // ---- 读容器 → 入账 → 消耗容器（本地临时栈，读完即弃 ⇒ 不落物品槽）----
        // ★R92-①：入账点数改以<b>通道换算</b>为准（{@code takenPoints}），这里的读回降级为<b>活性交叉校验</b>：
        // 它仍必须读得出正数，否则就是"桥说容器装好了、读回来却是空"＝ TC 版本漂移。两者按构造同源——
        // {@code unit} 正是从同一只装满 {@link PocketConstants#ESSENCE_OUT_UNIT_POINTS} 点的瓶实测出来的。
        final int pointsPerCarrier = pointsOf(
            TaumCompat.newFilledContainer(filter.tag, PocketConstants.ESSENCE_OUT_UNIT_POINTS));
        if (pointsPerCarrier <= 0) {
            // 桥说容器装好了、读回来却是空 ⇒ TC 版本漂移，宁可把这批原路注回，也不凭空记点数
            refundUnits(handler, type, filter.tag, takenPoints, unit);
            return new PocketChannelOps.Outcome(PocketReceipt.NO_CHANNEL, 0);
        }
        final int intendedPoints = takenPoints;
        final int credited = store.putAll(Collections.singletonMap(filter.tag, intendedPoints));
        if (credited < intendedPoints) {
            refundUnits(handler, type, filter.tag, intendedPoints - credited, unit);
        }
        if (credited > 0) {
            // 源质盘变了 ⇒ 必须打脏，否则这一笔只活在内存里、关屏/落盘时丢掉（R53c 的一次读一次写）
            ops.session()
                .markDirty();
        }
        return new PocketChannelOps.Outcome(
            credited >= intendedPoints ? PocketReceipt.OK : PocketReceipt.PARTIAL,
            credited);
    }

    /**
     * 读回一只容器装着的总点数（★R88：下传入账的"读容器"那一步）。
     * <p>
     * <b>不写死 8</b>：瓶的真实承载量由 {@code TaumCompat.readContainer} 从 {@code AspectList} 里读，
     * 与 {@link TaumDistillRules#PHIAL_CAPACITY} 是否相等<b>不在这里判</b>——本仓的取出粒度另有
     * {@code PocketConstants.ESSENCE_OUT_UNIT_POINTS} 作为唯一执法口径；这里只负责"读不出来就别记账"。
     */
    private static int pointsOf(ItemStack carrier) {
        if (carrier == null) {
            return 0;
        }
        final TaumAspectAmounts content = TaumCompat.readContainer(carrier);
        if (content == null || content.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (int index = 0; index < content.size(); index++) {
            final int amount = content.amountAt(index);
            if (amount > 0) {
                total += amount;
            }
        }
        return total;
    }

    /**
     * ★R86（审查 B1）／R88 换载体／R90 E2 删特判／★<b>R91-③ 同口改</b>：把"一只装满的源质瓶"换算成
     * <b>该通道自己</b>的堆栈形态；换不到 ⇒ null。
     * <p>
     * ★R91-③：本方法现在只是 {@link EssenceNativeChannels#channelStackFromContainer} 的<b>薄委派</b>
     * （AE2 容器契约：认门 + 换算），于是<b>上传侧的倍率与路由门的倍率字面同源</b>——旧形状在这里
     * 自己问一口、探针在别处问另一口，一旦两口不同源就是"1 单位折多少"的两处真相。
     * <p>
     * ★R90（AUQ-①=B，上传永不产瓶）：对 {@code ITEM_STACK_TYPE} 的特判（直接
     * {@code AEItemStack.create(瓶)}）已<b>删除</b>——源质对物品通道恒返 null ⇒
     * 注入探针跳过、回补跳过、抽取侧 {@code NO_CHANNEL}（经 Runner 的 {@code essenceNoChannel}
     * 计数进面板回执，非静默）。旧档的 {@code e:item:<tag>} 声明因此成为<b>死声明</b>：不搬运、
     * 每次抽取记一次拒收；声明侧已不再写出这种键（{@code NekoEssenceGhostCell#channelTypeId}
     * 的物品回落已一并收口）。运行时"是不是源质原生通道"的门禁另有单源：
     * {@link EssenceNativeChannels#nativeProbe}。
     */
    private static IAEStack<?> essenceStackFor(IAEStackType<?> type, ItemStack carrier) {
        return EssenceNativeChannels.channelStackFromContainer(type, carrier);
    }

    /**
     * 通道单位 → 可物化的<b>整瓶只数</b>（<b>向下取整</b>：零头必须留在元件侧，
     * 否则"抽得出通道单位、放不下整瓶"就成了凭空销毁价值）。★R88 前同名概念是"晶化源质个数"。
     * <p>
     * 单独成函数的理由：AE2 handler 在本仓的零依赖套件里拿不到（源质支整体属实机项），但这条换算本身是
     * 纯算术，也是源质支<b>唯一</b>会静默吞点数的地方，因此由
     * {@code extract_essence_branch_yields_crystal}（★R88 起该用例需重挂到瓶，E3 待办）直接钉住。
     *
     * @param availableUnits 元件侧该 tag 现有的通道单位（SIMULATE 回报）
     * @param unitPerCarrier 一只装满的瓶对应多少通道单位（由该通道的<b>容器换算</b>实测，★R91-③
     *                       与探针同源：{@link EssenceNativeChannels#channelStackFromContainer}）
     * @param wantCarriers   本轮最多要几只瓶（上界自缚）。★<b>R92-① 起两条搬运路不再直接调它</b>——
     *                       通道侧改走 {@link #pointsFromUnits}；它保留为<b>瓶档原语</b>，现役唯一代码位是
     *                       {@link #pointsFromUnits} 在降级档里以 {@code Integer.MAX_VALUE} 上界调用它。
     */
    static int carriersFromUnits(long availableUnits, long unitPerCarrier, int wantCarriers) {
        if (availableUnits <= 0L || unitPerCarrier <= 0L || wantCarriers <= 0) {
            return 0;
        }
        final long whole = availableUnits / unitPerCarrier;
        return whole <= 0L ? 0 : (int) Math.min((long) wantCarriers, whole);
    }

    /** 瓶数 → 通道单位（{@link #carriersFromUnits} 的逆运算；非正数一律 0）。 */
    static long unitsForCarriers(int carriers, long unitPerCarrier) {
        return carriers <= 0 || unitPerCarrier <= 0L ? 0L : (long) carriers * unitPerCarrier;
    }

    /**
     * ★★<b>R92-①（D1）：点数 ↔ 通道单位的<b>唯一</b>换算口 —— 通道档粒度
     * {@link PocketConstants#ESSENCE_CHANNEL_UNIT_POINTS}（现役 1 点）在这里执法，别处不得再抄一份。
     * <p>
     * 存在的理由不是省几行算式：旧形状在上传腿与下传腿<b>各写一次</b>
     * {@code floorToPhialUnits} + {@code phialCountFor} + {@code unitsForCarriers}，于是"一次搬多少点"
     * 有两处真相；R92-① 把粒度从整瓶换成 1 点时，必须<b>只有一个地方可改</b>。
     * <p>
     * ★两档同源不矛盾：{@code unitsPerPhial}（一只装满的瓶折多少通道单位）仍由该通道的<b>容器换算</b>
     * 实测（{@link EssenceNativeChannels#channelStackFromContainer}），本仓不写死倍率；瓶那一档
     * （{@link PocketConstants#ESSENCE_OUT_UNIT_POINTS} 点/只）继续是<b>取瓶路</b>的粒度。
     * <p>
     * ★<b>P1 降级档</b>（{@link #channelTierExact} 为 false）：一只瓶折不出瓶档点数的整数倍 ⇒ 按点换算
     * 会丢精度，这一条通道<b>整体退回瓶档</b>（走 {@link #unitsForCarriers} 那条旧算式，与改判前逐位一致）
     * 并由调用侧留一行 INFO。宁可少搬，绝不静默丢点。
     *
     * @param points        本轮想搬的点数（{@code <= 0} 原样给 0）
     * @param unitsPerPhial 该通道一只满瓶折多少通道单位（探针实测，非本仓常量）
     */
    static long channelUnitsForPoints(int points, long unitsPerPhial) {
        if (points <= 0 || unitsPerPhial <= 0L) {
            return 0L;
        }
        final long perPoint = unitsPerPoint(unitsPerPhial);
        if (perPoint <= 0L) {
            return unitsForCarriers(TaumDistillRules.phialCountFor(points), unitsPerPhial);
        }
        final int step = PocketConstants.ESSENCE_CHANNEL_UNIT_POINTS;
        final int whole = step <= 0 ? 0 : points - points % step;
        return (long) whole * perPoint;
    }

    /**
     * 通道单位 → 点数（{@link #channelUnitsForPoints} 的逆运算，<b>向下</b>取整 ⇒ 零头留在原侧）。
     * <p>
     * 与正向那条同档：精确档按 {@link PocketConstants#ESSENCE_CHANNEL_UNIT_POINTS} 折回点数，降级档按整瓶
     * 折回（走 {@link #carriersFromUnits}）。两条都保证 {@code pointsFromUnits(channelUnitsForPoints(p, u))}
     * 恰好等于正向实际搬得动的那个点数 —— 扣点账必须以它为准，拿原始请求点数扣就是净吞点数。
     */
    static int pointsFromUnits(long units, long unitsPerPhial) {
        if (units <= 0L || unitsPerPhial <= 0L) {
            return 0;
        }
        final long perPoint = unitsPerPoint(unitsPerPhial);
        final long points = perPoint <= 0L
            ? (long) carriersFromUnits(units, unitsPerPhial, Integer.MAX_VALUE)
                * PocketConstants.ESSENCE_OUT_UNIT_POINTS
            : units / perPoint;
        return points > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) points;
    }

    /** ★R92-①：该通道的倍率能否按<b>通道档</b>精确换算（false = 只能退回瓶档，见 {@link #channelUnitsForPoints}）。 */
    static boolean channelTierExact(long unitsPerPhial) {
        return unitsPerPhial > 0L && unitsPerPoint(unitsPerPhial) > 0L;
    }

    /** 一只满瓶折多少通道单位 ÷ 瓶档点数 = 每点折多少单位；除不尽 ⇒ 0（= 降级信号，不猜倍率）。 */
    private static long unitsPerPoint(long unitsPerPhial) {
        final int perPhial = PocketConstants.ESSENCE_OUT_UNIT_POINTS;
        return perPhial <= 0 || unitsPerPhial % perPhial != 0L ? 0L : unitsPerPhial / perPhial;
    }

    /** ★R92-① P1：某通道的倍率落不到通道档 ⇒ 已退回瓶档，只报一次（每拍都刷会淹掉日志）。 */
    private static void logChannelDegradeOnce(String typeId, long unitsPerPhial) {
        if (LOG_CHANNEL_DEGRADED.add(typeId)) {
            LOG.info(
                "[gtit] 口袋源质支：通道 {} 一只满瓶折 {} 个通道单位，不是瓶档点数（{}）的整数倍 ⇒ 该通道按" + "瓶档搬运（★R92-① 的 1 点通道档对它不生效，本条只报一次）",
                typeId,
                String.valueOf(unitsPerPhial),
                PocketConstants.ESSENCE_OUT_UNIT_POINTS);
        }
    }

    private static final java.util.Set<String> LOG_CHANNEL_DEGRADED = new java.util.LinkedHashSet<>();

    /** 实验 E3：某第三方通道的栈无法物化成源质瓶（★R88 前的说法是"晶化源质"），只报一次（每次抽取都刷一行会淹掉日志）。 */
    private static void logUnmaterializableOnce(String typeId, String tag) {
        if (LOG_UNMATERIALIZED.add(typeId + '#' + tag)) {
            LOG.info("[gtit] 口袋源质支：通道 {} 的条目（tag={}）无法物化为源质瓶，该声明按不可物化跳过", typeId, tag);
        }
    }

    /** ★R90 E2 L12：路由读数的去重集（「命中/缺席 × 通道 × tag」一条一行；短效通道每秒一批都会撞同一对，必须去重）。 */
    private static final java.util.Set<String> LOG_ESSENCE_ROUTES = new java.util.LinkedHashSet<>();

    /**
     * ★R90 E2 L12：未声明 tag 的路由读数（节流）——源质原生通道<b>命中</b>（debug，本条只证判据在跑）
     * 与<b>缺席</b>（INFO；玩家侧另有面板拒收回执兜底，这里只留服务端痕迹）各报一次。
     */
    private static void logRouteReading(String typeId, String tag, boolean nativeHit) {
        if (!LOG_ESSENCE_ROUTES.add((nativeHit ? "hit:" : "miss:") + typeId + '#' + tag)) {
            return;
        }
        if (nativeHit) {
            GTInterestingThing.LOG.debug("[PocketR89] L12 源质上传路由命中：通道 {} 是源质原生通道（tag={}）", typeId, tag);
        } else {
            GTInterestingThing.LOG
                .info("[PocketR89] L12 源质上传路由缺席：通道 {} 不是源质原生通道（tag={}）⇒ 按 NO_CHANNEL 拒收（本条只报一次）", typeId, tag);
        }
    }
}
