// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import java.util.Arrays;
import java.util.Collections;

public final class DuoDisplayTest {
    public static void main(String[] args) {
        // No override: the app passes both panels at the chosen scale.
        if (DuoDisplay.overridesOuter(Collections.<String>emptyList()))
            throw new AssertionError("empty args override the outer panel");
        if (DuoDisplay.overridesInner(Collections.<String>emptyList()))
            throw new AssertionError("empty args override the inner panel");
        // A stale --phone-display line overrides the outer panel only: the inner
        // panel must still come from the scale, or it falls back to the identity's
        // 2007x2853 and lays out as one and a half pages at 2x.
        if (!DuoDisplay.overridesOuter(Arrays.asList("--phone-display", "932x1356@2")))
            throw new AssertionError("a --phone-display line does not override the outer panel");
        if (DuoDisplay.overridesInner(Arrays.asList("--phone-display", "932x1356@2")))
            throw new AssertionError("a --phone-display line overrides the inner panel");
        // A --panel2 line overrides the inner panel only: the outer still follows the scale.
        if (DuoDisplay.overridesOuter(Arrays.asList("--panel2", "1338x1902")))
            throw new AssertionError("a --panel2 line overrides the outer panel");
        if (!DuoDisplay.overridesInner(Arrays.asList("--panel2", "1338x1902")))
            throw new AssertionError("a --panel2 line does not override the inner panel");
        // A --panel line sets display 0, so it overrides the outer panel only.
        if (!DuoDisplay.overridesOuter(Arrays.asList("--panel", "1840x2208@380")))
            throw new AssertionError("a --panel line does not override the outer panel");
        if (DuoDisplay.overridesInner(Arrays.asList("--panel", "1840x2208@380")))
            throw new AssertionError("a --panel line overrides the inner panel");
        // Both overridden: neither panel comes from the scale.
        if (!DuoDisplay.overridesOuter(Arrays.asList("--phone-display", "932x1356@2", "--panel2", "1338x1902")))
            throw new AssertionError("both lines do not override the outer panel");
        if (!DuoDisplay.overridesInner(Arrays.asList("--phone-display", "932x1356@2", "--panel2", "1338x1902")))
            throw new AssertionError("both lines do not override the inner panel");
        // Unrelated options override nothing.
        if (DuoDisplay.overridesOuter(Arrays.asList("--log", "trap", "--refresh", "60")))
            throw new AssertionError("unrelated options override the outer panel");
        if (DuoDisplay.overridesInner(Arrays.asList("--log", "trap", "--refresh", "60")))
            throw new AssertionError("unrelated options override the inner panel");
    }
}
