package examples;

import com.peak885.ui.Theme;
import com.peak885.ui.Ui;
import com.peak885.ui.animation.AnimationDriver;
import org.lwjgl.LWJGLException;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;
import org.lwjgl.opengl.PixelFormat;

import static org.lwjgl.opengl.GL11.*;

/**
 * Minimal Peak UI embed using <b>LWJGL 2</b> ({@link Display} + classic input).
 * <p>
 * Run from the repo root:
 * <pre>
 *   ./gradlew :examples-lwjgl2:run
 * </pre>
 * Targets Java 8 and the classic LWJGL 2.9.x jars + natives.
 */
public final class MinimalEmbedLwjgl2 {

    private static final int WIDTH = 1280;
    private static final int HEIGHT = 720;
    private static final String TITLE = "Peak UI — LWJGL 2 example";

    private final Ui ui = new Ui(WIDTH, HEIGHT);
    private final AnimationDriver anims = new AnimationDriver();

    private boolean chipOn;
    private int selectedTab;
    private String searchQuery = "";
    private float volume = 0.65f;
    private boolean darkMode = true;

    public static void main(String[] args) {
        new MinimalEmbedLwjgl2().run();
    }

    private void run() {
        try {
            Display.setDisplayMode(new DisplayMode(WIDTH, HEIGHT));
            Display.setTitle(TITLE);
            Display.setResizable(true);
            Display.setVSyncEnabled(true);
            // Prefer a multisampled context when the driver allows it;
            // Peak UI also works on pure GL 2.1 / GLSL 1.20.
            Display.create(new PixelFormat().withDepthBits(24).withSamples(4));
        } catch (LWJGLException e) {
            try {
                Display.create();
            } catch (LWJGLException e2) {
                throw new RuntimeException("Failed to create LWJGL 2 Display", e2);
            }
        }

        glClearColor(0.08f, 0.09f, 0.11f, 1f);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);

        long startNanos = System.nanoTime();

        try {
            while (!Display.isCloseRequested()) {
                if (Display.wasResized()) {
                    int w = Math.max(1, Display.getWidth());
                    int h = Math.max(1, Display.getHeight());
                    glViewport(0, 0, w, h);
                }

                pollInput();

                int fbW = Display.getWidth();
                int fbH = Display.getHeight();
                // LWJGL 2 Mouse coords: origin bottom-left → convert to top-left for Peak UI
                float mouseX = Mouse.getX();
                float mouseY = fbH - 1 - Mouse.getY();
                double timeSeconds = (System.nanoTime() - startNanos) / 1_000_000_000.0;

                glClear(GL_COLOR_BUFFER_BIT);

                frame(fbW, fbH, mouseX, mouseY, timeSeconds);

                Display.update();
                Display.sync(60);
            }
        } finally {
            ui.close();
            Display.destroy();
        }
    }

    private void pollInput() {
        while (Mouse.next()) {
            int button = Mouse.getEventButton();
            boolean pressed = Mouse.getEventButtonState();
            if (button == 0) { // left
                if (pressed) {
                    ui.mouseDown = true;
                    ui.mousePressed = true;
                } else {
                    ui.mouseDown = false;
                    ui.mouseReleased = true;
                }
            } else if (button == 1) { // right
                if (pressed) {
                    ui.rightMouseDown = true;
                    ui.rightMousePressed = true;
                } else {
                    ui.rightMouseDown = false;
                    ui.rightMouseReleased = true;
                }
            }
        }

        int wheel = Mouse.getDWheel();
        if (wheel != 0) {
            ui.scrollY += wheel > 0 ? 1f : -1f;
        }

        while (Keyboard.next()) {
            boolean down = Keyboard.getEventKeyState();
            int key = Keyboard.getEventKey();
            char ch = Keyboard.getEventCharacter();

            if (down && ch >= 32 && ch < 127) {
                ui.typed.append(ch);
            }

            if (key == Keyboard.KEY_BACK && down) {
                ui.backspaces++;
            } else if (key == Keyboard.KEY_ESCAPE && down) {
                ui.escapePressed = true;
            } else if (key == Keyboard.KEY_TAB && down) {
                ui.tabPressed = true;
            } else if (key == Keyboard.KEY_RETURN && down) {
                ui.enterPressed = true;
            } else if (key == Keyboard.KEY_LSHIFT || key == Keyboard.KEY_RSHIFT) {
                ui.shiftDown = down;
            }
        }
    }

    private void frame(int fbW, int fbH, float mouseX, float mouseY, double timeSeconds) {
        ui.beginFrame(fbW, fbH, mouseX, mouseY, timeSeconds);

        ui.rect(0, 0, ui.width, ui.height, Theme.SURFACE, 0f);

        ui.rect(200, 50, 260, 190, Theme.PRIMARY_CONTAINER.alpha(0.55f), 48f, 0f, null, 30f);
        ui.rect(500, 140, 220, 160, Theme.accent(2).alpha(0.42f), 40f, 0f, null, 26f);

        ui.text(Ui.Font.HEADLINE, "Peak UI · LWJGL 2", 32, 44, Theme.ON_SURFACE);
        ui.text(Ui.Font.BODY, "Java 8 · Display API · same immediate-mode components",
                32, 72, Theme.ON_SURFACE_VARIANT);

        float by = 120;
        float bh = 40;
        float gap = 12;
        float bw = 140;
        float x = 32;

        Ui.Interaction filled = ui.filledButton("btn-filled", x, by, bw, bh, 20f);
        ui.textCentered(Ui.Font.BODY, "Filled", x + bw * 0.5f, by + bh * 0.5f, Theme.ON_PRIMARY);
        x += bw + gap;

        Ui.Interaction tonal = ui.tonalButton("btn-tonal", x, by, bw, bh, 20f);
        ui.textCentered(Ui.Font.BODY, "Tonal", x + bw * 0.5f, by + bh * 0.5f, Theme.ON_SECONDARY_CONTAINER);
        x += bw + gap;

        Ui.Interaction outlined = ui.outlinedButton("btn-out", x, by, bw, bh, 20f);
        ui.textCentered(Ui.Font.BODY, "Outlined", x + bw * 0.5f, by + bh * 0.5f, Theme.PRIMARY);

        if (filled.clicked || tonal.clicked || outlined.clicked) {
            chipOn = !chipOn;
        }

        float cardX = 32, cardY = 190, cardW = 420, cardH = 300;
        ui.card(cardX, cardY, cardW, cardH, 20f, 6f, Theme.SURFACE_CONTAINER);

        ui.text(Ui.Font.TITLE, "Controls", cardX + 20, cardY + 28, Theme.ON_SURFACE);

        String[] tabs = {"Home", "Mods", "Settings"};
        Ui.TabsResult tabResult = ui.tabs("demo-tabs", cardX + 20, cardY + 56, cardW - 40, 36, tabs, selectedTab);
        selectedTab = tabResult.selected;

        float cy = cardY + 110;
        ui.text(Ui.Font.BODY, "Search", cardX + 20, cy, Theme.ON_SURFACE_VARIANT);
        Ui.TextFieldResult search = ui.searchField("search", cardX + 20, cy + 22, cardW - 40, 36,
                searchQuery, "Filter…");
        searchQuery = search.text;

        cy += 80;
        darkMode = ui.toggle("dark", cardX + 20, cy, 28f, darkMode);
        ui.text(Ui.Font.BODY, "Dark mode", cardX + 64, cy + 6, Theme.ON_SURFACE);

        cy += 48;
        volume = ui.slider("vol", cardX + 20, cy, cardW - 40, 24, volume, 0f, 1f);
        ui.text(Ui.Font.LABEL, String.format("Volume  %.0f%%", volume * 100f),
                cardX + 20, cy + 28, Theme.ON_SURFACE_VARIANT);

        // Chip (fixed size; label drawn on top)
        float chipX = 480, chipY = 200, chipW = 96, chipH = 32;
        ui.chip("status-chip", chipX, chipY, chipW, chipH, chipOn);
        ui.textCentered(Ui.Font.LABEL, chipOn ? "Active" : "Idle",
                chipX + chipW * 0.5f, chipY + chipH * 0.5f,
                chipOn ? Theme.ON_PRIMARY_CONTAINER : Theme.ON_SURFACE_VARIANT);

        ui.text(Ui.Font.BODY,
                "Mouse: " + (int) mouseX + ", " + (int) mouseY
                        + "   ·   tab " + selectedTab
                        + (searchQuery.isEmpty() ? "" : "   ·   q=\"" + searchQuery + "\""),
                32, ui.height - 36, Theme.ON_SURFACE_VARIANT);

        anims.update(1f / 60f);
        ui.flush();
        ui.endFrame();
    }
}
