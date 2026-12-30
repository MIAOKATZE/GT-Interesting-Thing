// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.util.ResourceLocation;

import com.miaokatze.gtit.latte.LattePose;
import com.miaokatze.miaokatzecore.api.animation.TimelineTimebase;
import com.miaokatze.miaokatzecore.client.miaomodel.ModelBlock;

/** Bounded, texture-independent MiaoVision geometry. Never evaluates model expressions or opens external paths. */
final class LatteRig {

    static final String[] NAMES = { "kitten", "companion", "soldier", "maodie", "paw_kitten", "paw_companion",
        "paw_soldier", "paw_block", "toy_fish", "toy_mouse", "toy_bubble", "toy_feather", "toy_yarn", "paw_chest" };
    static final int TABBY_RIG = 3;
    static final int CURSOR_CLIPS = LatteGesture.PET + 1;
    static final int CURSOR_BASE = TABBY_RIG + 1;
    static final int TOY_BASE = CURSOR_BASE + LatteProjection.LOOKS;
    static final int CHEST = TOY_BASE + 5;
    static final int TOY_CLIPS = 3;
    static final int CHEST_CLIPS = 4;
    static final ResourceLocation PAW_PALETTE = new ResourceLocation("gtit", "textures/latte/paw.png");
    static final ResourceLocation TOY_PALETTE = new ResourceLocation("gtit", "textures/latte/toy.png");
    static final int FACE = 23; // normal and four xyz/uv tuples
    private static final int MAX_RAW = 12 << 20;
    private static final int MAX_PACKED = 6 << 20;
    private static final Motion[] NO_CURSOR = new Motion[0];
    final ResourceLocation texture;
    final Bone[] bones;
    final Map<LattePose, Motion> clips = new java.util.EnumMap<>(LattePose.class);
    final float height, worldScale;
    final int palm;
    final Motion hug, hugSeated;
    final Motion[] cursor;
    final LatteJoints joints;

    // The parcel is authored at the original kitten scale and must still fit a placed block.
    private static final float PACKED_KITTEN = 1.29F;

    static float visualHeight(int style) {
        return style == TABBY_RIG ? 3.35F : style == 0 ? PACKED_KITTEN * 1.20F : 1.96F;
    }

    static float openingHeight(float age) {
        double flight = LatteScroll
            .smooth((age - LattePose.EMERGE_RELEASE) / (LattePose.EMERGE_LAND - LattePose.EMERGE_RELEASE));
        return PACKED_KITTEN + (visualHeight(0) - PACKED_KITTEN) * (float) flight;
    }

    /** Form or cursor look, not a rig index. The separate block cat keeps its own authored size. */
    static double relativeHeight(int style) {
        return style == 0 ? (double) visualHeight(0) / visualHeight(1) : 1;
    }

    /**
     * Portraits share a fixed lens. Undo the height difference already present in the two source meshes.
     * Cursor rigs share a common height, so they use relativeHeight directly.
     */
    static double portraitScale(int style) {
        return style == 0 ? relativeHeight(style) * 34.2 / 32.6 : 1;
    }

    // This reader is AGPL. MCAL 1.0 prohibits unauthorized reconstruction of standalone authoring assets
    // from protected baked data. See LICENSES/GTIT-Latte.en.md for scope and exceptions.
    // 拿铁的烘焙数据受 MCAL 1.0 保护，未经许可禁止还原为独立制作素材。范围与例外见 LICENSES/GTIT-Latte.zh-CN.md。
    static LatteRig read(int style, InputStream input) throws IOException {
        DataInputStream in = new DataInputStream(input);
        check(in.readInt() == 0x4C545632);
        int size = in.readInt(), crc = in.readInt();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] scratch = new byte[16384];
        for (int n; (n = in.read(scratch)) != -1;) {
            check(bytes.size() + n <= MAX_PACKED);
            bytes.write(scratch, 0, n);
        }
        byte[] raw = ModelBlock.inflate(bytes.toByteArray(), 0, bytes.size(), size, MAX_RAW, crc);
        return new LatteRig(style, new DataInputStream(new ByteArrayInputStream(raw)));
    }

    private LatteRig(int style, DataInputStream in) throws IOException {
        check(style >= 0 && style < NAMES.length);
        int skin = style >= CURSOR_BASE ? style - CURSOR_BASE : style;
        String name = style >= CURSOR_BASE + TABBY_RIG ? "paw" : NAMES[skin];
        boolean toy = style >= TOY_BASE && style < CHEST;
        texture = toy ? TOY_PALETTE
            : style == CHEST ? PAW_PALETTE : new ResourceLocation("gtit", "textures/latte/" + name + ".png");
        int count = in.readUnsignedShort();
        check(count > 0 && count <= 512);
        height = number(in);
        check(height > 0 && height <= 256);
        worldScale = visualHeight(style) / height;
        bones = new Bone[count];
        int faces = 0, socket = -1;
        for (int i = 0; i < count; i++) {
            bones[i] = new Bone(in, i, toy);
            faces += bones[i].mesh.length / FACE;
            if (bones[i].modifier == 3) {
                check(socket == -1);
                socket = i;
            }
            check(faces <= 24000);
        }
        palm = socket;
        int motions = in.readUnsignedByte();
        check(motions > 0 && motions <= 64);
        Map<String, Motion> names = new HashMap<>();
        for (int i = 0; i < motions; i++) {
            String key = in.readUTF();
            check(key.length() <= 64 && !names.containsKey(key));
            names.put(key, new Motion(in, bones.length));
        }
        // Portrait-only clips never enter the network pose enum.
        hug = names.get("hug");
        hugSeated = names.get("hug_seated");
        // Older LTV2 files stop at the clip table. Only the four screen actors
        // may supply named joints for the secondary, real-time performance.
        joints = style >= CURSOR_BASE && style < TOY_BASE && in.available() > 0
            ? new LatteJoints(in, style - CURSOR_BASE, bones, names)
            : null;
        check(in.read() == -1 && names.containsKey("idle"));
        cursor = style < CURSOR_BASE ? NO_CURSOR
            : new Motion[toy ? TOY_CLIPS : style == CHEST ? CHEST_CLIPS : CURSOR_CLIPS];
        if (toy || style == CHEST) {
            Motion idle = names.get("idle");
            check(idle.loop);
            clips.put(LattePose.IDLE, idle);
            for (int i = 0; i < cursor.length; i++) {
                cursor[i] = names.get("cursor_" + i);
                check(cursor[i] != null);
            }
            return;
        }
        if (style >= CURSOR_BASE) bindCursorClips(names);
        for (LattePose pose : LattePose.values()) {
            String key = pose.clip;
            if (pose == LattePose.HELLO) key = switch (style) {
                case 2 -> "look_around";
                default -> "wave";
            };
            if (pose == LattePose.SPECIAL) key = switch (style) {
                case 0 -> "hold_coffee";
                case 1 -> "serve_coffee";
                case 2 -> "salute";
                default -> "idle";
            };
            clips.put(pose, names.getOrDefault(key, names.get("idle")));
        }
    }

    private void bindCursorClips(Map<String, Motion> names) {
        for (int i = 0; i < cursor.length; ++i) cursor[i] = names.get("cursor_" + (i >= 3 && i <= 6 ? 2 : i));
        // Older artwork can use the shared two-handed gesture for all key shapes.
        for (int i = LatteGesture.ENTER; i <= LatteGesture.SHIFT_RIGHT; i++) {
            if (cursor[i] == null)
                cursor[i] = cursor[i == LatteGesture.SHIFT_RIGHT ? LatteGesture.OTHER : LatteGesture.KEY];
        }
        for (int i = LatteGesture.FLANK_LEFT; i < cursor.length; i++) {
            if (cursor[i] != null) continue;
            int fallback = switch (i) {
                case LatteGesture.FLANK_LEFT, LatteGesture.PERCH_LEFT, LatteGesture.NAP_LEFT -> LatteGesture.LEFT;
                case LatteGesture.FLANK_RIGHT, LatteGesture.PERCH_RIGHT, LatteGesture.NAP_RIGHT -> LatteGesture.RIGHT;
                case LatteGesture.FLANKS -> LatteGesture.BOTH;
                case LatteGesture.WALK -> 2;
                case LatteGesture.WASH, LatteGesture.SIT -> 0;
                case LatteGesture.LIE -> 15;
                default -> 1;
            };
            cursor[i] = cursor[fallback];
        }
    }

    private static void check(boolean condition) throws IOException {
        if (!condition) throw new IOException("Invalid Latte rig");
    }

    private static float number(DataInputStream in) throws IOException {
        float n = in.readFloat();
        check(Float.isFinite(n) && Math.abs(n) < 10000);
        return n;
    }

    static final class Bone {

        static final int LETTER = 5, WIDE = 6;
        static final int LEFT_EAR = 7, RIGHT_EAR = 8, BANGS = 9, LOCK = 10, BOB = 11;
        final int parent;
        final boolean palette;
        final boolean film;
        final int mask;
        final int modifier;
        final float[] rest = new float[6];
        final float[] mesh;
        final KeyTop keyTop;

        Bone(DataInputStream in, int index, boolean toy) throws IOException {
            parent = in.readShort();
            check(parent >= -1 && parent < index);
            palette = in.readBoolean();
            mask = in.readUnsignedByte();
            modifier = in.readUnsignedByte();
            for (int j = 0; j < rest.length; j++) rest[j] = number(in);
            int faces = in.readUnsignedShort();
            check(faces <= 16000 && faces * FACE * 4 <= in.available());
            mesh = new float[faces * FACE];
            for (int j = 0; j < mesh.length; j++) mesh[j] = number(in);
            keyTop = modifier == LETTER || modifier == WIDE ? new KeyTop(mesh) : null;
            // Row 3 is a thin shell. Its own bones let us submit it after all opaque details.
            film = toy && faces > 0 && (int) (mesh[7] * 16) == 3;
            if (toy) {
                check(palette);
                for (int i = 7; i < mesh.length; i += FACE) {
                    check(((int) (mesh[i] * 16) == 3) == film);
                }
            }
        }

        boolean visible(int gear) {
            if (mask == 0) return true;
            return mask < 4 ? (gear & 3) == mask : (gear & mask) != 0;
        }
    }

    /**
     * The last two single-paint runs on a printable key are the dish and its default emblem.
     * Fit the ink to the local surface once so cap travel needs no screen offsets.
     */
    static final class KeyTop {

        final int emblem;
        final float width, depth, slope, center, rim, u, v;

        KeyTop(float[] mesh) throws IOException {
            emblem = run(mesh, mesh.length);
            int dish = run(mesh, emblem);
            u = mesh[emblem + 6];
            v = mesh[emblem + 7];
            int front = dish + 3, back = front;
            float span = 0;
            for (int i = dish; i < emblem; i += FACE) {
                for (int p = i + 3; p < i + FACE; p += 5) {
                    span = Math.max(span, Math.abs(mesh[p]));
                    if (mesh[p + 2] > mesh[front + 2]) front = p;
                    if (mesh[p + 2] < mesh[back + 2]) back = p;
                }
            }
            width = span;
            depth = (mesh[front + 2] - mesh[back + 2]) * .5F;
            check(width > 0 && depth > 0);
            slope = (mesh[front + 1] - mesh[back + 1]) / (2 * depth);
            check(Math.abs(slope) <= 1);
            float low = Float.POSITIVE_INFINITY, high = Float.NEGATIVE_INFINITY;
            for (int i = dish; i < emblem; i += FACE) {
                for (int p = i + 3; p < i + FACE; p += 5) {
                    float y = mesh[p + 1] - mesh[p + 2] * slope;
                    low = Math.min(low, y);
                    high = Math.max(high, y);
                }
            }
            center = low + depth * .02F;
            rim = high - low;
        }

        private static int run(float[] mesh, int end) throws IOException {
            check(end >= FACE);
            int i = end - FACE;
            while (i >= FACE && mesh[i - FACE + 6] == mesh[i + 6] && mesh[i - FACE + 7] == mesh[i + 7]) i -= FACE;
            return i;
        }

        static float curve(float x, float z) {
            // The dish follows a rounded square. The extra rise at the corners keeps
            // diagonal strokes above the lip of both the wide and the regular caps.
            return Math.max(x * x, z * z) + .2F * Math.min(x * x, z * z);
        }

        float height(float x, float z) {
            return center + slope * z * depth + rim * curve(x, z);
        }
    }

    static final class Motion {

        final int duration;
        final boolean loop;
        final Track[] tracks;

        Motion(DataInputStream in, int bones) throws IOException {
            duration = in.readInt();
            check(duration > 0 && duration <= TimelineTimebase.UNITS_PER_SECOND * 60);
            loop = in.readBoolean();
            int count = in.readUnsignedShort();
            check(count <= 3 * bones);
            tracks = new Track[count];
            for (int i = 0; i < count; i++) tracks[i] = new Track(in, bones, duration);
        }

        void sample(long age, float[] channels) {
            int time = (int) (loop ? age % duration : Math.min(duration, age));
            for (int i = 0; i < channels.length; i += 9) {
                channels[i] = channels[i + 1] = channels[i + 2] = 0;
                channels[i + 3] = channels[i + 4] = channels[i + 5] = 0;
                channels[i + 6] = channels[i + 7] = channels[i + 8] = 1;
            }
            for (Track track : tracks) track.sample(time, channels);
        }
    }

    private static final class Track {

        final int offset;
        final int[] times;
        final float[] values;

        Track(DataInputStream in, int bones, int duration) throws IOException {
            int bone = in.readUnsignedShort();
            int kind = in.readUnsignedByte();
            check(bone < bones && kind < 3);
            offset = bone * 9 + 3 * kind;
            int count = in.readUnsignedShort();
            check(count > 0 && count <= 4096 && count * 16 <= in.available());
            times = new int[count];
            values = new float[count * 3];
            for (int i = 0; i < count; i++) {
                times[i] = in.readInt();
                check(times[i] >= 0 && times[i] <= duration && (i == 0 || times[i - 1] < times[i]));
                for (int j = 0; j < 3; j++) values[3 * i + j] = number(in);
            }
        }

        void sample(int time, float[] dst) {
            int low = 0, high = times.length - 1;
            if (time <= times[0] || time >= times[high]) {
                System.arraycopy(values, time <= times[0] ? 0 : high * 3, dst, offset, 3);
                return;
            }
            while (high > low + 1) {
                int mid = (low + high) >>> 1;
                if (times[mid] <= time) low = mid;
                else high = mid;
            }
            float f = (float) (time - times[low]) / (times[high] - times[low]);
            for (int j = 0; j < 3; j++) {
                float start = values[low * 3 + j];
                dst[offset + j] = start + (values[high * 3 + j] - start) * f;
            }
        }
    }
}
