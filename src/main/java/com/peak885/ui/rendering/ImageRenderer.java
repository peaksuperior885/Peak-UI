package com.peak885.ui.rendering;

import com.peak885.ui.shader.ShaderProgram;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL30.*;
import static org.lwjgl.system.MemoryStack.stackPush;

/**
 * Minimal textured-quad renderer: draws a raster image (tinted, with an optional rounded-corner
 * clip) into the current GL context. Used by {@link com.peak885.ui.components.Svg} to blit
 * rasterized SVGs, but is otherwise a standalone utility usable from any {@code Ui.custom(...)}
 * callback for icon atlases, thumbnails, etc.
 *
 * <p>Mirrors {@link BoxRenderer}'s begin()/end() GL-state save/restore pattern so it can be
 * safely interleaved with the host application's own GL calls and with Peak UI's own box/text
 * renderers inside the same frame.</p>
 */
public final class ImageRenderer implements AutoCloseable {
    private static final int POSITION_ATTRIBUTE = 0;
    private static final int TEXCOORD_ATTRIBUTE = 1;
    private static final int LOCAL_ATTRIBUTE = 2;
    private static final int FLOATS_PER_VERTEX = 6; // x, y, u, v, localX, localY
    private static final int VERTEX_COUNT = 6;

    private final ShaderProgram shader;
    private final int projectionLocation, textureLocation, tintLocation;
    private final int boxSizeLocation, radiusLocation;
    private final int vbo;
    private final int vao; // 0 when VAOs are unavailable (GL < 3.0)
    private final Matrix4f projection = new Matrix4f();
    private final float[] vertices = new float[VERTEX_COUNT * FLOATS_PER_VERTEX];
    private boolean inBegin;
    private boolean closed;
    private GlState saved;

    public ImageRenderer() {
        shader = new ShaderProgram("/peakui/shaders/image/image.vert",
                "/peakui/shaders/image/image.frag");
        // Three attributes are needed (position, texcoord, local-for-corner-clip); bind the third
        // explicitly and re-link, since ShaderProgram's convenience constructors only wire two.
        int program = shader.getProgramId();
        glBindAttribLocation(program, POSITION_ATTRIBUTE, "aPosition");
        glBindAttribLocation(program, TEXCOORD_ATTRIBUTE, "aTexCoord");
        glBindAttribLocation(program, LOCAL_ATTRIBUTE, "aLocalPosition");
        glLinkProgram(program);

        projectionLocation = shader.getUniformLocation("uProjection");
        textureLocation = shader.getUniformLocation("uTexture");
        tintLocation = shader.getUniformLocation("uTint");
        boxSizeLocation = shader.getUniformLocation("uBoxSize");
        radiusLocation = shader.getUniformLocation("uRadius");

        vbo = glGenBuffers();
        if (vbo == 0) {
            shader.close();
            throw new IllegalStateException("Could not create image VBO");
        }
        int tmpVao = 0;
        try {
            if (GL.getCapabilities().OpenGL30) {
                tmpVao = glGenVertexArrays();
            }
        } catch (Throwable ignored) {
            // GL 2.1 path
        }
        vao = tmpVao;
    }

    public void begin(int width, int height) {
        ensureOpen();
        if (inBegin) throw new IllegalStateException("ImageRenderer.begin() called twice");
        saved = new GlState();
        inBegin = true;
        try {
            projection.identity().ortho(0f, width, height, 0f, -1f, 1f);

            glDisable(GL_DEPTH_TEST);
            glEnable(GL_BLEND);
            glBlendEquationSeparate(GL_FUNC_ADD, GL_FUNC_ADD);
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA,
                    GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            if (vao != 0) {
                glBindVertexArray(vao);
            }
            shader.bind();
            try (MemoryStack stack = stackPush()) {
                FloatBuffer matrix = stack.mallocFloat(16);
                projection.get(matrix);
                glUniformMatrix4fv(projectionLocation, false, matrix);
            }
            glUniform1i(textureLocation, 0);
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            glEnableVertexAttribArray(POSITION_ATTRIBUTE);
            glEnableVertexAttribArray(TEXCOORD_ATTRIBUTE);
            glEnableVertexAttribArray(LOCAL_ATTRIBUTE);
            glVertexAttribPointer(POSITION_ATTRIBUTE, 2, GL_FLOAT, false,
                    FLOATS_PER_VERTEX * Float.BYTES, 0L);
            glVertexAttribPointer(TEXCOORD_ATTRIBUTE, 2, GL_FLOAT, false,
                    FLOATS_PER_VERTEX * Float.BYTES, 2L * Float.BYTES);
            glVertexAttribPointer(LOCAL_ATTRIBUTE, 2, GL_FLOAT, false,
                    FLOATS_PER_VERTEX * Float.BYTES, 4L * Float.BYTES);
        } catch (RuntimeException | Error e) {
            end();
            throw e;
        }
    }

    public void drawImage(float x, float y, float w, float h, int textureId,
                          float tintR, float tintG, float tintB, float tintA, float cornerRadius) {
        ensureOpen();
        if (!inBegin) throw new IllegalStateException("drawImage requires begin()/end()");
        if (w <= 0f || h <= 0f || textureId == 0) return;

        float hx = w * .5f;
        float hy = h * .5f;
        putVertex(0, x, y, 0f, 0f, -hx, -hy);
        putVertex(1, x + w, y + h, 1f, 1f, hx, hy);
        putVertex(2, x + w, y, 1f, 0f, hx, -hy);
        putVertex(3, x, y, 0f, 0f, -hx, -hy);
        putVertex(4, x, y + h, 0f, 1f, -hx, hy);
        putVertex(5, x + w, y + h, 1f, 1f, hx, hy);

        int previousActive = glGetInteger(GL_ACTIVE_TEXTURE);
        glActiveTexture(GL_TEXTURE0);
        int previousTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
        glBindTexture(GL_TEXTURE_2D, textureId);

        float maxRadius = Math.min(w, h) * .5f;
        glUniform4f(tintLocation, clamp(tintR), clamp(tintG), clamp(tintB), clamp(tintA));
        glUniform2f(boxSizeLocation, w, h);
        glUniform1f(radiusLocation, Math.max(0f, Math.min(cornerRadius, maxRadius)));
        glBufferData(GL_ARRAY_BUFFER, vertices, GL_STREAM_DRAW);
        glDrawArrays(GL_TRIANGLES, 0, VERTEX_COUNT);

        glBindTexture(GL_TEXTURE_2D, previousTexture);
        glActiveTexture(previousActive);
    }

    private void putVertex(int index, float x, float y, float u, float v, float lx, float ly) {
        int i = index * FLOATS_PER_VERTEX;
        vertices[i] = x;
        vertices[i + 1] = y;
        vertices[i + 2] = u;
        vertices[i + 3] = v;
        vertices[i + 4] = lx;
        vertices[i + 5] = ly;
    }

    public void end() {
        if (!inBegin) return;
        inBegin = false;
        GlState restore = saved;
        saved = null;
        if (restore != null) restore.restore();
    }

    /**
     * Uploads a {@link BufferedImage} (as drawn by, e.g., Graphics2D rasterization of an SVG) as
     * an RGBA8 2D texture and returns its GL texture id. Caller owns the id and must eventually
     * call {@link #deleteTexture(int)}.
     */
    public static int uploadTexture(BufferedImage image) {
        int w = image.getWidth();
        int h = image.getHeight();
        int[] pixels = image.getRGB(0, 0, w, h, null, 0, w);
        ByteBuffer buffer = ByteBuffer.allocateDirect(w * h * 4);
        for (int argb : pixels) {
            buffer.put((byte) ((argb >> 16) & 0xFF)); // R
            buffer.put((byte) ((argb >> 8) & 0xFF));  // G
            buffer.put((byte) (argb & 0xFF));         // B
            buffer.put((byte) ((argb >> 24) & 0xFF)); // A
        }
        buffer.flip();

        int previousActive = glGetInteger(GL_ACTIVE_TEXTURE);
        glActiveTexture(GL_TEXTURE0);
        int previousTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
        int previousUnpack = glGetInteger(GL_UNPACK_ALIGNMENT);

        int textureId;
        try {
            textureId = glGenTextures();
            if (textureId == 0) {
                throw new IllegalStateException("Could not create image texture");
            }
            glBindTexture(GL_TEXTURE_2D, textureId);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, buffer);
        } finally {
            glPixelStorei(GL_UNPACK_ALIGNMENT, previousUnpack);
            glBindTexture(GL_TEXTURE_2D, previousTexture);
            glActiveTexture(previousActive);
        }
        return textureId;
    }

    public static void deleteTexture(int textureId) {
        if (textureId != 0) {
            glDeleteTextures(textureId);
        }
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private void ensureOpen() {
        if (closed) throw new IllegalStateException("Renderer is closed");
    }

    @Override
    public void close() {
        if (closed) return;
        end();
        if (vao != 0) {
            glDeleteVertexArrays(vao);
        }
        glDeleteBuffers(vbo);
        shader.close();
        closed = true;
    }

    private static final class GlState {
        final int program = glGetInteger(GL_CURRENT_PROGRAM);
        final int arrayBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        final int vertexArray;
        final boolean depth = glIsEnabled(GL_DEPTH_TEST);
        final boolean blend = glIsEnabled(GL_BLEND);
        final int srcRgb = glGetInteger(GL_BLEND_SRC_RGB), dstRgb = glGetInteger(GL_BLEND_DST_RGB);
        final int srcAlpha = glGetInteger(GL_BLEND_SRC_ALPHA), dstAlpha = glGetInteger(GL_BLEND_DST_ALPHA);
        final int eqRgb = glGetInteger(GL_BLEND_EQUATION_RGB), eqAlpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);
        final AttributeState position = new AttributeState(POSITION_ATTRIBUTE);
        final AttributeState texCoord = new AttributeState(TEXCOORD_ATTRIBUTE);
        final AttributeState local = new AttributeState(LOCAL_ATTRIBUTE);

        GlState() {
            int vaoBinding = 0;
            try {
                if (GL.getCapabilities().OpenGL30) {
                    vaoBinding = glGetInteger(org.lwjgl.opengl.GL30.GL_VERTEX_ARRAY_BINDING);
                }
            } catch (Throwable ignored) {
            }
            vertexArray = vaoBinding;
        }

        void restore() {
            position.restore();
            texCoord.restore();
            local.restore();
            glBindBuffer(GL_ARRAY_BUFFER, arrayBuffer);
            try {
                if (GL.getCapabilities().OpenGL30) {
                    glBindVertexArray(vertexArray);
                }
            } catch (Throwable ignored) {
            }
            glUseProgram(program);
            glBlendEquationSeparate(eqRgb, eqAlpha);
            glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            setEnabled(GL_BLEND, blend);
            setEnabled(GL_DEPTH_TEST, depth);
        }

        private static void setEnabled(int capability, boolean enabled) {
            if (enabled) glEnable(capability);
            else glDisable(capability);
        }
    }

    private static final class AttributeState {
        final int index, enabled, size, type, normalized, stride, buffer;
        final long pointer;

        AttributeState(int index) {
            this.index = index;
            enabled = glGetVertexAttribi(index, GL_VERTEX_ATTRIB_ARRAY_ENABLED);
            size = glGetVertexAttribi(index, GL_VERTEX_ATTRIB_ARRAY_SIZE);
            type = glGetVertexAttribi(index, GL_VERTEX_ATTRIB_ARRAY_TYPE);
            normalized = glGetVertexAttribi(index, GL_VERTEX_ATTRIB_ARRAY_NORMALIZED);
            stride = glGetVertexAttribi(index, GL_VERTEX_ATTRIB_ARRAY_STRIDE);
            buffer = glGetVertexAttribi(index, GL_VERTEX_ATTRIB_ARRAY_BUFFER_BINDING);
            pointer = glGetVertexAttribPointer(index, GL_VERTEX_ATTRIB_ARRAY_POINTER);
        }

        void restore() {
            glBindBuffer(GL_ARRAY_BUFFER, buffer);
            glVertexAttribPointer(index, size, type, normalized != 0, stride, pointer);
            if (enabled != 0) glEnableVertexAttribArray(index); else glDisableVertexAttribArray(index);
        }
    }
}