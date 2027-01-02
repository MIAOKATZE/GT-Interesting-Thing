// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.nei;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtit.signin.SignInClientData;
import com.miaokatze.gtit.signin.StageQuestSync;
import com.miaokatze.gtit.trade.NekoPageRegistry;
import com.miaokatze.gtit.trade.v2.NekoBigItemStack;
import com.miaokatze.gtit.trade.v2.NekoFavouriteClient;
import com.miaokatze.gtit.trade.v2.NekoFavouritePacket;
import com.miaokatze.gtit.trade.v2.NekoMarketWindow;
import com.miaokatze.gtit.trade.v2.NekoTrade;
import com.miaokatze.gtit.trade.v2.NekoTradeDatabase;
import com.miaokatze.gtit.trade.v2.NekoTradeGroup;

import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.IUsageHandler;
import codechicken.nei.recipe.RecipeCatalysts;
import codechicken.nei.recipe.TemplateRecipeHandler;

/** One recipe per synchronized trade group, with bounded internal pages for every exchange and slot. */
public class NekoTradeRecipeHandler extends TemplateRecipeHandler {

    public static final String ID = "gtit.neko_trade";
    public static final String CARAVAN_ID = "gtit.neko_caravan";

    public static final class Caravan extends NekoTradeRecipeHandler {

        @Override
        public String getRecipeName() {
            return text("caravan");
        }

        @Override
        public String getOverlayIdentifier() {
            return CARAVAN_ID;
        }
    }

    public static final int HEIGHT = 138;
    private static final int SLOT_Y = 47;
    private static final int SLOT_SPACING = 18;
    private static final Rectangle PREVIOUS = new Rectangle(2, 101, 20, 12);
    private static final Rectangle NEXT = new Rectangle(144, 101, 20, 12);
    private static final Rectangle FILTER = new Rectangle(2, 1, 63, 12);
    private static final Rectangle SAVE = new Rectangle(147, 1, 18, 18);
    private static final ResourceLocation COIN = new ResourceLocation("gtit", "textures/items/miao_coin.png");
    private static final int QUEST_Y = 125;

    private enum Scope {
        CURRENT,
        ALL,
        DEFAULT,
        PRESET,
        CUSTOM
    }

    private Scope scope = Scope.CURRENT;
    private final EnumSet<Scope> scopes = EnumSet.noneOf(Scope.class);
    private long shift, day;
    private String stage;
    private StageQuestSync stageQuests;

    private static Scope source(NekoTradeGroup group) {
        var page = NekoPageRegistry.getPage(group.getTabId());
        return page == null ? Scope.CUSTOM
            : Scope.valueOf(
                page.getSource()
                    .name());
    }

    static boolean supplied(NekoTradeGroup group, String stage, long time) {
        var market = group.getMarket();
        return market == null || market.matches(stage) && market.isOpen(time);
    }

    private long databaseVersion = Long.MIN_VALUE;
    private ItemStack query;
    private boolean outputQuery;
    private boolean active;

    @Override
    public String getRecipeName() {
        return text("name");
    }

    @Override
    public String getOverlayIdentifier() {
        return ID;
    }

    @Override
    public String getGuiTexture() {
        return "minecraft:textures/gui/container/crafting_table.png";
    }

    @Override
    public void loadCraftingRecipes(String outputId, Object... results) {
        if (getOverlayIdentifier().equals(outputId) || "all".equals(outputId)) load(null, false);
        else super.loadCraftingRecipes(outputId, results);
    }

    @Override
    public void loadCraftingRecipes(ItemStack result) {
        load(result, true);
    }

    @Override
    public void loadUsageRecipes(ItemStack ingredient) {
        // Also cover NEI's plain usage route (catalyst style disabled or Ctrl held).
        load(RecipeCatalysts.containsCatalyst(this, ingredient) ? null : ingredient, false);
    }

    @Override
    public IUsageHandler getUsageAndCatalystHandler(String inputId, Object... ingredients) {
        // This handler has no crafting transfer rectangle; NEI's default catalyst path needs one.
        if ("item".equals(inputId) && RecipeCatalysts.containsCatalyst(this, (ItemStack) ingredients[0])) {
            NekoTradeRecipeHandler handler = (NekoTradeRecipeHandler) newInstance();
            handler.loadCraftingRecipes(getOverlayIdentifier());
            return handler;
        }
        return super.getUsageAndCatalystHandler(inputId, ingredients);
    }

    private void load(ItemStack item, boolean output) {
        query = item == null ? null : item.copy();
        outputQuery = output;
        active = true;
        rebuild();
    }

    private void rebuild() {
        long version = NekoTradeDatabase.INSTANCE.getVersion();
        long now = NekoFavouriteClient.now();
        shift = NekoMarketWindow.shiftId(now);
        day = NekoMarketWindow.dayId(now);
        stage = SignInClientData.rewardStage();
        stageQuests = StageQuestSync.current();
        arecipes.clear();
        boolean caravan = this instanceof Caravan;
        List<NekoTradeGroup> matchesQuery = new ArrayList<>();
        scopes.clear();
        scopes.add(Scope.ALL);
        for (NekoTradeGroup group : NekoTradeNeiData.groups()) {
            if (caravan != (group.getMarket() != null && group.getMarket()
                .isCaravan())) continue;
            if (query != null) {
                boolean matches = false;
                for (NekoTrade trade : group.getTrades()) {
                    if (NekoTradeNeiData.matches(trade, query, outputQuery)) {
                        matches = true;
                        break;
                    }
                }
                if (!matches) continue;
            }
            matchesQuery.add(group);
            if (supplied(group, stage, now)) scopes.add(Scope.CURRENT);
            if (!caravan) scopes.add(source(group));
        }
        // NEI discards handlers with zero rows. Offer a visibly marked preview for future-only hits.
        if (!scopes.contains(scope)) scope = Scope.ALL;
        for (var group : matchesQuery) {
            if (scope == Scope.ALL || (scope == Scope.CURRENT ? supplied(group, stage, now) : source(group) == scope))
                arecipes.add(new CachedGroup(group));
        }
        databaseVersion = version;
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        long now = NekoFavouriteClient.now();
        if (active
            && (databaseVersion != NekoTradeDatabase.INSTANCE.getVersion() || shift != NekoMarketWindow.shiftId(now)
                || day != NekoMarketWindow.dayId(now)
                || stageQuests != StageQuestSync.current()
                || !Objects.equals(stage, SignInClientData.rewardStage()))) {
            rebuild();
            if (Minecraft.getMinecraft().currentScreen instanceof GuiRecipe) {
                ((GuiRecipe<?>) Minecraft.getMinecraft().currentScreen).forceRefreshPage();
            }
        }
    }

    @Override
    public void drawBackground(int recipeIndex) {
        Gui.drawRect(0, 0, 166, HEIGHT, 0xFFE4E4E4);
        for (int side = 0; side < 2; side++) for (int slot = 0; slot < 12; slot++) {
            int x = (side == 0 ? 3 : 93) + slot % 4 * 18;
            int y = SLOT_Y + slot / 4 * SLOT_SPACING;
            Gui.drawRect(x - 1, y - 1, x + 17, y + 17, 0xFF888888);
            Gui.drawRect(x, y, x + 16, y + 16, 0xFFBBBBBB);
        }
    }

    @Override
    public void drawExtras(int recipeIndex) {
        if (recipeIndex >= arecipes.size()) return;
        CachedGroup recipe = (CachedGroup) arecipes.get(recipeIndex);
        NekoTradeGroup group = recipe.group;
        var market = group.getMarket();
        boolean saved = NekoFavouriteClient.isFavourite(group.getId(), recipe.page().tradeIndex);
        Gui.drawRect(FILTER.x, FILTER.y, 65, 13, 0xffc2d5e9);
        Gui.drawRect(SAVE.x, SAVE.y, 165, 19, saved ? 0xff4e9953 : 0xff777777);
        Gui.drawRect(148, 2, 164, 18, saved ? 0xffa3de93 : 0xffcccccc);
        GL11.glColor4f(1, 1, 1, 1);
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(COIN);
        Gui.func_152125_a(149, 3, 0, 0, 32, 32, 14, 14, 32, 128);
        draw("[" + text(scope.name()) + "]", 4, 3, 60, 0x183b6b);
        draw(NekoPageRegistry.getPageName(group.getTabId()) + " #" + group.getOrderId(), 68, 3, 77, 0x333333);
        long now = NekoFavouriteClient.now();
        String tier = StageQuestSync.stage(recipe.questId);
        String banner = market == null ? text(source(group).name())
            : market.stage() != null && (stage == null || stage.isEmpty()) ? text("unknown_stage")
                : !market.matches(stage) ? text("other_stage", market.stage())
                    : !market.isOpen(now) ? text("away") : text("in_stock");
        draw(banner, 2, 15, 143, supplied(group, stage, now) ? 0x285532 : 0xa13820);
        if (market != null && market.isCaravan()) {
            line(
                text(
                    "offer",
                    text("rarity" + market.rarityIndex(group.getCooldown())),
                    group.getCooldown() / 3600,
                    market.limit()),
                26);
        } else line(formatInterval(group.getCooldown()), 26);
        line(
            tier != null ? text("tier", tier)
                : market != null && market.stage() != null ? text("stage", market.stage())
                    : text(
                        "exchange",
                        recipe.page().tradeIndex + 1,
                        group.getTrades()
                            .size()),
            36);
        FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        font.drawString(" > ", 75, SLOT_Y + 23, 0x444444, false);
        font.drawString("[<]", 2, PREVIOUS.y + 1, 0x2255AA, false);
        font.drawString("[>]", 144, NEXT.y + 1, 0x2255AA, false);
        String pages = text("page", recipe.pageIndex + 1, recipe.pages.size());
        font.drawString(pages, (166 - font.getStringWidth(pages)) / 2, PREVIOUS.y + 1, 0x444444, false);
        if (market != null) draw(schedule(market, now), 2, 114, 145, 0x555555);
        else draw(
            text("limit", group.getMaxTrades() < 0 ? text("unlimited") : group.getMaxTrades()),
            2,
            114,
            145,
            0x555555);
        String quest = text("quest", NekoTradeBqClient.title(recipe.questId));
        if (NekoTradeBqClient.canOpen(recipe.questId) && Minecraft.getMinecraft().currentScreen instanceof GuiRecipe
            && questBounds(recipe).contains(
                ((GuiRecipe<?>) Minecraft.getMinecraft().currentScreen).getRecipeMousePosition(recipeIndex))) {
            quest = EnumChatFormatting.UNDERLINE + quest;
        }
        draw(quest, 2, QUEST_Y + 1, 145, 0x2255aa);
    }

    private static Rectangle questBounds(CachedGroup recipe) {
        FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        String label = font.trimStringToWidth(text("quest", NekoTradeBqClient.title(recipe.questId)), 145);
        return new Rectangle(2, QUEST_Y, font.getStringWidth(label), 12);
    }

    private static void line(String value, int y) {
        draw(value, 2, y, 162, 0x333333);
    }

    private static void draw(String value, int x, int y, int width, int colour) {
        FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        font.drawString(font.trimStringToWidth(value, width), x, y, colour, false);
    }

    private static String schedule(NekoMarketWindow market, long now) {
        return text(market.isOpen(now) ? "until" : "next", market.boundaryTime(now));
    }

    static String formatInterval(int cooldown) {
        return text("interval", cooldown < 0 ? text("none") : text("time", cooldown));
    }

    private static String text(String key, Object... values) {
        return StatCollector.translateToLocalFormatted("gtit.nei.trade." + key, values);
    }

    @Override
    public boolean mouseClicked(GuiRecipe<?> gui, int button, int recipeIndex) {
        if (button == 0 && recipeIndex < arecipes.size()) {
            CachedGroup recipe = (CachedGroup) arecipes.get(recipeIndex);
            Point position = gui.getRecipeMousePosition(recipeIndex);
            if (FILTER.contains(position)) {
                do scope = Scope.values()[(scope.ordinal() + 1) % Scope.values().length];
                while (!scopes.contains(scope));
                rebuild();
                gui.forceRefreshPage();
                return true;
            }
            if (SAVE.contains(position)) {
                int index = recipe.page().tradeIndex;
                NekoFavouritePacket
                    .request(recipe.group, index, !NekoFavouriteClient.isFavourite(recipe.group.getId(), index));
                return true;
            }
            if (PREVIOUS.contains(position) || NEXT.contains(position)) {
                recipe.pageIndex = Math
                    .floorMod(recipe.pageIndex + (NEXT.contains(position) ? 1 : -1), recipe.pages.size());
                recipe.buildStacks();
                gui.forceRefreshPage();
                return true;
            }
            if (questBounds(recipe).contains(position)) return NekoTradeBqClient.open(recipe.questId);
        }
        return super.mouseClicked(gui, button, recipeIndex);
    }

    @Override
    public List<String> handleTooltip(GuiRecipe<?> gui, List<String> tooltip, int recipeIndex) {
        if (recipeIndex < arecipes.size()) {
            CachedGroup recipe = (CachedGroup) arecipes.get(recipeIndex);
            Point position = gui.getRecipeMousePosition(recipeIndex);
            if (questBounds(recipe).contains(position))
                tooltip.add(text("quest", NekoTradeBqClient.title(recipe.questId)));
            if (PREVIOUS.contains(position) || NEXT.contains(position)) tooltip.add(text("paging_hint"));
            if (SAVE.contains(position)) tooltip.add(
                text(
                    NekoFavouriteClient.isFavourite(recipe.group.getId(), recipe.page().tradeIndex) ? "remove"
                        : "save"));
            else if (FILTER.contains(position)) tooltip.add(text("filter"));
            else if (new Rectangle(0, 0, 166, SLOT_Y).contains(position)) {
                tooltip.add(
                    text("group", NekoPageRegistry.getPageName(recipe.group.getTabId()), recipe.group.getOrderId()));
                tooltip.add(
                    recipe.group.getId()
                        .toString());
                var market = recipe.group.getMarket();
                if (market != null) tooltip.add(schedule(market, NekoFavouriteClient.now()));
                if (market != null && market.isCaravan()) tooltip.add(
                    text(
                        "offer",
                        text("rarity" + market.rarityIndex(recipe.group.getCooldown())),
                        recipe.group.getCooldown() / 3600,
                        market.limit()));
                else tooltip.add(
                    text("limit", recipe.group.getMaxTrades() < 0 ? text("unlimited") : recipe.group.getMaxTrades()));
                tooltip.add(
                    text(
                        "exchange",
                        recipe.page().tradeIndex + 1,
                        recipe.group.getTrades()
                            .size()));
                tooltip.add(
                    text(
                        recipe.trade()
                            .isRecordNBT() ? "strict" : "fuzzy"));
            }
        }
        return super.handleTooltip(gui, tooltip, recipeIndex);
    }

    @Override
    public List<String> handleItemTooltip(GuiRecipe<?> gui, ItemStack stack, List<String> tooltip, int recipeIndex) {
        if (recipeIndex < arecipes.size()) {
            CachedGroup recipe = (CachedGroup) arecipes.get(recipeIndex);
            for (TradeSlot slot : recipe.slots) if (gui.isMouseOver(slot, recipeIndex)) {
                tooltip.add(text(slot.output ? "output_hint" : "input_hint"));
                for (NekoBigItemStack option : slot.source.getOptions()) {
                    tooltip.add(
                        option.getStackSize() + " x "
                            + (option.hasOreDict() ? option.getOreDict()
                                : option.getBaseStack()
                                    .getDisplayName()));
                }
                break;
            }
        }
        return super.handleItemTooltip(gui, stack, tooltip, recipeIndex);
    }

    private static final class TradeSlot extends PositionedStack {

        final NekoBigItemStack source;
        final boolean output;

        TradeSlot(NekoBigItemStack source, boolean output, int index) {
            super(
                NekoTradeNeiData.displayStacks(source, output),
                (output ? 93 : 3) + index % 4 * 18,
                SLOT_Y + index / 4 * SLOT_SPACING);
            this.source = source;
            this.output = output;
        }
    }

    public final class CachedGroup extends CachedRecipe {

        final NekoTradeGroup group;
        final UUID questId;
        final List<NekoTradePages.Page> pages;
        final List<TradeSlot> slots = new ArrayList<>();
        final List<PositionedStack> inputs = new ArrayList<>();
        final List<PositionedStack> outputs = new ArrayList<>();
        int pageIndex;

        CachedGroup(NekoTradeGroup group) {
            this.group = group;
            questId = NekoTradeBqClient.quest(group);
            int[] inputCounts = new int[group.getTrades()
                .size()];
            int[] outputCounts = new int[inputCounts.length];
            for (int index = 0; index < inputCounts.length; index++) {
                NekoTrade trade = group.getTrades()
                    .get(index);
                inputCounts[index] = trade.getFromItems()
                    .size();
                outputCounts[index] = trade.getToItems()
                    .size();
            }
            pages = NekoTradePages.create(inputCounts, outputCounts);
            pageIndex = NekoTradeNeiData.queryPage(group, pages, query, outputQuery);
            buildStacks();
        }

        NekoTradePages.Page page() {
            return pages.get(pageIndex);
        }

        NekoTrade trade() {
            return group.getTrades()
                .get(page().tradeIndex);
        }

        void buildStacks() {
            slots.clear();
            inputs.clear();
            outputs.clear();
            addSlots(trade().getFromItems(), false, inputs);
            addSlots(trade().getToItems(), true, outputs);
        }

        private void addSlots(List<NekoBigItemStack> side, boolean output, List<PositionedStack> destination) {
            for (int slot = page().slotOffset; slot < Math.min(side.size(), page().slotOffset + 12); slot++) {
                TradeSlot positioned = new TradeSlot(side.get(slot), output, slot - page().slotOffset);
                slots.add(positioned);
                destination.add(positioned);
            }
        }

        @Override
        public PositionedStack getResult() {
            return null;
        }

        @Override
        public List<PositionedStack> getIngredients() {
            return getCycledIngredients(cycleticks / 20, inputs);
        }

        @Override
        public List<PositionedStack> getOtherStacks() {
            return getCycledIngredients(cycleticks / 20, outputs);
        }
    }
}
