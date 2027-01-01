// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.reward;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import com.google.common.hash.Hashing;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.gtit.trade.v2.NekoBqBridge;
import com.miaokatze.gtit.trade.v2.NekoBqQuestIdParser;
import com.miaokatze.gtit.util.RewardConfigFile;

/** Immutable server catalog. Selections are made on the server, never from a client-supplied tier. */
public final class StageRewards {

    private static final List<String> IDS = Arrays
        .asList("石器", "蒸汽", "LV", "MV", "HV", "EV", "IV", "LuV", "ZPM", "UV", "UHV", "UEV", "UIV", "UMV", "UXV");
    public static final int MAX_CLAIM_OPTIONS = 40;
    public static final int MAX_CLAIM_DRAWS = 4;
    private static final String SIX_HOURS = "online21600";
    public static final Set<String> CLAIM_KEYS = Collections.unmodifiableSet(
        new HashSet<>(
            Arrays.asList(
                "weekday",
                "weekend",
                "streak7",
                "streak14",
                "streak30",
                "total30",
                "total100",
                "total365",
                "online1800",
                "online7200",
                "online18000",
                SIX_HOURS)));
    private static volatile StageRewards current;

    private Path path;
    private byte[] source;
    private final List<Tier> tiers = new ArrayList<>();
    private final Set<UUID> quests = new HashSet<>();
    private final Map<String, Festival> festivals = new HashMap<>();

    public static boolean isStageId(String id) {
        return IDS.contains(id);
    }

    public static final class Stack {

        public final String item;
        public final int meta, amount, minAmount;

        private Stack(JsonObject spec, boolean lottery) {
            item = string(spec, "item");
            check(item.matches("[a-zA-Z0-9_.|-]+:[a-zA-Z0-9_.-]+"), item);
            meta = spec.has("meta") ? number(spec, "meta", 0, 32767) : 0;
            amount = number(spec, "amount", 1, 64);
            check(lottery || !spec.has("minAmount"), "minAmount outside lottery");
            minAmount = spec.has("minAmount") ? number(spec, "minAmount", 1, amount) : amount;
        }
    }

    public static List<String> stageIds() {
        return Collections.unmodifiableList(IDS);
    }

    public static final class Bundle {

        public final int weight;
        public final List<Stack> items;

        /** Fixed lists can assign tickets independently of the shared catalog. */
        private Bundle(Bundle source, int tickets) {
            weight = tickets;
            items = source.items;
        }

        private Bundle(JsonObject entry, int max) {
            weight = number(entry, "weight", 1, 10000);
            items = stacks(entry.get("items"), max, false);
            for (Stack prize : items) {
                check(
                    !prize.item.equals("gtit:neko_coin") && !prize.item.equals("gtit:shimmering_neko_coin"),
                    "claim contains currency");
            }
        }
    }

    private static List<Bundle> bundles(JsonArray array, int maxOptions, int maxItems, boolean distinctItems) {
        return bundles(array, 2, maxOptions, maxItems, distinctItems);
    }

    private static List<Bundle> bundles(JsonArray array, int min, int maxOptions, int maxItems, boolean distinctItems) {
        check(array != null && array.size() >= min && array.size() <= maxOptions, "pool size");
        List<Bundle> result = new ArrayList<>(array.size());
        Set<List<String>> unique = new HashSet<>();
        for (JsonElement option : array) {
            check(option.isJsonObject(), "bundle");
            Bundle bundle = new Bundle(option.getAsJsonObject(), maxItems);
            List<String> contents = new ArrayList<>();
            for (Stack stack : bundle.items)
                contents.add(stack.item + "@" + stack.meta + (distinctItems ? "" : "*" + stack.amount));
            Collections.sort(contents);
            check(unique.add(contents), "duplicate bundle " + contents);
            result.add(bundle);
        }
        return Collections.unmodifiableList(result);
    }

    public static final class Claim {

        public final String currency;
        public final int amount, draws;
        public final List<Bundle> pool;
        public final boolean shared, uniform, local;
        private final int totalWeight;
        private final int[] positions;

        /** Original standalone pools keep the one-ticket, whole-bundle semantics. */
        public Claim(String key, JsonObject payout, JsonArray pool) {
            this(key, payout, pool, 0);
        }

        public Claim(String key, JsonObject payout, JsonArray pool, int sharedDraws) {
            this(key, payout, pool, sharedDraws, false);
        }

        public Claim(String key, JsonObject payout, JsonArray pool, int sharedDraws, boolean uniform) {
            this(
                key,
                payout,
                bundles(
                    pool,
                    MAX_CLAIM_OPTIONS,
                    sharedDraws != 0 || key.startsWith("online") ? 1 : 4,
                    sharedDraws != 0),
                sharedDraws,
                null,
                uniform,
                false);
        }

        /** An isolated stage/threshold can pay just coins, or grow back one weighted prize at a time. */
        public static Claim local(String key, JsonObject payout, JsonArray pool, int draws) {
            return new Claim(key, payout, bundles(pool, 0, MAX_CLAIM_OPTIONS, 1, true), draws, null, false, true);
        }

        private Claim(String key, JsonObject payout, List<Bundle> options, int count, int[] positions, boolean uniform,
            boolean local) {
            check(CLAIM_KEYS.contains(key) && payout != null, key);
            currency = string(payout, "currency");
            check("neko".equals(currency) || "shimmeringNeko".equals(currency), key);
            amount = number(payout, "amount", 1, Integer.MAX_VALUE);
            this.local = local;
            shared = !local && count != 0;
            draws = shared || local ? count : 1;
            check(draws >= (options.isEmpty() ? 0 : 1) && draws <= MAX_CLAIM_DRAWS && draws <= options.size(), key);
            check(!uniform || shared, key + " uniform");
            this.uniform = uniform;
            if (uniform) {
                List<Bundle> tickets = new ArrayList<>(options.size());
                for (Bundle option : options) tickets.add(new Bundle(option, 1));
                pool = Collections.unmodifiableList(tickets);
            } else pool = options;
            this.positions = positions;
            int total = 0;
            for (Bundle bundle : pool) total += bundle.weight;
            totalWeight = total;
        }

        /** Draw only at settlement. Subsequent draws exclude both the chosen item and its weight. */
        public List<Stack> pick(Random random) {
            if (draws == 0) return Collections.emptyList();
            int remaining = totalWeight;
            long used = 0L;
            List<Stack> result = draws == 1 ? Collections.emptyList() : new ArrayList<>(draws);
            for (int n = 0; n < draws; n++) {
                int ticket = random.nextInt(remaining);
                for (int i = 0; i < pool.size(); i++) {
                    if ((used & (1L << i)) != 0) continue;
                    Bundle bundle = pool.get(i);
                    ticket -= bundle.weight;
                    if (ticket < 0) {
                        if (draws == 1) return bundle.items;
                        result.addAll(bundle.items);
                        used |= 1L << i;
                        remaining -= bundle.weight;
                        break;
                    }
                }
            }
            return result;
        }
    }

    // Only the preview is deterministic. The date is the same server-local day as the entitlement.
    private static int[] sample(String day, String stage, String key, int size, int count) {
        long state = 1;
        String seed = day + "|" + stage + "|" + key;
        for (int i = 0; i < seed.length(); i++) state = (state * 131 + seed.charAt(i)) % 2147483647;
        if (state == 0) state = 1;
        int[] indices = new int[size];
        for (int i = 0; i < size; i++) indices[i] = i;
        for (int i = 0; i < count; i++) {
            state = state * 48271 % 2147483647;
            int j = i + (int) (state % (size - i));
            int tmp = indices[i];
            indices[i] = indices[j];
            indices[j] = tmp;
        }
        return Arrays.copyOf(indices, count);
    }

    private static List<Stack> stacks(JsonElement entries, int max, boolean lottery) {
        check(entries != null && entries.isJsonArray(), "items");
        JsonArray array = entries.getAsJsonArray();
        check(array.size() >= 1 && array.size() <= max, "item count");
        List<Stack> result = new ArrayList<>(array.size());
        for (JsonElement item : array) {
            check(item.isJsonObject(), "item");
            Stack stack = new Stack(item.getAsJsonObject(), lottery);
            check(!"StorageDrawers:tape".equals(stack.item) || stack.amount == 1, stack.item);
            result.add(stack);
        }
        return Collections.unmodifiableList(result);
    }

    public static final class Festival {

        public final String title, content;
        public final int days;

        private Festival(JsonObject spec) {
            title = string(spec, "title");
            content = string(spec, "content");
            days = number(spec, "days", 1, 7);
        }
    }

    public static final class Tier {

        public final String id;
        public final UUID quest;
        private final Map<String, List<Stack>> rows = new HashMap<>();

        private final Map<String, Claim> claims = new HashMap<>();
        private final Map<String, Rotation> rotations = new HashMap<>();
        public final List<Bundle> rewardPool;

        private Claim project(String key, JsonObject payout, int draws, int[] positions, boolean uniform,
            JsonArray weights) {
            List<Bundle> options = new ArrayList<>(positions.length);
            for (int i = 0; i < positions.length; i++) {
                Bundle option = rewardPool.get(positions[i]);
                options.add(weights == null ? option : new Bundle(option, number(weights.get(i), "weight", 1, 10000)));
            }
            return new Claim(key, payout, Collections.unmodifiableList(options), draws, positions, uniform, false);
        }

        private final class Rotation {

            final String key;
            final JsonObject payout;
            final int size, draws;
            private String date;
            private Claim snapshot;

            Rotation(String key, JsonObject payout, int size, int draws) {
                this.key = key;
                this.payout = payout;
                this.size = size;
                this.draws = draws;
                on(
                    java.time.LocalDate.now()
                        .toString());
            }

            synchronized Claim on(String day) {
                if (!day.equals(date)) {
                    snapshot = project(key, payout, draws, sample(day, id, key, rewardPool.size(), size), false, null);
                    date = day;
                }
                return snapshot;
            }
        }

        private void loadClaim(String key, JsonObject payout, JsonElement entry) {
            check(entry != null, key);
            if (entry.isJsonArray()) {
                claims.put(key, new Claim(key, payout, entry.getAsJsonArray()));
                return;
            }
            JsonObject rule = entry.getAsJsonObject();
            check(rule.has("sample") != rule.has("indices"), key);
            if (rule.has("weights")) check(
                rule.has("indices") && !rule.has("uniform")
                    && rule.get("weights")
                        .isJsonArray(),
                key + " weights");
            boolean uniform = false;
            if (rule.has("uniform")) {
                JsonElement flag = rule.get("uniform");
                check(
                    rule.has("indices") && flag.isJsonPrimitive()
                        && flag.getAsJsonPrimitive()
                            .isBoolean(),
                    key + " uniform");
                uniform = flag.getAsBoolean();
            }
            int draws = number(rule, "draws", 1, MAX_CLAIM_DRAWS);
            int max = Math.min(MAX_CLAIM_OPTIONS, rewardPool.size());
            if (rule.has("sample")) {
                rotations.put(key, new Rotation(key, payout, number(rule, "sample", 2, max), draws));
                return;
            }
            JsonArray array = rule.getAsJsonArray("indices");
            check(array.size() >= 2 && array.size() <= max, key);
            JsonArray weights = rule.getAsJsonArray("weights");
            check(weights == null || weights.size() == array.size(), key + " weight count");
            int[] indices = new int[array.size()];
            Set<Integer> used = new HashSet<>();
            for (int i = 0; i < indices.length; i++) {
                int n = number(array.get(i), key + " index", 0, rewardPool.size() - 1);
                check(used.add(n), key + " index " + n);
                indices[i] = n;
            }
            claims.put(key, project(key, payout, draws, indices, uniform, weights));
        }

        private final Map<String, List<Stack>> wheel = new HashMap<>();

        private Tier(JsonObject spec, Set<String> festivals, JsonObject coins, boolean rotating) {
            id = string(spec, "id");
            rewardPool = spec.has("rewardPool") ? bundles(spec.getAsJsonArray("rewardPool"), 256, 1, true)
                : Collections.emptyList();
            quest = NekoBqQuestIdParser.parse(string(spec, "quest"));
            for (Map.Entry<String, JsonElement> entry : spec.getAsJsonObject("items")
                .entrySet()) {
                String key = entry.getKey();
                boolean lottery = key.startsWith("lottery/");
                boolean festival = key.startsWith("festival/");
                check(
                    CLAIM_KEYS.contains(key) || (festival && festivals.contains(key.substring(9)))
                        || (lottery && key.matches("lottery/(neko|shimmering)/[a-z0-9_]+")),
                    key);
                int max = festival ? 5 : lottery || key.startsWith("online") ? 1 : 4;
                rows.put(key, stacks(entry.getValue(), max, lottery));
            }
            for (String name : festivals) check(rows.containsKey("festival/" + name), id + "/" + name);
            if (coins != null) {
                JsonObject pools = spec.getAsJsonObject("claimPools");
                check(
                    pools != null && pools.entrySet()
                        .size()
                        == coins.entrySet()
                            .size(),
                    id + "/claimPools");
                for (Map.Entry<String, JsonElement> entry : coins.entrySet()) {
                    String key = entry.getKey();
                    loadClaim(
                        key,
                        entry.getValue()
                            .getAsJsonObject(),
                        pools.get(key));
                }
            } else check(!spec.has("claimPools"), "missing claimCoins");
            if (spec.has("claimOverrides")) {
                for (Map.Entry<String, JsonElement> entry : spec.getAsJsonObject("claimOverrides")
                    .entrySet()) {
                    String key = entry.getKey();
                    check(coins != null && coins.has(key), id + "/" + key);
                    JsonObject override = entry.getValue()
                        .getAsJsonObject();
                    Claim local = Claim.local(
                        key,
                        override.getAsJsonObject("payout"),
                        override.getAsJsonArray("pool"),
                        number(override, "draws", 0, MAX_CLAIM_DRAWS));
                    rotations.remove(key);
                    claims.put(key, local);
                }
            }
            if (rotating) {
                JsonObject choices = spec.getAsJsonObject("wheel");
                check(choices != null, id + "/wheel");
                Set<String> occupied = new HashSet<>();
                for (Map.Entry<String, List<Stack>> row : rows.entrySet()) {
                    String key = row.getKey();
                    if (!key.startsWith("lottery/")) continue;
                    String prefix = key.substring(0, key.lastIndexOf('/') + 1);
                    List<Stack> alternatives = stacks(choices.get(key), 12, true);
                    reserve(
                        occupied,
                        prefix,
                        row.getValue()
                            .get(0));
                    for (Stack stack : alternatives) reserve(occupied, prefix, stack);
                    wheel.put(key, alternatives);
                }
                check(
                    wheel.size() == choices.entrySet()
                        .size(),
                    id + "/wheel");
            } else check(!spec.has("wheel"), "missing randomWheel");
        }

        private static void reserve(Set<String> occupied, String pool, Stack item) {
            check(occupied.add(pool + item.item + "@" + item.meta), "duplicate wheel prize " + item.item);
        }

        public Claim claim(String key) {
            return claim(
                key,
                java.time.LocalDate.now()
                    .toString());
        }

        public Claim claim(String key, String day) {
            Rotation rotation = rotations.get(key);
            return rotation == null ? claims.get(key) : rotation.on(day);
        }

        public List<Stack> wheel(String key) {
            return wheel.getOrDefault(key, Collections.emptyList());
        }

        public List<Stack> items(String key) {
            return rows.getOrDefault(key, Collections.emptyList());
        }
    }

    StageRewards(Reader reader) throws IOException {
        this(readCatalog(reader));
    }

    private static final String[] MILESTONES = { "streak7", "streak14", "streak30", "total30", "total100", "total365" };

    // SHA-256 of the six concatenated index arrays in v2.2.23, in IDS order.
    private static final String[] LEGACY_MILESTONES = {
        "542293329bde36e6c01f87248220abdbfad95ed7e7814e186903508c58de0101",
        "542293329bde36e6c01f87248220abdbfad95ed7e7814e186903508c58de0101",
        "2f0d043916dec06328eb51ce6a0f3b0b8b9ada33f3db5ddfb419b6db33eead89",
        "db692370a7843049be8c28091886663c6e16855074d0fc5bec145dfa5a9d00a7",
        "4e772529410ac764180b781df154234b27a3d7ca12daf90597473c7f21e423a8",
        "0a0fd609e4e39a7fda3d5087d5f8a9f352143766df06baa6b7f23b84a6253f11",
        "987b5d4d0d074ca456f6c26cb5ae7ab5611387560db8e0b3c5c1cef9a265d33e",
        "ccd34fb3a08c94d8f96dc4e3f8ac8ab3e4a4625381d55bd6c64048645b69f6a8",
        "a9ef1d1796510fc576023e965e5308639346dbf94d7679fac8337c0b91eb81d7",
        "fbd07510cd7c414edf73dc67ca84a61c75a078f277107207d08e0e5dc721b8c1",
        "cbeff56a51a5c5a583393c8379acbcd7e2b349c39fcac1666ca965bf5bc2846a",
        "bcc76af89fb4e0ffe00623627b48f4158125568fb0087b29632b84d6e83a44e6",
        "428ec9e76d24a56ab726f2a21372eb87c822a1fd3f1eb544487b71efb58ac1f7",
        "21ef828d48c0ebc7913a5224a08752dfa9c1a249a80f578ec25e400332768c18",
        "8ce82ae74eb5d3f18cb73598a8e51e3f7dace88cd6dc2f4ac25da22297cfd37f" };

    private static boolean stockMilestones(int index, JsonObject tier, JsonObject defaults) {
        JsonObject pools = tier.getAsJsonObject("claimPools");
        StringBuilder selectors = new StringBuilder();
        for (String key : MILESTONES) {
            JsonElement rule = pools.get(key);
            if (rule == null || !rule.isJsonObject()) return false;
            JsonObject spec = rule.getAsJsonObject();
            if (spec.has("weights") || spec.has("uniform")
                || !spec.has("indices")
                || !"3".equals(String.valueOf(spec.get("draws")))) return false;
            selectors.append(spec.get("indices"));
        }
        if (!LEGACY_MILESTONES[index].equals(
            Hashing.sha256()
                .hashString(selectors, StandardCharsets.UTF_8)
                .toString()))
            return false;

        // An unchanged list of indices can have a different meaning after a manual item reorder.
        JsonArray pool = tier.getAsJsonArray("rewardPool");
        JsonArray stock = defaults.getAsJsonArray("rewardPool");
        if (pool.size() != stock.size()) return false;
        for (int i = 0; i < pool.size(); i++) {
            JsonObject a = pool.get(i)
                .getAsJsonObject()
                .getAsJsonArray("items")
                .get(0)
                .getAsJsonObject();
            JsonObject b = stock.get(i)
                .getAsJsonObject()
                .getAsJsonArray("items")
                .get(0)
                .getAsJsonObject();
            if (!b.get("item")
                .equals(a.get("item")) || (a.has("meta") ? number(a, "meta", 0, 32767) : 0)
                    != b.get("meta")
                        .getAsInt())
                return false;
        }
        return true;
    }

    /** Upgrade shared catalogs in memory. Only an explicit successful save writes the resulting rules. */
    private static JsonObject readCatalog(Reader reader) throws IOException {
        JsonObject data = new JsonParser().parse(reader)
            .getAsJsonObject();
        JsonObject coins = data.getAsJsonObject("claimCoins");
        if (coins == null || coins.has(SIX_HOURS)) return data;
        JsonArray tiers = data.getAsJsonArray("tiers");
        for (JsonElement row : tiers) {
            JsonObject tier = row.getAsJsonObject();
            JsonObject pools = tier.getAsJsonObject("claimPools");
            if (pools == null || pools.has(SIX_HOURS)
                || !tier.has("rewardPool")
                || tier.getAsJsonArray("rewardPool")
                    .size() < 4)
                return data;
        }
        check(tiers.size() == IDS.size(), "incomplete tiers");
        JsonObject stock;
        try (Reader bundled = reader(null)) {
            stock = new JsonParser().parse(bundled)
                .getAsJsonObject();
        }
        coins.add(
            SIX_HOURS,
            stock.getAsJsonObject("claimCoins")
                .get(SIX_HOURS));
        for (int i = 0; i < tiers.size(); i++) {
            JsonObject tier = tiers.get(i)
                .getAsJsonObject();
            JsonObject pools = tier.getAsJsonObject("claimPools");
            JsonObject defaults = stock.getAsJsonArray("tiers")
                .get(i)
                .getAsJsonObject();
            JsonObject rules = defaults.getAsJsonObject("claimPools");
            if (stockMilestones(i, tier, defaults)) {
                for (String key : MILESTONES) {
                    JsonObject upgraded = pools.getAsJsonObject(key);
                    JsonObject replacement = rules.getAsJsonObject(key);
                    upgraded.add("indices", replacement.get("indices"));
                    upgraded.add("weights", replacement.get("weights"));
                }
            }
            JsonObject six = rules.getAsJsonObject(SIX_HOURS);
            six.addProperty(
                "sample",
                Math.min(
                    six.get("sample")
                        .getAsInt(),
                    tier.getAsJsonArray("rewardPool")
                        .size()));
            pools.add(SIX_HOURS, six);
        }
        return data;
    }

    private StageRewards(JsonObject data) {
        JsonObject coins = data.getAsJsonObject("claimCoins");
        if (coins != null) {
            for (String key : CLAIM_KEYS) check(key.equals(SIX_HOURS) || coins.has(key), "claimCoins/" + key);
            for (Map.Entry<String, JsonElement> entry : coins.entrySet())
                check(CLAIM_KEYS.contains(entry.getKey()), "claimCoins");
        }
        number(data, "version", 1, 1);
        for (Map.Entry<String, JsonElement> entry : data.getAsJsonObject("festivals")
            .entrySet()) {
            check(
                !entry.getKey()
                    .trim()
                    .isEmpty(),
                "festival name");
            festivals.put(
                entry.getKey(),
                new Festival(
                    entry.getValue()
                        .getAsJsonObject()));
        }
        for (JsonElement row : data.getAsJsonArray("tiers")) {
            Tier tier = new Tier(row.getAsJsonObject(), festivals.keySet(), coins, data.has("randomWheel"));
            check(
                tiers.size() < IDS.size() && IDS.get(tiers.size())
                    .equals(tier.id) && tier.quest != null && quests.add(tier.quest),
                tier.id);
            tiers.add(tier);
        }
        check(tiers.size() == IDS.size(), "incomplete tiers");
    }

    private static void check(boolean valid, String key) {
        if (!valid) throw new IllegalArgumentException("Invalid stage rewards: " + key);
    }

    private static int number(JsonObject spec, String key, int min, int max) {
        return number(spec.get(key), key, min, max);
    }

    private static int number(JsonElement value, String key, int min, int max) {
        check(
            value != null && value.isJsonPrimitive()
                && value.getAsJsonPrimitive()
                    .isNumber(),
            key);
        int n = value.getAsBigDecimal()
            .intValueExact();
        check(n >= min && n <= max, key);
        return n;
    }

    private static String string(JsonObject spec, String key) {
        check(
            spec.has(key) && spec.getAsJsonPrimitive(key)
                .isString(),
            key);
        String value = spec.get(key)
            .getAsString();
        check(
            !value.trim()
                .isEmpty(),
            key);
        return value;
    }

    /** A failed hot reload keeps the last valid table. Never replace an administrator file. */
    public static synchronized boolean load(Path file) {
        boolean custom = Files.exists(file);
        try {
            byte[] bytes = custom ? Files.readAllBytes(file) : null;
            StageRewards next;
            try (Reader reader = reader(bytes)) {
                next = new StageRewards(reader);
            }
            next.path = file;
            next.source = bytes;
            current = next;
            GTInterestingThing.LOG.info(
                "[GTIT] Loaded {} reward tiers, {} festivals from {}",
                next.tiers.size(),
                next.festivals.size(),
                custom ? file : "bundled defaults");
            return true;
        } catch (IOException | RuntimeException failure) {
            GTInterestingThing.LOG.error("[GTIT] Invalid reward catalog, retaining previous rules", failure);
            return false;
        }
    }

    /** Publish only after the complete edited document validates. Preserve unknown fields and admin overrides. */
    public static synchronized void saveClaim(String stageId, String key, JsonObject payout, JsonArray pool)
        throws IOException {
        saveClaim(stageId, key, payout, pool, null, 0);
    }

    public static synchronized void saveClaim(String stageId, String key, JsonObject payout, JsonArray pool,
        Claim expected, int draws) throws IOException {
        saveClaim(stageId, key, payout, pool, expected, draws, false);
    }

    public static synchronized void saveClaim(String stageId, String key, JsonObject payout, JsonArray pool,
        Claim expected, int draws, boolean local) throws IOException {
        StageRewards active = current;
        check(active != null && active.path != null && isStageId(stageId) && CLAIM_KEYS.contains(key), key);
        Claim existing = byId(stageId).claim(key);
        check(existing != null && (expected == null || expected == existing), "claim changed");
        Path path = active.path;
        if (active.source == null ? Files.exists(path) : !Arrays.equals(active.source, Files.readAllBytes(path))) {
            throw new IOException("Stage rewards changed on disk. Reload before editing.");
        }
        JsonObject root;
        try (Reader reader = reader(active.source)) {
            root = readCatalog(reader);
        }
        JsonObject tier = root.getAsJsonArray("tiers")
            .get(IDS.indexOf(stageId))
            .getAsJsonObject();
        // Never replace global coins or shared item rows when clearing a single stage and reward.
        if (local) {
            check(expected != null, "missing claim revision");
            JsonObject override = new JsonObject();
            override.add("payout", payout);
            override.add("pool", pool);
            override.addProperty("draws", draws);
            if (!tier.has("claimOverrides")) tier.add("claimOverrides", new JsonObject());
            tier.getAsJsonObject("claimOverrides")
                .add(key, override);
        } else {
            check(!existing.local, "local claim");
            root.getAsJsonObject("claimCoins")
                .add(key, payout);
        }
        if (!local && existing.shared) {
            // Change exactly the visible source rows without converting a daily sample into a static list.
            check(pool.size() == existing.positions.length, "edit pool membership in BQIT");
            JsonObject rule = tier.getAsJsonObject("claimPools")
                .getAsJsonObject(key);
            if (expected != null) rule.addProperty("draws", draws);
            JsonArray source = tier.getAsJsonArray("rewardPool");
            JsonArray weights = rule.has("weights") ? new JsonArray() : null;
            for (int i = 0; i < existing.positions.length; i++) {
                JsonObject edit = pool.get(i)
                    .getAsJsonObject();
                JsonObject row = source.get(existing.positions[i])
                    .getAsJsonObject();
                number(edit, "weight", 1, existing.uniform ? 1 : 10000);
                if (weights != null) weights.add(edit.get("weight"));
                else if (!existing.uniform) row.add("weight", edit.get("weight"));
                row.add("items", edit.get("items"));
            }
            if (weights != null) rule.add("weights", weights);
        } else if (!local) tier.getAsJsonObject("claimPools")
            .add(key, pool);
        StageRewards next = new StageRewards(root);
        String json = new GsonBuilder().disableHtmlEscaping()
            .setPrettyPrinting()
            .create()
            .toJson(root) + "\n";
        next.path = path;
        next.source = json.getBytes(StandardCharsets.UTF_8);
        RewardConfigFile.write(path, json);
        current = next;
    }

    private static Reader reader(byte[] source) throws IOException {
        // Only exact, untouched weighted and uniform preview exports opt into the latest defaults.
        String digest = source == null ? null
            : Hashing.sha256()
                .hashBytes(source)
                .toString();
        boolean stock = source == null
            || "1b8497a6b7474f4be0dfa4de2d1596ef4e138663722f819ddfbae150ffa5601a".equals(digest)
            || "1860af21abab38255abbe398889c1849e0f5893e6ca4d869292a6a78e5f15e9d".equals(digest);
        InputStream in = stock ? StageRewards.class.getResourceAsStream("/assets/gtit/stage_rewards.json")
            : new ByteArrayInputStream(source);
        if (in == null) throw new IOException("Missing bundled stage rewards");
        return new InputStreamReader(in, StandardCharsets.UTF_8);
    }

    public static boolean reload() {
        return load(
            cpw.mods.fml.common.Loader.instance()
                .getConfigDir()
                .toPath()
                .resolve("gtit/stage_rewards.json"));
    }

    public static Tier byId(String id) {
        StageRewards data = current;
        int i = IDS.indexOf(id);
        return data == null || i < 0 ? null : data.tiers.get(i);
    }

    public static synchronized void clear() {
        current = null;
    }

    public static Festival festival(String name) {
        StageRewards data = current;
        return data == null ? null : data.festivals.get(name);
    }

    public static boolean isEntrance(Set<UUID> changed) {
        StageRewards data = current;
        return data != null && !Collections.disjoint(data.quests, changed);
    }

    Tier highest(Predicate<UUID> complete) {
        for (int i = tiers.size() - 1; i > 0; --i) {
            Tier tier = tiers.get(i);
            if (complete.test(tier.quest)) return tier;
        }
        return tiers.get(0);
    }

    /** A new player starts in stone. A missing database or unreadable progress is not a new player. */
    public static Tier forPlayer(UUID player) {
        StageRewards data = current;
        if (data == null || player == null || !NekoBqBridge.questExistsStrict(data.tiers.get(0).quest)) return null;
        Tier tier = data.highest(id -> NekoBqBridge.isQuestCompletedStrict(player, id));
        return NekoBqBridge.progressAvailable(player) ? tier : null;
    }
}
