// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.ForgeChunkManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.EntityEvent;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerUseItemEvent;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.ExplosionEvent;
import net.minecraftforge.event.world.WorldEvent;

import com.github.bsideup.jabel.Desugar;
import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteChannel.Topic;
import com.miaokatze.gtit.latte.LatteLedger.Bond;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.gtit.register.BlockRegistrar;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.registry.EntityRegistry;

/** Only online owners have a player session and a Forge ticket. */
public final class LatteService {

    private static final Map<UUID, LatteSession> ONLINE = new HashMap<>();

    // LivingHurt is before absorption. Correlate each target only until its next hit or tick end.
    private static final Map<EntityLivingBase, Impact> IMPACTS = new IdentityHashMap<>();

    @Desugar
    private record Impact(LatteSession session, float before, boolean owner) {

        void resolve(EntityLivingBase victim) {
            if (victim.getHealth() >= before || session.body == null
                || session.bond.stay
                || session.growth.trial.busy()
                || !session.engaged(victim)
                || victim.worldObj != session.owner.worldObj
                || !session.owner.isEntityAlive()) return;
            if (owner) session.trust(victim, true, session.now());
            else session.sharedHit(victim);
        }
    }

    private LatteService() {}

    public static void install() {
        LatteService events = new LatteService();
        EntityRegistry.registerModEntity(
            LatteActor.class,
            "Latte",
            1902,
            GTInterestingThing.instance,
            LatteActor.TRACKING_RANGE,
            2,
            true);
        // Tickets are leases, not save state. A reconnected owner gets a new lease at her actual position.
        ForgeChunkManager.setForcedChunkLoadingCallback(
            GTInterestingThing.instance,
            (tickets, world) -> {
                for (ForgeChunkManager.Ticket ticket : tickets) ForgeChunkManager.releaseTicket(ticket);
            });
        LatteChannel.install();
        LatteHandbook.init();
        LatteWeapons.install();
        FMLCommonHandler.instance()
            .bus()
            .register(events);
        MinecraftForge.EVENT_BUS.register(events);
    }

    public static void close() {
        for (LatteSession s : ONLINE.values()) disconnect(s);
        ONLINE.clear();
        LatteGuard.clear();
        IMPACTS.clear();
    }

    static void say(EntityPlayer player, String key, Object... args) {
        player.addChatMessage(new ChatComponentTranslation("gtit.latte." + key, args));
    }

    static void adopt(EntityPlayerMP p, int x, int y, int z) {
        if (p instanceof FakePlayer || p.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) > 64
            || p.worldObj.getBlock(x, y, z) != BlockRegistrar.latteBox) return;
        LatteLedger ledger = LatteLedger.get(p.worldObj);
        if (!ledger.available()) {
            say(p, "unavailable");
            return;
        }
        if (ledger.find(p.getUniqueID()) != null || ONLINE.containsKey(p.getUniqueID())) {
            say(p, "already");
            return;
        }
        World world = p.worldObj;
        if (!LatteLanding.canOpen(world, x, y, z)) {
            say(p, "box_space");
            return;
        }
        int meta = world.getBlockMetadata(x, y, z);
        Bond b = ledger.adopt(p.getUniqueID());
        if (b == null) return;
        b.online(p.getCommandSenderName());
        LatteSession session = null;
        boolean attempted = false;
        boolean committed = false;
        try {
            if (world.getBlock(x, y, z) != BlockRegistrar.latteBox) return;
            // setBlockToAir mutates the chunk before notifying neighbours, which may throw.
            attempted = true;
            if (!world.setBlockToAir(x, y, z)) return;
            b.place(p.dimension, x + .5, y, z + .5);
            // A neighbour may react to removal, or a mod may cancel EntityJoinWorldEvent.
            if (p.worldObj != world || !p.isEntityAlive()
                || world.getBlock(x, y, z) != Blocks.air
                || !LatteLanding.free(world, b.x, b.y, b.z, b.growth.form(), null)) return;
            session = new LatteSession(p, b);
            if (!session.unbox(world, meta) || world.getBlock(x, y, z) != Blocks.air
                || !p.isEntityAlive()
                || p.worldObj != world
                || ONLINE.putIfAbsent(b.owner, session) != null) return;
            committed = true;
        } catch (RuntimeException failure) {
            GTInterestingThing.LOG.error("Cannot open Latte's box for {}", b.owner, failure);
        } finally {
            if (!committed) {
                try {
                    ledger.rollback(b);
                    if (session != null) session.close();
                } finally {
                    if (attempted) restoreBox(p, world, x, y, z, meta);
                }
                say(p, "box_retry");
            }
        }
        if (committed) session.act(LattePose.EMERGE, LattePose.EMERGE_TICKS, Cue.SYNC);
    }

    private static void restoreBox(EntityPlayerMP p, World world, int x, int y, int z, int meta) {
        if (world.getBlock(x, y, z) == Blocks.air) {
            try {
                world.setBlock(x, y, z, BlockRegistrar.latteBox, meta, 3);
            } catch (RuntimeException failure) {
                GTInterestingThing.LOG.error("Neighbour update failed while restoring a cat box", failure);
            }
        }
        if (world.getBlock(x, y, z) == BlockRegistrar.latteBox) return;
        // Never overwrite an intervening block. The orientation belongs to the world, not the item.
        ItemStack returned = new ItemStack(BlockRegistrar.latteBox);
        if (!p.inventory.addItemStackToInventory(returned)) p.dropPlayerItemWithRandomChoice(returned, false);
    }

    static boolean attached(LatteSession s, EntityPlayerMP p, Bond b) {
        return s != null && s.owner == p
            && s.bond == b
            && !LatteSession.missing(s.body)
            && s.body.session == s
            && (b.stay || s.body.worldObj == p.worldObj);
    }

    private static void attach(EntityPlayerMP p, Bond b, boolean respawn) {
        LatteGuard.dismiss(b.owner);
        // A duplicate login must not close the handbook or replace an already tracked live actor.
        if (!respawn && attached(ONLINE.get(b.owner), p, b)) return;
        LatteSession old = ONLINE.remove(b.owner);
        if (old != null) old.close();
        b.online(p.getCommandSenderName());
        LatteSession session = new LatteSession(p, b);
        ONLINE.put(b.owner, session);
        session.restore();
    }

    static LattePack forSave(Bond bond) {
        LatteSession s = ONLINE.get(bond.owner);
        return s != null && s.bond == bond ? LatteContainer.forSave(s) : bond.pack;
    }

    static LatteSession active(EntityPlayerMP p) {
        LatteSession s = ONLINE.get(p.getUniqueID());
        return s != null && s.owner == p ? s : null;
    }

    static boolean online(UUID owner) {
        return ONLINE.containsKey(owner);
    }

    static LatteSession session(EntityPlayer owner) {
        return owner instanceof EntityPlayerMP player ? active(player) : null;
    }

    static void request(EntityPlayerMP p, Action verb) {
        LatteSession s = active(p);
        if (s != null && p.isEntityAlive()) s.request(verb);
        else if (verb == Action.OPEN) say(p, "no_cat");
    }

    static void connect(EntityPlayer player) {
        connect(player, false);
    }

    private static void connect(EntityPlayer player, boolean respawn) {
        if (!(player instanceof EntityPlayerMP p) || p instanceof FakePlayer) return;
        LatteLedger ledger = LatteLedger.get(p.worldObj);
        if (!ledger.available()) {
            say(p, "unavailable");
            return;
        }
        Bond b = ledger.find(p.getUniqueID());
        if (b != null) attach(p, b, respawn);
    }

    @SubscribeEvent
    public void login(PlayerEvent.PlayerLoggedInEvent e) {
        connect(e.player);
    }

    @SubscribeEvent
    public void respawn(PlayerEvent.PlayerRespawnEvent e) {
        connect(e.player, true);
    }

    @SubscribeEvent
    public void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.player instanceof EntityPlayerMP p) {
            // A lost connection skips C0D. Closing the session settles the cursor before vanilla saves the player.
            detach(p);
        }
    }

    /** Settle the cursor through the real server container while the inventory and session still belong together. */
    public static void closeHandbook(EntityPlayerMP player) {
        if (player.openContainer instanceof LatteContainer) player.closeContainer();
    }

    static void detach(EntityPlayerMP p) {
        LatteSession s = active(p);
        if (s != null) {
            try {
                disconnect(s);
            } finally {
                if (ONLINE.remove(p.getUniqueID(), s)) LatteGuard.watch(s.bond);
            }
        }
    }

    private static void disconnect(LatteSession s) {
        // Capture before releasing the online actor. A manual post and a totem return own their original coordinates.
        Entity at = LatteSession.missing(s.body) ? s.owner : s.body;
        s.bond.park(at.dimension, at.posX, at.posY, at.posZ, at.rotationYaw);
        s.close();
    }

    @SubscribeEvent
    public void loading(WorldEvent.Load event) {
        if (event.world.isRemote || event.world instanceof WorldServer) event.world.addWorldAccess(new LatteTracking());
        if (event.world instanceof WorldServer world && world.provider.dimensionId == 0) LatteLedger.get(world)
            .restorePosts();
    }

    @SubscribeEvent
    public void loaded(ChunkEvent.Load event) {
        if (!(event.world instanceof WorldServer world)) return;
        int cx = event.getChunk().xPosition, cz = event.getChunk().zPosition;
        LatteSession.loaded(world, cx, cz);
        LatteGuard.loaded(world, cx, cz);
    }

    @SubscribeEvent
    public void unloaded(ChunkEvent.Unload event) {
        if (event.world instanceof WorldServer world)
            LatteGuard.unloaded(world, event.getChunk().xPosition, event.getChunk().zPosition);
    }

    @SubscribeEvent
    public void unloading(WorldEvent.Unload event) {
        if (event.world instanceof WorldServer world) LatteGuard.unloaded(world);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void preventAttack(AttackEntityEvent event) {
        if (event.target instanceof LatteActor actor && actor.style() != LatteActor.TABBY) event.setCanceled(true);
    }

    // Vanilla pushes explosion victims even when the entity rejects the damage.
    @SubscribeEvent
    public void blast(ExplosionEvent.Detonate event) {
        if (event.world.isRemote) return;
        boolean player = event.explosion.getExplosivePlacedBy() instanceof EntityPlayer;
        event.getAffectedEntities()
            .removeIf(
                entity -> entity instanceof LatteActor actor && actor.style() != LatteActor.TABBY
                    && (player || actor.guard != null));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void joining(EntityJoinWorldEvent event) {
        if (event.world.isRemote || !(event.entity instanceof LatteActor actor) || actor.style() == LatteActor.TABBY)
            return;
        // Reject copies made from NBT, obsolete projections and stale queued world insertions.
        if (actor.guard != null ? actor.guard.owns(actor) : actor.session != null && actor.session.body == actor)
            return;
        actor.retire();
        event.setCanceled(true);
    }

    /** Only the task evaluator supplies a party snapshot. BQ sync, joins and gift claims cannot earn these entries. */
    public static void technology(EntityPlayer player, Iterable<UUID> members, boolean shared, int tier) {
        if (tier == 0 || player instanceof FakePlayer || player.worldObj.isRemote) return;
        LatteLedger ledger = LatteLedger.get(player.worldObj);
        for (UUID id : members) {
            Bond bond = ledger.find(id);
            if (bond == null || !bond.life.technology(tier, shared)) continue;
            bond.changed();
            LatteSession session = ONLINE.get(id);
            if (session != null && session.owner.openContainer instanceof LatteContainer)
                session.send(LatteChannel.Cue.SYNC);
        }
    }

    @SubscribeEvent
    public void crafted(PlayerEvent.ItemCraftedEvent e) {
        if (e.crafting == null || e.crafting.stackSize <= 0 || e.player instanceof FakePlayer) return;
        LatteSession s = session(e.player);
        if (s == null) return;
        if ("gregtech:gt.blockmachines"
            .equals(net.minecraft.item.Item.itemRegistry.getNameForObject(e.crafting.getItem()))
            && s.bond.life.hull(e.crafting.getItemDamage())) {
            s.bond.changed();
            if (s.owner.openContainer instanceof LatteContainer) s.send(LatteChannel.Cue.SYNC);
        }
        s.observe(Topic.CRAFT);
    }

    @SubscribeEvent
    public void smelted(PlayerEvent.ItemSmeltedEvent e) {
        if (e.smelting != null && e.smelting.stackSize > 0) observe(e.player, Topic.SMELT);
    }

    @SubscribeEvent
    public void ate(PlayerUseItemEvent.Finish e) {
        if (e.item != null && e.item.getItem() instanceof net.minecraft.item.ItemFood)
            observe(e.entityPlayer, Topic.SNACK);
    }

    private static void observe(EntityPlayer player, Topic topic) {
        if (!(player instanceof EntityPlayerMP p) || p instanceof FakePlayer) return;
        LatteSession session = active(p);
        if (session != null) session.observe(topic);
    }

    @SubscribeEvent
    public void dimension(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.player instanceof EntityPlayerMP p) {
            LatteSession s = active(p);
            if (s != null) {
                s.leaveArena();
                s.restore();
            }
        }
    }

    @SubscribeEvent
    public void enteredChunk(EntityEvent.EnteringChunk event) {
        if (!(event.entity instanceof LatteActor actor) || actor.worldObj.isRemote || actor.isDead) return;
        if (actor.guard != null) actor.guard.enteredChunk(event.newChunkX, event.newChunkZ);
        else if (actor.session != null && actor.session.body == actor)
            actor.session.enteredChunk(event.newChunkX, event.newChunkZ);
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        if (!IMPACTS.isEmpty()) {
            IMPACTS.forEach((victim, impact) -> impact.resolve(victim));
            IMPACTS.clear();
        }
        if (ONLINE.isEmpty()) return;
        // On 1.7.10 the MP player update is also driven by movement packets. A burst of packets must not
        // repeat a bite, a shot or a second of growth. Advance only real, connected owners on the server clock.
        for (Object player : MinecraftServer.getServer()
            .getConfigurationManager().playerEntityList) {
            if (!(player instanceof EntityPlayerMP p) || !p.isEntityAlive()) continue;
            LatteSession s = active(p);
            if (s != null) s.tick();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void hurt(LivingHurtEvent event) {
        EntityLivingBase victim = event.entityLiving;
        if (victim.worldObj.isRemote) return;
        Impact previous = IMPACTS.remove(victim);
        if (previous != null) previous.resolve(victim);
        if (event.ammount <= 0 || event.source == null) return;
        if (victim instanceof EntityPlayerMP p) {
            LatteSession s = active(p);
            if (s != null) s.worry(event.source, event.ammount);
            return;
        }
        LatteSession s;
        boolean owner;
        if (event.source.getEntity() instanceof EntityPlayerMP p) {
            s = active(p);
            if (s == null) return;
            owner = true;
            s.joined(victim);
        } else if (event.source.getEntity() instanceof LatteActor actor && actor.session != null
            && actor.session.body == actor) {
                s = actor.session;
                owner = false;
            } else return;
        if (s.engaged(victim) && LatteWeapons.opponent(s, victim))
            IMPACTS.put(victim, new Impact(s, victim.getHealth(), owner));
    }

    /** She can notice an environmental injury without intervening in how the hazard kills. */
    static boolean noticeable(DamageSource source) {
        return ordinary(source) || source == DamageSource.inFire
            || source == DamageSource.onFire
            || source == DamageSource.lava
            || source == DamageSource.drown
            || source == DamageSource.inWall
            || source == DamageSource.cactus;
    }

    static boolean ordinary(DamageSource source) {
        if (source == null || source.canHarmInCreative()
            || source.isDamageAbsolute()
            || source == DamageSource.outOfWorld
            || source == DamageSource.generic) return false;
        return source == DamageSource.fall || source == DamageSource.fallingBlock
            || source == DamageSource.anvil
            || assailant(source) != null;
    }

    /** Use this hit's attribution only. A previous attacker in the combat log did not necessarily cause a fall. */
    static EntityLivingBase assailant(DamageSource source) {
        Entity attacker = source.getEntity();
        Entity direct = source.getSourceOfDamage();
        if (attacker instanceof EntityPlayer || attacker instanceof LatteActor
            || direct instanceof EntityPlayer
            || direct instanceof LatteActor) return null;
        Entity shooter = LatteWeapons.shooter(direct);
        if (shooter instanceof EntityPlayer || shooter instanceof LatteActor) return null;
        if (attacker instanceof EntityLivingBase living) return living;
        return source.isProjectile() && shooter instanceof EntityLivingBase living ? living : null;
    }

    // Cancel before HIGH inventory/grave handlers publish a death for a rescued owner.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void death(LivingDeathEvent e) {
        if (!(e.entityLiving instanceof EntityPlayerMP p)) return;
        LatteSession s = active(p);
        if (s != null && p.posY >= 0) {
            if (s.battle.spare(e.source)) {
                e.setCanceled(true);
                return;
            }
            if (s.rescue(e.source, e)) return;
        }
        // A normal death clears the inventory before ticking its container. Recovering the cursor afterwards
        // would write to a discarded player. Close both ends now, even if a later handler grants a second chance.
        if (p.openContainer instanceof LatteContainer) {
            if (p.playerNetServerHandler == null) p.closeContainer();
            else p.closeScreen();
        }
    }
}
