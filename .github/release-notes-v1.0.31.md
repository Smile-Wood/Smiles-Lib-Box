Smile's Lib Box 1.0.31 — configuration screen polish.

- The dirt masking above and below the scrolling list now spans the full screen width and reaches the top/bottom edges, so scrolling stays hidden even in-game. The scrollbar, tabs and footer buttons remain visible.
- `ConfigSpec.Row.enabledWhen(...)` / `disabledTip(...)`: dependent options grey out cleanly without needing an extra parent toggle.
- Stonecutter builds infer the target node from task names; `-Pmc.only=<version>` builds only the node you are debugging. CI still builds every node.
- The right-hand margin is trimmed and footer buttons shift right to fill the gap when the window is widened.

Requirements are unchanged: Fabric API, Java 17 for 1.20.1 / 1.20.4 and Java 21 for newer nodes. Download the jar matching your game version.
