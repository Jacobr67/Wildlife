package wildlife;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;

/**
 * One level of detail of one animal: a skinned triangle mesh, its node hierarchy (rest pose), the skin (joints and
 * inverse bind matrices) and its animation clips, read from the mod's own .wm files (made from the CC0 glTF models by
 * tools/towm.mjs). Pure Java data; the GL buffers live in Renderer. Pose maths is column-major float[16].
 */
final class Model {
    static final int FPV = 20;                 // pos3 nrm3 uv2 joints4 weights4 colour4
    int verts, indexCount;
    FloatBuffer vertexData;                    // direct, released after the GL upload
    IntBuffer indexData;
    int nodes;
    int[] parent, order;                       // order: parents before children
    float[] restT, restR, restS;               // per node: 3, 4, 3
    String[] nodeName;
    int[] joints;                              // skin joint -> node
    float[] ibm;                               // 16 per joint
    Clip[] clips;
    /** bounds of the rest pose (model space, before the animal's scale): min y, max y, radius around the origin */
    float minY, maxY, radius, length;

    static final class Clip {
        String name; float duration;
        int[] node, path, interp; float[][] times, values;
    }

    Clip clip(String name) {
        if (name == null) return null;
        for (Clip c : clips) if (c.name.equals(name)) return c;
        return null;
    }

    static Model read(byte[] data) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        byte[] magic = new byte[4]; b.get(magic);
        if (!"WM02".equals(new String(magic, StandardCharsets.US_ASCII))) throw new IOException("not a Wildlife model");
        Model m = new Model();
        m.verts = b.getInt(); m.indexCount = b.getInt(); int fpv = b.getInt(); b.getInt();
        if (fpv != FPV || m.verts <= 0 || m.indexCount <= 0 || m.verts > 2_000_000) throw new IOException("bad model header");
        m.vertexData = ByteBuffer.allocateDirect(m.verts * FPV * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        for (int i = 0; i < m.verts * FPV; i++) m.vertexData.put(b.getFloat());
        m.vertexData.flip();
        m.indexData = ByteBuffer.allocateDirect(m.indexCount * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
        for (int i = 0; i < m.indexCount; i++) { int v = b.getInt(); if (v < 0 || v >= m.verts) throw new IOException("bad index"); m.indexData.put(v); }
        m.indexData.flip();
        int n = m.nodes = b.getInt();
        m.parent = new int[n]; m.restT = new float[n * 3]; m.restR = new float[n * 4]; m.restS = new float[n * 3]; m.nodeName = new String[n];
        for (int i = 0; i < n; i++) {
            m.parent[i] = b.getInt();
            for (int k = 0; k < 3; k++) m.restT[i * 3 + k] = b.getFloat();
            for (int k = 0; k < 4; k++) m.restR[i * 4 + k] = b.getFloat();
            for (int k = 0; k < 3; k++) m.restS[i * 3 + k] = b.getFloat();
            m.nodeName[i] = str(b);
        }
        int nj = b.getInt();
        if (nj > Renderer.MAX_BONES) throw new IOException("too many joints " + nj);
        m.joints = new int[nj]; for (int i = 0; i < nj; i++) m.joints[i] = b.getInt();
        m.ibm = new float[nj * 16]; for (int i = 0; i < nj * 16; i++) m.ibm[i] = b.getFloat();
        int na = b.getInt(); m.clips = new Clip[na];
        for (int a = 0; a < na; a++) {
            Clip c = new Clip(); c.name = str(b); c.duration = Math.max(0.01f, b.getFloat()); int nc = b.getInt();
            c.node = new int[nc]; c.path = new int[nc]; c.interp = new int[nc]; c.times = new float[nc][]; c.values = new float[nc][];
            for (int k = 0; k < nc; k++) {
                c.node[k] = b.getInt(); c.path[k] = b.getInt(); c.interp[k] = b.getInt(); int keys = b.getInt();
                c.times[k] = new float[keys]; for (int i = 0; i < keys; i++) c.times[k][i] = b.getFloat();
                int w = c.path[k] == 1 ? 4 : 3; c.values[k] = new float[keys * w]; for (int i = 0; i < keys * w; i++) c.values[k][i] = b.getFloat();
            }
            m.clips[a] = c;
        }
        m.order = topo(m.parent);
        m.bounds();
        return m;
    }

    private static String str(ByteBuffer b) { int n = b.getInt(); byte[] s = new byte[n]; b.get(s); return new String(s, StandardCharsets.UTF_8); }

    private static int[] topo(int[] parent) {
        int n = parent.length; int[] out = new int[n]; boolean[] done = new boolean[n]; int k = 0;
        for (int pass = 0; pass < n && k < n; pass++)
            for (int i = 0; i < n; i++) if (!done[i] && (parent[i] < 0 || done[parent[i]])) { done[i] = true; out[k++] = i; }
        if (k < n) throw new IllegalStateException("node cycle");
        return out;
    }

    // ------------------------------------------------------------------ pose

    /** Pose scratch for one animal: local TRS per node, global matrices, final skin matrices. */
    static final class Pose {
        final float[] t, r, s, global, skin;
        final float[] l = new float[16], v = new float[4], cur = new float[4], o = new float[4];
        Pose(Model m) { t = new float[m.nodes * 3]; r = new float[m.nodes * 4]; s = new float[m.nodes * 3]; global = new float[m.nodes * 16]; skin = new float[m.joints.length * 16]; }
    }

    /** rest pose, then clip a at time ta, blended (weight wb) with clip b at time tb */
    void evaluate(Pose p, Clip a, float ta, Clip b, float tb, float wb) {
        System.arraycopy(restT, 0, p.t, 0, restT.length);
        System.arraycopy(restR, 0, p.r, 0, restR.length);
        System.arraycopy(restS, 0, p.s, 0, restS.length);
        if (a != null) apply(p, a, ta, 1f);
        if (b != null && wb > 0.001f) apply(p, b, tb, wb);
        for (int i : order) {
            float[] l = p.l;
            compose(l, 0, p.t, i * 3, p.r, i * 4, p.s, i * 3);
            if (parent[i] < 0) System.arraycopy(l, 0, p.global, i * 16, 16);
            else mul(p.global, i * 16, p.global, parent[i] * 16, l, 0);
        }
        for (int j = 0; j < joints.length; j++) mul(p.skin, j * 16, p.global, joints[j] * 16, ibm, j * 16);
    }

    private static void apply(Pose p, Clip c, float time, float w) {
        float[] v = p.v;
        for (int k = 0; k < c.node.length; k++) {
            float[] ts = c.times[k]; int width = c.path[k] == 1 ? 4 : 3;
            int lo = 0, hi = ts.length;                              // first key after time (binary search)
            while (lo < hi) { int mid = (lo + hi) >>> 1; if (ts[mid] <= time) lo = mid + 1; else hi = mid; }
            int i1 = lo;
            int i0 = Math.max(0, i1 - 1); i1 = Math.min(ts.length - 1, i1);
            float f = (i1 == i0 || c.interp[k] == 1) ? 0f : (time - ts[i0]) / Math.max(1e-6f, ts[i1] - ts[i0]);
            f = Math.max(0f, Math.min(1f, f));
            float[] vals = c.values[k];
            if (width == 4) slerp(vals, i0 * 4, vals, i1 * 4, f, v);
            else for (int q = 0; q < 3; q++) v[q] = vals[i0 * 3 + q] + (vals[i1 * 3 + q] - vals[i0 * 3 + q]) * f;
            int n = c.node[k];
            float[] dst = c.path[k] == 0 ? p.t : c.path[k] == 1 ? p.r : p.s;
            if (width == 4) {
                if (w >= 0.999f) System.arraycopy(v, 0, dst, n * 4, 4);
                else { float[] cur = p.cur; System.arraycopy(dst, n * 4, cur, 0, 4); slerp(cur, 0, v, 0, w, p.o); System.arraycopy(p.o, 0, dst, n * 4, 4); }
            } else for (int q = 0; q < 3; q++) dst[n * 3 + q] = dst[n * 3 + q] + (v[q] - dst[n * 3 + q]) * w;
        }
    }

    static void slerp(float[] a, int ao, float[] b, int bo, float t, float[] out) {
        float ax = a[ao], ay = a[ao + 1], az = a[ao + 2], aw = a[ao + 3], bx = b[bo], by = b[bo + 1], bz = b[bo + 2], bw = b[bo + 3];
        float d = ax * bx + ay * by + az * bz + aw * bw;
        if (d < 0f) { d = -d; bx = -bx; by = -by; bz = -bz; bw = -bw; }
        float s0, s1;
        if (d > 0.9995f) { s0 = 1f - t; s1 = t; }
        else { float th = (float) Math.acos(d), sn = (float) Math.sin(th); s0 = (float) Math.sin((1f - t) * th) / sn; s1 = (float) Math.sin(t * th) / sn; }
        float x = s0 * ax + s1 * bx, y = s0 * ay + s1 * by, z = s0 * az + s1 * bz, w = s0 * aw + s1 * bw;
        float l = (float) Math.sqrt(x * x + y * y + z * z + w * w); if (l < 1e-8f) l = 1f;
        out[0] = x / l; out[1] = y / l; out[2] = z / l; out[3] = w / l;
    }

    /** column-major TRS */
    static void compose(float[] m, int o, float[] t, int to, float[] q, int qo, float[] s, int so) {
        float x = q[qo], y = q[qo + 1], z = q[qo + 2], w = q[qo + 3];
        float sx = s[so], sy = s[so + 1], sz = s[so + 2];
        m[o] = (1 - 2 * (y * y + z * z)) * sx; m[o + 1] = 2 * (x * y + z * w) * sx; m[o + 2] = 2 * (x * z - y * w) * sx; m[o + 3] = 0;
        m[o + 4] = 2 * (x * y - z * w) * sy; m[o + 5] = (1 - 2 * (x * x + z * z)) * sy; m[o + 6] = 2 * (y * z + x * w) * sy; m[o + 7] = 0;
        m[o + 8] = 2 * (x * z + y * w) * sz; m[o + 9] = 2 * (y * z - x * w) * sz; m[o + 10] = (1 - 2 * (x * x + y * y)) * sz; m[o + 11] = 0;
        m[o + 12] = t[to]; m[o + 13] = t[to + 1]; m[o + 14] = t[to + 2]; m[o + 15] = 1;
    }

    /** out = a * b (column-major); out may not alias a or b */
    static void mul(float[] out, int oo, float[] a, int ao, float[] b, int bo) {
        for (int c = 0; c < 4; c++)
            for (int r = 0; r < 4; r++) {
                float v = 0f;
                for (int k = 0; k < 4; k++) v += a[ao + k * 4 + r] * b[bo + c * 4 + k];
                out[oo + c * 4 + r] = v;
            }
    }

    private void bounds() {
        Pose p = new Pose(this);
        Clip first = clips.length > 0 ? clips[0] : null;
        evaluate(p, first, 0f, null, 0f, 0f);
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE, r2 = 0f, zl = Float.MAX_VALUE, zh = -Float.MAX_VALUE;
        for (int v = 0; v < verts; v++) {
            float[] o = skinVertex(p, v);
            lo = Math.min(lo, o[1]); hi = Math.max(hi, o[1]); r2 = Math.max(r2, o[0] * o[0] + o[1] * o[1] + o[2] * o[2]);
            zl = Math.min(zl, o[2]); zh = Math.max(zh, o[2]);
        }
        minY = lo; maxY = hi; radius = (float) Math.sqrt(r2); length = zh - zl;
    }

    /** CPU skinning of one vertex (bounds and tests only) */
    float[] skinVertex(Pose p, int v) {
        int o = v * FPV; float px = vertexData.get(o), py = vertexData.get(o + 1), pz = vertexData.get(o + 2);
        float[] out = new float[3];
        for (int k = 0; k < 4; k++) {
            float w = vertexData.get(o + 12 + k); if (w <= 0f) continue;
            int j = (int) vertexData.get(o + 8 + k), b = j * 16; float[] m = p.skin;
            out[0] += w * (m[b] * px + m[b + 4] * py + m[b + 8] * pz + m[b + 12]);
            out[1] += w * (m[b + 1] * px + m[b + 5] * py + m[b + 9] * pz + m[b + 13]);
            out[2] += w * (m[b + 2] * px + m[b + 6] * py + m[b + 10] * pz + m[b + 14]);
        }
        return out;
    }
}
