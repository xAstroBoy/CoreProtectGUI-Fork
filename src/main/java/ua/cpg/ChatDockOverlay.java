package ua.cpg;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class ChatDockOverlay extends AbstractWidget {
    private static final int MIN_W = 240;
    private static final int COMPACT_SIZE = 26;
    private static final int BOX_ACCENT = 0xFF4AA9D9;
    private static ItemStack compactIcon;
    private static final int MIN_ROWS = 1;
    private static final int HEADER_H = 18;
    private static final int TABS_H = 19;
    private static final int COL_HDR_H = 13;
    private static final int ROW_H = 20;
    private static final int PAGE_BAR_H = 19;
    private static final int TP_W = 20;
    /** A #global lookup over 30 days took a server almost two minutes. */
    private static final long LOADING_MILLIS = 600000L;
    private static final long RESEND_MILLIS = 10000L;
    /** Rows per page; 0 is whatever the server sends. CoreProtect allows players up to 100. */
    private static final List<Integer> PAGE_ROWS = List.of(0, 10, 25, 50, 100);

    private static final String[] TAB_NAMES = {"Rows", "Lookup", "RB / RS", "Tools"};
    private static final List<String> TIMES = List.of("5m", "10m", "30m", "1h", "3h", "6h", "12h", "1d", "3d", "7d", "30d");
    private static final List<String> RADII = List.of("2", "5", "10", "25", "30", "50", "75", "100", "#global", "#worldedit");
    private static final List<String> ACTIONS = List.of(
        "",
        "block", "+block", "-block",
        "click", "kill", "spawn",
        "container", "+container", "-container",
        "inventory", "+inventory", "-inventory",
        "item", "+item", "-item",
        "chat", "command", "sign",
        "session", "+session", "-session",
        "username"
    );

    private enum Tone {
        NORMAL,
        ACTIVE,
        ACCENT,
        DANGER,
        SUCCESS,
        TAB_ON,
        TAB_OFF
    }

    private record Pill(String label, String tooltip, int x, int y, int w, int h, Tone tone, Runnable leftAction, Runnable rightAction) {
        Pill(String label, String tooltip, int x, int y, int w, int h, Tone tone, Runnable leftAction) {
            this(label, tooltip, x, y, w, h, tone, leftAction, leftAction);
        }

        boolean hit(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final Screen parent;
    private final int screenW;
    private final int screenH;
    private final List<Pill> pills = new ArrayList<>();
    private static int activeTab = 0;
    private static boolean restoreMode = false;
    private static String selectedPlayer = "";
    /** Rows picked with Ctrl+Click in the Rows tab (indices into the last lookup). */
    private static final java.util.TreeSet<Integer> selectedRows = new java.util.TreeSet<>();
    private static Lookup selectionLookup;
    /** Page the dock asked the server for; 0 when it isn't waiting for one. */
    private static int loadingPage;
    private static long loadingSince;
    /** Requests sent while an earlier one was still running; the server turns those down as busy. */
    private static int extraRequests;
    /** Pills that sit on the rows, so they are drawn after them. */
    private final List<Pill> rowPills = new ArrayList<>();
    private Lookup shownLookup;
    private boolean pageBoxFocused = false;
    private String pageText = "";
    private int pageBoxX, pageBoxY, pageBoxW, pageBoxH;
    private int selectedRowIdx = 0;
    private int scrollOffset = 0;
    private boolean playerBoxFocused = false;
    private boolean playerDropdownOpen = false;
    private int dropdownScroll = 0;
    private int playerBoxX, playerBoxY, playerBoxW, playerBoxH;
    private int dropX, dropY, dropW, dropH;
    private boolean dragging;
    private boolean dragMoved;
    private boolean resizing;
    private double dragOffX;
    private double dragOffY;
    private double dragStartX;
    private double dragStartY;
    private double resizeStartX;
    private double resizeStartY;
    private int resizeStartW;
    private int resizeStartRows;
    private int resizeStartH;
    private float resizeStartScale;

    public ChatDockOverlay(Screen parent, int screenW, int screenH) {
        super(
            clampX(Config.get().chatDockX, screenW, dockWidth(screenW)),
            clampY(Config.get().chatDockY, screenH, computeHeight()),
            dockWidth(screenW),
            computeHeight(),
            Component.literal("CoreProtect Dock")
        );
        this.parent = parent;
        this.screenW = screenW;
        this.screenH = screenH;
        syncDefaultSelectedPlayer();
    }

    /** Made on first use: this class is loaded at startup, when item stacks can't be created yet. */
    private static ItemStack compactIcon() {
        if (compactIcon == null) {
            compactIcon = new ItemStack(Items.DIAMOND_PICKAXE);
        }
        return compactIcon;
    }

    private static float uiScale() {
        Config cfg = Config.get();
        if (cfg.chatDockCollapsed) return 1.0F;
        float s = cfg.chatDockScale;
        return BoxLook.limit(s <= 0 ? 0.85F : s);
    }

    private static float nextScale(int delta) {
        return BoxLook.nextScale(uiScale(), delta);
    }

    /** Classic and Modern share the look of the TFM Admin Panel boxes; Atlas and High Contrast keep their own. */
    private static boolean boxLook(Theme t) {
        return !t.textured() && !t.solid();
    }

    private double toLocalX(double sx) {
        return this.getX() + (sx - this.getX()) / uiScale();
    }

    private double toLocalY(double sy) {
        return this.getY() + (sy - this.getY()) / uiScale();
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        float s = uiScale();
        return this.visible && CoreProtectGui.isDockAllowed() && mouseX >= this.getX() && mouseX < this.getX() + this.getWidth() * s
            && mouseY >= this.getY() && mouseY < this.getY() + this.getHeight() * s;
    }

    private static int dockWidth(int screenW) {
        if (Config.get().chatDockCollapsed) {
            return COMPACT_SIZE;
        }
        int maxAllowed = Math.max(MIN_W, Math.round((screenW - 8) / uiScale()));
        int saved = Config.get().chatDockW;
        return Math.clamp(saved <= 0 ? 416 : saved, MIN_W, maxAllowed);
    }

    private static int maxVisibleRows() {
        int saved = Config.get().chatDockRows;
        int wanted = saved <= 0 ? 6 : saved;
        // Never taller than the screen, or the resize corner can't be reached. The saved number is kept.
        int chrome = HEADER_H + TABS_H + COL_HDR_H + 6 + pageBarHeight(CoreProtectGui.lastLookup()) + 40 + 14 + (activePreview() ? 20 : 0);
        int room = (int) ((Minecraft.getInstance().getWindow().getGuiScaledHeight() - 24) / uiScale()) - chrome;
        return Math.max(MIN_ROWS, Math.min(wanted, room / ROW_H));
    }

    private void syncDefaultSelectedPlayer() {
        Lookup lookup = CoreProtectGui.lastLookup();
        if (lookup != null && !lookup.rows().isEmpty()) {
            java.util.List<String> actors = actorsOf(lookup, effectiveRows(lookup, this.selectedRowIdx));
            if (!actors.isEmpty()) {
                selectedPlayer = String.join(",", actors);
            }
        }
    }

    private static int computeHeight() {
        Config cfg = Config.get();
        if (cfg.chatDockCollapsed) {
            return COMPACT_SIZE;
        }
        return switch (activeTab) {
            case 0 -> {
                int visibleRows = maxVisibleRows();
                int previewStrip = activePreview() ? 20 : 0;
                // header + tabs + col header + rows + page bar + params strip + action bar + optional preview strip + footer
                yield HEADER_H + TABS_H + COL_HDR_H + (visibleRows * ROW_H + 6) + pageBarHeight(CoreProtectGui.lastLookup()) + 20 + 20 + previewStrip + 14;
            }
            case 1 -> HEADER_H + TABS_H + 96;
            case 2 -> HEADER_H + TABS_H + 118;
            default -> HEADER_H + TABS_H + 54;
        };
    }

    // ---- lookups and pages ----

    private static int pageBarHeight(Lookup lookup) {
        return lookup != null && lookup.totalPages() > 1 ? PAGE_BAR_H : 0;
    }

    /** True while a lookup or page that the dock asked for is on its way. */
    static boolean isLoading() {
        return loadingPage > 0 && System.currentTimeMillis() - loadingSince < LOADING_MILLIS;
    }

    static void stopLoading() {
        loadingPage = 0;
        extraRequests = 0;
    }

    private static String loadingSeconds() {
        return (System.currentTimeMillis() - loadingSince) / 1000L + "s";
    }

    /** A "CoreProtect - ..." line: some of them mean that no results are coming. */
    static void statusArrived(String body) {
        if (!isLoading() || body.startsWith("Lookup searching") || body.startsWith("Inspector") || body.startsWith("Teleported")) {
            return;
        }
        if (body.startsWith("Database busy") && extraRequests > 0) {
            // Only the repeated request was turned down. The first one is still running.
            extraRequests--;
            return;
        }
        stopLoading();
    }

    /** Big pages the dock asked for are shown in the dock only: 25 rows would be 50 lines of chat. */
    static boolean hidesChat() {
        return Config.get().dockPageRows > 0 && Config.get().showChatDock && isLoading();
    }

    /** A lookup arrived. If the dock asked for it, open the Rows tab. */
    static void lookupFinished(Lookup lookup) {
        boolean inspected = lookup.header() != null && lookup.header().located();
        if (isLoading() && !inspected) {
            stopLoading();
            if (!lookup.rows().isEmpty()) {
                activeTab = 0;
            }
        }
    }

    private static void startLoading(int page, String cmd) {
        if (isLoading()) {
            extraRequests++;
        } else {
            extraRequests = 0;
            loadingPage = page;
            loadingSince = System.currentTimeMillis();
        }
        sendCommand(cmd);
    }

    private static void runLookup(String cmd) {
        startLoading(1, cmd);
    }

    private static void goToPage(Lookup lookup, int wanted) {
        int page = Math.clamp(wanted, 1, lookup.totalPages());
        if (page == lookup.currentPage()) return;
        if (isLoading() && System.currentTimeMillis() - loadingSince < RESEND_MILLIS) return;
        String cmd = lookup.commandForPage(page);
        startLoading(page, cmd == null ? "co l " + page : cmd.replaceFirst("^/+", ""));
    }

    private static String pageRowsLabel() {
        int rows = Config.get().dockPageRows;
        return "Rows: " + (rows > 0 ? rows : "auto");
    }

    private static int cyclePageRows(int delta) {
        int idx = Math.max(0, PAGE_ROWS.indexOf(Config.get().dockPageRows));
        return PAGE_ROWS.get(Math.floorMod(idx + delta, PAGE_ROWS.size()));
    }

    private static void setPageRows(int rows) {
        Config cfg = Config.get();
        cfg.dockPageRows = rows;
        cfg.save();
    }

    private static Pill pageRowsPill(int x, int y, int w, int h) {
        return new Pill(
            pageRowsLabel(),
            "Rows per page, used from the next lookup\nauto: the server decides (usually 4) and chat shows them too\nLClick: More · RClick: Fewer",
            x, y, w, h, Tone.NORMAL,
            () -> setPageRows(cyclePageRows(1)),
            () -> setPageRows(cyclePageRows(-1))
        );
    }

    private boolean isTyping() {
        return this.playerBoxFocused || this.pageBoxFocused;
    }

    /** First, previous, page number, next, last. */
    private void buildPageBar(Lookup lookup, int x, int y, int avail, int gap) {
        int cur = lookup.currentPage();
        int tot = lookup.totalPages();
        int h = 15;
        int rowsW = 62;
        int px = x + 4;
        this.pills.add(new Pill("|<", "First page", px, y, 20, h, Tone.NORMAL, () -> goToPage(lookup, 1)));
        px += 20 + gap;
        this.pills.add(new Pill("<", "Previous page", px, y, 26, h, Tone.NORMAL, () -> goToPage(lookup, cur - 1)));
        px += 26 + gap;

        this.pageBoxX = px;
        this.pageBoxY = y;
        this.pageBoxW = avail - 2 * (20 + 26) - rowsW - gap * 5;
        this.pageBoxH = h;
        px += this.pageBoxW + gap;

        this.pills.add(new Pill(">", "Next page", px, y, 26, h, Tone.NORMAL, () -> goToPage(lookup, cur + 1)));
        px += 26 + gap;
        this.pills.add(new Pill(">|", "Last page", px, y, 20, h, Tone.NORMAL, () -> goToPage(lookup, tot)));
        px += 20 + gap;
        this.pills.add(pageRowsPill(px, y, rowsW, h));
    }

    private void buildTeleportPills(Lookup lookup, int x, int rowsTop, int visible) {
        List<Row> rows = lookup.rows();
        for (int i = 0; i < visible && this.scrollOffset + i < rows.size(); i++) {
            Row row = rows.get(this.scrollOffset + i);
            if (!row.canTeleport()) continue;
            String cmd = row.teleportCommand().strip().replaceFirst("^/+", "");
            String world = row.hasLocation() ? row.location().world() : "";
            String where = row.hasLocation() ? row.location() + (world.isEmpty() ? "" : " in " + world) : "this action";
            Pill pill = new Pill(
                "TP",
                "Teleport to " + where + "\nLClick: Run /" + cmd + "\nRClick: Fill in chat",
                x + this.getWidth() - 7 - TP_W, rowsTop + i * ROW_H + 3, TP_W, 14, Tone.ACCENT,
                () -> sendCommand(cmd),
                () -> Mc.setScreen(new ChatScreen("/" + cmd, false))
            );
            this.pills.add(pill);
            this.rowPills.add(pill);
        }
    }

    private void drawPageBox(GuiGraphicsExtractor graphics, Font font, Theme t, Lookup lookup, int mouseX, int mouseY) {
        int bx = this.pageBoxX, by = this.pageBoxY, bw = this.pageBoxW, bh = this.pageBoxH;
        boolean hov = hitsPageBox(mouseX, mouseY);
        if (boxLook(t)) {
            BoxLook.field(graphics, bx, by, bw, bh, this.pageBoxFocused, hov, BOX_ACCENT);
        } else {
            int rad = t.chrome ? 3 : 0;
            Draw.rounded(graphics, bx - 1, by - 1, bx + bw + 1, by + bh + 1, rad + 1, this.pageBoxFocused ? t.accentSolid() : (hov ? t.divider() : t.cellEdge()));
            Draw.rounded(graphics, bx, by, bx + bw, by + bh, rad, t.light() ? 0x33FFFFFF : 0x88000000);
        }
        String text;
        if (this.pageBoxFocused) {
            boolean blink = ((System.currentTimeMillis() / 500L) & 1L) == 0L;
            text = this.pageText + (blink ? "_" : " ") + " / " + lookup.totalPages();
        } else if (isLoading()) {
            text = "Loading " + loadingSeconds();
        } else {
            text = (bw >= 110 ? "Page " : "") + lookup.currentPage() + " / " + lookup.totalPages();
        }
        text = font.plainSubstrByWidth(text, bw - 4);
        graphics.text(font, text, bx + (bw - font.width(text)) / 2, by + 4, t.text, t.shadow());
    }

    private boolean hitsPageBox(double mx, double my) {
        return activeTab == 0 && this.pageBoxW > 0
            && mx >= this.pageBoxX && mx < this.pageBoxX + this.pageBoxW
            && my >= this.pageBoxY && my < this.pageBoxY + this.pageBoxH;
    }

    private static int clampX(int x, int screenW, int w) {
        int sw = Math.round(w * uiScale());
        return Math.max(2, Math.min(x, Math.max(2, screenW - sw - 2)));
    }

    private static int clampY(int y, int screenH, int h) {
        int sh = Math.round(h * uiScale());
        return Math.max(2, Math.min(y, Math.max(2, screenH - sh - 20)));
    }

    private static String activeTime() {
        String t = Config.get().dockTime;
        return (t == null || t.isBlank()) ? "1h" : t;
    }

    private static long ageSeconds(Row row) {
        long age = row.hasExactTime()
            ? java.time.Duration.between(row.timestamp(), java.time.LocalDateTime.now()).toSeconds()
            : row.ageInstant() > 0L ? System.currentTimeMillis() / 1000L - row.ageInstant() : row.entry().secondsAgo();
        return Math.max(0L, age);
    }

    /** Rounds an age up to 5, 10, 15, 20, 30 or 40 minutes, then whole hours under a day, then whole days. */
    private static String roundUpTime(long age) {
        long minutes = age / 60L + 1L;
        // Keep 2 spare minutes: an action close to a step moves on to the next one.
        for (long step : new long[] {5L, 10L, 15L, 20L, 30L, 40L}) {
            if (minutes + 2L <= step) return step + "m";
        }
        long hours = age / 3600L + 1L;
        if (hours < 24L) return hours + "h";
        return (age / 86400L + 1L) + "d";
    }

    /** The shortest window that still reaches back to this row, rounded up. */
    private static String timeReaching(Row row) {
        return roundUpTime(ageSeconds(row));
    }

    // ---- row selection (single click, Ctrl+Click to add or remove) ----

    private static void syncSelectionLookup(Lookup lookup) {
        if (selectionLookup != lookup) {
            selectedRows.clear();
            selectionLookup = lookup;
        }
    }

    private static java.util.List<Integer> effectiveRows(Lookup lookup, int fallbackIdx) {
        java.util.List<Integer> out = new java.util.ArrayList<>();
        if (lookup == null || lookup.rows().isEmpty()) {
            return out;
        }
        syncSelectionLookup(lookup);
        int size = lookup.rows().size();
        for (int idx : selectedRows) {
            if (idx >= 0 && idx < size) out.add(idx);
        }
        if (out.isEmpty()) {
            out.add(Math.clamp(fallbackIdx, 0, size - 1));
        }
        return out;
    }

    private static boolean isRowSelected(Lookup lookup, int idx, int fallbackIdx) {
        return effectiveRows(lookup, fallbackIdx).contains(idx);
    }

    private static java.util.List<String> actorsOf(Lookup lookup, java.util.List<Integer> rows) {
        java.util.LinkedHashMap<String, String> distinct = new java.util.LinkedHashMap<>();
        for (int idx : rows) {
            String actor = lookup.rows().get(idx).entry().actor();
            if (actor != null && !actor.isBlank()) {
                distinct.putIfAbsent(actor.toLowerCase(Locale.ROOT), actor);
            }
        }
        return new java.util.ArrayList<>(distinct.values());
    }

    /**
     * Applies the current row selection: the player list (u:a,b) and a Time that reaches the oldest
     * selected row (rounded up). The Action stays what the player chose; a double click sets it.
     */
    private static void applySelection(Lookup lookup, int fallbackIdx) {
        java.util.List<Integer> rows = effectiveRows(lookup, fallbackIdx);
        if (rows.isEmpty()) return;
        Config cfg = Config.get();

        java.util.List<String> actors = actorsOf(lookup, rows);
        if (!actors.isEmpty()) {
            selectedPlayer = String.join(",", actors);
        }

        long oldest = 0L;
        for (int idx : rows) {
            oldest = Math.max(oldest, ageSeconds(lookup.rows().get(idx)));
        }
        cfg.dockTime = roundUpTime(oldest);
        cfg.save();
    }

    // ---- mouse buttons: follow the player's own Attack / Use bindings ----

    /** True for a click on the player's Use binding (or plain right click) that is not also Attack. */
    private static boolean isSecondaryClick(MouseButtonEvent event) {
        var options = Minecraft.getInstance().options;
        if (options.keyAttack.matchesMouse(event)) return false;
        return options.keyUse.matchesMouse(event) || event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
    }

    private static String buttonLabel(KeyMapping mapping, String fallback) {
        String name = mapping.saveString();
        if (name != null && name.startsWith("key.mouse.")) {
            return mapping.getTranslatedKeyMessage().getString();
        }
        return fallback;
    }

    /** Swaps the LClick / RClick placeholders in a tooltip for the keys this player actually uses. */
    private static String keyTip(String tip) {
        if (tip == null || (!tip.contains("LClick") && !tip.contains("RClick"))) {
            return tip;
        }
        var options = Minecraft.getInstance().options;
        return tip.replace("LClick", buttonLabel(options.keyAttack, "LClick"))
            .replace("RClick", buttonLabel(options.keyUse, "RClick"));
    }

    /** The next preset above (delta 1) or below (-1) the current time, which may sit between two. */
    private static String cycleTime(int delta) {
        long now = UaTime.toSeconds(activeTime());
        for (int i = 0; i < TIMES.size(); i++) {
            String preset = TIMES.get(delta > 0 ? i : TIMES.size() - 1 - i);
            long seconds = UaTime.toSeconds(preset);
            if (delta > 0 ? seconds > now : seconds < now) return preset;
        }
        return TIMES.get(delta > 0 ? 0 : TIMES.size() - 1);
    }

    private static String activeRadius() {
        String r = Config.get().dockRadius;
        return (r == null || r.isBlank()) ? "100" : r;
    }

    private static String activeAction() {
        String a = Config.get().dockAction;
        return a == null ? "" : a;
    }

    private static boolean activePreview() {
        return Config.get().dockPreview;
    }

    private static String cycle(List<String> list, String cur, int delta) {
        int idx = list.indexOf(cur);
        if (idx < 0) idx = 0;
        return list.get(Math.floorMod(idx + delta, list.size()));
    }

    /** "a b", "u:a,b" or "a,,b" all become "a,b": the form CoreProtect wants for u:. */
    private static String normalizeUsers(String raw) {
        if (raw == null || raw.isBlank()) return "";
        java.util.LinkedHashMap<String, String> distinct = new java.util.LinkedHashMap<>();
        for (String token : raw.split("[,\\s]+")) {
            String name = token.startsWith("u:") ? token.substring(2) : token;
            if (!name.isBlank()) distinct.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
        }
        return String.join(",", distinct.values());
    }

    private static String buildCmd(String verb, String actor, boolean preview) {
        StringBuilder sb = new StringBuilder("co ").append(verb);
        String users = normalizeUsers(actor);
        if (!users.isEmpty()) {
            sb.append(" u:").append(users);
        }
        sb.append(" t:").append(activeTime());
        sb.append(" r:").append(activeRadius());
        String act = activeAction();
        if (!act.isEmpty()) {
            sb.append(" a:").append(act);
        }
        if ("l".equals(verb) && Config.get().dockPageRows > 0) {
            sb.append(" rows:").append(Config.get().dockPageRows);
        }
        if (preview && ("rb".equals(verb) || "rollback".equals(verb) || "rs".equals(verb) || "restore".equals(verb))) {
            sb.append(" #preview");
        }
        return sb.toString();
    }

    private void rebuildPills() {
        this.pills.clear();
        this.rowPills.clear();
        this.pageBoxW = 0;
        Lookup current = CoreProtectGui.lastLookup();
        if (current != this.shownLookup) {
            this.shownLookup = current;
            this.scrollOffset = 0;
            this.selectedRowIdx = 0;
        }
        Config cfg = Config.get();
        int x = this.getX();
        int y = this.getY();
        int dockW = this.getWidth();

        if (cfg.chatDockCollapsed) {
            this.pills.clear();
            return;
        }

        // Header buttons: [/co i] [ChatPop] [Quiet] [⚙] [-]
        int collapseW = 14;
        int collapseX = x + dockW - collapseW - 4;
        this.pills.add(new Pill(
            cfg.chatDockCollapsed ? "+" : "−",
            cfg.chatDockCollapsed ? "Expand CoreProtect dock" : "Collapse CoreProtect dock",
            collapseX, y + 3, collapseW, 13, Tone.NORMAL,
            () -> {
                cfg.chatDockCollapsed = !cfg.chatDockCollapsed;
                cfg.save();
            }
        ));

        int gearW = 16;
        int gearX = collapseX - gearW - 3;
        this.pills.add(new Pill(
            "⚙",
            "Open CoreProtectGUI Settings",
            gearX, y + 3, gearW, 13, Tone.NORMAL,
            () -> Mc.setScreen(new ConfigScreen(this.parent))
        ));

        int scaleW = 28;
        int scaleX = gearX - scaleW - 3;
        int pct = Math.round(uiScale() * 100.0F);
        this.pills.add(new Pill(
            pct + "%",
            "Window Scale: " + pct + "%\nLClick: Larger · RClick: Smaller",
            scaleX, y + 3, scaleW, 13, Tone.NORMAL,
            () -> {
                cfg.chatDockScale = nextScale(1);
                cfg.save();
                this.setX(clampX(this.getX(), this.screenW, this.getWidth()));
                this.setY(clampY(this.getY(), this.screenH, this.getHeight()));
            },
            () -> {
                cfg.chatDockScale = nextScale(-1);
                cfg.save();
                this.setX(clampX(this.getX(), this.screenW, this.getWidth()));
                this.setY(clampY(this.getY(), this.screenH, this.getHeight()));
            }
        ));

        String quietLabel = cfg.nonIntrusiveMode ? "Quiet:ON" : "Auto:ON";
        int quietW = 50;
        int quietX = scaleX - quietW - 3;
        boolean roomy = dockW >= 320;
        if (roomy) this.pills.add(new Pill(
            quietLabel,
            cfg.nonIntrusiveMode
                ? "Non-Intrusive Mode: ON (never blurs screen)\nClick for classic Auto-Open"
                : "Auto-Open Mode: ON\nClick for Non-Intrusive Mode",
            quietX, y + 3, quietW, 13, cfg.nonIntrusiveMode ? Tone.SUCCESS : Tone.DANGER,
            () -> {
                cfg.nonIntrusiveMode = !cfg.nonIntrusiveMode;
                cfg.save();
            }
        ));

        String popLabel = cfg.autoOpenChat ? "ChatPop:ON" : "ChatPop:OFF";
        int popW = 64;
        int popX = quietX - popW - 3;
        if (roomy) this.pills.add(new Pill(
            popLabel,
            cfg.autoOpenChat ? "Open Chat on lookup: ON" : "Open Chat on lookup: OFF",
            popX, y + 3, popW, 13, cfg.autoOpenChat ? Tone.ACCENT : Tone.NORMAL,
            () -> {
                cfg.autoOpenChat = !cfg.autoOpenChat;
                cfg.save();
            }
        ));

        boolean inspOn = CoreProtectGui.isInspectorEnabled();
        int coIW = 36;
        int coIX = (roomy ? popX : scaleX) - coIW - 3;
        this.pills.add(new Pill(
            inspOn ? "i:ON" : "/co i",
            (inspOn ? "Inspector: ON\n" : "Inspector: OFF\n")
                + "LClick: Toggle /co i\nRClick: Fill in chat",
            coIX, y + 3, coIW, 13, inspOn ? Tone.SUCCESS : Tone.NORMAL,
            () -> sendCommand("co i"),
            () -> Mc.setScreen(new ChatScreen("/co i", false))
        ));

        if (cfg.chatDockCollapsed) {
            return;
        }

        // Tab Bar: Rows | Lookup | RB / RS | Tools
        int ty = y + HEADER_H + 2;
        int gap = 3;
        int avail = dockW - 8;
        int tabW = (avail - gap * (TAB_NAMES.length - 1)) / TAB_NAMES.length;
        int tx = x + 4;
        int rows = CoreProtectGui.lastRowCount();
        for (int i = 0; i < TAB_NAMES.length; i++) {
            int idx = i;
            int w = (i == TAB_NAMES.length - 1) ? (x + dockW - 4 - tx) : tabW;
            String lbl = (i == 0 && rows > 0) ? ("Rows (" + rows + ")") : TAB_NAMES[i];
            Tone tone = (activeTab == i) ? Tone.TAB_ON : Tone.TAB_OFF;
            this.pills.add(new Pill(lbl, "Switch to " + TAB_NAMES[i] + " tab", tx, ty, w, 15, tone, () -> {
                activeTab = idx;
                this.scrollOffset = 0;
                this.playerDropdownOpen = false;
                this.playerBoxFocused = false;
                this.pageBoxFocused = false;
            }));
            tx += w + gap;
        }

        int bodyY = y + HEADER_H + TABS_H + 2;
        switch (activeTab) {
            case 0 -> buildRowsTabPills(x, bodyY, avail, gap);
            case 1 -> buildLookupTabPills(x, bodyY, avail, gap);
            case 2 -> buildRollbackTabPills(x, bodyY, avail, gap);
            default -> buildToolsTabPills(x, bodyY, avail, gap);
        }
    }

    private void buildCompactParamsRow(int x, int y, int avail, int gap) {
        Config cfg = Config.get();
        int px = x + 4;
        int ph = 15;
        int w1 = (avail - gap * 3) / 4;
        int w4 = avail - (w1 * 3 + gap * 3);

        this.pills.add(new Pill(
            "Time: " + activeTime(),
            "Duration (t:" + activeTime() + ")\nLClick: Next (" + cycleTime(1) + ")\nRClick: Prev (" + cycleTime(-1) + ")",
            px, y, w1, ph, Tone.NORMAL,
            () -> { cfg.dockTime = cycleTime(1); cfg.save(); },
            () -> { cfg.dockTime = cycleTime(-1); cfg.save(); }
        ));
        px += w1 + gap;

        this.pills.add(new Pill(
            "Rad: " + activeRadius(),
            "Radius (r:" + activeRadius() + ", small 2..100 or #global)\nLClick: Next (" + cycle(RADII, activeRadius(), 1) + ")\nRClick: Prev (" + cycle(RADII, activeRadius(), -1) + ")",
            px, y, w1, ph, Tone.NORMAL,
            () -> { cfg.dockRadius = cycle(RADII, activeRadius(), 1); cfg.save(); },
            () -> { cfg.dockRadius = cycle(RADII, activeRadius(), -1); cfg.save(); }
        ));
        px += w1 + gap;

        String nextA = cycle(ACTIONS, activeAction(), 1);
        String prevA = cycle(ACTIONS, activeAction(), -1);
        this.pills.add(new Pill(
            "Act: " + (activeAction().isEmpty() ? "all" : activeAction()),
            "Action filter\nLClick: Next (" + (nextA.isEmpty() ? "all" : nextA) + ")\nRClick: Prev (" + (prevA.isEmpty() ? "all" : prevA) + ")",
            px, y, w1, ph, activeAction().isEmpty() ? Tone.NORMAL : Tone.ACCENT,
            () -> { cfg.dockAction = nextA; cfg.save(); },
            () -> { cfg.dockAction = prevA; cfg.save(); }
        ));
        px += w1 + gap;

        boolean prevOn = activePreview();
        this.pills.add(new Pill(
            prevOn ? "#preview: ON" : "#preview: OFF",
            prevOn
                ? "#preview toggle: ON\nRollback & Restore will append #preview (safe client-side preview)"
                : "#preview toggle: OFF\nRollback & Restore will build real commands (still fills chat first)",
            px, y, w4, ph, prevOn ? Tone.ACCENT : Tone.NORMAL,
            () -> { cfg.dockPreview = !cfg.dockPreview; cfg.save(); }
        ));
    }

    private void buildRowsTabPills(int x, int bodyY, int avail, int gap) {
        Lookup lookup = CoreProtectGui.lastLookup();
        int rowCount = lookup != null ? lookup.rows().size() : 0;
        int visible = maxVisibleRows();
        String target = currentSelectedActor(lookup);

        this.scrollOffset = Math.clamp(this.scrollOffset, 0, Math.max(0, rowCount - visible));
        int rowsEnd = bodyY + COL_HDR_H + visible * ROW_H + 5;
        if (lookup != null) {
            buildTeleportPills(lookup, x, bodyY + COL_HDR_H + 2, visible);
            if (pageBarHeight(lookup) > 0) {
                buildPageBar(lookup, x, rowsEnd, avail, gap);
            }
        }

        // Parameter strip right inside Rows tab (Time | Rad | Act | #preview toggle)
        int paramY = rowsEnd + pageBarHeight(lookup);
        buildCompactParamsRow(x, paramY, avail, gap);

        // Action bar below parameter strip
        int barY = paramY + 19;
        int bh = 16;
        int bx = x + 4;
        boolean prev = activePreview();

        String copyLbl = target.isEmpty() ? "Copy User" : target.contains(",") ? ("Copy: " + target.split(",").length + " users") : ("Copy: " + trim(target, 11));
        String lookupCmd = buildCmd("l", target, false);
        String rbCmd = buildCmd("rb", target, prev);
        String rsCmd = buildCmd("rs", target, prev);

        int[] weights = {23, 15, 17, 17, 13, 15};
        int usable = avail - gap * 5;
        int[] widths = new int[6];
        int used = 0;
        for (int i = 0; i < 5; i++) {
            widths[i] = Math.max(24, usable * weights[i] / 100);
            used += widths[i];
        }
        widths[5] = Math.max(24, usable - used);
        String[] labels = {copyLbl, "Lookup", prev ? "RB (#p)" : "Rollback", prev ? "RS (#p)" : "Restore", "Copy", "Full GUI"};
        String[] tips = {
            target.isEmpty() ? "Select a row first" : ("Copy username: " + target),
            "LClick: Run /" + lookupCmd + "\nRClick: Fill in chat",
            (prev ? "Preview Rollback" : "Rollback") + "\nLClick: Run /" + rbCmd + "\nRClick: Fill in chat",
            (prev ? "Preview Restore" : "Restore") + "\nLClick: Run /" + rsCmd + "\nRClick: Fill in chat",
            "LClick: Copy /" + rbCmd + "\nRClick: Copy /" + rsCmd,
            "Open full CoreProtect table window"
        };
        Tone[] accents = {Tone.NORMAL, Tone.ACCENT, prev ? Tone.ACCENT : Tone.DANGER, prev ? Tone.SUCCESS : Tone.SUCCESS, Tone.NORMAL, Tone.NORMAL};
        Runnable[] lefts = {
            () -> { if (!target.isEmpty()) copyText(target); },
            () -> runLookup(lookupCmd),
            () -> sendCommand(rbCmd),
            () -> sendCommand(rsCmd),
            () -> copyText("/" + rbCmd),
            CoreProtectGui::openLastOrHistory
        };
        Runnable[] rights = {
            () -> { if (!target.isEmpty()) copyText(target); },
            () -> Mc.setScreen(new ChatScreen("/" + lookupCmd, false)),
            () -> Mc.setScreen(new ChatScreen("/" + rbCmd, false)),
            () -> Mc.setScreen(new ChatScreen("/" + rsCmd, false)),
            () -> copyText("/" + rsCmd),
            CoreProtectGui::openLastOrHistory
        };

        for (int i = 0; i < labels.length; i++) {
            this.pills.add(new Pill(labels[i], tips[i], bx, barY, widths[i], bh, accents[i], lefts[i], rights[i]));
            bx += widths[i] + gap;
        }

        // When #preview is ON, show Apply / Cancel / Undo right here in Rows tab!
        int nextY = barY + 20;
        if (prev) {
            int pw = (avail - gap * 2) / 3;
            int pw3 = avail - (pw * 2 + gap * 2);
            int px = x + 4;
            this.pills.add(new Pill("Apply (/co apply)", "Apply active #preview rollback/restore\nLClick: Run /co apply\nRClick: Fill in chat", px, nextY, pw, 15, Tone.SUCCESS,
                () -> sendCommand("co apply"),
                () -> Mc.setScreen(new ChatScreen("/co apply", false))));
            px += pw + gap;
            this.pills.add(new Pill("Cancel (/co cancel)", "Cancel active #preview\nLClick: Run /co cancel\nRClick: Fill in chat", px, nextY, pw, 15, Tone.DANGER,
                () -> sendCommand("co cancel"),
                () -> Mc.setScreen(new ChatScreen("/co cancel", false))));
            px += pw + gap;
            this.pills.add(new Pill("Undo (/co undo)", "Undo last rollback/restore\nLClick: Run /co undo\nRClick: Fill in chat", px, nextY, pw3, 15, Tone.NORMAL,
                () -> sendCommand("co undo"),
                () -> Mc.setScreen(new ChatScreen("/co undo", false))));
        }
    }

    private record PlayerCandidate(String name, String tag, int tagCol) {
    }

    private List<PlayerCandidate> playerCandidates() {
        Map<String, PlayerCandidate> map = new LinkedHashMap<>();
        String filter = selectedPlayer == null ? "" : selectedPlayer.strip().toLowerCase(Locale.ROOT);
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null) {
            List<String> online = new ArrayList<>();
            for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
                String name = info.getProfile().name();
                if (name != null && !name.isBlank()) {
                    online.add(name);
                }
            }
            online.sort(String.CASE_INSENSITIVE_ORDER);
            for (String name : online) {
                if (filter.isEmpty() || name.toLowerCase(Locale.ROOT).contains(filter)) {
                    map.putIfAbsent(name.toLowerCase(Locale.ROOT), new PlayerCandidate(name, "ON", 0xFF50FA7B));
                }
            }
        }
        Lookup lookup = CoreProtectGui.lastLookup();
        if (lookup != null) {
            for (Row row : lookup.rows()) {
                String actor = row.entry().cleanActor();
                if (actor != null && !actor.isBlank() && !row.entry().isContainer() && !row.entry().isCreature()) {
                    if (filter.isEmpty() || actor.toLowerCase(Locale.ROOT).contains(filter)) {
                        map.putIfAbsent(actor.toLowerCase(Locale.ROOT), new PlayerCandidate(actor, "LOG", 0xFF4CC9F0));
                    }
                }
            }
        }
        List<PlayerCandidate> out = new ArrayList<>();
        out.add(new PlayerCandidate("", "ANY", 0xFF94A3B8));
        out.addAll(map.values());
        return out;
    }

    private void buildUserParamRow(int x, int y, int avail, int gap) {
        Config cfg = Config.get();

        // Row A: Editable Player Input + [v] Dropdown + [×] Clear
        int dropBtnW = 18;
        int clearBtnW = 18;
        this.playerBoxX = x + 4;
        this.playerBoxY = y;
        this.playerBoxW = Math.max(60, avail - dropBtnW - clearBtnW - gap * 2);
        this.playerBoxH = 17;

        int dropBtnX = this.playerBoxX + this.playerBoxW + gap;
        this.pills.add(new Pill(
            this.playerDropdownOpen ? "^" : "v",
            "Pick from online & recent players",
            dropBtnX, y, dropBtnW, 17, this.playerDropdownOpen ? Tone.ACCENT : Tone.NORMAL,
            () -> {
                this.playerDropdownOpen = !this.playerDropdownOpen;
                this.dropdownScroll = 0;
            }
        ));
        this.pills.add(new Pill(
            "×",
            "Clear target player (set to Any)",
            dropBtnX + dropBtnW + gap, y, clearBtnW, 17, Tone.DANGER,
            () -> {
                selectedPlayer = "";
                this.playerDropdownOpen = false;
            }
        ));

        // Row B: Time | Rad | Act
        int py = y + 21;
        int ph = 18;
        int px = x + 4;
        int w1 = (avail - gap * 2) / 3;
        int w3 = avail - (w1 * 2 + gap * 2);

        this.pills.add(new Pill(
            "Time: " + activeTime(),
            "Duration (t:" + activeTime() + ")\nLClick: Next (" + cycleTime(1) + ")\nRClick: Prev (" + cycleTime(-1) + ")",
            px, py, w1, ph, Tone.NORMAL,
            () -> { cfg.dockTime = cycleTime(1); cfg.save(); },
            () -> { cfg.dockTime = cycleTime(-1); cfg.save(); }
        ));
        px += w1 + gap;

        this.pills.add(new Pill(
            "Rad: " + activeRadius(),
            "Radius (r:" + activeRadius() + ", small 2..100 or #global)\nLClick: Next (" + cycle(RADII, activeRadius(), 1) + ")\nRClick: Prev (" + cycle(RADII, activeRadius(), -1) + ")",
            px, py, w1, ph, Tone.NORMAL,
            () -> { cfg.dockRadius = cycle(RADII, activeRadius(), 1); cfg.save(); },
            () -> { cfg.dockRadius = cycle(RADII, activeRadius(), -1); cfg.save(); }
        ));
        px += w1 + gap;

        String nextA = cycle(ACTIONS, activeAction(), 1);
        String prevA = cycle(ACTIONS, activeAction(), -1);
        this.pills.add(new Pill(
            "Act: " + (activeAction().isEmpty() ? "all" : activeAction()),
            "Action filter\nLClick: Next (" + (nextA.isEmpty() ? "all" : nextA) + ")\nRClick: Prev (" + (prevA.isEmpty() ? "all" : prevA) + ")",
            px, py, w3, ph, Tone.NORMAL,
            () -> { cfg.dockAction = nextA; cfg.save(); },
            () -> { cfg.dockAction = prevA; cfg.save(); }
        ));
    }

    private void buildLookupTabPills(int x, int bodyY, int avail, int gap) {
        buildUserParamRow(x, bodyY + 2, avail, gap);

        String cmd = buildCmd("l", selectedPlayer, false);
        int ay = bodyY + 46;
        int ah = 18;
        // A narrow dock has no room for five labels; the page bar has the Rows button too.
        boolean roomy = this.getWidth() >= 320;
        int others = roomy ? 4 : 3;
        int w = (avail - gap * others) / (others + 1);
        int w4 = avail - (w + gap) * others;
        int bx = x + 4;

        this.pills.add(new Pill(isLoading() ? "Loading " + loadingSeconds() : "Run Lookup", (isLoading() ? "The server is still searching. Big lookups can take minutes.\n" : "") + "LClick: Run /" + cmd + "\nRClick: Fill in chat", bx, ay, w, ah, Tone.ACCENT, () -> runLookup(cmd),
            () -> Mc.setScreen(new ChatScreen("/" + cmd, false))));
        bx += w + gap;
        if (roomy) {
            this.pills.add(pageRowsPill(bx, ay, w, ah));
            bx += w + gap;
        }
        this.pills.add(new Pill("Fill Chat", "Open chat with /" + cmd, bx, ay, w, ah, Tone.NORMAL, () -> Mc.setScreen(new ChatScreen("/" + cmd, false))));
        bx += w + gap;
        this.pills.add(new Pill("Copy Cmd", "Copy /" + cmd, bx, ay, w, ah, Tone.NORMAL, () -> copyText("/" + cmd)));
        bx += w + gap;
        this.pills.add(new Pill("Full Form", "Open full Lookup GUI prefilled", bx, ay, w4, ah, Tone.NORMAL,
            () -> Mc.setScreen(new LookupScreen(this.parent).prefill(selectedPlayer, activeTime(), activeRadius()))));
    }

    private void buildRollbackTabPills(int x, int bodyY, int avail, int gap) {
        Config cfg = Config.get();
        buildUserParamRow(x, bodyY + 2, avail, gap);

        boolean prev = activePreview();
        String verb = restoreMode ? "rs" : "rb";
        String modeName = restoreMode ? "Restore" : "Rollback";
        String cmd = buildCmd(verb, selectedPlayer, prev);

        int r1 = bodyY + 46;
        int ah = 18;
        int w = (avail - gap * 3) / 4;
        int w4 = avail - (w * 3 + gap * 3);
        int bx = x + 4;

        this.pills.add(new Pill(
            "Mode: " + (restoreMode ? "RS" : "RB"),
            "Active mode: " + modeName + " (/co " + verb + ")\nClick to switch between Rollback & Restore",
            bx, r1, w, ah, restoreMode ? Tone.SUCCESS : Tone.DANGER,
            () -> restoreMode = !restoreMode
        ));
        bx += w + gap;

        this.pills.add(new Pill(
            prev ? "#preview: ON" : "#preview: OFF",
            prev ? "#preview toggle is ON\nClick to switch OFF" : "#preview toggle is OFF\nClick to switch ON (safe preview)",
            bx, r1, w, ah, prev ? Tone.ACCENT : Tone.NORMAL,
            () -> { cfg.dockPreview = !cfg.dockPreview; cfg.save(); }
        ));
        bx += w + gap;

        this.pills.add(new Pill(
            prev ? ("Preview " + (restoreMode ? "RS" : "RB")) : modeName,
            "LClick: Run /" + cmd + "\nRClick: Fill in chat",
            bx, r1, w, ah, prev ? Tone.ACCENT : (restoreMode ? Tone.SUCCESS : Tone.DANGER),
            () -> sendCommand(cmd),
            () -> Mc.setScreen(new ChatScreen("/" + cmd, false))
        ));
        bx += w + gap;

        this.pills.add(new Pill("Copy Cmd", "Copy /" + cmd, bx, r1, w4, ah, Tone.NORMAL, () -> copyText("/" + cmd)));

        int r2 = r1 + 22;
        bx = x + 4;
        this.pills.add(new Pill("Apply", "LClick: Run /co apply\nRClick: Fill in chat", bx, r2, w, ah, Tone.SUCCESS,
            () -> sendCommand("co apply"), () -> Mc.setScreen(new ChatScreen("/co apply", false))));
        bx += w + gap;
        this.pills.add(new Pill("Cancel", "LClick: Run /co cancel\nRClick: Fill in chat", bx, r2, w, ah, Tone.DANGER, () -> sendCommand("co cancel"), () -> Mc.setScreen(new ChatScreen("/co cancel", false))));
        bx += w + gap;
        this.pills.add(new Pill("Undo", "LClick: Run /co undo\nRClick: Fill in chat", bx, r2, w, ah, Tone.NORMAL,
            () -> sendCommand("co undo"), () -> Mc.setScreen(new ChatScreen("/co undo", false))));
        bx += w + gap;
        this.pills.add(new Pill("Full Form", "Open full " + modeName + " GUI prefilled", bx, r2, w4, ah, Tone.NORMAL,
            () -> Mc.setScreen((restoreMode ? new RestoreScreen(this.parent) : new RollbackScreen(this.parent))
                .prefill(selectedPlayer, activeTime(), activeRadius()))));
    }

    private void buildToolsTabPills(int x, int bodyY, int avail, int gap) {
        Config cfg = Config.get();
        int r1 = bodyY + 4;
        int ah = 18;
        int w = (avail - gap * 2) / 3;
        int w3 = avail - (w * 2 + gap * 2);
        int bx = x + 4;

        boolean inspOn = CoreProtectGui.isInspectorEnabled();
        this.pills.add(new Pill(
            inspOn ? "Inspect: ON" : "Inspect (/co i)",
            "LClick: Toggle /co i\nRClick: Fill in chat",
            bx, r1, w, ah, inspOn ? Tone.SUCCESS : Tone.NORMAL, () -> sendCommand("co i"),
            () -> Mc.setScreen(new ChatScreen("/co i", false))
        ));
        bx += w + gap;
        this.pills.add(new Pill(
            cfg.autoInspect ? "Auto /co i: ON" : "Auto /co i: OFF",
            cfg.autoInspect
                ? "Auto /co i on join: ON\nAutomatically runs /co i when joining a server.\nClick to disable."
                : "Auto /co i on join: OFF\nClick to automatically run /co i when joining a server.",
            bx, r1, w, ah, cfg.autoInspect ? Tone.SUCCESS : Tone.NORMAL,
            () -> {
                cfg.autoInspect = !cfg.autoInspect;
                cfg.save();
                if (cfg.autoInspect && !CoreProtectGui.isInspectorEnabled()) {
                    sendCommand("co i on");
                }
            }
        ));
        bx += w + gap;
        this.pills.add(new Pill("Near (/co near)", "Lookup nearby block changes\nLClick: Run /co near\nRClick: Fill in chat", bx, r1, w3, ah, Tone.NORMAL, () -> sendCommand("co near"), () -> Mc.setScreen(new ChatScreen("/co near", false))));

        int r2 = r1 + 22;
        bx = x + 4;
        this.pills.add(new Pill("Full Table", "Open full CoreProtectGUI table", bx, r2, w, ah, Tone.ACCENT, CoreProtectGui::openLastOrHistory));
        bx += w + gap;
        this.pills.add(new Pill("Commands", "Open all CoreProtect commands", bx, r2, w, ah, Tone.NORMAL, () -> Mc.setScreen(new CommandsScreen(this.parent))));
        bx += w + gap;
        this.pills.add(new Pill("Status", "LClick: Run /co status\nRClick: Fill in chat", bx, r2, w3, ah, Tone.NORMAL, () -> sendCommand("co status"), () -> Mc.setScreen(new ChatScreen("/co status", false))));
    }

    private String currentSelectedActor(Lookup lookup) {
        if (lookup != null && !lookup.rows().isEmpty()) {
            java.util.List<String> actors = actorsOf(lookup, effectiveRows(lookup, this.selectedRowIdx));
            if (!actors.isEmpty()) {
                return String.join(",", actors);
            }
        }
        return selectedPlayer == null ? "" : selectedPlayer;
    }

    private static String trim(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    private static void sendCommand(String cmd) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null) {
            mc.getConnection().sendCommand(cmd);
        }
    }

    private static void copyText(String text) {
        Minecraft.getInstance().keyboardHandler.setClipboard(text);
        CoreProtectGui.notice("Copied: " + text);
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (!CoreProtectGui.isDockAllowed()) {
            return;
        }
        Config cfg = Config.get();
        int desiredW = dockWidth(this.screenW);
        if (this.getWidth() != desiredW) {
            this.setWidth(desiredW);
            this.setX(clampX(this.getX(), this.screenW, desiredW));
        }
        int desiredH = computeHeight();
        if (this.getHeight() != desiredH) {
            this.setHeight(desiredH);
        }
        // Every frame: changing the scale makes the dock taller on screen without changing its height here.
        this.setY(clampY(this.getY(), this.screenH, desiredH));
        this.rebuildPills();

        int x = this.getX();
        int y = this.getY();
        int w = this.getWidth();
        int h = this.getHeight();
        float s = uiScale();
        int lmx = (int)Math.floor(toLocalX(mouseX));
        int lmy = (int)Math.floor(toLocalY(mouseY));
        Font font = Minecraft.getInstance().font;
        Theme t = Theme.now();

        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(s, s);
        graphics.pose().translate(-x, -y);

        // Native CoreProtectGUI themed panel (Modern / Atlas / Classic / High Contrast)
        boolean boxLook = boxLook(t);
        int rows = CoreProtectGui.lastRowCount();
        if (cfg.chatDockCollapsed) {
            boolean hov = this.isMouseOver(mouseX, mouseY);
            // The small square is the same in every theme, so it lines up with the TFM ones.
            BoxLook.tile(graphics, x, y, COMPACT_SIZE, compactIcon(), BOX_ACCENT, hov, false);
            if (CoreProtectGui.isInspectorEnabled()) {
                BoxLook.light(graphics, x, y, 0xFF3FC46F);
            }
            if (rows > 0) {
                BoxLook.badge(graphics, font, x, y, COMPACT_SIZE, rows > 99 ? "99+" : String.valueOf(rows), 0xFF2F78A8);
            }
            graphics.pose().popMatrix();
            if (hov) {
                String tip = "CoreProtect" + (rows > 0 ? (" · " + rows + " rows") : "")
                    + (CoreProtectGui.isInspectorEnabled() ? " · /co i ON" : "")
                    + "\nClick to open · Drag to move";
                int tipY = (y + h + 32 < this.screenH) ? (y + h + 12) : Math.max(12, y - 12);
                Draw.tooltipNow(graphics, font, Component.literal(tip), mouseX, tipY);
            }
            return;
        }

        String title = "CoreProtect";
        if (boxLook) {
            BoxLook.panel(graphics, x, y, w, h, 0);
            BoxLook.header(graphics, font, x, y, w, HEADER_H, compactIcon(), title, BOX_ACCENT);
        } else {
            if (t.textured()) {
                Atlas.panel(graphics, x, y, x + w, y + h);
            } else {
                Draw.rounded(graphics, x - 1, y - 1, x + w + 1, y + h + 1, 1, t.edge());
                graphics.fill(x, y, x + w, y + h, t.panel);
                graphics.fill(x, y, x + w, y + 1, t.highlight());
            }
            graphics.fill(x + 4, y + HEADER_H, x + w - 4, y + HEADER_H + 1, t.divider());
            graphics.text(font, title, x + 6, y + 5, t.text, t.shadow());
        }

        String hoveredTip = null;
        for (Pill p : this.pills) {
            boolean hit = p.hit(lmx, lmy);
            if (!this.rowPills.contains(p)) {
                drawPill(graphics, font, t, p, hit);
            }
            if (hit && p.tooltip != null && !p.tooltip.isEmpty()) {
                hoveredTip = p.tooltip;
            }
        }

        if (!cfg.chatDockCollapsed) {
            int bodyY = y + HEADER_H + TABS_H + 2;
            if (activeTab == 0) {
                hoveredTip = renderRowsBody(graphics, font, t, x, bodyY, w, lmx, lmy, hoveredTip);
            } else if (activeTab == 1) {
                drawPlayerInputBox(graphics, font, t, lmx, lmy);
                String preview = "/" + buildCmd("l", selectedPlayer, false);
                graphics.text(font, font.plainSubstrByWidth(preview, w - 12), x + 6, bodyY + 70, t.muted, t.shadow());
            } else if (activeTab == 2) {
                drawPlayerInputBox(graphics, font, t, lmx, lmy);
                String preview = "/" + buildCmd(restoreMode ? "rs" : "rb", selectedPlayer, activePreview());
                graphics.text(font, font.plainSubstrByWidth(preview, w - 12), x + 6, bodyY + 92, restoreMode ? t.added : t.muted, t.shadow());
            }

            if (this.playerDropdownOpen && (activeTab == 1 || activeTab == 2)) {
                renderPlayerDropdown(graphics, font, t, lmx, lmy);
                hoveredTip = null;
            }
        }

        if (!cfg.chatDockCollapsed) {
            boolean gripHover = lmx >= x + w - 14 && lmx <= x + w && lmy >= y + h - 14 && lmy <= y + h;
            BoxLook.grip(graphics, x + w, y + h, (this.resizing || gripHover) ? t.accentSolid() : boxLook ? 0xFF7E8B9D : t.muted);
            if (gripHover && hoveredTip == null) {
                hoveredTip = "Drag corner to resize dock (" + w + "px, " + maxVisibleRows() + " rows)";
            }
        }

        graphics.pose().popMatrix();

        if (hoveredTip != null) {
            int sh = Math.round(h * s);
            int sw = Math.round(w * s);
            int tipY = (y + sh + 46 < this.screenH) ? (y + sh + 14) : Math.max(14, y - 14);
            Draw.tooltipNow(graphics, font, Component.literal(keyTip(hoveredTip)), Math.min(mouseX, x + sw - 120), tipY);
        }
    }

    private String renderRowsBody(GuiGraphicsExtractor graphics, Font font, Theme t, int x, int bodyY, int w, int mouseX, int mouseY, String hoveredTip) {
        Lookup lookup = CoreProtectGui.lastLookup();
        int actIconX = x + 6;
        int headX = actIconX + 18;
        int playerNameX = headX + 19;
        boolean narrow = w < 320;
        int itemIconX = x + (narrow ? 96 : Math.min(200, Math.max(128, w * 36 / 100)));
        int itemNameX = itemIconX + 19;
        int whenRightX = x + w - 6 - (this.rowPills.isEmpty() ? 0 : TP_W + 5);
        int qtyRightX = whenRightX - (narrow ? 2 : 70);

        // Subtle column header with hairline rule
        graphics.fill(x + 4, bodyY + COL_HDR_H - 1, x + w - 4, bodyY + COL_HDR_H, t.rule());
        graphics.text(font, "Player", playerNameX, bodyY + 2, t.muted, t.shadow());
        graphics.text(font, "Item", itemNameX, bodyY + 2, t.muted, t.shadow());
        String qtyHdr = "Qty";
        graphics.text(font, qtyHdr, qtyRightX - font.width(qtyHdr), bodyY + 2, t.muted, t.shadow());
        String whenHdr = "When";
        if (!narrow) graphics.text(font, whenHdr, whenRightX - font.width(whenHdr), bodyY + 2, t.muted, t.shadow());

        int rowsTop = bodyY + COL_HDR_H + 2;
        if (lookup == null || lookup.rows().isEmpty()) {
            graphics.text(font, "No lookup yet — click /co i in header", x + 6, rowsTop + 5, t.muted, t.shadow());
            return hoveredTip;
        }

        List<Row> list = lookup.rows();
        this.selectedRowIdx = Math.clamp(this.selectedRowIdx, 0, list.size() - 1);
        int maxVis = maxVisibleRows();
        int maxScroll = Math.max(0, list.size() - maxVis);
        if (this.scrollOffset > maxScroll) this.scrollOffset = maxScroll;
        int visible = Math.min(list.size(), maxVis);

        for (int i = 0; i < visible; i++) {
            int idx = this.scrollOffset + i;
            if (idx >= list.size()) break;
            Row row = list.get(idx);
            LogEntry e = row.entry();
            int ry = rowsTop + i * ROW_H;
            int textY = ry + 6;
            boolean selected = isRowSelected(lookup, idx, this.selectedRowIdx);
            boolean hovered = mouseX >= x + 3 && mouseX < x + w - 3 && mouseY >= ry && mouseY < ry + ROW_H;

            int actCol = ActionColours.of(e);
            if (selected) {
                Draw.rounded(graphics, x + 3, ry, x + w - 3, ry + ROW_H, boxLook(t) ? 0 : 2, boxLook(t) ? 0xFF243448 : t.hover());
                graphics.fill(x + 3, ry, x + 5, ry + ROW_H, boxLook(t) ? BOX_ACCENT : t.accentSolid());
            } else if (hovered) {
                Draw.rounded(graphics, x + 3, ry, x + w - 3, ry + ROW_H, boxLook(t) ? 0 : 2, boxLook(t) ? 0xFF343C48 : t.rowHover);
            } else if (boxLook(t)) {
                graphics.fill(x + 3, ry, x + w - 3, ry + ROW_H, i % 2 == 0 ? 0xFF1C2028 : 0xFF14171D);
            } else if (i % 2 == 1 && t.rowAlt != 0) {
                graphics.fill(x + 3, ry, x + w - 3, ry + ROW_H, t.rowAlt);
            }

            Icons.drawAction(graphics, e.verb(), Icons.shapeFor(e), actIconX, ry + 3, actCol, 14);

            String actor = e.cleanActor();
            if (e.isContainer() || e.isCreature()) {
                ItemStack cIcon = Names.containerIcon(actor);
                if (cIcon != null && !cIcon.isEmpty()) {
                    graphics.item(cIcon, headX, ry + 2);
                }
            } else {
                PlayerSkin skin = Skins.skin(actor);
                PlayerFaceExtractor.extractRenderState(graphics, skin, headX, ry + 2, 16);
            }

            String who = e.isCreature() ? Names.display(actor).getString() : actor;
            int maxActorW = Math.max(24, itemIconX - playerNameX - 6);
            graphics.text(font, font.plainSubstrByWidth(who, maxActorW), playerNameX, textY, t.text, t.shadow());

            // With a location, the name moves up and the coordinates go under it.
            int nameY = textY;
            if (row.hasLocation()) {
                nameY = ry + 2;
                String world = row.location().world();
                String where = row.location() + (world.isEmpty() ? "" : " " + world);
                graphics.text(font, font.plainSubstrByWidth(where, Math.max(30, whenRightX - (narrow ? 0 : font.width(row.timeAgo()) + 6) - itemNameX)), itemNameX, ry + 11, t.muted, t.shadow());
            }

            if (e.isSign()) {
                graphics.text(font, "✎", itemIconX + 4, textY, t.muted, t.shadow());
                int maxSignW = Math.max(30, qtyRightX - itemNameX - 6);
                graphics.text(font, font.plainSubstrByWidth(e.signText(), maxSignW), itemNameX, nameY, t.text, t.shadow());
            } else {
                ItemStack icon = row.icon();
                if (icon != null && !icon.isEmpty()) {
                    graphics.item(icon, itemIconX, ry + 2);
                }
                String item = row.displayName().getString();
                int maxItemW = Math.max(30, qtyRightX - itemNameX - 18);
                graphics.text(font, font.plainSubstrByWidth(item, maxItemW), itemNameX, nameY, actCol, t.shadow());
                if (e.count() > 1) {
                    String qty = "×" + e.count();
                    graphics.text(font, qty, qtyRightX - font.width(qty), nameY, t.text, t.shadow());
                }
            }

            String when = row.timeAgo();
            if (!narrow) graphics.text(font, when, whenRightX - font.width(when), textY, t.muted, t.shadow());

            if (hovered && hoveredTip == null) {
                StringBuilder tip = new StringBuilder().append(actor).append(' ').append(Names.verb(e.verb()));
                String target = row.displayName().getString();
                if (!target.isBlank()) tip.append(' ').append(target);
                if (row.hasExactTime()) tip.append('\n').append(row.exactTimeLocal());
                if (row.hasLocation()) tip.append('\n').append(row.location());
                tip.append("\nClick to select · Ctrl+Click to add more");
                String action = Rollback.action(e);
                if (action != null) {
                    tip.append("\nDouble-click: ").append(action.equals(activeAction()) ? "all actions again" : "only " + action);
                }
                tip.append(keyTip("\nRClick: Copy username"));
                hoveredTip = tip.toString();
            }
        }
        if (boxLook(t)) {
            BoxLook.scrollbar(graphics, x + w - 3, rowsTop, visible * ROW_H, visible / (double)list.size(), this.scrollOffset, maxScroll, BOX_ACCENT);
        }

        for (Pill p : this.rowPills) {
            drawPill(graphics, font, t, p, p.hit(mouseX, mouseY));
        }
        if (this.pageBoxW > 0) {
            drawPageBox(graphics, font, t, lookup, mouseX, mouseY);
            if (hoveredTip == null && hitsPageBox(mouseX, mouseY)) {
                hoveredTip = "Click, type a page number (1-" + lookup.totalPages() + ") and press Enter";
            }
        }

        int footerY = bodyY + COL_HDR_H + maxVis * ROW_H + pageBarHeight(lookup) + (activePreview() ? 64 : 44);
        String hint = "Selected: " + currentSelectedActor(lookup);
        graphics.text(font, font.plainSubstrByWidth(hint, w - 24), x + 6, footerY, t.muted, t.shadow());
        return hoveredTip;
    }

    private static void drawPill(GuiGraphicsExtractor graphics, Font font, Theme t, Pill p, boolean hover) {
        if (boxLook(t)) {
            int base = switch (p.tone) {
                case ACCENT, ACTIVE -> 0xFF2B6293;
                case DANGER -> BoxLook.RED;
                case SUCCESS -> 0xFF2A6B50;
                default -> BoxLook.BASE;
            };
            if (p.tone == Tone.TAB_ON || p.tone == Tone.TAB_OFF) {
                BoxLook.tab(graphics, font, p.x, p.y, p.w, p.h, p.label, p.tone == Tone.TAB_ON, hover, BOX_ACCENT, 0);
            } else {
                BoxLook.button(graphics, font, p.x, p.y, p.w, p.h, p.label, base, hover);
            }
            return;
        }
        int rad = t.chrome ? 3 : 0;
        if (p.tone == Tone.TAB_ON || p.tone == Tone.TAB_OFF) {
            boolean active = (p.tone == Tone.TAB_ON);
            int bg = active ? t.button : (hover ? t.hoverSoft() : 0);
            if (bg != 0) {
                Draw.rounded(graphics, p.x, p.y, p.x + p.w, p.y + p.h, rad, bg);
            }
            if (active) {
                graphics.fill(p.x + 3, p.y + p.h - 2, p.x + p.w - 3, p.y + p.h, t.accentSolid());
            }
            String text = font.plainSubstrByWidth(p.label, Math.max(6, p.w - 4));
            int tx = p.x + Math.max(2, (p.w - font.width(text)) / 2);
            int ty = p.y + (p.h - 8) / 2;
            graphics.text(font, text, tx, ty, active ? t.text : t.muted, t.shadow());
            return;
        }

        int fill = switch (p.tone) {
            case ACCENT, ACTIVE -> t.buttonActive;
            case DANGER -> 0x44000000 | (t.removed & 0x00FFFFFF);
            case SUCCESS -> 0x44000000 | (t.added & 0x00FFFFFF);
            default -> t.button;
        };
        if (t.chrome) {
            Draw.rounded(graphics, p.x, p.y, p.x + p.w, p.y + p.h, rad, fill);
            if (hover) {
                Draw.rounded(graphics, p.x, p.y, p.x + p.w, p.y + p.h, rad, t.hoverSoft());
            }
            graphics.fill(p.x + rad, p.y, p.x + p.w - rad, p.y + 1, t.highlight());
        } else {
            graphics.fill(p.x, p.y, p.x + p.w, p.y + p.h, fill);
            if (hover) {
                graphics.fill(p.x, p.y, p.x + p.w, p.y + p.h, t.hoverSoft());
            }
        }

        int textCol = (p.tone == Tone.ACCENT && !t.light()) ? 0xFFFFFFFF : t.text;
        String text = font.plainSubstrByWidth(p.label, Math.max(6, p.w - 4));
        int tx = p.x + Math.max(2, (p.w - font.width(text)) / 2);
        int ty = p.y + (p.h - 8) / 2;
        graphics.text(font, text, tx, ty, textCol, t.shadow());
    }

    private void drawPlayerInputBox(GuiGraphicsExtractor graphics, Font font, Theme t, int mouseX, int mouseY) {
        int bx = this.playerBoxX, by = this.playerBoxY, bw = this.playerBoxW, bh = this.playerBoxH;
        boolean hov = mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + bh;
        if (boxLook(t)) {
            BoxLook.field(graphics, bx, by, bw, bh, this.playerBoxFocused, hov, BOX_ACCENT);
        } else {
            int rad = t.chrome ? 3 : 0;
            int border = this.playerBoxFocused ? t.accentSolid() : (hov ? t.divider() : t.cellEdge());
            Draw.rounded(graphics, bx - 1, by - 1, bx + bw + 1, by + bh + 1, rad + 1, border);
            Draw.rounded(graphics, bx, by, bx + bw, by + bh, rad, t.light() ? 0x33FFFFFF : 0x88000000);
        }
        String val = selectedPlayer == null ? "" : selectedPlayer;
        if (val.isEmpty() && !this.playerBoxFocused) {
            graphics.text(font, font.plainSubstrByWidth("Player (type or pick v)...", bw - 8), bx + 5, by + 4, t.muted, t.shadow());
        } else {
            boolean blink = this.playerBoxFocused && ((System.currentTimeMillis() / 500L) & 1L) == 0L;
            String shown = val;
            while (font.width(shown) > bw - 12 && shown.length() > 1) {
                shown = shown.substring(1);
            }
            graphics.text(font, shown + (blink ? "_" : ""), bx + 5, by + 4, t.text, t.shadow());
        }
    }

    private void renderPlayerDropdown(GuiGraphicsExtractor graphics, Font font, Theme t, int mouseX, int mouseY) {
        List<PlayerCandidate> list = playerCandidates();
        int itemH = 16;
        int maxVis = Math.min(7, list.size());
        this.dropX = this.playerBoxX;
        this.dropY = this.playerBoxY + this.playerBoxH + 2;
        this.dropW = this.playerBoxW + 21;
        this.dropH = maxVis * itemH + 4;
        int maxScroll = Math.max(0, list.size() - maxVis);
        if (this.dropdownScroll > maxScroll) this.dropdownScroll = maxScroll;

        if (boxLook(t)) {
            BoxLook.panel(graphics, this.dropX, this.dropY, this.dropW, this.dropH, 0);
        } else {
            int rad = t.chrome ? 3 : 0;
            Draw.rounded(graphics, this.dropX - 1, this.dropY - 1, this.dropX + this.dropW + 1, this.dropY + this.dropH + 1, rad + 1, t.edge());
            Draw.rounded(graphics, this.dropX, this.dropY, this.dropX + this.dropW, this.dropY + this.dropH, rad, t.overlay);
        }

        for (int i = 0; i < maxVis; i++) {
            int idx = this.dropdownScroll + i;
            if (idx >= list.size()) break;
            PlayerCandidate c = list.get(idx);
            int iy = this.dropY + 2 + i * itemH;
            boolean hov = mouseX >= this.dropX && mouseX < this.dropX + this.dropW && mouseY >= iy && mouseY < iy + itemH;
            if (hov) {
                Draw.rounded(graphics, this.dropX + 2, iy, this.dropX + this.dropW - 2, iy + itemH, 2, t.hover());
            }
            int tx = this.dropX + 5;
            if (!c.name.isEmpty()) {
                PlayerSkin skin = Skins.skin(c.name);
                PlayerFaceExtractor.extractRenderState(graphics, skin, tx, iy + 2, 12);
                tx += 16;
            }
            String label = c.name.isEmpty() ? "(Any / Clear)" : c.name;
            int tagW = font.width(c.tag) + 6;
            graphics.text(font, font.plainSubstrByWidth(label, Math.max(30, this.dropW - (tx - this.dropX) - tagW)), tx, iy + 4, t.text, t.shadow());
            graphics.text(font, c.tag, this.dropX + this.dropW - font.width(c.tag) - 5, iy + 4, c.tagCol, t.shadow());
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!CoreProtectGui.isDockAllowed()) {
            return false;
        }
        double lmx = toLocalX(mouseX);
        double lmy = toLocalY(mouseY);
        if (this.playerDropdownOpen && (activeTab == 1 || activeTab == 2)
            && lmx >= this.dropX && lmx < this.dropX + this.dropW
            && lmy >= this.dropY && lmy < this.dropY + this.dropH) {
            List<PlayerCandidate> list = playerCandidates();
            int maxScroll = Math.max(0, list.size() - 7);
            this.dropdownScroll = Math.max(0, Math.min(maxScroll, this.dropdownScroll + (scrollY > 0 ? -1 : 1)));
            return true;
        }
        if (!this.isMouseOver(mouseX, mouseY) || Config.get().chatDockCollapsed || activeTab != 0) {
            return false;
        }
        Lookup lookup = CoreProtectGui.lastLookup();
        int maxVis = maxVisibleRows();
        if (lookup == null || lookup.rows().size() <= maxVis) {
            return false;
        }
        int maxScroll = lookup.rows().size() - maxVis;
        this.scrollOffset = Math.max(0, Math.min(maxScroll, this.scrollOffset + (scrollY > 0 ? -1 : 1)));
        return true;
    }

    private void restoreChatFocus() {
        this.playerBoxFocused = false;
        this.pageBoxFocused = false;
        if (this.parent != null) {
            for (GuiEventListener child : this.parent.children()) {
                if (child instanceof EditBox box) {
                    this.parent.setFocused(box);
                    return;
                }
            }
        }
    }

    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused && isTyping());
        if (focused && !isTyping()) {
            restoreChatFocus();
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (!CoreProtectGui.isDockAllowed()) {
            return false;
        }
        double smx = event.x();
        double smy = event.y();
        double mx = toLocalX(smx);
        double my = toLocalY(smy);

        // Handle click inside open Player Dropdown first (even if it extends below dock bounds!)
        if (this.playerDropdownOpen && (activeTab == 1 || activeTab == 2)
            && mx >= this.dropX && mx < this.dropX + this.dropW
            && my >= this.dropY && my < this.dropY + this.dropH) {
            List<PlayerCandidate> list = playerCandidates();
            int rel = (int)((my - (this.dropY + 2)) / 16);
            int idx = this.dropdownScroll + rel;
            if (rel >= 0 && idx < list.size()) {
                selectedPlayer = list.get(idx).name;
                this.playerDropdownOpen = false;
                restoreChatFocus();
                return true;
            }
        }

        if (!this.isMouseOver(smx, smy)) {
            this.playerBoxFocused = false;
            this.pageBoxFocused = false;
            this.playerDropdownOpen = false;
            return false;
        }
        if (Config.get().chatDockCollapsed) {
            this.dragging = true;
            this.dragMoved = false;
            this.dragStartX = smx;
            this.dragStartY = smy;
            this.dragOffX = smx - this.getX();
            this.dragOffY = smy - this.getY();
            restoreChatFocus();
            return true;
        }
        boolean right = isSecondaryClick(event);
        this.rebuildPills();

        // Click inside editable Player input box
        if (!Config.get().chatDockCollapsed && (activeTab == 1 || activeTab == 2)
            && mx >= this.playerBoxX && mx < this.playerBoxX + this.playerBoxW
            && my >= this.playerBoxY && my < this.playerBoxY + this.playerBoxH) {
            if (right) {
                selectedPlayer = "";
            }
            this.playerBoxFocused = true;
            this.parent.setFocused(this);
            return true;
        }
        if (hitsPageBox(mx, my)) {
            this.pageText = "";
            this.pageBoxFocused = true;
            this.parent.setFocused(this);
            return true;
        }
        restoreChatFocus();

        for (Pill p : this.pills) {
            if (p.hit(mx, my)) {
                (right ? p.rightAction : p.leftAction).run();
                restoreChatFocus();
                return true;
            }
        }
        this.playerDropdownOpen = false;
        if (!Config.get().chatDockCollapsed
            && mx >= this.getX() + this.getWidth() - 14 && mx <= this.getX() + this.getWidth()
            && my >= this.getY() + this.getHeight() - 14 && my <= this.getY() + this.getHeight()) {
            this.resizing = true;
            this.resizeStartX = smx;
            this.resizeStartY = smy;
            this.resizeStartW = this.getWidth();
            this.resizeStartRows = maxVisibleRows();
            this.resizeStartH = this.getHeight();
            this.resizeStartScale = uiScale();
            return true;
        }
        if (my >= this.getY() && my < this.getY() + HEADER_H) {
            this.dragging = true;
            this.dragMoved = false;
            this.dragStartX = smx;
            this.dragStartY = smy;
            this.dragOffX = smx - this.getX();
            this.dragOffY = smy - this.getY();
            return true;
        }
        if (!Config.get().chatDockCollapsed && activeTab == 0) {
            Lookup lookup = CoreProtectGui.lastLookup();
            int listTop = this.getY() + HEADER_H + TABS_H + COL_HDR_H + 4;
            if (lookup != null && !lookup.rows().isEmpty() && my >= listTop) {
                int rel = (int)((my - listTop) / ROW_H);
                int idx = this.scrollOffset + rel;
                if (rel >= 0 && rel < maxVisibleRows() && idx < lookup.rows().size()) {
                    LogEntry clicked = lookup.rows().get(idx).entry();
                    if (right) {
                        if (clicked.actor() != null && !clicked.actor().isBlank()) copyText(clicked.actor());
                        return true;
                    }
                    // Ctrl (Cmd on macOS) adds or removes a row; a plain click selects just that one.
                    boolean additive = event.hasControlDown();
                    syncSelectionLookup(lookup);
                    if (additive) {
                        if (selectedRows.isEmpty()) {
                            selectedRows.add(Math.clamp(this.selectedRowIdx, 0, lookup.rows().size() - 1));
                        }
                        if (!selectedRows.remove(idx)) {
                            selectedRows.add(idx);
                        } else if (selectedRows.isEmpty()) {
                            selectedRows.add(idx);
                        }
                    } else {
                        selectedRows.clear();
                        selectedRows.add(idx);
                    }
                    this.selectedRowIdx = idx;
                    applySelection(lookup, idx);
                    // A double click filters by the row's action, and another one goes back to all.
                    String action = Rollback.action(clicked);
                    if (doubled && !additive && action != null) {
                        Config cfg = Config.get();
                        cfg.dockAction = action.equals(activeAction()) ? "" : action;
                        cfg.save();
                    }
                    return true;
                }
            }
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (!CoreProtectGui.isDockAllowed()) {
            return false;
        }
        if (this.resizing) {
            Config cfg = Config.get();
            // Width and height drag separately. A sideways drag that wobbles doesn't change the height.
            double dx = event.x() - this.resizeStartX;
            double dy = event.y() - this.resizeStartY;
            boolean tall = activeTab == 0 && Math.abs(dy) > 3;
            int minH = this.resizeStartH - (this.resizeStartRows - MIN_ROWS) * ROW_H;
            BoxLook.Resized r = BoxLook.resize(this.resizeStartScale, this.resizeStartW, this.resizeStartH, dx, tall ? dy : 0, MIN_W, minH, tall);
            cfg.chatDockScale = r.scale();
            cfg.chatDockW = r.w();
            if (tall) {
                int rows = this.resizeStartRows + Math.round((r.h() - this.resizeStartH) / (float) ROW_H);
                int fits = this.resizeStartRows + (int) Math.floor((this.screenH / r.scale() - this.resizeStartH) / ROW_H);
                cfg.chatDockRows = Math.max(MIN_ROWS, Math.min(rows, fits));
            }
            this.setWidth(dockWidth(this.screenW));
            this.setHeight(computeHeight());
            this.setY(clampY(this.getY(), this.screenH, this.getHeight()));
            return true;
        }
        if (!this.dragging) {
            return false;
        }
        if (Math.hypot(event.x() - this.dragStartX, event.y() - this.dragStartY) > 3.0) {
            this.dragMoved = true;
        }
        int nx = clampX((int)Math.round(event.x() - this.dragOffX), this.screenW, this.getWidth());
        int ny = clampY((int)Math.round(event.y() - this.dragOffY), this.screenH, this.getHeight());
        this.setX(nx);
        this.setY(ny);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (!CoreProtectGui.isDockAllowed()) {
            return false;
        }
        if (this.resizing) {
            this.resizing = false;
            Config.get().save();
            return true;
        }
        if (this.dragging) {
            this.dragging = false;
            Config cfg = Config.get();
            if (cfg.chatDockCollapsed && !this.dragMoved) {
                cfg.chatDockCollapsed = false;
                this.setWidth(dockWidth(this.screenW));
                this.setHeight(computeHeight());
                this.setX(clampX(this.getX(), this.screenW, this.getWidth()));
                this.setY(clampY(this.getY(), this.screenH, this.getHeight()));
            }
            cfg.chatDockX = this.getX();
            cfg.chatDockY = this.getY();
            cfg.save();
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (!CoreProtectGui.isDockAllowed()) {
            return false;
        }
        if (this.pageBoxFocused) {
            return pageKeyPressed(event.key());
        }
        if (!this.playerBoxFocused) {
            return false;
        }
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE || key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            this.playerDropdownOpen = false;
            restoreChatFocus();
            return true;
        }
        if (key == InputConstants.KEY_BACKSPACE) {
            if (selectedPlayer != null && !selectedPlayer.isEmpty()) {
                selectedPlayer = selectedPlayer.substring(0, selectedPlayer.length() - 1);
            }
            return true;
        }
        if (event.hasControlDown() && key == InputConstants.KEY_V) {
            String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
            if (clip != null && !clip.isEmpty()) {
                String clean = clip.strip().replaceAll("\\s+", "");
                String cur = selectedPlayer == null ? "" : selectedPlayer;
                selectedPlayer = (cur + clean).substring(0, Math.min(32, cur.length() + clean.length()));
            }
            return true;
        }
        if (event.hasControlDown() && key == InputConstants.KEY_A) {
            selectedPlayer = "";
            return true;
        }
        return true;
    }

    private boolean pageKeyPressed(int key) {
        boolean enter = key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER;
        if (enter || key == InputConstants.KEY_ESCAPE) {
            Lookup lookup = CoreProtectGui.lastLookup();
            if (enter && lookup != null && !this.pageText.isEmpty()) {
                goToPage(lookup, Integer.parseInt(this.pageText));
            }
            restoreChatFocus();
        } else if (key == InputConstants.KEY_BACKSPACE && !this.pageText.isEmpty()) {
            this.pageText = this.pageText.substring(0, this.pageText.length() - 1);
        }
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (!CoreProtectGui.isDockAllowed()) {
            return false;
        }
        if (this.pageBoxFocused) {
            int digit = event.codepoint();
            if (digit >= '0' && digit <= '9' && this.pageText.length() < 6) {
                this.pageText += (char)digit;
            }
            return true;
        }
        if (!this.playerBoxFocused) {
            return false;
        }
        int cp = event.codepoint();
        if (cp >= 33 && cp != 127) {
            String cur = selectedPlayer == null ? "" : selectedPlayer;
            if (cur.length() < 32) {
                selectedPlayer = cur + Character.toString(cp);
            }
        }
        return true;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
    }
}
