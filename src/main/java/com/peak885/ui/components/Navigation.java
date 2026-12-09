package com.peak885.ui.components;

import com.peak885.ui.Rgba;
import com.peak885.ui.Theme;
import com.peak885.ui.Ui;

/**
 * Extracted UI components. Called through Ui facade methods so the public API stays stable.
 */
public final class Navigation {
    private final Ui ui;

    private final java.util.Map<String, Boolean> dropdowns = new java.util.HashMap<>();

    public Navigation(Ui ui) {
        this.ui = ui;
    }

    public Ui.TabsResult tabs(String id, float x, float y, float width, float height,
                              String[] labels, int selected) {
        return tabs(id, x, y, width, height, labels, selected,
                Theme.PRIMARY, Theme.ON_SURFACE, Theme.ON_SURFACE_VARIANT);
    }
    public Ui.TabsResult tabs(String id, float x, float y, float width, float height,
                              String[] labels, int selected,
                              Rgba indicatorColor, Rgba selectedLabel, Rgba unselectedLabel) {
        Ui.TabsResult result = new Ui.TabsResult();
        if (labels == null || labels.length == 0) {
            result.selected = 0;
            return result;
        }
        int n = labels.length;
        int sel = Math.floorMod(selected, n);
        float tabW = width / n;
        float indicatorH = 3f;

        ui.rect(x, y + height - 1f, width, 1f, Theme.OUTLINE_VARIANT.alpha(0.45f), 0f);

        int clicked = -1;
        for (int i = 0; i < n; i++) {
            float tx = x + i * tabW;
            String tabId = id + "#tab" + i;
            Ui.Interaction in = ui.interact(tabId, tx, y, tabW, height);
            float hover = ui.anim(tabId + "#hover", in.hovered ? 1f : 0f, 22f);

            if (hover > 0.01f || in.pressed) {
                float amount = 0.08f * hover + (in.pressed ? 0.05f : 0f);
                ui.rect(tx, y, tabW, height, Theme.ON_SURFACE.alpha(amount), 0f);
            }

            boolean isSel = (i == sel);
            Rgba labelColor = isSel
                    ? selectedLabel
                    : unselectedLabel.mix(selectedLabel, hover * 0.35f);
            ui.textCentered(Ui.Font.BODY, labels[i], tx + tabW * 0.5f, y + height * 0.5f, labelColor);

            if (in.clicked) {
                clicked = i;
            }
        }

        if (clicked >= 0 && clicked != sel) {
            sel = clicked;
            result.changed = true;
        }
        result.selected = sel;

        float targetX = x + sel * tabW;
        float targetW = tabW;
        float indX = ui.anim(id + "#indX", targetX, 18f);
        float indW = ui.anim(id + "#indW", targetW, 18f);
        // Slightly inset indicator for a cleaner look
        float inset = Math.min(12f, tabW * 0.12f);
        ui.rect(indX + inset, y + height - indicatorH, Math.max(0f, indW - 2f * inset), indicatorH,
                indicatorColor, indicatorH * 0.5f);

        result.indicatorX = indX;
        result.indicatorW = indW;
        return result;
    }
    public Ui.DropdownResult dropdown(String id, float x, float y, float w, float h,
                                      String[] options, int selected) {
        Ui.DropdownResult result = new Ui.DropdownResult();
        if (options == null || options.length == 0) {
            result.selected = 0;
            return result;
        }
        int sel = Math.max(0, Math.min(selected, options.length - 1));
        boolean expanded = this.dropdowns.getOrDefault(id, false);
        Ui.Interaction anchor = ui.interact(id + "#anchor", x, y, w, h);
        if (anchor.clicked) expanded = !expanded;
        if (ui.escapePressed && expanded) expanded = false;

        float menuY = y + h + 4f;
        float rowH = Math.max(40f, h);
        float menuH = rowH * options.length;
        if (menuY + menuH > ui.height && y >= menuH + 4f) menuY = y - menuH - 4f;
        if (expanded && ui.mousePressed && !ui.hit(x, y, w, h)
                && !ui.hit(x, menuY, w, menuH)) expanded = false;

        ui.surface(id + "#anchor", x, y, w, h, 10f,
                Theme.SURFACE_CONTAINER_HIGH, Theme.ON_SURFACE);
        ui.rect(x, y, w, h, Theme.SURFACE_CONTAINER_HIGH, 10f,
                1f, expanded ? Theme.PRIMARY : Theme.OUTLINE, 0f);
        ui.textLeft(Ui.Font.BODY, ui.fit(Ui.Font.BODY, options[sel], Math.max(0, (int) w - 48)),
                x + 14, y + h * 0.5f, Theme.ON_SURFACE);
        float cx = x + w - 20;
        float cy = y + h * 0.5f;
        ui.textCentered(Ui.Font.BODY, expanded ? "⌃" : "⌄", cx, cy, Theme.ON_SURFACE_VARIANT);

        if (expanded) {
            ui.setLayer(ui.layer() + 1);
            ui.elevatedShadow(x, menuY, w, menuH, 8f, 4f);
            ui.rect(x, menuY, w, menuH, Theme.SURFACE_CONTAINER, 8f,
                    1f, Theme.OUTLINE_VARIANT.alpha(0.65f), 0f);
            for (int i = 0; i < options.length; i++) {
                float oy = menuY + i * rowH;
                Ui.Interaction option = ui.interact(id + "#option" + i, x + 4, oy + 2, w - 8, rowH - 4);
                if (i == sel) ui.rect(x + 4, oy + 2, w - 8, rowH - 4, Theme.SECONDARY_CONTAINER, 6f);
                else if (option.hovered) ui.rect(x + 4, oy + 2, w - 8, rowH - 4,
                        Theme.ON_SURFACE.alpha(0.08f), 6f);
                ui.textLeft(Ui.Font.BODY, ui.fit(Ui.Font.BODY, options[i], Math.max(0, (int) w - 32)),
                        x + 16, oy + rowH * 0.5f,
                        i == sel ? Theme.ON_SECONDARY_CONTAINER : Theme.ON_SURFACE);
                if (option.clicked) {
                    sel = i;
                    result.changed = sel != selected;
                    expanded = false;
                }
            }
            ui.setLayer(ui.layer() - 1);
        }
        this.dropdowns.put(id, expanded);
        result.selected = sel;
        result.expanded = expanded;
        return result;
    }

    public Ui.TabsResult tabsAuto(String id, float x, float y, float maxWidth, float height,
                                  String[] labels, int selected) {
        Ui.TabsResult result = new Ui.TabsResult();
        if (labels == null || labels.length == 0) {
            result.selected = 0;
            return result;
        }
        int n = labels.length;
        int sel = Math.floorMod(selected, n);
        float hPad = 16f;
        float gap = 4f;

        float[] widths = new float[n];
        float total = 0f;
        for (int i = 0; i < n; i++) {
            widths[i] = ui.textWidth(Ui.Font.BODY, labels[i]) + 2f * hPad;
            total += widths[i];
            if (i > 0) total += gap;
        }
        float rowW = Math.min(maxWidth, total);

        ui.rect(x, y + height - 1f, rowW, 1f, Theme.OUTLINE_VARIANT.alpha(0.45f), 0f);

        float cursor = x;
        float[] lefts = new float[n];
        int clicked = -1;
        for (int i = 0; i < n; i++) {
            lefts[i] = cursor;
            float tw = widths[i];
            String tabId = id + "#tab" + i;
            Ui.Interaction in = ui.interact(tabId, cursor, y, tw, height);
            float hover = ui.anim(tabId + "#hover", in.hovered ? 1f : 0f, 22f);
            if (hover > 0.01f || in.pressed) {
                float amount = 0.08f * hover + (in.pressed ? 0.05f : 0f);
                ui.rect(cursor, y, tw, height, Theme.ON_SURFACE.alpha(amount), 8f);
            }
            boolean isSel = (i == sel);
            Rgba labelColor = isSel
                    ? Theme.PRIMARY
                    : Theme.ON_SURFACE_VARIANT.mix(Theme.PRIMARY, hover * 0.35f);
            ui.textCentered(Ui.Font.BODY, labels[i], cursor + tw * 0.5f, y + height * 0.5f, labelColor);
            if (in.clicked) {
                clicked = i;
            }
            cursor += tw + gap;
        }

        if (clicked >= 0 && clicked != sel) {
            sel = clicked;
            result.changed = true;
        }
        result.selected = sel;

        float targetX = lefts[sel];
        float targetW = widths[sel];
        float indX = ui.anim(id + "#indX", targetX, 18f);
        float indW = ui.anim(id + "#indW", targetW, 18f);
        float inset = 6f;
        ui.rect(indX + inset, y + height - 3f, Math.max(0f, indW - 2f * inset), 3f,
                Theme.PRIMARY, 1.5f);

        result.indicatorX = indX;
        result.indicatorW = indW;
        return result;
    }

    /**
     * Label-sized tab row like {@link #tabsAuto}, but with two additions aimed at tab counts
     * that don't fit the available width: tabs that overflow scroll horizontally (drag, wheel,
     * or the scrollbar rendered by {@code Ui.beginScroll}/{@code endScroll}), and an optional
     * per-tab close "x" affordance reported back via {@link Ui.TabsResult#closedIndex}.
     */
    public Ui.TabsResult scrollableTabs(String id, float x, float y, float width, float height,
                                        String[] labels, int selected, boolean closable) {
        Ui.TabsResult result = new Ui.TabsResult();
        if (labels == null || labels.length == 0) {
            result.selected = 0;
            return result;
        }
        int n = labels.length;
        int sel = Math.floorMod(selected, n);
        float hPad = 16f;
        float gap = 4f;
        float closeSize = 16f;
        float closeGap = 8f;
        float closeReserve = closable ? closeSize + closeGap : 0f;

        float[] widths = new float[n];
        float total = 0f;
        for (int i = 0; i < n; i++) {
            widths[i] = ui.textWidth(Ui.Font.BODY, labels[i]) + 2f * hPad + closeReserve;
            total += widths[i];
            if (i > 0) total += gap;
        }

        boolean scrolling = total > width;
        float contentW = Math.max(width, total);
        Ui.ScrollResult sr = scrolling
                ? ui.beginScroll(id + "#strip", x, y, width, height, contentW, height)
                : null;
        float baseX = x - (sr != null ? sr.offsetX : 0f);

        ui.rect(baseX, y + height - 1f, contentW, 1f, Theme.OUTLINE_VARIANT.alpha(0.45f), 0f);

        float cursor = baseX;
        float[] lefts = new float[n];
        int clicked = -1;
        int closedIndex = -1;
        for (int i = 0; i < n; i++) {
            lefts[i] = cursor;
            float tw = widths[i];
            String tabId = id + "#tab" + i;
            Ui.Interaction in = ui.interact(tabId, cursor, y, tw, height);
            float hover = ui.anim(tabId + "#hover", in.hovered ? 1f : 0f, 22f);
            if (hover > 0.01f || in.pressed) {
                float amount = 0.08f * hover + (in.pressed ? 0.05f : 0f);
                ui.rect(cursor, y, tw, height, Theme.ON_SURFACE.alpha(amount), 8f);
            }
            boolean isSel = (i == sel);
            Rgba labelColor = isSel
                    ? Theme.PRIMARY
                    : Theme.ON_SURFACE_VARIANT.mix(Theme.PRIMARY, hover * 0.35f);
            float labelMaxW = tw - 2f * hPad - closeReserve;
            String label = ui.fit(Ui.Font.BODY, labels[i], Math.max(0, (int) labelMaxW));
            float labelCx = cursor + hPad + labelMaxW * 0.5f;
            ui.textCentered(Ui.Font.BODY, label, labelCx, y + height * 0.5f, labelColor);

            if (closable) {
                float cx0 = cursor + tw - closeSize - closeGap * 0.5f;
                float cy0 = y + (height - closeSize) * 0.5f;
                String closeId = tabId + "#close";
                // Declared after the tab body's interact() above, so a click that lands on the
                // close glyph claims the press (and thus .clicked) instead of the tab underneath.
                Ui.Interaction closeIn = ui.interact(closeId, cx0, cy0, closeSize, closeSize);
                float closeHover = ui.anim(closeId + "#hover", closeIn.hovered ? 1f : 0f, 24f);
                if (closeHover > 0.01f) {
                    ui.rect(cx0, cy0, closeSize, closeSize,
                            Theme.ON_SURFACE.alpha(0.16f * closeHover), closeSize * 0.5f);
                }
                ui.textCentered(Ui.Font.LABEL, "\u00D7", cx0 + closeSize * 0.5f, cy0 + closeSize * 0.5f,
                        Theme.ON_SURFACE_VARIANT.mix(Theme.ON_SURFACE, closeHover));
                if (closeIn.clicked) {
                    closedIndex = i;
                }
            }

            if (in.clicked) {
                clicked = i;
            }
            cursor += tw + gap;
        }

        if (clicked >= 0 && clicked != sel) {
            sel = clicked;
            result.changed = true;
        }
        result.selected = sel;
        result.closedIndex = closedIndex;

        float targetX = lefts[sel];
        float targetW = widths[sel];
        float indX = ui.anim(id + "#indX", targetX, 18f);
        float indW = ui.anim(id + "#indW", targetW, 18f);
        float inset = 6f;
        ui.rect(indX + inset, y + height - 3f, Math.max(0f, indW - 2f * inset), 3f,
                Theme.PRIMARY, 1.5f);
        result.indicatorX = indX;
        result.indicatorW = indW;

        if (scrolling) {
            ui.endScroll();
        }
        return result;
    }

    /**
     * A vertical tab rail (Material "NavigationRail" style): fixed-width column, one row per
     * label, animated indicator bar on the leading edge of the selected row instead of an
     * underline.
     */
    public Ui.TabsResult verticalTabs(String id, float x, float y, float width, float rowHeight,
                                      String[] labels, int selected) {
        Ui.TabsResult result = new Ui.TabsResult();
        if (labels == null || labels.length == 0) {
            result.selected = 0;
            return result;
        }
        int n = labels.length;
        int sel = Math.floorMod(selected, n);
        float indicatorW = 3f;

        ui.rect(x + width - 1f, y, 1f, rowHeight * n, Theme.OUTLINE_VARIANT.alpha(0.45f), 0f);

        int clicked = -1;
        for (int i = 0; i < n; i++) {
            float ty = y + i * rowHeight;
            String tabId = id + "#tab" + i;
            Ui.Interaction in = ui.interact(tabId, x, ty, width, rowHeight);
            float hover = ui.anim(tabId + "#hover", in.hovered ? 1f : 0f, 22f);

            boolean isSel = (i == sel);
            if (isSel) {
                ui.rect(x, ty + 4f, width - 2f, rowHeight - 8f,
                        Theme.SECONDARY_CONTAINER, 10f);
            } else if (hover > 0.01f || in.pressed) {
                float amount = 0.08f * hover + (in.pressed ? 0.05f : 0f);
                ui.rect(x, ty + 4f, width - 2f, rowHeight - 8f,
                        Theme.ON_SURFACE.alpha(amount), 10f);
            }

            Rgba labelColor = isSel
                    ? Theme.ON_SECONDARY_CONTAINER
                    : Theme.ON_SURFACE_VARIANT.mix(Theme.ON_SURFACE, hover * 0.35f);
            String label = ui.fit(Ui.Font.BODY, labels[i], Math.max(0, (int) width - 20));
            ui.textCentered(Ui.Font.BODY, label, x + width * 0.5f, ty + rowHeight * 0.5f, labelColor);

            if (in.clicked) {
                clicked = i;
            }
        }

        if (clicked >= 0 && clicked != sel) {
            sel = clicked;
            result.changed = true;
        }
        result.selected = sel;

        float targetY = y + sel * rowHeight;
        float indY = ui.anim(id + "#indY", targetY, 18f);
        float inset = Math.min(10f, rowHeight * 0.18f);
        ui.rect(x, indY + inset, indicatorW, Math.max(0f, rowHeight - 2f * inset),
                Theme.PRIMARY, indicatorW * 0.5f);

        result.indicatorX = x;
        result.indicatorW = indicatorW;
        return result;
    }
}