package panamatsu.pianorollhighlight;

import bitwig.obf.biQ; // a note editor
import bitwig.obf.dpl; // a window's mouse and key event dispatcher
import bitwig.obf.duG; // a window
import bitwig.obf.dve; // the base of all widgets
import bitwig.obf.eoY; // a mouse button pressed, as the window gets it
import bitwig.obf.eoZ; // a mouse button released, as the window gets it
import bitwig.obf.iok; // a colour
import bml.api.Arg;
import bml.api.Bml;
import bml.api.At;
import bml.api.Hook;
import bml.api.This;
import com.bitwig.base.geom.BZG; // a place in a window, in pixels
import com.bitwig.base.geom.DlD; // a rectangle of longs
import com.bitwig.flt.widget.core.timeline.Abw; // timeline helpers: key <-> y, pixel rounding
import com.bitwig.flt.widget.core.timeline.kig; // the piano roll's note grid
import com.bitwig.flt.widget.core.timeline.uJ2; // the piano roll's keyboard
import com.bitwig.graphics.SYo; // the canvas
import com.bitwig.graphics.FontExtents; // a font's height and ascent
import com.bitwig.graphics.Hpk; // a font
import com.bitwig.graphics.TextExtents; // a text's measured size

import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The key row under the mouse in a note grid is tinted, its key on the editor's keyboard lit, and the row's note
 * name drawn beside the cursor. Everything runs on Bitwig's UI thread: the window's mouse-move handler, then paints.
 */
public final class PianoRollCursorHighlight {
    /** How much of the theme's accent tints the row under the mouse. */
    private static final float ROW_STRENGTH = 0.16f;
    /** How much of the theme's accent covers the lit key. */
    private static final float KEY_STRENGTH = 0.55f;
    private static final iok LABEL_SHADOW = new iok(0.0f, 0.0f, 0.0f, 0.8f);
    private static final iok LABEL_TEXT = new iok(0.92f, 0.92f, 0.92f, 1.0f);
    private static final String[] NAMES = {"C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"};

    static final Bml.Mod MOD = Bml.mod("piano-roll-cursor-highlight");
    private static final bml.api.Settings STORE = MOD.settings();

    /** Settings > Patchbay: the row tint with its lit key, and the note name beside the cursor. */
    /** Read once from the store, then kept here: paints read it on every frame. */
    private static volatile boolean rowOn = STORE.getBoolean("row", true);

    static boolean rowOn() {
        return rowOn;
    }

    static void setRowOn(boolean on) {
        rowOn = on;
        STORE.putBoolean("row", on);
        repaintAll();
    }

    /** Read once from the store, then kept here: paints read it on every frame. */
    private static volatile boolean boxOn = STORE.getBoolean("box", true);

    static boolean boxOn() {
        return boxOn;
    }

    static void setBoxOn(boolean on) {
        boxOn = on;
        STORE.putBoolean("box", on);
        repaintAll();
    }

    /** Read once from the store, then kept here: paints read it on every frame. */
    private static volatile boolean labelOn = STORE.getBoolean("label", true);

    static boolean labelOn() {
        return labelOn;
    }

    static void setLabelOn(boolean on) {
        labelOn = on;
        STORE.putBoolean("label", on);
        repaintAll();
    }

    private static void repaintAll() {
        try {
            for (kig g : new ArrayList<>(GRIDS)) {
                g.qlO();
            }
            for (uJ2 keyboard : new ArrayList<>(KEYBOARDS)) {
                keyboard.qlO();
            }
        } catch (Throwable t) {
            error("repaint", t);
        }
    }
    private static int errors;

    private static void error(String where, Throwable t) {
        if (errors++ < 10) {
            MOD.log(where + " failed", t);
        }
    }

    /** Grids painted so far, to find the one under the mouse by place when the widget hit isn't the grid itself. */
    private static final Set<kig> GRIDS = Collections.newSetFromMap(new WeakHashMap<>());

    /** Keyboards painted so far, to repaint them when the row under the mouse changes. */
    private static final Set<uJ2> KEYBOARDS = Collections.newSetFromMap(new WeakHashMap<>());

    /** The grid under the mouse, or null; the key and the mouse there, in the grid's own pixels. */
    private static kig grid;
    private static int key = -1;
    private static double mouseX;
    private static double mouseY;
    /** A note (or an expression point) is under the mouse: the label would cover what it names. */
    private static boolean overNote;
    /** A mouse button is held: drawing, spraying, moving or resizing notes. The label waits for its release. */
    private static boolean pressed;

    private PianoRollCursorHighlight() {
    }

    /**
     * Every mouse move in a window while no mouse interaction (drawing, moving, resizing) holds it, in window pixels.
     */
    @Hook(id = "mouse-move", target = dpl.class, method = "MRY(LduG;DD)V", at = At.ENTRY)
    public static void mouseMove(@Arg(0) duG window, @Arg(1) double x, @Arg(2) double y) {
        // No interaction holds the mouse, so whatever the press started is over. A note drag can end without a
        // release reaching the window (the drag swallows it), which used to leave the label hidden for good.
        if (pressed) {
            pressed = false;
        }
        try {
            dve hit = window.nVd(x, y); // the widget at this point
            kig over = hit instanceof kig ? (kig) hit : null;
            if (over == null) {
                for (kig g : new ArrayList<>(GRIDS)) {
                    // jg_: the window a widget is in
                    if (g.jg_() == window && inside(g, x, y)) {
                        over = g;
                        break;
                    }
                }
            }
            if (over == null) {
                hover(null, -1, 0, 0);
                return;
            }
            BZG at = over.ihs(); // the grid's place in the window; FzB: x, hUR: y
            double localX = x - at.FzB();
            double localY = y - at.hUR();
            // The key at a height: yiX is the grid's height, VpW, LGf and mvz its vertical range and scroll.
            double value = Abw.MRY(localY, over.yiX(), over.VpW(), over.LGf(), over.mvz());
            int k = (int) Math.max(0, Math.min(127, Math.floor(value)));
            overNote = over.E3(localX, localY) != null; // Bitwig's own hit test: the item at this point
            hover(over, k, localX, localY);
        } catch (Throwable t) {
            error("mouse-move", t);
            hover(null, -1, 0, 0);
        }
    }

    /** Whether a window point is on the grid's visible part. */
    private static boolean inside(kig g, double x, double y) {
        BZG at = g.ihs(); // the grid's place in the window
        DlD seen = g.kf(); // the visible part, in the grid's own pixels: FzB x, IwV y, UNj width, hUR height
        double lx = x - at.FzB();
        double ly = y - at.hUR();
        return lx >= seen.FzB() && lx < seen.FzB() + seen.UNj() && ly >= seen.IwV() && ly < seen.IwV() + seen.hUR();
    }

    @Hook(id = "mouse-press", target = dpl.class, method = "cfM(LeoY;)V", at = At.ENTRY)
    public static void mousePress(@Arg(0) eoY event) {
        setPressed(true);
    }

    @Hook(id = "mouse-release", target = dpl.class, method = "cfM(LeoZ;)V", at = At.ENTRY)
    public static void mouseRelease(@Arg(0) eoZ event) {
        setPressed(false);
    }

    private static void setPressed(boolean held) {
        if (pressed != held) {
            pressed = held;
            kig g = grid;
            if (g != null) {
                g.qlO(); // repaint
            }
        }
    }

    private static void hover(kig next, int nextKey, double x, double y) {
        kig before = grid;
        int beforeKey = key;
        grid = next;
        key = nextKey;
        mouseX = x;
        mouseY = y;
        if (before != null && before != next) {
            before.qlO(); // repaint
        }
        if (next != null) {
            if (next != before) {
                next.qlO(); // a new grid: all of it
            } else {
                // The same grid: only what changed, so a big grid with many notes keeps up with the mouse.
                if (beforeKey != nextKey) {
                    repaintRow(next, beforeKey);
                    repaintRow(next, nextKey);
                }
                repaintArea(next, labelX, labelY, labelW, labelH); // where the label was
                repaintArea(next, x - LABEL_REACH, y - LABEL_REACH_Y, 2 * LABEL_REACH, 2 * LABEL_REACH_Y); // and will be
            }
        }
        if (beforeKey != nextKey || before != next) {
            for (uJ2 keyboard : new ArrayList<>(KEYBOARDS)) {
                keyboard.qlO();
            }
        }
    }

    /** How far from the cursor the label can reach, in pixels: room for the widest name on either side. */
    private static final double LABEL_REACH = 90;
    private static final double LABEL_REACH_Y = 30;

    // The label's box: the look of the arranger curve button's pill (Arranger: Curve Button on Automation Selections).
    private static final iok BOX_FILL = new iok(0x30 / 255f, 0x30 / 255f, 0x30 / 255f, 1f);
    private static final iok BOX_EDGE = new iok(0x4a / 255f, 0x4a / 255f, 0x4a / 255f, 1f);
    private static final iok BOX_SHADOW = new iok(0f, 0f, 0f, 0.35f);
    private static final iok BOX_SHADOW_SOFT = new iok(0f, 0f, 0f, 0.20f);
    private static final iok BOX_HIGHLIGHT = new iok(1f, 1f, 1f, 0.07f);
    private static final double BOX_PAD_X = 6;
    private static final double BOX_PAD_Y = 3;
    private static final double KAPPA = 0.5523; // a quarter circle as a cubic

    /** Starts a new path: a rectangle with round corners of radius r. */
    private static void roundRect(SYo g, double x, double y, double w, double h, double r) {
        double k = r * KAPPA;
        g.nVd(); // new path
        g.MRY(x + r, y); // move to
        g.cfM(x + w - r, y); // line to
        g.cfM(x + w - r + k, y, x + w, y + r - k, x + w, y + r); // curve to
        g.cfM(x + w, y + h - r);
        g.cfM(x + w, y + h - r + k, x + w - r + k, y + h, x + w - r, y + h);
        g.cfM(x + r, y + h);
        g.cfM(x + r - k, y + h, x, y + h - r + k, x, y + h - r);
        g.cfM(x, y + r);
        g.cfM(x, y + r - k, x + r - k, y, x + r, y);
    }

    /** The box under the label: shadow, body, top light and edge, as the curve button draws its pill. */
    private static void box(SYo g, double x, double y, double w, double h) {
        double r = Math.min(4, h / 2);
        roundRect(g, x, y + 2, w, h, r);
        g.Hnt(BOX_SHADOW); // fill colour
        g.wGc(); // fill
        roundRect(g, x - 1, y + 1, w + 2, h + 1, r);
        g.Hnt(BOX_SHADOW_SOFT);
        g.wGc();
        roundRect(g, x, y, w, h, r);
        g.Hnt(BOX_FILL);
        g.wGc();
        g.cfM(x + r / 2, y + 0.5, w - r, 1, BOX_HIGHLIGHT); // fills a rectangle: the top light
        roundRect(g, x + 0.5, y + 0.5, w - 1, h - 1, r);
        g.MRY(BOX_EDGE); // stroke colour
        g.IwV(1.0); // line width
        g.hbP(); // stroke
    }
    /** Where the label was last painted, in the grid's own pixels (0 wide when it wasn't). */
    private static double labelX, labelY, labelW, labelH;

    /** Repaints a rectangle of a grid, in its own pixels; MRY clips it to the grid. */
    private static void repaintArea(kig g, double x, double y, double w, double h) {
        if (w <= 0 || h <= 0) {
            return;
        }
        long x0 = (long) Math.floor(x) - 2;
        long y0 = (long) Math.floor(y) - 2;
        g.MRY(x0, y0, (long) Math.ceil(x + w) + 2 - x0, (long) Math.ceil(y + h) + 2 - y0);
    }

    /** Repaints a key's row across the grid. */
    private static void repaintRow(kig g, int k) {
        if (k < 0) {
            return;
        }
        double a = g.ucQ(k);
        double b = g.ucQ(k + 1);
        repaintArea(g, 0, Math.min(a, b), g.Sxo(), Math.abs(a - b)); // Sxo: the grid's width
    }

    /** The grid's background, before its grid lines and notes. */
    @Hook(id = "row", target = kig.class,
            method = "MRY(Lcom/bitwig/graphics/SYo;DDLcom/bitwig/base/geom/DlD;)V", at = At.BEFORE_RETURN, allReturns = true)
    public static void row(@This kig self, @Arg(0) SYo canvas, @Arg(3) DlD area) {
        GRIDS.add(self);
        if (self != grid || key < 0 || !rowOn()) {
            return;
        }
        try {
            // ucQ: where a key starts, in pixels; Abw.MRY rounds to a whole pixel
            double a = Abw.MRY(self.ucQ(key));
            double b = Abw.MRY(self.ucQ(key + 1));
            double top = Math.min(a, b);
            double height = Math.abs(a - b);
            if (height > 0) {
                // A tint of the accent, not white: white only lifts a dark (black-key) row to the shade of its
                // neighbours, which reads as a missing line rather than a highlight.
                iok accent = self.PEn().jFL().cfM(self); // the theme's "Accent (default)"
                // cfM: fills a rectangle, and on a colour gives it that alpha; FzB: the area's x, UNj: its width
                canvas.cfM(area.FzB(), top, area.UNj(), height, accent.cfM(ROW_STRENGTH));
            }
        } catch (Throwable t) {
            error("paint", t);
        }
    }

    /** The grid's top layer, after the notes: the note name next to the cursor. */
    @Hook(id = "label", target = kig.class, method = "MRY(Lcom/bitwig/graphics/SYo;)V", at = At.BEFORE_RETURN, allReturns = true)
    public static void label(@This kig self, @Arg(0) SYo canvas) {
        if (self != grid || key < 0 || overNote || pressed || !labelOn()) {
            return;
        }
        try {
            String text = NAMES[key % 12] + (key / 12 - 2); // key 60 is C3, as Bitwig names it
            // The grid's canvas has no font of its own: take the one Bitwig's note painter uses for note names.
            // kI_().cfM: the loaded font for a font description; jl_().Ai().lYc(): that of the note names
            Hpk font = self.kI_().cfM(self.jl_().Ai().lYc(), self);
            FontExtents fe = font.cfM();
            TextExtents e = font.cfM(text);
            // Left of the cursor, bare text; right of it when the grid's visible part ends too close on the left.
            double x = mouseX - 18 - e.IwV(); // IwV: the text's width
            if (x < self.kf().FzB()) { // kf: the visible part; FzB: its left edge
                x = mouseX + 14;
            }
            double baseline = mouseY - fe.Hnt() / 2 + fe.cfM(); // Hnt: the font's height; cfM: its ascent
            canvas.qoU(); // save the canvas state, restored by ucQ
            boolean boxed = boxOn();
            if (boxed && x > mouseX) {
                x += BOX_PAD_X; // keep the box clear of the cursor on the right too
            }
            double top = baseline - fe.cfM();
            if (boxed) {
                box(canvas, x - BOX_PAD_X, top - BOX_PAD_Y, e.IwV() + 2 * BOX_PAD_X, fe.Hnt() + 2 * BOX_PAD_Y);
            }
            canvas.cfM(font); // set the font; with a place, text and colour, cfM draws text
            if (!boxed) {
                canvas.cfM(x + 1, baseline + 1, text, LABEL_SHADOW); // keeps it legible over notes and light rows
            }
            canvas.cfM(x, baseline, text, LABEL_TEXT);
            canvas.ucQ();
            double pad = boxed ? BOX_PAD_X + 1 : 0;
            double padY = boxed ? BOX_PAD_Y + 2 : 0;
            labelX = x - pad;
            labelY = top - padY;
            labelW = e.IwV() + 1 + 2 * pad;
            labelH = fe.Hnt() + 1 + 2 * padY + (boxed ? 2 : 0);
        } catch (Throwable t) {
            error("paint", t);
        }
    }

    /** The keyboard's lit keys (the ones playing), drawn over the keys. */
    @Hook(id = "key", target = uJ2.class, method = "cfM(Lcom/bitwig/graphics/SYo;DDI)V", at = At.BEFORE_RETURN, allReturns = true)
    public static void key(@This uJ2 self, @Arg(0) SYo canvas) {
        KEYBOARDS.add(self);
        kig over = grid;
        if (over == null || key < 0 || !rowOn()) {
            return;
        }
        try {
            biQ editor = self.BBT(); // the keyboard's note editor
            if (editor == null || editor != over.fuN()) { // fuN: the grid's editor
                return;
            }
            // self.cfM: where a key starts on the keyboard, in pixels
            double a = Abw.MRY(self.cfM((double) key));
            double b = Abw.MRY(self.cfM((double) (key + 1)));
            double top = Math.min(a, b);
            double height = Math.abs(a - b);
            if (height > 0) {
                canvas.qoU();
                canvas.nVd(); // new path
                canvas.MRY(0.0, top, (double) self.Sxo(), height); // add a rectangle; Sxo: the keyboard's width
                canvas.Hnt(self.PEn().jFL().cfM(self).cfM(KEY_STRENGTH)); // the theme's "Accent (default)"
                canvas.wGc(); // fill the path
                canvas.ucQ();
            }
        } catch (Throwable t) {
            error("paint", t);
        }
    }
}
