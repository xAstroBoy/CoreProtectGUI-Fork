# Changelog

## Unreleased

- Chat Dock shows lookups in full. Running a lookup opens the Rows tab, with a page bar: first, previous, next, last, and a box to type a page number.
- Every row with a location shows its coordinates and world, and has a TP button that runs CoreProtect's own teleport (right click fills chat).
- New "Rows" button for the Chat Dock: 10, 25, 50 or 100 rows per page instead of the server's 4, 25 by default. With "auto" the server decides. Pages the dock asks for are kept out of chat, unless Rows is on auto or hiding CoreProtect chat lines is switched off.
- Coordinate lines that end in a [TP] label are recognised.
- Chat Dock can be any size. The size button steps by 5% (5% to 1000%), and dragging the corner past the smallest layout shrinks the whole dock. The width and row limits are gone.
- Chat Dock redrawn in the Classic and Modern themes to match the TFM Admin Panel boxes: bevelled buttons, an icon in the header, a scrollbar, and a small square with a proper count badge.
- Chat Dock text is sharp at almost every size: the dock uses sizes that fit whole screen pixels at your GUI scale.
- "Auto /co i on join" no longer turns the inspector off when the server had kept it on: it now sends `/co i on`.
- Right click on the dock's small `/co i` button fills chat, like the other buttons. It used to switch "Auto /co i on join", which was easy to do by accident; that option stays in the Tools tab and in the settings.
- Non-player causes keep their # in commands (u:#piston, u:#tnt) in row menus, Chat Dock selections and the Rollback / Restore forms.
- Chat Dock command buttons now match Rollback / Restore: left click runs, right click fills chat. Apply and Undo were reversed; Cancel, Run Lookup, Inspect, Near and Status ran on both clicks.
- Fixed Ctrl+Click multi-select in the Chat Dock.
- Fixed left and right clicks on dock buttons being swapped.
- The Action filter now matches the selected rows only: one action gives that action, both halves of a pair give `block` / `container` / `inventory`, and unrelated actions give all. Other rows in the lookup and the number of players no longer matter.

## v2.1.0-fork

### Chat Dock: selection
- **Ctrl+Click multi-select.** Hold Ctrl (Cmd on macOS) and click rows in the Rows tab to add or remove them. A normal click selects just that row.
- **Multiple players in one command.** Selecting rows from different players builds a single command such as `/co rb u:player1,player2 ...`. Lookup, Rollback and Restore all use it.
- **Always `u:player` format.** Even a single player is written as `u:player`, so you can append more names. Names you type in the Player box are cleaned up too (`a b`, `u:a,b` or `a,,b` all become `u:a,b`).
- **Time rounds up to the biggest selected row.** The Time field reaches back to the oldest selected row, using the existing rounding table (5, 10, 15, 20, 30, 40 min, then hours, then days).
- **Action follows the selection.** If the current Action filter would hide the row you picked, it switches to that row's action. With several players selected, or a player who both broke and placed (or added and removed), the Action filter is cleared so everything is included.

### Chat Dock: Rollback / Restore buttons
- **Left click runs, right click fills chat** for both Rollback and Restore, with or without `#preview`, in the Rows tab and the RB / RS tab. Before, with `#preview` off the buttons could only fill chat or copy.
- **Tooltips show your real mouse buttons.** If you remap Attack/Destroy or Use/Place in Controls, the dock reads those bindings and the tooltips name the right buttons, and clicks follow them as well.

### Misc
- Row tooltip now mentions Ctrl+Click.
- Version bumped to 2.1.0-fork.

## v2.0.0-fork
- First fork release for Minecraft 26.3 (Fabric, NeoForge, Forge).
