// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.nei;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import com.github.bsideup.jabel.Desugar;
import com.miaokatze.gtit.common.api.enums.GTITItemList;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.reward.StageRewards;
import com.miaokatze.gtit.signin.RewardItem;
import com.miaokatze.gtit.signin.SignInCatalogue;
import com.miaokatze.gtit.signin.SignInCatalogue.Kind;
import com.miaokatze.gtit.signin.SignInCatalogue.Row;
import com.miaokatze.gtit.signin.SignInPool;
import com.miaokatze.gtit.signin.SignInReward;

import codechicken.nei.NEIServerUtils;
import codechicken.nei.PositionedStack;
import codechicken.nei.api.API;
import codechicken.nei.event.NEIRegisterHandlerInfosEvent;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.HandlerInfo;
import codechicken.nei.recipe.IUsageHandler;
import codechicken.nei.recipe.RecipeCatalysts;
import codechicken.nei.recipe.TemplateRecipeHandler;

/** One scrollable NEI recipe per voltage tier. NEI owns scrolling and clipping, as for Enhanced Loot Bags. */
public final class SignInRecipeHandler extends TemplateRecipeHandler {

    public static final String ID = "gtit.signin";
    private static final int WIDTH = 166;
    private static final int COLUMNS = 9;
    private static final int HEADER = 13;
    private static final Map<SignInCatalogue, List<List<Section>>> TABLES = new WeakHashMap<>();
    private SignInCatalogue snapshot;
    private ItemStack query;
    private boolean active;

    public static void register() {
        SignInRecipeHandler handler = new SignInRecipeHandler();
        API.registerRecipeHandler(handler);
        API.registerUsageHandler(handler);
        API.addRecipeCatalyst(GTITItemList.NekoVendingMachine.get(1), ID);
    }

    public static void registerInfo(NEIRegisterHandlerInfosEvent event, String name) {
        event.registerHandlerInfo(
            new HandlerInfo.Builder(ID, name, "gtit").setHeight(238)
                .setWidth(WIDTH)
                .setMaxRecipesPerPage(1)
                .setMultipleWidgetsAllowed(false)
                .setShowFavoritesButton(false)
                .setShowOverlayButton(false)
                .setDisplayStack(new ItemStack(Items.book))
                .build());
    }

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
        if (ID.equals(outputId) || "all".equals(outputId)) loadCraftingRecipes((ItemStack) null);
        else super.loadCraftingRecipes(outputId, results);
    }

    @Override
    public void loadCraftingRecipes(ItemStack result) {
        query = result == null ? null : result.copy();
        active = true;
        rebuild();
    }

    @Override
    public void loadUsageRecipes(ItemStack ingredient) {
        if (RecipeCatalysts.containsCatalyst(this, ingredient)) loadCraftingRecipes(ID);
    }

    @Override
    public IUsageHandler getUsageAndCatalystHandler(String inputId, Object... ingredients) {
        return getUsageHandler(inputId, ingredients);
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        if (!active || snapshot == SignInCatalogue.current()) return;
        rebuild();
        if (Minecraft.getMinecraft().currentScreen instanceof GuiRecipe<?>gui) gui.forceRefreshPage();
    }

    private void rebuild() {
        arecipes.clear();
        snapshot = SignInCatalogue.current();
        if (snapshot == null) return;
        List<List<Section>> tables = tables(snapshot);
        for (int tier = 0; tier < tables.size(); tier++) {
            Page page = new Page(
                StageRewards.stageIds()
                    .get(tier));
            for (Section section : tables.get(tier)) {
                if (query == null || section.drops.stream()
                    .anyMatch(drop -> drop.matches(query))) page.add(section);
            }
            if (!page.outputs.isEmpty()) arecipes.add(page);
        }
    }

    // Resolve stacks only once per server snapshot, including when NEI searches on a worker thread.
    private static synchronized List<List<Section>> tables(SignInCatalogue catalogue) {
        return TABLES.computeIfAbsent(catalogue, data -> {
            List<List<Section>> tables = new ArrayList<>();
            for (int tier = 0; tier < StageRewards.stageIds()
                .size(); tier++) {
                List<Section> sections = new ArrayList<>();
                for (Row row : data.rows()) {
                    Section section = new Section(row, row.reward(tier));
                    if (!section.drops.isEmpty()) sections.add(section);
                }
                tables.add(sections);
            }
            return tables;
        });
    }

    @Desugar
    private record Drop(ItemStack stack, int group) {

        boolean matches(ItemStack query) {
            return query != null && query.getItem() == stack.getItem()
                && NEIServerUtils.areStacksSameTypeCraftingWithNBT(query, stack);
        }
    }

    private static final class Section {

        final Row row;
        final SignInPool pool;
        final List<Drop> drops = new ArrayList<>();

        Section(Row row, SignInReward reward) {
            this.row = row;
            pool = reward.getPool();
            if (reward.hasCurrency())
                add(NekoCurrencyRegistrar.getItemStack(reward.getCurrencyId(), reward.getCurrencyAmount()), -1);
            for (RewardItem item : reward.getItems()) add(RewardItem.resolveRewardItemStack(item), -1);
            if (pool == null || pool.draws() == 0) return;
            for (int i = 0; i < pool.size(); i++) {
                for (StageRewards.Stack item : pool.claim.pool.get(i).items) {
                    add(RewardItem.resolveRewardItemStack(new RewardItem(item.item, item.amount, item.meta, "")), i);
                }
            }
        }

        private void add(ItemStack stack, int group) {
            if (stack != null && stack.stackSize > 0) drops.add(new Drop(stack, group));
        }

        String label() {
            int n = row.threshold;
            if (row.kind == Kind.ONLINE)
                return text("ONLINE", n % 60 == 0 ? text("minutes", n / 60) : text("seconds", n));
            return text(row.kind.name(), n);
        }

        String fixedLabel() {
            return text(row.kind == Kind.WEEKDAY || row.kind == Kind.WEEKEND ? "base" : "fixed");
        }
    }

    @Desugar
    private record Band(int y, Section section) {}

    private static final class Slot extends PositionedStack {

        final Section section;
        final Drop drop;
        final boolean highlight;

        Slot(Section section, int index, int y, ItemStack query) {
            super(section.drops.get(index).stack.copy(), 3 + index % COLUMNS * 18, y + index / COLUMNS * 18, false);
            this.section = section;
            drop = section.drops.get(index);
            highlight = drop.matches(query);
        }
    }

    private final class Page extends CachedRecipe {

        final String stage;
        final List<Band> bands = new ArrayList<>();
        final List<PositionedStack> outputs = new ArrayList<>();
        int height = HEADER;

        Page(String stage) {
            this.stage = stage;
        }

        void add(Section section) {
            bands.add(new Band(height, section));
            height += HEADER;
            for (int i = 0; i < section.drops.size(); i++) outputs.add(new Slot(section, i, height + 1, query));
            height += 18 * ((section.drops.size() + COLUMNS - 1) / COLUMNS) + 2;
        }

        @Override
        public PositionedStack getResult() {
            return null;
        }

        @Override
        public List<PositionedStack> getOtherStacks() {
            return outputs;
        }
    }

    @Override
    public int getRecipeHeight(int recipeIndex) {
        return recipeIndex < arecipes.size() ? ((Page) arecipes.get(recipeIndex)).height : HEADER;
    }

    @Override
    public void drawBackground(int recipeIndex) {
        if (recipeIndex >= arecipes.size()) return;
        Page page = (Page) arecipes.get(recipeIndex);
        Gui.drawRect(0, 0, WIDTH, page.height, 0xFFE4E4E4);
        Gui.drawRect(0, 0, WIDTH, HEADER, 0xFF62503D);
        for (Band band : page.bands) Gui.drawRect(0, band.y, WIDTH, band.y + HEADER - 1, 0xFFF2D6AC);
        for (PositionedStack stack : page.outputs) {
            Slot slot = (Slot) stack;
            int x = slot.relx, y = slot.rely;
            Gui.drawRect(x - 1, y - 1, x + 17, y + 17, slot.highlight ? 0xFF1D7A50 : 0xFF888888);
            Gui.drawRect(
                x,
                y,
                x + 16,
                y + 16,
                slot.highlight ? 0xFFA9F2BF : slot.drop.group < 0 ? 0xFFFFE4A3 : 0xFFBBBBBB);
        }
    }

    @Override
    public void drawExtras(int recipeIndex) {
        if (recipeIndex >= arecipes.size()) return;
        Page page = (Page) arecipes.get(recipeIndex);
        header(0, text("stage", page.stage), snapshot.date(), 0xFFFFF0D2);
        for (Band band : page.bands) {
            Section section = band.section;
            SignInPool pool = section.pool;
            String detail = pool == null || pool.draws() == 0 ? section.fixedLabel() : text("draw", pool.draws());
            header(band.y, section.label(), detail, 0xFF48311C);
        }
    }

    private static void header(int y, String title, String detail, int color) {
        FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        int right = WIDTH - 3 - font.getStringWidth(detail);
        font.drawString(font.trimStringToWidth(title, right - 6), 3, y + 2, color, false);
        font.drawString(detail, right, y + 2, color, false);
    }

    @Override
    public List<String> handleItemTooltip(GuiRecipe<?> gui, ItemStack stack, List<String> tooltip, int recipeIndex) {
        if (recipeIndex >= arecipes.size()) return tooltip;
        Page page = (Page) arecipes.get(recipeIndex);
        for (PositionedStack output : page.outputs) {
            if (!gui.isMouseOver(output, recipeIndex)) continue;
            Slot slot = (Slot) output;
            Section section = slot.section;
            int group = slot.drop.group;
            tooltip.add(text("stage", page.stage) + " · " + section.label());
            tooltip.add(text("amount", slot.drop.stack.stackSize));
            if (group < 0) {
                tooltip.add(section.fixedLabel());
            } else {
                SignInPool pool = section.pool;
                tooltip.add(text("chance", group + 1, pool.chance(group)));
                if (pool.draws() > 1) tooltip.add(text("unique", pool.draws()));
                if (pool.claim.pool.get(group).items.size() > 1) {
                    tooltip.add(text("together"));
                    for (Drop drop : section.drops) {
                        if (drop.group == group)
                            tooltip.add(drop.stack.stackSize + " × " + drop.stack.getDisplayName());
                    }
                }
            }
            break;
        }
        return tooltip;
    }

    private static String text(String key, Object... values) {
        return StatCollector.translateToLocalFormatted("gtit.nei.signin." + key, values);
    }
}
