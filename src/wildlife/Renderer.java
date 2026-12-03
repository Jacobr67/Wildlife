package wildlife;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.BufferUtils;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.List;

/**
 * Draws the animals into the game's deferred G-buffer (loader hook onGBufferPass, called just before the game finishes
 * its geometry pass), in the same layout the game's own shaders write: colour, normal (sphere-map encoded, turned by
 * the game's normal rotation), lighting attributes and the depth value. So the animals get the game's own sun, shade,
 * fog, depth of field and water: water that is drawn later covers fish and sharks like any other underwater object.
 * Every GL state it touches is saved first and restored afterwards (try/finally).
 */
final class Renderer {
    static final int MAX_BONES = 40;
    static final int UNIT_COLOR = 28, UNIT_NORMAL = 29;

    static final String VS = "#version 430\n"
            + "layout(location=0) in vec3 a_pos; layout(location=1) in vec3 a_nrm; layout(location=2) in vec2 a_uv;\n"
            + "layout(location=3) in vec4 a_joints; layout(location=4) in vec4 a_weights; layout(location=5) in vec4 a_col;\n"
            + "uniform mat4 u_projView; uniform mat4 u_world; uniform mat4 u_bones[" + MAX_BONES + "];\n"
            + "out vec3 v_n; out vec2 v_uv; out vec3 v_p; out vec4 v_col; out float v_z; out float v_w;\n"
            + "void main(){\n"
            + " mat4 s = a_weights.x*u_bones[int(a_joints.x)] + a_weights.y*u_bones[int(a_joints.y)] + a_weights.z*u_bones[int(a_joints.z)] + a_weights.w*u_bones[int(a_joints.w)];\n"
            + " mat4 m = u_world * s; vec4 p = m * vec4(a_pos,1.0);\n"
            + " v_p = p.xyz; v_n = mat3(m) * a_nrm; v_uv = a_uv; v_col = a_col;\n"
            + " gl_Position = u_projView * p; v_z = gl_Position.z; v_w = gl_Position.w; }\n";
    static final String FS = "#version 430\n"
            + "in vec3 v_n; in vec2 v_uv; in vec3 v_p; in vec4 v_col; in float v_z; in float v_w;\n"
            + "uniform sampler2D u_color; uniform sampler2D u_normal; uniform mat3 u_normalRot; uniform vec3 u_tint;\n"
            + "layout(location=0) out vec4 o0; layout(location=1) out vec4 o1; layout(location=2) out vec4 o2; layout(location=3) out vec4 o3;\n"
            + "vec2 encodeN(vec3 n){ float f = sqrt(abs(8.0*n.z+8.0)); return n.xy/(f+sign(f)-1.0)+0.5; }\n"
            + "void main(){\n"
            + " vec4 c = texture(u_color, v_uv) * v_col; vec4 nt = texture(u_normal, v_uv);\n"
            + " vec3 N = normalize(v_n); if(!gl_FrontFacing) N = -N;\n"
            + " vec3 dp1 = dFdx(v_p), dp2 = dFdy(v_p); vec2 du1 = dFdx(v_uv), du2 = dFdy(v_uv);\n"
            + " vec3 dp2p = cross(dp2, N), dp1p = cross(N, dp1); vec3 T = dp2p*du1.x + dp1p*du2.x; vec3 B = dp2p*du1.y + dp1p*du2.y;\n"
            + " float l = max(dot(T,T), dot(B,B)); if(l > 1e-12){ float inv = inversesqrt(l); vec3 tn = nt.xyz*2.0-1.0; N = normalize(mat3(T*inv, B*inv, N)*tn); }\n"
            + " float rough = nt.a; float spec = mix(0.07, 0.015, rough);\n"
            + " o0 = vec4(clamp(c.rgb*u_tint, 0.0, 1.0), 1.0);\n"
            + " o1 = vec4(encodeN(u_normalRot*N), 0.0, 1.0);\n"
            + " o2 = vec4(0.5, 0.5, spec, spec);\n"
            + " o3 = vec4(v_z/(v_w+1.0-sign(v_z)), 0.0, 0.0, 1.0); }\n";

    /** one LOD of one species on the GPU */
    static final class Gpu { int vao, vbo, ibo, count, color, normal; }
    static final Gpu[][] GPU = new Gpu[Species.ALL.length][Assets.LODS];

    private static ShaderProgram shader;
    private static boolean shaderFailed;
    private static int uProjView, uWorld, uBones, uNormalRot, uTint, uColor, uNormal;
    static int drawn, culled;
    static long lastNanos;
    private static final IntBuffer IB = BufferUtils.newIntBuffer(16);
    private static final FloatBuffer FB = BufferUtils.newFloatBuffer(16);
    private static final float[] WORLD = new float[16], TMP = new float[16], TMP2 = new float[16];
    private static final Vector3 CENTER = new Vector3();

    // ------------------------------------------------------------------ uploads (render thread)

    /** move up to maxItems decoded models/textures to the GPU; marks species ready when complete */
    static void uploadSome(int maxItems) {
        for (int i = 0; i < maxItems; i++) {
            Assets.Pending p = Assets.PENDING.poll();
            if (p == null) return;
            GL20 gl = Gdx.gl;
            int savedVao = getInt(0x85B5), savedArray = getInt(GL20.GL_ARRAY_BUFFER_BINDING), savedActive = getInt(GL20.GL_ACTIVE_TEXTURE);
            gl.glActiveTexture(GL20.GL_TEXTURE0 + UNIT_COLOR);
            int savedTex = getInt(GL20.GL_TEXTURE_BINDING_2D), savedAlign = getInt(GL20.GL_UNPACK_ALIGNMENT);
            try {
                Gpu g = new Gpu();
                Model m = p.model;
                IB.clear(); Gdx.gl30.glGenVertexArrays(1, IB); g.vao = IB.get(0);
                Gdx.gl30.glBindVertexArray(g.vao);
                g.vbo = gl.glGenBuffer(); g.ibo = gl.glGenBuffer();
                gl.glBindBuffer(GL20.GL_ARRAY_BUFFER, g.vbo);
                gl.glBufferData(GL20.GL_ARRAY_BUFFER, m.verts * Model.FPV * 4, m.vertexData, GL20.GL_STATIC_DRAW);
                gl.glBindBuffer(GL20.GL_ELEMENT_ARRAY_BUFFER, g.ibo);
                gl.glBufferData(GL20.GL_ELEMENT_ARRAY_BUFFER, m.indexCount * 4, m.indexData, GL20.GL_STATIC_DRAW);
                int stride = Model.FPV * 4;
                int[] size = {3, 3, 2, 4, 4, 4}, off = {0, 3, 6, 8, 12, 16};
                for (int a = 0; a < 6; a++) { gl.glEnableVertexAttribArray(a); gl.glVertexAttribPointer(a, size[a], GL20.GL_FLOAT, false, stride, off[a] * 4); }
                g.count = m.indexCount;
                Gdx.gl30.glBindVertexArray(0);
                gl.glPixelStorei(GL20.GL_UNPACK_ALIGNMENT, 1);
                g.color = texture(p.color, true); g.normal = texture(p.normal, false);
                p.color.dispose(); p.normal.dispose();
                if (p.lod > 0) { m.vertexData = null; m.indexData = null; }
                GPU[p.sp.idx][p.lod] = g;
                boolean all = true;
                for (int l = 0; l < Assets.LODS; l++) if (GPU[p.sp.idx][l] == null) all = false;
                if (all) { p.sp.ready = true; Assets.loadedSpecies++; }
            } finally {
                gl.glPixelStorei(GL20.GL_UNPACK_ALIGNMENT, savedAlign);
                gl.glBindTexture(GL20.GL_TEXTURE_2D, savedTex);
                gl.glActiveTexture(savedActive);
                Gdx.gl30.glBindVertexArray(savedVao);
                gl.glBindBuffer(GL20.GL_ARRAY_BUFFER, savedArray);
            }
        }
    }

    private static int texture(com.badlogic.gdx.graphics.Pixmap pm, boolean aniso) {
        GL20 gl = Gdx.gl;
        int id = gl.glGenTexture();
        gl.glBindTexture(GL20.GL_TEXTURE_2D, id);
        gl.glTexImage2D(GL20.GL_TEXTURE_2D, 0, pm.getGLInternalFormat(), pm.getWidth(), pm.getHeight(), 0, pm.getGLFormat(), pm.getGLType(), pm.getPixels());
        gl.glGenerateMipmap(GL20.GL_TEXTURE_2D);
        gl.glTexParameteri(GL20.GL_TEXTURE_2D, GL20.GL_TEXTURE_MIN_FILTER, GL20.GL_LINEAR_MIPMAP_LINEAR);
        gl.glTexParameteri(GL20.GL_TEXTURE_2D, GL20.GL_TEXTURE_MAG_FILTER, GL20.GL_LINEAR);
        gl.glTexParameteri(GL20.GL_TEXTURE_2D, GL20.GL_TEXTURE_WRAP_S, GL20.GL_REPEAT);
        gl.glTexParameteri(GL20.GL_TEXTURE_2D, GL20.GL_TEXTURE_WRAP_T, GL20.GL_REPEAT);
        if (aniso && Gdx.graphics.supportsExtension("GL_EXT_texture_filter_anisotropic")) gl.glTexParameterf(GL20.GL_TEXTURE_2D, 0x84FE, 8f);
        return id;
    }

    private static int getInt(int pname) { IB.clear(); Gdx.gl.glGetIntegerv(pname, IB); return IB.get(0); }

    private static boolean ensureShader() {
        if (shader != null) return true;
        if (shaderFailed) return false;
        String pv = ShaderProgram.prependVertexCode, pf = ShaderProgram.prependFragmentCode;
        try {
            ShaderProgram.prependVertexCode = ""; ShaderProgram.prependFragmentCode = "";
            ShaderProgram s = new ShaderProgram(VS, FS);
            if (!s.isCompiled()) { shaderFailed = true; edenmod.api.ModApi.warn(WildlifeMod.ID, "animal shader failed: " + s.getLog()); s.dispose(); return false; }
            shader = s;
            int h = s.getHandle(); GL20 gl = Gdx.gl;
            uProjView = gl.glGetUniformLocation(h, "u_projView"); uWorld = gl.glGetUniformLocation(h, "u_world");
            uBones = gl.glGetUniformLocation(h, "u_bones[0]"); if (uBones < 0) uBones = gl.glGetUniformLocation(h, "u_bones");
            uNormalRot = gl.glGetUniformLocation(h, "u_normalRot"); uTint = gl.glGetUniformLocation(h, "u_tint");
            uColor = gl.glGetUniformLocation(h, "u_color"); uNormal = gl.glGetUniformLocation(h, "u_normal");
            return true;
        } finally { ShaderProgram.prependVertexCode = pv; ShaderProgram.prependFragmentCode = pf; }
    }

    // ------------------------------------------------------------------ drawing (inside the game's G-buffer pass)

    /**
     * @param cam    the game camera (render space)
     * @param origin the game's floating origin offset: render position = world position + origin
     * @param normalRot the game's normal rotation for the G-buffer (column-major 3x3), or null for none
     */
    static void draw(List<Group> groups, Camera cam, Vector3 origin, float[] normalRot) {
        drawn = 0; culled = 0;
        if (groups.isEmpty() || cam == null || !ensureShader()) return;
        long t0 = System.nanoTime();
        GL20 gl = Gdx.gl; GL30 gl30 = Gdx.gl30;
        // ---- save
        int prog = getInt(GL20.GL_CURRENT_PROGRAM), vao = getInt(0x85B5), arr = getInt(GL20.GL_ARRAY_BUFFER_BINDING), active = getInt(GL20.GL_ACTIVE_TEXTURE);
        gl.glActiveTexture(GL20.GL_TEXTURE0 + UNIT_COLOR); int texC = getInt(GL20.GL_TEXTURE_BINDING_2D);
        gl.glActiveTexture(GL20.GL_TEXTURE0 + UNIT_NORMAL); int texN = getInt(GL20.GL_TEXTURE_BINDING_2D);
        boolean depth = gl.glIsEnabled(GL20.GL_DEPTH_TEST), cull = gl.glIsEnabled(GL20.GL_CULL_FACE), blend = gl.glIsEnabled(GL20.GL_BLEND),
                stencil = gl.glIsEnabled(GL20.GL_STENCIL_TEST), a2c = gl.glIsEnabled(0x809E), scissor = gl.glIsEnabled(GL20.GL_SCISSOR_TEST);
        int depthFunc = getInt(GL20.GL_DEPTH_FUNC);
        IB.clear(); gl.glGetIntegerv(GL20.GL_DEPTH_WRITEMASK, IB); boolean depthMask = IB.get(0) != 0;
        int cullMode = getInt(GL20.GL_CULL_FACE_MODE), front = getInt(GL20.GL_FRONT_FACE);
        try {
            gl.glEnable(GL20.GL_DEPTH_TEST); gl.glDepthFunc(GL20.GL_LEQUAL); gl.glDepthMask(true);
            gl.glDisable(GL20.GL_BLEND); gl.glDisable(GL20.GL_STENCIL_TEST); gl.glDisable(0x809E); gl.glDisable(GL20.GL_CULL_FACE);
            gl.glUseProgram(shader.getHandle());
            gl.glUniformMatrix4fv(uProjView, 1, false, cam.combined.val, 0);
            if (normalRot != null) gl.glUniformMatrix3fv(uNormalRot, 1, false, normalRot, 0);
            else gl.glUniformMatrix3fv(uNormalRot, 1, false, new float[]{1, 0, 0, 0, 1, 0, 0, 0, 1}, 0);
            gl.glUniform1i(uColor, UNIT_COLOR); gl.glUniform1i(uNormal, UNIT_NORMAL);
            float cx = cam.position.x, cy = cam.position.y, cz = cam.position.z;
            for (Group g : groups) for (Animal a : g.members) {
                a.lastLod = -1;
                if (a.dead || !a.sp.ready) continue;
                float rx = a.x + origin.x, ry = a.y + origin.y, rz = a.z + origin.z;
                Model m0 = Assets.MODEL[a.sp.idx][0];
                float rad = m0.radius * a.scale * 1.3f + 0.2f;
                CENTER.set(rx, ry + (m0.minY + m0.maxY) * 0.5f * a.scale, rz);
                float dx = rx - cx, dy = ry - cy, dz = rz - cz, d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (d > Config.drawDistance + rad || !cam.frustum.sphereInFrustum(CENTER, rad)) { culled++; continue; }
                // size on screen decides the level of detail (big animals keep detail further out)
                float eff = d / Math.max(0.5f, Math.min(3f, m0.radius * a.scale));
                int lod = eff < Config.lod1 ? 0 : eff < Config.lod2 ? 1 : 2;
                Gpu gpu = GPU[a.sp.idx][lod]; Model m = Assets.MODEL[a.sp.idx][lod];
                if (gpu == null || m == null) continue;
                Model.Pose pose = a.poses[lod];
                if (pose == null) pose = a.poses[lod] = new Model.Pose(m);
                Model.Clip ca = m.clip(a.clip), cb = a.fade < 1f ? m.clip(a.prevClip) : null;
                // pose = previous clip, fading into the current one
                if (cb != null) m.evaluate(pose, cb, a.prevT, ca, a.clipT, a.fade);
                else m.evaluate(pose, ca, a.clipT, null, 0f, 0f);
                world(a, rx, ry, rz, m0);
                gl.glUniformMatrix4fv(uWorld, 1, false, WORLD, 0);
                gl.glUniformMatrix4fv(uBones, Math.min(MAX_BONES, m.joints.length), false, pose.skin, 0);
                gl.glUniform3f(uTint, a.tr, a.tg, a.tb);
                gl.glActiveTexture(GL20.GL_TEXTURE0 + UNIT_COLOR); gl.glBindTexture(GL20.GL_TEXTURE_2D, gpu.color);
                gl.glActiveTexture(GL20.GL_TEXTURE0 + UNIT_NORMAL); gl.glBindTexture(GL20.GL_TEXTURE_2D, gpu.normal);
                gl30.glBindVertexArray(gpu.vao);
                gl.glDrawElements(GL20.GL_TRIANGLES, gpu.count, GL20.GL_UNSIGNED_INT, 0);
                a.lastLod = lod; drawn++;
            }
        } finally {
            gl30.glBindVertexArray(vao);
            gl.glBindBuffer(GL20.GL_ARRAY_BUFFER, arr);
            gl.glActiveTexture(GL20.GL_TEXTURE0 + UNIT_NORMAL); gl.glBindTexture(GL20.GL_TEXTURE_2D, texN);
            gl.glActiveTexture(GL20.GL_TEXTURE0 + UNIT_COLOR); gl.glBindTexture(GL20.GL_TEXTURE_2D, texC);
            gl.glActiveTexture(active);
            gl.glUseProgram(prog);
            set(GL20.GL_DEPTH_TEST, depth); set(GL20.GL_CULL_FACE, cull); set(GL20.GL_BLEND, blend);
            set(GL20.GL_STENCIL_TEST, stencil); set(0x809E, a2c); set(GL20.GL_SCISSOR_TEST, scissor);
            gl.glDepthFunc(depthFunc); gl.glDepthMask(depthMask); gl.glCullFace(cullMode); gl.glFrontFace(front);
            lastNanos = System.nanoTime() - t0;
        }
    }

    private static void set(int cap, boolean on) { if (on) Gdx.gl.glEnable(cap); else Gdx.gl.glDisable(cap); }

    /** T(render pos, feet on the ground for walkers) * Ry(heading) * Rx(pitch) * Rz(roll) * S(scale) */
    static void world(Animal a, float rx, float ry, float rz, Model m0) {
        boolean standing = a.sp.kind == Species.LAND || (a.sp.kind == Species.FLYER && !a.flying);
        float y = standing ? ry - m0.minY * a.scale : ry;
        float ch = (float) Math.cos(a.heading), sh = (float) Math.sin(a.heading);
        float cp = (float) Math.cos(a.pitch), sp = (float) Math.sin(a.pitch);
        float cr = (float) Math.cos(a.roll), sr = (float) Math.sin(a.roll);
        // R = Ry * Rx * Rz (column-major)
        float[] ry_ = {ch, 0, -sh, 0, 0, 1, 0, 0, sh, 0, ch, 0, 0, 0, 0, 1};
        float[] rx_ = {1, 0, 0, 0, 0, cp, sp, 0, 0, -sp, cp, 0, 0, 0, 0, 1};
        float[] rz_ = {cr, sr, 0, 0, -sr, cr, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
        Model.mul(TMP, 0, ry_, 0, rx_, 0);
        Model.mul(TMP2, 0, TMP, 0, rz_, 0);
        float s = a.scale;
        for (int c = 0; c < 3; c++) for (int r = 0; r < 3; r++) WORLD[c * 4 + r] = TMP2[c * 4 + r] * s;
        WORLD[3] = WORLD[7] = WORLD[11] = 0f;
        WORLD[12] = rx; WORLD[13] = y; WORLD[14] = rz; WORLD[15] = 1f;
    }

    static void dispose() {
        if (shader != null) { shader.dispose(); shader = null; }
    }
}
