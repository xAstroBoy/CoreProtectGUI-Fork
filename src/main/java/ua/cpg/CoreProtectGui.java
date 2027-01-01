package ua.cpg;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.InputConstants.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping.Category;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.ClickEvent.RunCommand;
import net.minecraft.network.chat.HoverEvent.ShowItem;
import net.minecraft.network.chat.HoverEvent.ShowText;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CoreProtectGui {
    public static final String MOD_ID = "coreprotectgui";
    private static final Logger LOGGER = LoggerFactory.getLogger("coreprotectgui");
    private static final boolean DEBUG = Boolean.getBoolean("cpg.debug");
    private static final int CAPTURE_TIMEOUT_TICKS = 60;
    private static final long DUPLICATE_WINDOW_MILLIS = 15000L;
    private static final Pattern TIMESTAMP = Pattern.compile("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}(\\s+\\S+)?");
    private static final Pattern DIGITS = Pattern.compile("\\d+");
    private static final String[] FORWARD_ARROWS = new String[]{"▶", "►", "▸", "»", "→"};
    private static final String[] BACK_ARROWS = new String[]{"◀", "◄", "◂", "«", "←"};
    private static final int FOOTER_GRACE_TICKS = 6;
    static GameHost host = GameHost.REAL;
    private static Lookup capturing;
    private static Lookup lastFinished;
    private static int idleTicks;
    private static int graceTicks;
    private static long lastFinishedAt;
    private static boolean expectingHelp;
    private static List<String> helpLines;
    private static int helpIdleTicks;
    private static final int HELP_TIMEOUT_TICKS = 20;
    private static final int RESULT_WAIT_TICKS = 200;
    private static int expectingResultTicks;
    private static int ignoreStatusTicks;
    private static boolean inspectorEnabled;
    private static boolean dockRevealed;
    private static String autoInspectServer;
    private static int autoInspectDelay;
    private static String expectedCommand = "";
    private static List<String> replyLines;
    private static boolean bareReply;
    private static boolean replyShown;
    private static int replyIdleTicks;
    private static final int REPLY_QUIET_TICKS = 40;
    private static final int BARE_REPLY_QUIET_TICKS = 3;
    private static String sentLookup;
    private static long sentLookupAt;
    private static final long SENT_LOOKUP_MILLIS = 10000L;
    private static final Pattern LOOKUP_COMMAND = Pattern.compile("^(co|core|coreprotect)\\s+(l|lookup|near)\\b.*", 2);
    private static final Pattern CO_COMMAND = Pattern.compile("^(co|core|coreprotect)(\\s.*)?$", 2);
    private static final Pattern STATUS_COMMAND = Pattern.compile("^(co|core|coreprotect)\\s+(status|stats|version)(\\s.*)?$", 2);
    private static final Pattern PAGE_TURN = Pattern.compile("^(co|core|coreprotect)\\s+(l|lookup|page)\\s+\\d+(:\\d+)?\\s*$", 2);
    private static KeyMapping openKey;
    private static KeyMapping inspectKey;
    private static KeyMapping nearKey;
    private static KeyMapping commandsKey;
    private static KeyMapping lookupKey;
    private static KeyMapping rollbackKey;
    private static KeyMapping restoreKey;
    private static KeyMapping purgeKey;
    private static final Category CATEGORY = Category.register(Identifier.fromNamespaceAndPath("coreprotectgui", "main"));
    private static final Structure.Registry REGISTRY = new Structure.Registry() {
        @Override
        public boolean isEntity(String id) {
            return Names.isEntity(id);
        }

        @Override
        public boolean isKnown(String id) {
            return Names.isKnown(id);
        }
    };
    private static final int SKIN_SWEEP_TICKS = 200;
    private static int skinTicks;
    private static final long SLOW_THRESHOLD_MS = 20L;
    private static String lastFinishedServer;
    private static PageSet pages;

    static void expectHelp() {
        Recorder.help();
        expectingHelp = true;
    }

    static boolean isLookupCommand(String command) {
        if (command == null) {
            return false;
        }

        String bare = command.strip().replaceFirst("^/+", "");
        return LOOKUP_COMMAND.matcher(bare).matches() && !PAGE_TURN.matcher(bare).matches();
    }

    public static boolean isNonIntrusive() {
        return Config.get().nonIntrusiveMode;
    }

    public static boolean isInspectorEnabled() {
        return inspectorEnabled;
    }

    /**
     * With "Dock follows inspector" on, the chat dock is hidden while /co i is off.
     * Turning /co i on keeps it hidden until a block has actually been inspected.
     */
    public static boolean isDockAllowed() {
        return !Config.get().dockFollowsInspector || inspectorEnabled && dockRevealed;
    }

    private static void noteInspect(Lookup lookup) {
        if (inspectorEnabled && lookup != null && lookup.header() != null && lookup.header().located()) {
            dockRevealed = true;
        }
    }

    public static int lastRowCount() {
        Lookup cur = lastLookup();
        return cur != null ? cur.rows().size() : 0;
    }

    public static Lookup lastLookup() {
        // While the dock loads a page, the old one stays up until the new one is complete.
        if (capturing != null && lastFinished != null && ChatDockOverlay.isLoading()) {
            return lastFinished;
        }

        return capturing != null ? capturing : lastFinished;
    }

    public static void openLastOrHistory() {
        if (lastFinished != null) {
            host.openTable(lastFinished, lastFinished.looksUnreadable() ? ViewMode.RAW : ViewMode.LIST);
        } else {
            Mc.setScreen(new CommandsScreen(null));
        }
    }

    public static void commandSent(String command) {
        String bare = command == null ? "" : command.strip().replaceFirst("^/+", "");
        if (STATUS_COMMAND.matcher(bare).matches()) {
            ignoreStatusTicks = 100;
            sentLookup = null;
            expectingResultTicks = 0;
            bareReply = false;
            replyLines = null;
            return;
        }
        if (isLookupCommand(command)) {
            sentLookup = bare;
            sentLookupAt = host.nowMillis();
        } else if (command != null && CO_COMMAND.matcher(bare).matches()) {
            sentLookup = null;
        }
    }

    static void expectResult(String command) {
        String bare = command == null ? "" : command.strip().replaceFirst("^/+", "");
        if (STATUS_COMMAND.matcher(bare).matches()) {
            ignoreStatusTicks = 100;
            expectingResultTicks = 0;
            bareReply = false;
            replyLines = null;
            return;
        }
        Recorder.expect(command);
        expectingResultTicks = 200;
        expectedCommand = command == null ? "" : command;
        replyShown = false;
        replyLines = null;
        bareReply = false;
        replyIdleTicks = 0;
    }

    private CoreProtectGui() {
    }

    public static void registerKeys(Consumer<KeyMapping> register) {
        openKey = key(register, "key.cpg.open", 14);
        inspectKey = unbound(register, "key.cpg.inspect");
        nearKey = unbound(register, "key.cpg.near");
        commandsKey = unbound(register, "key.cpg.commands");
        lookupKey = unbound(register, "key.cpg.lookup");
        rollbackKey = unbound(register, "key.cpg.rollback");
        restoreKey = unbound(register, "key.cpg.restore");
        purgeKey = unbound(register, "key.cpg.purge");
    }

    private static KeyMapping unbound(Consumer<KeyMapping> register, String translationKey) {
        return key(register, translationKey, InputConstants.UNKNOWN.getValue());
    }

    private static KeyMapping key(Consumer<KeyMapping> register, String translationKey, int code) {
        KeyMapping key = new KeyMapping(translationKey, Type.KEYBOARD, code, CATEGORY);
        register.accept(key);
        return key;
    }

    public static boolean onGameMessage(Component message, boolean overlay) {
        Recorder.message(message, overlay);
        return Telemetry.guardValue("chat", () -> handleGameMessage(message, overlay));
    }

    /** Part of a block inspection, which can come in while the dock waits for its own lookup. */
    private static boolean isInspectLine(String cleaned) {
        CoProtParser.Header header = CoProtParser.parseHeader(cleaned);
        if (header == null && capturing != null) {
            header = capturing.header();
        }

        return header != null && header.located();
    }

    private static boolean handleGameMessage(Component message, boolean overlay) {
        if (overlay) {
            return true;
        }

        String cleaned = CoProtParser.clean(message.getString());
        if (cleaned.isEmpty()) {
            return true;
        }

        boolean suppress = Config.get().suppressChat && (!isNonIntrusive() || ChatDockOverlay.hidesChat() && !isInspectLine(cleaned));
        if (cleaned.contains("Database busy") && host.screen() instanceof LiveTable table && table.databaseBusy()) {
            debug(message, cleaned);
            return !suppress;
        }

        if (helpLines != null) {
            debug(message, cleaned);
            helpLines.add(cleaned);
            helpIdleTicks = 0;
            return !suppress;
        }

        if (expectingHelp && CoProtParser.parseHeader(cleaned) != null) {
            debug(message, cleaned);
            expectingHelp = false;
            helpLines = new ArrayList<>();
            helpLines.add(cleaned);
            helpIdleTicks = 0;
            return !suppress;
        }

        if (bareReply) {
            if (cleaned.startsWith("Version: CoreProtect") || cleaned.startsWith("License:") || cleaned.startsWith("Database: Using")) {
                bareReply = false;
                replyLines = null;
                replyIdleTicks = 0;
                ignoreStatusTicks = 100;
                return true;
            }
            if (CoProtParser.parseHeader(cleaned) == null) {
                collectReply(cleaned);
                return false;
            }

            showReply();
        }

        boolean asked = expectingResultTicks > 0 && !replyShown;
        if (!CoProtParser.isBanner(cleaned)) {
            CoProtParser.Header header = CoProtParser.parseHeader(cleaned);
            if (header != null) {
                debug(message, cleaned);
                if (capturing != null) {
                    finish();
                }

                capturing = new Lookup(header);
                capturing.addRaw(cleaned, true);
                idleTicks = 0;
                graceTicks = 0;
                openLiveFor(capturing);
                return !suppress;
            } else {
                if (capturing != null) {
                    CoProtParser.Page page = CoProtParser.parsePage(cleaned);
                    if (page == null && hasPageLinks(message)) {
                        page = CoProtParser.parsePageNumbers(cleaned);
                    }

                    if (page != null) {
                        debug(message, cleaned);
                        capturing.addRaw(cleaned, true);
                        capturing.setPage(page.current(), page.total());
                        collectPageCommands(message, capturing, page.current());
                        finish();
                        return !suppress;
                    }

                    CoProtParser.Location location = CoProtParser.parseLocation(cleaned);
                    if (location != null) {
                        debug(message, cleaned);
                        capturing.addRaw(cleaned, true);
                        if (capturing.attachLocation(location, runCommandOf(message))) {
                            capturing.rows().getLast().keepLocationLine(message);
                        }

                        idleTicks = 0;
                        return !suppress;
                    }

                    LogEntry entry = CoProtParser.parseEntry(cleaned);
                    if (entry != null) {
                        debug(message, cleaned);
                        capturing.addRaw(cleaned, true);
                        Row row = rowOf(entry, message);
                        capturing.add(row);
                        idleTicks = 0;
                        if (host.screen() instanceof LiveTable screen && screen.isLive(capturing)) {
                            screen.pushLiveRow(row);
                        }

                        return !suppress;
                    }

                    if (CoProtParser.isFooter(cleaned)) {
                        capturing.addRaw(cleaned, true);
                        graceTicks = 6;
                        idleTicks = 0;
                        return !suppress;
                    }

                    if (!CoProtParser.isStatusLine(cleaned)) {
                        LogEntry shaped = Structure.read(runsOf(message), REGISTRY);
                        if (shaped != null) {
                            debug(message, cleaned);
                            capturing.addRaw(cleaned, true);
                            Row row = rowOf(shaped, message);
                            capturing.add(row);
                            idleTicks = 0;
                            if (host.screen() instanceof LiveTable screen && screen.isLive(capturing)) {
                                screen.pushLiveRow(row);
                            }

                            return !suppress;
                        }

                        debug(message, cleaned);
                        capturing.addRaw(cleaned, false);
                        return true;
                    }

                    capturing.addRaw(cleaned, true);
                    finish();
                }

                if (CoProtParser.isStatusLine(cleaned)) {
                    String statusBody = CoProtParser.statusBody(cleaned);
                    ChatDockOverlay.statusArrived(statusBody);
                    if ("Inspector now enabled.".equals(statusBody) || "Inspector already enabled.".equals(statusBody)) {
                        inspectorEnabled = true;
                        dockRevealed = false;
                    } else if ("Inspector now disabled.".equals(statusBody) || "Inspector already disabled.".equals(statusBody)) {
                        inspectorEnabled = false;
                        dockRevealed = false;
                    }
                    if (expectingResultTicks > 0) {
                        collectReply(Names.status(cleaned));
                        return false;
                    }

                    if (isNonIntrusive() || !Config.get().translateStatusLines) {
                        return true;
                    }

                    showStatus(cleaned);
                    return false;
                } else {
                    return !isDuplicateReprint(cleaned);
                }
            }
        } else if (ignoreStatusTicks > 0) {
            return true;
        } else if (asked || !isNonIntrusive() && Config.get().autoOpen && host.screen() == null) {
            if (!asked) {
                expectedCommand = "";
            }

            bareReply = true;
            replyIdleTicks = 0;
            return false;
        } else {
            return true;
        }
    }

    private static Row rowOf(LogEntry entry, Component message) {
        Row row = new Row(entry, detailOf(message), exactTimeOf(message), itemInfoOf(message));
        row.keepLine(message);
        return row;
    }

    static Row reparse(Component line, Component locationLine, long ageInstant) {
        LogEntry entry = CoProtParser.parseEntry(CoProtParser.clean(line.getString()));
        if (entry == null) {
            entry = Structure.read(runsOf(line), REGISTRY);
        }

        if (entry == null) {
            return null;
        }

        Row row = rowOf(entry, line);
        row.restoreAgeInstant(ageInstant);
        if (locationLine != null) {
            CoProtParser.Location location = CoProtParser.parseLocation(CoProtParser.clean(locationLine.getString()));
            if (location == null) {
                return null;
            }

            row.attachLocation(location);
            String teleport = runCommandOf(locationLine);
            if (teleport != null) {
                row.attachTeleport(teleport);
            }

            row.keepLocationLine(locationLine);
        }

        return row;
    }

    private static void debug(Component message, String cleaned) {
        if (DEBUG) {
            LOGGER.info("[CPG] {}\n    raw component: {}", cleaned, message);
        }
    }

    private static ItemStack detailOf(Component message) {
        ItemStack[] found = new ItemStack[1];
        message.visit((style, text) -> {
            if (found[0] == null && style.getHoverEvent() instanceof ShowItem show) {
                ItemStack stack = show.item().create();
                if (!stack.isEmpty()) {
                    found[0] = stack;
                }
            }

            return Optional.empty();
        }, Style.EMPTY);
        return found[0];
    }

    private static String exactTimeOf(Component message) {
        String[] found = new String[1];
        message.visit((style, text) -> {
            if (found[0] == null && style.getHoverEvent() instanceof ShowText show) {
                Matcher matcher = TIMESTAMP.matcher(show.value().getString());
                if (matcher.find()) {
                    found[0] = matcher.group().strip();
                }
            }

            return Optional.empty();
        }, Style.EMPTY);
        return found[0];
    }

    private static Component itemInfoOf(Component message) {
        Component[] found = new Component[1];
        message.visit((style, text) -> {
            if (found[0] == null && style.getHoverEvent() instanceof ShowText show) {
                String value = show.value().getString();
                if (!value.isBlank() && !TIMESTAMP.matcher(value).find()) {
                    found[0] = show.value();
                }
            }

            return Optional.empty();
        }, Style.EMPTY);
        return found[0];
    }

    private static boolean hasPageLinks(Component message) {
        boolean[] found = new boolean[1];
        message.visit((style, text) -> {
            if (!found[0] && style.getClickEvent() instanceof RunCommand) {
                String label = text.strip();
                if (DIGITS.matcher(label).matches() || containsAny(label, FORWARD_ARROWS) || containsAny(label, BACK_ARROWS)) {
                    found[0] = true;
                }
            }

            return Optional.empty();
        }, Style.EMPTY);
        return found[0];
    }

    private static List<Structure.Run> runsOf(Component message) {
        List<Structure.Run> runs = new ArrayList<>();
        message.visit((style, text) -> {
            TextColor colour = style.getColor();
            int rgb = colour == null ? -1 : colour.getValue();
            if (text.indexOf(167) < 0) {
                runs.add(new Structure.Run(text, rgb));
            } else {
                Structure.splitLegacy(runs, text, rgb);
            }

            return Optional.empty();
        }, Style.EMPTY);
        return runs;
    }

    private static String runCommandOf(Component message) {
        String[] found = new String[1];
        message.visit((style, text) -> {
            if (found[0] == null && style.getClickEvent() instanceof RunCommand run) {
                found[0] = run.command();
            }

            return Optional.empty();
        }, Style.EMPTY);
        return found[0];
    }

    private static boolean isDuplicateReprint(String cleaned) {
        return host.nowMillis() - lastFinishedAt > 15000L ? false : CoProtParser.parseEntry(cleaned) != null || CoProtParser.isFooter(cleaned);
    }

    private static void collectPageCommands(Component message, Lookup lookup, int currentPage) {
        message.visit((style, text) -> {
            if (style.getClickEvent() instanceof RunCommand run) {
                String label = text.strip();
                if (containsAny(label, FORWARD_ARROWS)) {
                    lookup.pageCommands().put(currentPage + 1, run.command());
                } else if (containsAny(label, BACK_ARROWS)) {
                    lookup.pageCommands().put(currentPage - 1, run.command());
                } else {
                    Integer page = soleNumber(label);
                    if (page != null) {
                        lookup.pageCommands().put(page, run.command());
                    }
                }
            }

            return Optional.empty();
        }, Style.EMPTY);
    }

    private static boolean containsAny(String text, String[] needles) {
        for (String needle : needles) {
            if (text.contains(needle)) {
                return true;
            }
        }

        return false;
    }

    private static Integer soleNumber(String label) {
        Matcher matcher = DIGITS.matcher(label);
        if (!matcher.find()) {
            return null;
        }

        String first = matcher.group();
        if (matcher.find()) {
            return null;
        }

        try {
            return Integer.valueOf(first);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static void sweepSkins(Minecraft minecraft) {
        if (minecraft.getConnection() != null) {
            for (PlayerInfo info : minecraft.getConnection().getListedOnlinePlayers()) {
                SkinCache.remember(info.getProfile());
            }

            SkinCache.saveIfDirty();
            HistoryStore.save();
        }
    }

    public static void tick() {
        Recorder.tick();
        Telemetry.guard("tick", CoreProtectGui::tickNow);
    }

    public static void beforeExit() {
        HistoryStore.saveBeforeExit();
        KnownRuns.saveBeforeExit();
        Telemetry.endSession(true);
    }

    private static void tickNow() {
        forgetAnotherServersResult();
        Notices.tick();
        Telemetry.tick();
        RadiusPreview.tick();
        Minecraft minecraft = Minecraft.getInstance();
        if (++skinTicks >= 200) {
            skinTicks = 0;
            sweepSkins(minecraft);
        }

        while (openKey != null && openKey.consumeClick()) {
            if (Mc.screen() == null) {
                if (lastFinished == null) {
                    notice(Lang.str("cpg.chat.no_data"));
                } else {
                    Mc.setScreen(CoProtScreen.reopen(lastFinished));
                }
            }
        }

        while (inspectKey != null && inspectKey.consumeClick()) {
            Telemetry.count("key.inspect");
            runCommand(minecraft, "co inspect");
        }

        while (nearKey != null && nearKey.consumeClick()) {
            Telemetry.count("key.near");
            runCommand(minecraft, "co near");
        }

        openWindow(minecraft, commandsKey, () -> new CommandsScreen(null));
        openWindow(minecraft, lookupKey, () -> new LookupScreen(null));
        openWindow(minecraft, rollbackKey, () -> new RollbackScreen(null));
        openWindow(minecraft, restoreKey, () -> new RestoreScreen(null));
        openWindow(minecraft, purgeKey, () -> new PurgeScreen(null));
        tickPipeline();
    }

    static void tickPipeline() {
        forgetAnotherServersResult();
        if (host.screen() instanceof LiveTable screen) {
            screen.clientTick();
        }

        if (expectingResultTicks > 0) {
            expectingResultTicks--;
        }

        if (ignoreStatusTicks > 0) {
            ignoreStatusTicks--;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) {
            ChatDockOverlay.stopLoading();
            inspectorEnabled = false;
            dockRevealed = false;
            autoInspectServer = null;
            autoInspectDelay = 0;
        } else if (Config.get().autoInspect) {
            String srv = currentServer();
            if (autoInspectServer == null || !autoInspectServer.equals(srv)) {
                if (++autoInspectDelay >= 40) {
                    autoInspectServer = srv;
                    autoInspectDelay = 0;
                    if (!inspectorEnabled) {
                        // The server can keep the inspector on across a reconnect, where a plain "co i" would turn it off.
                        mc.getConnection().sendCommand("co i on");
                    }
                }
            }
        } else {
            autoInspectDelay = 0;
        }

        if ((replyLines != null || bareReply) && ++replyIdleTicks > (bareReply ? 3 : 40)) {
            showReply();
        }

        if (helpLines != null && ++helpIdleTicks > 20) {
            finishHelp();
        }

        if (capturing != null) {
            if (graceTicks > 0) {
                if (--graceTicks == 0) {
                    finish();
                }
            } else {
                if (++idleTicks > 10) {
                    finish();
                }
            }
        }
    }

    private static void openWindow(Minecraft minecraft, KeyMapping key, Supplier<Screen> window) {
        if (key != null) {
            boolean pressed = false;

            while (key.consumeClick()) {
                pressed = true;
            }

            if (pressed && Mc.screen() == null) {
                Mc.setScreen(window.get());
            }
        }
    }

    private static void finishHelp() {
        List<String> lines = helpLines;
        helpLines = null;
        helpIdleTicks = 0;
        if (lines != null && !lines.isEmpty()) {
            host.openHelp(HelpEntry.parse(lines));
        }
    }

    private static void openLiveFor(Lookup lookup) {
        noteInspect(lookup);
        boolean asked = expectingResultTicks > 0;
        expectingResultTicks = 0;
        String sent = sentLookup;
        sentLookup = null;
        if (!asked && sent != null && host.nowMillis() - sentLookupAt < 10000L && (lookup.header() == null || !lookup.header().located())) {
            lookup.setAsked(sent);
        }

        if (asked) {
            lookup.setAsked(expectedCommand);
            replyLines = null;
            replyIdleTicks = 0;
        }

        if (asked || !isNonIntrusive() && Config.get().autoOpen) {
            if (host.screen() instanceof LiveTable screen) {
                if (screen.isIdle()) {
                    screen.beginLive(lookup);
                }
            } else if (host.screen() == null || asked) {
                host.openTable(lookup, ViewMode.LIST);
            }
        } else if (isNonIntrusive() && Config.get().autoOpenChat && Config.get().showChatDock && isDockAllowed() && host.screen() == null) {
            Mc.setScreen(new ChatScreen("", false));
        }
    }

    private static void finish() {
        Lookup finished = capturing;
        capturing = null;
        idleTicks = 0;
        graceTicks = 0;
        if (finished != null) {
            noteInspect(finished);
            lastFinished = finished;
            lastFinishedServer = currentServer();
            lastFinishedAt = host.nowMillis();
            ChatDockOverlay.lookupFinished(finished);
            long rememberStart = System.nanoTime();
            int remembered = HistoryStore.remember(finished);
            long rememberMs = elapsedMs(rememberStart);
            finished.setNewRows(remembered);
            if (host.screen() instanceof LiveTable live && live.isLive(finished)) {
                if (finished.looksUnreadable()) {
                    notice(Lang.str("cpg.chat.unreadable"));
                    live.showRawBecauseUnreadable();
                }

                live.endLive(finished);
            } else if (host.screen() instanceof LiveTable screen) {
                long t = System.nanoTime();
                screen.applyLookup(finished);
                logIfSlow("apply page", rememberMs, t, finished.rows().size());
            } else {
                pages = PageSet.keptAfterFinish(pages, false);
                if (finished.looksUnreadable()) {
                    notice(Lang.str("cpg.chat.unreadable"));
                    if (host.screen() == null && !isNonIntrusive() && Config.get().autoOpen) {
                        long t = System.nanoTime();
                        host.openTable(finished, ViewMode.RAW);
                        logIfSlow("open window (raw)", rememberMs, t, finished.rows().size());
                    }
                } else if (finished.isEmpty()) {
                    Notices.queue(Lang.str("cpg.chat.nothing"));
                } else {
                    if (host.screen() == null && !isNonIntrusive() && Config.get().autoOpen) {
                        long t = System.nanoTime();
                        host.openTable(finished, ViewMode.LIST);
                        logIfSlow("open window", rememberMs, t, finished.rows().size());
                    } else if (isNonIntrusive() && Config.get().autoOpenChat && Config.get().showChatDock && isDockAllowed() && host.screen() == null) {
                        Mc.setScreen(new ChatScreen("", false));
                    } else if (!isNonIntrusive()) {
                        Notices.queue(Lang.str("cpg.chat.found", finished.rows().size()));
                    }
                }
            }
        }
    }

    private static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1000000L;
    }

    private static void logIfSlow(String what, long rememberMs, long screenStartNanos, int rows) {
        long screenMs = elapsedMs(screenStartNanos);
        if (rememberMs + screenMs >= 20L) {
            LOGGER.warn(
                "[CPG] {} took {}ms (history save {}ms, screen build {}ms, {} rows this page, {} rows remembered total)",
                new Object[]{what, rememberMs + screenMs, rememberMs, screenMs, rows, HistoryStore.get().size()}
            );
        }
    }

    private static void collectReply(String text) {
        if (host.screen() instanceof ReplyWindow reply) {
            reply.add(text);
        } else {
            if (replyLines == null) {
                replyLines = new ArrayList<>();
            }

            replyLines.add(text);
            replyIdleTicks = 0;
        }
    }

    private static void showReply() {
        bareReply = false;
        List<String> lines = replyLines;
        replyLines = null;
        replyIdleTicks = 0;
        if (lines != null && !lines.isEmpty()) {
            replyShown = true;
            host.openReply(expectedCommand, lines);
        }
    }

    private static void showStatus(String cleaned) {
        Notices.queue(Names.status(cleaned));
    }

    private static void forgetAnotherServersResult() {
        String server = currentServer();
        if (lastFinished != null && !Objects.equals(server, lastFinishedServer)) {
            lastFinished = null;
            lastFinishedServer = null;
            pages = null;
            capturing = null;
        }
    }

    public static Lookup lastFinished() {
        return lastFinished;
    }

    static void resetForTest() {
        capturing = null;
        lastFinished = null;
        lastFinishedServer = null;
        lastFinishedAt = 0L;
        idleTicks = 0;
        graceTicks = 0;
        expectingHelp = false;
        helpLines = null;
        helpIdleTicks = 0;
        expectingResultTicks = 0;
        expectedCommand = "";
        sentLookup = null;
        replyLines = null;
        bareReply = false;
        replyShown = false;
        replyIdleTicks = 0;
        pages = null;
    }

    public static long lastFinishedAt() {
        return lastFinishedAt;
    }

    public static PageSet pages() {
        return pages;
    }

    public static void keepPages(PageSet set) {
        pages = set;
    }

    public static String currentServer() {
        return host.server();
    }

    public static void releaseIfNotRetaining() {
        if (!Config.get().keepInMemory) {
            lastFinished = null;
            lastFinishedServer = null;
            pages = null;
            HistoryStore.forget();
        }
    }

    public static void notice(String message) {
        Notices.now(message);
    }

    private static void runCommand(Minecraft minecraft, String command) {
        if (minecraft.getConnection() != null && minecraft.player != null) {
            commandSent(command);
            minecraft.getConnection().sendCommand(command);
        }
    }
}
