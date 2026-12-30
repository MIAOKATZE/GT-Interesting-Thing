// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.register;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.util.ResourceLocation;

import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IIconContainer;
import gregtech.api.interfaces.ITexture;
import gregtech.api.render.TextureFactory;

/**
 * 材质注册管理器
 * 统一管理模组内的所有材质资源，提供材质缓存、自定义图标定义以及资源路径创建功能。
 */
public class TextureManager {

    public static final IIconContainer NEKO_VENDING_CASING_SIDE = Textures.BlockIcons
        .custom("gtit", "neko_vending_casing_side");
    public static final IIconContainer NEKO_VENDING_CASING_TOP = Textures.BlockIcons
        .custom("gtit", "neko_vending_casing_top");
    public static final IIconContainer NEKO_VENDING_CASING_BOTTOM = Textures.BlockIcons
        .custom("gtit", "neko_vending_casing_bottom");

    public static final ITexture NEKO_UPLINK_OFF = TextureFactory
        .of(Textures.BlockIcons.custom("gtit", "neko_uplink_off"));
    public static final ITexture NEKO_UPLINK_ON = TextureFactory
        .of(Textures.BlockIcons.custom("gtit", "neko_uplink_on"));

    // 猫猫电视机 3×2 屏幕：从上到下，每行从左到右；六片共享固定动画时间轴。
    public static final IIconContainer[] NEKOTV_OVERLAY = new IIconContainer[] {
        Textures.BlockIcons.custom("gtit", "nekotv_1"), Textures.BlockIcons.custom("gtit", "nekotv_2"),
        Textures.BlockIcons.custom("gtit", "nekotv_3"), Textures.BlockIcons.custom("gtit", "nekotv_4"),
        Textures.BlockIcons.custom("gtit", "nekotv_5"), Textures.BlockIcons.custom("gtit", "nekotv_6"), };
    public static final IIconContainer[] NEKOTV_OVERLAY_ACTIVE = new IIconContainer[] {
        Textures.BlockIcons.custom("gtit", "nekotv_active_1"), Textures.BlockIcons.custom("gtit", "nekotv_active_2"),
        Textures.BlockIcons.custom("gtit", "nekotv_active_3"), Textures.BlockIcons.custom("gtit", "nekotv_active_4"),
        Textures.BlockIcons.custom("gtit", "nekotv_active_5"), Textures.BlockIcons.custom("gtit", "nekotv_active_6"), };

    // 5×4 全正面：逐行从左到右，共19片，跳过底行中央控制器。旧六片字段保留兼容。
    public static final IIconContainer[] NEKOTV_FULL_OVERLAY = new IIconContainer[] {
        Textures.BlockIcons.custom("gtit", "nekotv_full_1"), Textures.BlockIcons.custom("gtit", "nekotv_full_2"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_3"), Textures.BlockIcons.custom("gtit", "nekotv_full_4"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_5"), Textures.BlockIcons.custom("gtit", "nekotv_full_6"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_7"), Textures.BlockIcons.custom("gtit", "nekotv_full_8"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_9"), Textures.BlockIcons.custom("gtit", "nekotv_full_10"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_11"), Textures.BlockIcons.custom("gtit", "nekotv_full_12"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_13"), Textures.BlockIcons.custom("gtit", "nekotv_full_14"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_15"), Textures.BlockIcons.custom("gtit", "nekotv_full_16"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_17"), Textures.BlockIcons.custom("gtit", "nekotv_full_18"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_19"), };
    public static final IIconContainer[] NEKOTV_FULL_OVERLAY_ACTIVE = new IIconContainer[] {
        Textures.BlockIcons.custom("gtit", "nekotv_full_active_1"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_active_2"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_active_3"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_active_4"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_active_5"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_active_6"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_active_7"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_active_8"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_active_9"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_active_10"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_active_11"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_active_12"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_active_13"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_active_14"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_active_15"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_active_16"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_active_17"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_active_18"),
        Textures.BlockIcons.custom("gtit", "nekotv_full_active_19"), };

    private static final Map<String, ITexture> textureCache = new HashMap<>();

    public static ITexture getOrCreateTexture(String name, IIconContainer icon) {
        return textureCache.computeIfAbsent(name, k -> TextureFactory.of(icon));
    }

    public static ITexture getTexture(String name) {
        return textureCache.get(name);
    }

    public static void registerTexture(String name, ITexture texture) {
        textureCache.put(name, texture);
    }

    public static ResourceLocation createResourceLocation(String path) {
        return new ResourceLocation("gtit", path);
    }

    public static void clearCache() {
        textureCache.clear();
    }
}
