// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityCreature;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;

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
    private static final LattePose[] POSES = LattePose.values();

    transient LatteSession session;
    private boolean retired;
    private int fitted = -1;
    private int lastVisual;
    private ItemStack foodVisual;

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
            setHealth(getHealth() - applyArmorCalculations(source, amount));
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
