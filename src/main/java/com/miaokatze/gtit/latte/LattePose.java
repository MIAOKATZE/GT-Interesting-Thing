// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

/** Transient poses are shared by the world, the portrait and the wardrobe. */
public enum LattePose {

    IDLE("idle"),
    WALK("walk"),
    RUN("run"),
    SIT("sit"),
    SEATED("seated"),
    RISE("rise"),
    LISTEN("listen"),
    DOZE("doze"),
    BOW("bow"),
    WORRY("startle"),
    JUMP("jump"),
    HURT("hurt"),
    WIN("triumph"),
    STAGGER("stagger"),
    CROUCH("crouch"),
    STRETCH("stretch"),
    RESCUE("rescue"),
    HABIT("habit"),
    HELLO("greeting"),
    SPECIAL("special"),
    ATTACK("attack"),
    HISS("hiss"),
    YOWL("yowl"),
    CHEW("chew"),
    POUNCE("pounce"),
    EAT("eat"),
    SERVE("serve"),
    PET("pet"),
    TALK("talk"),
    FISH("fish"),
    NAP("nap"),
    PET_SEATED("pet_seated"),
    TALK_SEATED("talk_seated"),
    WORRY_SEATED("worry_seated"),
    EAT_SEATED("eat_seated"),
    SERVE_SEATED("serve_seated"),
    SMELL("smell"),
    TEASE("tease"),
    SMELL_SEATED("smell_seated"),
    TEASE_SEATED("tease_seated"),
    WATCH_FLOAT("idle"),
    EMERGE("emerge");

    /** One short, non-looping unboxing, then the usual wave. Keep the wire ids of all other poses. */
    public static final int EMERGE_RELEASE = 32;
    public static final int EMERGE_LAND = 37;
    public static final int EMERGE_TICKS = 43;

    /** Ticks since the lethal hit. The save itself is immediate, before the landing. */
    public static final int RESCUE_LAND = 6;
    public static final int RESCUE_STAND = 26;
    public static final int RESCUE_COOLDOWN = 120 * 20;
    public final String clip;

    LattePose(String clip) {
        this.clip = clip;
    }

    /** Let a nearby hand gesture finish before stepping out of the owner's line of sight. */
    boolean facingOwner() {
        return switch (this) {
            case PET, TALK, TEASE, SMELL, EAT, SERVE, EMERGE, HELLO, RISE, WIN, BOW, SPECIAL, RESCUE -> true;
            default -> false;
        };
    }

    /** Seated clips keep the hips and feet anchored through each gesture. */
    public boolean seated() {
        return switch (this) {
            case SEATED, NAP, PET_SEATED, TALK_SEATED, WORRY_SEATED, EAT_SEATED, SERVE_SEATED, SMELL_SEATED, TEASE_SEATED -> true;
            default -> false;
        };
    }

    public LattePose seatedVariant() {
        return switch (this) {
            case PET -> PET_SEATED;
            case TALK -> TALK_SEATED;
            case WORRY, LISTEN -> WORRY_SEATED;
            case EAT -> EAT_SEATED;
            case SERVE -> SERVE_SEATED;
            case SMELL -> SMELL_SEATED;
            case TEASE -> TEASE_SEATED;
            default -> this;
        };
    }

    /** Length of each sparring motion, in game ticks. An idle pause is timed by the encounter. */
    public int sparTicks() {
        return switch (this) {
            case YOWL, CHEW -> 53;
            case HISS -> 22;
            case POUNCE -> 20;
            case STAGGER -> 26;
            default -> 0;
        };
    }

    public boolean eating() {
        return this == EAT || this == EAT_SEATED;
    }

    public boolean serving() {
        return this == SERVE || this == SERVE_SEATED;
    }

    public static LattePose from(int ordinal) {
        return LatteGrowth.read(values(), ordinal);
    }
}
