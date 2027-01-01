package ua.cpg;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Config {
    private static final Logger LOGGER = LoggerFactory.getLogger("coreprotectgui");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public int configVersion = 1;
    static final int CURRENT_VERSION = 1;
    public boolean nonIntrusiveMode = true;
    public boolean autoOpenChat = true;
    public boolean autoInspect = false;
    public boolean showChatDock = true;
    public boolean dockFollowsInspector = false;
    public int chatDockX = 6;
    public int chatDockY = 6;
    public int chatDockW = 416;
    public int chatDockRows = 6;
    public float chatDockScale = 0.85F;
    public boolean chatDockCollapsed = false;
    public String dockTime = "1h";
    public String dockRadius = "100";
    public String dockAction = "";
    public boolean dockPreview = false;
    /** Rows per page that dock lookups ask for (rows:25). 0 leaves it to the server, which sends 4. */
    public int dockPageRows = 25;
    public boolean autoOpen = true;
    public boolean suppressChat = true;
    public int rowHeight = 22;
    public int tableWidth = 470;
    public boolean animations = true;
    public String guiTheme = "MODERN";
    public String iconSet = "AUTO";
    static final List<String> ICON_SETS = List.of("AUTO", "CLASSIC", "MODERN", "ATLAS", "HIGH_CONTRAST");
    public String atlasBookSize = "MEDIUM";
    public int atlasAnimSpeed = 1;
    public boolean atlasAnimBook = true;
    public boolean atlasAnimInk = true;
    public boolean atlasAnimDialogs = true;
    public boolean atlasAnimControls = true;
    public boolean atlasAnimRows = true;
    public boolean atlasAnimPageTurn = true;
    public boolean translateStatusLines = true;
    public int requestGapTicks = 10;
    public String exportFormat = "TXT";
    public int pagesToLoad = 10;
    public Map<String, String> actionColours = new LinkedHashMap<>(ActionColours.DEFAULTS);
    public boolean highlightBlocks = true;
    public int serverUtcOffsetMinutes = 0;
    public boolean keepInMemory = true;
    public List<String> statusPrefixes = new ArrayList<>(List.of("CoreProtect - ", "[CoreProtect] "));
    public String headerKeyword = "coreprotect";
    public List<String> extraAgoWords = new ArrayList<>();
    public List<String> extraPageWords = new ArrayList<>();
    public Map<String, String> extraVerbs = new LinkedHashMap<>();
    public Map<String, String> actionIcons = new LinkedHashMap<>();
    public int maxCommandLength = 256;
    public Map<String, List<String>> blockGroups = new LinkedHashMap<>();
    public Map<String, Map<String, Templates.Saved>> templatesByCommand = new LinkedHashMap<>();
    @Deprecated
    public Map<String, Templates.Saved> commandTemplates = new LinkedHashMap<>();
    public Map<String, List<Templates.Recent>> historyByCommand = new LinkedHashMap<>();
    @Deprecated
    public List<Templates.Recent> commandHistory = new ArrayList<>();
    public transient int revision;
    transient boolean readOnly;
    public boolean keepHistory = true;
    public boolean stopAtKnownPages = true;
    public int autoLoadBlock = 1;
    public int autoLoadContainer = 1;
    public int autoLoadLookup = 1;
    public int autoLoadNear = 1;
    public int autoLoadOther = 1;
    public Boolean autoLoadPages;
    public int historyMaxEntries = 50000;
    public int highlightSeconds = 180;
    public boolean highlightFadeColour = true;
    public int highlightHours = 24;
    public boolean highlightThroughWalls = true;
    public String highlightStyle = HighlightStyle.OUTLINE.name();
    public int pickerColumns = 6;
    public int insightOrePercent = 20;
    public int insightOreMinBroken = 20;
    public int insightBurstActions = 50;
    public int insightBurstSeconds = 60;
    public int insightTakeMinItems = 1;
    public boolean telemetryAsked = false;
    public boolean shareStats = false;
    public boolean shareErrors = false;
    public boolean checkUpdates = true;
    public String clientId = UUID.randomUUID().toString();
    public String lastNotifiedVersion = "";
    public RateLimit.State sent = new RateLimit.State();
    private static Config instance;

    public static Config get() {
        if (instance == null) {
            instance = load();
        }

        return instance;
    }

    public static Config reload() {
        instance = load();
        return instance;
    }

    public static Config reset() {
        Config config = get();
        config.resetSettings();
        config.save();
        return config;
    }

    void resetSettings() {
        Config fresh = new Config();
        this.autoOpen = fresh.autoOpen;
        this.animations = fresh.animations;
        this.guiTheme = fresh.guiTheme;
        this.iconSet = fresh.iconSet;
        this.atlasBookSize = fresh.atlasBookSize;
        this.atlasAnimSpeed = fresh.atlasAnimSpeed;
        this.resetAtlasAnims();
        this.suppressChat = fresh.suppressChat;
        this.translateStatusLines = fresh.translateStatusLines;
        this.rowHeight = fresh.rowHeight;
        this.tableWidth = fresh.tableWidth;
        this.serverUtcOffsetMinutes = fresh.serverUtcOffsetMinutes;
        this.keepHistory = fresh.keepHistory;
        this.keepInMemory = fresh.keepInMemory;
        this.stopAtKnownPages = fresh.stopAtKnownPages;
        this.resetAutoLoad();
        this.requestGapTicks = fresh.requestGapTicks;
        this.maxCommandLength = fresh.maxCommandLength;
        this.highlightBlocks = fresh.highlightBlocks;
        this.highlightStyle = fresh.highlightStyle;
        this.highlightThroughWalls = fresh.highlightThroughWalls;
        this.highlightFadeColour = fresh.highlightFadeColour;
        this.highlightSeconds = fresh.highlightSeconds;
        this.highlightHours = fresh.highlightHours;
        this.shareStats = fresh.shareStats;
        this.shareErrors = fresh.shareErrors;
        this.checkUpdates = fresh.checkUpdates;
    }

    void resetAutoLoad() {
        this.autoLoadBlock = this.autoLoadContainer = this.autoLoadLookup = this.autoLoadNear = this.autoLoadOther = 1;
    }

    void resetAtlasAnims() {
        Config fresh = new Config();
        this.atlasAnimBook = fresh.atlasAnimBook;
        this.atlasAnimInk = fresh.atlasAnimInk;
        this.atlasAnimDialogs = fresh.atlasAnimDialogs;
        this.atlasAnimControls = fresh.atlasAnimControls;
        this.atlasAnimRows = fresh.atlasAnimRows;
        this.atlasAnimPageTurn = fresh.atlasAnimPageTurn;
    }

    public static Path path() {
        return file();
    }

    private static Path file() {
        try {
            return Platform.configDir().resolve("cpg.json");
        } catch (Throwable e) {
            return null;
        }
    }

    private static Path legacyFile() {
        try {
            return Platform.configDir().resolve("coprotua.json");
        } catch (Throwable e) {
            return null;
        }
    }

    private static Config load() {
        Path path = file();
        if (path == null) {
            return new Config();
        }

        Path legacy = legacyFile();
        if (!Files.exists(path) && legacy != null && Files.exists(legacy)) {
            try {
                Config carried = (Config)GSON.fromJson(Files.readString(legacy, StandardCharsets.UTF_8), Config.class);
                if (carried != null) {
                    carried.migrated().sanitised().save();
                    LOGGER.info("[CPG] Migrated settings from coprotua.json");
                    return carried;
                }
            } catch (Exception e) {
                LOGGER.warn("[CPG] Could not migrate the old config", e);
                Telemetry.error(e, "Config.migrate");
            }
        }

        if (!Files.exists(path)) {
            Config fresh = new Config();
            fresh.save();
            return fresh;
        } else {
            return read(path);
        }
    }

    static Config read(Path path) {
        String json;
        try {
            json = Files.readString(path, StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOGGER.warn("[CPG] Could not read the config, falling back to defaults", e);
            Telemetry.error(e, "Config.read");
            Config fallback = new Config();
            fallback.readOnly = !HistoryStore.keepAside(path);
            return fallback;
        }

        try {
            Config loaded = (Config)GSON.fromJson(json, Config.class);
            return loaded == null ? new Config() : loaded.migrated().sanitised();
        } catch (Exception e) {
            LOGGER.warn("[CPG] Could not parse the config; salvaging what can be read", e);
            Telemetry.error(e, "Config.parse");
            return salvage(path, json);
        }
    }

    static Config salvage(Path path, String json) {
        Path backup = path.resolveSibling(path.getFileName() + ".unreadable-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
        Config rescued = new Config();

        try {
            Files.writeString(backup, json, StandardCharsets.UTF_8);
            LOGGER.warn("[CPG] Kept the unreadable config at {}", backup);
        } catch (Exception e) {
            LOGGER.warn("[CPG] Could not keep a copy of the unreadable config", e);
            Telemetry.error(e, "Config.keepAside");
            rescued.readOnly = true;
        }

        JsonObject root;
        try {
            root = JsonParser.parseString(json).getAsJsonObject();
        } catch (Exception e) {
            return rescued;
        }

        rescued.blockGroups = readOr(root, "blockGroups", rescued.blockGroups);
        rescued.templatesByCommand = readOr(root, "templatesByCommand", rescued.templatesByCommand);
        rescued.historyByCommand = readOr(root, "historyByCommand", rescued.historyByCommand);
        rescued.actionColours = readOr(root, "actionColours", rescued.actionColours);
        rescued.actionIcons = readOr(root, "actionIcons", rescued.actionIcons);
        rescued.extraVerbs = readOr(root, "extraVerbs", rescued.extraVerbs);
        rescued.statusPrefixes = readOr(root, "statusPrefixes", rescued.statusPrefixes);
        rescued.extraAgoWords = readOr(root, "extraAgoWords", rescued.extraAgoWords);
        rescued.extraPageWords = readOr(root, "extraPageWords", rescued.extraPageWords);
        rescued.sanitised();
        return rescued;
    }

    private static <T> T readOr(JsonObject root, String name, T fallback) {
        if (!root.has(name)) {
            return fallback;
        }

        try {
            T read = (T)GSON.fromJson(root.get(name), Config.class.getDeclaredField(name).getGenericType());
            return read == null ? fallback : read;
        } catch (Exception e) {
            LOGGER.warn("[CPG] Could not salvage '{}' from the config", name, e);
            Telemetry.error(e, "Config.salvage");
            return fallback;
        }
    }

    private Config migrated() {
        if (Boolean.TRUE.equals(this.autoLoadPages)) {
            this.autoLoadBlock = this.autoLoadContainer = this.autoLoadLookup = this.autoLoadNear = this.autoLoadOther = this.pagesToLoad;
        }

        this.autoLoadPages = null;
        if (this.configVersion < 1) {
            this.configVersion = 1;
        }

        return this;
    }

    private Config sanitised() {
        this.rowHeight = Math.max(14, Math.min(this.rowHeight, 48));
        this.tableWidth = Math.max(260, Math.min(this.tableWidth, 900));
        this.highlightHours = Math.max(1, Math.min(this.highlightHours, 8760));
        this.highlightSeconds = Math.max(5, Math.min(this.highlightSeconds, 3600));
        this.historyMaxEntries = Math.max(1000, Math.min(this.historyMaxEntries, 500000));
        this.serverUtcOffsetMinutes = Math.max(-720, Math.min(this.serverUtcOffsetMinutes, 840));
        this.dockPageRows = Math.max(0, Math.min(this.dockPageRows, 100));
        this.pickerColumns = Math.max(3, Math.min(this.pickerColumns, 12));
        this.maxCommandLength = Math.max(64, Math.min(this.maxCommandLength, 32767));
        if (this.actionColours == null || this.actionColours.isEmpty()) {
            this.actionColours = (new Config()).actionColours;
        }

        Config fresh = new Config();
        if (this.statusPrefixes == null || this.statusPrefixes.isEmpty()) {
            this.statusPrefixes = fresh.statusPrefixes;
        }

        if (this.headerKeyword == null || this.headerKeyword.isBlank()) {
            this.headerKeyword = fresh.headerKeyword;
        }

        if (this.extraAgoWords == null) {
            this.extraAgoWords = fresh.extraAgoWords;
        }

        if (this.extraPageWords == null) {
            this.extraPageWords = fresh.extraPageWords;
        }

        if (this.blockGroups == null) {
            this.blockGroups = fresh.blockGroups;
        }

        if (this.templatesByCommand == null) {
            this.templatesByCommand = fresh.templatesByCommand;
        }

        if (this.historyByCommand == null) {
            this.historyByCommand = fresh.historyByCommand;
        }

        if (this.commandTemplates != null && !this.commandTemplates.isEmpty()) {
            this.templatesByCommand.computeIfAbsent("lookup", key -> new LinkedHashMap<>()).putAll(this.commandTemplates);
            this.commandTemplates = new LinkedHashMap<>();
        }

        if (this.commandHistory != null && !this.commandHistory.isEmpty()) {
            this.historyByCommand.computeIfAbsent("lookup", key -> new ArrayList<>()).addAll(this.commandHistory);
            this.commandHistory = new ArrayList<>();
        }

        if (this.extraVerbs == null) {
            this.extraVerbs = fresh.extraVerbs;
        }

        if (this.actionIcons == null) {
            this.actionIcons = fresh.actionIcons;
        }

        if (this.iconSet == null || !ICON_SETS.contains(this.iconSet)) {
            this.iconSet = fresh.iconSet;
        }

        try {
            this.clientId = UUID.fromString(this.clientId).toString();
        } catch (RuntimeException e) {
            this.clientId = fresh.clientId;
        }

        if (this.lastNotifiedVersion == null) {
            this.lastNotifiedVersion = "";
        }

        this.sent = this.sent == null ? fresh.sent : this.sent.sanitised();
        this.requestGapTicks = Math.max(2, Math.min(this.requestGapTicks, 200));
        this.pagesToLoad = Math.max(1, Math.min(this.pagesToLoad, 200));

        for (AutoLoadScreen.Kind kind : AutoLoadScreen.Kind.values()) {
            kind.set.accept(this, Math.max(1, Math.min(kind.get.applyAsInt(this), 50)));
        }

        this.insightOrePercent = Math.max(1, Math.min(this.insightOrePercent, 100));
        this.insightOreMinBroken = Math.max(1, Math.min(this.insightOreMinBroken, 1000000));
        this.insightBurstActions = Math.max(2, Math.min(this.insightBurstActions, 1000000));
        this.insightBurstSeconds = Math.max(1, Math.min(this.insightBurstSeconds, 86400));
        this.insightTakeMinItems = Math.max(1, Math.min(this.insightTakeMinItems, 1000000000));
        return this;
    }

    public void save() {
        this.revision++;
        if (this.readOnly) {
            LOGGER.warn("[CPG] Not saving settings: the unreadable config could not be kept aside");
        } else {
            try {
                Path path = file();
                if (path == null) {
                    return;
                }

                HistoryStore.writeAtomically(path, GSON.toJson(this));
            } catch (IOException e) {
                LOGGER.warn("[CPG] Could not save the config", e);
                Telemetry.error(e, "Config.save");
            }
        }
    }
}
