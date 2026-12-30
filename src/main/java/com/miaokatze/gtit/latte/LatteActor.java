// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import java.util.regex.Pattern;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityCreature;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;
import net.minecraftforge.common.ISpecialArmor;

import com.miaokatze.gtit.latte.LatteGrowth.Form;

import gregtech.mixin.interfaces.accessors.PotionAccessor;

/**
 * A temporary projection of a bond. No equipment drops, vanilla breeding, despawn, portal cloning or chunk NBT.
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

    private static final int VANILLA_HEALTH = 6;
    private static final int STYLE = 20;
    private static final int POSE = 21;
    private static final int BODY = 22;
    private static final int OWNER = 23;
    private static final int SERVING = 24;
    private static final int BOX_TURN = 25;
    private static final int COMBAT = 26;
    private static final int HELD = 27;
    // A gesture belongs to the actor, not to a particular viewer's first frame.
    private static final int AID = 28;
    private static final LattePose[] POSES = LattePose.values();
    private static final Beat[] BEATS = Beat.values();
    private static final Grip[] GRIPS = Grip.values();

    transient LatteSession session;
    transient LatteGuard guard;
    private boolean retired;
    private int fitted = -1;
    private int lastVisual;
    private ItemStack foodVisual;
    private Beat beat = Beat.NONE;
    private int combatStart, combatEnd, sequence;
    private boolean easeAfter;
    private ItemStack showing;
    private int aidEnd;

    public LatteActor(World world) {
        super(world);
        isImmuneToFire = true;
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
        dataWatcher.addObject(AID, 0);
    }

    void bind(LatteSession owner, boolean tabby) {
        session = owner;
        identify(owner.bond, tabby);
    }

    void bind(LatteGuard guard) {
        this.guard = guard;
        identify(guard.bond, false);
    }

    private void identify(LatteLedger.Bond bond, boolean tabby) {
        dataWatcher.updateObject(OWNER, bond.owner.toString());
        style(
            tabby ? TABBY
                : bond.growth.appearance()
                    .ordinal(),
            tabby ? TABBY
                : bond.growth.form()
                    .ordinal());
    }

    Form form() {
        if (session != null) return session.growth.form();
        if (guard != null) return guard.bond.growth.form();
        return LatteGrowth.read(Form.values(), trainingStyle());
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

    void arrival(boolean sheltered, EntityLivingBase foe) {
        gesture(sheltered ? 2 : 1, foe);
    }

    void arrivalTarget(EntityLivingBase foe) {
        int signal = dataWatcher.getWatchableObjectInt(AID);
        if (signal != 0) dataWatcher.updateObject(AID, LatteAid.turn(signal, bearing(foe)));
    }

    void interpose(EntityLivingBase foe) {
        gesture(3, foe);
    }

    void relief() {
        gesture(4, null);
    }

    private float bearing(EntityLivingBase foe) {
        if (foe == null) return Float.NaN;
        return (float) Math.toDegrees(Math.atan2(posX - foe.posX, foe.posZ - posZ)) - rotationYaw;
    }

    private void gesture(int kind, EntityLivingBase foe) {
        aidEnd = ticksExisted + LatteAid.duration(kind);
        dataWatcher.updateObject(AID, LatteAid.signal(kind, worldObj.getTotalWorldTime(), bearing(foe)));
    }

    public int aidKind() {
        return dataWatcher.getWatchableObjectInt(AID) & 7;
    }

    public int aidAge() {
        int signal = dataWatcher.getWatchableObjectInt(AID);
        return signal == 0 ? -1 : LatteAid.age(signal, worldObj.getTotalWorldTime());
    }

    public float aidTurn() {
        return LatteAid.degrees(dataWatcher.getWatchableObjectInt(AID));
    }

    public boolean aidAlert() {
        return LatteAid.hasTarget(dataWatcher.getWatchableObjectInt(AID));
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
        if (showing != item || next == Beat.RELEASE && combatGrip() == Grip.CROSSBOW || combatGrip() == Grip.GUN) {
            showing = item;
            updateDisplay(item);
        }
        Grip grip = item == null ? Grip.EMPTY
            : next == Beat.EASE ? combatGrip() : next == Beat.GUARD ? Grip.SHIELD : grip(LatteWeapons.kind(item));
        int state = Math.max(0, Math.min(255, windup)) << 8 | grip.ordinal() << 4 | next.ordinal();
        dataWatcher.updateObject(COMBAT, next == Beat.NONE ? 0 : ++sequence << 16 | state);
    }

    static Grip grip(LatteWeapons.Kind kind) {
        return switch (kind) {
            case BOW, SHORT, LONG -> Grip.BOW;
            case CROSS -> Grip.CROSSBOW;
            case KNIFE, STAR, SPEAR -> Grip.THROW;
            case CORE, GTMD -> Grip.GUN;
            default -> kind.gun() ? Grip.GUN : Grip.BLADE;
        };
    }

    /** A new round, bolt or charge receipt changes the model, without restarting the whole action. */
    void syncGun(ItemStack item) {
        if (item != null && showing == item && combatGrip() == Grip.GUN) updateDisplay(item);
    }

    private void updateDisplay(ItemStack item) {
        ItemStack icon = displayItem(item);
        if (!ItemStack.areItemStacksEqual(icon, combatItem())) dataWatcher.updateObject(HELD, icon);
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
            NBTTagCompound visible = gunAppearance(key, item.getTagCompound());
            if (visible != null) icon.setTagCompound(visible);
        }
        return icon;
    }

    private static final String[] STEAM_STATE = { "mode", "magazine", "reserve", "loadedType", "ammoType", "heat",
        "hot", "beamTicks", "spentCell", "shotInterval", "spin", "inFlight", "swappingFeed" };
    private static final String[] DOMINION_STATE = { "magazine", "chamber", "capacity", "inventoryFeed",
        "magazineCarryover", "splitChamber", "reloading", "heldReloadTick", "heldReloadOwner", "heldReloadTicks",
        "heldShotTime", "heldShotOwner", "heldShotLast", "heldShotBloom", "heldActionOwner", "heldDrawTick",
        "heldDryTick", "manualCycleStart", "manualCycleTicks", "manualCycleOwner", "manualCycleSlot", "automaticCycle",
        "roundPhase", "roundStarted", "roundTicks", "cylinderRemaining", "cylinderReloadMissing", "cylinderReloadEmpty",
        "cylinderReloadClosing", "cylinderReloadCloseTick", "pumpSpentCase", "pumpCaseAt", "pumpCaseOwner",
        "pumpCaseSlot", "backpackFeedState", "backpackFeedStart", "heat", "overheated", "heatMaximum", "charge",
        "steamDrawPaid", "steamDrawReleased", "steamDrawFraction", "steamDrawCancelled", "steamDrawCancelFrom",
        "steamArrowReady", "steamLoomShot", "steamLoomService", "steamLoomServiceStart" };
    private static final String[] PART_SLOTS = { "scope", "stock", "muzzle", "grip", "laser", "extended_mag",
        "backstrap", "cheek", "iron", "rail", "barrel", "forend", "pod" };
    private static final Pattern PACK_ID = Pattern
        .compile("[a-z0-9_.-]+:(?!\\.{1,2}(?:/|$))[a-z0-9_.-]+(?:/(?!\\.{1,2}(?:/|$))[a-z0-9_.-]+)*");
    private static final Pattern TOKEN = Pattern.compile("[a-zA-Z0-9_.-]{1,64}");

    /** Public model state only. Never copy serialized attachments, reserve items or payment records. */
    static NBTTagCompound gunAppearance(String key, NBTTagCompound tag) {
        if ("gtmd:modern_kinetic_gun".equals(key)) {
            String id = tag.getString("GunId");
            if (!validId(id)) return null;
            NBTTagCompound visible = new NBTTagCompound();
            visible.setString("GunId", id);
            numbers(
                tag,
                visible,
                "gttaczPartsInitialized",
                "ZoomLevel",
                "LaserOff",
                "LampOn",
                "LaserColor",
                "gttaczSteamArrow",
                "gttaczLoomBolts");
            parts(tag, visible, "Attachments");
            parts(tag, visible, "SlotAdapters");
            if (validId(tag.getString("gtmdRound"))) visible.setString("gtmdRound", tag.getString("gtmdRound"));
            if (validId(tag.getString("gtmdAuxRound")))
                visible.setString("gtmdAuxRound", tag.getString("gtmdAuxRound"));
            if (tag.hasKey("gttaczCombat", 10)) {
                NBTTagCompound data = tag.getCompoundTag("gttaczCombat"), state = new NBTTagCompound();
                numbers(data, state, DOMINION_STATE);
                token(data, state, "mode");
                token(data, state, "heldReloadClip");
                visible.setTag("gttaczCombat", state);
            }
            return visible;
        }
        if (key == null || !key.startsWith("gtsr:") || !tag.hasKey("gtsr.weapon", 10)) return null;
        NBTTagCompound visible = new NBTTagCompound(), state = new NBTTagCompound();
        numbers(tag.getCompoundTag("gtsr.weapon"), state, STEAM_STATE);
        visible.setTag("gtsr.weapon", state);
        return visible;
    }

    private static boolean validId(String id) {
        return id.length() <= 128 && PACK_ID.matcher(id)
            .matches();
    }

    private static void token(NBTTagCompound data, NBTTagCompound state, String key) {
        String value = data.getString(key);
        if (TOKEN.matcher(value)
            .matches()) state.setString(key, value);
    }

    private static void parts(NBTTagCompound tag, NBTTagCompound visible, String key) {
        if (!tag.hasKey(key, 10)) return;
        NBTTagCompound source = tag.getCompoundTag(key), ids = new NBTTagCompound();
        for (String slot : PART_SLOTS) {
            if (!source.hasKey(slot, 8)) continue;
            String id = source.getString(slot);
            // An explicit empty slot suppresses the pack's factory part.
            if (id.isEmpty() || validId(id)
                || "SlotAdapters".equals(key) && TOKEN.matcher(id)
                    .matches())
                ids.setString(slot, id);
        }
        visible.setTag(key, ids);
    }

    private static void numbers(NBTTagCompound source, NBTTagCompound visible, String... keys) {
        for (String key : keys) {
            if (!source.hasKey(key, 99) || !Double.isFinite(source.getDouble(key))) continue;
            if ("magazine".equals(key) || "reserve".equals(key))
                visible.setInteger(key, Math.max(0, source.getInteger(key)));
            else visible.setTag(
                key,
                source.getTag(key)
                    .copy());
        }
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
            if (retired) return;
            if (session == null && guard == null || session != null && session.body != this && style() != TABBY) {
                retire();
                return;
            }
            if (aidEnd != 0 && ticksExisted - aidEnd >= 0) {
                aidEnd = 0;
                dataWatcher.updateObject(AID, 0);
            }
            if (beat != Beat.NONE && ticksExisted - combatEnd >= 0) {
                if (session != null && this == session.body
                    && session.threat != null
                    && !session.handingTotem(session.now())) session.combat.ready(session.now());
                else combat(easeAfter ? Beat.EASE : Beat.NONE, null);
            }
            if (posY < 1 || !Double.isFinite(posY) || !Double.isFinite(posX) || !Double.isFinite(posZ)) {
                escape();
                return;
            }
            if (guard != null && (!guard.tick(this) || retired)) return;
            if (isInWater()) getJumpHelper().setJumping();
        }
        super.onLivingUpdate();
    }

    @Override
    public void setHealth(float hp) {
        float max = getMaxHealth();
        if (Float.isFinite(max) && max > 0) super.setHealth(max);
        else dataWatcher.updateObject(VANILLA_HEALTH, (float) SharedMonsterAttributes.maxHealth.getDefaultValue());
    }

    /** Some damage sources write the vanilla health watcher directly, bypassing setHealth. */
    @Override
    public void func_145781_i(int key) {
        super.func_145781_i(key);
        if (key != VANILLA_HEALTH || retired || worldObj == null || worldObj.isRemote) return;
        float health = getHealth();
        if (!(health > 0) || !Float.isFinite(health) || health != getMaxHealth()) setHealth(getMaxHealth());
    }

    @Override
    public boolean isEntityInvulnerable() {
        return style() != TABBY;
    }

    @Override
    public boolean canAttackWithItem() {
        return style() == TABBY;
    }

    @Override
    public boolean isPotionApplicable(PotionEffect effect) {
        if (effect == null) return false;
        int id = effect.getPotionID();
        return id >= 0 && id < Potion.potionTypes.length
            && Potion.potionTypes[id] instanceof PotionAccessor potion
            && !potion.gt5u$isBadEffect()
            && super.isPotionApplicable(effect);
    }

    @Override
    public void addPotionEffect(PotionEffect effect) {
        super.addPotionEffect(effect);
        // Health Boost can raise the maximum without touching the health watcher.
        if (!worldObj.isRemote && getHealth() != getMaxHealth()) setHealth(getMaxHealth());
    }

    @Override
    public void setFire(int seconds) {}

    @Override
    protected void setOnFireFromLava() {
        escape();
    }

    /** Vanilla invokes this only while submerged and unable to breathe. Leave swimming and respiration intact. */
    @Override
    protected int decreaseAirSupply(int air) {
        int next = super.decreaseAirSupply(air);
        if (next > 0) return next;
        escape();
        return 300;
    }

    private void escape() {
        if (worldObj.isRemote || retired) return;
        if (guard != null) guard.rescue(this);
        else if (session != null && (session.body == this || style() == TABBY)) session.recover(this);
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
        // Unbreaking iterates once per point of durability, even for an extreme incoming hit.
        int wear = Math.max(1, (int) (Math.min(damage, getMaxHealth()) / 4F));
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
        if (worldObj.isRemote || retired || source == null) return false;
        if (source == DamageSource.outOfWorld || source == DamageSource.inWall
            || source == DamageSource.lava
            || source == DamageSource.drown
            || posY < 0) {
            escape();
            return false;
        }
        if (session == null || !(damage > 0) || LatteWeapons.friendlyShot(source)) return false;
        boolean trialDamage = style() == TABBY;
        if (!trialDamage && (session.body != this || source.isFireDamage() || LatteWeapons.playerHit(source)))
            return false;
        if (hurtResistantTime > 0 && (trialDamage || !session.leavingPost())) return false;
        if (!session.hit(this, source, damage)) return false;
        hurtResistantTime = 7;
        hurtTime = maxHurtTime = 7;
        if (!trialDamage) {
            float amount = Float.isFinite(damage) ? damage : getMaxHealth();
            if (LatteShield.block(this, source)) amount *= .5F;
            float taken = applyArmorCalculations(source, amount);
            wearArmor(source, amount);
            if (LatteService.assailant(source) != null) session.combat.injured(taken, session.now());
        }
        worldObj.setEntityState(this, (byte) 2);
        if (!trialDamage && session != null) session.dislodge(this);
        return true;
    }

    @Override
    protected void kill() {
        escape();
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
        if (retired || session == null && guard == null || worldObj.isRemote) super.setDead();
        // An external forced removal may still erase the entity from the world after this call returns.
        else if (guard != null && guard.owns(this)) guard.checkRemoval();
    }

    void retire() {
        retired = true;
        session = null;
        guard = null;
        super.setDead();
    }

    @Override
    public boolean shouldRenderInPass(int pass) {
        return !isDead && super.shouldRenderInPass(pass);
    }

    @Override
    protected boolean interact(EntityPlayer player) {
        if (style() != TABBY && !owner().equals(
            player.getUniqueID()
                .toString())) {
            if (player instanceof EntityPlayerMP human && human.isSneaking()) LatteChannel.visit(human, this);
            return true;
        }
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
