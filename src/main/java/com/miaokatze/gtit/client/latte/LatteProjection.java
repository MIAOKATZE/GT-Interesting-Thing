// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

import com.miaokatze.miaokatzecore.api.miaovision.SceneBounds;
import com.miaokatze.miaokatzecore.client.miaovision.SceneCamera;

/** Authored lenses and decoration sockets, loaded from the private pack after the model is available. */
final class LatteProjection {

    static final int LOOKS = LatteCursorSettings.LOOKS;
    static final int SIZE = 128;
    // Keep CAM2 readable by the previous GTIT client. Additional performances
    // use one of the same calibrated floor planes, in motion-index order.
    static final int CAM2_VIEWS = 20;
    private static final int[] SHARED = { 13, 13, 13, 14, 0, 0, 15, 15, 0, 0, 15, 15, 2, 13, 13, 1 };
    static final int SOCKETS = 4;
    // Keep the seated companion at the same eye line when she reaches forward to tap the glass.
    static final Lens PORTRAIT = new Lens(0, 3.5F, 22, 35.5F * SIZE / 22);
    final Lens[] views = new Lens[LatteRig.CURSOR_CLIPS];
    private final int[] bone = new int[SOCKETS + 2];
    private boolean pads;
    private final float[] sockets = new float[(SOCKETS + 2) * 3];

    static LatteProjection[] read(InputStream source) throws IOException {
        DataInputStream in = new DataInputStream(source);
        int rows = switch (in.readInt()) {
            case 0x43414D31 -> 16;
            case 0x43414D32 -> CAM2_VIEWS;
            default -> throw new IOException("Invalid projection header");
        };
        LatteProjection[] result = new LatteProjection[LOOKS];
        for (int i = 0; i < result.length; i++) result[i] = new LatteProjection(in, rows);
        if (in.read() != -1) throw new IOException("Extra projection data");
        return result;
    }

    /** Optional sidecar. Validate all looks before publishing any extra sockets. */
    static void readPads(InputStream source, LatteProjection[] views) throws IOException {
        DataInputStream in = new DataInputStream(source);
        if (in.readInt() != 0x50414431) throw new IOException("Invalid pad header");
        int[] ids = new int[LOOKS * 2];
        float[] depth = new float[LOOKS];
        for (int i = 0; i < LOOKS; i++) {
            int a = in.readUnsignedShort(), b = in.readUnsignedShort();
            if (a >= 512 || b >= 512 || a == b) throw new IOException("Invalid paw socket");
            ids[2 * i] = a;
            ids[2 * i + 1] = b;
            depth[i] = number(in, 0, 32);
        }
        if (in.read() != -1) throw new IOException("Extra pad data");
        for (int i = 0; i < LOOKS; i++) {
            LatteProjection view = views[i];
            for (int j = 0; j < 2; j++) {
                int index = SOCKETS + j;
                view.bone[index] = ids[2 * i + j];
                view.sockets[3 * index + 1] = -depth[i];
                view.sockets[3 * index + 2] = 3;
            }
            view.pads = true;
        }
    }

    boolean pad(int side, int row, LatteMotion pose, float[] xy) {
        return pads && pin(SOCKETS + side, row, pose, xy);
    }

    private LatteProjection(DataInputStream in, int rows) throws IOException {
        for (int i = 0; i < rows; i++) {
            views[i] = new Lens(number(in, -360, 360), number(in, -80, 80), number(in, 4, 128), number(in, 0, SIZE));
        }
        for (int i = rows; i < views.length; i++) {
            int shared = i >= CAM2_VIEWS ? SHARED[i - CAM2_VIEWS]
                : i == LatteGesture.SHIFT_RIGHT ? LatteGesture.OTHER : LatteGesture.KEY;
            views[i] = views[shared];
        }
        for (int i = 0; i < SOCKETS; i++) {
            bone[i] = in.readUnsignedShort();
            if (bone[i] >= 512) throw new IOException("Invalid decoration socket");
            for (int j = 0; j < 3; j++) sockets[3 * i + j] = number(in, -256, 256);
        }
    }

    private static float number(DataInputStream in, int low, int high) throws IOException {
        float value = in.readFloat();
        if (!Float.isFinite(value) || value < low || value > high) throw new IOException("Invalid projection number");
        return value;
    }

    /** Project through the same solved pose and lens as the image, including head turns and ear motion. */
    boolean pin(int index, int row, LatteMotion pose, float[] xy) {
        int id = bone[index];
        if (id >= pose.visible.length || !pose.visible[id]) return false;
        int offset = id * 12;
        int p = index * 3;
        float[] m = pose.transforms;
        float x = point(m, offset, p), y = point(m, offset + 4, p), z = point(m, offset + 8, p);
        views[row].project(x, y, z, xy);
        return true;
    }

    private float point(float[] m, int q, int p) {
        return m[q] * sockets[p] + m[q + 1] * sockets[p + 1] + m[q + 2] * sockets[p + 2] + m[q + 3];
    }

    static final class Lens {

        private static final double EDGE = 80;
        final SceneCamera camera;
        final SceneBounds bounds;
        final float yaw;
        private final double scale, base, sinYaw, cosYaw, sinPitch, cosPitch;

        Lens(float yaw, float pitch, float span, float bottom) {
            this.yaw = yaw;
            scale = SIZE / (double) span;
            base = bottom;
            sinPitch = Math.sin(Math.toRadians(pitch));
            cosPitch = Math.cos(Math.toRadians(pitch));
            sinYaw = Math.sin(Math.toRadians(yaw));
            cosYaw = Math.cos(Math.toRadians(yaw));
            double y = (base - SIZE * .5) / (scale * cosPitch), half = EDGE * .5;
            bounds = new SceneBounds(-half, y - half, -half, half, y + half, half);
            camera = new SceneCamera(yaw, pitch, EDGE * 1.1 * Math.sqrt(3) / span);
        }

        void project(float x, float y, float z, float[] xy) {
            xy[0] = (float) (SIZE * .5 + scale * (x * cosYaw + z * sinYaw));
            xy[1] = (float) (base - scale * (y * cosPitch - (z * cosYaw - x * sinYaw) * sinPitch));
        }

        double orbitMargin(float x, float y, float z) {
            double radius = scale * Math.sqrt(x * x + z * z);
            double center = base - scale * y * cosPitch;
            return Math.min(SIZE * .5 - radius, Math.min(center, SIZE - center) - radius * Math.abs(sinPitch));
        }

        float light(float x, float y, float z) {
            double vz = z * cosYaw - x * sinYaw;
            double key = -.55 * (x * cosYaw + z * sinYaw) + .84 * (y * cosPitch - vz * sinPitch)
                + .62 * (vz * cosPitch + y * sinPitch);
            return key < 0 ? .87F : key < .73 ? 1F : 1.05F;
        }
    }
}
