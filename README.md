# Peak UI

A small **immediate-mode UI** toolkit for [LWJGL](https://www.lwjgl.org/) (OpenGL 2.1 / GLSL 1.20 and newer, including core profiles).

Extracted from a Compose Multiplatform–inspired experiment: rounded boxes with SDF + material ripples, AWT-backed text atlases, scissor clipping, hover/press interaction, and layered drawing — without pulling in a full retained UI framework.

You keep ownership of the window and the game/render loop. Peak UI only draws and reports interaction.

## Features

- **Immediate-mode API** — record boxes & text each frame, then `flush()`
- **Rounded rectangles** with anti-aliased SDF corners and Material-style press ripples
- **Text** via an AWT glyph atlas (embedded Roboto; optional custom TTF path)
- **Hit-testing / interaction** — hover, press, click keyed by string ids
- **Animation helpers** — exponential easing keyed by id (`Ui.anim`)
- **Custom animations** — `Tween`, `Spring`, `Easing`, `AnimationDriver` for user-coded motion
- **Compose-style components** — buttons, cards, glass, chips, tabs, text/search fields, switch, checkbox, slider, progress, segmented, FAB, list items, badge, tooltip
- **SVG icons** (via svgSalamander) with optional tint and rounded clip
- **Scissor clipping** stack
- **Layers** for draw order
- **Material 3 dark theme** colors included (`Theme`) — optional

## Requirements

- **Java 8+** (bytecode target 8; builds fine on newer JDKs)
- An existing OpenGL context. Works with **OpenGL 2.1 (GLSL 1.20)** and higher, including core profiles (3.2+ / GLSL 1.50 / 3.30).  
  The library automatically selects the highest supported GLSL version and uses VAOs when available. No fixed-function pipeline is required.
- Either **LWJGL 3** or **LWJGL 2** (see [Modules](#modules))

## Modules

| Module | Artifact | Window / GL binding |
|---|---|---|
| `peak-ui` | `com.peak885:peak-ui` | **LWJGL 3** (`org.lwjgl:lwjgl` + `lwjgl-opengl`) |
| `peak-ui-lwjgl2` | `com.peak885:peak-ui-lwjgl2` | **LWJGL 2** (`org.lwjgl.lwjgl:lwjgl` 2.9.x) |

Both modules expose the same `com.peak885.ui.*` API. Pick the one that matches your windowing stack.

Versions (project, LWJGL, JOML, …) live in `gradle.properties` so they are not hardcoded in multiple places.

### LWJGL 3 dependency

```gradle
implementation 'com.peak885:peak-ui:0.1.7'

// You must also pull LWJGL natives for your platform, e.g.:
def lwjglVersion = '3.3.4'
def lwjglNatives = 'natives-windows' // or natives-linux, natives-macos, …
runtimeOnly "org.lwjgl:lwjgl:$lwjglVersion:$lwjglNatives"
runtimeOnly "org.lwjgl:lwjgl-opengl:$lwjglVersion:$lwjglNatives"
// If you create the window with GLFW:
runtimeOnly "org.lwjgl:lwjgl-glfw:$lwjglVersion:$lwjglNatives"
```

### LWJGL 2 dependency

```gradle
implementation 'com.peak885:peak-ui-lwjgl2:0.1.7'

// Natives (pick your OS)
runtimeOnly 'org.lwjgl.lwjgl:lwjgl-platform:2.9.3:natives-windows'
// runtimeOnly 'org.lwjgl.lwjgl:lwjgl-platform:2.9.3:natives-linux'
// runtimeOnly 'org.lwjgl.lwjgl:lwjgl-platform:2.9.3:natives-osx'
```

Or copy the appropriate module’s `src/` tree into your project.

### Examples

```bash
# LWJGL 2 (Display + Mouse + Keyboard)
./gradlew :examples-lwjgl2:run
```

Source: `examples/MinimalEmbedLwjgl2.java`

A richer LWJGL 3 / GLFW sample lives at `examples/MinimalEmbed.java` (wire it into your own run configuration with LWJGL 3 natives).

## Quick embed (LWJGL 3 / GLFW)

```java
// Once, after GL.createCapabilities():
Ui ui = new Ui(framebufferWidth, framebufferHeight);

// Each frame in your loop:
ui.beginFrame(fbWidth, fbHeight, mouseX, mouseY, glfwGetTime());

// Feed input (from GLFW callbacks or polling):
// ui.mouseDown / mousePressed / mouseReleased
// ui.scrollY, ui.typed, ui.backspaces, ui.escapePressed

// Build UI:
ui.rect(0, 0, ui.width, ui.height, Theme.SURFACE, 0);
Ui.Interaction btn = ui.surface("my-btn", 40, 40, 160, 40, 12,
        Theme.PRIMARY_CONTAINER, Theme.ON_SURFACE);
ui.textCentered(Ui.Font.BODY, "Click me", 40 + 80, 40 + 20, Theme.ON_PRIMARY_CONTAINER);
if (btn.clicked) {
    // handle click
}

ui.flush();
ui.endFrame();

// Optional cursor:
int kind = ui.cursorKind(); // Ui.CURSOR_ARROW / HAND / IBEAM
```

### Input wiring (typical GLFW)

```java
glfwSetMouseButtonCallback(window, (w, button, action, mods) -> {
    if (button != GLFW_MOUSE_BUTTON_1) return;
    if (action == GLFW_PRESS) {
        ui.mouseDown = true;
        ui.mousePressed = true;
    } else if (action == GLFW_RELEASE) {
        ui.mouseDown = false;
        ui.mouseReleased = true;
    }
});
glfwSetScrollCallback(window, (w, x, y) -> ui.scrollY += (float) y);
glfwSetCharCallback(window, (w, cp) -> {
    if (cp >= 32 && cp <= 126) ui.typed.appendCodePoint(cp);
});
glfwSetKeyCallback(window, (w, key, sc, action, mods) -> {
    if (key == GLFW_KEY_BACKSPACE && (action == GLFW_PRESS || action == GLFW_REPEAT))
        ui.backspaces++;
    else if (key == GLFW_KEY_ESCAPE && action == GLFW_PRESS)
        ui.escapePressed = true;
});
```

Mouse position must be in **framebuffer pixels** (scale by `fbSize / windowSize` on HiDPI).

### Input wiring (LWJGL 2)

See `MinimalEmbedLwjgl2` for a full loop. Essentials:

```java
// Mouse Y is bottom-left in LWJGL 2 — convert to top-left for Peak UI
float mouseX = Mouse.getX();
float mouseY = Display.getHeight() - 1 - Mouse.getY();

while (Mouse.next()) {
    if (Mouse.getEventButton() == 0) {
        if (Mouse.getEventButtonState()) {
            ui.mouseDown = true;
            ui.mousePressed = true;
        } else {
            ui.mouseDown = false;
            ui.mouseReleased = true;
        }
    }
}
int wheel = Mouse.getDWheel();
if (wheel != 0) ui.scrollY += wheel > 0 ? 1f : -1f;

while (Keyboard.next()) {
    if (Keyboard.getEventKeyState()) {
        char ch = Keyboard.getEventCharacter();
        if (ch >= 32 && ch < 127) ui.typed.append(ch);
        if (Keyboard.getEventKey() == Keyboard.KEY_BACK) ui.backspaces++;
        if (Keyboard.getEventKey() == Keyboard.KEY_ESCAPE) ui.escapePressed = true;
    }
}
```

## Core API surface

| Class / method | Role |
|---|---|
| `Ui` | Frame lifecycle, input state, drawing commands, interaction |
| `Ui.beginFrame / flush / endFrame` | Per-frame contract |
| `Ui.rect / outlined / shadow / surface` | Boxes |
| `Ui.text / textLeft / textCentered / fit` | Text |
| `Ui.interact / hit / pushClip / popClip / setLayer / anim` | Interaction & layout helpers |
| `Ui.filledButton / tonalButton / outlinedButton / textButton` | Buttons |
| `Ui.card / outlinedCard / glass / glassSurface / chip / divider` | Surfaces |
| `Ui.tabs / tabsAuto / scrollableTabs / verticalTabs` | Tab rows and rails |
| `Ui.textField / searchField` | Editable text / search (focus, caret, clear) |
| `Ui.toggle / checkbox / slider / segmented` | Switch, checkbox, slider, segmented control |
| `Ui.dropdown` | Exposed dropdown field with anchored options menu |
| `Ui.progressBar / progressIndeterminate` | Determinate & looping progress |
| `Ui.fab / iconButton / listItem / badge / tooltip` | FAB, icon btn, list row, badge, tooltip |
| `Ui.statusPill / accentRail / glowOrb` | Custom Peak UI flourishes |
| `Ui.proximityPrompt` | Game-style floating `[E] Action` prompts with fade/scale |
| `Ui.custom` / `Ui.CustomDraw` / `Ui.DrawContext` | Plug-in your own components & renderers without forking |
| `Box` | Mutable rounded rect + ripple state |
| `Rgba` | Immutable 0..1 color (`hex`, `mix`, `alpha`) |
| `Theme` | Material 3 dark palette |
| `BoxRenderer` / `TextRenderer` / `ImageRenderer` | Low-level draw (used internally; also available via DrawContext) |
| `animation.Easing` | Functional curves + CSS/Material presets (`cubicBezier`, …) |
| `animation.Tween` | Duration-based from→to animation |
| `animation.Spring` | Physics spring toward a target |
| `animation.Animation` | Interface for custom drivers |
| `animation.AnimationDriver` | Id-keyed registry; call `update(dt)` each frame |

### Custom components & renderers (no library fork)

Most “components” are just methods that call `rect` / `text` / `surface`. You can do the same in your game project without touching Peak UI:

```java
// In your codebase — not inside peak-ui
void myFancyCard(Ui ui, float x, float y, float w, float h, String title) {
    ui.card(x, y, w, h, 16f, 6f, Theme.SURFACE_CONTAINER);
    ui.text(Ui.Font.TITLE, title, x + 20, y + 36, Theme.ON_SURFACE);
}
```

When you need **raw OpenGL** (custom shaders, icon atlases, mesh overlays, post-FX):

```java
ui.setLayer(20); // draw on top of standard widgets
ui.custom(ctx -> {
    // Scissor already applied. Box/text for this layer are already flushed.
    // Bind your own shader / VAO and draw.
    myIconAtlas.draw(iconId, screenX, screenY);
    // Or use Peak text without re-batching:
    ctx.drawText(Ui.Font.LABEL, "HP", 40, 40, Theme.ON_SURFACE);
});
```

`CustomDraw` runs per layer after boxes and text, so your GL state is not fighting the built-in batchers. `DrawContext` exposes `boxRenderer()`, `drawText`, sizes, and the active clip.

### Proximity prompts (game interaction)

For “Press E to open” style prompts near world objects:

```java
// Each frame, after projecting the interactable to screen space:
float dist = player.distanceTo(door);
float visibility = dist < 3.5f ? 1f - (dist / 3.5f) : 0f; // or hard gate + fade

// screenX/Y = worldToScreen(door.pos) in framebuffer pixels
Ui.Interaction prompt = ui.proximityPrompt(
        "door-" + door.id,
        screenX, screenY - 40,   // float slightly above the object
        "E", "Open door",
        visibility);

if (prompt.clicked || (visibility > 0.5f && keyEPressed)) {
    door.open();
}
```

The prompt is a glass pill with a primary-colored key badge, soft shadow, gentle bob, and smooth fade/scale driven by `Ui.anim`. Call it only when the object is relevant; `visibility` of 0 fades it out cleanly.

### Tabs

```java
int selected = 0;
// each frame:
Ui.TabsResult r = ui.tabs("main", 32, 100, 400, 40,
        new String[]{"Home", "Profile", "Settings"}, selected);
selected = r.selected;
if (r.changed) {
    // switch content panel
}
// r.indicatorX / r.indicatorW track the animated underline
```

`tabsAuto` sizes each tab to its label width instead of splitting the row equally.

### Custom animations

```java
AnimationDriver anims = new AnimationDriver();

// Start a tween once
anims.put("fade", Tween.of(0f, 1f, 0.4f, Easing.EASE_OUT_CUBIC));
// Or a spring that you retarget every frame
Spring x = (Spring) anims.computeIfAbsent("posX", () -> Spring.snappy(0f, 0f));
x.target(desiredX);

anims.update(ui.dt);
float alpha = anims.value("fade", 1f);
float pos = x.value();
```

Implement `Animation` yourself for one-off curves, or pass a lambda `Easing`.

### Text fields & search

Feed keyboard input through `ui.typed` / `ui.backspaces` (see input wiring above). Keep the string in your state:

```java
String query = "";
Ui.TextFieldResult r = ui.searchField("search", 32, 80, 280, 40, query, "Search…");
query = r.text;          // always write back
if (r.changed) { /* filter list */ }
if (r.submitted) { /* Enter */ }
// Escape blurs; click outside blurs; clear (×) on search fields
```

`textField` is the same contract without the magnifier / clear chrome. Focus is tracked via `ui.focusedId()` / `ui.clearFocus()`.

### Toggles, slider, progress, segmented

```java
enabled = ui.toggle("sw", x, y, 28, enabled);
checked = ui.checkbox("cb", x, y, 22, checked);
volume  = ui.slider("vol", x, y, 200, 28, volume, 0f, 1f);
ui.progressBar(x, y, 200, 8, 0.42f);
ui.progressIndeterminate("load", x, y, 200, 6);
mode = ui.segmented("mode", x, y, 240, 36, new String[]{"A","B","C"}, mode);
```

### Dropdown

```java
String[] choices = {"System", "Light", "Dark"};
int selectedTheme = 0;
// each frame:
Ui.DropdownResult result = ui.dropdown("theme", 32, 80, 240, 48, choices, selectedTheme);
selectedTheme = result.selected;
if (result.changed) { /* apply the selected theme */ }
```

The menu opens below its field (or above when it would run off the bottom), closes on an outside click or Escape, and reports changes through `DropdownResult`.

## Coordinate system

Origin is **top-left**, Y increases **downward**, units are **framebuffer pixels**. Same convention as most 2D UI toolkits.

## Build

```bash
./gradlew :peak-ui:build
./gradlew :peak-ui-lwjgl2:build
./gradlew :examples-lwjgl2:run
```

Java toolchain is not required: the build sets `sourceCompatibility` / `targetCompatibility` / `options.release` to **8**.

## Licensing

Peak UI's original source code is licensed under **PGCL-1.0**. See the [`LICENSE`](LICENSE.txt) file for details.

Peak UI also includes the Roboto font, which is distributed under the **SIL Open Font License 1.1 (OFL)**.

For third-party licensing details, copyright information, and license links, see [`THIRD-PARTY-LICENSES.md`](THIRD-PARTY-LICENSES.md). The original font license is also included in [`OFL.txt`](OFL.txt).
