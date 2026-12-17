package com.tsuyu.line;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import androidx.media3.exoplayer.ExoPlayer;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public final class Anime4KGLSurfaceView extends GLSurfaceView implements GLSurfaceView.Renderer, SurfaceTexture.OnFrameAvailableListener {
    public static final int MODE_FIT = 0;
    public static final int MODE_ZOOM = 1;

    public static final int UPSCALE_OFF = 0;
    public static final int UPSCALE_2K = 1;
    public static final int UPSCALE_4K = 2;

    private static final String VERTEX_SHADER =
            "uniform mat4 uSTMatrix;\n" +
            "uniform mat4 uMVPMatrix;\n" +
            "attribute vec4 aPosition;\n" +
            "attribute vec4 aTexCoord;\n" +
            "varying vec2 vTexCoord;\n" +
            "void main() {\n" +
            "    gl_Position = uMVPMatrix * aPosition;\n" +
            "    vTexCoord = (uSTMatrix * aTexCoord).xy;\n" +
            "}\n";

    private static final String FRAGMENT_SHADER =
            "#extension GL_OES_EGL_image_external : require\n" +
            "precision mediump float;\n" +
            "uniform samplerExternalOES uTexture;\n" +
            "uniform vec2 uTexelSize;\n" +
            "uniform int uUpscaleMode;\n" +
            "varying vec2 vTexCoord;\n" +
            "\n" +
            "float getLuma(vec4 c) {\n" +
            "    return dot(c.rgb, vec3(0.299, 0.587, 0.114));\n" +
            "}\n" +
            "\n" +
            "void main() {\n" +
            "    vec2 tc = vTexCoord;\n" +
            "    vec4 center = texture2D(uTexture, tc);\n" +
            "    if (uUpscaleMode == 0) {\n" +
            "        gl_FragColor = center;\n" +
            "        return;\n" +
            "    }\n" +
            "    vec2 dx = vec2(uTexelSize.x, 0.0);\n" +
            "    vec2 dy = vec2(0.0, uTexelSize.y);\n" +
            "    vec4 cTL = texture2D(uTexture, tc - dx - dy);\n" +
            "    vec4 cTC = texture2D(uTexture, tc - dy);\n" +
            "    vec4 cTR = texture2D(uTexture, tc + dx - dy);\n" +
            "    vec4 cML = texture2D(uTexture, tc - dx);\n" +
            "    vec4 cMR = texture2D(uTexture, tc + dx);\n" +
            "    vec4 cBL = texture2D(uTexture, tc - dx + dy);\n" +
            "    vec4 cBC = texture2D(uTexture, tc + dy);\n" +
            "    vec4 cBR = texture2D(uTexture, tc + dx + dy);\n" +
            "\n" +
            "    float lTL = getLuma(cTL);\n" +
            "    float lTC = getLuma(cTC);\n" +
            "    float lTR = getLuma(cTR);\n" +
            "    float lML = getLuma(cML);\n" +
            "    float lMR = getLuma(cMR);\n" +
            "    float lBL = getLuma(cBL);\n" +
            "    float lBC = getLuma(cBC);\n" +
            "    float lBR = getLuma(cBR);\n" +
            "    float lC  = getLuma(center);\n" +
            "\n" +
            "    float gx = (-lTL + lTR - 2.0 * lML + 2.0 * lMR - lBL + lBR);\n" +
            "    float gy = (-lTL - 2.0 * lTC - lTR + lBL + 2.0 * lBC + lBR);\n" +
            "    float edge = length(vec2(gx, gy));\n" +
            "\n" +
            "    if (uUpscaleMode == 1) {\n" +
            "        vec4 sum = center * 2.0;\n" +
            "        float wTotal = 2.0;\n" +
            "        float d1 = distance(center.rgb, cTC.rgb);\n" +
            "        float w1 = clamp(1.0 - d1 * 8.0, 0.0, 1.0);\n" +
            "        sum += cTC * w1; wTotal += w1;\n" +
            "        float d2 = distance(center.rgb, cBC.rgb);\n" +
            "        float w2 = clamp(1.0 - d2 * 8.0, 0.0, 1.0);\n" +
            "        sum += cBC * w2; wTotal += w2;\n" +
            "        float d3 = distance(center.rgb, cML.rgb);\n" +
            "        float w3 = clamp(1.0 - d3 * 8.0, 0.0, 1.0);\n" +
            "        sum += cML * w3; wTotal += w3;\n" +
            "        float d4 = distance(center.rgb, cMR.rgb);\n" +
            "        float w4 = clamp(1.0 - d4 * 8.0, 0.0, 1.0);\n" +
            "        sum += cMR * w4; wTotal += w4;\n" +
            "        vec4 debanded = sum / wTotal;\n" +
            "        vec4 blur = (cTC + cBC + cML + cMR) * 0.25;\n" +
            "        vec4 highPass = center - blur;\n" +
            "        float sharp = 0.55 + 0.65 * clamp(edge * 3.5, 0.0, 1.0);\n" +
            "        vec3 result = debanded.rgb + highPass.rgb * sharp;\n" +
            "        if (edge > 0.08 && lC < 0.65) {\n" +
            "            result *= (1.0 - clamp(edge * 0.45, 0.0, 0.25));\n" +
            "        }\n" +
            "        vec3 lumaCol = vec3(getLuma(vec4(result, 1.0)));\n" +
            "        vec3 vibrant = mix(lumaCol, result, 1.15);\n" +
            "        gl_FragColor = vec4(clamp(vibrant, 0.0, 1.0), center.a);\n" +
            "        return;\n" +
            "    }\n" +
            "\n" +
            "    vec2 dir = edge > 0.001 ? normalize(vec2(-gy, gx)) : vec2(0.0);\n" +
            "    vec4 dirSample1 = texture2D(uTexture, tc + dir * uTexelSize * 0.75);\n" +
            "    vec4 dirSample2 = texture2D(uTexture, tc - dir * uTexelSize * 0.75);\n" +
            "    vec4 edgeColor = mix(center, (dirSample1 + dirSample2) * 0.5, clamp(edge * 2.5, 0.0, 0.8));\n" +
            "    vec4 sum4K = edgeColor * 3.0;\n" +
            "    float w4K = 3.0;\n" +
            "    float dTC = distance(edgeColor.rgb, cTC.rgb); float wTC = clamp(1.0 - dTC * 6.0, 0.0, 1.0); sum4K += cTC * wTC; w4K += wTC;\n" +
            "    float dBC = distance(edgeColor.rgb, cBC.rgb); float wBC = clamp(1.0 - dBC * 6.0, 0.0, 1.0); sum4K += cBC * wBC; w4K += wBC;\n" +
            "    float dML = distance(edgeColor.rgb, cML.rgb); float wML = clamp(1.0 - dML * 6.0, 0.0, 1.0); sum4K += cML * wML; w4K += wML;\n" +
            "    float dMR = distance(edgeColor.rgb, cMR.rgb); float wMR = clamp(1.0 - dMR * 6.0, 0.0, 1.0); sum4K += cMR * wMR; w4K += wMR;\n" +
            "    vec3 debanded4K = (sum4K / w4K).rgb;\n" +
            "    vec3 minCol = min(min(cTC.rgb, cBC.rgb), min(cML.rgb, cMR.rgb));\n" +
            "    minCol = min(minCol, center.rgb);\n" +
            "    vec3 maxCol = max(max(cTC.rgb, cBC.rgb), max(cML.rgb, cMR.rgb));\n" +
            "    maxCol = max(maxCol, center.rgb);\n" +
            "    vec3 amp = clamp(min(minCol, 2.0 - maxCol) / max(maxCol, 0.0001), 0.0, 1.0);\n" +
            "    vec3 wCas = -sqrt(amp) * 0.18;\n" +
            "    vec3 crossSum = cTC.rgb + cBC.rgb + cML.rgb + cMR.rgb;\n" +
            "    vec3 casResult = (debanded4K + crossSum * wCas) / (1.0 + 4.0 * wCas);\n" +
            "    float lineFactor = clamp(edge * 4.0, 0.0, 1.0);\n" +
            "    if (lineFactor > 0.15 && lC < 0.70) {\n" +
            "        casResult *= (1.0 - lineFactor * 0.30);\n" +
            "    }\n" +
            "    vec3 luma4K = vec3(getLuma(vec4(casResult, 1.0)));\n" +
            "    vec3 vibrant4K = mix(luma4K, casResult, 1.18);\n" +
            "    gl_FragColor = vec4(clamp(vibrant4K, 0.0, 1.0), center.a);\n" +
            "}\n";

    private static final float[] QUAD_VERTICES = {
            -1.0f, -1.0f,
             1.0f, -1.0f,
            -1.0f,  1.0f,
             1.0f,  1.0f
    };

    private static final float[] QUAD_TEX_COORDS = {
            0.0f, 0.0f,
            1.0f, 0.0f,
            0.0f, 1.0f,
            1.0f, 1.0f
    };

    private final FloatBuffer vertexBuffer;
    private final FloatBuffer texCoordBuffer;
    private final float[] stMatrix = new float[16];
    private final float[] mvpMatrix = new float[16];

    private int program;
    private int uSTMatrixHandle;
    private int uMVPMatrixHandle;
    private int uTexelSizeHandle;
    private int uUpscaleModeHandle;
    private int aPositionHandle;
    private int aTexCoordHandle;

    private final Object surfaceLock = new Object();
    private volatile boolean released = false;
    private int oesTextureId = 0;
    private SurfaceTexture surfaceTexture;
    private Surface outputSurface;
    private ExoPlayer boundPlayer;

    private boolean frameAvailable = false;
    private int upscaleMode = UPSCALE_OFF;
    private int stretchMode = MODE_FIT;
    private int videoWidth = 1920;
    private int videoHeight = 1080;
    private int viewWidth = 0;
    private int viewHeight = 0;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public Anime4KGLSurfaceView(Context context) {
        super(context);
        vertexBuffer = ByteBuffer.allocateDirect(QUAD_VERTICES.length * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .put(QUAD_VERTICES);
        vertexBuffer.position(0);

        texCoordBuffer = ByteBuffer.allocateDirect(QUAD_TEX_COORDS.length * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .put(QUAD_TEX_COORDS);
        texCoordBuffer.position(0);

        Matrix.setIdentityM(stMatrix, 0);
        Matrix.setIdentityM(mvpMatrix, 0);

        setEGLContextClientVersion(2);
        setRenderer(this);
        setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY);
    }

    public void attachPlayer(ExoPlayer player) {
        final Surface surf;
        synchronized (surfaceLock) {
            if (released) return;
            this.boundPlayer = player;
            surf = this.outputSurface;
        }
        if (surf != null && player != null) {
            mainHandler.post(() -> {
                synchronized (surfaceLock) {
                    if (released || boundPlayer != player || outputSurface != surf || !surf.isValid()) return;
                }
                try {
                    player.setVideoSurface(surf);
                } catch (Throwable ignored) {}
            });
        }
    }

    public void setVideoSize(int width, int height) {
        if (width > 0 && height > 0) {
            this.videoWidth = width;
            this.videoHeight = height;
            updateMVPMatrix();
            requestRender();
        }
    }

    public int getUpscaleMode() {
        return upscaleMode;
    }

    public void setUpscaleMode(int mode) {
        this.upscaleMode = mode;
        requestRender();
    }

    public boolean is2KEnabled() {
        return upscaleMode == UPSCALE_2K;
    }

    public boolean is4KEnabled() {
        return upscaleMode == UPSCALE_4K;
    }

    public void setEnable4K(boolean enable) {
        this.upscaleMode = enable ? UPSCALE_4K : UPSCALE_OFF;
        requestRender();
    }

    public int getStretchMode() {
        return stretchMode;
    }

    public void setStretchMode(int mode) {
        this.stretchMode = mode;
        updateMVPMatrix();
        requestRender();
    }

    public int cycleStretchMode() {
        stretchMode = (stretchMode == MODE_FIT) ? MODE_ZOOM : MODE_FIT;
        updateMVPMatrix();
        requestRender();
        return stretchMode;
    }

    private void updateMVPMatrix() {
        Matrix.setIdentityM(mvpMatrix, 0);
        if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) {
            return;
        }

        float viewAspect = (float) viewWidth / (float) viewHeight;
        float videoAspect = (float) videoWidth / (float) videoHeight;

        if (stretchMode == MODE_FIT) {
            if (viewAspect > videoAspect) {
                float scaleX = videoAspect / viewAspect;
                Matrix.scaleM(mvpMatrix, 0, scaleX, 1.0f, 1.0f);
            } else {
                float scaleY = viewAspect / videoAspect;
                Matrix.scaleM(mvpMatrix, 0, 1.0f, scaleY, 1.0f);
            }
        } else if (stretchMode == MODE_ZOOM) {
            if (viewAspect > videoAspect) {
                float scaleY = viewAspect / videoAspect;
                Matrix.scaleM(mvpMatrix, 0, 1.0f, scaleY, 1.0f);
            } else {
                float scaleX = videoAspect / viewAspect;
                Matrix.scaleM(mvpMatrix, 0, scaleX, 1.0f, 1.0f);
            }
        }
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        if (released) return;
        program = createProgram(VERTEX_SHADER, FRAGMENT_SHADER);
        if (program == 0) return;

        aPositionHandle = GLES20.glGetAttribLocation(program, "aPosition");
        aTexCoordHandle = GLES20.glGetAttribLocation(program, "aTexCoord");
        uSTMatrixHandle = GLES20.glGetUniformLocation(program, "uSTMatrix");
        uMVPMatrixHandle = GLES20.glGetUniformLocation(program, "uMVPMatrix");
        uTexelSizeHandle = GLES20.glGetUniformLocation(program, "uTexelSize");
        uUpscaleModeHandle = GLES20.glGetUniformLocation(program, "uUpscaleMode");

        int[] textures = new int[1];
        GLES20.glGenTextures(1, textures, 0);
        oesTextureId = textures[0];

        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);

        Surface newSurf;
        ExoPlayer target;
        synchronized (surfaceLock) {
            if (outputSurface != null) {
                try { outputSurface.release(); } catch (Throwable ignored) {}
                outputSurface = null;
            }
            if (surfaceTexture != null) {
                try { surfaceTexture.release(); } catch (Throwable ignored) {}
                surfaceTexture = null;
            }
            if (released) return;
            surfaceTexture = new SurfaceTexture(oesTextureId);
            surfaceTexture.setOnFrameAvailableListener(this);
            outputSurface = new Surface(surfaceTexture);
            newSurf = outputSurface;
            target = boundPlayer;
        }

        if (target != null && newSurf != null) {
            mainHandler.post(() -> {
                synchronized (surfaceLock) {
                    if (released || boundPlayer != target || outputSurface != newSurf || !newSurf.isValid()) return;
                }
                try {
                    target.setVideoSurface(newSurf);
                } catch (Throwable ignored) {}
            });
        }
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        this.viewWidth = width;
        this.viewHeight = height;
        GLES20.glViewport(0, 0, width, height);
        updateMVPMatrix();
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        if (released) return;
        SurfaceTexture st = null;
        synchronized (surfaceLock) {
            if (!released && surfaceTexture != null && frameAvailable) {
                st = surfaceTexture;
                frameAvailable = false;
            }
        }
        if (st != null) {
            try {
                st.updateTexImage();
                st.getTransformMatrix(stMatrix);
            } catch (Throwable ignored) {}
        }

        GLES20.glClearColor(0.0f, 0.0f, 0.0f, 1.0f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);

        if (program == 0 || oesTextureId == 0) return;

        GLES20.glUseProgram(program);

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId);

        GLES20.glUniformMatrix4fv(uSTMatrixHandle, 1, false, stMatrix, 0);
        GLES20.glUniformMatrix4fv(uMVPMatrixHandle, 1, false, mvpMatrix, 0);

        float tw = videoWidth > 0 ? 1.0f / (float) videoWidth : 1.0f / 1920.0f;
        float th = videoHeight > 0 ? 1.0f / (float) videoHeight : 1.0f / 1080.0f;
        GLES20.glUniform2f(uTexelSizeHandle, tw, th);
        GLES20.glUniform1i(uUpscaleModeHandle, upscaleMode);

        vertexBuffer.position(0);
        GLES20.glEnableVertexAttribArray(aPositionHandle);
        GLES20.glVertexAttribPointer(aPositionHandle, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer);

        texCoordBuffer.position(0);
        GLES20.glEnableVertexAttribArray(aTexCoordHandle);
        GLES20.glVertexAttribPointer(aTexCoordHandle, 2, GLES20.GL_FLOAT, false, 0, texCoordBuffer);

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);

        GLES20.glDisableVertexAttribArray(aPositionHandle);
        GLES20.glDisableVertexAttribArray(aTexCoordHandle);
    }

    @Override
    public void onFrameAvailable(SurfaceTexture st) {
        synchronized (surfaceLock) {
            if (released) return;
            frameAvailable = true;
        }
        try { requestRender(); } catch (Throwable ignored) {}
    }

    public void release() {
        Surface oldSurf;
        SurfaceTexture oldTex;
        synchronized (surfaceLock) {
            released = true;
            oldSurf = outputSurface;
            oldTex = surfaceTexture;
            outputSurface = null;
            surfaceTexture = null;
            boundPlayer = null;
        }
        if (oldSurf != null) {
            try { oldSurf.release(); } catch (Throwable ignored) {}
        }
        if (oldTex != null) {
            try { oldTex.setOnFrameAvailableListener(null); } catch (Throwable ignored) {}
            try { oldTex.release(); } catch (Throwable ignored) {}
        }
    }

    private static int loadShader(int type, String shaderCode) {
        int shader = GLES20.glCreateShader(type);
        GLES20.glShaderSource(shader, shaderCode);
        GLES20.glCompileShader(shader);
        int[] compiled = new int[1];
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0);
        if (compiled[0] == 0) {
            GLES20.glDeleteShader(shader);
            return 0;
        }
        return shader;
    }

    private static int createProgram(String vertexSource, String fragmentSource) {
        int vertexShader = loadShader(GLES20.GL_VERTEX_SHADER, vertexSource);
        if (vertexShader == 0) return 0;
        int fragmentShader = loadShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource);
        if (fragmentShader == 0) return 0;

        int prog = GLES20.glCreateProgram();
        if (prog != 0) {
            GLES20.glAttachShader(prog, vertexShader);
            GLES20.glAttachShader(prog, fragmentShader);
            GLES20.glLinkProgram(prog);
            int[] linkStatus = new int[1];
            GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0);
            if (linkStatus[0] != GLES20.GL_TRUE) {
                GLES20.glDeleteProgram(prog);
                prog = 0;
            }
        }
        return prog;
    }
}
