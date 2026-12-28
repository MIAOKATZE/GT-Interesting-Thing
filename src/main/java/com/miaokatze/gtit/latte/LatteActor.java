// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityCreature;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;
import net.minecraftforge.common.ISpecialArmor;

import com.miaokatze.gtit.latte.LatteGrowth.Form;

/**
 * An online projection of a bond. No equipment drops, vanilla breeding, despawn, portal cloning or chunk NBT.
 * A combat bar belongs to the encounter, not to the immortal body.
 */
public final class LatteActor extends EntityCreature {

    // Retired companion styles 3 and 4 must never identify the opponent.
    public static final int TABBY = 5;
    static final int TRACKING_RANGE = 96;
    static final float WIDTH = .6F;

    static float height(Form form) {
        return form == Form.KITTEN ? 1.12F : 1.75F;
    }

    private static final int STYLE = 20;
    private static final int POSE = 21;
    private static final int BODY = 22;
    private static final int OWNER = 23;
    private static final int SERVING = 24;
    private static final int BOX_TURN = 25;
    private static final int COMBAT = 26;
    private static final int HELD = 27;
    private static final LattePose[] POSES = LattePose.values();
    private static final Beat[] BEATS = Beat.values();
    private static final Grip[] GRIPS = Grip.values();

    transient LatteSession session;
    private boolean retired;
    private int fitted = -1;
    private int lastVisual;
    private ItemStack foodVisual;
    private Beat beat = Beat.NONE;
    private int combatStart, combatEnd, sequence;
    private boolean easeAfter;
    private ItemStack showing;

    public LatteActor(World world) {
        super(world);
        getNavigator().setCanSwim(true);
        getNavigator().setAvoidsWater(false);
        fit();
    }

    @Override
    protected void applyEntityAttributes() {
        super.applyEntityAttributes();
        getEntityAttribute(SharedMonsterAttributes.movementSpeed).setBaseValue(0.28);
    }

    @Override
    protected void entityInit() {
        super.entityInit();
        dataWatcher.addObject(STYLE, 0);
        dataWatcher.addObject(POSE, 0);
        dataWatcher.addObject(BODY, 0);
        dataWatcher.addObject(OWNER, "");
        dataWatcher.addObject(SERVING, 0);
        dataWatcher.addObject(BOX_TURN, (byte) 0);
        dataWatcher.addObject(COMBAT, 0);
        dataWatcher.addObjectByDataType(HELD, 5);
    }

    void bind(LatteSession owner, boolean tabby) {
        session = owner;
        dataWatcher.updateObject(OWNER, owner.bond.owner.toString());
        style(
            tabby ? TABBY
                : owner.growth.appearance()
                    .ordinal(),
            tabby ? TABBY
                : owner.growth.form()
                    .ordinal());
    }

    /** Only the render carrier changes. Gear, cooldowns, action age and the chunk lease belong to the session. */
    void continueFrom(LatteActor old) {
        ticksExisted = old.ticksExisted;
        hurtTime = old.hurtTime;
        maxHurtTime = old.maxHurtTime;
        hurtResistantTime = old.hurtResistantTime;
        pose(old.pose());
        if (old.pose() == LattePose.EMERGE)
            dataWatcher.updateObject(BOX_TURN, old.dataWatcher.getWatchableObjectByte(BOX_TURN));
        serving(old.serving());
        if (old.beat != Beat.NONE) {
            beat = old.beat;
            combatStart = old.combatStart;
            combatEnd = old.combatEnd;
            sequence = old.sequence;
            showing = old.showing;
            easeAfter = old.easeAfter;
            dataWatcher.updateObject(COMBAT, old.combatSignal());
            dataWatcher.updateObject(HELD, old.combatItem());
        }
    }

    /** Lock the hinges to the placed block. They must not swivel if the player walks around it. */
    void emerge(int axis) {
        int nearest = Math.round((rotationYaw - axis * 90F) / 180F);
        dataWatcher.updateObject(BOX_TURN, (byte) ((axis + 2 * nearest) & 3));
        pose(LattePose.EMERGE);
    }

    public float boxYaw() {
        return dataWatcher.getWatchableObjectByte(BOX_TURN) * 90F;
    }

    void style(int form, int physicalForm) {
        dataWatcher.updateObject(STYLE, form);
        dataWatcher.updateObject(BODY, physicalForm);
        fit();
    }

    private void fit() {
        int form = dataWatcher.getWatchableObjectInt(BODY);
        if (form == fitted) return;
        fitted = form;
        boolean tabby = form == TABBY;
        setSize(tabby ? 2.85F : WIDTH, tabby ? 2.95F : height(LatteGrowth.read(Form.values(), form)));
        stepHeight = tabby ? 0F : 1F;
    }

    public int style() {
        return dataWatcher.getWatchableObjectInt(STYLE);
    }

    public String owner() {
        return dataWatcher.getWatchableObjectString(OWNER);
    }

    public int outfit() {
        return 0;
    }

    public LattePose pose() {
        return LatteGrowth.read(POSES, dataWatcher.getWatchableObjectInt(POSE));
    }

    /** A world-only layer. An unchanged stance renews its lease without sending another packet. */
    public enum Beat {

        NONE(0),
        READY(16),
        WARN(10),
        RETREAT(12),
        EASE(22),
        STARTLE(15),
        GUARD(11),
        AIM(12),
        LOAD(12),
        RELEASE(12),
        SWING(12);

        final int duration;

        Beat(int duration) {
            this.duration = duration;
        }

        boolean impulse() {
            return this == RELEASE || this == SWING || this == GUARD;
        }
    }

    public enum Grip {
        EMPTY,
        BLADE,
        BOW,
        CROSSBOW,
        THROW,
        GUN,
        SHIELD
    }

    public int combatSignal() {
        return dataWatcher.getWatchableObjectInt(COMBAT);
    }

    public Beat combatBeat() {
        return LatteGrowth.read(BEATS, combatSignal() & 15);
    }

    public Grip combatGrip() {
        return LatteGrowth.read(GRIPS, combatSignal() >>> 4 & 15);
    }

    public int windupTicks() {
        return combatSignal() >>> 8 & 255;
    }

    public ItemStack combatItem() {
        return dataWatcher.getWatchableObjectItemStack(HELD);
    }

    public int trainingStyle() {
        return dataWatcher.getWatchableObjectInt(BODY);
    }

    void combat(Beat next, ItemStack item) {
        combat(next, item, 0);
    }

    /** Keep an attack's follow-through on a kill. New hits can interrupt it and always get a fresh serial. */
    void combat(Beat next, ItemStack item, int windup) {
        if (beat.impulse() && (next == Beat.READY || next == Beat.EASE || next == Beat.AIM)) {
            int hold = beat == Beat.SWING ? 10 : beat == Beat.GUARD ? 7 : 4;
            if (ticksExisted - combatStart < hold) {
                easeAfter = next == Beat.EASE;
                return;
            }
        }
        easeAfter = false;
        combatEnd = ticksExisted + next.duration;
        // A newly empty slot must clear the hand. Only a final lowering motion inherits the previous item.
        if (next == Beat.EASE && item == null) item = showing;
        if (beat == next && showing == item && !next.impulse()) return;
        beat = next;
        combatStart = ticksExisted;
        // Firing a preloaded crossbow clears Loaded in place, without replacing its stack.
        if (showing != item || next == Beat.RELEASE && combatGrip() == Grip.CROSSBOW
            || (next == Beat.RELEASE || next == Beat.AIM) && combatGrip() == Grip.GUN) {
            showing = item;
            ItemStack icon = displayItem(item);
            if (!ItemStack.areItemStacksEqual(icon, combatItem())) dataWatcher.updateObject(HELD, icon);
        }
        Grip grip = item == null ? Grip.EMPTY
            : next == Beat.EASE ? combatGrip() : next == Beat.GUARD ? Grip.SHIELD : switch (LatteWeapons.kind(item)) {
            case BOW, SHORT, LONG -> Grip.BOW;
            case CROSS -> Grip.CROSSBOW;
            case KNIFE, STAR, SPEAR -> Grip.THROW;
            case CORE, GTMD, LM12, T20, QLZ, NODE -> Grip.GUN;
            default -> Grip.BLADE;
            };
        int state = Math.max(0, Math.min(255, windup)) << 8 | grip.ordinal() << 4 | next.ordinal();
        dataWatcher.updateObject(COMBAT, next == Beat.NONE ? 0 : ++sequence << 16 | state);
    }

    private static final String[] TOOL_APPEARANCE = { "RenderHandle", "RenderHead", "RenderAccessory", "RenderExtra",
        "HandleColor", "HeadColor", "AccessoryColor", "ExtraColor", "Accessory", "DrawSpeed", "Effect1", "Effect2",
        "Effect3", "Effect4", "Effect5", "Effect6", "Effect7", "Effect8", "Effect9" };

    /** Only public layer colours, materials, effects and string state. Never send LoadedItem or the tool itself. */
    static ItemStack displayItem(ItemStack item) {
        if (item == null || item.getItem() == null) return null;
        ItemStack icon = new ItemStack(item.getItem(), 1, item.getHasSubtypes() ? item.getItemDamage() : 0);
        if (item.hasTagCompound() && item.getTagCompound()
            .hasKey("InfiTool", 10)) {
            NBTTagCompound tool = item.getTagCompound()
                .getCompoundTag("InfiTool"), render = new NBTTagCompound();
            for (String key : TOOL_APPEARANCE) if (tool.hasKey(key, 99)) render.setInteger(key, tool.getInteger(key));
            if (tool.getBoolean("Broken")) render.setBoolean("Broken", true);
            if (tool.getBoolean("Loaded")) render.setBoolean("Loaded", true);
            icon.setTagInfo("InfiTool", render);
        }
        if (item.hasTagCompound()) {
            String key = Item.itemRegistry.getNameForObject(item.getItem());
            NBTTagCompound tag = item.getTagCompound();
            if ("gtmd:modern_kinetic_gun".equals(key)) {
                String id = tag.getString("GunId");
                if (id.length() <= 96 && id.matches("[a-z0-9_]+:[a-z0-9_]+")) {
                    NBTTagCompound visible = new NBTTagCompound();
                    visible.setString("GunId", id);
                    copyGunState(tag, visible, "gttaczCombat");
                    icon.setTagCompound(visible);
                }
            } else if (key != null && key.startsWith("gtsr:") && tag.hasKey("gtsr.weapon", 10)) {
                NBTTagCompound visible = new NBTTagCompound();
                copyGunState(tag, visible, "gtsr.weapon");
                icon.setTagCompound(visible);
            }
        }
        return icon;
    }

    /** Public model state only. Do not expose payment records or nested inventory contents. */
    private static void copyGunState(NBTTagCompound source, NBTTagCompound visible, String key) {
        if (!source.hasKey(key, 10)) return;
        NBTTagCompound data = source.getCompoundTag(key), state = new NBTTagCompound();
        if (data.hasKey("mode", 99)) state.setInteger("mode", data.getInteger("mode"));
        if (data.hasKey("mode", 8) && data.getString("mode")
            .length() <= 32) state.setString("mode", data.getString("mode"));
        if (data.hasKey("magazine", 99)) state.setInteger("magazine", Math.max(0, data.getInteger("magazine")));
        if ("gtsr.weapon".equals(key) && data.hasKey("reserve", 99))
            state.setInteger("reserve", Math.max(0, data.getInteger("reserve")));
        if (data.hasKey("chamber", 99)) state.setBoolean("chamber", data.getBoolean("chamber"));
        visible.setTag(key, state);
    }

    /** Only the icon travels with the transient pose. Private names, containers and other tags stay server-side. */
    static int visualId(ItemStack food) {
        return food == null ? 0 : Item.getIdFromItem(food.getItem()) | (food.getItemDamage() << 16);
    }

    static ItemStack visualFood(int visual) {
        if (visual == 0) return null;
        Item item = Item.getItemById(visual & 0xffff);
        return item == null ? null : new ItemStack(item, 1, visual >>> 16);
    }

    void serving(ItemStack food) {
        dataWatcher.updateObject(SERVING, visualId(food));
    }

    public ItemStack serving() {
        if (!pose().eating()) return null;
        int visual = dataWatcher.getWatchableObjectInt(SERVING);
        if (lastVisual != visual) {
            lastVisual = visual;
            foodVisual = visualFood(visual);
        }
        return foodVisual;
    }

    void pose(LattePose pose) {
        LattePose before = pose();
        if (before == pose) return;
        if (before.eating() && !pose.eating()) serving(null);
        dataWatcher.updateObject(POSE, pose.ordinal());
    }

    @Override
    public void onLivingUpdate() {
        fit();
        if (!worldObj.isRemote) {
            if (session == null) {
                retire();
                return;
            }
            if (beat != Beat.NONE && ticksExisted - combatEnd >= 0) {
                if (this == session.body && session.threat != null && !session.handingTotem(session.now()))
                    session.combat.ready(session.now());
                else combat(easeAfter ? Beat.EASE : Beat.NONE, null);
            }
            if (posY < 1 || !Double.isFinite(posY) || !Double.isFinite(posX) || !Double.isFinite(posZ)) {
                session.recover(this);
            }
            if (ticksExisted % 20 == 0 && getHealth() < getMaxHealth()) setHealth(getHealth() + 2);
            if (isInWater() || handleLavaMovement()) getJumpHelper().setJumping();
            extinguish();
            setAir(300);
        }
        super.onLivingUpdate();
    }

    @Override
    public void setHealth(float hp) {
        super.setHealth(Float.isFinite(hp) ? Math.max(1, hp) : 1);
    }

    @Override
    public int getTotalArmorValue() {
        // Count her real armor without exposing a second vanilla equipment inventory to drops or renderers.
        return session != null && session.body == this ? session.bond.armor() : super.getTotalArmorValue();
    }

    private void wearArmor(DamageSource source, float damage) {
        if (source.isUnblockable() || damage <= 0 || session.bond.charm(LatteCharm.Kind.PRESERVE)) return;
        LattePack pack = session.bond.pack;
        // EntityCreature has no vanilla armor inventory. Charge each piece after its defense was counted.
        int wear = Math.max(1, (int) (damage / 4F));
        for (int slot = LattePack.BOOTS; slot <= LattePack.HEAD; slot++) {
            ItemStack stack = pack.getStackInSlot(slot);
            if (stack == null || !(stack.getItem() instanceof ItemArmor armor)) continue;
            if (armor instanceof ISpecialArmor special)
                special.damageArmor(this, stack, source, wear, slot - LattePack.BOOTS);
            else stack.damageItem(wear, this);
            if (pack.getStackInSlot(slot) == stack) pack.used(slot);
        }
    }

    @Override
    public boolean attackEntityFrom(DamageSource source, float damage) {
        if (worldObj.isRemote || retired || session == null || source == null || !(damage > 0)) return false;
        if (LatteWeapons.friendlyShot(source)) return false;
        if (source == DamageSource.outOfWorld || posY < 0) {
            session.recover(this);
            return false;
        }
        boolean trialDamage = this != session.body;
        if (hurtResistantTime > 0 || !session.hit(this, source, damage)) return false;
        hurtResistantTime = 7;
        hurtTime = maxHurtTime = 7;
        if (!trialDamage) {
            float amount = Float.isFinite(damage) ? damage : getMaxHealth();
            if ((source.isFireDamage() || source == DamageSource.fall) && session.bond.charm(LatteCharm.Kind.SCARF))
                amount *= .5F;
            if (LatteShield.block(this, source)) amount *= .5F;
            float taken = applyArmorCalculations(source, amount);
            wearArmor(source, amount);
            if (LatteService.assailant(source) != null) session.combat.injured(taken, session.now());
            setHealth(getHealth() - taken);
        }
        worldObj.setEntityState(this, (byte) 2);
        return true;
    }

    @Override
    protected void kill() {
        if (!worldObj.isRemote && session != null) session.recover(this);
    }

    @Override
    public void onDeath(DamageSource source) {
        if (!retired) {
            deathTime = 0;
            setHealth(getMaxHealth());
        }
    }

    @Override
    protected void onDeathUpdate() {
        onDeath(DamageSource.generic);
    }

    @Override
    public void setDead() {
        if (retired || session == null || worldObj.isRemote) super.setDead();
    }

    void retire() {
        retired = true;
        session = null;
        super.setDead();
    }

    @Override
    protected boolean interact(EntityPlayer player) {
        if (player.fishEntity != null && player.getHeldItem() != null
            && player.getHeldItem()
                .getItem() instanceof net.minecraft.item.ItemFishingRod)
            return false;
        if (player instanceof EntityPlayerMP human && session != null && session.body == this && style() != TABBY) {
            session.interact(human);
        }
        return true;
    }

    /** Passing minecarts may auto-board mobs. Only the owner's follow/stay order moves her between posts. */
    @Override
    public void mountEntity(Entity vehicle) {
        if (vehicle == null) super.mountEntity(null);
    }

    @Override
    public boolean allowLeashing() {
        return false;
    }

    // A personal sparring partner must neither shove bystanders nor be pushed off a telegraphed line.
    // Block collision and the vanilla hitbox are independent of these entity-to-entity impulses.
    @Override
    public boolean canBePushed() {
        return style() != TABBY && super.canBePushed();
    }

    @Override
    protected void collideWithNearbyEntities() {
        if (style() != TABBY) super.collideWithNearbyEntities();
    }

    // The vanilla collision can be initiated by either participant. Leave players on narrow ledges
    // and other companions at their seats. Hostile mobs, projectiles and block collisions still work.
    @Override
    protected void collideWithEntity(Entity other) {
        if (!(other instanceof EntityPlayer || other instanceof LatteActor)) super.collideWithEntity(other);
    }

    @Override
    public void applyEntityCollision(Entity other) {
        if (!(other instanceof EntityPlayer || other instanceof LatteActor)) super.applyEntityCollision(other);
    }

    @Override
    public void addVelocity(double x, double y, double z) {
        if (style() != TABBY) super.addVelocity(x, y, z);
    }

    @Override
    public boolean isAIEnabled() {
        return true;
    }

    @Override
    protected boolean canDespawn() {
        return false;
    }

    @Override
    public void travelToDimension(int dimension) {}

    @Override
    public boolean writeToNBTOptional(NBTTagCompound tag) {
        return false;
    }

    @Override
    public boolean writeMountToNBT(NBTTagCompound tag) {
        return false;
    }
}
