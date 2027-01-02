// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.rings;

import java.util.List;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.common.effect.PlayerEffectManager;
import com.miaokatze.gtit.common.effect.PlayerEffectSource;
import com.miaokatze.gtit.common.effect.RingDefinition;
import com.miaokatze.gtit.common.util.AuthoredTooltips;
import com.miaokatze.gtit.register.CreativeTabManager;

import baubles.api.BaubleType;
import baubles.api.BaublesApi;
import baubles.api.IBauble;
import cpw.mods.fml.common.Optional;

@Optional.Interface(iface = "baubles.api.IBauble", modid = "Baubles")
public abstract class BaseRing extends Item implements IBauble, PlayerEffectSource {

    protected final String ringName;

    private final RingDefinition definition;

    protected BaseRing(String ringName, RingDefinition.Effect... effects) {
        definition = new RingDefinition(effects);
        this.ringName = ringName;
        setUnlocalizedName(ringName);
        setTextureName("gtit:" + ringName);
        setCreativeTab(CreativeTabManager.CREATIVE_TAB);
        setMaxStackSize(1);
    }

    @Override
    public BaubleType getBaubleType(ItemStack itemstack) {
        return BaubleType.RING;
    }

    @Override
    public RingDefinition effects(ItemStack stack) {
        return definition;
    }

    @Override
    public void onWornTick(ItemStack stack, EntityLivingBase entity) {
        if (entity instanceof EntityPlayer player) PlayerEffectManager.worn(player, stack);
    }

    @Override
    public void onEquipped(ItemStack stack, EntityLivingBase entity) {
        if (entity instanceof EntityPlayer player) PlayerEffectManager.changed(player);
    }

    @Override
    public void onUnequipped(ItemStack stack, EntityLivingBase entity) {
        if (entity instanceof EntityPlayer player) PlayerEffectManager.changed(player);
    }

    @Override
    public boolean canUnequip(ItemStack itemstack, EntityLivingBase player) {
        return true;
    }

    @Override
    public boolean canEquip(ItemStack itemstack, EntityLivingBase player) {
        return true;
    }

    @Override
    public void addInformation(ItemStack stack, EntityPlayer player, List tooltip, boolean showAdvanced) {
        AuthoredTooltips.append(stack, tooltip, "gtit:" + ringName, (binding, page) -> {
            if ("equipped".equals(binding)) {
                List<String> equipped = new java.util.ArrayList<>();
                if (player != null) addStackableInfo(stack, player, equipped);
                for (String line : equipped) page.line(line);
            }
        });
    }

    /**
     * 子类可覆盖此方法添加叠加信息（如当前叠加数量）
     */
    protected void addStackableInfo(ItemStack stack, EntityPlayer player, List tooltip) {}

    /** Tooltip only. Reach and other gameplay queries read the entity snapshot. */
    public static int countEquippedRings(EntityPlayer player, Class<? extends BaseRing> ringClass) {
        int count = 0;
        IInventory baubles = BaublesApi.getBaubles(player);
        if (baubles == null) return 0;
        for (int i = 0; i < baubles.getSizeInventory(); i++) {
            ItemStack stack = baubles.getStackInSlot(i);
            if (stack != null && stack.stackSize > 0 && ringClass.isInstance(stack.getItem())) count++;
        }
        return count;
    }
}
