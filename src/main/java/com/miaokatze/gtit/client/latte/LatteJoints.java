// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Named local joints on screen actors only. Resolve them once when the optional
 * rig is decoded, so a frame never looks up strings or trusts a mesh index.
 * All joint fields point to a block of nine local channels, never to a vertex.
 */
final class LatteJoints {

    static final class Side {

        final int sign, ear, eye, pupil, lid, arm, wrist, cuff, paw, hip, knee, heel, foot;
        final int lock, strand;

        Side(Map<String, Integer> ids, int side, boolean cat) throws IOException {
            sign = side;
            String suffix = sign < 0 ? "L" : "R";
            ear = index(ids, "Ear" + suffix);
            eye = index(ids, "Eye" + suffix);
            pupil = cat ? -1 : index(ids, "EyeFocus" + suffix);
            lid = index(ids, "Lid" + suffix);
            arm = index(ids, "Arm" + suffix);
            wrist = index(ids, "Wrist" + suffix);
            cuff = cat ? index(ids, "Cuff" + suffix) : -1;
            paw = index(ids, "Paw" + suffix);
            hip = index(ids, "Ham" + suffix);
            knee = index(ids, "Hock" + suffix);
            heel = cat ? index(ids, "Heel" + suffix) : -1;
            foot = index(ids, "Foot" + suffix);
            lock = cat ? -1 : index(ids, "Lock" + suffix);
            strand = cat ? -1 : index(ids, "Side" + suffix);
        }
    }

    final int look;
    final boolean cat;
    final int head, spine, chest, mouth, smile, roller, cradle, ribbon, whorl;
    final Side[] sides;
    final int[] tail, hem, switches, bangs, nape;
    final int[] material;
    final boolean[] prop;
    final float[] bounds;
    final LatteRig.Motion dizzy, stretch;

    LatteJoints(DataInputStream in, int look, LatteRig.Bone[] bones, Map<String, LatteRig.Motion> tracks)
        throws IOException {
        this.look = look;
        cat = look == 3;
        int count = bones.length;
        if (in.readInt() != 0x4A4E5431 || in.readUnsignedShort() != count) throw new IOException("Invalid joint table");
        Map<String, Integer> ids = new HashMap<>();
        bounds = new float[count * 6];
        prop = new boolean[count];
        material = new int[count];
        for (int i = 0; i < count; i++) {
            String name = in.readUTF();
            int kind = in.readUnsignedByte();
            if (name.isEmpty() || name.length() > 64 || ids.put(name, i * 9) != null || kind > 31)
                throw new IOException("Invalid actor joint");
            prop[i] = kind == 10 || kind == 28 || kind == 29 || name.equals("Yarn") || name.equals("Ribbon");
            material[i] = kind;
            box(bones[i].mesh, i * 6);
        }
        if (index(ids, "Root") != 0 || bones[0].parent >= 0) throw new IOException("Invalid actor root");
        head = index(ids, "Head");
        spine = index(ids, cat ? "Barrel" : "Waist");
        chest = index(ids, cat ? "Bib" : "Coat");
        mouth = index(ids, "Mouth");
        smile = cat ? -1 : index(ids, "MouthClosed");
        roller = index(ids, "Roller");
        cradle = index(ids, "Cradle");
        ribbon = cat ? index(ids, "Ribbon") : -1;
        whorl = ids.getOrDefault("Whorl", -1);
        sides = new Side[] { new Side(ids, -1, cat), new Side(ids, 1, cat) };
        switches = new int[] { index(ids, "Switch"), index(ids, "DeckBar"), index(ids, "DeckReturn"),
            index(ids, "DeckShift") };
        int length = 0;
        while (ids.containsKey("Tail" + length)) length++;
        if (length < 2) throw new IOException("Invalid actor tail");
        tail = chain(ids, "Tail", length);
        bangs = chain(ids, "Fringe", cat ? 0 : 5);
        nape = chain(ids, "Nape", cat ? 0 : 5);
        hem = !ids.containsKey("Apron") ? new int[0]
            : ids.containsKey("Pouch") ? new int[] { index(ids, "Apron"), index(ids, "Pouch") }
                : new int[] { index(ids, "Apron") };
        dizzy = tracks.get("cursor_36");
        stretch = tracks.get("cursor_37");
        if (dizzy == null || stretch == null) throw new IOException("Missing actor reactions");
    }

    private static int index(Map<String, Integer> ids, String name) throws IOException {
        Integer offset = ids.get(name);
        if (offset == null) throw new IOException("Missing actor joint " + name);
        return offset;
    }

    private static int[] chain(Map<String, Integer> ids, String name, int n) throws IOException {
        int[] chain = new int[n];
        for (int i = 0; i < n; i++) chain[i] = index(ids, name + i);
        return chain;
    }

    private void box(float[] mesh, int offset) {
        if (mesh.length == 0) return;
        for (int axis = 0; axis < 3; axis++) {
            float lo = Float.POSITIVE_INFINITY, hi = Float.NEGATIVE_INFINITY;
            for (int f = 0; f < mesh.length; f += LatteRig.FACE) {
                for (int v = f + 3 + axis; v < f + LatteRig.FACE; v += 5) {
                    lo = Math.min(lo, mesh[v]);
                    hi = Math.max(hi, mesh[v]);
                }
            }
            bounds[offset + axis] = (lo + hi) * .5F;
            bounds[offset + axis + 3] = (hi - lo) * .5F;
        }
    }
}
