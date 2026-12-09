// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Items;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.UpOrDown;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable.Result;
import com.cleanroommc.modularui.screen.ModularContainer;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.widget.scroll.ScrollArea;
import com.cleanroommc.modularui.widget.scroll.VerticalScrollData;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.miaokatze.gtit.client.gui.utility.GtitUiSkin;
import com.miaokatze.gtit.common.items.infinitycell.IInfinityCellItem;
import com.miaokatze.gtit.common.items.infinitycell.InfinityCellConstants;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.Kind;
import com.miaokatze.gtit.common.items.pocket.channel.PocketChannelDriver;
import com.miaokatze.gtit.common.items.pocket.channel.PocketChannelSessions;
import com.miaokatze.gtit.common.items.pocket.distill.EssenceGate;
import com.miaokatze.gtit.common.items.pocket.distill.PocketDistillDriver;
import com.miaokatze.gtit.common.items.pocket.mage.CoinGate;
import com.miaokatze.gtit.common.items.pocket.mage.CoinHolder;
import com.miaokatze.gtit.common.items.pocket.mage.CrystalGate;
import com.miaokatze.gtit.common.items.pocket.mage.CrystalSink;
import com.miaokatze.gtit.common.items.pocket.mage.PocketCoinChargeDriver;
import com.miaokatze.gtit.common.items.pocket.mage.PocketCrystalDriver;
import com.miaokatze.gtit.common.items.pocket.mage.PocketEssenceTransmuteDriver;
import com.miaokatze.gtit.common.items.pocket.mage.PocketWandChargeDriver;
import com.miaokatze.gtit.common.items.pocket.mage.WandVisGate;
import com.miaokatze.gtit.common.items.pocket.magnet.PocketMagnetClaims;
import com.miaokatze.gtit.common.items.pocket.magnet.PocketMagnetDriver;
import com.miaokatze.gtit.common.machine.neko.NekoMusicEventHandler;
import com.miaokatze.gtit.common.machine.v2.VendingServerActions;
import com.miaokatze.gtit.crossmod.taum.TaumAspectAmounts;
import com.miaokatze.gtit.crossmod.taum.TaumBridgeApi;
import com.miaokatze.gtit.crossmod.taum.TaumCompat;
import com.miaokatze.gtit.crossmod.taum.TaumDistillRules;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.gui.pocket.NekoEssenceGhostCell;
import com.miaokatze.gtit.gui.pocket.NekoMagnetGhostCell;
import com.miaokatze.gtit.gui.pocket.NekoPocketBottomBand;
import com.miaokatze.gtit.gui.pocket.NekoPocketContainer;
import com.miaokatze.gtit.gui.pocket.NekoPocketEssenceColumn;
import com.miaokatze.gtit.gui.pocket.NekoPocketFluidSlot;
import com.miaokatze.gtit.gui.pocket.NekoPocketLeftColumn;
import com.miaokatze.gtit.gui.pocket.NekoPocketPanel;
import com.miaokatze.gtit.gui.pocket.NekoPocketStorageColumn;
import com.miaokatze.gtit.gui.pocket.PocketConfigPanel;
import com.miaokatze.gtit.gui.pocket.PocketGhostRequest;
import com.miaokatze.gtit.gui.pocket.PocketGuiTextureContract;
import com.miaokatze.gtit.gui.pocket.PocketSlots;
import com.miaokatze.gtit.testutil.SimpleAssert;
import com.miaokatze.gtit.testutil.TestRunner;
import com.mojang.authlib.GameProfile;

import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.ISaveProvider;
import appeng.api.storage.StorageChannel;

final class PocketSourceAuditSupport {

    private PocketSourceAuditSupport() {}

    /**
     * 数 pocket 两个源码目录下匹配某正则的<b>行</b>数（注释行除外）。
     *
     * @param skipComments true = 跳过 {@code //} 与 javadoc 续行（历史叙述里出现"150/20"是合法的）
     * @return 命中行数；{@code -1} = 找不到仓库根（在别的目录跑测试）⇒ 调用方必须打 NOTE，不得当 0 用
     */
    /**
     * ★R96 S9b：{@code countPocketSourceLinesMatching} 的字面量版（★不正则转义，避免把 {@code (} 写漏）。
     * 与它同一条扫描面（common/items/pocket + gui/pocket 两目录、跳过注释行），返回 -1 = 读不到树（★不是 0）。
     */
    static int countPocketSourceCodeLines(String literal) {
        final java.nio.file.Path root = repoRootOrNull();
        if (root == null) {
            return -1;
        }
        int hits = 0;
        for (String relative : new String[] { "src/main/java/com/miaokatze/gtit/common/items/pocket",
            "src/main/java/com/miaokatze/gtit/gui/pocket" }) {
            final java.nio.file.Path base = root.resolve(relative);
            if (!java.nio.file.Files.isDirectory(base)) {
                return -1;
            }
            try (java.util.stream.Stream<java.nio.file.Path> walk = java.nio.file.Files.walk(base)) {
                final java.util.Iterator<java.nio.file.Path> it = walk.iterator();
                while (it.hasNext()) {
                    final java.nio.file.Path file = it.next();
                    if (!file.getFileName()
                        .toString()
                        .endsWith(".java")) {
                        continue;
                    }
                    for (String line : java.nio.file.Files
                        .readAllLines(file, java.nio.charset.StandardCharsets.UTF_8)) {
                        if (!isCommentLine(line) && line.contains(literal)) {
                            hits++;
                        }
                    }
                }
            } catch (java.io.IOException e) {
                return -1;
            }
        }
        return hits;
    }

    static int countPocketSourceLinesMatching(String regex, boolean skipComments) {
        final java.nio.file.Path root = repoRootOrNull();
        if (root == null) {
            return -1;
        }
        final java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(regex);
        int hits = 0;
        for (String relative : new String[] { "src/main/java/com/miaokatze/gtit/common/items/pocket",
            "src/main/java/com/miaokatze/gtit/gui/pocket" }) {
            final java.nio.file.Path base = root.resolve(relative);
            if (!java.nio.file.Files.isDirectory(base)) {
                return -1;
            }
            try (java.util.stream.Stream<java.nio.file.Path> walk = java.nio.file.Files.walk(base)) {
                final java.util.Iterator<java.nio.file.Path> it = walk.iterator();
                while (it.hasNext()) {
                    final java.nio.file.Path file = it.next();
                    final String name = file.getFileName()
                        .toString();
                    if (!name.endsWith(".java")) {
                        continue;
                    }
                    for (String line : java.nio.file.Files
                        .readAllLines(file, java.nio.charset.StandardCharsets.UTF_8)) {
                        final String trimmed = line.trim();
                        if (skipComments
                            && (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*"))) {
                            continue;
                        }
                        if (pattern.matcher(line)
                            .find()) {
                            hits++;
                        }
                    }
                }
            } catch (java.io.IOException ioFailure) {
                return -1;
            }
        }
        return hits;
    }

    /** 从当前工作目录逐级上溯找仓库根（认 {@code settings.gradle.kts} 或 {@code build.gradle.kts}）。 */
    static java.nio.file.Path repoRootOrNull() {
        java.nio.file.Path dir = java.nio.file.Paths.get("")
            .toAbsolutePath();
        for (int up = 0; up < 8 && dir != null; up++) {
            if (java.nio.file.Files.exists(dir.resolve("settings.gradle.kts"))
                || java.nio.file.Files.exists(dir.resolve("build.gradle.kts"))) {
                return dir;
            }
            dir = dir.getParent();
        }
        return null;
    }

    /** Code-only token spelling: formatter whitespace, comments and literal text cannot satisfy a call guard. */
    static String compactCodeTokens(java.util.List<String> lines) {
        final java.util.regex.Matcher tokens = java.util.regex.Pattern
            .compile("(?s)(/\\*.*?\\*/|//[^\\n]*|\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*')|(\\s+)|(.)")
            .matcher(String.join("\n", lines));
        final StringBuilder code = new StringBuilder();
        while (tokens.find()) {
            if (tokens.group(3) != null) code.append(tokens.group(3));
        }
        return code.toString();
    }

    /**
     * 整份源码是否命中给定正则（★先把行拼回一段文本：spotless 会把一条语句折成几行，
     * 逐行匹配会把判据打成假阴，与 {@code verify-pocket.sh} 里 {@code [[:space:]]*\(} 型宽松匹配同一条理由）。
     */
    static boolean textMatches(java.util.List<String> lines, String regex) {
        final StringBuilder builder = new StringBuilder();
        for (String line : lines) {
            builder.append(line)
                .append('\n');
        }
        return java.util.regex.Pattern.compile(regex)
            .matcher(builder)
            .find();
    }

    /** 读 gui/pocket 下一个文件的源码行；读不到返回 {@code null}（调用方必须按【未验】处理）。 */
    static java.util.List<String> guiPocketSource(String fileName) {
        return sourceLinesOrNull("src/main/java/com/miaokatze/gtit/gui/pocket/" + fileName);
    }

    /** ★R91-C 共用：三组格件文件名（一条判据在三份源码上各跑一遍，★不三份复制粘贴判据文本）。 */
    static String[] ghostWidgetFiles() {
        return new String[] { "NekoFilterSlot.java", "NekoPocketFluidSlot.java", "NekoEssenceGhostCell.java" };
    }

    /** lang 文件里某键的整行（找不到给空串 ⇒ 调用方的 contains 断言自然红，不 NPE）。 */
    static String langLineOrEmpty(java.util.List<String> lines, String keyWithEq) {
        for (String line : lines) {
            if (line.startsWith(keyWithEq)) {
                return line;
            }
        }
        return "";
    }

    /** 读仓内某个源码文件的行；找不到仓库根或读失败返回 {@code null}（调用方必须打 NOTE，不得当空用）。 */
    static java.util.List<String> sourceLinesOrNull(String relativePath) {
        final java.nio.file.Path root = repoRootOrNull();
        if (root == null) {
            return null;
        }
        final java.nio.file.Path file = root.resolve(relativePath);
        if (!java.nio.file.Files.isReadable(file)) {
            return null;
        }
        try {
            return java.nio.file.Files.readAllLines(file, java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException ignored) {
            return null;
        }
    }

    /** 某一行的代码正文（★不是注释）里是否含给定片段。 */
    static boolean isCommentLine(String line) {
        final String trimmed = line.trim();
        return trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*");
    }

    /** 第一个包含 {@code needle} 的代码行的下标；找不到返回 -1。 */
    static int methodStart(java.util.List<String> lines, String needle) {
        for (int i = 0; i < lines.size(); i++) {
            if (!isCommentLine(lines.get(i)) && lines.get(i)
                .contains(needle)) {
                return i;
            }
        }
        return -1;
    }

    /** 区间内（★注释行不算）第一个包含 {@code needle} 的代码行下标；找不到返回 -1（行序断言用）。 */
    static int firstCodeLineWith(java.util.List<String> lines, int from, int to, String needle) {
        for (int i = Math.max(0, from); i < Math.min(lines.size(), to); i++) {
            if (!isCommentLine(lines.get(i)) && lines.get(i)
                .contains(needle)) {
                return i;
            }
        }
        return -1;
    }

    /** 区间内（★注释行不算）是否有代码行含给定片段。 */
    static boolean regionContainsCode(java.util.List<String> lines, int from, int to, String needle) {
        for (int i = Math.max(0, from); i < Math.min(lines.size(), to); i++) {
            if (!isCommentLine(lines.get(i)) && lines.get(i)
                .contains(needle)) {
                return true;
            }
        }
        return false;
    }

    /**
     * ★R91-B：从 {@code from}（签名行）起第一个<b>类方法级闭括号</b> = 方法体的结束行。
     * <p>
     * 判据是字面 {@code "    }"}（4 空格缩进 + 单独一个花括号）——本仓四个被机检锚定的执行体
     * （Panel / ServerHandler 的 {@code perform*}）都是 4 空格缩进的类成员，方法体内的嵌套块
     * 一律更深（≥ 8 空格）⇒ 不会误判在中间。★与 {@code verify-pocket.sh} 里 {@code mbody} 的 awk
     * range 是同一条形状（两处同判据，改缩进风格时两边一起红，不会一边假绿）。
     */
    static int methodEnd(java.util.List<String> lines, int from) {
        for (int i = Math.max(0, from) + 1; i < lines.size(); i++) {
            if (lines.get(i)
                .equals("    }")) {
                return i;
            }
        }
        return lines.size();
    }

    /** ★R91-B：区间内的<b>代码位</b>命中数（剥注释；"符号必须为 0"那一半的读数）。 */
    static int countRegionCode(java.util.List<String> lines, int from, int to, String needle) {
        int hits = 0;
        for (int i = Math.max(0, from); i < Math.min(lines.size(), to); i++) {
            if (!isCommentLine(lines.get(i)) && lines.get(i)
                .contains(needle)) {
                hits++;
            }
        }
        return hits;
    }

    /**
     * ★R91-B：整棵 {@code src/main/java} 的<b>代码位</b>正则命中数（剥注释行），读不到源 ⇒ {@code -1}
     * （调用方按"未验"处理，不算通过——与 {@link #countPocketSourceLinesMatching} 同一口径）。
     * 用于钉"自造瓶口全仓归零"：那种符号一旦改名/挪包就扫不到，所以同一段里必配一条正控读数。
     */
    static int countMainJavaCodeLinesMatching(String regex) {
        final java.nio.file.Path root = repoRootOrNull();
        if (root == null) {
            return -1;
        }
        final java.nio.file.Path base = root.resolve("src/main/java");
        if (!java.nio.file.Files.isDirectory(base)) {
            return -1;
        }
        final java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(regex);
        int hits = 0;
        try (java.util.stream.Stream<java.nio.file.Path> walk = java.nio.file.Files.walk(base)) {
            final java.util.Iterator<java.nio.file.Path> it = walk.iterator();
            while (it.hasNext()) {
                final java.nio.file.Path file = it.next();
                if (!file.getFileName()
                    .toString()
                    .endsWith(".java")) {
                    continue;
                }
                for (String line : java.nio.file.Files.readAllLines(file, java.nio.charset.StandardCharsets.UTF_8)) {
                    final String trimmed = line.trim();
                    if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) {
                        continue;
                    }
                    if (pattern.matcher(line)
                        .find()) {
                        hits++;
                    }
                }
            }
        } catch (java.io.IOException ioFailure) {
            return -1;
        }
        return hits;
    }

    /** 整份文件里含给定片段的代码行数（注释不算）。 */
    static int countCodeLinesIn(java.util.List<String> lines, String needle) {
        int hits = 0;
        for (String line : lines) {
            if (!isCommentLine(line) && line.contains(needle)) {
                hits++;
            }
        }
        return hits;
    }

    /** ★判据 6 的"接线"断言：某一支抽取方法的方法体里必须真有一行在调 resolveCap。 */
    static void assertResolveCapInside(java.util.List<String> lines, int from, int to, String label) {
        // ★R95 S5：消费符号族扩为 {resolveCap, resolveCapStackAware}（源质支换 stack-aware 版读升级位）——
        // 两族合计仍必须恰 1，多一处就是第二处真相的老判据不变。
        final java.util.List<String> region = lines.subList(Math.max(0, from), Math.min(lines.size(), to));
        final int hits = countCodeLinesIn(region, "PocketFilterConfig.resolveCap(")
            + countCodeLinesIn(region, "PocketFilterConfig.resolveCapStackAware(");
        SimpleAssert.eq(1, hits, "★" + label + " 方法体内必须恰有一处消费 resolveCap(族（读到 " + hits + " ⇒ 该支要么没接上、要么接了两遍）");
    }

    /** lang 文件里包含给定片段的<b>原始行</b>数（含注释行；值域门用，不剥注释）。 */
    static int countRawLinesContaining(java.util.List<String> lines, String needle) {
        int hits = 0;
        for (final String line : lines) {
            if (line.contains(needle)) {
                hits++;
            }
        }
        return hits;
    }

    /**
     * 按花括号配对取一个方法的方法体（从声明行 {@code from} 起算）。
     * <p>
     * ★不用"扫到第一个单独的 }"那种偷懒写法 —— 方法体里嵌套的 if 块会以同样的缩进先收口，
     * 于是"方法体"被截断成前几行，挂载行读不到就报 0 命中（检法自己先把判据截掉了）。
     */
    static java.util.List<String> methodBodyOf(java.util.List<String> lines, int from) {
        int depth = 0;
        for (int i = from; i < lines.size(); i++) {
            final String line = lines.get(i);
            if (isCommentLine(line)) {
                continue;
            }
            for (int c = 0; c < line.length(); c++) {
                final char ch = line.charAt(c);
                if (ch == '{') {
                    depth++;
                } else if (ch == '}') {
                    depth--;
                }
            }
            if (depth == 0 && i > from) {
                return lines.subList(from, i + 1);
            }
        }
        SimpleAssert.that(
            false,
            "★花括号配对收不了口（" + (from < lines.size() ? lines.get(from)
                .trim() : "?") + "）⇒ 检法空转，不许当成通过");
        return lines.subList(from, lines.size());
    }

    /** 扫 src/main/java：TaumBridge.java <b>之外</b>的 import thaumcraft 命中数；读不到树返回 −1。 */
    static int countTaumImportsOutsideBridge() {
        return countTaumImports(false);
    }

    /** 同上，只数 TaumBridge.java <b>之内</b>（用来证明「新增那一处仍留在桥内」）。 */
    static int countTaumImportsInBridge() {
        return countTaumImports(true);
    }

    static int countTaumImports(boolean insideBridgeOnly) {
        final java.nio.file.Path base = repoRootOrNull();
        if (base == null) {
            return -1;
        }
        final java.nio.file.Path root = base.resolve("src/main/java");
        if (!java.nio.file.Files.isDirectory(root)) {
            return -1;
        }
        int hits = 0;
        try (java.util.stream.Stream<java.nio.file.Path> walk = java.nio.file.Files.walk(root)) {
            final java.util.Iterator<java.nio.file.Path> it = walk.iterator();
            while (it.hasNext()) {
                final java.nio.file.Path file = it.next();
                if (!file.toString()
                    .endsWith(".java")) {
                    continue;
                }
                final boolean isBridge = file.getFileName()
                    .toString()
                    .equals("TaumBridge.java");
                // ★R97 S1：PocketVisSupport.java 搬进 crossmod/taum 后与 TaumBridge 同款豁免
                // （只被 TC 条件 mixin handler 引用、常驻面零静态引用，门 F-1 同扩的同一枚）；
                // ★两个模式都跳过 ⇒ 桥内 eq 5 那条读数仍只数 TaumBridge 自己，不因搬家翻数。
                final boolean isVisSupport = file.getFileName()
                    .toString()
                    .equals("PocketVisSupport.java");
                if (isVisSupport || isBridge != insideBridgeOnly) {
                    continue;
                }
                for (String line : java.nio.file.Files.readAllLines(file, java.nio.charset.StandardCharsets.UTF_8)) {
                    if (line.startsWith("import thaumcraft")) {
                        hits++;
                    }
                }
            }
        } catch (java.io.IOException ignored) {
            return -1;
        }
        return hits;
    }

    /** 某键的值（找不到给空串 ⇒ 调用方的 contains 断言自然红，同 {@code langLineOrEmpty} 那一族姿势）。 */
    static String langValueOrEmpty(java.util.List<String> lang, String key) {
        for (final String line : lang) {
            if (line.startsWith(key + "=")) {
                return line.substring(key.length() + 1);
            }
        }
        return "";
    }

    /**
     * ★R100 片 F：{@code countPocketSourceLinesMatching} 的整树版（目录参数化，供 common 全树
     * 的 gui-import 归零门使用）。仓库根找不到 ⇒ −1（调用方按"未验"处理）；剥注释行口径与
     * 那台双目录机相同。
     */
    static int countTreeLinesMatching(String relativeDir, String regex, boolean skipComments) {
        final java.nio.file.Path root = repoRootOrNull();
        if (root == null) {
            return -1;
        }
        final java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(regex);
        final java.nio.file.Path base = root.resolve(relativeDir);
        if (!java.nio.file.Files.isDirectory(base)) {
            return -1;
        }
        int hits = 0;
        try (java.util.stream.Stream<java.nio.file.Path> walk = java.nio.file.Files.walk(base)) {
            final java.util.Iterator<java.nio.file.Path> it = walk.iterator();
            while (it.hasNext()) {
                final java.nio.file.Path file = it.next();
                if (!file.getFileName()
                    .toString()
                    .endsWith(".java")) {
                    continue;
                }
                for (String line : java.nio.file.Files.readAllLines(file, java.nio.charset.StandardCharsets.UTF_8)) {
                    if (skipComments && isCommentLine(line)) {
                        continue;
                    }
                    if (pattern.matcher(line)
                        .find()) {
                        hits++;
                    }
                }
            }
        } catch (java.io.IOException ioFailure) {
            return -1;
        }
        return hits;
    }

}
