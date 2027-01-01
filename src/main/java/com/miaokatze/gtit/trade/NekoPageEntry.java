// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade;

/**
 * 标签页条目数据模型
 * 用于标签页配置文件的序列化/反序列化
 */
public class NekoPageEntry {

    // String storage preserves future source values when an older server round-trips the config.
    private String source;

    public NekoPageSource getSource() {
        if (source != null) {
            try {
                return NekoPageSource.valueOf(source);
            } catch (IllegalArgumentException futureSource) {
                return NekoPageSource.CUSTOM;
            }
        }
        return com.miaokatze.gtit.trade.preset.PageSourceIdentity.legacySource(this);
    }

    public void setSource(NekoPageSource value) {
        source = value == null ? null : value.name();
    }

    /** Materialize legacy derivation for save/sync without replacing an unknown future identity. */
    public void ensureSource() {
        if (source == null) setSource(getSource());
    }

    public boolean canCreateTrade() {
        // Unknown future identities remain readable, but do not acquire creation permission.
        return (source == null || source.equals(getSource().name())) && getSource().canCreateTrade();
    }

    /** Only the twelve built-in caravan tabs can accept new offers on a managed preset. */
    public int caravanSlot() {
        if (!presetBuiltin || getSource() != NekoPageSource.PRESET) return -1;
        int slot = switch (getSourcePresetId()) {
            case "gtit-caravan-tech" -> -10001 - id;
            case "gtit-caravan-world" -> -16060 - id;
            default -> -1;
        };
        return slot >= 0 && slot < 6 ? slot : -1;
    }

    public boolean canAddOffer() {
        return canCreateTrade() || caravanSlot() >= 0;
    }

    private int id; // 正 ID 为自定义页；负 ID 由预设命名空间分配。
    private String name; // 标签页显示名称
    private String iconItem; // 图标物品ID（modid:name 格式）
    private int iconMeta; // 图标物品元数据
    private String iconNbt; // 图标物品NBT（Base64编码，可选）
    private boolean isDefault; // 是否为默认标签页（不可删除）
    /** Built-in preset provenance; disabling default content hides it without deleting the file. */
    private boolean presetBuiltin;
    private String sourcePresetId = "";
    private String sourcePresetName = "";
    private String sourcePresetIconItem = "";
    private int sourcePresetIconMeta;
    private String sourcePresetIconNbt = "";

    public String getSourcePresetName() {
        return sourcePresetName == null ? "" : sourcePresetName;
    }

    public void setSourcePresetName(String value) {
        sourcePresetName = value;
    }

    public String getSourcePresetIconItem() {
        return sourcePresetIconItem == null ? "" : sourcePresetIconItem;
    }

    public void setSourcePresetIconItem(String value) {
        sourcePresetIconItem = value;
    }

    public int getSourcePresetIconMeta() {
        return sourcePresetIconMeta;
    }

    public void setSourcePresetIconMeta(int value) {
        sourcePresetIconMeta = value;
    }

    public String getSourcePresetIconNbt() {
        return sourcePresetIconNbt == null ? "" : sourcePresetIconNbt;
    }

    public void setSourcePresetIconNbt(String value) {
        sourcePresetIconNbt = value;
    }

    public String getSourcePresetId() {
        return sourcePresetId == null ? "" : sourcePresetId;
    }

    public void setSourcePresetId(String value) {
        sourcePresetId = value == null ? "" : value;
    }

    public boolean isPresetBuiltin() {
        return presetBuiltin;
    }

    public void setPresetBuiltin(boolean value) {
        presetBuiltin = value;
    }

    public NekoPageEntry() {
        this.name = "";
        this.iconItem = "";
        this.iconMeta = 0;
        this.iconNbt = "";
        this.isDefault = false;
    }

    public NekoPageEntry(int id, String name, String iconItem, int iconMeta, boolean isDefault) {
        this.id = id;
        this.name = name;
        this.iconItem = iconItem;
        this.iconMeta = iconMeta;
        this.iconNbt = "";
        this.isDefault = isDefault;
    }

    // --- Getters & Setters ---

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getIconItem() {
        return iconItem;
    }

    public void setIconItem(String iconItem) {
        this.iconItem = iconItem;
    }

    public int getIconMeta() {
        return iconMeta;
    }

    public void setIconMeta(int iconMeta) {
        this.iconMeta = iconMeta;
    }

    public String getIconNbt() {
        return iconNbt;
    }

    public void setIconNbt(String iconNbt) {
        this.iconNbt = iconNbt;
    }

    public boolean isDefault() {
        return isDefault;
    }

    public void setDefault(boolean aDefault) {
        isDefault = aDefault;
    }

    /**
     * 从 ItemStack 提取图标信息并设置到该条目
     */
    public void setIconFromItemStack(net.minecraft.item.ItemStack stack) {
        if (stack == null || stack.getItem() == null) {
            this.iconItem = "";
            this.iconMeta = 0;
            this.iconNbt = "";
            return;
        }
        this.iconItem = net.minecraft.item.Item.itemRegistry.getNameForObject(stack.getItem())
            .toString();
        this.iconMeta = stack.getItemDamage();
        if (stack.hasTagCompound() && stack.getTagCompound() != null) {
            this.iconNbt = NekoTradeEntry.nbtToBase64(stack.getTagCompound());
        } else {
            this.iconNbt = "";
        }
    }

    /**
     * 将图标信息转换回 ItemStack
     */
    public net.minecraft.item.ItemStack toIconItemStack() {
        if (iconItem == null || iconItem.isEmpty()) return null;

        String[] parts = iconItem.split(":", 2);
        if (parts.length < 2) return null;

        net.minecraft.item.Item item = cpw.mods.fml.common.registry.GameRegistry.findItem(parts[0], parts[1]);
        if (item == null) return null;

        net.minecraft.item.ItemStack stack = new net.minecraft.item.ItemStack(item, 1, iconMeta);

        if (iconNbt != null && !iconNbt.isEmpty()) {
            net.minecraft.nbt.NBTTagCompound nbt = NekoTradeEntry.nbtFromBase64(iconNbt);
            if (nbt != null) {
                stack.setTagCompound(nbt);
            }
        }

        return stack;
    }
}
