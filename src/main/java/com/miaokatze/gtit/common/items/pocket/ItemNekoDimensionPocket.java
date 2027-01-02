// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.List;

import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.IIcon;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

import com.cleanroommc.modularui.api.IGuiHolder;
import com.cleanroommc.modularui.factory.GuiFactories;
import com.cleanroommc.modularui.factory.PlayerInventoryGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.miaokatze.gtit.common.items.pocket.channel.PocketChannelDriver;
import com.miaokatze.gtit.common.items.pocket.distill.PocketDistillDriver;
import com.miaokatze.gtit.common.items.pocket.mage.PocketMageDriver;
import com.miaokatze.gtit.common.items.pocket.magnet.PocketMagnetDriver;
import com.miaokatze.gtit.common.util.AuthoredTooltips;
import com.miaokatze.gtit.crossmod.taum.TaumCompat;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.gtit.register.CreativeTabManager;

import baubles.api.BaubleType;
import baubles.api.IBauble;
import cpw.mods.fml.common.Optional;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.metatileentity.BaseMetaTileEntity;

@Optional.InterfaceList(
    value = { @Optional.Interface(iface = "baubles.api.IBauble", modid = "Baubles"),
        @Optional.Interface(iface = "thaumcraft.api.IRunicArmor", modid = "Thaumcraft") })
public class ItemNekoDimensionPocket extends Item
    implements IGuiHolder<PlayerInventoryGuiData>, IBauble, thaumcraft.api.IRunicArmor {

    @Override
    @Optional.Method(modid = "Thaumcraft")
    public int getRunicCharge(ItemStack stack) {
        return cpw.mods.fml.common.Loader.isModLoaded("Thaumcraft") ? 20 : 0;
    }

    private static final String ID = "neko_dimension_pocket";

    private static final String[] ICON_SUFFIXES = { "", "_open", "_work", "_work_open" };

    protected IIcon[] icons = new IIcon[ICON_SUFFIXES.length];

    public ItemNekoDimensionPocket() {
        super();
        setUnlocalizedName(ID);
        setTextureName(GTInterestingThing.MODID + ":" + ID);
        setMaxStackSize(1);
        setCreativeTab(CreativeTabManager.CREATIVE_TAB);
    }

    @Override
    public ItemStack onItemRightClick(ItemStack stack, World world, EntityPlayer player) {
        // A machine interaction can send a second right-click packet. Sneak always means fluid intake.
        if (player.isSneaking()) {
            return stack;
        }
        if (!world.isRemote && PocketInventory.tryReadFrom(stack.getTagCompound()) != null) {
            try {
                GuiFactories.playerInventory()
                    .openFromMainHand(player);
            } catch (RuntimeException failure) {
                GTInterestingThing.LOG
                    .error("[pocket] Could not open inventory in slot " + player.inventory.currentItem, failure);
            }
        }
        return stack;
    }

    @Override
    public boolean onItemUseFirst(ItemStack stack, EntityPlayer player, World world, int x, int y, int z, int side,
        float hitX, float hitY, float hitZ) {
        if (world.isRemote || !player.isSneaking()) {
            return false;
        }
        if (!(world.getTileEntity(x, y, z) instanceof BaseMetaTileEntity tile)
            || !PocketInventory.supportsFormat(stack.getTagCompound())) {
            return false;
        }
        return PocketWorldFluidTap.tap(player, stack, tile);
    }

    @Override
    public ModularPanel buildUI(PlayerInventoryGuiData data, PanelSyncManager syncManager, UISettings settings) {
        return PocketPanelBridge.build(data, syncManager, settings);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public ModularScreen createScreen(PlayerInventoryGuiData data, ModularPanel mainPanel) {
        return new ModularScreen(GTInterestingThing.MODID, mainPanel);
    }

    @Override
    public void onUpdate(ItemStack stack, World world, Entity entity, int slot, boolean selected) {
        runPassives(stack, world, entity, slot, selected);
    }

    private void runPassives(ItemStack stack, World world, Entity entity, int slot, boolean selected) {
        if (world.isRemote || !(entity instanceof EntityPlayer player)) {
            return;
        }
        final NBTTagCompound root = stack.getTagCompound();
        if (root == null || !PocketInventory.supportsFormat(root)) {
            return;
        }
        tickDown(root, PocketConstants.UI_WORK_TICKS);
        tickDown(root, PocketConstants.UI_BURST_SHOW_TICKS);
        PocketChannelDriver.onItemTick(stack, world, player, slot, selected);
        PocketDistillDriver.onItemTick(stack, world, player, slot, selected);
        PocketMagnetDriver.onItemTick(stack, world, player);
        PocketMageDriver.onItemTick(stack, world, player);
    }

    private static void tickDown(NBTTagCompound root, String key) {
        if (!root.hasKey(key)) {
            return;
        }
        final int left = root.getInteger(key) - 1;
        if (left > 0) {
            root.setInteger(key, left);
        } else {
            root.removeTag(key);
        }
    }

    private static final int WORN_SLOT = -1;

    @Override
    @Optional.Method(modid = "Baubles")
    public BaubleType getBaubleType(ItemStack stack) {
        return BaubleType.UNIVERSAL;
    }

    @Override
    @Optional.Method(modid = "Baubles")
    public void onWornTick(ItemStack stack, EntityLivingBase entity) {
        if (entity.worldObj.isRemote) {
            return;
        }
        runPassives(stack, entity.worldObj, entity, WORN_SLOT, true);
    }

    @Override
    @Optional.Method(modid = "Baubles")
    public void onEquipped(ItemStack stack, EntityLivingBase entity) {}

    @Override
    @Optional.Method(modid = "Baubles")
    public void onUnequipped(ItemStack stack, EntityLivingBase entity) {}

    @Override
    @Optional.Method(modid = "Baubles")
    public boolean canEquip(ItemStack stack, EntityLivingBase entity) {
        return true;
    }

    @Override
    @Optional.Method(modid = "Baubles")
    public boolean canUnequip(ItemStack stack, EntityLivingBase entity) {
        return true;
    }

    public static boolean isWorkActive(ItemStack stack) {
        final NBTTagCompound root = stack == null ? null : stack.getTagCompound();
        if (root == null) {
            return false;
        }
        return root.hasKey(PocketConstants.UI_WORK_TICKS) || root.hasKey(PocketConstants.UI_BURST_SHOW_TICKS);
    }

    public static boolean isChannelWorkLive(ItemStack stack) {
        final NBTTagCompound root = stack == null ? null : stack.getTagCompound();
        return root != null && PocketUpgradeSwitches.isActive(stack, PocketUpgradeType.CHANNEL_PERSIST)
            && root.hasKey(PocketConstants.UI_WORK_TICKS);
    }

    public static boolean isOpenFlag(ItemStack stack) {
        final NBTTagCompound root = stack == null ? null : stack.getTagCompound();
        return root != null && root.hasKey(PocketConstants.UI_OPEN)
            && root.getByte(PocketConstants.UI_OPEN) != (byte) 0;
    }

    public static void setOpenFlag(ItemStack stack, boolean open) {
        if (stack == null) {
            return;
        }
        NBTTagCompound root = stack.getTagCompound();
        if (!PocketInventory.supportsFormat(root)) return;
        if (root == null) {
            if (!open) {
                return;
            }
            root = new NBTTagCompound();
            stack.setTagCompound(root);
        }
        if (open) {
            root.setByte(PocketConstants.UI_OPEN, (byte) 1);
        } else {
            root.removeTag(PocketConstants.UI_OPEN);
        }
    }

    public static void startWorkAnimation(ItemStack stack, int workTicks, int burstTicks) {
        writeTicks(stack, PocketConstants.UI_WORK_TICKS, workTicks);
        writeTicks(stack, PocketConstants.UI_BURST_SHOW_TICKS, burstTicks);
    }

    public static void startWorkTicks(ItemStack stack, int workTicks) {
        writeTicks(stack, PocketConstants.UI_WORK_TICKS, workTicks);
    }

    private static void writeTicks(ItemStack stack, String key, int ticks) {
        final NBTTagCompound root = stack == null ? null : stack.getTagCompound();
        if (root == null || !PocketInventory.supportsFormat(root)) return;
        if (ticks > 0) {
            root.setInteger(key, ticks);
        } else {
            root.removeTag(key);
        }
    }

    public static long readDeviceLastBurstAtMs(ItemStack stack) {
        return PocketChannelState.readDeviceLastBurstAtMs(stack == null ? null : stack.getTagCompound());
    }

    public static void writeDeviceLastBurstAtMs(ItemStack stack, long nowMs) {
        final NBTTagCompound root = stack == null ? null : stack.getTagCompound();
        if (root != null && PocketInventory.supportsFormat(root)) {
            PocketChannelState.writeDeviceLastBurstAtMs(root, nowMs);
        }
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerIcons(IIconRegister register) {
        this.icons = new IIcon[ICON_SUFFIXES.length];
        for (int i = 0; i < ICON_SUFFIXES.length; i++) {
            this.icons[i] = register.registerIcon(GTInterestingThing.MODID + ":" + ID + ICON_SUFFIXES[i]);
        }
    }

    @Override
    public IIcon getIconIndex(ItemStack stack) {
        return pickIcon(isOpenFlag(stack), isWorkActive(stack));
    }

    @Override
    public IIcon getIcon(ItemStack stack, int pass) {
        return pickIcon(isOpenFlag(stack), isWorkActive(stack));
    }

    private IIcon pickIcon(boolean open, boolean work) {
        if (icons.length == 0) {
            return null;
        }
        final int index = (open ? 1 : 0) | (work ? 2 : 0);
        return index < icons.length ? icons[index] : icons[0];
    }

    @Override
    public boolean hasEffect(ItemStack stack) {
        return isWorkActive(stack) || PocketUpgradeSwitches.anyActive(stack);
    }

    @Override
    public boolean hasEffect(ItemStack stack, int pass) {
        return isWorkActive(stack) || PocketUpgradeSwitches.anyActive(stack);
    }

    @Override
    public void addInformation(ItemStack stack, EntityPlayer player, List tooltip, boolean showAdvanced) {
        AuthoredTooltips.append(stack, tooltip, "gtit:neko_dimension_pocket", (binding, page) -> {
            if ("elements".equals(binding)) {
                page.line(StatCollector.translateToLocal("gtit.tooltip.pocket.elements"));
                List<String> reserves = new java.util.ArrayList<>();
                appendElementReserveLines(reserves, stack);
                for (String line : reserves) page.line(line);
            } else if ("quarantine".equals(binding) && stack.hasTagCompound()
                && stack.getTagCompound()
                    .hasKey(PocketTransferReservation.NBT_KEY)) {
                        page.warning(StatCollector.translateToLocal("gtit.pocket.transfer.quarantined"));
                    }
        });
    }

    private static void appendElementReserveLines(List tooltip, ItemStack carrier) {
        final String key = PocketElementStore.TOOLTIP_ELEMENT_KEY;
        final String template = StatCollector.translateToLocal(key);
        if (template.equals(key)) {
            return;
        }
        appendElementReserveLines(tooltip, template, PocketElementStore.attach(carrier.getTagCompound()));
    }

    static void appendElementReserveLines(List tooltip, String template, PocketElementStore store) {
        for (int i = 0; i < PocketConstants.PRIMAL_TAGS.length; i++) {
            final String tag = PocketConstants.PRIMAL_TAGS[i];
            tooltip.add(
                " " + PocketConstants.PRIMAL_CHAT_CODES[i]
                    + String.format(template, TaumCompat.nameOf(tag), store.get(tag)));
        }
    }

}
