// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.v2;

import java.io.File;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;

import org.apache.commons.lang3.tuple.ImmutablePair;
import org.apache.commons.lang3.tuple.Pair;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.miaokatze.gtit.util.AtomicNbtFile;

/** Per-world personal favourites. Old entries without a source are machine favourites. */
public class NekoFavouritesTracker {

    private static final Logger LOG = LogManager.getLogger("gtit");
    public static final NekoFavouritesTracker INSTANCE = new NekoFavouritesTracker();
    private final Map<UUID, Map<Pair<UUID, Integer>, Boolean>> favourites = new HashMap<>();
    private final Map<UUID, String> snapshots = new HashMap<>();
    private File saveDir;
    private boolean acceptingFavourites = true;

    private NekoFavouritesTracker() {}

    public synchronized void init(World world) {
        bindDirectory(
            new File(
                world.getSaveHandler()
                    .getWorldDirectory(),
                "gtit_neko_favourites"));
    }

    /** Rebinding is all-or-nothing: old cached data can only be flushed to its old directory. */
    synchronized void bindDirectory(File directory) {
        acceptingFavourites = false;
        try {
            if (!saveAllInternal())
                throw new IllegalStateException("Previous world favourites remain unsaved: " + saveDir);
            File target = directory.getCanonicalFile();
            Files.createDirectories(target.toPath());
            favourites.clear();
            snapshots.clear();
            saveDir = target;
            acceptingFavourites = true;
        } catch (Exception failure) {
            throw new IllegalStateException("Favourites storage is not ready for this world", failure);
        }
    }

    public synchronized void addFavourite(UUID playerId, UUID groupId, int tradeIndex) {
        setFavourite(playerId, groupId, tradeIndex, true, false);
    }

    public synchronized void removeFavourite(UUID playerId, UUID groupId, int tradeIndex) {
        setFavourite(playerId, groupId, tradeIndex, false, false);
    }

    public synchronized void setFavourite(UUID playerId, UUID groupId, int tradeIndex, boolean add, boolean nei) {
        var entries = getPlayerFavourites(playerId);
        var key = new ImmutablePair<>(groupId, tradeIndex);
        if (add ? entries.putIfAbsent(key, nei) != null : entries.remove(key) == null) return;
        snapshots.remove(playerId);
        saveFavourites(playerId);
    }

    public synchronized void toggleFavourite(UUID playerId, UUID groupId, int tradeIndex) {
        setFavourite(playerId, groupId, tradeIndex, !isFavourite(playerId, groupId, tradeIndex), false);
    }

    public synchronized boolean isFavourite(UUID playerId, UUID groupId, int tradeIndex) {
        return playerId != null && getPlayerFavourites(playerId).containsKey(new ImmutablePair<>(groupId, tradeIndex));
    }

    public synchronized Set<Pair<UUID, Integer>> getFavourites(UUID playerId) {
        return playerId == null ? Collections.emptySet()
            : Collections.unmodifiableSet(new java.util.HashSet<>(getPlayerFavourites(playerId).keySet()));
    }

    public synchronized void clearFavourites(UUID playerId) {
        getPlayerFavourites(playerId).clear();
        snapshots.remove(playerId);
        saveFavourites(playerId);
    }

    public synchronized String snapshot(UUID playerId) {
        var entries = getPlayerFavourites(playerId);
        return snapshots.computeIfAbsent(
            playerId,
            id -> entries.entrySet()
                .stream()
                .map(
                    e -> e.getKey()
                        .getLeft() + ":"
                        + e.getKey()
                            .getRight()
                        + (e.getValue() ? ":n" : ""))
                .sorted()
                .collect(Collectors.joining(",")));
    }

    private Map<Pair<UUID, Integer>, Boolean> getPlayerFavourites(UUID playerId) {
        if (!acceptingFavourites) throw new IllegalStateException("Favourites storage is not ready for this world");
        return favourites.computeIfAbsent(playerId, id -> {
            var saved = loadFavourites(id);
            return saved == null ? new HashMap<>() : saved;
        });
    }

    private boolean saveFavourites(UUID playerId) {
        if (playerId == null) return true;
        var playerFaves = favourites.get(playerId);
        if (playerFaves == null) return true;
        if (saveDir == null) return false;

        File file = new File(saveDir, playerId.toString() + ".dat");
        try {
            NBTTagCompound root = new NBTTagCompound();
            NBTTagList faveList = new NBTTagList();
            for (Pair<UUID, Integer> fave : playerFaves.keySet()) {
                NBTTagCompound faveNbt = new NBTTagCompound();
                faveNbt.setString(
                    "groupId",
                    fave.getLeft()
                        .toString());
                faveNbt.setInteger("tradeIndex", fave.getRight());
                if (playerFaves.get(fave)) faveNbt.setBoolean("fromNei", true);
                faveList.appendTag(faveNbt);
            }
            root.setTag("favourites", faveList);
            AtomicNbtFile.write(root, file);
            return true;
        } catch (Exception e) {
            LOG.error("保存猫猫币收藏失败: " + playerId, e);
            return false;
        }
    }

    /**
     * 从磁盘加载指定玩家的收藏
     * <p>
     * 读取 {@code <saveDir>/<playerId>.dat} 文件，反序列化为收藏集合。
     * 文件不存在返回 null；读取失败拒绝访问，避免空集合覆盖损坏的原文件。
     *
     * @param playerId 玩家 UUID
     * @return 玩家的收藏集合，文件不存在返回 null
     */
    private Map<Pair<UUID, Integer>, Boolean> loadFavourites(UUID playerId) {
        if (saveDir == null || playerId == null) return null;
        File file = new File(saveDir, playerId.toString() + ".dat");
        if (!file.exists()) return null;
        try {
            NBTTagCompound root = CompressedStreamTools.read(file);
            if (root == null || !root.hasKey("favourites", 9))
                throw new IllegalArgumentException("Invalid favourites list");
            NBTTagList raw = (NBTTagList) root.getTag("favourites");
            if (raw.tagCount() > 0 && raw.func_150303_d() != 10)
                throw new IllegalArgumentException("Invalid favourites entries");
            NBTTagList faveList = root.getTagList("favourites", 10);
            Map<Pair<UUID, Integer>, Boolean> result = new HashMap<>();
            for (int i = 0; i < faveList.tagCount(); i++) {
                NBTTagCompound faveNbt = faveList.getCompoundTagAt(i);
                if (!faveNbt.hasKey("groupId", 8) || !faveNbt.hasKey("tradeIndex", 3)) {
                    throw new IllegalArgumentException("Invalid favourite identity");
                }
                UUID groupId = UUID.fromString(faveNbt.getString("groupId"));
                int tradeIndex = faveNbt.getInteger("tradeIndex");
                if (tradeIndex < 0) throw new IllegalArgumentException("Invalid favourite index");
                result.put(new ImmutablePair<>(groupId, tradeIndex), faveNbt.getBoolean("fromNei"));
            }
            LOG.debug("已加载 {} 条收藏记录: {}", result.size(), playerId);
            return result;
        } catch (Exception e) {
            LOG.error("加载猫猫币收藏失败: " + playerId, e);
            throw new IllegalStateException("Cannot load favourites for " + playerId, e);
        }
    }

    /**
     * 卸载指定玩家的收藏数据（玩家退出时调用）
     * <p>
     * 先保存到磁盘（触发持久化），再从内存中移除。
     *
     * @param playerId 玩家 UUID
     */
    public synchronized void unloadPlayer(UUID playerId) {
        snapshots.remove(playerId);
        if (saveFavourites(playerId)) favourites.remove(playerId);
    }

    /**
     * 保存所有内存中的收藏数据（服务器关闭时调用）
     */
    public synchronized void saveAll() {
        saveAllInternal();
    }

    private boolean saveAllInternal() {
        boolean success = true;
        for (UUID playerId : favourites.keySet()) success &= saveFavourites(playerId);
        return success;
    }

    public synchronized void unloadAll() {
        acceptingFavourites = false;
        if (!saveAllInternal()) throw new IllegalStateException("Cannot release unsaved favourites");
        favourites.clear();
        snapshots.clear();
        saveDir = null;
    }

    /**
     * 清空所有收藏数据（仅内存，不删除磁盘文件）
     */
    public synchronized void clearAll() {
        favourites.clear();
        snapshots.clear();
    }
}
