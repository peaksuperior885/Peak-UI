package com.peak885.ui.components;

import com.kitfox.svg.SVGDiagram;
import com.kitfox.svg.SVGException;
import com.kitfox.svg.SVGUniverse;
import com.peak885.ui.Rgba;
import com.peak885.ui.Ui;
import com.peak885.ui.rendering.ImageRenderer;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;

/**
 * SVG loading and rendering, backed by SVG Salamander
 * ({@code io.github.blackears:svg-salamander}).
 *
 * <p>Vector content is rasterized to a GL texture lazily and re-rasterized only when the
 * requested draw size changes meaningfully, so drawing the same icon at a stable size every
 * frame costs a single quad draw, not a re-render of the SVG. Called through {@code Ui} facade
 * methods ({@code ui.loadSvg*}, {@code ui.svg}) so the public API stays on {@link Ui}.</p>
 */
public final class Svg {
    private static final Rgba WHITE = new Rgba(1f, 1f, 1f, 1f);
    /** Rasterize at this multiple of the requested on-screen size for crisper edges. */
    private static final float OVERSAMPLE = 2f;
    private static final int MAX_TEXTURE_DIMENSION = 2048;

    private final Ui ui;
    private final SVGUniverse universe = new SVGUniverse();
    private final Map<String, SVGDiagram> diagrams = new HashMap<>();
    private final Map<String, Texture> textures = new HashMap<>();
    private ImageRenderer renderer;

    private static final class Texture {
        int id;
        int pxW, pxH;
    }

    public Svg(Ui ui) {
        this.ui = ui;
    }

    /** Loads an SVG from the classpath (e.g. a resource bundled in your jar). */
    public void loadFromClasspath(String id, String resourcePath) {
        try (InputStream in = Svg.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                throw new IllegalArgumentException("SVG resource not found: " + resourcePath);
            }
            load(id, in);
        } catch (IOException e) {
            throw new RuntimeException("Failed to load SVG from classpath: " + resourcePath, e);
        }
    }

    /** Loads an SVG from a file on disk. */
    public void loadFromFile(String id, File file) {
        try (InputStream in = new FileInputStream(file)) {
            load(id, in);
        } catch (IOException e) {
            throw new RuntimeException("Failed to load SVG from file: " + file, e);
        }
    }

    /** Loads an SVG from a URL (http(s), jar:, file:, …). */
    public void loadFromUrl(String id, URL url) {
        try (InputStream in = url.openStream()) {
            load(id, in);
        } catch (IOException e) {
            throw new RuntimeException("Failed to load SVG from url: " + url, e);
        }
    }

    private void load(String id, InputStream in) throws IOException {
        URI svgUri = universe.loadSVG(in, "unique-svg-name");
        SVGDiagram diagram = universe.getDiagram(svgUri);
        if (diagram == null) {
            throw new IllegalStateException("Could not parse SVG for id '" + id + "'");
        }
        diagram.setIgnoringClipHeuristic(true);
        diagrams.put(id, diagram);
        Texture old = textures.remove(id);
        if (old != null) {
            ImageRenderer.deleteTexture(old.id);
        }
    }

    public boolean isLoaded(String id) {
        return diagrams.containsKey(id);
    }

    /** Intrinsic width/height ratio of the loaded SVG (1 if unknown), for sizing a draw rect. */
    public float aspectRatio(String id) {
        SVGDiagram d = diagrams.get(id);
        if (d == null) return 1f;
        float w = d.getWidth();
        float h = d.getHeight();
        return (w > 0f && h > 0f) ? w / h : 1f;
    }

    /** Draws a previously loaded SVG untinted (its own fill/stroke colors), no corner clip. */
    public void draw(String id, float x, float y, float w, float h) {
        draw(id, x, y, w, h, WHITE, 0f);
    }

    /**
     * Draws a previously loaded SVG.
     *
     * @param tint         multiplies the rasterized pixels; pass white/{@code null} for a
     *                     pass-through (use for full-color icons). Pass a flat theme color to
     *                     tint a monochrome icon.
     * @param cornerRadius rounds + clips the drawn rect's corners (0 = no clip).
     */
    public void draw(String id, float x, float y, float w, float h, Rgba tint, float cornerRadius) {
        SVGDiagram diagram = diagrams.get(id);
        if (diagram == null || w <= 0f || h <= 0f) return;

        int pxW = clampDimension(Math.round(w * OVERSAMPLE));
        int pxH = clampDimension(Math.round(h * OVERSAMPLE));

        Texture tex = textures.get(id);
        if (tex == null || tex.pxW != pxW || tex.pxH != pxH) {
            Texture fresh = rasterize(diagram, pxW, pxH);
            if (fresh == null) return;
            Texture previous = textures.put(id, fresh);
            if (previous != null) {
                ImageRenderer.deleteTexture(previous.id);
            }
            tex = fresh;
        }

        final int textureId = tex.id;
        final Rgba t = tint == null ? WHITE : tint;
        final float fx = x, fy = y, fw = w, fh = h, fRadius = cornerRadius;
        ui.custom(ctx -> {
            ImageRenderer r = renderer();
            r.begin(ui.width, ui.height);
            try {
                r.drawImage(fx, fy, fw, fh, textureId, t.r, t.g, t.b, t.a, fRadius);
            } finally {
                r.end();
            }
        });
    }

    /** Frees the GL texture and forgets the loaded document for this id. */
    public void unload(String id) {
        diagrams.remove(id);
        Texture tex = textures.remove(id);
        if (tex != null) {
            ImageRenderer.deleteTexture(tex.id);
        }
    }

    public void dispose() {
        for (Texture tex : textures.values()) {
            ImageRenderer.deleteTexture(tex.id);
        }
        textures.clear();
        diagrams.clear();
        if (renderer != null) {
            renderer.close();
            renderer = null;
        }
    }

    private ImageRenderer renderer() {
        if (renderer == null) {
            renderer = new ImageRenderer();
        }
        return renderer;
    }

    private static Texture rasterize(SVGDiagram diagram, int pxW, int pxH) {
        BufferedImage image = new BufferedImage(pxW, pxH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

            float dw = diagram.getWidth() > 0f ? diagram.getWidth() : pxW;
            float dh = diagram.getHeight() > 0f ? diagram.getHeight() : pxH;
            g.scale(pxW / dw, pxH / dh);
            diagram.render(g);
        } catch (SVGException e) {
            System.err.println("[peak-ui] Failed to rasterize SVG: " + e.getMessage());
            return null;
        } finally {
            g.dispose();
        }

        Texture tex = new Texture();
        tex.id = ImageRenderer.uploadTexture(image);
        tex.pxW = pxW;
        tex.pxH = pxH;
        return tex;
    }

    private static int clampDimension(int v) {
        return Math.max(1, Math.min(MAX_TEXTURE_DIMENSION, v));
    }
}