// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.machine.v2;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlock;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BiFunction;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.cleanroommc.modularui.utils.item.ItemStackHandler;
import com.cubefury.vendingmachine.api.enums.Textures;
import com.cubefury.vendingmachine.blocks.MTEVendingUplinkHatch;
import com.gtnewhorizon.structurelib.StructureLibAPI;
import com.gtnewhorizon.structurelib.alignment.IAlignmentProvider;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.miaokatze.gtit.common.api.enums.MetaTileEntityID;
import com.miaokatze.gtit.common.util.GTITUtils;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.register.BlockRegistrar;
import com.miaokatze.gtit.register.TextureManager;
import com.miaokatze.gtit.trade.v2.NekoBigItemStack;
import com.miaokatze.gtit.trade.v2.NekoTradeExecutor;
import com.miaokatze.gtit.trade.v2.NekoTradeResult;

import appeng.api.config.Actionable;
import appeng.api.networking.security.MachineSource;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEItemStack;
import appeng.util.Platform;
import appeng.util.item.AEItemStack;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.interfaces.IIconContainer;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.api.render.ISBRInventoryContext;
import gregtech.api.render.RenderOverlay;
import gregtech.api.render.TextureFactory;
import gregtech.api.structure.error.StructureError;
import gregtech.api.util.MultiblockTooltipBuilder;

/**
 * 猫猫售货机 V2 - 独立化版本
 * <p>
 * 继承 GT5U 的 MTEEnhancedMultiBlockBase，复用 VendingMachine 的控制器正面材质和 ME 上行链路。
 * 交易逻辑委托给 {@link NekoTradeExecutor}。
 * <p>
 * 多方块结构：5宽 x 4高 x 2深，控制器在正面底边中央。
 * 除控制器外，正面 19 个外壳面共享电视屏幕覆盖层。
 * <p>
 * 本版本复刻 V1 的槽机制：使用内置的 {@link ItemStackHandler} 分别作为输入槽
 * ({@link #inputItems}) 和输出槽 ({@link #outputItems})，并可选连接一个
 * {@link MTEVendingUplinkHatch} 用于 ME 网络交互。
 */
@IMetaTileEntity.SkipGenerateDescription
public class MTENekoVendingMachineV2 extends MTEEnhancedMultiBlockBase<MTENekoVendingMachineV2>
    implements ISurvivalConstructable {

    /** 统一 logger（O2-B02 去中心化：与主类同用 "gtit" logger 名，日志过滤口径不变） */
    private static final Logger LOG = LogManager.getLogger("gtit");

    /** 结构定义的唯一标识符，用于在 StructureLib 中索引特定的结构片段 */
    private static final String STRUCTURE_PIECE_MAIN = "main";

    /** Dedicated Neko ME uplink ID, following the existing configured GTIT offset. */
    private static final int NEKO_ME_UPLINK_MTE_ID = MetaTileEntityID.NEKO_VENDING_UPLINK_HATCH.ID;

    /**
     * 猫猫机 5x4x2 多方块结构定义
     * <p>
     * StructureLib shape 格式：外层数组=深度(前后), 内层数组=高度(上到下), 字符=宽度(左到右)
     * <ul>
     * <li>{@code c}: 机器外壳或 ME Vending Uplink Hatch 位置</li>
     * <li>{@code ~}: 控制器位置（正面底边中央）</li>
     * </ul>
     * <p>
     * 使用 {@link gregtech.api.util.HatchElementBuilder#hatchId} 按 MTE ID 检测
     * 专用猫猫 ME 上行链路仓（ID = {@link #NEKO_ME_UPLINK_MTE_ID}）。
     * 只接受专用机械方块和仓室，默认提示、NEI 预览和自动建造均优先机械方块。
     */
    // Lazy construction keeps block/item lookup in the normal, fully registered runtime lifecycle.
    private static IStructureDefinition<MTENekoVendingMachineV2> NEKO_STRUCTURE_DEFINITION = null;

    // === 材质常量 ===

    /** 侧面材质（非正面朝向的方块面使用） */
    private static final ITexture[] FACING_SIDE = new ITexture[] {
        TextureFactory.of(TextureManager.NEKO_VENDING_CASING_SIDE) };

    private static final ITexture[] FACING_TOP = new ITexture[] {
        TextureFactory.of(TextureManager.NEKO_VENDING_CASING_TOP) };

    private static final ITexture[] FACING_BOTTOM = new ITexture[] {
        TextureFactory.of(TextureManager.NEKO_VENDING_CASING_BOTTOM) };

    // VM 的纹理类初始化时需要已注册的机壳方块，等渲染正面时再取。
    private static final class ControllerFace {

        private static final ITexture[] OFF = { TextureFactory.of(Textures.VM_MACHINE_FRONT_OFF) };
        private static final ITexture[] ON = { TextureFactory.of(Textures.VM_MACHINE_FRONT_ON), TextureFactory.builder()
            .addIcon(Textures.VM_MACHINE_FRONT_ON_GLOW)
            .glow()
            .build() };
    }

    // === 覆盖层偏移 ===

    /**
     * 电视完整正面覆盖层偏移，按上到下、每排左到右排列，跳过底边中央的控制器。
     * <p>
     * StructureLib ABC 的 B 轴从上到下，正面相对控制器为 A=-2..2、B=-3..0。
     * 这 19 格仍是可替换为 ME 仓的普通结构外壳。
     */
    private static final int[] NEKO_VM_X = new int[] { -2, -1, 0, 1, 2, -2, -1, 0, 1, 2, -2, -1, 0, 1, 2, -2, -1, 1,
        2 };
    private static final int[] NEKO_VM_Y = new int[] { -3, -3, -3, -3, -3, -2, -2, -2, -2, -2, -1, -1, -1, -1, -1, 0, 0,
        0, 0 };

    /** 覆盖层渲染 ticket 列表，用于管理和清除已注册的覆盖层 */
    protected final List<RenderOverlay.OverlayTicket> overlayTickets = new ArrayList<>();

    // === 内置输入/输出槽 ===

    /** Two rows of sixteen real inputs; earlier indexed input stacks are retained on load. */
    public static final int INPUT_SLOTS = 32;
    /** Preserve automation indices 8..107; new input indices are appended at 108..131. */
    public static final int LEGACY_INPUT_SLOTS = 8;

    /** 输出槽数量，与 V1 内置输出槽一致 */
    public static final int OUTPUT_SLOTS = 100;

    private final NekoOutputLedger outputLedger = new NekoOutputLedger();
    private boolean restoringOutput;
    private boolean enqueueRear;

    public NekoOutputLedger getOutputLedger() {
        return outputLedger;
    }

    /** 内置输入物品槽 */
    public final ItemStackHandler inputItems = new ItemStackHandler(INPUT_SLOTS) {

        @Override
        protected void onContentsChanged(int slot) {
            markTradeStateChanged();
        }
    };

    /** 内置输出物品槽 */
    public final ItemStackHandler outputItems = new ItemStackHandler(OUTPUT_SLOTS) {

        @Override
        protected void onContentsChanged(int slot) {
            if (!restoringOutput) outputLedger.changed(slot, getStackInSlot(slot));
            markTradeStateChanged();
        }
    };

    /** 输出缓冲队列，物品先入队再逐 tick 投放到 outputItems，复刻 V1 的串行掉落节奏 */
    private final Queue<ItemStack> outputBuffer = new ConcurrentLinkedQueue<ItemStack>() {

        @Override
        public boolean offer(ItemStack stack) {
            boolean added = super.offer(stack);
            if (added) {
                if (!restoringOutput) outputLedger.enqueue(stack, enqueueRear);
                markTradeStateChanged();
            }
            return added;
        }

        @Override
        public ItemStack poll() {
            ItemStack stack = super.poll();
            if (stack != null) {
                outputLedger.cancel(stack);
                markTradeStateChanged();
            }
            return stack;
        }
    };

    private final NekoOutputCapacity outputCapacity = new NekoOutputCapacity(
        this::getOutputEmptySlotCount,
        () -> outputBuffer.size());

    public int getAvailableOutputCapacity() {
        return outputCapacity.available();
    }

    public NekoOutputCapacity.Reservation reserveOutputCapacity(int count) {
        return outputCapacity.reserve(count);
    }

    /**
     * Transfer pre-split, exclusively owned reward stacks into the paid queue. The caller prepares/validates
     * every stack before charging; this method must not re-query mod stack limits or rebuild reward copies.
     */
    public void commitLotteryOutputs(NekoOutputCapacity.Reservation reservation, List<ItemStack> prizes,
        List<Boolean> rearRoutes, long delayMs) {
        if (prizes.size() != rearRoutes.size()) throw new IllegalArgumentException("prize routes");
        int count = prizes.size();
        if (!outputCapacity.owns(reservation) || !reservation.canCommit(count))
            throw new IllegalStateException("lottery output was not reserved before payment");
        startBatch(count);
        long readyAt = System.currentTimeMillis() + Math.max(0, Math.min(60000L, delayMs));
        for (int i = 0; i < prizes.size(); i++) {
            ItemStack prize = prizes.get(i);
            enqueueRear = rearRoutes.get(i);
            try {
                outputBuffer.add(prize);
                outputLedger.delayPending(prize, readyAt);
                reservation.consume(1);
            } finally {
                enqueueRear = false;
            }
        }
        newBufferedOutputs = true;
        if (getBaseMetaTileEntity() != null) getBaseMetaTileEntity().markDirty();
    }

    /** Server-owned invalidation shared by every viewer; runtime state only, never saved. */
    private long tradeStateRevision;

    public long getTradeStateRevision() {
        return tradeStateRevision;
    }

    public void markTradeStateChanged() {
        tradeStateRevision++;
    }

    /** 标记有新缓冲输出待投放，触发立即投放而非等待延迟 */
    private boolean newBufferedOutputs = false;

    /** 距上次投放的 tick 计数，用于控制投放节奏 */
    private int ticksSinceOutput = 0;

    // v1.6.28: 批次投放相关字段，用于按物品数量分档控制下落时序
    /** 当前批次物品总数（一次 executeTrade 的产出物品数） */
    private int currentBatchSize = 0;
    /** 当前批次已投放的物品数 */
    private int dispensedInBatch = 0;
    /** 是否有批次正在进行（startBatch 后、所有物品投放完前为 true） */
    private boolean batchActive = false;
    /** 批次内投放间隔（tick，由 currentBatchSize 分档决定，带随机性） */
    private int currentBatchDelay = 0;
    /** 随机数生成器（用于批次延迟和每次下落数量的随机化） */
    private final java.util.Random batchRandom = new java.util.Random();

    /** 可选的 ME Vending UplinkHatch，结构检查时设置，上限 1 个 */
    private MTEVendingUplinkHatch uplinkHatch = null;

    /** 是否已经尝试为 uplink hatch 触发 AE 代理就绪，防止每 tick 重复调用 */
    private boolean uplinkProxyReadyAttempted = false;

    /** ME 输出模式：true 时产出发往 ME 网络，false 时走本地出货槽 */
    private boolean meOutputMode = false;
    private NBTTagCompound pendingMeTransfer;

    /** ME 传输队列：meOutputMode=true 时产出进入此队列，3 秒后注入 ME 网络 */
    /**
     * ME 传输队列 collaborator（A01 蓝图 M1 / O2-07 一期抽取，含 O2-19 序列化脏标记缓存）
     */
    private final NekoMeTransferQueue meTransferQueue = new NekoMeTransferQueue(new NekoMeTransferQueue.UplinkOps() {

        @Override
        public boolean canAccept(net.minecraft.item.ItemStack stack) {
            return canUplinkAcceptItems(stack);
        }

        @Override
        public IAEItemStack inject(ItemStack stack) {
            return transferMe(uplinkHatch, stack, MeAction.OUTPUT, null);
        }

        @Override
        public boolean hasPendingTransfer() {
            return hasPendingMeTransfer();
        }

        @Override
        public boolean isLost() {
            return uplinkHatch == null || pendingMeTransfer != null;
        }
    }, new NekoMeTransferQueue.OutputSlots() {

        @Override
        public net.minecraft.item.ItemStack get(int slot) {
            return outputItems.getStackInSlot(slot);
        }

        @Override
        public void set(int slot, net.minecraft.item.ItemStack stack) {
            NekoOutputLedger.Token token = outputLedger.slot(slot);
            if (stack == null && token != null && outputScene != null) outputScene.markMeRemoval(token.dropId);
            outputItems.setStackInSlot(slot, stack);
        }

        @Override
        public long dropId(int slot) {
            NekoOutputLedger.Token token = outputLedger.slot(slot);
            return token == null ? 0 : token.dropId;
        }

        @Override
        public long generation(int slot) {
            NekoOutputLedger.Token token = outputLedger.slot(slot);
            return token == null ? 0 : token.generation;
        }

        @Override
        public boolean preserveLegacy(ItemStack stack) {
            outputBuffer.add(stack);
            newBufferedOutputs = true;
            return true;
        }

        @Override
        public void visualReset(int slot) {
            if (outputScene != null) outputScene.invalidate();
        }

        @Override
        public boolean isVisible(int slot) {
            NekoOutputLedger.Token token = outputLedger.slot(slot);
            return token != null && outputScene != null && outputScene.isVisible(token.dropId);
        }
    }, this::markMeChanged, () -> meOutputMode);

    private final NekoOutputScene outputScene = new NekoOutputScene(
        outputLedger,
        outputItems::getStackInSlot,
        meTransferQueue);

    /** Server-authoritative full/dirty frame. No ItemStack NBT is duplicated in this transport. */
    public NBTTagCompound getOutputSceneFrame(long afterRevision) {
        return outputScene.frame(afterRevision);
    }

    public void setOutputPhysicsAllowed(boolean allowed) {
        outputScene.setPhysicsAllowed(allowed);
        if (getBaseMetaTileEntity() != null) getBaseMetaTileEntity().markDirty();
    }

    public boolean isOutputPhysicsActive() {
        return outputScene.isPhysicsActive();
    }

    /** ME 传输队列最大容量（独立限制，防止无限堆积） */

    /** ME 传输延迟（毫秒），3 秒 = 3000ms */

    /** UplinkHatch 缓存刷新间隔（tick），与 GUI 的 getRefreshInterval() 一致 */
    private static final long REFRESH_CACHE_INTERVAL = 20;

    // === 构造器 ===

    /**
     * 注册构造器（由 MachineLoader 调用）
     *
     * @param aID           机器 ID
     * @param aName         机器名称
     * @param aNameRegional 区域化名称
     */
    public MTENekoVendingMachineV2(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
    }

    /**
     * 实例构造器（由 newMetaEntity 调用，创建运行时实例）
     *
     * @param aName 机器名称
     */
    public MTENekoVendingMachineV2(String aName) {
        super(aName);
    }

    // === 结构定义 ===

    @Override
    public IStructureDefinition<MTENekoVendingMachineV2> getStructureDefinition() {
        if (NEKO_STRUCTURE_DEFINITION == null) {
            NEKO_STRUCTURE_DEFINITION = IStructureDefinition.<MTENekoVendingMachineV2>builder()
                .addShape(
                    STRUCTURE_PIECE_MAIN,
                    new String[][] { { "ccccc", "ccccc", "ccccc", "cc~cc" }, { "ccccc", "ccccc", "ccccc", "ccccc" } })
                .addElement(
                    'c',
                    ofChain(
                        ofBlock(BlockRegistrar.nekoVendingCasing, 0),
                        buildHatchAdder(MTENekoVendingMachineV2.class).adder(MTENekoVendingMachineV2::addUplinkHatch)
                            .hatchId(NEKO_ME_UPLINK_MTE_ID)
                            .casingIndex(BlockRegistrar.nekoVendingCasing.getTextureIndex(0))
                            .hint(1)
                            .build()))
                .build();
        }
        return NEKO_STRUCTURE_DEFINITION;
    }

    /**
     * 创造模式结构构建
     * <p>
     * 偏移量 (2, 3, 0) 对应结构定义中 ~ 的位置（正面底边中央）
     */
    @Override
    public void construct(ItemStack stackSize, boolean hintsOnly) {
        buildPiece(STRUCTURE_PIECE_MAIN, stackSize, hintsOnly, 2, 3, 0);
    }

    /**
     * 生存模式结构构建
     * <p>
     * 偏移量 (2, 3, 0) 对应结构定义中 ~ 的位置（正面底边中央）
     */
    @Override
    public int survivalConstruct(ItemStack stackSize, int elementBudget, ISurvivalBuildEnvironment env) {
        if (mMachine) return -1;
        return survivalBuildPiece(STRUCTURE_PIECE_MAIN, stackSize, 2, 3, 0, elementBudget, env, false, true);
    }

    @Override
    public void clearHatches() {
        super.clearHatches();
        clearUplinkHatch();
    }

    private void clearUplinkHatch() {
        if (uplinkHatch != null) {
            uplinkHatch.updateCraftingIcon(null, getBaseMetaTileEntity());
            uplinkHatch = null;
        }
    }

    @Override
    protected void onStructureCheckFinished(IGregTechTileEntity base) {
        super.onStructureCheckFinished(base);
        if (!mMachine && uplinkHatch != null) {
            uplinkHatch.updateCraftingIcon(null, base);
        }
    }

    // === 结构检查（3参数版，含 List<StructureError> errors）===

    /**
     * 结构完整性检测方法
     * <p>
     * 每次检查前重置 uplinkHatch 引用，然后调用 StructureLib 进行空间扫描。
     * <p>
     * 完全模仿 V1 的实现思路：调用带 {@code errors} 列表的 5 参数版本
     * {@code checkPiece(piece, x, y, z, errors)}，让 StructureChecker 自动把
     * 具体的错误位置/描述写入 errors。基类 {@link gregtech.api.metatileentity.implementations.MTEMultiBlockBase#checkStructure}
     * 会根据 errors 是否为空来设置 {@code mMachine}，子类无需再手动赋值或塞默认错误。
     * <p>
     * 旧实现调用 4 参数版（不传 errors），导致具体错误信息丢失，且手动塞入
     * {@code UNKNOWN_STRUCTURE_ERROR} 会覆盖 StructureChecker 本应生成的定位信息。
     *
     * @param aBaseMetaTileEntity 机器所在的 TileEntity
     * @param aStack              玩家手持的物品（可用于动态结构调整，此处未使用）
     * @param errors              结构错误列表，由 StructureChecker 自动填充
     */
    @Override
    public void checkMachine(IGregTechTileEntity aBaseMetaTileEntity, ItemStack aStack, List<StructureError> errors) {
        clearUplinkHatch();
        // 调用带 errors 列表的 5 参数版本，由 StructureChecker 自动写入错误
        checkPiece(STRUCTURE_PIECE_MAIN, 2, 3, 0, errors);
    }

    /**
     * Uplink Hatch 添加器
     * <p>
     * 复刻 V1 的 {@code addUplinkHatchNeko} 逻辑。每个猫猫机最多连接 1 个
     * {@link MTEVendingUplinkHatch}，可替换任意 casing 方块。
     *
     * @param aBaseMetaTileEntity 待检查的 TileEntity
     * @param aBaseCasingIndex    外壳材质索引
     * @return 成功添加返回 true，否则 false
     */
    private boolean addUplinkHatch(IGregTechTileEntity aBaseMetaTileEntity, int aBaseCasingIndex) {
        if (uplinkHatch != null) {
            return false;
        }
        if (aBaseMetaTileEntity == null) {
            return false;
        }
        IMetaTileEntity aMetaTileEntity = aBaseMetaTileEntity.getMetaTileEntity();
        if (aMetaTileEntity == null) {
            return false;
        }
        int metaTileId = aBaseMetaTileEntity.getMetaTileID();
        if (metaTileId != NEKO_ME_UPLINK_MTE_ID) {
            if (LOG.isDebugEnabled()) {
                LOG.debug(
                    "[NekoVMV2] addUplinkHatch rejected: metaTileID={} (expected {})",
                    metaTileId,
                    NEKO_ME_UPLINK_MTE_ID);
            }
            return false;
        }
        if (!(aMetaTileEntity instanceof MTENekoVendingUplinkHatch)) {
            if (LOG.isDebugEnabled()) {
                LOG.debug(
                    "[NekoVMV2] addUplinkHatch rejected: metaTileID matches {} but class is {} (potential reflection compat issue)",
                    NEKO_ME_UPLINK_MTE_ID,
                    aMetaTileEntity.getClass()
                        .getName());
            }
            return false;
        }
        MTEVendingUplinkHatch hatch = (MTEVendingUplinkHatch) aMetaTileEntity;
        hatch.updateTexture(aBaseCasingIndex);
        // 防御 GTNL mixin 对 null icon 调用 func_82837_s() 导致 NPE
        ItemStack machineCraftingIcon = getMachineCraftingIcon();
        if (machineCraftingIcon != null) {
            hatch.updateCraftingIcon(machineCraftingIcon, getBaseMetaTileEntity());
        }
        uplinkHatch = hatch;
        if (LOG.isDebugEnabled()) {
            LOG.debug(
                "[NekoVMV2] addUplinkHatch succeeded at ({}, {}, {})",
                aBaseMetaTileEntity.getXCoord(),
                aBaseMetaTileEntity.getYCoord(),
                aBaseMetaTileEntity.getZCoord());
        }
        return true;
    }

    // === 多线程安全构造 ===

    /**
     * 创建新的 MetaTileEntity 实例
     * <p>
     * 每次机器放置时调用，返回一个新的实例以隔离不同机器间的状态。
     */
    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTENekoVendingMachineV2(mName);
    }

    // === 交易委托 ===

    /**
     * 检查交易是否可执行（不实际执行）
     * <p>
     * 创建 {@link InternalInputSlotAccessor} 与 {@link InternalOutputSlotAccessor} 适配器，
     * 委托 {@link NekoTradeExecutor#checkTrade} 进行交易检查。
     * v1.7.8 A2：传入输出槽访问器，扣款前预检输出空间（不足直接 OUTPUT_FULL）。
     *
     * @param playerId   玩家 UUID
     * @param groupId    交易组 UUID
     * @param tradeIndex 交易在组内的索引
     * @return 交易结果（SUCCESS 或对应的失败状态）
     */
    public NekoTradeResult checkTrade(UUID playerId, UUID groupId, int tradeIndex) {
        return NekoTradeExecutor.INSTANCE.checkTrade(
            playerId,
            groupId,
            tradeIndex,
            new InternalInputSlotAccessor(uplinkHatch, playerId),
            new InternalOutputSlotAccessor());
    }

    /** Build one synchronous status update. No preview state is stored on the machine or shared with processTrade. */
    public BiFunction<UUID, Integer, NekoTradeResult> tradePreview(UUID playerId) {
        return tradePreview(playerId, null);
    }

    public BiFunction<UUID, Integer, NekoTradeResult> tradePreview(UUID playerId, String stage) {
        if (uplinkHatch == null && stage == null) return (group, index) -> checkTrade(playerId, group, index);
        InternalInputSlotAccessor input = new InternalInputSlotAccessor(uplinkHatch, playerId, true);
        InternalOutputSlotAccessor output = new InternalOutputSlotAccessor();
        return (group, index) -> NekoTradeExecutor.INSTANCE.checkPreview(playerId, group, index, input, output, stage);
    }

    /**
     * 执行交易
     * <p>
     * 创建 {@link InternalInputSlotAccessor} 和 {@link InternalOutputSlotAccessor} 适配器，
     * 委托 {@link NekoTradeExecutor#executeTrade} 执行交易。
     *
     * @param playerId   玩家 UUID
     * @param groupId    交易组 UUID
     * @param tradeIndex 交易在组内的索引
     * @return 交易结果（SUCCESS 或对应的失败状态）
     */
    public NekoTradeResult processTrade(UUID playerId, UUID groupId, int tradeIndex) {
        // 机器未成型时不允许交易（防止物品被扣但 onPostTick 不投放）
        if (!mMachine) {
            return NekoTradeResult.fail(NekoTradeResult.Status.NOT_FORMED);
        }
        boolean alreadyPending = hasPendingMeTransfer();
        NekoTradeResult result = NekoTradeExecutor.INSTANCE.executeTrade(
            playerId,
            groupId,
            tradeIndex,
            new InternalInputSlotAccessor(uplinkHatch, playerId),
            new InternalOutputSlotAccessor());
        if (result.isSuccess()) markTradeStateChanged();
        else if (!alreadyPending && hasPendingMeTransfer())
            return NekoTradeResult.fail(result.getStatus(), "ME 交易已暂停，请联系管理员核对这台售货机的库存。");
        return result;
    }

    private int simulateMeRemainder(ItemStack stack) {
        try {
            if (!hasUplink()) return stack.stackSize;
            return uplinkHatch.removeItem(stack.copy(), true, null, tracker -> {});
        } catch (Throwable failure) {
            LOG.warn("[NekoVMV2] ME simulation unavailable", failure);
            return stack.stackSize;
        }
    }

    /**
     * 安全触发 uplink hatch 的缓存刷新，捕获异常避免整机崩溃。
     */
    private void safeSetRefreshCache() {
        if (uplinkHatch == null) return;
        try {
            uplinkHatch.setRefreshCache();
        } catch (Throwable t) {
            LOG.error("[NekoVMV2] safeSetRefreshCache 异常", t);
        }
    }

    /**
     * 查询 uplink 连接的 ME 网络中指定货币的余额
     * <p>
     * 供 GUI 层显示"ME 网络可用货币"使用。当未连接 uplink hatch 时返回 0。
     * <p>
     * 实现方式与 {@link InternalInputSlotAccessor#getMECurrencyAmount} 一致：
     * 通过 {@link NekoCurrencyRegistrar} 将 currencyId 转为猫猫币物品，
     * 再用 uplink 的 {@code removeItem(simulate=true)} 反推 ME 中的可用数量。
     *
     * @param currencyId 货币 ID（如 "neko"、"shimmeringNeko"）
     * @return ME 网络中该货币对应的物品总数量，无 uplink 返回 0
     */
    public int getUplinkCurrencyAmount(String currencyId) {
        if (uplinkHatch == null) return 0;
        ItemStack coinStack = NekoCurrencyRegistrar.getItemStack(currencyId, 1);
        if (coinStack == null) return 0;
        // 模拟提取大数量反推实际可用（详见 InternalInputSlotAccessor.getMECurrencyAmount）
        final int probeSize = 1_000_000_000;
        coinStack.stackSize = probeSize;
        int remain = simulateMeRemainder(coinStack);
        return probeSize - remain;
    }

    /**
     * 从 ME 网络提取指定物品栈（公开接口，供 GUI 导入按钮调用）
     * <p>
     * 与 {@link InternalInputSlotAccessor#extractFromME} 不同，此方法返回剩余数量而非布尔值，
     * 便于 GUI 层知道实际提取的数量。
     *
     * @param stack 要提取的物品栈（stackSize 为请求数量）
     * @return 未满足的剩余数量（0 = 全部提取成功，等于 stackSize = 完全失败）
     */
    public int extractFromUplink(ItemStack stack) {
        return extractFromUplink(stack, null);
    }

    public int extractFromUplink(ItemStack stack, UUID player) {
        if (stack == null || stack.stackSize <= 0) {
            return stack == null ? 0 : stack.stackSize;
        }
        IAEItemStack taken = transferMe(uplinkHatch, stack, MeAction.IMPORT, player);
        return taken == null ? stack.stackSize : stack.stackSize - (int) taken.getStackSize();
    }

    /**
     * 获取 ME 输出模式状态
     * <p>
     * ME 输出模式开启时，新产出的物品通过 uplink 发送到 ME 网络；
     * 关闭时，产出走本地出货槽。
     *
     * @return true 表示 ME 输出模式已开启
     */
    public boolean isMeOutputMode() {
        return meOutputMode;
    }

    /**
     * 设置 ME 输出模式
     * <p>
     * 由 GUI 同步值 setter 调用（服务端）。
     *
     * @param mode true 开启 ME 输出模式，false 关闭
     */
    public void setMeOutputMode(boolean mode) {
        if (mode && pendingMeTransfer != null) return;
        if (this.meOutputMode != mode) {
            this.meOutputMode = mode;
            if (!mode) meTransferQueue.cancelAll();
            else meTransferQueue.enqueueExisting(outputItems.getSlots(), System.currentTimeMillis());
            markMeChanged();
        }
    }

    /**
     * uplink 是否已连接且 ME 网络在线（设备通电+频道分配成功）
     * <p>
     * 供 GUI 判断 ME 模式切换按钮的可见性。
     * 与 VendingMachine 源码一致，使用 {@link MTEVendingUplinkHatch#isActive()}
     * 作为"ME 网络可用"判断标准（要求通电 AND 频道可用，因 hatch 设置了 REQUIRE_CHANNEL）。
     * <p>
     * 注意：{@code uplinkHatch != null} 仅表示结构中放置了 uplink hatch，
     * 不代表 ME 网络已通电或频道已分配。
     *
     * @return true 表示 uplink 已连接且 ME 网络激活（可切换 ME 输出模式）
     */
    public boolean hasUplink() {
        return pendingMeTransfer == null && uplinkHatch != null && uplinkHatch.isActive();
    }

    /**
     * 取回 ME 传输队列首部物品（A01 蓝图 M1 委托 NekoMeTransferQueue.retrieveEarliest）
     *
     * @return true 表示取回成功（队列非空且移除成功）
     */
    public boolean retrieveEarliestMeTransferItem() {
        return meTransferQueue.retrieveEarliest();
    }

    /**
     * 获取 ME 传输队列大小（A01 蓝图 M1 委托 NekoMeTransferQueue.size）
     *
     * @return 队列大小
     */
    public int getMeTransferQueueSize() {
        return meTransferQueue.size();
    }

    /**
     * 序列化 ME 传输队列为字符串（A01 蓝图 M1 委托 NekoMeTransferQueue.serialize，
     * O2-19 脏标记缓存随 collaborator 内聚：GUI 打开期同步轮询命中缓存直接返回）
     *
     * @return 序列化字符串，空队列返回空字符串
     */
    public String serializeMeTransferQueue() {
        return meTransferQueue.serialize();
    }

    /**
     * 将单个物品栈弹入出货槽（加入缓冲队列）
     * <p>
     * 物品加入 outputBuffer 队列，由 onPostTick 逐 tick 投放到 outputItems 的第一个空槽。
     * 仅当 outputItems 完全无空槽时返回原栈作为溢出（调用方可掉落到地面）。
     *
     * @param stack 要弹入的物品栈
     * @return 未入队的剩余物品（仅在 outputItems 完全满时返回），null 表示已入队
     */
    public ItemStack dispenseItemStack(ItemStack stack) {
        if (stack == null || stack.stackSize <= 0) {
            return null;
        }
        int needed = outputStackCount(stack);
        if (getAvailableOutputCapacity() < needed) {
            outputLedger.skipQueuedStacks(needed);
            return stack.copy();
        }
        if (!outputLedger.hasOpenBatch() && needed > 1) startBatch(needed);
        int remaining = stack.stackSize;
        while (remaining > 0) {
            ItemStack part = stack.copy();
            part.stackSize = Math.min(remaining, Math.max(1, Math.min(64, stack.getMaxStackSize())));
            outputBuffer.add(part);
            remaining -= part.stackSize;
        }
        this.newBufferedOutputs = true;
        if (getBaseMetaTileEntity() != null) {
            getBaseMetaTileEntity().markDirty();
        }
        return null;
    }

    /**
     * v1.6.28: 标记批次开始，根据物品总数设置分档延迟
     * <p>
     * 分档规则：
     * <ul>
     * <li>1 个物品：无间隔（立即投放）</li>
     * <li>2 个物品：间隔 0.3-0.5s（6-10 tick 随机）</li>
     * <li>3-4 个物品：间隔 0.1-0.3s（2-6 tick 随机）</li>
     * <li>≥5 个物品：间隔 0.1-0.3s（2-6 tick 随机），每次下落 1-2 个</li>
     * </ul>
     * <p>
     * 由 NekoTradeExecutor.executeTrade（经 InternalOutputSlotAccessor.startBatch）或
     * dispenseItemStacks（GUI 层入口）调用。批次状态在所有物品投放完成后由
     * dispenseItems 自动清理。
     *
     * @param totalCount 本批次物品总数
     */
    public void startBatch(int totalCount) {
        // v1.7.8 A3 防御复位：上一批次若未正常结束（回滚残留/跨批次叠加等），
        // 先清理旧批次状态，避免旧计数污染新批次的分档延迟与结束判定
        if (batchActive) {
            endBatch();
        }
        outputLedger.beginBatch(totalCount);
        this.currentBatchSize = totalCount;
        this.dispensedInBatch = 0;
        this.batchActive = true;
        this.currentBatchDelay = calculateBatchDelay(totalCount);
    }

    /**
     * v1.6.28: 标记批次结束，清理批次状态
     * <p>
     * 由 dispenseItems 在所有物品投放完成后调用，或由 executeTrade 回滚路径调用。
     */
    public void endBatch() {
        outputLedger.endBatch();
        this.batchActive = false;
        this.currentBatchSize = 0;
        this.dispensedInBatch = 0;
        this.currentBatchDelay = 0;
    }

    /**
     * v1.6.28: 根据批次大小计算投放延迟（tick）
     *
     * @param count 物品总数
     * @return 投放间隔（tick）
     */
    private int calculateBatchDelay(int count) {
        if (count <= 1) {
            return 0; // 单物品无间隔
        }
        if (count == 2) {
            // 2 物品：6-10 tick（0.3-0.5s）
            return 6 + batchRandom.nextInt(5);
        }
        // 3+ 物品：2-6 tick（0.1-0.3s）
        return 2 + batchRandom.nextInt(5);
    }

    /**
     * 将物品列表加入输出缓冲队列
     * <p>
     * 复刻 V1 的 dispenseItemStacks：物品先入队，由 onPostTick 逐 tick 投放到 outputItems。
     * 每次投放写入第一个空槽（不合并）。
     *
     * @param itemStacks 要弹入的物品列表
     */
    public void dispenseItemStacks(java.util.List<ItemStack> itemStacks) {
        if (itemStacks == null || itemStacks.isEmpty()) return;
        int count = 0;
        for (ItemStack stack : itemStacks) count += outputStackCount(stack);
        startBatch(count);
        for (ItemStack stack : itemStacks) {
            ItemStack overflow = dispenseItemStack(stack);
            if (overflow != null) dropItemsNearMachine(overflow);
        }
    }

    public static int outputStackCount(ItemStack stack) {
        if (stack == null || stack.stackSize <= 0) return 0;
        int limit = Math.max(1, Math.min(64, stack.getMaxStackSize()));
        return (int) (((long) stack.stackSize + limit - 1) / limit);
    }

    /** Legendary routing is independent of the whole-batch (>16 stacks) rear rule. */
    public ItemStack dispenseItemStack(ItemStack stack, boolean legendary) {
        enqueueRear = legendary;
        try {
            return dispenseItemStack(stack);
        } finally {
            enqueueRear = false;
        }
    }

    /**
     * 逐 tick 投放缓冲队列中的物品到 outputItems
     * <p>
     * 复刻 V1 的 dispenseItems：每次调用最多投放一个物品到第一个空槽，
     * 投放节奏由 getDispensingDelay() 控制（队列越长延迟越短）。
     * <p>
     * 同次就绪的物品一起落入真实输出槽，随后由场景统一开门喷出；
     * 未就绪的抽奖奖励继续留在已付款队列，不提前发放。
     */
    private void dispenseItems() {
        if (!mMachine || outputBuffer.isEmpty()) return;
        // v1.6.28: 获取投放延迟（批次模式下为分档延迟，单物品批次返回 0 表示立即投放）
        int delay = getDispensingDelay();
        if (this.newBufferedOutputs
            || (!this.outputBuffer.isEmpty() && (delay <= 0 || this.ticksSinceOutput % delay == 0))) {
            // Bounded by the sole 100-slot inventory. Stop at delayed paid output or full slots;
            // neither animation nor a failed insertion may consume the remaining queue.
            for (int i = 0; i < OUTPUT_SLOTS && getNextDispensable() != null && getFirstEmptyOutputSlot() != -1; i++)
                dispenseFirstNonNullItem(i == 0);
            this.ticksSinceOutput = 0;
        }
        this.ticksSinceOutput = this.newBufferedOutputs ? 0 : this.ticksSinceOutput + 1;
        this.newBufferedOutputs = false;
        // v1.6.28: 批次结束判断——所有物品投放完成后清理批次状态
        // v1.7.8 A3 加固：追加 outputBuffer.isEmpty() 条件——跨批次叠加或溢出掉落后
        // 计数可能先满而队列仍有物品未投放，须等队列排空才允许结束批次，
        // 防止提前 endBatch 导致后续物品失去分档控制/批次状态错乱
        if (batchActive && outputBuffer.isEmpty()) {
            endBatch();
        }
        if (getBaseMetaTileEntity() != null) {
            getBaseMetaTileEntity().markDirty();
        }
    }

    /**
     * 获取投放延迟（tick）
     * <p>
     * v1.6.28: 批次模式下（batchActive=true）使用分档延迟（由 calculateBatchDelay 设置）；
     * 非批次场景（如 GUI 弹出猫猫币等旧路径）保留原有对数加速逻辑。
     */
    private int getDispensingDelay() {
        // v1.6.28: 批次模式下使用分档延迟
        if (batchActive) {
            return currentBatchDelay;
        }
        // 原有对数加速逻辑（向后兼容，非批次场景如 GUI 弹出猫猫币）
        int baseDelay = 10;
        int queueSize = outputBuffer.size();
        if (queueSize <= 1) return baseDelay;
        double acceleration = Math.log(queueSize);
        if (acceleration < 1) return baseDelay;
        return (int) (baseDelay / acceleration);
    }

    /**
     * 从队列中取出第一个有效物品，投放到第一个空槽
     * <p>
     * v1.6.28: 投放后递增 dispensedInBatch 计数，供 dispenseItems 判断批次是否完成。
     */
    private void dispenseFirstNonNullItem(boolean playSound) {
        ItemStack dispensable = getNextDispensable();
        if (dispensable != null) {
            int targetSlot = getFirstEmptyOutputSlot();
            if (targetSlot != -1) {
                outputIntoSlot(dispensable, targetSlot, playSound);
                this.outputBuffer.poll();
            } else {
                // Already-paid output remains reserved and persistent; never silently discard or re-emit.
                return;
            }
            // v1.6.28: 递增批次已投放计数（无论成功入槽还是溢出掉落）
            if (batchActive) {
                dispensedInBatch++;
            }
        }
    }

    /**
     * 获取队列中第一个有效物品（不弹出）
     */
    private ItemStack getNextDispensable() {
        while (!this.outputBuffer.isEmpty()) {
            ItemStack next = this.outputBuffer.peek();
            if (next != null && next.stackSize > 0) {
                return outputLedger.isReady(next, System.currentTimeMillis()) ? next : null;
            }
            this.outputBuffer.poll();
        }
        return null;
    }

    /**
     * 获取第一个空输出槽索引
     *
     * @return 空槽索引，无空槽返回 -1
     */
    private int getFirstEmptyOutputSlot() {
        for (int i = 0; i < OUTPUT_SLOTS; i++) {
            if (outputItems.getStackInSlot(i) == null) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 获取输出槽的空槽数量
     * <p>
     * 供 GUI 层在投放前判断是否有空间（考虑 outputBuffer 堆积）。
     *
     * @return 空槽数量
     */
    public int getOutputEmptySlotCount() {
        int count = 0;
        for (int i = 0; i < OUTPUT_SLOTS; i++) {
            if (outputItems.getStackInSlot(i) == null) {
                count++;
            }
        }
        return count;
    }

    /**
     * 获取输出缓冲队列的当前大小
     * <p>
     * 供 GUI 层在投放前判断队列是否已堆积过多未投放物品。
     *
     * @return 队列大小
     */
    public int getOutputBufferSize() {
        return this.outputBuffer.size();
    }

    /** 由服务端在机器中心播放，避免操作玩家在客户端重复收听。 */
    public static void playVendingSound(IGregTechTileEntity tile, String sound) {
        if (tile == null) return;
        net.minecraft.world.World world = tile.getWorld();
        if (world == null || world.isRemote) return;
        world.playSoundEffect(tile.getXCoord() + 0.5, tile.getYCoord() + 0.5, tile.getZCoord() + 0.5, sound, 1f, 1f);
    }

    /**
     * 将物品写入指定输出槽
     * <p>
     * 使用 copy() 确保新对象引用，触发 ModularUI 的完整同步链。
     * <p>
     * v1.6.28: ME 输出模式下，投放时创建 MeTransferEntry（从 InternalOutputSlotAccessor.insertItem 移至此处），
     * 使 ME 模式也走 outputBuffer 队列分档投放。
     */
    private void outputIntoSlot(ItemStack stack, int slotIndex, boolean playSound) {
        ItemStack output = stack.copy();
        output.stackSize = stack.stackSize;
        restoringOutput = true;
        try {
            outputItems.setStackInSlot(slotIndex, output);
        } finally {
            restoringOutput = false;
        }
        outputLedger.delivered(stack, slotIndex);
        if (playSound) playVendingSound(getBaseMetaTileEntity(), "gtit:item_drop");
        // v1.6.28: ME 模式下投放时创建 MeTransferEntry（从 insertItem 移至此处）
        // 记录 slotIndex 供粒子定位和 3 秒后清槽注入 ME
        // B2-09：入队点统一守门 MAX_ME_QUEUE_SIZE——交易路径由 hasSpaceFor/getAvailableSlotCount
        // 预检，抽奖出货路径此前无检查（10 连可入队 10+ 条）。超限条目物品已在出货槽
        // （上方先落槽），等价"按本地槽保留"，口径与交易路径一致
        // A01 蓝图 M1：交汇点入队委托 NekoMeTransferQueue.enqueueIfMeMode（模式/容量守门与 copy 语义原样）
        meTransferQueue.enqueueIfMeMode(output, slotIndex);
    }

    /** GUI requests are additionally gated by their existing open-container/session scheduler. */
    public int takeOutputSceneGroup(EntityPlayer player, long dropId, long generation, int mode, int requested) {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        if (player == null || base == null) return 0;
        boolean serverActivePlayer = !player.isDead && player.worldObj != null
            && !player.worldObj.isRemote
            && base.isServerSide()
            && base.isActive()
            && base.getWorld() != null;
        boolean localAccess = serverActivePlayer && player.worldObj == base.getWorld()
            && player.getDistanceSq(base.getXCoord() + .5, base.getYCoord() + .5, base.getZCoord() + .5) <= 64
            && base.isUseableByPlayer(player);
        // The proof is resolved server-side from the exact current remote container and target, never a C2S flag.
        if (!NekoOutputAccess.permits(
            this,
            serverActivePlayer,
            localAccess,
            () -> com.miaokatze.gtit.common.items.terminal.RemoteVendingSession.resolveCurrent(
                player,
                base.getWorld().provider.dimensionId,
                base.getXCoord(),
                base.getYCoord(),
                base.getZCoord())))
            return 0;
        int taken = NekoOutputTake.take(outputLedger, new NekoOutputTake.Slots() {

            public ItemStack get(int slot) {
                return outputItems.getStackInSlot(slot);
            }

            public void set(int slot, ItemStack item) {
                outputItems.setStackInSlot(slot, item);
            }
        }, offered -> {
            int count = offered.stackSize;
            player.inventory.addItemStackToInventory(offered);
            return count - offered.stackSize;
        }, dropId, generation, mode, requested);
        if (taken > 0) {
            player.inventory.markDirty();
            base.markDirty();
        }
        return taken;
    }

    /**
     * 将出货槽的物品填充到玩家背包
     * <p>
     * 复刻 V1/VM 父类 MTEVendingMachine.fillPlayerInventoryWithDispensedItems：
     * 遍历 outputItems，将物品复制到玩家背包；无法放入的物品保留在槽中。
     *
     * @param player 目标玩家
     */
    public void fillPlayerInventoryWithDispensedItems(EntityPlayer player) {
        if (player == null) return;
        for (int i = 0; i < OUTPUT_SLOTS; i++) {
            ItemStack stack = outputItems.getStackInSlot(i);
            if (stack == null) continue;
            ItemStack toAdd = stack.copy();
            boolean fullyAdded = player.inventory.addItemStackToInventory(toAdd);
            outputItems.setStackInSlot(i, toAdd.stackSize <= 0 ? null : toAdd);
            if (!fullyAdded) break;
        }
        if (getBaseMetaTileEntity() != null) {
            getBaseMetaTileEntity().markDirty();
        }
    }

    /**
     * 将物品掉落到机器旁（世界实体）
     * <p>
     * 当输出槽满且队列无法投放时，将物品作为 EntityItem 掉落到机器控制器方块上方，
     * 防止物品永久卡在 outputBuffer 队列中。
     *
     * @param stack 要掉落的物品栈
     */
    private void dropItemsNearMachine(ItemStack stack) {
        if (stack == null || stack.stackSize <= 0) return;
        IGregTechTileEntity baseMetaTileEntity = getBaseMetaTileEntity();
        if (baseMetaTileEntity == null) return;
        // 在控制器方块上方中心位置生成物品实体
        net.minecraft.world.World world = baseMetaTileEntity.getWorld();
        int x = baseMetaTileEntity.getXCoord();
        int y = baseMetaTileEntity.getYCoord() + 1; // 上方一格
        int z = baseMetaTileEntity.getZCoord();
        net.minecraft.entity.item.EntityItem entityItem = new net.minecraft.entity.item.EntityItem(
            world,
            x + 0.5D,
            y + 0.5D,
            z + 0.5D,
            stack.copy());
        // 给一个轻微的向上初速度，模拟"弹出"效果
        entityItem.motionX = (world.rand.nextDouble() - 0.5D) * 0.2D;
        entityItem.motionY = 0.2D;
        entityItem.motionZ = (world.rand.nextDouble() - 0.5D) * 0.2D;
        world.spawnEntityInWorld(entityItem);
    }

    // [GT-compat] ICasingTextureProvider 兼容层（beta1/beta2/beta3/RC1）：GT5U 正式版发布时移除本分支并切换至当时正式的纹理接口
    // 史实：v1.7.18 删除 ICasingTextureProvider（5.09.54.20 专用接口），改用 getTexture() 覆写（5.09.52.594 + 5.09.54.20 通用）。
    // 目标兼容面 = GT5U 四代（源码不含仅高版本写法）：5.09.52.594 / 5.09.54.20 / 5.09.54.133 / 5.09.54.183（本轮基线 = RC-1）；原枚举只写了前两代，现补全。
    // 为何不用仅高版本写法：本类靠 getTexture() 覆写取纹理，该覆写签名（六参 getTexture(igte, side, WEST, -1, true, false) 形态）在 RC-1 有 @Override
    // 校验实证，
    // 余三代按 GT5U 该覆写链四代同源推断（未实测）；ICasingTextureProvider 只存在于 beta-2 一代，绑它即破其余三代；下方 @Override 的 getTexture 实现本身不动。
    // ICasingTextureProvider 在 5.09.54.183 上是否仍不存在：源码已不引用它，故 compileJava 不构成该命题的腿，须 jar 级 javap 或归档源级 grep 才能闭合（本轮未做）；
    // 跨代对照走参考库归档夹 2.9.0 beta-3\ 只读，或参考库新口径 GT5-Unofficial-5.09.54.183 里 git show <tag>:<path>，不切工作树。
    // 判据出处：plan/gtit-rc1-baseline-20260925/evidence/r1-gtit-todo-table.md 与同目录 evidence/r5-survival-legs.md。

    /**
     * 物品栏渲染覆盖
     * <p>
     * 默认实现会调用 getTexture(igte, side, WEST, -1, true, false)，
     * 由于 aActive=true 且 side==facing(WEST)，会返回 ControllerFace.ON（含发光层）。
     * 发光层在物品栏渲染上下文中可能因 OpenGL 状态不匹配导致正面材质不可见。
     * <p>
     * 此覆盖方法直接使用 ControllerFace.OFF（无发光层）渲染正面，FACING_SIDE 渲染其他面，
     * 确保物品栏中正确显示猫猫机正面材质。
     *
     * @param ctx 库存渲染上下文
     * @return true 表示已自定义渲染，跳过默认的 renderNormalInventoryMetaTileEntity
     */
    @Override
    @SideOnly(Side.CLIENT)
    public boolean renderInInventory(ISBRInventoryContext ctx) {
        // 物品栏中正面朝向 WEST（左面），使用非激活正面材质（无发光层）
        ctx.renderNegativeYFacing(FACING_BOTTOM); // DOWN
        ctx.renderPositiveYFacing(FACING_TOP); // UP
        ctx.renderNegativeZFacing(FACING_SIDE); // NORTH
        ctx.renderPositiveZFacing(FACING_SIDE); // SOUTH
        ctx.renderNegativeXFacing(ControllerFace.OFF); // WEST（物品栏中的正面）
        ctx.renderPositiveXFacing(FACING_SIDE); // EAST
        return true;
    }

    // === Tooltip ===

    /**
     * 创建多方块机器的 Tooltip 信息
     * <p>
     * 描述机器类型、功能说明、结构组成和各部件位置。
     */
    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        return new MultiblockTooltipBuilder().beginStructureBlock(5, 4, 2, false)
            .addController(net.minecraft.util.StatCollector.translateToLocal("gtit.machine.vending.front"))
            .addOtherStructurePart(
                BlockRegistrar.nekoVendingCasing.getLocalizedName(),
                net.minecraft.util.StatCollector.translateToLocal("gtit.machine.vending.casing"))
            .addOtherStructurePart(
                net.minecraft.util.StatCollector.translateToLocal("gtit.machine.neko_vending_uplink_hatch"),
                net.minecraft.util.StatCollector.translateToLocal("gtit.machine.vending.slot"))
            .addInfo(GTITUtils.getAddedByLine())
            .toolTipFinisher();
    }

    // === NBT 持久化 ===

    @Override
    public void saveNBTData(NBTTagCompound aNBT) {
        super.saveNBTData(aNBT);
        writePendingMe(aNBT);
        aNBT.setTag("inputItems", inputItems.serializeNBT());
        aNBT.setTag("outputItems", outputItems.serializeNBT());
        aNBT.removeTag("outputBuffer");
        aNBT.removeTag("meTransferQueue");
        // 保存输出缓冲队列
        if (!outputBuffer.isEmpty()) {
            net.minecraft.nbt.NBTTagList bufferList = new net.minecraft.nbt.NBTTagList();
            for (ItemStack stack : outputBuffer) {
                if (stack != null && stack.stackSize > 0) {
                    net.minecraft.nbt.NBTTagCompound tag = new net.minecraft.nbt.NBTTagCompound();
                    stack.writeToNBT(tag);
                    tag.setTag("outputIdentity", outputLedger.pendingTag(stack));
                    bufferList.appendTag(tag);
                }
            }
            aNBT.setTag("outputBuffer", bufferList);
        }
        aNBT.setTag("outputLedger", outputLedger.write());
        aNBT.setTag("outputScene", outputScene.write());
        // 保存 ME 输出模式状态
        aNBT.setBoolean("meOutputMode", meOutputMode);
        // 保存 ME 传输队列（阶段 4，v1.6.23 增加 slotIndex；A01 蓝图 M1 片段委托，键名冻结）
        if (!meTransferQueue.isEmpty()) {
            aNBT.setTag("meTransferQueue", meTransferQueue.writeToNBT());
        }
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        pendingMeTransfer = aNBT.hasKey("pendingMeTransfer", 10)
            ? (NBTTagCompound) aNBT.getCompoundTag("pendingMeTransfer")
                .copy()
            : null;
        restoringOutput = true;
        outputBuffer.clear();
        java.util.List<NBTTagCompound> pendingTokens = new java.util.ArrayList<>();
        try {
            inputItems.deserializeNBT(NekoInventoryMigration.expand(aNBT.getCompoundTag("inputItems"), INPUT_SLOTS));
            outputItems.deserializeNBT(NekoInventoryMigration.expand(aNBT.getCompoundTag("outputItems"), OUTPUT_SLOTS));
            net.minecraft.nbt.NBTTagList bufferList = aNBT.getTagList("outputBuffer", 10);
            for (int i = 0; i < bufferList.tagCount(); i++) {
                NBTTagCompound entry = bufferList.getCompoundTagAt(i);
                ItemStack stack = ItemStack.loadItemStackFromNBT(entry);
                if (stack != null && stack.stackSize > 0) {
                    outputBuffer.add(stack);
                    pendingTokens.add(entry.getCompoundTag("outputIdentity"));
                }
            }
        } finally {
            restoringOutput = false;
        }
        ItemStack[] actual = new ItemStack[OUTPUT_SLOTS];
        for (int i = 0; i < actual.length; i++) actual[i] = outputItems.getStackInSlot(i);
        outputLedger.restore(aNBT.getCompoundTag("outputLedger"), actual, new ArrayList<>(outputBuffer), pendingTokens);
        newBufferedOutputs = !outputBuffer.isEmpty();
        // 加载 ME 输出模式状态
        meOutputMode = pendingMeTransfer == null && aNBT.getBoolean("meOutputMode");
        // 加载 ME 传输队列（阶段 4，v1.6.23 增加 slotIndex 兼容；A01 蓝图 M1 片段委托，旧档默认 -1 保留）
        meTransferQueue.readFromNBT(aNBT.getTagList("meTransferQueue", 10));
        outputScene.restore(aNBT.getCompoundTag("outputScene"));
    }

    // === 材质 ===

    /**
     * 获取机器方块的材质
     * <p>
     * 朝向面（side==facing）根据激活状态选择正面材质：
     * <ul>
     * <li>baseMetaTileEntity==null：返回 ControllerFace.OFF（用于 NEI 渲染等）</li>
     * <li>激活状态：返回 ControllerFace.ON（含发光层）</li>
     * <li>非激活状态：返回 ControllerFace.OFF</li>
     * </ul>
     * 非朝向面返回 FACING_SIDE（外壳材质）。
     *
     * @param aBaseMetaTileEntity 机器所在的 TileEntity
     * @param side                被渲染的面方向
     * @param facing              机器的朝向
     * @param aColorIndex         颜色索引（未使用）
     * @param aActive             是否激活
     * @param aRedstone           红石信号（未使用）
     * @return 对应面的材质数组
     */
    @Override
    public ITexture[] getTexture(IGregTechTileEntity aBaseMetaTileEntity, ForgeDirection side, ForgeDirection facing,
        int aColorIndex, boolean aActive, boolean aRedstone) {
        if (side == facing) {
            if (aBaseMetaTileEntity == null) {
                return ControllerFace.OFF;
            }
            return aActive ? ControllerFace.ON : ControllerFace.OFF;
        }
        return new ITexture[] { gregtech.api.enums.Textures.BlockIcons
            .getCasingTextureForId(BlockRegistrar.nekoVendingCasing.getTextureIndex(0)) };
    }

    // === 覆盖层渲染 ===

    /**
     * 设置猫猫机的覆盖层渲染
     * <p>
     * 在客户端为完整 5x4 正面设置电视画面，保留底边中央控制器自身的材质。
     * 激活时使用 {@link TextureManager#NEKOTV_FULL_OVERLAY_ACTIVE}，
     * 非激活时使用同一画面的静帧 {@link TextureManager#NEKOTV_FULL_OVERLAY}。
     * 所有覆盖层均带发光效果。
     * <p>
     * 实现方式参考 GT5U 的 MTELargeTurbineBase 模式：
     * 自行维护 overlayTickets 列表，每次更新时先清除旧 tickets 再注册新的。
     */
    protected void setTextureOverlay() {
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        if (tile == null || tile.isServerSide()) {
            return;
        }

        // 复刻 V1：尊重用户关闭动画的配置，只有 isActive 且 usingAnimations() 才使用激活态材质
        boolean isActive = tile.isActive() && usingAnimations();
        IIconContainer[] nekoTextures = isActive ? TextureManager.NEKOTV_FULL_OVERLAY_ACTIVE
            : TextureManager.NEKOTV_FULL_OVERLAY;

        // 清除旧的覆盖层 tickets
        clearOverlay();

        // 计算覆盖层位置并设置新的 tickets
        int[] tXYZOffset = new int[3];
        ForgeDirection tDirection = getExtendedFacing().getDirection();
        ExtendedFacing facing = ExtendedFacing.of(tDirection);
        RenderOverlay overlay = RenderOverlay.getOrCreate(tile.getWorld());

        int x = tile.getXCoord();
        short y = tile.getYCoord();
        int z = tile.getZCoord();

        for (int i = 0; i < NEKO_VM_X.length; i++) {
            // 将 ABC 坐标（结构相对坐标）转换为世界坐标偏移
            int[] tABCCoord = new int[] { NEKO_VM_X[i], NEKO_VM_Y[i], 0 };
            facing.getWorldOffset(tABCCoord, tXYZOffset);
            int tX = tXYZOffset[0] + x;
            int tY = tXYZOffset[1] + y;
            int tZ = tXYZOffset[2] + z;

            // 注册覆盖层 ticket，所有覆盖层均带发光效果
            overlayTickets.add(
                overlay.set(
                    x,
                    y,
                    z,
                    tX,
                    tY,
                    tZ,
                    tDirection,
                    TextureFactory.builder()
                        .addIcon(nekoTextures[i])
                        .glow()
                        .build(),
                    0));
        }
    }

    /**
     * 清除所有已注册的覆盖层 tickets
     * <p>
     * 遍历 overlayTickets 列表，对每个 ticket 调用 remove() 移除渲染，
     * 然后清空列表。在覆盖层更新或机器移除时调用。
     */
    private void clearOverlay() {
        for (RenderOverlay.OverlayTicket ticket : overlayTickets) {
            ticket.remove();
        }
        overlayTickets.clear();
    }

    /**
     * 检查 uplink 连接的 ME 网络当前能否接受指定物品栈
     * <p>
     * 使用 {@code appeng.util.Platform.poweredInsert} 的 simulate 模式直接注入网络存储，
     * 同时验证空间与能量。任何异常都按"不能接收"处理，避免 uplink 未就绪或网络不可用时崩溃。
     *
     * @param stack 待检查的物品栈
     * @return true 表示 ME 网络可以接收该物品栈
     */
    private boolean canUplinkAcceptItems(ItemStack stack) {
        if (uplinkHatch == null || stack == null || stack.stackSize <= 0) return false;
        try {
            appeng.api.networking.energy.IEnergySource energy = uplinkHatch.getProxy()
                .getEnergy();
            appeng.api.networking.storage.IStorageGrid storage = uplinkHatch.getProxy()
                .getStorage();
            if (storage == null) return false;
            appeng.api.storage.data.IAEItemStack aeStack = appeng.util.item.AEItemStack.create(stack);
            if (aeStack == null) return false;
            appeng.api.storage.data.IAEItemStack remainder = appeng.util.Platform.poweredInsert(
                energy,
                storage.getItemInventory(),
                aeStack,
                new appeng.api.networking.security.MachineSource(uplinkHatch),
                appeng.api.config.Actionable.SIMULATE);
            return remainder == null || remainder.getStackSize() <= 0;
        } catch (Throwable t) {
            LOG.error("[NekoVMV2] canUplinkAcceptItems 检查失败，按不能接收处理", t);
            return false;
        }
    }

    private enum MeAction {

        OUTPUT("向 ME 出货", true),
        REFUND("退回 ME", true),
        PAYMENT("从 ME 扣款", false),
        IMPORT("从 ME 导入货币", false);

        final String label;
        final boolean insert;

        MeAction(String label, boolean insert) {
            this.label = label;
            this.insert = insert;
        }
    }

    // Use AE's native receipt: remainder on insertion, extracted amount on withdrawal. An ambiguous
    // call leaves no locally claimable stack. Its separate record blocks ME writes until reviewed.
    private IAEItemStack transferMe(MTEVendingUplinkHatch hatch, ItemStack stack, MeAction action, UUID player) {
        if (stack == null || stack.stackSize <= 0) return null;
        IAEItemStack request = AEItemStack.create(stack.copy());
        IAEItemStack unchanged = action.insert ? request : null;
        if (hatch == null || hatch != uplinkHatch || pendingMeTransfer != null) return unchanged;
        boolean dispatched = false;
        try {
            if (!hatch.isActive()) return unchanged;
            var proxy = hatch.getProxy();
            var storage = proxy.getStorage();
            if (storage == null) return unchanged;
            var inventory = storage.getItemInventory();
            var energy = action.insert ? proxy.getEnergy() : null;
            if (inventory == null || (action.insert && energy == null)) return unchanged;
            var source = new MachineSource(hatch);
            dispatched = true;
            IAEItemStack receipt = action.insert
                ? Platform.poweredInsert(energy, inventory, request, source, Actionable.MODULATE)
                : inventory.extractItems(request, Actionable.MODULATE, source);
            if (receipt == null) return null;
            long count = receipt.getStackSize();
            if (count < 0 || count > stack.stackSize || !NekoOutputLedger.same(stack, receipt.getItemStack()))
                throw new IllegalStateException("Invalid ME transfer receipt");
            return receipt;
        } catch (Throwable failure) {
            if (!dispatched) {
                LOG.warn("[NekoVMV2] ME transfer unavailable before dispatch", failure);
                return unchanged;
            }
            NBTTagCompound receipt = new NBTTagCompound();
            receipt.setString(
                "id",
                UUID.randomUUID()
                    .toString());
            receipt.setString("action", action.label);
            if (player != null) receipt.setString("player", player.toString());
            ItemStack identity = stack.copy();
            identity.stackSize = 1; // Vanilla Count is a byte. Store the full quantity separately.
            receipt.setTag("item", identity.writeToNBT(new NBTTagCompound()));
            receipt.setInteger("count", stack.stackSize);
            var base = getBaseMetaTileEntity();
            if (base != null && base.getWorld() != null && base.getWorld().provider != null) {
                receipt.setInteger("dimension", base.getWorld().provider.dimensionId);
                receipt.setInteger("x", base.getXCoord());
                receipt.setInteger("y", base.getYCoord());
                receipt.setInteger("z", base.getZCoord());
            }
            pendingMeTransfer = receipt;
            // OUTPUT is called inside the queue iterator. It removes the ambiguous slot before cancelling the rest.
            meOutputMode = false;
            if (action != MeAction.OUTPUT) meTransferQueue.cancelAll();
            LOG.error("[NekoVMV2] ME transfer needs review: {}", receipt, failure);
            return null;
        }
    }

    public boolean hasPendingMeTransfer() {
        return pendingMeTransfer != null;
    }

    public NBTTagCompound getPendingMeTransfer() {
        return pendingMeTransfer == null ? null : (NBTTagCompound) pendingMeTransfer.copy();
    }

    public boolean acceptMeTransfer(String id) {
        if (pendingMeTransfer == null || !pendingMeTransfer.getString("id")
            .equals(id)) return false;
        pendingMeTransfer = null;
        markMeChanged();
        return true;
    }

    private void markMeChanged() {
        markTradeStateChanged();
        if (getBaseMetaTileEntity() != null) getBaseMetaTileEntity().markDirty();
    }

    private void writePendingMe(NBTTagCompound tag) {
        if (pendingMeTransfer == null) tag.removeTag("pendingMeTransfer");
        else tag.setTag("pendingMeTransfer", getPendingMeTransfer());
    }

    @Override
    public void setItemNBT(NBTTagCompound tag) {
        super.setItemNBT(tag);
        writePendingMe(tag);
    }

    // === 维护检查 ===

    /**
     * 猫猫机不需要维护（无维修工具槽），覆写返回 false。
     * <p>
     * 父类 {@link gregtech.api.metatileentity.implementations.MTEMultiBlockBase} 会在
     * 构造器（第 269 行）和 NBT 加载（第 278、451 行）中调用此方法判断是否需要维护检查；
     * 返回 false 时基类会调用 {@code fixAllIssues()} 自动设置所有维护字段
     * (mWrench/mScrewdriver/mSoftMallet/mHardHammer/mSolderingTool/mCrowbar) 为 true，
     * 使 {@code getRepairStatus()=6=getIdealStatus()}，
     * 从而 {@code hasProblems=false}，waila 不再显示"存在问题"。
     * <p>
     * 同时基类 doTickUpdate 中的维护相关逻辑（如第 658 行早返回、第 1430/1436 行的
     * 随机维护触发）也会因返回 false 而跳过，符合猫猫机无维护机制的设计。
     *
     * @return false 表示本机器不需要维护检查
     */
    @Override
    public boolean shouldCheckMaintenance() {
        return false;
    }

    // === 生命周期回调 ===

    /**
     * 后置 Tick 回调
     * <p>
     * 在客户端且机器成型时更新覆盖层渲染，确保覆盖层与机器状态同步。
     *
     * @param aBaseMetaTileEntity 机器所在的 TileEntity
     * @param aTick               当前 tick 计数
     */
    @Override
    public void onPostTick(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        super.onPostTick(aBaseMetaTileEntity, aTick);
        // 服务端：基类 MTEMultiBlockBase.onPostTick 会按 mMaxProgresstime > 0 设置 active，
        // 但猫猫机没有持续配方进度，必须按结构是否成型 (mMachine) 覆盖 active 状态，
        // 使正面材质/覆盖层与结构状态同步。该值会由 GT 同步到客户端。
        if (aBaseMetaTileEntity.isServerSide()) {
            // 必须先恢复 active 再消费投递动作：super 链（MTEMultiBlockBase#onPostTick 第 631 行）
            // 每 tick 以 mMaxProgresstime>0 重置 active，猫猫机无配方进度恒被置 false，
            // 而弹币/弹物品/填背包回调以 isActive() 为前置守卫；若先 drain 再 setActive，
            // 投递动作执行时读到的 active 恒为 false，整个弹币族会静默提前返回（v1.7.52 修复）。
            aBaseMetaTileEntity.setActive(mMachine);
            // B2-02：消费 GUI C2S 同步值投递的服务端动作（Netty IO 线程 → 主线程，
            // 队列为空时仅一次 volatile 读，开销可忽略；任一台在 tick 的机器都会清空全局队列。
            // ★R100 片 F：队列与消费口迁往同包 VendingServerActions，TE 不再 import gui 包）
            VendingServerActions.drainServerActions();
            // 当 uplink 丢失时重置代理就绪兜底标记，下次连接成功后重新尝试
            if (uplinkHatch == null) {
                uplinkProxyReadyAttempted = false;
            }
            // 逐 tick 投放缓冲队列中的物品
            if (mMachine) {
                dispenseItems();
                // 阶段 4：处理 ME 传输队列，将到期物品注入 ME 网络（A01 蓝图 M1 委托 collaborator.tick）
                meTransferQueue.tick();
                // 复刻 V1/VM 父类（第 595-603 行）：周期性通知 UplinkHatch 刷新 ME 网络缓存，
                // 使连接的 ME 网络中的物品/货币数据保持同步。
                if (uplinkHatch != null && aTick % REFRESH_CACHE_INTERVAL == 0) {
                    safeSetRefreshCache();
                }
            }
            // Structure loss cancels presentation/jobs, not owned output. Never inject while unformed.
            if (!mMachine && !meTransferQueue.isEmpty()) meTransferQueue.cancelAll();
            if (outputScene.tick(aTick)) aBaseMetaTileEntity.markDirty();
            // [GT-compat] AE 代理就绪兜底（beta1/beta2/beta3/RC1）：VM/AE2 修正 onFirstTick 加载顺序后即删除本兜底分支
            // 目标兼容面 = GT5U 四代（源码不含仅高版本写法）：5.09.52.594 / 5.09.54.20 / 5.09.54.133 / 5.09.54.183（本轮基线 = RC-1）；原文案只标
            // beta-1，现补全。
            // 兜底动因：VM uplink hatch 的 onFirstTick 可能因加载顺序未能正确初始化 AE 代理，故检测到已连接但代理未激活时主动触发一次 onReady()。
            // 分层判据——编译期：下方 uplinkHatch.getProxy().onReady() 在 AE2 rv3-beta-1073-GTNH:dev 上是否存活由本轮 compileJava 闭合；
            // 运行期：onFirstTick 顺序在 b2/b3/RC-1 上是否仍错乱只能靠实例冒烟证明 ⇒ 属 OBS，不由本注释冒充结论，故兜底保留、不引入仅高版本写法。
            // 语义钉死：uplinkProxyReadyAttempted 只允许"一次性触发"（成功或抛异常都置位），不得改成每 tick 调用。
            // 判据出处：plan/gtit-rc1-baseline-20260925/evidence/r5-survival-legs.md 与同目录
            // plan-rc1-baseline-apply.md §5（V2/V4 套件）。
            if (uplinkHatch != null && !uplinkProxyReadyAttempted && !uplinkHatch.isActive()) {
                try {
                    uplinkHatch.getProxy()
                        .onReady();
                    uplinkProxyReadyAttempted = true;
                    if (LOG.isDebugEnabled()) {
                        LOG.debug(
                            "[NekoVMV2] 已触发 uplink hatch AE 代理就绪兜底 at ({}, {}, {})",
                            aBaseMetaTileEntity.getXCoord(),
                            aBaseMetaTileEntity.getYCoord(),
                            aBaseMetaTileEntity.getZCoord());
                    }
                } catch (Throwable t) {
                    uplinkProxyReadyAttempted = true;
                    LOG.error("[NekoVMV2] uplink hatch AE 代理就绪兜底调用失败", t);
                }
            }
        }
        // 客户端：复刻 V1 MTEVendingMachine 逻辑
        // 仅在非激活时清除覆盖层，不主动重注册（依赖 onTextureUpdate/onValueUpdate 事件驱动）
        // 修复：原代码每 tick 调用 setTextureOverlay（先 clearOverlay 再注册）导致闪烁
        if (aBaseMetaTileEntity.isClientSide()) {
            if (!aBaseMetaTileEntity.isActive()) {
                clearOverlay();
            }
            return;
        }
    }

    /**
     * 同步 mMachine 状态到客户端
     * <p>
     * 复刻 GT5U MTEAirFilterBase 的模式。基类默认不同步 mMachine，
     * 导致客户端无法及时获知结构成型状态，覆盖层渲染与实际状态脱节。
     *
     * @return mMachine 状态编码为 byte（1=成型，0=未成型）
     */
    @Override
    public byte getUpdateData() {
        return (byte) (mMachine ? 1 : 0);
    }

    /**
     * 客户端值更新回调
     * <p>
     * 当服务器发送状态更新（如激活状态变化）时，客户端刷新覆盖层渲染。
     *
     * @param aValue 更新数据字节
     */
    @Override
    public void onValueUpdate(byte aValue) {
        super.onValueUpdate(aValue);
        // 从更新数据提取 mMachine 状态（复刻 MTEAirFilterBase 模式）
        // 修复：原代码直接读取 mMachine 字段，但该字段未由 getUpdateData 同步，
        // 客户端 mMachine 为旧值，导致覆盖层与实际结构状态脱节
        mMachine = (aValue & 0x1) != 0;
        if (getBaseMetaTileEntity() != null && getBaseMetaTileEntity().isClientSide()) {
            if (mMachine) {
                setTextureOverlay();
            } else {
                clearOverlay();
            }
        }
    }

    /**
     * 方块更新回调
     * <p>
     * 复刻 V1 MTEVendingMachine 和 GT5U MTEAirFilterBase 的模式。
     * GT5U 的 handleBlockUpdateClient 会调用此方法，覆盖后让方块更新机制
     * 驱动覆盖层刷新，避免依赖 onPostTick 每 tick 重注册。
     */
    @Override
    public void onTextureUpdate() {
        setTextureOverlay();
    }

    /**
     * 首次 Tick 回调
     * <p>
     * 复刻 V1 父类 MTEVendingMachine.java 第 706-712 行。
     * 客户端首次 tick 时同步朝向并初始化覆盖层。
     * <p>
     * 修复：原 V2 未覆盖 onFirstTick，存档加载后客户端朝向可能过时导致覆盖层位置错乱。
     *
     * @param aBaseMetaTileEntity 机器所在的 TileEntity
     */
    @Override
    public void onFirstTick(IGregTechTileEntity aBaseMetaTileEntity) {
        super.onFirstTick(aBaseMetaTileEntity);
        // 复刻 V1 MTEVendingMachine：客户端首次 tick 时同步朝向并无条件初始化覆盖层
        // 修复：原代码有 if (mMachine) 条件，区块重载时 mMachine=false 会跳过覆盖层设置，
        // 导致覆盖层"时有时无"。V1 和 MTEAirFilterBase 均为无条件调用。
        // setTextureOverlay 内部会通过 tile.isActive() 判断使用激活态还是非激活态材质。
        if (aBaseMetaTileEntity.isClientSide()) {
            StructureLibAPI.queryAlignment((IAlignmentProvider) aBaseMetaTileEntity);
            setTextureOverlay();
        }
    }

    /**
     * 是否启用动画
     * <p>
     * 复刻 V1 MTEVendingMachine.java 第 164-167 行。
     * 基类 MTEEnhancedMultiBlockBase 未提供此方法，此处返回 true 表示默认启用动画。
     * 用于 setTextureOverlay 中决定是否使用激活态材质。
     *
     * @return true 表示启用动画（使用激活态材质）
     */
    public boolean usingAnimations() {
        return true;
    }

    /**
     * 设置朝向回调
     * <p>
     * 朝向变化时重新设置覆盖层，确保覆盖层位置与新朝向同步。
     * <p>
     * 注意：V2 继承自 MTEEnhancedMultiBlockBase，其 setExtendedFacing 默认实现（第 85-107 行）
     * 不会调用 setFrontFacing，因此不会触发 onFacingChange 递归。
     * V1 父类 MTEVendingMachine 继承自 MTEMultiBlockBase（无 onFacingChange），可以直接调用
     * setFrontFacing，但 V2 不能照搬，否则会导致 setExtendedFacing → setFrontFacing →
     * onFacingChange → toolSetDirection → setExtendedFacing 无限递归（StackOverflowError）。
     * 正确做法是调用 super.setExtendedFacing 让基类处理朝向，再刷新覆盖层。
     *
     * @param alignment 新的朝向
     */
    @Override
    public void setExtendedFacing(ExtendedFacing alignment) {
        super.setExtendedFacing(alignment);
        setTextureOverlay();
    }

    /**
     * 机器移除回调
     * <p>
     * 在客户端移除机器时清除覆盖层，避免残留渲染。
     */
    @Override
    public void onRemoval() {
        super.onRemoval();
        // 客户端移除时清除覆盖层
        if (getBaseMetaTileEntity() != null && getBaseMetaTileEntity().isClientSide()) {
            clearOverlay();
        } else if (getBaseMetaTileEntity() != null && !getBaseMetaTileEntity().isClientSide()) {
            // Also covers old detached ME entries if destruction happens before a formed-machine tick.
            meTransferQueue.preserveDetached();
            // B2-08：服务端拆机时把仍在掉落动画窗口内（outputBuffer 排队中）的已付款产物
            // 逐件掉落在机器位置，避免随 MTE 消失（NBT 路径不受影响——区块卸载走 saveNBTData）
            ItemStack pending;
            while ((pending = outputBuffer.poll()) != null) {
                try {
                    dropItemsNearMachine(pending);
                } catch (Throwable t) {
                    LOG.error("[NekoVMV2] 拆机掉落排队产物失败", t);
                }
            }
        }
    }

    // === GUI ===

    /**
     * 获取机器的 GUI 实例
     * <p>
     * ★R100 片 F（架构解耦）：经同包 {@link VendingGuiBridge} 委托到双端注册的工厂
     * （{@code CommonProxy#init} 注册 {@code NekoVMGuiV2::new}），本类不再静态 import
     * {@code gui.vm} 包；由 GT5U 的 buildUI (final 方法) 调用——MUI2 双端构建面板树，
     * 服务端亦触达（v1.8.56 修正：v1.8.45~55 仅客户端注册致专用服右键不开屏）。
     *
     * @return NekoVMGuiV2 实例（双端各建一份）
     */
    @Override
    protected gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui<?> getGui() {
        return VendingGuiBridge.create(this);
    }

    // === 输入/输出槽适配器 ===

    /**
     * 创建输入槽访问器（v1.7.6 公开入口）
     * <p>
     * 供抽奖扣费分流（{@link com.miaokatze.gtit.lottery.LotteryManager}）等外部系统
     * 以「副本校验 → 写回」的原子模式消耗本机输入槽物品；
     * 访问器携带当前 uplinkHatch 引用（可为 null，此时无 ME 能力）。
     *
     * @return 输入槽访问器（永不为 null）
     */
    public NekoTradeExecutor.InputSlotAccessor createInputSlotAccessor() {
        return createInputSlotAccessor(null);
    }

    /** Attribute any ME transfer requiring reconciliation to the player who requested the draw. */
    public NekoTradeExecutor.InputSlotAccessor createInputSlotAccessor(UUID player) {
        return new InternalInputSlotAccessor(uplinkHatch, player);
    }

    /** Pin the offering hatch for the trade. A replacement cannot receive a previous hatch's refund. */
    private class InternalInputSlotAccessor implements NekoTradeExecutor.InputSlotAccessor {

        /** 连接的 uplink hatch，为 null 时所有 ME 方法返回默认值（无 ME 能力） */
        private final MTEVendingUplinkHatch uplinkHatch;
        private final UUID player;
        private final boolean preview;
        private NekoMeTradeStock previewStock;

        InternalInputSlotAccessor(MTEVendingUplinkHatch uplinkHatch, UUID player) {
            this(uplinkHatch, player, false);
        }

        InternalInputSlotAccessor(MTEVendingUplinkHatch uplinkHatch, UUID player, boolean preview) {
            this.player = player;
            this.uplinkHatch = uplinkHatch;
            this.preview = preview;
        }

        @Override
        public ItemStack[] getCopyOfInputs() {
            ItemStack[] inputs = new ItemStack[INPUT_SLOTS];
            for (int i = 0; i < INPUT_SLOTS; i++) {
                ItemStack stack = inputItems.getStackInSlot(i);
                inputs[i] = stack == null ? null : stack.copy();
            }
            return inputs;
        }

        @Override
        public void setInputs(ItemStack[] inputs) {
            for (int i = 0; i < INPUT_SLOTS && i < inputs.length; i++) {
                inputItems.setStackInSlot(i, inputs[i]);
            }
        }

        @Override
        public ItemStack probeExactMEItem(ItemStack price) {
            if (preview || uplinkHatch != MTENekoVendingMachineV2.this.uplinkHatch || !hasUplink()) return null;
            try {
                IMEMonitor<IAEItemStack> inventory = uplinkHatch.getProxy()
                    .getStorage()
                    .getItemInventory();
                return NekoMeTradeStock.exact(inventory, price, new MachineSource(uplinkHatch));
            } catch (Throwable t) {
                LOG.error("[NekoVMV2] Unable to probe exact ME item", t);
                return null;
            }
        }

        @Override
        public List<ItemStack> getMEItems(List<NekoBigItemStack> required, boolean strict) {
            if (uplinkHatch != MTENekoVendingMachineV2.this.uplinkHatch || !hasUplink())
                return java.util.Collections.emptyList();
            try {
                IMEMonitor<IAEItemStack> inventory = uplinkHatch.getProxy()
                    .getStorage()
                    .getItemInventory();
                MachineSource source = new MachineSource(uplinkHatch);
                if (!preview) return NekoMeTradeStock.live(inventory, required, strict, source);
                if (previewStock == null || !previewStock.belongsTo(inventory))
                    previewStock = new NekoMeTradeStock(inventory);
                return previewStock.preview(required, strict, source);
            } catch (Throwable t) {
                LOG.error("[NekoVMV2] Unable to read exact ME inventory", t);
                return java.util.Collections.emptyList();
            }
        }

        @Override
        public ItemStack extractExactFromME(ItemStack stack) {
            IAEItemStack taken = transferMe(uplinkHatch, stack, MeAction.PAYMENT, player);
            if (taken == null || taken.getStackSize() == 0) return null;
            ItemStack confirmed = stack.copy();
            confirmed.stackSize = (int) taken.getStackSize();
            return confirmed;
        }

        @Override
        public void refundME(ItemStack stack) {
            IAEItemStack remainder = transferMe(uplinkHatch, stack, MeAction.REFUND, player);
            if (remainder == null || remainder.getStackSize() == 0) return;
            ItemStack pending = stack.copy();
            pending.stackSize = (int) remainder.getStackSize();
            for (ItemStack part : new com.miaokatze.gtit.trade.v2.NekoBigItemStack(pending).getCombinedStacks())
                outputBuffer.add(part);
            newBufferedOutputs = true;
            if (getBaseMetaTileEntity() != null) getBaseMetaTileEntity().markDirty();
        }

        @Override
        public boolean canExtractFromME(ItemStack stack) {
            if (uplinkHatch == null || stack == null || stack.stackSize <= 0) return false;
            return uplinkHatch == MTENekoVendingMachineV2.this.uplinkHatch && simulateMeRemainder(stack) == 0;
        }

        @Override
        public boolean extractFromME(ItemStack stack) {
            if (uplinkHatch == null || stack == null || stack.stackSize <= 0) return false;
            ItemStack taken = extractExactFromME(stack);
            if (taken == null) return false;
            if (taken.stackSize == stack.stackSize) return true;
            refundME(taken);
            return false;
        }

        @Override
        public int getMECurrencyAmount(String currencyId) {
            return uplinkHatch == MTENekoVendingMachineV2.this.uplinkHatch ? getUplinkCurrencyAmount(currencyId) : 0;
        }

        @Override
        public boolean tryDeductMECurrency(String currencyId, int amount) {
            if (uplinkHatch == null || amount <= 0) return false;
            ItemStack coinStack = NekoCurrencyRegistrar.getItemStack(currencyId, amount);
            if (coinStack == null) return false;
            return extractFromME(coinStack);
        }
    }

    /**
     * 内置输出槽访问器
     * <p>
     * 实现 {@link NekoTradeExecutor.OutputSlotAccessor} 接口，
     * 直接操作本机器的 {@link #outputItems}。
     * <p>
     * V2 完整版：hasSpaceFor 仅检查空槽（不合并），insertItem 加入缓冲队列，
     * 由 onPostTick 逐 tick 投放。
     * <p>
     * v1.6.28 改造：ME 模式和本地模式统一走 outputBuffer 队列分档投放。
     * ME 模式的 MeTransferEntry 在 outputIntoSlot 时创建（不再在 insertItem 中直接写入槽位）。
     * rollback 统一从 outputBuffer 尾部移除。
     */
    private class InternalOutputSlotAccessor implements NekoTradeExecutor.OutputSlotAccessor {

        @Override
        public boolean hasSpaceFor(ItemStack stack) {
            if (stack == null) return true;
            // v1.6.28: ME 模式和本地模式统一走 outputBuffer 队列，空间检查逻辑一致
            if (meOutputMode) {
                // ME 模式额外检查传输队列容量（MeTransferEntry 在投放时创建；M1 起委托 isFull）
                if (meTransferQueue.isFull()) return false;
            }
            int available = getAvailableOutputCapacity();
            return available > 0;
        }

        /**
         * v1.7.8 A2：返回当前可用输出槽数，供 checkTrade 在扣款前预检输出空间
         * <p>
         * 口径与 {@link #hasSpaceFor} 一致：空槽数扣除 outputBuffer 队列占位（防超卖）；
         * ME 输出模式传输队列满时视为无可用空间。
         */
        @Override
        public int getAvailableSlotCount() {
            if (meOutputMode && meTransferQueue.isFull()) {
                return 0;
            }
            return getAvailableOutputCapacity();
        }

        @Override
        public void insertItem(ItemStack stack) {
            if (stack == null) return;
            // v1.6.28: ME 模式和本地模式统一走 outputBuffer 队列分档投放
            // ME 模式的 MeTransferEntry 在 dispenseFirstNonNullItem → outputIntoSlot 时创建
            outputBuffer.add(stack.copy());
            newBufferedOutputs = true;
            if (getBaseMetaTileEntity() != null) {
                getBaseMetaTileEntity().markDirty();
            }
        }

        @Override
        public void rollback(int count) {
            // v1.6.28: ME 模式和本地模式都走 outputBuffer，统一从队列尾部移除
            // outputBuffer 是 ConcurrentLinkedQueue，无 removeLast，用迭代移除最后一个
            for (int i = 0; i < count && !outputBuffer.isEmpty(); i++) {
                java.util.Iterator<ItemStack> it = outputBuffer.iterator();
                ItemStack last = null;
                while (it.hasNext()) {
                    last = it.next();
                }
                if (last != null) {
                    it = outputBuffer.iterator();
                    while (it.hasNext()) {
                        if (it.next() == last) {
                            it.remove();
                            outputLedger.cancel(last);
                            markTradeStateChanged();
                            break;
                        }
                    }
                }
            }
            if (getBaseMetaTileEntity() != null) {
                getBaseMetaTileEntity().markDirty();
            }
        }

        // v1.6.28: 批次标记接口实现，委托给外部类的方法控制下落时序分档

        @Override
        public void startBatch(int count) {
            MTENekoVendingMachineV2.this.startBatch(count);
        }

        @Override
        public void endBatch() {
            MTENekoVendingMachineV2.this.endBatch();
        }
    }

    // === GT5U 基础接口重写 ===

    /**
     * 获取物品栏总大小（输入槽 + 输出槽）
     * <p>
     * 重写以暴露内置的 inputItems 和 outputItems，使 GT5U 的物品栏操作（如玩家取物、
     * 自动抽出）能正确识别所有槽位。复刻 V1 MTEVendingMachine.java 的实现。
     */
    @Override
    public int getSizeInventory() {
        return INPUT_SLOTS + OUTPUT_SLOTS;
    }

    /**
     * 获取指定槽位的物品栈
     * <p>
     * 索引 0..7 保留原输入，8..107 保留原输出；扩容输入追加到 108..131。
     * 复刻 V1 MTEVendingMachine.java 的实现。
     */
    @Override
    public ItemStack getStackInSlot(int index) {
        int input = NekoInventoryMigration.inputIndex(index);
        if (input >= 0) return inputItems.getStackInSlot(input);
        int output = NekoInventoryMigration.outputIndex(index);
        return output >= 0 ? outputItems.getStackInSlot(output) : null;
    }

    /**
     * 检查槽位是否有效
     * <p>
     * 所有输入槽和输出槽均为有效槽位。复刻 V1 MTEVendingMachine.java 的实现。
     */
    @Override
    public boolean isValidSlot(int aIndex) {
        return aIndex >= 0 && aIndex < INPUT_SLOTS + OUTPUT_SLOTS;
    }

    /**
     * 是否允许在指定槽位掉落物品
     * <p>
     * 所有槽位均允许掉落物品（玩家破坏机器时）。复刻 V1 MTEVendingMachine.java 的实现。
     */
    @Override
    public boolean shouldDropItemAt(int index) {
        return true;
    }

    /**
     * 设置指定槽位的物品内容
     * <p>
     * 根据索引路由到 inputItems 或 outputItems，并在设置后调用 markDirty
     * 确保数据变更被持久化。复刻 V1 MTEVendingMachine.java 的实现。
     */
    @Override
    public void setInventorySlotContents(int aIndex, ItemStack aStack) {
        int input = NekoInventoryMigration.inputIndex(aIndex);
        int output = NekoInventoryMigration.outputIndex(aIndex);
        if (input >= 0) inputItems.setStackInSlot(input, aStack);
        else if (output >= 0) outputItems.setStackInSlot(output, aStack);
        if (getBaseMetaTileEntity() != null) {
            getBaseMetaTileEntity().markDirty();
        }
    }
}
