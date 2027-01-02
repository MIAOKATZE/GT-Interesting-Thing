// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.pocket;

import com.cleanroommc.modularui.api.UpOrDown;
import com.cleanroommc.modularui.utils.Color;
import com.miaokatze.gtit.common.items.pocket.PocketAeChannelOps;
import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.common.items.pocket.PocketEssenceStore;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.Kind;
import com.miaokatze.gtit.common.items.pocket.PocketInventory;

public final class PocketGhostRequest {

    public enum Tool {

        REFILL,
        MEMORY,
        KEEP,
        RESET;

        public boolean acceptsSample() {
            return this == REFILL || this == MEMORY;
        }
    }

    public static String editRequest(Kind kind, int index, Tool tool, String sample) {
        return "EDIT|" + index
            + "|"
            + letterOf(kind)
            + "|"
            + tool.name()
            + (sample == null || sample.isEmpty() ? "" : "|" + sample);
    }

    public static String stepRequest(Kind kind, int index, UpOrDown direction, boolean fast) {
        return "STEP|" + index + "|" + letterOf(kind) + "|" + capSteps(direction, fast);
    }

    public enum Outcome {

        APPLIED,

        UNCHANGED,

        REJECTED
    }

    public static final class Decision {

        public final Outcome outcome;
        public final PocketFilterConfig.Kind kind;
        public final int slotIndex;

        Decision(Outcome outcome, PocketFilterConfig.Kind kind, int slotIndex) {
            this.outcome = outcome;
            this.kind = kind;
            this.slotIndex = slotIndex;
        }

        public boolean changed() {
            return outcome == Outcome.APPLIED;
        }
    }

    private static final Decision REJECT = new Decision(Outcome.REJECTED, null, PocketConstants.FILTER_SLOT_UNSET);

    private PocketGhostRequest() {}

    public static String setRequest(int slotIndex, String payloadKey) {
        if (isCapDirective(payloadKey)) {
            return PocketConstants.GHOST_REQUEST_CAP + PocketConstants.GHOST_REQUEST_SEPARATOR
                + slotIndex
                + PocketConstants.GHOST_REQUEST_SEPARATOR
                + capDirectiveTail(payloadKey);
        }
        return PocketConstants.GHOST_REQUEST_SET + PocketConstants.GHOST_REQUEST_SEPARATOR
            + slotIndex
            + PocketConstants.GHOST_REQUEST_SEPARATOR
            + payloadKey;
    }

    private static final String CAP_DIRECTIVE_PREFIX = PocketConstants.GHOST_REQUEST_CAP
        + PocketConstants.GHOST_REQUEST_SEPARATOR;

    public static String capDirective(PocketFilterConfig.Kind kind, int cap) {
        return CAP_DIRECTIVE_PREFIX + letterOf(kind) + PocketConstants.GHOST_REQUEST_SEPARATOR + cap;
    }

    public static boolean isCapDirective(String payloadKey) {
        return payloadKey != null && payloadKey.startsWith(CAP_DIRECTIVE_PREFIX);
    }

    public static String capRequest(int slotIndex, PocketFilterConfig.Kind kind, int cap) {
        return PocketConstants.GHOST_REQUEST_CAP + PocketConstants.GHOST_REQUEST_SEPARATOR
            + slotIndex
            + PocketConstants.GHOST_REQUEST_SEPARATOR
            + letterOf(kind)
            + PocketConstants.GHOST_REQUEST_SEPARATOR
            + cap;
    }

    private static String capDirectiveTail(String directive) {
        return directive.substring(CAP_DIRECTIVE_PREFIX.length());
    }

    public static String clearRequest(PocketFilterConfig.Kind kind, int slotIndex) {
        return PocketConstants.GHOST_REQUEST_CLEAR + PocketConstants.GHOST_REQUEST_SEPARATOR
            + slotIndex
            + PocketConstants.GHOST_REQUEST_SEPARATOR
            + letterOf(kind);
    }

    public static String flagRequest(int slotIndex, PocketFilterConfig.Kind kind, String gesture) {
        return PocketConstants.GHOST_REQUEST_FLAG + PocketConstants.GHOST_REQUEST_SEPARATOR
            + slotIndex
            + PocketConstants.GHOST_REQUEST_SEPARATOR
            + letterOf(kind)
            + PocketConstants.GHOST_REQUEST_SEPARATOR
            + gesture;
    }

    public static String letterOf(PocketFilterConfig.Kind kind) {
        if (kind == null) {
            return "";
        }
        switch (kind) {
            case ITEM:
                return PocketConstants.GHOST_KIND_ITEM;
            case FLUID:
                return PocketConstants.GHOST_KIND_FLUID;
            case ESSENCE:
                return PocketConstants.GHOST_KIND_ESSENCE;
            default:
                return "";
        }
    }

    public static PocketFilterConfig.Kind kindOf(String letter) {
        if (PocketConstants.GHOST_KIND_ITEM.equals(letter)) {
            return PocketFilterConfig.Kind.ITEM;
        }
        if (PocketConstants.GHOST_KIND_FLUID.equals(letter)) {
            return PocketFilterConfig.Kind.FLUID;
        }
        if (PocketConstants.GHOST_KIND_ESSENCE.equals(letter)) {
            return PocketFilterConfig.Kind.ESSENCE;
        }
        return null;
    }

    public static Decision apply(String request, PocketFilterConfig filters) {
        return apply(request, filters, null);
    }

    public static Decision apply(String request, PocketFilterConfig filters, PocketEssenceStore essenceCells) {
        return apply(request, filters, essenceCells, null);
    }

    public interface PayloadSource {

        String payloadKeyAt(PocketFilterConfig.Kind kind, int slotIndex);
    }

    public static Decision apply(String request, PocketFilterConfig filters, PocketEssenceStore essenceCells,
        PayloadSource payloads) {
        return apply(request, filters, essenceCells, payloads, 0, 0);
    }

    public static Decision apply(String request, PocketFilterConfig filters, PocketEssenceStore essenceCells,
        PayloadSource payloads, int stackCount, int capacityCount) {
        if (request == null || request.isEmpty() || filters == null) {
            return REJECT;
        }
        final String[] parts = request.split(java.util.regex.Pattern.quote(PocketConstants.GHOST_REQUEST_SEPARATOR), 4);
        if (parts.length < 2) {
            return REJECT;
        }
        final int slotIndex;
        try {
            slotIndex = Integer.parseInt(parts[1]);
        } catch (NumberFormatException ignored) {
            return REJECT;
        }
        if (parts.length == 4 && "EDIT".equals(parts[0])) {
            return edit(kindOf(parts[2]), slotIndex, parts[3], filters, essenceCells, payloads);
        }
        if (parts.length == 4 && "STEP".equals(parts[0])) {
            return step(kindOf(parts[2]), slotIndex, parts[3], filters, stackCount, capacityCount);
        }
        if (PocketConstants.GHOST_REQUEST_CLEAR.equals(parts[0])) {
            return parts.length != 3 ? REJECT : applyClear(parts, slotIndex, filters);
        }
        if (PocketConstants.GHOST_REQUEST_SET.equals(parts[0])) {
            if (parts.length != 3) return REJECT;
            PocketFilterConfig.Filter sample = PocketFilterConfig.parseKey(parts[2]);
            if (sample == null || !PocketFilterConfig.isAllowedSlotIndex(sample.kind(), slotIndex)
                || conflicts(payloads, sample.kind(), slotIndex, parts[2])) return REJECT;
            return applySet(slotIndex, parts[2], filters, essenceCells);
        }
        if (PocketConstants.GHOST_REQUEST_CAP.equals(parts[0])) {
            return parts.length != 4 ? REJECT : applyCap(slotIndex, parts[2], parts[3], filters);
        }
        if (PocketConstants.GHOST_REQUEST_FLAG.equals(parts[0])) {
            return parts.length != 4 ? REJECT
                : applyFlag(slotIndex, parts[2], parts[3], filters, essenceCells, payloads);
        }
        return REJECT;
    }

    private static boolean conflicts(PayloadSource source, Kind kind, int slot, String sample) {
        if (source == null) return false;
        String actual = source.payloadKeyAt(kind, slot);
        return actual != null && !actual.isEmpty() && !actual.equals(sample);
    }

    /** Resolve the sample against the server inventory before changing either flags or the filter. */
    private static Decision edit(Kind kind, int slot, String command, PocketFilterConfig filters,
        PocketEssenceStore cells, PayloadSource source) {
        if (kind == null || !PocketFilterConfig.isAllowedSlotIndex(kind, slot)) return REJECT;
        int split = command.indexOf('|');
        Tool tool;
        try {
            tool = Tool.valueOf(split < 0 ? command : command.substring(0, split));
        } catch (IllegalArgumentException ignored) {
            return REJECT;
        }
        if (split >= 0 && (!tool.acceptsSample() || split + 1 == command.length())) return REJECT;
        boolean changed;
        if (tool == Tool.RESET) {
            PocketFilterConfig.Filter prior = filters.at(kind, slot);
            changed = filters.removeAt(kind, slot);
            changed |= filters.setAttr(kind, slot, PocketConstants.GHOST_ATTR_NONE);
            changed |= filters.setUploadBlocked(kind, slot, false);
            if (cells != null && prior instanceof PocketFilterConfig.EssenceFilter aspect
                && !filters.containsEssence(aspect.tag)) {
                cells.releaseIfEmpty(aspect.tag);
            }
        } else if (tool == Tool.KEEP) {
            changed = filters.setUploadBlocked(kind, slot, !filters.uploadBlockedAt(kind, slot));
        } else {
            String sample = split < 0 ? "" : command.substring(split + 1);
            if (!sample.isEmpty() && conflicts(source, kind, slot, sample)) return REJECT;
            if (sample.isEmpty() && filters.at(kind, slot) == null && source != null) {
                sample = source.payloadKeyAt(kind, slot);
            }
            changed = false;
            if (sample != null && !sample.isEmpty()) {
                PocketFilterConfig.Filter parsed = PocketFilterConfig.parseKey(sample);
                if (parsed == null || parsed.kind() != kind) return REJECT;
                Decision applied = applySet(slot, sample, filters, cells);
                if (applied.outcome == Outcome.REJECTED) return REJECT;
                changed = applied.changed();
            }
            changed |= filters.setAttr(
                kind,
                slot,
                tool == Tool.REFILL ? PocketConstants.GHOST_ATTR_BIND : PocketConstants.GHOST_ATTR_MEMORY);
        }
        return new Decision(changed ? Outcome.APPLIED : Outcome.UNCHANGED, kind, slot);
    }

    /** Send relative steps so successive clicks need not wait for the previous server echo. */
    private static Decision step(Kind kind, int slot, String amount, PocketFilterConfig filters, int stackCount,
        int capacityCount) {
        if (kind == null || !PocketFilterConfig.isAllowedSlotIndex(kind, slot)) return REJECT;
        PocketFilterConfig.Filter filter = filters.at(kind, slot);
        if (filter == null || !filters.pullsFromCell(kind, slot)) return REJECT;
        int steps;
        try {
            steps = Integer.parseInt(amount);
        } catch (NumberFormatException ignored) {
            return REJECT;
        }
        if (Math.abs(steps) != 1 && Math.abs(steps) != capSteps(UpOrDown.UP, true)) return REJECT;
        int ceiling = switch (kind) {
            case ITEM -> PocketInventory
                .effectiveStorageLimit(stackCount, PocketAeChannelOps.stackFromContentKey(filter.key(), 1));
            case FLUID -> (int) Math
                .min(PocketConstants.FILTER_CAP_CEILING_FLUID, PocketConstants.fluidTankCapacityMl(capacityCount));
            case ESSENCE -> PocketConstants.essenceCapPerTag(stackCount > 0);
        };
        if (ceiling <= 0) return REJECT;
        int from = filter.cap() == PocketConstants.FILTER_CAP_UNSET ? ceiling : Math.min(ceiling, filter.cap());
        int next = nextCapEffective(
            kind,
            from,
            ceiling,
            capacityCount,
            steps > 0 ? UpOrDown.UP : UpOrDown.DOWN,
            Math.abs(steps) > 1);
        if (next == from) return new Decision(Outcome.UNCHANGED, kind, slot);
        filters.add(slot, filter.withCap(next));
        return new Decision(Outcome.APPLIED, kind, slot);
    }

    public static int nextAttr(int currentAttr, String gesture) {
        final int current = PocketConstants.normalizeGhostAttr(currentAttr);
        if (PocketConstants.GHOST_FLAG_BIND.equals(gesture)) {
            return current == PocketConstants.GHOST_ATTR_BIND ? PocketConstants.GHOST_ATTR_NONE
                : PocketConstants.GHOST_ATTR_BIND;
        }
        if (PocketConstants.GHOST_FLAG_MEMORY.equals(gesture)) {
            return current == PocketConstants.GHOST_ATTR_MEMORY ? PocketConstants.GHOST_ATTR_NONE
                : PocketConstants.GHOST_ATTR_MEMORY;
        }
        return current;
    }

    public static boolean nextUploadBlocked(boolean current, String gesture) {
        return PocketConstants.GHOST_FLAG_UPLOAD_BLOCK.equals(gesture) ? !current : current;
    }

    public static boolean isAttrGesture(String gesture) {
        return PocketConstants.GHOST_FLAG_BIND.equals(gesture) || PocketConstants.GHOST_FLAG_MEMORY.equals(gesture);
    }

    public static boolean isKnownGesture(String gesture) {
        return isAttrGesture(gesture) || PocketConstants.GHOST_FLAG_UPLOAD_BLOCK.equals(gesture);
    }

    public enum DragRoute {

        EXPLICIT_BIND,

        EXPLICIT_MEMORY,

        IMPLICIT_BIND,

        IGNORE
    }

    public static DragRoute dragRouteOf(int attr, boolean uploadBlocked) {
        final int normalized = PocketConstants.normalizeGhostAttr(attr);
        if (normalized == PocketConstants.GHOST_ATTR_BIND) {
            return DragRoute.EXPLICIT_BIND;
        }
        if (normalized == PocketConstants.GHOST_ATTR_MEMORY) {
            return DragRoute.EXPLICIT_MEMORY;
        }
        return uploadBlocked ? DragRoute.IGNORE : DragRoute.IMPLICIT_BIND;
    }

    public static boolean drawsGhostMask(boolean declared, int attr) {
        return declared || PocketConstants.normalizeGhostAttr(attr) != PocketConstants.GHOST_ATTR_NONE;
    }

    public static boolean capReadoutVisible(boolean declared, int attr) {
        return declared && PocketConstants.normalizeGhostAttr(attr) != PocketConstants.GHOST_ATTR_MEMORY;
    }

    public static String memoryBadgeText(int attr) {
        return PocketConstants.normalizeGhostAttr(attr) == PocketConstants.GHOST_ATTR_MEMORY ? "L" : "";
    }

    public static String uploadBlockBadgeText(boolean uploadBlocked) {
        return uploadBlocked ? "P" : "";
    }

    public static float memoryBadgeTop() {
        return CAP_READOUT_TOP;
    }

    public static float uploadBlockBadgeTop(int cellHeight) {
        return cellHeight - CAP_READOUT_MARGIN - BADGE_TEXT_PX * CAP_READOUT_SCALE;
    }

    public static float badgeLeftX() {
        return CAP_READOUT_MARGIN;
    }

    private static final float BADGE_TEXT_PX = 9f;

    public static int memoryBadgeColor() {
        return Color.BLUE.main;
    }

    public static int uploadBlockBadgeColor() {
        return Color.GREEN.main;
    }

    public static String flagsBlobOf(PocketFilterConfig filters) {
        if (filters == null || filters.hasNoFlags()) {
            return "";
        }
        final StringBuilder builder = new StringBuilder();
        for (PocketFilterConfig.FlagRecord record : filters.flagRecords()) {
            if (builder.length() > 0) {
                builder.append(FLAG_RECORD_SEPARATOR);
            }
            builder.append(letterOf(record.kind))
                .append(FLAG_FIELD_SEPARATOR)
                .append(record.slotIndex)
                .append(FLAG_FIELD_SEPARATOR)
                .append(record.attr)
                .append(FLAG_FIELD_SEPARATOR)
                .append(record.uploadBlocked ? 1 : 0);
        }
        return builder.toString();
    }

    private static final char FLAG_RECORD_SEPARATOR = ';';

    private static final char FLAG_FIELD_SEPARATOR = ',';

    public static int applyFlagsBlob(String blob, PocketFilterConfig target) {
        if (target == null) {
            return 0;
        }
        target.clearFlags();
        if (blob == null || blob.isEmpty()) {
            return 0;
        }
        int applied = 0;
        for (String record : blob.split(String.valueOf(FLAG_RECORD_SEPARATOR))) {
            final String[] parts = record.split(java.util.regex.Pattern.quote(String.valueOf(FLAG_FIELD_SEPARATOR)), 4);
            if (parts.length != 4) {
                continue;
            }
            final PocketFilterConfig.Kind kind = kindOf(parts[0]);
            if (kind == null) {
                continue;
            }
            final int slot;
            final int attr;
            final int blocked;
            try {
                slot = Integer.parseInt(parts[1]);
                attr = PocketConstants.normalizeGhostAttr(Integer.parseInt(parts[2]));
                blocked = Integer.parseInt(parts[3]);
            } catch (NumberFormatException ignored) {
                continue;
            }
            if (!PocketFilterConfig.isAllowedSlotIndex(kind, slot)) {
                continue;
            }
            target.setAttr(kind, slot, attr);
            target.setUploadBlocked(kind, slot, blocked != 0);
            applied++;
        }
        return applied;
    }

    private static Decision applyFlag(int slotIndex, String letter, String gesture, PocketFilterConfig filters,
        PocketEssenceStore essenceCells, PayloadSource payloads) {
        final PocketFilterConfig.Kind kind = kindOf(letter);
        if (kind == null || !PocketFilterConfig.isAllowedSlotIndex(kind, slotIndex) || !isKnownGesture(gesture)) {
            return REJECT;
        }
        final int currentAttr = filters.attrAt(kind, slotIndex);
        final boolean currentBlock = filters.uploadBlockedAt(kind, slotIndex);
        final int nextAttr = isAttrGesture(gesture) ? nextAttr(currentAttr, gesture) : currentAttr;
        final boolean nextBlock = nextUploadBlocked(currentBlock, gesture);
        if (nextAttr == currentAttr && nextBlock == currentBlock) {
            return new Decision(Outcome.UNCHANGED, kind, slotIndex);
        }
        if (isAttrGesture(gesture)) {
            final String payloadKey = payloads != null && nextAttr != PocketConstants.GHOST_ATTR_NONE
                && filters.at(kind, slotIndex) == null ? payloadKeyQuietly(payloads, kind, slotIndex) : null;
            if (isCrossRegionPayload(kind, payloadKey)) {
                return new Decision(Outcome.REJECTED, kind, slotIndex);
            }
            final boolean attrChanged = filters.setAttr(kind, slotIndex, nextAttr);
            boolean payloadDropped = false;
            if (nextAttr == PocketConstants.GHOST_ATTR_NONE) {
                payloadDropped = filters.removeAt(kind, slotIndex);
            } else if (payloadKey != null && !payloadKey.isEmpty()) {
                applySet(slotIndex, payloadKey, filters, essenceCells);
            }
            if (!attrChanged && !payloadDropped && filters.at(kind, slotIndex) == null) {
                return new Decision(Outcome.UNCHANGED, kind, slotIndex);
            }
        } else {
            filters.setUploadBlocked(kind, slotIndex, nextBlock);
        }
        return new Decision(Outcome.APPLIED, kind, slotIndex);
    }

    private static String payloadKeyQuietly(PayloadSource payloads, PocketFilterConfig.Kind kind, int slotIndex) {
        try {
            return payloads.payloadKeyAt(kind, slotIndex);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static boolean isCrossRegionPayload(PocketFilterConfig.Kind kind, String payloadKey) {
        if (payloadKey == null || payloadKey.isEmpty()) {
            return false;
        }
        final PocketFilterConfig.Filter parsed = PocketFilterConfig.parseKey(payloadKey);
        return parsed != null && parsed.kind() != kind;
    }

    private static Decision applyClear(String[] parts, int slotIndex, PocketFilterConfig filters) {
        final PocketFilterConfig.Kind kind = kindOf(parts[2]);
        if (kind == null || !PocketFilterConfig.isAllowedSlotIndex(kind, slotIndex)) {
            return REJECT;
        }
        return new Decision(filters.removeAt(kind, slotIndex) ? Outcome.APPLIED : Outcome.UNCHANGED, kind, slotIndex);
    }

    private static Decision applyCap(int slotIndex, String letter, String rawValue, PocketFilterConfig filters) {
        final PocketFilterConfig.Kind kind = kindOf(letter);
        if (kind == null || !PocketFilterConfig.isAllowedSlotIndex(kind, slotIndex)) {
            return REJECT;
        }
        final PocketFilterConfig.Filter current = filters.at(kind, slotIndex);
        if (current == null) {
            return new Decision(Outcome.REJECTED, kind, slotIndex);
        }
        final int requested;
        try {
            requested = Integer.parseInt(rawValue);
        } catch (NumberFormatException ignored) {
            return REJECT;
        }
        if (requested < PocketConstants.FILTER_CAP_MIN) {
            return REJECT;
        }
        final int ceiling = ceilingOf(kind);
        final int next = clampCap(requested, ceiling);
        if (next == current.cap()) {
            return new Decision(Outcome.UNCHANGED, kind, slotIndex);
        }
        filters.add(slotIndex, current.withCap(next));
        final PocketFilterConfig.Filter now = filters.at(kind, slotIndex);
        if (now == null || now.cap() != next) {
            return new Decision(Outcome.REJECTED, kind, slotIndex);
        }
        return new Decision(Outcome.APPLIED, kind, slotIndex);
    }

    private static Decision applySet(int slotIndex, String payloadKey, PocketFilterConfig filters,
        PocketEssenceStore essenceCells) {
        if (payloadKey.contains(PocketConstants.GHOST_REQUEST_SEPARATOR)) {
            return REJECT;
        }
        final PocketFilterConfig.Filter parsed = PocketFilterConfig.parseKey(payloadKey);
        if (parsed == null || !payloadKey.equals(parsed.key())) {
            return REJECT;
        }
        final PocketFilterConfig.Kind kind = parsed.kind();
        if (!PocketFilterConfig.isAllowedSlotIndex(kind, slotIndex) || !hasRequiredPayload(parsed)) {
            return REJECT;
        }
        PocketFilterConfig.Filter before = filters.at(kind, slotIndex);
        if (parsed instanceof PocketFilterConfig.EssenceFilter aspect && essenceCells != null
            && !essenceCells.assignCellAt(aspect.tag, slotIndex)) {
            return REJECT;
        }
        PocketFilterConfig.Filter now = filters.declare(kind, slotIndex, parsed);
        if (now == null) return REJECT;
        return new Decision(
            before != null && before.key()
                .equals(now.key()) ? Outcome.UNCHANGED : Outcome.APPLIED,
            kind,
            slotIndex);
    }

    private static boolean hasRequiredPayload(PocketFilterConfig.Filter parsed) {
        if (parsed instanceof PocketFilterConfig.FluidFilter fluid) {
            return !fluid.fluidName.isEmpty();
        }
        if (parsed instanceof PocketFilterConfig.EssenceFilter essence) {
            return !essence.typeId.isEmpty() && !essence.tag.isEmpty();
        }
        return true;
    }

    public static PocketFilterConfig.Filter rebuildAt(PocketFilterConfig.Kind kind, int slotIndex,
        PocketFilterConfig.Filter payload) {
        return PocketFilterConfig.rebuildAt(kind, slotIndex, payload);
    }

    public static PocketFilterConfig.Filter rebuildAt(PocketFilterConfig.Kind kind, int slotIndex,
        PocketFilterConfig.Filter payload, int cap) {
        return PocketFilterConfig.rebuildAt(kind, slotIndex, payload, cap);
    }

    public static int stepOf(PocketFilterConfig.Kind kind) {
        if (kind == null) {
            return PocketConstants.FILTER_CAP_MIN;
        }
        return switch (kind) {
            case ITEM -> PocketConstants.FILTER_CAP_STEP_ITEM;
            case FLUID -> PocketConstants.FILTER_CAP_STEP_FLUID;
            case ESSENCE -> PocketConstants.FILTER_CAP_STEP_ESSENCE;
        };
    }

    public static int ceilingOf(PocketFilterConfig.Kind kind) {
        if (kind == null) {
            return PocketConstants.FILTER_CAP_MIN;
        }
        return switch (kind) {
            case ITEM -> PocketConstants.FILTER_CAP_CEILING_ITEM_SERVER;
            case FLUID -> PocketConstants.FILTER_CAP_CEILING_FLUID;
            case ESSENCE -> PocketConstants.FILTER_CAP_CEILING_ESSENCE;
        };
    }

    public static int clampCap(int value, int ceiling) {
        return Math
            .min(Math.max(PocketConstants.FILTER_CAP_MIN, value), Math.max(PocketConstants.FILTER_CAP_MIN, ceiling));
    }

    private static int clampCapLong(long value, int ceiling) {
        final long effectiveCeiling = Math.max(PocketConstants.FILTER_CAP_MIN, ceiling);
        return (int) Math.min(Math.max((long) PocketConstants.FILTER_CAP_MIN, value), effectiveCeiling);
    }

    public static int nudgedCap(PocketFilterConfig.Kind kind, int current, int ceiling, int steps) {
        if (kind == null) {
            return PocketConstants.FILTER_CAP_UNSET;
        }
        final int from = current == PocketConstants.FILTER_CAP_UNSET ? ceiling : current;
        return clampCapLong((long) from + (long) steps * stepOf(kind), ceiling);
    }

    public static int capSteps(UpOrDown scrollDirection, boolean fast) {
        final int sign = scrollDirection == null ? 0 : scrollDirection.modifier;
        return sign * (fast ? PocketConstants.FILTER_CAP_FAST_MULTIPLIER : 1);
    }

    public static int nextCap(PocketFilterConfig.Kind kind, int currentRawCap, int itemMaxStackSize,
        UpOrDown scrollDirection, boolean fast) {
        return nudgedCap(
            kind,
            currentRawCap,
            PocketFilterConfig.defaultCap(kind, itemMaxStackSize),
            capSteps(scrollDirection, fast));
    }

    public static int nextCapEffective(PocketFilterConfig.Kind kind, int currentRawCap, int effectiveCeiling,
        boolean capacityUpgraded, UpOrDown scrollDirection, boolean fast) {
        return nextCapEffective(
            kind,
            currentRawCap,
            effectiveCeiling,
            capacityUpgraded ? PocketConstants.CAPACITY_UPGRADE_MAX_COUNT : 0,
            scrollDirection,
            fast);
    }

    public static int nextCapEffective(PocketFilterConfig.Kind kind, int currentRawCap, int effectiveCeiling,
        int capacityCount, UpOrDown scrollDirection, boolean fast) {
        final int from = currentRawCap == PocketConstants.FILTER_CAP_UNSET ? effectiveCeiling : currentRawCap;
        final int step = kind == PocketFilterConfig.Kind.FLUID
            ? (int) (PocketConstants.fluidTankCapacityMl(capacityCount) / PocketConstants.FILTER_CAP_PERCENT_STEPS)
            : stepOf(kind);
        return clampCapLong((long) from + (long) capSteps(scrollDirection, fast) * step, effectiveCeiling);
    }

    public static final float CAP_READOUT_SCALE = 0.5f;

    public static final float RESIDENT_TEXT_SCALE = 0.6f;

    public static final float STATUS_TEXT_SCALE = 0.8f;

    public static int hintTextColor() {
        return Color.WHITE.main;
    }

    public static int readoutTextColor() {
        return Color.WHITE.main;
    }

    public static int titleTextColor() {
        return Color.rgb(255, 224, 138);
    }

    public static final int CAP_READOUT_MARGIN = 1;

    public static final float CAP_READOUT_TOP = 2f;

    private static final float CAP_GLYPH_MAX_PX = 6f;

    public static int capReadoutColor() {
        return Color.ORANGE.main;
    }

    public static float capReadoutWidth(String text) {
        if (text == null || text.isEmpty()) {
            return 0f;
        }
        return text.length() * CAP_GLYPH_MAX_PX * CAP_READOUT_SCALE;
    }

    public static float capReadoutX(int cellWidth, float textWidth) {
        return cellWidth - CAP_READOUT_MARGIN - textWidth;
    }

    public static String capReadout(int cap) {
        return capReadout((long) cap);
    }

    public static String capReadout(long cap) {
        if (cap < 0L) {
            return "";
        }
        if (cap >= CAP_READOUT_BILLION_L) {
            return scaledSuffix(cap, CAP_READOUT_BILLION_L, "G");
        }
        if (cap >= CAP_READOUT_MILLION_L) {
            return scaledSuffix(cap, CAP_READOUT_MILLION_L, "M");
        }
        if (cap >= CAP_READOUT_THOUSAND) {
            return scaledSuffix(cap, CAP_READOUT_THOUSAND, "K");
        }
        return Long.toString(cap);
    }

    private static final int CAP_READOUT_THOUSAND = 1_000;
    private static final long CAP_READOUT_MILLION_L = 1_000_000L;
    private static final long CAP_READOUT_BILLION_L = 1_000_000_000L;

    private static String scaledSuffix(long value, long divisor, String suffix) {
        final long tenths = value / (divisor / 10);
        final String head = tenths % 10 == 0 ? Long.toString(tenths / 10) : (tenths / 10) + "." + (tenths % 10);
        return head + suffix;
    }

    public static String recordOf(PocketFilterConfig.Filter filter) {
        if (filter == null) {
            return "";
        }
        final StringBuilder builder = new StringBuilder();
        builder.append(filter.kind())
            .append(PocketConstants.GHOST_REQUEST_SEPARATOR)
            .append(filter.slotIndex())
            .append(PocketConstants.GHOST_REQUEST_SEPARATOR)
            .append(filter.key());
        if (filter.cap() != PocketConstants.FILTER_CAP_UNSET) {
            builder.append(PocketConstants.GHOST_REQUEST_SEPARATOR)
                .append(filter.cap());
        }
        return builder.toString();
    }

    public static PocketFilterConfig.Filter filterOf(String record) {
        if (record == null || record.isEmpty()) {
            return null;
        }
        final String[] parts = record.split(java.util.regex.Pattern.quote(PocketConstants.GHOST_REQUEST_SEPARATOR), 4);
        if (parts.length < 3) {
            return null;
        }
        final PocketFilterConfig.Kind kind;
        final int slotIndex;
        try {
            kind = PocketFilterConfig.Kind.valueOf(parts[0]);
            slotIndex = Integer.parseInt(parts[1]);
        } catch (RuntimeException ignored) {
            return null;
        }
        final PocketFilterConfig.Filter payload = PocketFilterConfig.parseKey(parts[2]);
        if (payload == null || payload.kind() != kind || !PocketFilterConfig.isAllowedSlotIndex(kind, slotIndex)) {
            return null;
        }
        int cap = PocketConstants.FILTER_CAP_UNSET;
        if (parts.length >= 4) {
            try {
                cap = Integer.parseInt(parts[3]);
            } catch (NumberFormatException ignored) {
                return null;
            }
            if (cap < PocketConstants.FILTER_CAP_MIN) {
                return null;
            }
        }
        return rebuildAt(kind, slotIndex, payload, cap);
    }
}
