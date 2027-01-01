// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import java.util.Map;
import java.util.Queue;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;

import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LatteGrowth.Trial;
import com.miaokatze.gtit.latte.LatteLedger.Bond;
import com.miaokatze.gtit.util.ServerTaskScheduler;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;

/** Private owner views and separate public cards. Clients submit a verb or a cursor check, never item NBT or stats. */
public final class LatteChannel {

    public enum Action {

        OPEN,
        PET,
        FEED,
        FOLLOW,
        STAY,
        MOUNT,
        VOICE,
        CAMERA,
        TRAIN_POWER,
        TRAIN_GUARD,
        TRAIN_AGILITY,
        SOLDIER,
        CLUE,
        DUET,
        WITHDRAW,
        EQUIP,
        CHARM,
        BOOTS,
        LEGS,
        CHEST,
        HELMET,
        WAVE,
        BOW,
        STRETCH,
        POSE,
        RECALL,
        PICKUP,
        GROW,
        COMPANION,
        UNPIN,
        PIN_KITTEN,
        PIN_COMPANION,
        PIN_SOLDIER,
        TALK,
        INTERACT,
        RESPOND,
        SAVE_PAGE,
        REMOVE_PAGE,
        ACCEPT,
        LATER,
        SKIP,
        WARD;

        boolean journal() {
            return switch (this) {
                case SAVE_PAGE, REMOVE_PAGE, ACCEPT, LATER, SKIP -> true;
                default -> false;
            };
        }
    }

    /** Owner-initiated chat may refer to one recent interaction without storing text or chat history. */
    public enum Topic {
        NONE,
        SLEEP,
        HOME,
        PET,
        MEAL,
        COFFEE,
        PLAY,
        FLOWER,
        FLOAT,
        CATCH,
        FIND,
        FIGHT,
        WORRY,
        RESCUE,
        GROW,
        CRAFT,
        SMELT,
        WALK,
        WAKE,
        SNACK
    }

    public enum Cue {
        SYNC,
        SHOW,
        WELCOME,
        PET,
        FOLLOW,
        WORRY,
        RESCUE,
        STAY,
        SPECIAL,
        TRAIL,
        START,
        GROW,
        FEED,
        WAVE,
        APPEARANCE,
        MEMORY,
        COFFEE,
        TALK,
        FLOWER,
        FEATHER,
        THREAD,
        AROMA,
        BELL,
        SPARKLE,
        READING,
        OUTING,
        TICKING,
        ROD,
        BALL,
        CIRCUIT,
        SATED,
        INVITE,
        ARRIVAL
    }

    private static SimpleNetworkWrapper wire;
    private static final Map<EntityPlayerMP, Long> LAST_VISIT = new WeakHashMap<>();
    private static final Queue<View> INBOX = new ConcurrentLinkedQueue<>();
    private static volatile View latest = new View();

    public static View current() {
        return latest;
    }

    public static void clearView() {
        latest = new View();
    }

    private static Consumer<Receipt> receipts = reply -> {};

    private LatteChannel() {}

    static void install() {
        wire = NetworkRegistry.INSTANCE.newSimpleChannel("gtit_latte5");
        wire.registerMessage(HandleAction.class, Request.class, 0, Side.SERVER);
        wire.registerMessage(HandleView.class, View.class, 1, Side.CLIENT);
        wire.registerMessage(HandleOffer.class, Offer.class, 2, Side.SERVER);
        wire.registerMessage(HandleReceipt.class, Receipt.class, 3, Side.CLIENT);
        wire.registerMessage(HandleVisit.class, Visit.class, 4, Side.CLIENT);
    }

    /** Vanilla already picked the actor. A guest never selects an owner by ID or binds to their container. */
    static void visit(EntityPlayerMP guest, LatteActor actor) {
        if (!guest.isSneaking() || !guest.isEntityAlive()
            || guest instanceof FakePlayer
            || guest.playerNetServerHandler == null
            || !LatteHandbook.ready(guest)
            || actor.worldObj != guest.worldObj
            || guest.getDistanceSqToEntity(actor) > 36
            || actor.style() == LatteActor.TABBY
            || LatteSession.missing(actor)) return;
        LatteSession session = actor.session;
        boolean online = session != null;
        if (online ? session.body != actor || LatteService.active(session.owner) != session
            : actor.guard == null || !actor.guard.owns(actor)) return;
        Bond bond = online ? session.bond : actor.guard.bond;
        if (bond.owner.equals(guest.getUniqueID())) return;
        long now = guest.worldObj.getTotalWorldTime();
        Long last = LAST_VISIT.get(guest);
        if (last != null && now >= last && now - last < 5) return;
        LAST_VISIT.put(guest, now);
        boolean fighting = online ? session.threat != null && session.threat.isEntityAlive() : actor.guard.fighting();
        wire.sendTo(new Visit(actor.getEntityId(), bond, online, fighting), guest);
    }

    /** No owner View, inventory, UUID, coordinates, or private progression cross this boundary. */
    public static final class Visit implements IMessage {

        int entityId;
        String owner;
        Form form, appearance;
        boolean online, stay, fighting;

        public Visit() {}

        Visit(int entityId, Bond bond, boolean online, boolean fighting) {
            this.entityId = entityId;
            owner = bond.ownerName;
            form = bond.growth.form();
            appearance = bond.growth.appearance();
            this.online = online;
            stay = !online || bond.stay;
            this.fighting = fighting;
        }

        @Override
        public void toBytes(ByteBuf b) {
            b.writeInt(entityId);
            ByteBufUtils.writeUTF8String(b, owner);
            b.writeByte(form.ordinal());
            b.writeByte(appearance.ordinal());
            b.writeByte((online ? 1 : 0) | (stay ? 2 : 0) | (fighting ? 4 : 0));
        }

        @Override
        public void fromBytes(ByteBuf b) {
            entityId = b.readInt();
            owner = ByteBufUtils.readUTF8String(b);
            form = LatteGrowth.read(Form.values(), b.readUnsignedByte());
            appearance = LatteGrowth.read(Form.values(), b.readUnsignedByte());
            int flags = b.readUnsignedByte();
            online = (flags & 1) != 0;
            stay = (flags & 2) != 0;
            fighting = (flags & 4) != 0;
        }
    }

    public static final class HandleVisit implements IMessageHandler<Visit, IMessage> {

        @Override
        public IMessage onMessage(Visit msg, MessageContext ctx) {
            if (ctx.side == Side.CLIENT) LatteVisitorScreen.open(msg, ctx.netHandler);
            return null;
        }
    }

    public static void discardPending() {
        INBOX.clear();
    }

    /** Publish at the client tick boundary. A network packet must not switch the book mid-frame. */
    public static View nextView() {
        View view = INBOX.poll();
        if (view == null) return null;
        if (!view.bookUpdate()) {
            view.album = latest.album;
            view.lockedSlots = latest.lockedSlots;
        }
        if (view.story == null) view.story = latest.story;
        latest = view;
        return view;
    }

    public static void receiveOffers(Consumer<Receipt> listener) {
        receipts = listener;
    }

    public static void offer(LatteHandOffer cursor, int serial) {
        Offer packet = new Offer();
        packet.cursor = cursor;
        packet.serial = serial;
        wire.sendToServer(packet);
    }

    public static void ask(Action action) {
        ask(action, 0);
    }

    static void ask(Action action, int number) {
        Request packet = new Request();
        packet.number = number;
        packet.action = action;
        wire.sendToServer(packet);
    }

    static void send(LatteSession session, Cue cue) {
        if (session.owner.playerNetServerHandler == null
            || !session.owner.playerNetServerHandler.netManager.isChannelOpen()) return;
        View v = new View();
        Bond b = session.bond;
        LatteGrowth g = b.growth;
        v.cue = cue;
        v.form = g.form();
        v.trial = g.trial;
        v.pose = session.body == null ? LattePose.IDLE : session.body.pose();
        v.training = g.training;
        v.appearance = g.appearance();
        v.unlocked = g.unlocked;
        v.pinned = g.pinned;
        v.focus = g.focus;
        v.pickup = b.pickup;
        v.canManage = session.canManage();
        v.busy = session.busy();
        v.together = session.together();
        v.returning = session.returning();
        v.stationed = session.rescuePosition();
        if (cue == Cue.RESCUE || cue == Cue.ARRIVAL) {
            v.arrived = session.rescueArrived();
            v.sheltered = v.arrived && session.body.aidKind() == 2;
        }
        v.posePhase = session.posePhase();
        v.actor = session.body == null ? -1 : session.body.getEntityId();
        v.dimension = session.body == null ? b.dimension : session.body.dimension;
        v.bond = g.bond;
        v.experience = g.experience;
        v.minutes = g.minutes();
        v.care = g.care;
        v.pending = g.pending;
        v.mood = g.mood;
        v.feeling = b.life.feeling.ordinal();
        if (v.bookUpdate() || session.owner.openContainer instanceof LatteContainer || cue == Cue.TALK)
            v.story = new Story(b.life);
        v.lastMemory = g.lastMemory;
        v.memories = g.memories;
        if (v.bookUpdate()) {
            v.album = g.album;
            for (int i = 0; i < LattePack.SIZE; i++) {
                if (b.pack.locked(i)) v.lockedSlots |= 1L << i;
            }
        }
        v.power = g.power;
        v.guard = g.guard;
        v.agility = g.agility;
        v.health = g.health;
        if (g.trial.duelling()) {
            v.foePose = session.battle.pose();
            v.foeTicks = session.battle.remaining();
        }
        // Keep the wire layout for older handbooks without advertising a retired destination.
        v.targetX = v.targetZ = LatteGrowth.NO_CLUE;
        v.stay = b.stay;
        v.mounted = b.mounted;
        v.voice = b.voice;
        v.camera = b.camera;
        v.wardDisabled = b.wardDisabled;
        v.loading = session.ticketed();
        v.rescue = remaining(b.rescue, session.now());
        v.meal = remaining(b.meal, session.now());
        v.hunger = b.hunger.level();
        v.reserve = b.hunger.reserve();
        if (v.pose.eating()) v.serving = session.body.serving();
        v.journey = g.journey;
        v.replyDelay = session.conversation.delay(session.now());
        if (cue == Cue.TALK) v.topic = session.actions.topic;
        if (cue == Cue.INVITE) v.topic = session.conversation.invitation(session.now());
        v.pet = remaining(b.affection, session.now());
        wire.sendTo(v, session.owner);
    }

    private static int remaining(long until, long now) {
        return (int) Math.max(0, Math.min(65535, until - now));
    }

    static final class Story {

        static final Story EMPTY = new Story();
        int seconds, milestones, personal, team, solo;
        int wish, due, done;
        boolean accepted;
        int[] tastes = { -1, -1, -1, -1, -1 };
        LatteAlbum stars = LatteAlbum.EMPTY;

        private Story() {}

        Story(LatteLife life) {
            seconds = life.seconds;
            milestones = life.milestones;
            personal = life.personal;
            team = life.team;
            solo = life.solo;
            stars = life.stars;
            wish = life.wishes.wish;
            accepted = life.wishes.accepted;
            due = life.wishes.due;
            done = life.wishes.completed;
            for (int i = 0; i < tastes.length; i++) tastes[i] = life.wishes.revealed(i);
        }

        void write(ByteBuf b) {
            b.writeInt(seconds)
                .writeInt(milestones)
                .writeByte(personal)
                .writeByte(team)
                .writeByte(solo);
            b.writeInt(due)
                .writeInt(done)
                .writeByte(wish)
                .writeBoolean(accepted);
            for (int taste : tastes) b.writeByte(taste);
            b.writeByte(stars.size());
            for (int word : stars.encoded()) b.writeInt(word);
        }

        Story(ByteBuf b, int memories) {
            seconds = Math.max(0, b.readInt());
            milestones = b.readInt() & LatteLife.ALL;
            personal = b.readUnsignedByte() & 126;
            team = b.readUnsignedByte() & 127;
            solo = b.readUnsignedByte() & 127;
            due = b.readInt();
            done = Math.max(0, b.readInt());
            wish = b.readUnsignedByte();
            if (wish > 10) throw new IllegalArgumentException("Invalid wish");
            accepted = b.readBoolean();
            for (int i = 0; i < tastes.length; i++) tastes[i] = b.readByte();
            int size = b.readUnsignedByte();
            if (size > LatteAlbum.KEEPSAKES || b.readableBytes() != size * 8)
                throw new IllegalArgumentException("Invalid Latte keepsakes");
            int[] data = new int[2 * size];
            for (int i = 0; i < data.length; i++) data[i] = b.readInt();
            stars = LatteAlbum.read(data, memories);
        }
    }

    public static final class Request implements IMessage {

        private Action action;
        private int number;

        @Override
        public void fromBytes(ByteBuf buf) {
            if (buf.readableBytes() != 1 && buf.readableBytes() != 5) return;
            int id = buf.readUnsignedByte();
            Action[] actions = Action.values();
            if (id >= actions.length || actions[id].journal() != buf.isReadable()) return;
            action = actions[id];
            if (buf.isReadable()) number = buf.readInt();
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeByte(action.ordinal());
            if (action.journal()) buf.writeInt(number);
        }
    }

    public static final class HandleAction implements IMessageHandler<Request, IMessage> {

        @Override
        public IMessage onMessage(Request msg, MessageContext ctx) {
            EntityPlayerMP player = ctx.getServerHandler().playerEntity;
            if (msg.action != null) {
                ServerTaskScheduler.trySchedulePlayerRequest(player, () -> {
                    if (!msg.action.journal()) LatteService.request(player, msg.action);
                    else {
                        LatteSession s = LatteService.active(player);
                        if (s != null) s.journal(msg.action, msg.number);
                    }
                });
            }
            return null;
        }
    }

    /** Reject stale drag gestures without ever accepting a client-authored stack. */
    public static final class Offer implements IMessage {

        private int serial;
        private LatteHandOffer cursor;

        @Override
        public void fromBytes(ByteBuf b) {
            if (b.readableBytes() < 4) return;
            serial = b.readInt();
            cursor = LatteHandOffer.read(b);
        }

        @Override
        public void toBytes(ByteBuf b) {
            b.writeInt(serial);
            cursor.write(b);
        }
    }

    public static final class HandleOffer implements IMessageHandler<Offer, IMessage> {

        @Override
        public IMessage onMessage(Offer msg, MessageContext ctx) {
            if (msg.cursor == null) return null;
            EntityPlayerMP owner = ctx.getServerHandler().playerEntity;
            Receipt reply = new Receipt();
            reply.serial = msg.serial;
            reply.window = msg.cursor.windowId();
            reply.result = LatteHandOffer.Result.BUSY;
            // A rejected request was never admitted. Reply without touching an inventory from the network thread.
            if (!ServerTaskScheduler.trySchedulePlayerRequest(owner, () -> {
                try {
                    LatteSession session = LatteService.active(owner);
                    if (session == null || owner.openContainer == null || owner.openContainer.windowId != reply.window)
                        return;
                    ItemStack before = owner.inventory.getItemStack();
                    reply.result = msg.cursor.serve(session);
                    // Toys and refusals never write the cursor. A delayed vanilla (-1,-1) slot packet
                    // would overwrite an unrelated stack if the owner had already changed screens.
                    if (owner.inventory.getItemStack() != before) {
                        reply.replace = true;
                        reply.held = ItemStack.copyItemStack(owner.inventory.getItemStack());
                    }
                } finally {
                    wire.sendTo(reply, owner);
                }
            })) return reply;
            return null;
        }
    }

    public static final class Receipt implements IMessage {

        public int serial;
        public int window;
        public LatteHandOffer.Result result;
        public boolean replace;
        public ItemStack held;

        @Override
        public void fromBytes(ByteBuf b) {
            if (b.readableBytes() < 7) return;
            serial = b.readInt();
            window = b.readUnsignedByte();
            int code = b.readUnsignedByte();
            LatteHandOffer.Result[] outcomes = LatteHandOffer.Result.values();
            if (code >= outcomes.length) return;
            replace = b.readBoolean();
            if (replace) held = ByteBufUtils.readItemStack(b);
            if (!b.isReadable()) result = outcomes[code];
        }

        @Override
        public void toBytes(ByteBuf b) {
            b.writeInt(serial)
                .writeByte(window)
                .writeByte(result.ordinal())
                .writeBoolean(replace);
            if (replace) ByteBufUtils.writeItemStack(b, held);
        }
    }

    public static final class HandleReceipt implements IMessageHandler<Receipt, IMessage> {

        @Override
        public IMessage onMessage(Receipt msg, MessageContext ctx) {
            if (msg.result != null) receipts.accept(msg);
            return null;
        }
    }

    public static final class HandleView implements IMessageHandler<View, IMessage> {

        @Override
        public IMessage onMessage(View msg, MessageContext ctx) {
            INBOX.offer(msg);
            return null;
        }
    }

    public static final class View implements IMessage {

        public Cue cue = Cue.SYNC;
        public Form form = Form.KITTEN;
        public Trial trial = Trial.NONE;
        public LattePose pose = LattePose.IDLE;
        public int bond;
        public int experience;
        public int minutes;
        public int care;
        public int mood = 50;
        int feeling;
        Story story;

        public int reflection() {
            if (story == null || !together) return -1;
            int hours = LatteLife.anniversary(story.seconds / 3600);
            if (hours > 0 && story.seconds - hours * 3600 < 600) return hours;
            return 0;
        }

        public int recollections() {
            if (story == null || !together) return 0;
            int available = 0;
            if (story.stars.size() > 0) available |= 1;
            if (story.personal != 0) available |= 2;
            if (story.team != 0) available |= 4;
            if (story.done > 0) available |= 8;
            if ((story.milestones & 1 << 9) != 0) available |= 16;
            if ((story.milestones & 1 << 11) != 0) available |= 32;
            if ((story.milestones & 1 << 14) != 0) available |= 64;
            if (bond >= LatteGrowth.MAX_BOND) available |= 128;
            if (mood < 40) available |= 256;
            if (story.solo != 0) available |= 512;
            return available;
        }

        public boolean pending;
        public int lastMemory;
        public int memories;
        LatteAlbum album = LatteAlbum.EMPTY;
        long lockedSlots;

        boolean locked(int slot) {
            return slot >= 0 && slot < LattePack.SIZE && (lockedSlots & 1L << slot) != 0;
        }

        private boolean bookUpdate() {
            return cue == Cue.SHOW || cue == Cue.MEMORY;
        }

        public int power;
        public int guard;
        public int agility;
        public int voice;
        public Form training = Form.KITTEN;
        public Form appearance = Form.KITTEN;
        public int unlocked = 1;
        public int pinned = -1;
        public int focus;
        public boolean pickup;
        public boolean canManage;
        public boolean busy;
        public boolean together;
        public boolean returning;
        public boolean stationed, arrived, sheltered, wardDisabled;

        /** Cooldown expiry alone never promises a rescue. Shared with the handbook and its tooltip. */
        String protection(int remainingSeconds) {
            if (wardDisabled) return "off";
            if (trial.busy()) return "unavailable";
            if (returning) return "support";
            if (actor < 0) return stay ? "asleep" : "unavailable";
            if (!stay) return "follow";
            if (together) return "near";
            if (!stationed) return "unavailable";
            return remainingSeconds > 0 ? "cooldown" : "ready";
        }

        public int posePhase;

        public boolean unlocked(Form value) {
            return (unlocked & 1 << value.ordinal()) != 0;
        }

        public int actor;
        public int dimension;
        public int targetX;
        public int targetZ;
        public int health;
        public LattePose foePose = LattePose.IDLE;
        public int foeTicks;
        public int rescue;
        public int meal;
        public int hunger = 20;
        public int reserve;
        public ItemStack serving;
        public int journey;
        public int replyDelay;
        public Topic topic = Topic.NONE;
        public int pet;
        public boolean mounted;
        public boolean stay;
        public boolean near;
        public boolean camera;
        public boolean loading;

        @Override
        public void toBytes(ByteBuf b) {
            b.writeByte(cue.ordinal())
                .writeByte(form.ordinal())
                .writeByte(trial.ordinal())
                .writeByte(pose.ordinal());
            b.writeByte(bond);
            b.writeByte(experience);
            b.writeByte(minutes);
            b.writeShort(care);
            b.writeShort(lastMemory);
            b.writeByte(mood);
            b.writeInt(memories);
            b.writeByte(power);
            b.writeByte(guard);
            b.writeByte(agility);
            b.writeByte(voice);
            b.writeByte(training.ordinal());
            b.writeByte(appearance.ordinal());
            b.writeByte(unlocked);
            b.writeByte(pinned);
            b.writeByte(focus);
            // Reuse the old two-byte budget. A timed pose is always shorter than 255 ticks.
            b.writeByte(
                (pickup ? 1 : 0) | (canManage ? 2 : 0)
                    | (together ? 4 : 0)
                    | (returning ? 8 : 0)
                    | (busy ? 16 : 0)
                    | (stationed ? 32 : 0)
                    | (arrived ? 64 : 0)
                    | (sheltered ? 128 : 0));
            b.writeByte(posePhase);
            b.writeInt(actor);
            b.writeInt(dimension);
            b.writeInt(targetX);
            b.writeInt(targetZ);
            b.writeShort(health);
            if (trial.duelling()) {
                b.writeByte(foePose.ordinal());
                b.writeByte(Math.max(0, Math.min(255, foeTicks)));
            }
            b.writeShort(rescue);
            b.writeShort(meal);
            b.writeByte(hunger);
            b.writeByte(reserve);
            if (pose.eating()) b.writeInt(LatteActor.visualId(serving));
            b.writeByte(journey);
            b.writeByte(replyDelay);
            if (cue == Cue.TALK || cue == Cue.INVITE) b.writeByte(topic.ordinal());
            b.writeShort(pet);
            b.writeByte(
                (mounted ? 1 : 0) | (stay ? 2 : 0)
                    | (near ? 4 : 0)
                    | (camera ? 8 : 0)
                    | (loading ? 16 : 0)
                    | (pending ? 32 : 0)
                    | (wardDisabled ? 64 : 0));
            if (bookUpdate()) {
                b.writeLong(lockedSlots);
                b.writeByte(album.size());
                for (int part : album.encoded()) b.writeInt(part);
            }
            if (feeling != 0 || story != null) b.writeByte(feeling);
            if (story != null) story.write(b);
        }

        @Override
        public void fromBytes(ByteBuf b) {
            cue = LatteGrowth.read(Cue.values(), b.readUnsignedByte());
            form = LatteGrowth.read(Form.values(), b.readUnsignedByte());
            trial = LatteGrowth.read(Trial.values(), b.readUnsignedByte());
            pose = LattePose.from(b.readUnsignedByte());
            bond = b.readUnsignedByte();
            experience = b.readUnsignedByte();
            minutes = b.readUnsignedByte();
            care = LatteGrowth.readEvents(b.readUnsignedShort());
            lastMemory = LatteGrowth.readEvents(b.readUnsignedShort());
            mood = LatteGrowth.clip(b.readUnsignedByte());
            memories = b.readInt();
            power = b.readUnsignedByte();
            guard = b.readUnsignedByte();
            agility = b.readUnsignedByte();
            voice = b.readUnsignedByte();
            training = LatteGrowth.read(Form.values(), b.readUnsignedByte());
            appearance = LatteGrowth.read(Form.values(), b.readUnsignedByte());
            unlocked = b.readUnsignedByte();
            pinned = b.readByte();
            focus = b.readUnsignedByte();
            int flags = b.readUnsignedByte();
            pickup = (flags & 1) != 0;
            canManage = (flags & 2) != 0;
            together = (flags & 4) != 0;
            returning = (flags & 8) != 0;
            busy = (flags & 16) != 0;
            stationed = (flags & 32) != 0;
            arrived = (flags & 64) != 0;
            sheltered = (flags & 128) != 0;
            posePhase = b.readUnsignedByte();
            actor = b.readInt();
            dimension = b.readInt();
            targetX = b.readInt();
            targetZ = b.readInt();
            health = b.readUnsignedShort();
            if (trial.duelling()) {
                foePose = LattePose.from(b.readUnsignedByte());
                foeTicks = b.readUnsignedByte();
            }
            rescue = b.readUnsignedShort();
            meal = b.readUnsignedShort();
            hunger = Math.min(20, b.readUnsignedByte());
            reserve = Math.min(LatteHunger.MAX_RESERVE, b.readUnsignedByte());
            serving = pose.eating() ? LatteActor.visualFood(b.readInt()) : null;
            journey = b.readUnsignedByte();
            replyDelay = b.readUnsignedByte();
            topic = cue == Cue.TALK || cue == Cue.INVITE ? LatteGrowth.read(Topic.values(), b.readUnsignedByte())
                : Topic.NONE;
            pet = b.readUnsignedShort();
            int options = b.readUnsignedByte();
            mounted = (options & 1) != 0;
            stay = (options & 2) != 0;
            near = (options & 4) != 0;
            camera = (options & 8) != 0;
            loading = (options & 16) != 0;
            pending = (options & 32) != 0;
            wardDisabled = (options & 64) != 0;
            if (bookUpdate()) {
                lockedSlots = b.readLong();
                int size = b.readUnsignedByte();
                if (size > LatteAlbum.PAGES || b.readableBytes() < size * 8)
                    throw new IllegalArgumentException("Invalid Latte album");
                int[] words = new int[size * 2];
                for (int i = 0; i < words.length; i++) words[i] = b.readInt();
                album = LatteAlbum.read(words, memories);
            }
            if (b.isReadable()) {
                feeling = b.readUnsignedByte();
                if (b.isReadable()) story = new Story(b, memories);
                if (feeling >= LatteLife.Feeling.values().length || b.isReadable())
                    throw new IllegalArgumentException("Invalid Latte feeling");
            }
        }
    }
}
