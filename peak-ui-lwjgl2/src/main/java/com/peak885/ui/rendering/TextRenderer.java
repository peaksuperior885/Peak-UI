
package com.peak885.ui.rendering;

import com.peak885.ui.shader.ShaderProgram;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GLContext;


import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL12.*;
import static org.lwjgl.opengl.GL13.*;
import static org.lwjgl.opengl.GL14.*;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL30.*;
import org.lwjgl.BufferUtils;

public final class TextRenderer implements AutoCloseable {

    private static final int FIRST_CHAR = 32;
    private static final int LAST_CHAR = 126;
    private static final int FALLBACK_CODEPOINT = '?';

    private static final int ATLAS_WIDTH = 1024;
    private static final int ATLAS_INITIAL_HEIGHT = 512;
    private static final int ATLAS_PADDING = 2;

    private static final String FONT_RESOURCE =
            "/peakui/fonts/Roboto-Regular.ttf";

    private static final int POS_ATTRIB = 0;
    private static final int TEX_ATTRIB = 1;
    private static final int FLOATS_PER_VERT = 4;

    private static final class Glyph {
        final int advance;
        final int bearingX;
        final int bearingY;

        final int width;
        final int height;

        final int atlasX;
        final int atlasY;

        Glyph(
                int advance,
                int bearingX,
                int bearingY,
                int width,
                int height,
                int atlasX,
                int atlasY
        ) {
            this.advance = advance;
            this.bearingX = bearingX;
            this.bearingY = bearingY;
            this.width = width;
            this.height = height;
            this.atlasX = atlasX;
            this.atlasY = atlasY;
        }
    }

    private final Map<Integer, Glyph> glyphs = new HashMap<>();

    private final int pixelSize;
    private final Path customFontPath;

    private final Matrix4f projection = new Matrix4f();

    private final java.util.ArrayList<Float> batch =
            new java.util.ArrayList<>(256);

    private Font awtFont;
    private FontMetrics fontMetrics;

    private BufferedImage atlasImage;

    private int atlasWidth = ATLAS_WIDTH;
    private int atlasHeight = ATLAS_INITIAL_HEIGHT;

    private int atlasX = ATLAS_PADDING;
    private int atlasY = ATLAS_PADDING;
    private int atlasRowHeight;

    private int textureId;
    private int screenWidth;
    private int screenHeight;
    private int lineHeight;

    private ShaderProgram shader;

    private int projectionLoc;
    private int colorLoc;
    private int textureLoc;

    private int vbo;
    private int vao;

    private boolean destroyed;

    public TextRenderer(
            int screenWidth,
            int screenHeight,
            int pixelSize
    ) {
        this(screenWidth, screenHeight, pixelSize, (Path) null);
    }

    public TextRenderer(
            int screenWidth,
            int screenHeight,
            int pixelSize,
            String customFontPath
    ) {
        this(
                screenWidth,
                screenHeight,
                pixelSize,
                customFontPath != null
                        ? Paths.get(customFontPath)
                        : null
        );
    }

    public TextRenderer(
            int screenWidth,
            int screenHeight,
            int pixelSize,
            Path customFontPath
    ) {
        if (screenWidth <= 0 || screenHeight <= 0) {
            throw new IllegalArgumentException(
                    "Screen dimensions must be positive"
            );
        }

        if (pixelSize <= 0) {
            throw new IllegalArgumentException(
                    "Font pixel size must be positive"
            );
        }

        this.screenWidth = screenWidth;
        this.screenHeight = screenHeight;
        this.pixelSize = pixelSize;
        this.customFontPath = customFontPath;

        updateProjection();
        initAwtFont();
        initializeAtlas();
        initializeShader();
        initializeBuffers();
    }

    private void initAwtFont() {
        try {
            Font baseFont;

            if (customFontPath != null
                    && Files.exists(customFontPath)) {

                baseFont = Font.createFont(
                        Font.TRUETYPE_FONT,
                        customFontPath.toFile()
                );

            } else {
                try (InputStream input =
                             TextRenderer.class.getResourceAsStream(
                                     FONT_RESOURCE
                             )) {

                    if (input == null) {
                        throw new IllegalStateException(
                                "Missing font resource: "
                                        + FONT_RESOURCE
                        );
                    }

                    baseFont = Font.createFont(
                            Font.TRUETYPE_FONT,
                            input
                    );
                }
            }

            awtFont = baseFont.deriveFont(
                    Font.PLAIN,
                    (float) pixelSize
            );

            BufferedImage dummy = new BufferedImage(
                    1,
                    1,
                    BufferedImage.TYPE_INT_ARGB
            );

            Graphics2D graphics = dummy.createGraphics();

            try {
                configureGraphics(graphics);
                graphics.setFont(awtFont);

                fontMetrics = graphics.getFontMetrics();
                lineHeight = fontMetrics.getHeight();

            } finally {
                graphics.dispose();
            }

        } catch (FontFormatException | IOException e) {
            throw new IllegalStateException(
                    "Failed to load AWT font",
                    e
            );
        }
    }

    private static void configureGraphics(Graphics2D graphics) {
        graphics.setRenderingHint(
                RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON
        );

        graphics.setRenderingHint(
                RenderingHints.KEY_FRACTIONALMETRICS,
                RenderingHints.VALUE_FRACTIONALMETRICS_ON
        );
    }

    private void initializeAtlas() {
        atlasImage = new BufferedImage(
                atlasWidth,
                atlasHeight,
                BufferedImage.TYPE_INT_ARGB
        );

        int previousActive = glGetInteger(GL_ACTIVE_TEXTURE);

        glActiveTexture(GL_TEXTURE0);

        int previousTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
        int previousUnpack = glGetInteger(GL_UNPACK_ALIGNMENT);

        try {
            textureId = glGenTextures();

            if (textureId == 0) {
                throw new IllegalStateException(
                        "Could not create font atlas texture"
                );
            }

            glBindTexture(GL_TEXTURE_2D, textureId);

            glTexParameteri(
                    GL_TEXTURE_2D,
                    GL_TEXTURE_MIN_FILTER,
                    GL_LINEAR
            );

            glTexParameteri(
                    GL_TEXTURE_2D,
                    GL_TEXTURE_MAG_FILTER,
                    GL_LINEAR
            );

            glTexParameteri(
                    GL_TEXTURE_2D,
                    GL_TEXTURE_WRAP_S,
                    GL_CLAMP_TO_EDGE
            );

            glTexParameteri(
                    GL_TEXTURE_2D,
                    GL_TEXTURE_WRAP_T,
                    GL_CLAMP_TO_EDGE
            );

            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);

            glTexImage2D(
                    GL_TEXTURE_2D,
                    0,
                    GL_RGBA8,
                    atlasWidth,
                    atlasHeight,
                    0,
                    GL_RGBA,
                    GL_UNSIGNED_BYTE,
                    (ByteBuffer) null
            );

            for (int cp = FIRST_CHAR; cp <= LAST_CHAR; cp++) {
                loadGlyph(cp);
            }

        } finally {
            glPixelStorei(GL_UNPACK_ALIGNMENT, previousUnpack);
            glBindTexture(GL_TEXTURE_2D, previousTexture);
            glActiveTexture(previousActive);
        }
    }

    private void initializeShader() {
        shader = new ShaderProgram(
                "/peakui/shaders/text/text.vert",
                "/peakui/shaders/text/text.frag",
                "aPosition", POS_ATTRIB,
                "aTexCoord", TEX_ATTRIB
        );

        projectionLoc = shader.getUniformLocation("uProjection");
        colorLoc = shader.getUniformLocation("uColor");
        textureLoc = shader.getUniformLocation("uTexture");
    }

    private void initializeBuffers() {
        vbo = glGenBuffers();

        if (vbo == 0) {
            throw new IllegalStateException(
                    "Could not create text VBO"
            );
        }

        if (GLContext.getCapabilities().OpenGL30) {
            vao = glGenVertexArrays();

            if (vao == 0) {
                throw new IllegalStateException(
                        "Could not create text VAO"
                );
            }
        }
    }

    public void resize(int width, int height) {
        ensureAlive();

        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException(
                    "Screen dimensions must be positive"
            );
        }

        screenWidth = width;
        screenHeight = height;

        updateProjection();
    }

    private void updateProjection() {
        projection.setOrtho(
                0f,
                screenWidth,
                screenHeight,
                0f,
                -1f,
                1f
        );
    }

    public int getTextWidth(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }

        ensureAlive();

        int currentWidth = 0;
        int maximumWidth = 0;

        Glyph space = findOrLoadGlyph(' ');

        int tabWidth = space != null
                ? Math.max(1, space.advance * 4)
                : pixelSize * 2;

        for (int i = 0; i < text.length();) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);

            if (cp == '\n') {
                maximumWidth = Math.max(
                        maximumWidth,
                        currentWidth
                );

                currentWidth = 0;
                continue;
            }

            if (cp == '\r') {
                continue;
            }

            if (cp == '\t') {
                currentWidth += tabWidth;
                continue;
            }

            Glyph glyph = findOrLoadGlyph(cp);

            if (glyph != null) {
                currentWidth += glyph.advance;
            }
        }

        return Math.max(maximumWidth, currentWidth);
    }

    public int getTextHeight(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }

        int lines = 1;

        for (int i = 0; i < text.length();) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);

            if (cp == '\n') {
                lines++;
            }
        }

        return lines * lineHeight;
    }

    public int getLineHeight() {
        return lineHeight;
    }

    public void drawText(
            String text,
            int x,
            int y,
            float r,
            float g,
            float b,
            float a
    ) {
        if (text == null || text.isEmpty() || a <= 0f) {
            return;
        }

        ensureAlive();

        batch.clear();

        int penX = x;
        int penY = y;

        Glyph space = findOrLoadGlyph(' ');

        int tabWidth = space != null
                ? Math.max(1, space.advance * 4)
                : pixelSize * 2;

        for (int i = 0; i < text.length();) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);

            if (cp == '\n') {
                penX = x;
                penY += lineHeight;
                continue;
            }

            if (cp == '\r') {
                continue;
            }

            if (cp == '\t') {
                penX += tabWidth;
                continue;
            }

            Glyph glyph = findOrLoadGlyph(cp);

            if (glyph == null) {
                continue;
            }

            emitQuad(glyph, penX, penY);
            penX += glyph.advance;
        }

        if (!batch.isEmpty()) {
            flushBatch(textureId, r, g, b, a);
        }
    }

    private void emitQuad(
            Glyph glyph,
            int penX,
            int baselineY
    ) {
        if (glyph.width <= 0 || glyph.height <= 0) {
            return;
        }

        float x0 = penX + glyph.bearingX;
        float y0 = baselineY - glyph.bearingY;

        float x1 = x0 + glyph.width;
        float y1 = y0 + glyph.height;

        float u0 = (float) glyph.atlasX / atlasWidth;
        float v0 = (float) glyph.atlasY / atlasHeight;

        float u1 = (float) (glyph.atlasX + glyph.width)
                / atlasWidth;

        float v1 = (float) (glyph.atlasY + glyph.height)
                / atlasHeight;

        addVertex(x0, y0, u0, v0);
        addVertex(x0, y1, u0, v1);
        addVertex(x1, y1, u1, v1);

        addVertex(x0, y0, u0, v0);
        addVertex(x1, y1, u1, v1);
        addVertex(x1, y0, u1, v0);
    }

    private void addVertex(float x, float y, float u, float v) {
        batch.add(x);
        batch.add(y);
        batch.add(u);
        batch.add(v);
    }

    private void flushBatch(
            int texture,
            float r,
            float g,
            float b,
            float a
    ) {
        int previousProgram = glGetInteger(GL_CURRENT_PROGRAM);
        int previousBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);

        int previousActive = glGetInteger(GL_ACTIVE_TEXTURE);

        glActiveTexture(GL_TEXTURE0);

        int previousTexture = glGetInteger(GL_TEXTURE_BINDING_2D);

        int previousVao = 0;

        if (vao != 0) {
            previousVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        }

        boolean depthEnabled = glIsEnabled(GL_DEPTH_TEST);
        boolean blendEnabled = glIsEnabled(GL_BLEND);

        int previousBlendSrcRgb = glGetInteger(GL_BLEND_SRC_RGB);
        int previousBlendDstRgb = glGetInteger(GL_BLEND_DST_RGB);
        int previousBlendSrcAlpha = glGetInteger(GL_BLEND_SRC_ALPHA);
        int previousBlendDstAlpha = glGetInteger(GL_BLEND_DST_ALPHA);

        try {
            glDisable(GL_DEPTH_TEST);
            glEnable(GL_BLEND);

            glBlendFunc(
                    GL_SRC_ALPHA,
                    GL_ONE_MINUS_SRC_ALPHA
            );

            if (vao != 0) {
                glBindVertexArray(vao);
            }

            shader.bind();

            {
                FloatBuffer matrix = BufferUtils.createFloatBuffer(16);
                projection.get(matrix);
                matrix.rewind();
                glUniformMatrix4(
                        projectionLoc,
                        false,
                        matrix
                );
            }

            glUniform4f(colorLoc, r, g, b, a);

            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, texture);
            glUniform1i(textureLoc, 0);

            float[] vertices = new float[batch.size()];

            for (int i = 0; i < vertices.length; i++) {
                vertices[i] = batch.get(i);
            }

            glBindBuffer(GL_ARRAY_BUFFER, vbo);

            {
                FloatBuffer vb = BufferUtils.createFloatBuffer(vertices.length);
                vb.put(vertices).flip();
                glBufferData(
                        GL_ARRAY_BUFFER,
                        vb,
                        GL_STREAM_DRAW
                );
            }

            glEnableVertexAttribArray(POS_ATTRIB);
            glEnableVertexAttribArray(TEX_ATTRIB);

            glVertexAttribPointer(
                    POS_ATTRIB,
                    2,
                    GL_FLOAT,
                    false,
                    FLOATS_PER_VERT * Float.BYTES,
                    0L
            );

            glVertexAttribPointer(
                    TEX_ATTRIB,
                    2,
                    GL_FLOAT,
                    false,
                    FLOATS_PER_VERT * Float.BYTES,
                    2L * Float.BYTES
            );

            glDrawArrays(
                    GL_TRIANGLES,
                    0,
                    vertices.length / FLOATS_PER_VERT
            );

        } finally {
            if (vao != 0) {
                glBindVertexArray(previousVao);
            }

            glBindBuffer(GL_ARRAY_BUFFER, previousBuffer);

            glBindTexture(GL_TEXTURE_2D, previousTexture);
            glActiveTexture(previousActive);

            glUseProgram(previousProgram);

            glBlendFuncSeparate(
                    previousBlendSrcRgb,
                    previousBlendDstRgb,
                    previousBlendSrcAlpha,
                    previousBlendDstAlpha
            );

            if (depthEnabled) {
                glEnable(GL_DEPTH_TEST);
            } else {
                glDisable(GL_DEPTH_TEST);
            }

            if (blendEnabled) {
                glEnable(GL_BLEND);
            } else {
                glDisable(GL_BLEND);
            }
        }
    }

    private Glyph findOrLoadGlyph(int codepoint) {
        Glyph glyph = glyphs.get(codepoint);

        if (glyph != null) {
            return glyph;
        }

        glyph = loadGlyph(codepoint);

        if (glyph != null) {
            return glyph;
        }

        if (codepoint != FALLBACK_CODEPOINT) {
            return findOrLoadGlyph(FALLBACK_CODEPOINT);
        }

        return null;
    }

    private Glyph loadGlyph(int codepoint) {
        String character = new String(
                Character.toChars(codepoint)
        );

        BufferedImage temporary = new BufferedImage(
                1,
                1,
                BufferedImage.TYPE_INT_ARGB
        );

        Graphics2D graphics = temporary.createGraphics();

        int charWidth;

        try {
            configureGraphics(graphics);
            graphics.setFont(awtFont);

            FontMetrics metrics = graphics.getFontMetrics();

            charWidth = metrics.stringWidth(character);

            if (charWidth <= 0) {
                charWidth = Math.max(1, pixelSize / 2);
            }

        } finally {
            graphics.dispose();
        }

        int renderWidth = charWidth + 2;
        int renderHeight = fontMetrics.getHeight() + 2;

        if (renderWidth > atlasWidth) {
            throw new IllegalStateException(
                    "Glyph exceeds font atlas width: " + codepoint
            );
        }

        if (atlasX + renderWidth + ATLAS_PADDING > atlasWidth) {
            atlasX = ATLAS_PADDING;
            atlasY += atlasRowHeight + ATLAS_PADDING;
            atlasRowHeight = 0;
        }

        ensureAtlasSpace(renderHeight);

        BufferedImage glyphImage = new BufferedImage(
                renderWidth,
                renderHeight,
                BufferedImage.TYPE_INT_ARGB
        );

        Graphics2D glyphGraphics = glyphImage.createGraphics();

        try {
            configureGraphics(glyphGraphics);
            glyphGraphics.setFont(awtFont);
            glyphGraphics.setColor(Color.WHITE);

            glyphGraphics.drawString(
                    character,
                    1,
                    fontMetrics.getAscent() + 1
            );

        } finally {
            glyphGraphics.dispose();
        }

        int x = atlasX;
        int y = atlasY;

        Graphics2D atlasGraphics = atlasImage.createGraphics();

        try {
            atlasGraphics.drawImage(
                    glyphImage,
                    x,
                    y,
                    null
            );
        } finally {
            atlasGraphics.dispose();
        }

        Glyph glyph = new Glyph(
                charWidth,
                0,
                fontMetrics.getAscent(),
                renderWidth,
                renderHeight,
                x,
                y
        );

        glyphs.put(codepoint, glyph);

        atlasX += renderWidth + ATLAS_PADDING;
        atlasRowHeight = Math.max(
                atlasRowHeight,
                renderHeight
        );

        uploadAtlasRegion(
                x,
                y,
                renderWidth,
                renderHeight
        );

        return glyph;
    }

    private void ensureAtlasSpace(int requiredHeight) {
        while (atlasY + requiredHeight + ATLAS_PADDING > atlasHeight) {
            growAtlas();
        }
    }

    private void growAtlas() {
        int newHeight = atlasHeight * 2;

        BufferedImage expanded = new BufferedImage(
                atlasWidth,
                newHeight,
                BufferedImage.TYPE_INT_ARGB
        );

        Graphics2D graphics = expanded.createGraphics();

        try {
            graphics.drawImage(atlasImage, 0, 0, null);
        } finally {
            graphics.dispose();
        }

        atlasImage = expanded;
        atlasHeight = newHeight;

        uploadEntireAtlas();
    }

    private void uploadEntireAtlas() {
        int previousActive = glGetInteger(GL_ACTIVE_TEXTURE);

        glActiveTexture(GL_TEXTURE0);

        int previousTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
        int previousUnpack = glGetInteger(GL_UNPACK_ALIGNMENT);

        try {
            glBindTexture(GL_TEXTURE_2D, textureId);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);

            glTexImage2D(
                    GL_TEXTURE_2D,
                    0,
                    GL_RGBA8,
                    atlasWidth,
                    atlasHeight,
                    0,
                    GL_RGBA,
                    GL_UNSIGNED_BYTE,
                    (ByteBuffer) null
            );

            uploadPixels(
                    0,
                    0,
                    atlasWidth,
                    atlasHeight
            );

        } finally {
            glPixelStorei(GL_UNPACK_ALIGNMENT, previousUnpack);
            glBindTexture(GL_TEXTURE_2D, previousTexture);
            glActiveTexture(previousActive);
        }
    }

    private void uploadAtlasRegion(
            int x,
            int y,
            int width,
            int height
    ) {
        int previousActive = glGetInteger(GL_ACTIVE_TEXTURE);

        glActiveTexture(GL_TEXTURE0);

        int previousTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
        int previousUnpack = glGetInteger(GL_UNPACK_ALIGNMENT);

        try {
            glBindTexture(GL_TEXTURE_2D, textureId);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);

            uploadPixels(x, y, width, height);

        } finally {
            glPixelStorei(GL_UNPACK_ALIGNMENT, previousUnpack);
            glBindTexture(GL_TEXTURE_2D, previousTexture);
            glActiveTexture(previousActive);
        }
    }

    private void uploadPixels(
            int x,
            int y,
            int width,
            int height
    ) {
        int[] pixels = atlasImage.getRGB(
                x,
                y,
                width,
                height,
                null,
                0,
                width
        );

        {
            ByteBuffer buffer = BufferUtils.createByteBuffer(
                    width * height * 4
            );

            for (int pixel : pixels) {
                int alpha = (pixel >>> 24) & 0xFF;

                buffer.put((byte) 255);
                buffer.put((byte) 255);
                buffer.put((byte) 255);
                buffer.put((byte) alpha);
            }

            buffer.flip();

            glTexSubImage2D(
                    GL_TEXTURE_2D,
                    0,
                    x,
                    y,
                    width,
                    height,
                    GL_RGBA,
                    GL_UNSIGNED_BYTE,
                    buffer
            );
        }
    }

    private void ensureAlive() {
        if (destroyed) {
            throw new IllegalStateException(
                    "TextRenderer has already been destroyed"
            );
        }
    }

    public void destroy() {
        if (destroyed) {
            return;
        }

        if (shader != null) {
            shader.close();
            shader = null;
        }

        if (vbo != 0) {
            glDeleteBuffers(vbo);
            vbo = 0;
        }

        if (vao != 0) {
            glDeleteVertexArrays(vao);
            vao = 0;
        }

        if (textureId != 0) {
            glDeleteTextures(textureId);
            textureId = 0;
        }

        glyphs.clear();
        batch.clear();
        atlasImage = null;

        destroyed = true;
    }

    @Override
    public void close() {
        destroy();
    }
}
