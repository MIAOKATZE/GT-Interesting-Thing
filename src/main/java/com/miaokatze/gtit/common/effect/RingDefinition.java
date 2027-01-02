// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.effect;

import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;

/** The built-in effect vocabulary. Each kind owns its merge rule and parameter checks. */
public final class RingDefinition {

    public enum Kind {

        MAX_HEALTH,
        REACH,
        STEP_HEIGHT,
        FLIGHT,
        POTION,
        FOOD_RECOVERY,
        EMERGENCY_FOOD;

        double merge(double previous, double value) {
            return switch (this) {
                case MAX_HEALTH, REACH -> previous + value;
                case STEP_HEIGHT, POTION -> Math.max(previous, value);
                case FLIGHT -> 1;
                case FOOD_RECOVERY, EMERGENCY_FOOD -> throw new IllegalStateException("Food is per stack");
            };
        }
    }

    @com.github.bsideup.jabel.Desugar
    public record Effect(Kind kind, int id, double value) {

        public Effect {
            if (!Double.isFinite(value) || value <= 0 || value > Integer.MAX_VALUE)
                throw new IllegalArgumentException("Invalid " + kind + " value");
            if (kind == Kind.POTION) {
                if (id < 0 || id >= Potion.potionTypes.length
                    || Potion.potionTypes[id] == null
                    || value != (int) value
                    || value > 128) throw new IllegalArgumentException("Invalid potion");
            } else if (id != 0) throw new IllegalArgumentException("Unexpected effect id");
            if (kind == Kind.FLIGHT && value != 1) throw new IllegalArgumentException("Flight is a flag");
            if ((kind == Kind.FOOD_RECOVERY || kind == Kind.EMERGENCY_FOOD) && (value != (int) value || value > 20))
                throw new IllegalArgumentException("Invalid hunger value");
        }
    }

    public static Effect effect(Kind kind, double value) {
        return new Effect(kind, 0, value);
    }

    public static Effect potion(Potion potion, int level) {
        return new Effect(Kind.POTION, potion.id, level);
    }

    private final Effect[] effects;
    public final boolean flight;

    public RingDefinition(Effect... effects) {
        this.effects = effects.clone();
        boolean grantsFlight = false;
        for (int i = 0; i < effects.length; i++) {
            Effect effect = effects[i];
            grantsFlight |= effect.kind == Kind.FLIGHT;
            for (int j = 0; j < i; j++) {
                if (effect.kind == effects[j].kind && effect.id == effects[j].id)
                    throw new IllegalArgumentException("Duplicate " + effect.kind);
            }
        }
        flight = grantsFlight;
    }

    void contribute(PlayerEffectSnapshot snapshot, ItemStack stack) {
        int recovery = 0;
        int threshold = 0;
        for (Effect effect : effects) {
            switch (effect.kind) {
                case FOOD_RECOVERY -> recovery = (int) effect.value;
                case EMERGENCY_FOOD -> threshold = (int) effect.value;
                default -> snapshot.merge(effect);
            }
        }
        if (recovery != 0 || threshold != 0) snapshot.addFood(stack, recovery, threshold);
    }
}
