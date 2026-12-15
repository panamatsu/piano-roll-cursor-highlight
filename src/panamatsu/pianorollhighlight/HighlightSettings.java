package panamatsu.pianorollhighlight;

import bml.preferences.PreferenceProvider;
import bml.preferences.Preferences;
import bml.preferences.Section;

/** The mod's section on the Settings > Patchbay page. */
public final class HighlightSettings implements PreferenceProvider {
    @Override
    public void declare(Preferences preferences) {
        Section section = preferences.section(preferences.page("patchbay", "Patchbay"), "piano_roll_cursor_highlight",
                "Piano Roll: Highlight Under Cursor");
        preferences.checkbox("row", "Highlight the key row under the cursor")
                   .in(section)
                   .value(PianoRollCursorHighlight::rowOn, PianoRollCursorHighlight::setRowOn);
        preferences.checkbox("label", "Show the note name beside the cursor")
                   .in(section)
                   .value(PianoRollCursorHighlight::labelOn, PianoRollCursorHighlight::setLabelOn);
        preferences.checkbox("box", "Put the note name in a box")
                   .in(section)
                   .value(PianoRollCursorHighlight::boxOn, PianoRollCursorHighlight::setBoxOn);
    }
}
