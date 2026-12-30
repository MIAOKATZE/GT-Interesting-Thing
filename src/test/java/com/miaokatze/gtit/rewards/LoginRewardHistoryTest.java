// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.rewards;

import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;
import java.util.stream.Stream;

import net.minecraft.init.Items;
import net.minecraft.launchwrapper.IClassTransformer;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.mail.BlessingConfig;
import com.miaokatze.gtit.mail.BlessingManager;
import com.miaokatze.gtit.mail.Mail;
import com.miaokatze.gtit.mail.MailData;
import com.miaokatze.gtit.mail.MailHandler;
import com.miaokatze.gtit.mail.MailManager;
import com.miaokatze.gtit.signin.DailySignInData;
import com.miaokatze.gtit.signin.DailySignInHandler;
import com.miaokatze.gtit.signin.DailySignInManager;
import com.miaokatze.gtit.signin.OnlineTimeConfig;
import com.miaokatze.gtit.signin.OnlineTimeRewardTier;
import com.miaokatze.gtit.testutil.MinecraftTestBootstrap;
import com.miaokatze.gtit.testutil.ReflectTestHelper;
import com.miaokatze.gtit.testutil.RewardDeliveryTestPlayer;
import com.miaokatze.gtit.trade.NekoWalletManager;

import cpw.mods.fml.common.gameevent.PlayerEvent;

/** Dedicated offline JVM: native player list, login events, sign-in, mail, wallet and NBT persistence. */
public final class LoginRewardHistoryTest {

    private static final LocalDate FIRST = LocalDate.of(2032, 2, 12);
    private static final DailySignInHandler EVENTS = new DailySignInHandler();
    private static long millis;

    // Only the two Date() inputs used here receive a fixed instant. Leave the formatter, manager and clock alone.
    public static final class CalendarInput implements IClassTransformer {

        @Override
        public byte[] transform(String name, String transformedName, byte[] bytes) {
            if (!"com.miaokatze.gtit.signin.DailySignInManager".equals(name)) return bytes;
            ClassReader reader = new ClassReader(bytes);
            ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
            reader.accept(new ClassVisitor(Opcodes.ASM5, writer) {

                @Override
                public MethodVisitor visitMethod(int flags, String method, String desc, String signature,
                    String[] errors) {
                    MethodVisitor out = super.visitMethod(flags, method, desc, signature, errors);
                    if (!method.equals("getToday") && !method.equals("getYearMonth")) return out;
                    return new MethodVisitor(Opcodes.ASM5, out) {

                        @Override
                        public void visitMethodInsn(int op, String owner, String target, String type, boolean itf) {
                            if (owner.equals("java/util/Date") && target.equals("<init>") && type.equals("()V")) {
                                super.visitMethodInsn(
                                    Opcodes.INVOKESTATIC,
                                    "com/miaokatze/gtit/rewards/LoginRewardHistoryTest",
                                    "instant",
                                    "()J",
                                    false);
                                type = "(J)V";
                            }
                            super.visitMethodInsn(op, owner, target, type, itf);
                        }
                    };
                }
            }, 0);
            return writer.toByteArray();
        }
    }

    public static long instant() {
        return millis;
    }

    private static void date(LocalDate day) {
        millis = day.atTime(12, 0)
            .toInstant(ZoneOffset.UTC)
            .toEpochMilli();
        check(
            day.toString()
                .equals(DailySignInManager.getToday()),
            "Date input did not reach manager");
        check(
            day.toString()
                .substring(0, 7)
                .equals(DailySignInManager.getYearMonth()),
            "Month input");
    }

    public static void main(String[] args) throws Exception {
        if (!MinecraftTestBootstrap.enter(LoginRewardHistoryTest.class, args, CalendarInput.class.getName())) return;
        TimeZone zone = TimeZone.getDefault();
        Locale locale = Locale.getDefault(Locale.Category.FORMAT);
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
            Locale.setDefault(Locale.Category.FORMAT, Locale.ROOT);
            date(FIRST);
            Path world = Files.createTempDirectory("gtit-login-reward-");
            try (RewardDeliveryTestPlayer host = new RewardDeliveryTestPlayer(new UUID(0, 1), false)) {
                host.setWorldDirectory(world);
                DailySignInManager.INSTANCE.init(host.world);
                NekoWalletManager.INSTANCE.init(host.world);
                MailManager.INSTANCE.init(host.world);
                try {
                    onlineMinuteLifecycle();
                    anniversaryLifecycle();
                    christmasRelogin(world);
                } finally {
                    MailManager.INSTANCE.unloadAll();
                    DailySignInManager.INSTANCE.unloadAll();
                    NekoWalletManager.INSTANCE.unloadAll();
                }
            } finally {
                try (Stream<Path> paths = Files.walk(world)) {
                    for (Path path : paths.sorted(Comparator.reverseOrder())
                        .toArray(Path[]::new)) {
                        Files.delete(path);
                    }
                }
            }
        } finally {
            Locale.setDefault(Locale.Category.FORMAT, locale);
            TimeZone.setDefault(zone);
        }
    }

    private static void login(RewardDeliveryTestPlayer actor) {
        actor.connect();
        EVENTS.onPlayerLoggedIn(new PlayerEvent.PlayerLoggedInEvent(actor.player));
    }

    private static void logout(RewardDeliveryTestPlayer actor) {
        EVENTS.onPlayerLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(actor.player));
        actor.disconnect();
    }

    private static void tier(String item) {
        ReflectTestHelper.set(
            OnlineTimeConfig.class,
            null,
            "tiers",
            Collections.singletonList(new OnlineTimeRewardTier(60, "neko", 3, item, 1, 0)));
    }

    private static void verify(UUID id, LocalDate day, int minutes, boolean claimed, int paid, String step) {
        DailySignInData data = DailySignInManager.INSTANCE.getSignInData(id);
        check(data.getOnlineSecondsToday() == 60 * minutes, step + ": online seconds=" + data.getOnlineSecondsToday());
        check(
            data.getLastOnlineTickDate()
                .equals(day == null ? "" : day.toString()),
            step + ": date");
        check(
            data.getClaimedOnlineTiers()
                .size() == (claimed ? 1 : 0) && (!claimed || data.hasClaimedOnlineTier(day.toString(), 60)),
            step + ": tier receipts");
        check(
            NekoWalletManager.INSTANCE.getWallet(id)
                .getExactCount("neko")
                .equals(BigInteger.valueOf(3L * paid)),
            step + ": wallet");
    }

    private static void ticks(int count) {
        for (int i = 0; i < count; i++) DailySignInManager.INSTANCE.tickOnlineMinute();
    }

    private static void onlineMinuteLifecycle() throws Exception {
        DailySignInManager sign = DailySignInManager.INSTANCE;
        tier("");
        // Exhaust the short/periodic-save gaps, short/long first session and both rollover orders.
        // Mask zero exercises the shortest prefixes first; clearing a bit reduces that particular action.
        for (int mask = 0; mask < 16; mask++) {
            UUID id = new UUID(40, mask + 1);
            date(FIRST);
            try (RewardDeliveryTestPlayer actor = new RewardDeliveryTestPlayer(id, false)) {
                actor.disconnect();
                sign.getSignInData(id); // Admin lookup leaves an offline record resident.
                ticks((mask & 1) == 0 ? 1 : 5);
                verify(id, null, 0, false, 0, "offline cache");
                login(actor);
                check(sign.claimOnlineReward(id, 0) == DailySignInManager.CLAIM_ONLINE_NOT_REACHED, "too early");
                int minutes = (mask & 2) == 0 ? 1 : 2;
                ticks(minutes);
                if (mask == 0) {
                    tier("minecraft:missing_test_reward");
                    check(sign.claimOnlineReward(id, 0) == DailySignInManager.CLAIM_ONLINE_ERROR, "invalid reward");
                    verify(id, FIRST, minutes, false, 0, "failed claim");
                    tier("");
                }
                check(sign.claimOnlineReward(id, 0) == DailySignInManager.CLAIM_ONLINE_SUCCESS, "first claim");
                verify(id, FIRST, minutes, true, 1, "first login");
                DailySignInData before = sign.getSignInData(id);
                logout(actor);
                check(sign.getSignInData(id) != before, "logout must evict the cached sign-in record");
                ticks((mask & 4) == 0 ? 1 : 5);
                verify(id, FIRST, minutes, true, 1, "offline after logout");
                login(actor);
                check(sign.claimOnlineReward(id, 0) == DailySignInManager.CLAIM_ONLINE_ALREADY_CLAIMED, "relogin");
                ticks(1);
                verify(id, FIRST, minutes + 1, true, 1, "same day");
                boolean away = (mask & 8) != 0;
                if (away) {
                    logout(actor);
                    sign.getSignInData(id);
                }
                LocalDate tomorrow = FIRST.plusDays(1);
                date(tomorrow);
                sign.checkDailyReset();
                if (away) {
                    ticks(1);
                    verify(id, FIRST, minutes + 1, true, 1, "offline rollover");
                    login(actor);
                    check(sign.claimOnlineReward(id, 0) == DailySignInManager.CLAIM_ONLINE_NOT_REACHED, "new day");
                    verify(id, tomorrow, 0, false, 1, "claim before tick");
                }
                ticks(1);
                verify(id, tomorrow, 1, false, 1, "next minute");
                check(sign.claimOnlineReward(id, 0) == DailySignInManager.CLAIM_ONLINE_SUCCESS, "next claim");
                logout(actor);
                verify(id, tomorrow, 1, true, 2, "reopened");
                sign.unloadSignInData(id);
            } catch (AssertionError failure) {
                throw new AssertionError("minute mask=" + mask + " " + failure.getMessage(), failure);
            }
        }
        System.out.println("PASS onlineMinuteLifecycle sequences=16");
    }

    private static void reopen(RewardDeliveryTestPlayer actor) {
        UUID id = actor.player.getUniqueID();
        MailManager mail = MailManager.INSTANCE;
        MailData before = mail.getMailData(id);
        DailySignInData previous = DailySignInManager.INSTANCE.getSignInData(id);
        logout(actor);
        mail.unloadMailData(id);
        login(actor);
        check(
            mail.getMailData(id) != before && DailySignInManager.INSTANCE.getSignInData(id) != previous,
            "mail and anniversaries must reopen");
    }

    private static void delivery(RewardDeliveryTestPlayer actor, boolean sent, int expected, String step) {
        UUID id = actor.player.getUniqueID();
        check(BlessingManager.INSTANCE.checkAndSend(actor.player) == sent, step + ": delivery decision");
        MailData data = MailManager.INSTANCE.getMailData(id);
        long messages = data.getMails()
            .stream()
            .filter(
                m -> m.getTitle()
                    .contains("Orchid"))
            .map(Mail::getId)
            .distinct()
            .count();
        check(
            messages == expected && data.getClaimedBlessings()
                .size() == expected,
            step + ": mail and receipts");
    }

    private static void anniversaryLifecycle() throws Exception {
        date(FIRST);
        DailySignInManager sign = DailySignInManager.INSTANCE;
        MailManager mail = MailManager.INSTANCE;
        UUID id = new UUID(46, 1);
        try (RewardDeliveryTestPlayer actor = new RewardDeliveryTestPlayer(id, false)) {
            login(actor);
            check(sign.addAnniversary(id, "Other", "05-20", 0) == 0, "prefix");
            check(sign.addAnniversary(id, "Orchid", "02-12", 0) == 0, "first date");
            check(sign.addAnniversary(id, "Orchid", "03-12", 0) == 0, "second date");
            MailData inbox = mail.getMailData(id);
            for (int i = 0; i < MailManager.MAX_MAILS; i++) {
                check(inbox.addMail(new Mail("occupied", "", "fixture", null)), "fill mailbox");
            }
            delivery(actor, false, 0, "full mailbox");
            reopen(actor);
            inbox = mail.getMailData(id);
            check(
                inbox.getMails()
                    .size() == MailManager.MAX_MAILS && inbox.getClaimedBlessings()
                        .isEmpty(),
                "failed delivery must neither evict nor consume");
            for (int i = 0; i < 4; i++) {
                check(
                    mail.deleteMail(
                        id,
                        inbox.getMails()
                            .get(0)
                            .getId())
                        == 0,
                    "free slot");
            }
            delivery(actor, true, 1, "same-day retry");
            reopen(actor);
            delivery(actor, false, 1, "same-day relogin");
            check(sign.removeAnniversary(id, 0), "delete prefix");
            check(sign.addAnniversary(id, "Other", "05-20", 0) == 0, "insert at tail");
            reopen(actor);
            delivery(actor, false, 1, "reordered");
            check(sign.addAnniversary(id, "Orchid", "02-12", 0) == 0, "duplicate event");
            delivery(actor, false, 1, "identical date and name");
            date(FIRST.plusMonths(1));
            reopen(actor);
            delivery(actor, true, 2, "second date");
            reopen(actor);
            delivery(actor, false, 2, "second date replay");
            logout(actor);
            mail.unloadMailData(id);
        }
        System.out.println("PASS anniversaryLifecycle");
    }

    private static void christmasRelogin(Path world) throws Exception {
        date(LocalDate.of(2026, 12, 25));
        BlessingConfig.init();
        UUID id = new UUID(47, 1);
        MailManager mail = MailManager.INSTANCE;
        MailHandler handler = new MailHandler();
        Path file = world.resolve("gtit_mail")
            .resolve(id + ".dat");
        // Stand in for the coin in the vanilla test registry.
        NekoCurrencyRegistrar.nekoCoinItem = Items.gold_nugget;
        try (RewardDeliveryTestPlayer actor = new RewardDeliveryTestPlayer(id, false)) {
            login(actor);
            PlayerEvent.PlayerLoggedInEvent event = new PlayerEvent.PlayerLoggedInEvent(actor.player);
            handler.onPlayerLoggedIn(event);
            MailData inbox = mail.getMailData(id);
            check(inbox.hasClaimedBlessing("festival_圣诞_2026-12-25"), "Christmas receipt");
            String message = inbox.getMails()
                .get(0)
                .getId();
            mail.unloadMailData(id);

            NBTTagCompound record = CompressedStreamTools.read(file.toFile());
            NBTTagList items = record.getCompoundTag("mail")
                .getTagList("mails", 10)
                .getCompoundTagAt(0)
                .getTagList("attachments", 10);
            items.getCompoundTagAt(0)
                .setInteger("Count", 2);
            items.getCompoundTagAt(1)
                .setShort("Count", (short) 5);
            CompressedStreamTools.write(record, file.toFile());
            handler.onPlayerLoggedIn(event);
            check(
                mail.getMailData(id)
                    .getMails()
                    .size() == 1,
                "No duplicate Christmas mail");
            check(mail.claimAttachments(id, message, actor.player) == 2, "Both original attachments delivered");
            check(
                actor.player.inventory.getStackInSlot(0).stackSize == 2
                    && actor.player.inventory.getStackInSlot(1).stackSize == 5,
                "Original gift amounts");
            mail.unloadMailData(id);
            handler.onPlayerLoggedIn(event);
            check(
                mail.getMailData(id)
                    .getMails()
                    .size() == 1 && mail.claimAttachments(id, message, actor.player) == -1,
                "Saved claim survives another login");
            mail.unloadMailData(id);

            DailySignInManager.INSTANCE.unloadSignInData(id);
            Path signFile = world.resolve("gtit_signin")
                .resolve(id + ".dat");
            NBTTagCompound badSign = CompressedStreamTools.read(signFile.toFile());
            badSign.getCompoundTag("signin")
                .setString("pendingRewardItems", "bad");
            CompressedStreamTools.write(badSign, signFile.toFile());
            byte[] original = Files.readAllBytes(signFile);
            EVENTS.onPlayerLoggedIn(event);
            handler.onPlayerLoggedIn(event);
            mail.unloadMailData(id);
            EVENTS.onPlayerLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(actor.player));
            check(Arrays.equals(original, Files.readAllBytes(signFile)), "Unreadable sign-in data preserved");

            items.getCompoundTagAt(0)
                .setString("gtitMailRemaining", "bad");
            CompressedStreamTools.write(record, file.toFile());
            byte[] damaged = Files.readAllBytes(file);
            handler.onPlayerLoggedIn(event);
            mail.unloadMailData(id);
            check(Arrays.equals(damaged, Files.readAllBytes(file)), "Unreadable mail survives login and logout intact");
            logout(actor);
        } finally {
            NekoCurrencyRegistrar.nekoCoinItem = null;
        }
        System.out.println("PASS christmasRelogin");
    }
}
