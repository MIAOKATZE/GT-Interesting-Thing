// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.DamageSource;
import net.minecraftforge.common.ForgeChunkManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.EntityEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;

import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteLedger.Bond;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.gtit.register.BlockRegistrar;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.registry.EntityRegistry;
import cpw.mods.fml.common.registry.GameRegistry;

/** Server-thread entry points. Only online owners have live actors and Forge tickets. */
public final class LatteService {

    private static final Map<UUID, LatteSession> ONLINE = new HashMap<>();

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
        BattlefieldMap ruins = new BattlefieldMap();
        GameRegistry.registerWorldGenerator(ruins, 845);
        MinecraftForge.EVENT_BUS.register(ruins);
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
        for (LatteSession s : ONLINE.values()) s.close();
        ONLINE.clear();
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
        if (ledger.find(p.getUniqueID()) != null) {
            say(p, "already");
            return;
        }
        Bond b = ledger.adopt(p.getUniqueID());
        if (b == null) return;
        if (!p.worldObj.setBlockToAir(x, y, z)) {
            ledger.rollback(b);
            return;
        }
        b.place(p.dimension, x + 0.5, y, z + 0.5);
        LatteSession s = attach(p, b, true);
        // A chat row would occupy the same space as her first greeting on smaller HUDs.
        if (!b.mounted) say(p, "adopt");
        s.act(LattePose.HELLO, 48, Cue.WELCOME);
    }

    private static LatteSession attach(EntityPlayerMP p, Bond b, boolean openingBox) {
        LatteSession old = ONLINE.remove(b.owner);
        if (old != null) old.close();
        LatteSession session = new LatteSession(p, b);
        ONLINE.put(b.owner, session);
        if (openingBox && LatteLanding.free(p.worldObj, b.x, b.y, b.z, b.growth.form(), null)) {
            session.appear(p.worldObj, b.x, b.y, b.z);
            if (session.body != null) {
                session.body.faceEntity(p, 180, 30);
                session.body.rotationYawHead = session.body.renderYawOffset = session.body.rotationYaw;
                return session;
            }
        }
        session.restore();
        return session;
    }

    static LattePack forSave(Bond bond) {
        LatteSession s = ONLINE.get(bond.owner);
        return s != null && s.bond == bond ? LatteContainer.forSave(s) : bond.pack;
    }

    static LatteSession active(EntityPlayerMP p) {
        LatteSession s = ONLINE.get(p.getUniqueID());
        return s != null && s.owner == p ? s : null;
    }

    static LatteSession session(EntityPlayer owner) {
        return owner instanceof EntityPlayerMP player ? active(player) : null;
    }

    static void visit(EntityPlayerMP p, int x, int z) {
        LatteSession s = active(p);
        if (s == null) say(p, "no_cat");
        else if (!s.growth.ready()) say(p, "busy");
        else s.visit(x, z);
    }

    static void request(EntityPlayerMP p, Action verb) {
        LatteSession s = active(p);
        if (s != null && p.isEntityAlive()) s.request(verb);
        else if (verb == Action.OPEN) say(p, "no_cat");
    }

    static void connect(EntityPlayer player) {
        if (!(player instanceof EntityPlayerMP p) || p instanceof FakePlayer) return;
        LatteLedger ledger = LatteLedger.get(p.worldObj);
        if (!ledger.available()) {
            say(p, "unavailable");
            return;
        }
        Bond b = ledger.find(p.getUniqueID());
        if (b != null) attach(p, b, false);
    }

    @SubscribeEvent
    public void login(PlayerEvent.PlayerLoggedInEvent e) {
        connect(e.player);
    }

    @SubscribeEvent
    public void respawn(PlayerEvent.PlayerRespawnEvent e) {
        connect(e.player);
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
            s.close();
            ONLINE.remove(p.getUniqueID(), s);
        }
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
        if (event.entity instanceof LatteActor actor && !actor.worldObj.isRemote
            && !actor.isDead
            && actor.session != null
            && actor.session.body == actor) {
            actor.session.enteredChunk(event.newChunkX, event.newChunkZ);
        }
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || ONLINE.isEmpty()) return;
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
        if (event.entityLiving.worldObj.isRemote || event.ammount <= 0 || event.source == null) return;
        if (event.entityLiving instanceof EntityPlayerMP p) {
            LatteSession s = active(p);
            if (s != null) s.worry(event.source, event.ammount);
        } else if (event.source.getEntity() instanceof EntityPlayerMP p) {
            LatteSession s = active(p);
            if (s != null) s.joined(event.entityLiving);
        } else if (event.source.getEntity() instanceof LatteActor actor && actor.session != null
            && actor.session.body == actor) {
                actor.session.sharedHit(event.entityLiving);
            }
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
        if (s != null && p.posY >= 0 && (s.battle.spare(e.source) || s.rescue(e.source))) {
            e.setCanceled(true);
            return;
        }
        // A normal death clears the inventory before ticking its container. Recovering the cursor afterwards
        // would write to a discarded player. Close both ends now, even if a later handler grants a second chance.
        if (p.openContainer instanceof LatteContainer) {
            if (p.playerNetServerHandler == null) p.closeContainer();
            else p.closeScreen();
        }
    }
}
