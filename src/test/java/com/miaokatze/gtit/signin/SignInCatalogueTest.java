// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.signin;

import static com.miaokatze.gtit.testutil.ReflectTestHelper.get;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.set;
import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.nio.file.Paths;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.google.gson.JsonObject;
import com.miaokatze.gtit.client.nei.SignInRecipeHandler;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.reward.StageRewards;
import com.miaokatze.gtit.signin.SignInCatalogue.Kind;
import com.miaokatze.gtit.signin.SignInCatalogue.Row;

import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.ICraftingHandler;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** Runs in the native NEI test bootstrap with an actual catalogue packet and vanilla stand-ins for currencies. */
public final class SignInCatalogueTest {

    private SignInCatalogueTest() {}

    public static void run() throws Exception {
        check(StageRewards.load(Paths.get("nonexistent-reward-test.json")), "bundled reward catalogue");
        List<SignInRewardTier> streak = DailySignInConfig.getRewardTiers();
        List<SignInRewardTier> total = DailySignInConfig.getCumulativeTiers();
        List<OnlineTimeRewardTier> online = OnlineTimeConfig.getTiers();
        Object overrides = get(DailySignInConfig.class, "dayOverrides");
        Item coin = NekoCurrencyRegistrar.nekoCoinItem;
        Item rare = NekoCurrencyRegistrar.shimmeringNekoCoinItem;
        try {
            NekoCurrencyRegistrar.nekoCoinItem = Items.record_11;
            NekoCurrencyRegistrar.shimmeringNekoCoinItem = Items.record_wait;
            set(
                DailySignInConfig.class,
                "rewardTiers",
                Collections.singletonList(new SignInRewardTier(30, new SignInReward("shimmeringNeko", 5, null))));
            set(
                DailySignInConfig.class,
                "cumulativeTiers",
                Collections.singletonList(new SignInRewardTier(30, new SignInReward("neko", 100, null))));
            set(
                DailySignInConfig.class,
                "dayOverrides",
                Collections.singletonMap(1, new SignInReward("neko", 43, null)));
            set(OnlineTimeConfig.class, "tiers", OnlineTimeConfig.readTiers(new JsonObject()));
            SignInCatalogue received = roundTrip();
            check(
                SignInCatalogue.current() == null,
                "server construction and wire decode leave client state untouched");
            set(SignInCatalogue.class, "current", received);
            verifyRows(received);
            StageRewards.clear();
            verifyNei();
            check(
                roundTrip().rows()
                    .isEmpty(),
                "missing stage data must not create phantom pools");
            SignInClientData.resetSession();
            check(
                SignInCatalogue.current() == null && SignInCatalogue.quest("LV") == null,
                "disconnect forgets server previews and quest mappings");
            check(
                new SignInRecipeHandler().getAllRecipeHandler()
                    .numRecipes() == 0,
                "no local preview fallback");
        } finally {
            SignInCatalogue.clear();
            StageRewards.clear();
            set(DailySignInConfig.class, "rewardTiers", streak);
            set(DailySignInConfig.class, "cumulativeTiers", total);
            set(DailySignInConfig.class, "dayOverrides", overrides);
            set(OnlineTimeConfig.class, "tiers", online);
            NekoCurrencyRegistrar.nekoCoinItem = coin;
            NekoCurrencyRegistrar.shimmeringNekoCoinItem = rare;
        }
    }

    private static SignInCatalogue roundTrip() {
        ByteBuf buf = Unpooled.buffer();
        try {
            SignInCatalogue.create()
                .toBytes(buf);
            check(buf.readableBytes() < 1024 * 1024, "default public preview fits one S2C packet");
            SignInCatalogue decoded = new SignInCatalogue();
            decoded.fromBytes(buf);
            check(!buf.isReadable(), "catalogue consumed exactly");
            return decoded;
        } finally {
            buf.release();
        }
    }

    private static void verifyRows(SignInCatalogue catalogue) {
        List<Row> rows = catalogue.rows();
        check(
            rows.size() == 9 && rows.get(0).kind == Kind.WEEKDAY
                && rows.get(1).kind == Kind.WEEKEND
                && rows.get(2).kind == Kind.OVERRIDE
                && rows.get(3).kind == Kind.STREAK
                && rows.get(4).kind == Kind.TOTAL
                && rows.get(8).kind == Kind.ONLINE
                && rows.get(8).threshold == 21600,
            "distinct thresholds and sources");
        check(
            SignInCatalogue.quest("unknown") == null && SignInCatalogue.stage(new UUID(0, 0)) == null,
            "only actual stage quest IDs resolve");
        int index = 0;
        for (String id : StageRewards.stageIds()) {
            StageRewards.Tier tier = StageRewards.byId(id);
            check(tier.quest.equals(SignInCatalogue.quest(id)) && id.equals(SignInCatalogue.stage(tier.quest)), id);
            check(
                rows.get(2)
                    .reward(index)
                    .getCurrencyAmount() == 43,
                "override applies to every stage");
            check(
                rows.get(0)
                    .reward(index)
                    .getPool()
                    .revision()
                    == StageSignIn.daily(tier, false, catalogue.date())
                        .getPool()
                        .revision(),
                "actual daily rotation " + id);
            check(
                rows.get(3)
                    .reward(index)
                    .getPool().key.equals("streak30")
                    && rows.get(4)
                        .reward(index)
                        .getPool().key.equals("total30"),
                "different 30-day grants " + id);
            check(
                rows.get(8)
                    .reward(index)
                    .getPool()
                    .draws() == 4,
                "four online draws " + id);
            index++;
        }
    }

    private static void verifyNei() {
        SignInRecipeHandler registered = new SignInRecipeHandler();
        ICraftingHandler all = registered.getAllRecipeHandler();
        check(
            all.numRecipes() == StageRewards.stageIds()
                .size(),
            "one page per voltage");
        ICraftingHandler ordinary = registered.getRecipeHandler("item", new ItemStack(Items.record_11));
        check(ordinary.numRecipes() == all.numRecipes(), "currency query visits all applicable tiers");
        for (int i = 0; i < all.numRecipes(); i++) {
            int height = all.getRecipeHeight(i);
            check(height > 238 && ordinary.getRecipeHeight(i) < height, "native scrolling and filtered sections");
            for (PositionedStack slot : all.getOtherStacks(i)) {
                check(
                    slot.relx >= 0 && slot.relx + 16 <= 166 && slot.rely >= 0 && slot.rely + 16 <= height,
                    "each reward fits its page");
            }
        }
    }
}
