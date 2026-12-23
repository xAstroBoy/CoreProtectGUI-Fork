package ua.cpg;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class CoProtScreen extends Screen implements PageLoader.Host, LiveTable {
    private static final float TITLE_SCALE = 1.45F;
    private Atlas.Book book;
    private Layout.Stacked stacked;
    private boolean compactTabs;
    private static final int LEDGER_BELOW = 380;
    private static final int ATLAS_LEDGER_MIN_PAGE = 186;
    private static final int ATLAS_SPREAD_MIN_HEIGHT = 236;
    private static final int ATLAS_TITLE_ROOM = 26;
    private static final long ATLAS_TITLE_AT = 180L;
    private static final long ATLAS_RULES_AT = 300L;
    private static final long ATLAS_HEADINGS_AT = 380L;
    private static final long ATLAS_HEADING_STEP = 110L;
    private static final long ATLAS_ROWS_AT = 520L;
    private static final long ATLAS_ROW_WRITE = 360L;
    private static final long ATLAS_ROW_STEP = 70L;
    private long turnStartedAt;
    private static final long ATLAS_TURN_MILLIS = 560L;
    private long lastLiveArrival;
    private boolean rowsQueued;
    private static final int ATLAS_SINGLE_FILTERS = 30;
    static final int ATLAS_MIN_COLUMN_ROWS = 5;
    private static final int ATLAS_FOOT = 22;
    private boolean bookFolded;
    private static final int ATLAS_COMFORTABLE_PAGE = 400;
    private static final int CHIP_PADDING = 2;
    private static final int FILTER_Y = 32;
    private static final int FILTER2_Y = 52;
    private static final int VIEW_Y = 72;
    private static final int HEADER_Y = 93;
    private static final int LIST_TOP = 105;
    private static final int RECLAIMED_ROW = 16;
    private static final int PANEL_TOP = 2;
    private static final int WIDGET_HEIGHT = 16;
    private static final int PAGER_HEIGHT = 18;
    private static final int BOTTOM_MARGIN = 44;
    private static final long ROW_FADE_MILLIS = 700L;
    private static final long AGE_WORTH_SAYING_SECONDS = 120L;
    private Lookup lookup;
    private final List<Row> aggregated = new ArrayList<>();
    private PageSet pages;
    private List<Row> visible = new ArrayList<>();
    private List<Summary.Group> totals = new ArrayList<>();
    private ViewMode mode;
    private Summary.Sort summarySort = Summary.Sort.REMOVED;
    private ExportFormat format = ExportFormat.TXT;
    private boolean summaryDescending = true;
    private Filters filters = new Filters();
    private int scroll;
    private float scrollDisplay;
    private long scrollFrameNanos = -1L;
    private final long openedAt = System.currentTimeMillis();
    private final Anim.Tracker anim = new Anim.Tracker();
    private long lastScrollAt;
    private final Scrollbar listBar = new Scrollbar();
    private final Scrollbar helpBar = new Scrollbar();
    private float sortMarkX = -1.0F;
    private float sortMarkWidth;
    private static final long FADE_MILLIS = 180L;
    private int left;
    private int contentWidth;
    private final PageLoader loader = new PageLoader(this);
    private String actorText = "";
    private String itemText = "";
    private String countText = "";
    private String pagesText = String.valueOf(Config.get().pagesToLoad);
    private String fromText = "";
    private String toText = "";
    private List<Row> historyRows = List.of();
    private boolean historyShown;
    private boolean pageInputOpen;
    private EditBox pageInputField;
    private Row givePopupRow;
    private double givePopupX;
    private double givePopupY;
    private int givePopupMouseX;
    private int givePopupMouseY;
    private Summary.GroupBy givePopupOnly;
    private int givePopupFocus = -1;
    private int givePopupSub = -1;
    private int givePopupSubFocus = -1;
    private String askedQuery;
    private String runKey;
    private boolean autoLoadPending;
    private boolean jumping;
    private Lookup keyedLookup;
    private boolean visibleDirty;
    private boolean helpOpen;
    private long helpOpenedAt;
    private int helpScroll;
    private float helpScrollDisplay;
    private Button helpButton;
    private Button settingsButton;
    private Button highlightButton;
    private Button historyButton;
    private Button refreshButton;
    private Button modeButton;
    private Button exportButton;
    private Button formatButton;
    private EditBox actorField;
    private EditBox itemField;
    private EditBox countField;
    private EditBox pagesField;
    private EditBox fromField;
    private EditBox toField;
    private Button actionButton;
    private Button worldButton;
    private Button comparisonButton;
    private Button resetButton;
    private Button loadButton;
    private Button periodPresetButton;
    private int periodPreset;
    private static final List<CoProtScreen.TimePreset> TIME_PRESETS = List.of(
        new CoProtScreen.TimePreset("cpg.time.preset.any", ""),
        new CoProtScreen.TimePreset("cpg.time.preset.hour", "1h"),
        new CoProtScreen.TimePreset("cpg.time.preset.day", "24h"),
        new CoProtScreen.TimePreset("cpg.time.preset.three_days", "3d"),
        new CoProtScreen.TimePreset("cpg.time.preset.week", "7d"),
        new CoProtScreen.TimePreset("cpg.time.preset.month", "30d")
    );
    private static CoProtScreen.View lastView;
    private final Map<Row, Long> liveRows = new HashMap<>();
    private final Map<Row, CoProtScreen.RowMove> rowMoves = new HashMap<>();
    private final List<CoProtScreen.LeavingRow> leavingRows = new ArrayList<>();
    private long summaryChangedAt = System.currentTimeMillis();
    private long viewEnteredAt = System.currentTimeMillis();
    private static final long ROW_STAGGER_MILLIS = 22L;
    private static final int ROW_STAGGER_CAP = 24;
    static final int FILTER_MAX_LENGTH = 128;
    private static final int FIELD_PADDING = 3;
    private final List<CoProtScreen.Field> fields = new ArrayList<>();
    private boolean wrapped;
    private static final int COMPACT_WIDTH = 360;
    private boolean compact;
    private boolean filtersOpen;
    private boolean menuOpen;
    private int filterRowY;
    private int timeRowY;
    private final List<AbstractWidget> panelWidgets = new ArrayList<>();
    private final List<AbstractWidget> menuWidgets = new ArrayList<>();
    private Button filtersButton;
    private Button menuButton;
    private int panelTop;
    private int panelBottom;
    private int menuLeft;
    private int menuTop;
    private int menuRight;
    private int menuBottom;
    private static final int MENU_ROW = 20;
    private static final int CLIPBOARD_LIMIT = 32768;
    private static final int MENU_TEXT_EXTRA = 25;
    private List<Summary.Group> pageSummary;
    private List<Row> pageSummaryOf;
    private int pageSummarySize = -1;
    private final List<int[]> contentsPicks = new ArrayList<>();
    private int lastMouseX;
    private int lastMouseY;
    private static final int CONTENTS_LINE = 16;
    private static final int SUMMARY_LINE = 18;
    private final List<CoProtScreen.SummaryPick> summaryPicks = new ArrayList<>();
    private static final int PROGRESS_BAR_WIDTH = 160;
    private static final long LOADING_FADE_MILLIS = 150L;
    private static final double LOADING_PULSE_PERIOD_MILLIS = 1200.0;
    private static final int HELP_SECTION_GAP = 6;
    private static final int HELP_FOOTER_HEIGHT = 20;
    private static final List<String> HELP_TOPICS = List.of(
        "about", "limits", "search", "filters", "views", "pages", "rows", "world", "history", "restore", "export", "appearance", "settings", "keys", "report"
    );
    private static final int HELP_CARD_HEIGHT = 30;
    private static final int HELP_CARD_GAP = 4;
    private static final int HELP_COLUMNS = 2;
    private String helpTopic;
    private List<CoProtScreen.HelpLine> helpCache;
    private int helpCacheWidth;
    private String helpCacheTopic;
    private int helpSectionCount;
    private static final int DIAGRAM_ROW_HEIGHT = 22;
    private static final List<String> DIAGRAM_PARTS = List.of("action", "who", "what", "count", "when");
    private static final int SUMMARY_NAME_MIN = 70;
    private List<Summary.Group> summaryWidestOf;
    private int summaryWidest;
    private static final long SUMMARY_ROW_MILLIS = 200L;
    private static final long SUMMARY_STAGGER_MILLIS = 15L;
    private static final int SUMMARY_STAGGER_CAP = 24;
    private static final long ROW_SLIDE_MILLIS = 220L;
    private static final float ROW_SLIDE_PIXELS = 10.0F;
    private static final long ROW_MOVE_MILLIS = 320L;
    private static final long ROW_LEAVE_MILLIS = 320L;
    private static final long SCROLLBAR_LINGER_MILLIS = 900L;
    private static final int PAGE_INPUT_WIDTH = 60;
    static final String ROW_LOOKUP_TIME = "3d";
    private CoProtScreen.Armed armed = CoProtScreen.Armed.NONE;
    private static final int POPUP_ENTRY = 12;
    private static final int POPUP_PAD = 4;
    private static final int POPUP_MARGIN = 3;
    private static final int POPUP_GAP = 2;
    private static final int POPUP_SEPARATOR = 5;
    private static final String SUBMENU_ARROW = "›";

    private static Theme theme() {
        return Theme.now();
    }

    private boolean ledger() {
        return this.contentWidth < 380 && this.mode == ViewMode.LIST;
    }

    private boolean spread() {
        return this.book != null && this.book.spread();
    }

    private int dy() {
        return this.book != null && !this.book.spread() ? this.book.contentTop() + 30 - 32 : 0;
    }

    private int centreX() {
        return this.left + this.contentWidth / 2;
    }

    private void layoutBook() {
        this.compactTabs = false;
        int fullRoom = this.width - 8 - 56;
        if (Atlas.spreadContent(fullRoom) < 260) {
            int compactRoom = this.width - 8 - 36;
            if (Atlas.spreadContent(fullRoom) < 186 && Atlas.spreadContent(compactRoom) >= 186) {
                this.compactTabs = true;
                fullRoom = compactRoom;
            }
        }

        int centre = this.width / 2;
        int margin = Math.max(2, Math.min(14, this.height / 24));
        int page = Math.min(Config.get().tableWidth, Atlas.spreadContent(fullRoom));
        if (ConfigScreen.bookSize(Config.get()).equals("medium")) {
            int comfortable = Math.max(Math.min(Config.get().tableWidth, 400), Atlas.spreadContent(fullRoom * 18 / 25));
            page = Math.min(page, comfortable);
            int roomy = Math.max(2, Math.min(64, this.height / 7));
            if (this.height - 2 * roomy >= 236) {
                margin = roomy;
            }
        }

        if (this.height - 2 * margin < 236) {
            margin = Math.max(1, (this.height - 236) / 2);
        }

        int top = margin;
        int bottom = this.height - margin;
        if (page >= 186 && bottom - top >= 236) {
            int tallest = Math.max(236, Atlas.spreadWidth(page) * 72 / 100);
            if (bottom - top > tallest) {
                top = (this.height - tallest) / 2;
                bottom = top + tallest;
            }

            this.book = Atlas.spread(centre, top, bottom, page);
            this.left = this.book.rightContentLeft();
            this.contentWidth = this.book.rightContentRight() - this.left;
            this.stacked = Layout.stacked(this.book.leftContentLeft(), this.book.leftContentRight() - this.book.leftContentLeft(), this.book.contentTop() + 26);
        } else {
            int single = Math.min(Config.get().tableWidth, fullRoom - 36 - 22 - 4);
            this.book = Atlas.single(centre, top, bottom, single);
            this.left = this.book.leftContentLeft();
            this.contentWidth = single;
            CoProtScreen.BookFilters arrangement = bookFilters(
                false,
                single,
                this.book.contentTop(),
                this.book.contentBottom(),
                single < 380 ? ledgerRowHeight() : Config.get().rowHeight + theme().rowPadding()
            );
            if (arrangement == CoProtScreen.BookFilters.COLUMN) {
                this.stacked = Layout.column(this.left + 4, single - 8, 32 + this.dy());
            } else if (arrangement == CoProtScreen.BookFilters.FOLDED) {
                this.bookFolded = true;
                int under = 32 + this.dy() + 16 + 8;
                int lowest = this.book.contentBottom() - 4 - 116;
                this.stacked = Layout.column(this.left + 4, single - 8, Math.max(this.book.contentTop(), Math.min(under, lowest)));
            }
        }
    }

    static CoProtScreen.BookFilters bookFilters(boolean spread, int pageWidth, int contentTop, int contentBottom, int rowHeight) {
        if (spread) {
            return CoProtScreen.BookFilters.SPREAD;
        } else if (pageWidth >= 260) {
            int top = contentTop + 30 - 32 + 105;
            int bottom = contentBottom - 22;
            int inRows = (bottom - top + (Layout.of(0, pageWidth).wrapped() ? 0 : 16)) / rowHeight;
            int folded = (bottom - top + 16 + 52 - 32) / rowHeight;
            return inRows < 5 && folded > inRows ? CoProtScreen.BookFilters.FOLDED : CoProtScreen.BookFilters.ROWS;
        } else {
            int tableTop = Layout.column(0, pageWidth, contentTop + 30).viewY() + 33;
            int tableBottom = contentBottom - 22;
            return tableBottom - tableTop >= 5 * rowHeight ? CoProtScreen.BookFilters.COLUMN : CoProtScreen.BookFilters.FOLDED;
        }
    }

    private int tabWidth() {
        return this.compactTabs ? 18 : 28;
    }

    private int tabHeight() {
        return this.compactTabs ? 18 : 24;
    }

    private int tabStep() {
        return this.compactTabs ? 20 : 26;
    }

    private void ribboniseToolbar(Button... buttons) {
        int y = this.book.pageTop() + 6;
        int dye = 0;

        for (Button button : buttons) {
            if (button != null) {
                button.setRectangle(this.tabWidth(), this.tabHeight(), this.book.right(), y);
                ((ThemedButton)button).asRibbon(Atlas.RIBBON_DYES[dye++ % Atlas.RIBBON_DYES.length]);
                y += this.tabStep();
            }
        }
    }

    private void addViewTabs() {
        int y = this.book.pageTop() + 6;
        int dye = Atlas.RIBBON_DYES.length - 1;

        for (ViewMode view : ViewMode.values()) {
            ThemedButton tab = ThemedButton.of(
                    Component.literal(view.label()), button -> this.switchMode(view), this.book.left() - this.tabWidth(), y, this.tabWidth(), this.tabHeight()
                )
                .withIcon(viewIcon(view))
                .withLit(() -> this.mode == view)
                .asRibbon(Atlas.RIBBON_DYES[dye-- % Atlas.RIBBON_DYES.length])
                .onLeft();
            this.addRenderableWidget(tab);
            y += this.tabStep();
        }
    }

    private static String[] viewIcon(ViewMode view) {
        return switch (view) {
            case LIST -> Icons.MODE_LIST;
            case SUMMARY_PLAYER -> Icons.PERSON;
            case SUMMARY_ITEM -> Icons.MODE_ITEM;
            case SUMMARY_ACTION -> Icons.MODE_ACTION;
            case RAW -> Icons.MODE_RAW;
        };
    }

    private void paintPageTurn(GuiGraphicsExtractor graphics) {
        if (this.turnStartedAt != 0L) {
            float t = (float)(System.currentTimeMillis() - this.turnStartedAt) / (float)AtlasAnim.scaled(560L);
            if (!(t >= 1.0F) && AtlasAnim.turnsPages()) {
                Atlas.pageLeaf(graphics, this.book, t * t * (3.0F - 2.0F * t));
            } else {
                this.turnStartedAt = 0L;
            }
        }
    }

    private void switchMode(ViewMode next) {
        if (this.book != null && AtlasAnim.turnsPages() && next != this.mode) {
            this.turnStartedAt = System.currentTimeMillis();
        }

        this.mode = next;
        this.scroll = 0;
        this.viewEnteredAt = System.currentTimeMillis();
        if (this.mode == ViewMode.LIST) {
            this.markAllVisibleAsEntering();
        }

        this.rebuildVisible();
    }

    private void paintFieldBackings(GuiGraphicsExtractor graphics, float fade) {
        Theme theme = theme();
        if (!theme.stripesRows()) {
            for (CoProtScreen.Field field : this.fields) {
                if (theme.textured() && field.box().visible) {
                    Atlas.field(graphics, field.x(), field.y(), field.width(), field.height(), field.box().isFocused());
                    if (this.isInvalidTimeField(field.box())) {
                        graphics.fill(
                            field.x() + 2, field.y() + field.height() - 2, field.x() + field.width() - 2, field.y() + field.height() - 1, theme.removed
                        );
                    }
                } else if (field.box().visible) {
                    int x = field.x();
                    int y = field.y();
                    int right = x + field.width();
                    int bottom = y + field.height();
                    Draw.rounded(graphics, x, y, right, bottom, theme.radius(), Anim.fadeAlpha(Theme.now().field(), fade));
                    boolean bad = this.isInvalidTimeField(field.box());
                    if (bad || field.box().isFocused()) {
                        graphics.fill(
                            x + theme.radius(), bottom - 1, right - theme.radius(), bottom, Anim.fadeAlpha(bad ? theme.removed : theme.buttonActive, fade)
                        );
                    }
                }
            }
        }
    }

    private void paintPageInputSlot(GuiGraphicsExtractor graphics, float fade) {
        if (this.pageInputOpen && this.pageInputField != null) {
            Theme theme = theme();
            int left = this.pageInputLeft();
            int right = left + 60;
            int top = this.pageInputTop();
            int bottom = top + 16;
            if (theme.textured()) {
                Atlas.field(graphics, left, top, right - left, bottom - top, true);
            } else {
                Draw.rounded(graphics, left - 1, top - 1, right + 1, bottom + 1, theme.radius() + 1, Anim.fadeAlpha(Theme.now().edge(), fade));
                Draw.rounded(graphics, left, top, right, bottom, theme.radius(), Anim.fadeAlpha(theme.fieldStrong(), fade));
                graphics.fill(left + theme.radius(), bottom - 1, right - theme.radius(), bottom, Anim.fadeAlpha(theme.buttonActive, fade));
            }
        }
    }

    private void paintTitle(GuiGraphicsExtractor graphics, float fade) {
        String title = this.lookup.title();
        int colour = Anim.fadeAlpha(theme().text, fade);
        if (this.book != null) {
            int from = this.spread() ? this.book.leftContentLeft() : this.left;
            int to = this.spread() ? this.book.leftContentRight() : this.left + this.contentWidth;
            title = this.trim(title, to - from);
            float scale = Draw.titleScale(this.font, title, to - from);
            int x = (from + to) / 2 - Draw.scaledWidth(this.font, title, scale) / 2;
            int y = this.book.contentTop() + (scale < 2.0F ? 4 : 0);
            int w = Draw.scaledWidth(this.font, title, scale);
            int h = Draw.scaledHeight(this.font, scale);
            float ink = AtlasAnim.steady(this, 180L, 420L);
            Atlas.writeStart(graphics, x, y, w, h, ink);
            Draw.scaledText(graphics, this.font, title, x, y, colour, scale);
            Atlas.writeEnd(graphics, x, y, w, h, ink);
        } else if (theme().stripesRows()) {
            Draw.centered(graphics, this.font, Component.literal(title), this.centreX(), 10, colour);
        } else {
            Draw.scaledText(graphics, this.font, title, this.centreX() - Draw.scaledWidth(this.font, title, 1.45F) / 2.0F, 5.0F, colour, 1.45F);
        }
    }

    private void paintSubtitle(GuiGraphicsExtractor graphics, float fade) {
        String subtitle = this.subtitle();
        int colour = Anim.fadeAlpha(theme().muted, fade);
        if (this.book != null) {
            int y = this.spread() ? this.book.contentTop() + 2 : this.book.contentTop() + 18;
            subtitle = this.trim(subtitle, this.contentWidth - 4);
            int w = this.font.width(subtitle);
            float ink = AtlasAnim.steady(this, 440L, 420L);
            Atlas.writeStart(graphics, this.centreX() - w / 2, y, w, 9, ink);
            Draw.centered(graphics, this.font, Component.literal(subtitle), this.centreX(), y, colour);
            Atlas.writeEnd(graphics, this.centreX() - w / 2, y, w, 9, ink);
        } else if (theme().stripesRows()) {
            Draw.centered(graphics, this.font, Component.literal(subtitle), this.centreX(), 21, colour);
        } else {
            float scale = theme().minorScale();
            Draw.scaledText(graphics, this.font, subtitle, this.centreX() - Draw.scaledWidth(this.font, subtitle, scale) / 2.0F, 19.0F, colour, scale);
        }
    }

    private int markerX() {
        return this.left + theme().rowInset() + 3;
    }

    private int markerWidth() {
        if (Icons.pack() == Theme.CLASSIC) {
            return this.rowHeight() >= 20 ? 16 : 12;
        } else {
            return 12;
        }
    }

    private int rowStart() {
        return theme().rowInset() + 3 + this.markerWidth() + 4;
    }

    private int actorNameX() {
        return this.left + this.rowStart() + 20;
    }

    private int itemColumnX() {
        return this.ledger() ? this.left + this.rowStart() : this.left + this.rowStart() + 112;
    }

    private int itemNameX() {
        return this.itemColumnX() + 20;
    }

    private void minorRight(GuiGraphicsExtractor graphics, String text, int rightEdge, int rowY, int colour) {
        float scale = theme().minorScale();
        int width = Draw.scaledWidth(this.font, text, scale);
        float y = rowY + (this.rowHeight() - Draw.scaledHeight(this.font, scale)) / 2.0F + 1.0F;
        Draw.scaledText(graphics, this.font, text, rightEdge - width, y, colour, scale);
    }

    private void paintRowBackground(GuiGraphicsExtractor graphics, int y, boolean hovered, boolean picked, int index, float alpha) {
        Theme theme = theme();
        if (theme.textured()) {
            if (hovered) {
                graphics.fill(this.left, y, this.left + this.contentWidth, y + this.rowHeight(), Anim.fadeAlpha(theme.rowHover, alpha));
            }

            Atlas.rule(graphics, this.left + 2, this.left + this.contentWidth - 2, y + this.rowHeight() - 1);
        } else if (!theme.stripesRows()) {
            int inset = theme.rowInset();
            int cardTop = y + theme.rowGap() / 2;
            int cardBottom = y + this.rowHeight() - (theme.rowGap() + 1) / 2;
            Draw.rounded(
                graphics,
                this.left + inset,
                cardTop,
                this.left + this.contentWidth - inset,
                cardBottom,
                theme.radius(),
                Anim.fadeAlpha(hovered ? theme.rowHover : theme.rowAlt, alpha)
            );
        } else {
            if (picked || hovered) {
                Draw.vanillaSelection(graphics, this.left, y, this.left + this.contentWidth, y + this.rowHeight(), picked, alpha);
            }
        }
    }

    private void paintRowAccent(GuiGraphicsExtractor graphics, int y, LogEntry entry, int accent, float alpha) {
        this.paintChip(graphics, y, entry.verb(), Icons.shapeFor(entry), accent, alpha);
    }

    private void paintChip(GuiGraphicsExtractor graphics, int y, String verb, String[] shape, int accent, float alpha) {
        this.paintMarker(graphics, this.markerX(), y + (this.rowHeight() - this.markerWidth()) / 2, verb, shape, Anim.fadeAlpha(accent, alpha), alpha);
    }

    private void paintMarker(GuiGraphicsExtractor graphics, int x, int y, String verb, String[] shape, int colour, float alpha) {
        int size = this.markerWidth();
        int pad = Icons.pack() == Theme.CLASSIC ? 0 : 2;
        if (theme().iconChip()) {
            Draw.rounded(graphics, x, y, x + size, y + size, theme().radius(), Anim.fadeAlpha(theme().chip(), alpha));
        }

        Icons.drawAction(graphics, verb, shape, x + pad, y + pad, colour, size - pad * 2);
    }

    private void paintPanel(GuiGraphicsExtractor graphics, int top, int bottom, float alpha) {
        Theme theme = theme();
        if (!theme.chrome) {
            graphics.fill(this.left, top, this.left + this.contentWidth, bottom, Anim.fadeAlpha(theme.panel, alpha));
        } else {
            int radius = theme.radius();
            Draw.rounded(graphics, this.left - 1, top - 1, this.left + this.contentWidth + 1, bottom + 1, radius + 1, Anim.fadeAlpha(Theme.now().edge(), alpha));
            Draw.rounded(graphics, this.left, top, this.left + this.contentWidth, bottom, radius, Anim.fadeAlpha(theme.panel, alpha));
            graphics.fill(this.left + radius, top, this.left + this.contentWidth - radius, top + 1, Anim.fadeAlpha(Theme.now().highlight(), alpha));
        }
    }

    private int rowHeight() {
        return this.ledger() ? ledgerRowHeight() : Config.get().rowHeight + theme().rowPadding();
    }

    private static int ledgerRowHeight() {
        return Math.max(38, Config.get().rowHeight + 16);
    }

    private static String standing() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player == null ? "" : player.blockPosition().toShortString();
    }

    public CoProtScreen(Lookup lookup) {
        this(lookup, ViewMode.LIST);
    }

    public CoProtScreen(Lookup lookup, ViewMode initialMode) {
        this(lookup, initialMode, false);
    }

    private CoProtScreen(Lookup lookup, ViewMode initialMode, boolean reopening) {
        super(Component.literal(lookup.title()));
        this.mode = initialMode;
        this.lookup = lookup;
        this.askedQuery = lookup.asked();
        this.format = ExportFormat.byName(Config.get().exportFormat);
        if (!reopening || !this.resumeKept()) {
            this.adoptAsFirstPage(lookup);
            this.autoLoadPending = !reopening;
            if (!reopening) {
                this.takeKnownRun(lookup);
            }
        }
    }

    private void takeKnownRun(Lookup source) {
        if (Config.get().stopAtKnownPages && source.currentPage() == 1) {
            KnownRuns.load();
            KnownRuns.Fill known = KnownRuns.fresh(this.runKey, this.pages, source.rows(), source.totalPages());
            if (known != null) {
                this.merged(known.rows(), known.rows().size());
                this.notice(Lang.str("cpg.history.cached", known.rows().size()));
                KnownRuns.remember(this.runKey, this.pages, source.totalPages());
                KnownRuns.save();
            }
        }
    }

    public static CoProtScreen reopen(Lookup last) {
        return new CoProtScreen(last, ViewMode.LIST, true);
    }

    private boolean resumeKept() {
        PageSet kept = PageSet.resumable(CoreProtectGui.pages(), Config.get().keepInMemory, CoreProtectGui.currentServer());
        if (kept == null) {
            return false;
        }

        this.pages = kept;
        this.aggregated.clear();
        this.aggregated.addAll(kept.rows());
        this.liveRows.clear();
        this.rowMoves.clear();
        this.leavingRows.clear();
        CoProtScreen.View view = lastView;
        if (view != null && view.pages().get() == kept) {
            this.mode = view.mode();
            this.filters = view.filters();
            this.actorText = view.actor();
            this.itemText = view.item();
            this.countText = view.count();
            this.fromText = view.from();
            this.toText = view.to();
            this.periodPreset = view.periodPreset();
            this.summarySort = view.summarySort();
            this.summaryDescending = view.summaryDescending();
            this.scroll = view.scroll();
        }

        return true;
    }

    private void adoptAsFirstPage(Lookup source) {
        this.pages = firstPageSet(source, CoreProtectGui.currentServer(), System.currentTimeMillis());
        CoreProtectGui.keepPages(this.pages);
        if (source != this.keyedLookup) {
            this.keyedLookup = source;
            this.runKey = KnownRuns.key(source, CoreProtectGui.currentServer(), standing());
        }

        this.aggregated.clear();
        this.liveRows.clear();
        this.rowMoves.clear();
        this.leavingRows.clear();
        this.aggregated.addAll(source.rows());
        this.markRowsAsEnteringStaggered(source.rows());
    }

    static PageSet firstPageSet(Lookup source, String server, long now) {
        PageSet set = new PageSet(PageSet.queryOf(source.commandForPage(source.currentPage()), source.currentPage()), server, now);
        set.addPage(source.currentPage(), source.rows());
        return set;
    }

    @Override
    public boolean isIdle() {
        return !this.loader.isBatchActive() && this.loader.pendingPage() < 0 && !this.loader.awaitingLate();
    }

    @Override
    public boolean databaseBusy() {
        return this.loader.databaseBusy();
    }

    @Override
    public boolean isLive(Lookup candidate) {
        return this.lookup == candidate;
    }

    @Override
    public void beginLive(Lookup fresh) {
        this.lookup = fresh;
        this.askedQuery = fresh.asked();
        this.loader.pageArrivedAt();
        this.adoptAsFirstPage(fresh);
        this.scroll = 0;
        this.rebuildVisible();
    }

    @Override
    public void pushLiveRow(Row row) {
        this.aggregated.add(row);
        if (Anim.enabled()) {
            long now = System.currentTimeMillis();
            long at = now;
            if (theme().textured()) {
                long rowsFrom = this.atlasRowsFrom();
                long var8 = Math.max(Math.max(now, this.lastLiveArrival + this.rowStagger()), rowsFrom);
                at = Math.min(var8, Math.max(now, rowsFrom) + 24L * this.rowStagger());
                this.lastLiveArrival = at;
            }

            this.liveRows.put(row, at);
        }

        this.visibleDirty = true;
    }

    private void syncVisible() {
        if (this.visibleDirty) {
            this.rebuildVisible();
        }
    }

    private long atlasRowsFrom() {
        if (this.book != null) {
            AtlasAnim.book(this);
        }

        return System.currentTimeMillis() - AtlasAnim.elapsed(this) + AtlasAnim.landedAt(this) + (Config.get().atlasAnimInk ? AtlasAnim.scaled(520L) : 0L);
    }

    @Override
    public void endLive(Lookup finished) {
        this.pages = firstPageSet(finished, CoreProtectGui.currentServer(), System.currentTimeMillis());
        CoreProtectGui.keepPages(this.pages);
        this.keyedLookup = finished;
        this.runKey = KnownRuns.key(finished, CoreProtectGui.currentServer(), standing());
        this.autoLoadPending = !this.jumping;
        if (!this.jumping) {
            this.takeKnownRun(finished);
        }

        this.jumping = false;
        this.rebuildVisible();
    }

    @Override
    public void showRawBecauseUnreadable() {
        this.mode = ViewMode.RAW;
        this.rebuildVisible();
    }

    @Override
    public void applyLookup(Lookup next) {
        this.lookup = next;
        if (this.loader.onPageArrived(next)) {
            KnownRuns.Fill known = this.loader.isBatchActive() && Config.get().stopAtKnownPages
                ? KnownRuns.fill(this.runKey, this.pages, next.currentPage(), next.totalPages(), next.rows())
                : null;
            if (known != null) {
                this.merged(known.rows(), known.rows().size());
                this.notice(Lang.str("cpg.history.skipped", known.rows().size()));
            }

            KnownRuns.remember(this.runKey, this.pages, next.totalPages());
            KnownRuns.save();
        } else {
            if (this.jumping && next.asked() == null && this.askedQuery != null) {
                next.setAsked(this.askedQuery);
            }

            this.askedQuery = next.asked();
            this.adoptAsFirstPage(next);
            this.scroll = 0;
            this.autoLoadPending = !this.jumping;
            if (!this.jumping) {
                this.takeKnownRun(next);
            }
        }

        this.jumping = false;
        this.rebuildVisible();
    }

    private void rebuildVisible() {
        this.visibleDirty = false;
        List<Row> oldVisible = this.visible;
        this.visible = this.filters.apply(this.historyShown ? this.merged() : this.aggregated);
        if (Highlights.isEnabled()) {
            Highlights.show(this.visible);
        }

        if (this.mode == ViewMode.LIST) {
            this.updateRowAnimations(oldVisible, this.visible);
        }

        boolean summary = this.mode.isSummary();
        this.totals = summary ? Summary.build(this.visible, this.mode.groupBy()) : new ArrayList<>();
        Summary.sort(this.totals, this.summarySort, this.summaryDescending);
        if (summary) {
            this.summaryChangedAt = System.currentTimeMillis();
        }

        this.clampScroll();
        this.refreshLabels();
    }

    private void updateRowAnimations(List<Row> oldVisible, List<Row> newVisible) {
        long now = System.currentTimeMillis();
        if (!Anim.enabled()) {
            this.leavingRows.clear();
            this.rowMoves.clear();
        } else {
            this.leavingRows.clear();
            Set<Row> stillVisible = new HashSet<>(newVisible);
            Map<Row, Integer> oldIndex = new HashMap<>();

            for (int i = 0; i < oldVisible.size(); i++) {
                Row row = oldVisible.get(i);
                oldIndex.put(row, i);
                if (!stillVisible.contains(row)) {
                    this.leavingRows.add(new CoProtScreen.LeavingRow(row, i, now));
                }
            }

            boolean anyLeaving = !this.leavingRows.isEmpty();
            long moveStart = now + (anyLeaving ? 176L : 0L);
            long enterStart = now + (anyLeaving ? 320L : 0L);
            int staggerIndex = 0;

            for (int i = 0; i < newVisible.size(); i++) {
                Row row = newVisible.get(i);
                Integer previous = oldIndex.get(row);
                if (previous != null && previous != i) {
                    this.rowMoves.put(row, new CoProtScreen.RowMove(previous, moveStart));
                } else if (previous == null && !this.liveRows.containsKey(row)) {
                    long delay = Math.min(staggerIndex++, 24) * this.rowStagger();
                    this.liveRows.put(row, enterStart + delay);
                }
            }
        }
    }

    private void markRowsAsEnteringStaggered(List<Row> rows) {
        if (Anim.enabled()) {
            this.markRowsAsEnteringStaggered(rows, 0L);
        }
    }

    private void markRowsAsEnteringStaggered(List<Row> rows, long after) {
        if (Anim.enabled()) {
            long now = System.currentTimeMillis() + after;

            for (int i = 0; i < rows.size(); i++) {
                long delay = Math.min(i, 24) * this.rowStagger();
                this.liveRows.put(rows.get(i), now + delay);
            }
        }
    }

    private long rowStagger() {
        return theme().textured() ? (AtlasAnim.writesRows() ? AtlasAnim.scaled(70L) : 0L) : 22L;
    }

    private void markAllVisibleAsEntering() {
        this.rowMoves.clear();
        this.markRowsAsEnteringStaggered(this.visible);
    }

    @Override
    protected void init() {
        this.fields.clear();
        this.contentWidth = Math.min(this.width - 20, Config.get().tableWidth);
        this.left = (this.width - this.contentWidth) / 2;
        this.book = null;
        this.stacked = null;
        this.bookFolded = false;
        this.menuButton = null;
        if (theme().textured()) {
            this.layoutBook();
        }

        Layout.Controls slots = this.stacked != null ? this.stacked.controls() : Layout.of(this.left, this.contentWidth);
        this.wrapped = slots.wrapped();
        this.compact = this.book == null && this.contentWidth < 360 || this.bookFolded;
        Layout.Controls bar = this.compact ? Layout.of(this.left, this.contentWidth) : slots;
        this.panelWidgets.clear();
        this.menuWidgets.clear();
        this.menuOpen = false;
        this.panelTop = 52;
        this.filterRowY = this.compact ? this.panelTop + 4 : 32 + this.dy();
        this.timeRowY = this.compact ? this.filterRowY + 16 + 4 : 52 + this.dy();
        this.panelBottom = this.timeRowY + 16 + 4;
        if (this.bookFolded) {
            this.panelTop = this.stacked.actorY() - 4;
            this.panelBottom = this.stacked.periodY() + 16 + 4;
        }

        int yActor = this.stacked != null ? this.stacked.actorY() : this.filterRowY;
        int yItem = this.stacked != null ? this.stacked.itemY() : this.filterRowY;
        int yAction = this.stacked != null ? this.stacked.actionY() : this.filterRowY;
        int yCount = this.stacked != null ? this.stacked.countY() : this.filterRowY;
        int yFrom = this.stacked != null ? this.stacked.fromY() : this.timeRowY;
        int yPeriod = this.stacked != null ? this.stacked.periodY() : this.timeRowY;
        Layout.Slot slot = slots.actor();
        this.actorField = this.addTextField(slot, yActor, Lang.str("cpg.field.actor"), this.actorText, value -> {
            this.actorText = value;
            this.filters.setActor(value);
            this.rebuildVisible();
        });
        this.actorField.setTooltip(Draw.tooltip(Lang.tr("cpg.query.help.actor")));
        this.itemField = this.addTextField(slots.item(), yItem, Lang.str("cpg.field.item"), this.itemText, value -> {
            this.itemText = value;
            this.filters.setItem(value);
            this.rebuildVisible();
        });
        this.itemField.setTooltip(Draw.tooltip(Lang.tr("cpg.query.help.item")));
        this.actionButton = this.addRenderableWidget(
            ThemedButton.of(this.actionLabel(), button -> this.cycleAction(), slots.action().x(), yAction, slots.action().width(), 16)
                .withLeadingIcon(Icons.ACTION)
        );
        this.worldButton = null;
        if (slots.world() != null) {
            this.worldButton = this.addRenderableWidget(
                ThemedButton.of(this.worldLabel(), button -> this.cycleWorld(), slots.world().x(), yAction, slots.world().width(), 16)
                    .withLeadingIcon(Icons.WORLD)
                    .withExplanation(Lang.tr("cpg.field.world.tooltip"))
            );
            this.worldButton.active = Filters.worldsIn(this.aggregated).size() > 1;
        } else if (this.filters.world() != null) {
            this.filters.setWorld(null);
        }

        this.comparisonButton = this.addRenderableWidget(ThemedButton.of(Component.literal(this.filters.comparison().symbol()), button -> {
            this.filters.cycleComparison();
            this.rebuildVisible();
        }, slots.comparison().x(), yCount, slots.comparison().width(), 16));
        this.countField = this.addTextField(slots.count(), yCount, Lang.str("cpg.field.count"), this.countText, value -> {
            this.countText = value;
            this.filters.setCountText(value);
            this.rebuildVisible();
        });
        this.resetButton = this.addRenderableWidget(ThemedButton.of(Lang.tr("cpg.field.reset"), button -> {
            this.filters.reset();
            this.actorText = "";
            this.itemText = "";
            this.countText = "";
            this.fromText = "";
            this.toText = "";
            this.actorField.setValue("");
            this.itemField.setValue("");
            this.countField.setValue("");
            this.fromField.setValue("");
            this.toField.setValue("");
            this.periodPreset = 0;
            this.periodPresetButton.setMessage(this.periodPresetLabel());
            this.rebuildVisible();
        }, slots.reset().x(), yCount, slots.reset().width(), 16));
        this.fromField = this.addTextField(slots.from(), yFrom, Lang.str("cpg.field.from"), this.fromText, value -> {
            this.fromText = value;
            this.filters.setFrom(value);
            this.refreshTimeHelp();
            this.rebuildVisible();
        });
        this.toField = this.addTextField(slots.to(), yFrom, Lang.str("cpg.field.to"), this.toText, value -> {
            this.toText = value;
            this.filters.setTo(value);
            this.refreshTimeHelp();
            this.rebuildVisible();
        });
        this.refreshTimeHelp();
        this.periodPresetButton = this.addRenderableWidget(ThemedButton.of(this.periodPresetLabel(), button -> {
            this.periodPreset = (this.periodPreset + 1) % TIME_PRESETS.size();
            this.applyPeriodPreset();
        }, slots.period().x(), yPeriod, slots.period().width(), 16));
        this.periodPresetButton.setTooltip(Draw.tooltip(Lang.tr("cpg.time.preset.tooltip")));
        this.pagesField = this.addTextField(slots.pages(), yPeriod, "10", this.pagesText, value -> this.pagesText = value);
        this.pagesField.setTooltip(Draw.tooltip(Lang.tr("cpg.load.label")));
        this.loadButton = this.addRenderableWidget(
            ThemedButton.of(
                    Lang.tr("cpg.load.button"), button -> this.loader.startBatch(this.rememberPageCount()), slots.load().x(), yPeriod, slots.load().width(), 16
                )
                .withIcon(Icons.LOAD)
        );
        if (this.compact) {
            this.panelWidgets
                .addAll(
                    Stream.of(
                            this.actorField,
                            this.itemField,
                            this.actionButton,
                            this.worldButton,
                            this.comparisonButton,
                            this.countField,
                            this.resetButton,
                            this.fromField,
                            this.toField,
                            this.periodPresetButton,
                            this.pagesField,
                            this.loadButton
                        )
                        .filter(Objects::nonNull)
                        .toList()
                );
            int filtersX = this.left + 4;
            this.filtersButton = this.addRenderableWidget(ThemedButton.of(this.filtersLabel(), button -> {
                this.filtersOpen = !this.filtersOpen;
                this.menuOpen = false;
                this.applyFloatingVisibility();
            }, filtersX, 32 + this.dy(), (this.bookFolded ? bar.format().x() : bar.mode().x()) - 4 - filtersX, 16).withLit(() -> this.filtersOpen));
        } else {
            this.filtersButton = null;
        }

        int rightEdge = this.left + this.contentWidth - 4;
        int toolbarX = rightEdge - 20;
        this.helpButton = this.addRenderableWidget(ThemedButton.of(Component.literal("?"), button -> this.toggleHelp(), toolbarX, 6, 20, 16));
        this.helpButton.setTooltip(Draw.tooltip(Lang.tr("cpg.help.button_tooltip")));
        toolbarX -= 24;
        this.highlightButton = null;
        this.refreshButton = null;
        if (this.compact && this.book == null) {
            this.addCompactMenu(toolbarX, rightEdge);
        } else {
            this.settingsButton = this.addRenderableWidget(
                ThemedButton.of(Lang.tr("cpg.window.settings"), button -> Mc.setScreen(new ConfigScreen(this)), toolbarX, 6, 20, 16).withIcon(Icons.SETTINGS)
            );
            this.settingsButton.setTooltip(Draw.tooltip(Lang.tr("cpg.settings.button_tooltip")));
            toolbarX -= 24;
            if (Highlights.supported()) {
                this.highlightButton = this.addRenderableWidget(
                    ThemedButton.of(Lang.tr("cpg.window.highlight"), button -> this.toggleHighlight(), toolbarX, 6, 20, 16)
                        .withIcon(Icons.HIGHLIGHT)
                        .withLit(Highlights::isEnabled)
                );
                this.highlightButton.setTooltip(Draw.tooltip(Lang.tr("cpg.highlight.tooltip")));
                toolbarX -= 24;
            }

            this.historyButton = this.addRenderableWidget(
                ThemedButton.of(Lang.tr("cpg.window.history"), button -> this.toggleHistory(), toolbarX, 6, 20, 16).withIcon(Icons.HISTORY)
            );
            this.historyButton.setTooltip(Draw.tooltip(Lang.tr("cpg.history.tooltip")));
            toolbarX -= 24;
            if (this.lookup.canNavigate()) {
                this.refreshButton = this.addRenderableWidget(
                    ThemedButton.of(Lang.tr("cpg.window.refresh"), button -> this.loader.startRefresh(), toolbarX, 6, 20, 16).withIcon(Icons.REFRESH)
                );
                this.refreshButton.setTooltip(Draw.tooltip(Lang.tr("cpg.refresh.tooltip")));
                toolbarX -= 24;
            }

            if (this.askedQuery != null && !this.askedQuery.isBlank()) {
                String queryCmd = this.askedQuery.startsWith("/") ? this.askedQuery : "/" + this.askedQuery;
                Button copyQueryBtn = this.addRenderableWidget(
                    ThemedButton.of(Component.literal("CP"), button -> copy(queryCmd), toolbarX, 6, 20, 16)
                );
                copyQueryBtn.setTooltip(Draw.tooltip(Component.literal("Copy command: " + queryCmd)));
            }
        }

        int viewY = this.compact ? 32 + this.dy() : (this.stacked != null ? this.stacked.viewY() : (this.wrapped ? 72 : 52) + this.dy());
        this.exportButton = this.addRenderableWidget(
            ThemedButton.of(Lang.tr("cpg.export.button"), button -> this.export(), bar.export().x(), viewY, bar.export().width(), 16).withIcon(Icons.EXPORT)
        );
        this.exportButton.setTooltip(Draw.tooltip(Lang.tr("cpg.export.tooltip")));
        this.formatButton = this.addRenderableWidget(ThemedButton.of(Component.literal(this.format.label()), button -> {
            this.format = this.format.next();
            Config.get().exportFormat = this.format.name();
            Config.get().save();
            this.refreshLabels();
        }, bar.format().x(), viewY, bar.format().width(), 16));
        this.formatButton.setTooltip(Draw.tooltip(Lang.tr("cpg.format.tooltip")));
        if (this.bookFolded) {
            this.modeButton = null;
        } else {
            this.modeButton = this.addRenderableWidget(
                ThemedButton.of(this.modeLabel(), button -> this.switchMode(this.mode.next()), bar.mode().x(), viewY, bar.mode().width(), 16)
            );
            this.modeButton.setTooltip(Draw.tooltip(Lang.tr("cpg.mode.tooltip")));
        }

        if (this.book != null) {
            ((ThemedButton)this.helpButton).withIcon(Icons.HELP);
            this.helpButton.setTooltip(Draw.tooltip(Lang.tr("cpg.help.button_tooltip")));
            this.ribboniseToolbar(this.helpButton, this.settingsButton, this.highlightButton, this.historyButton, this.refreshButton);
            this.addViewTabs();
        }

        this.applyHelpVisibility();
        this.rebuildVisible();
        if (this.book != null && !this.rowsQueued && AtlasAnim.on()) {
            this.rowsQueued = true;
            this.rowMoves.clear();
            AtlasAnim.book(this);
            long rowsFrom = this.atlasRowsFrom();
            this.markRowsAsEnteringStaggered(this.visible, Math.max(0L, rowsFrom - System.currentTimeMillis()));
        }
    }

    private void refreshTimeHelp() {
        this.setTimeHelp(this.fromField, this.fromText);
        this.setTimeHelp(this.toField, this.toText);
    }

    private void setTimeHelp(EditBox box, String text) {
        if (box != null) {
            box.setTooltip(Draw.tooltip(TimeBound.isInvalid(text) ? Lang.tr("cpg.time.bad") : Lang.tr("cpg.time.help")));
        }
    }

    private boolean isInvalidTimeField(EditBox box) {
        return box == this.fromField && TimeBound.isInvalid(this.fromText) || box == this.toField && TimeBound.isInvalid(this.toText);
    }

    private EditBox addTextField(Layout.Slot slot, int y, String hint, String value, Consumer<String> onChange) {
        int x = slot.x();
        int fieldWidth = slot.width();
        boolean themed = !theme().stripesRows();
        int boxX = themed ? x + 3 : x;
        int boxWidth = themed ? fieldWidth - 6 : fieldWidth;
        ThemedEditBox box = new ThemedEditBox(this.font, boxX, y, boxWidth, 16, Component.literal(hint));
        box.setMaxLength(128);
        box.setHint(Component.literal(hint));
        box.setValue(value);
        box.setResponder(onChange);
        if (themed) {
            box.setBordered(false);
            box.setTextColor(theme().text);
            box.centreText();
        }

        this.fields.add(new CoProtScreen.Field(box, x, y, fieldWidth, 16));
        return this.addRenderableWidget(box);
    }

    private Component actionLabel() {
        String action = this.filters.action();
        return Lang.tr("cpg.field.action", action == null ? Lang.str("cpg.field.action.all") : Names.verb(action));
    }

    private Component worldLabel() {
        String world = this.filters.world();
        return Lang.tr("cpg.field.world", world == null ? Lang.str("cpg.field.world.all") : Names.world(world));
    }

    private void cycleWorld() {
        List<String> worlds = Filters.worldsIn(this.aggregated);
        String current = this.filters.world();
        if (worlds.isEmpty()) {
            this.filters.setWorld(null);
        } else if (current == null) {
            this.filters.setWorld(worlds.getFirst());
        } else {
            int index = worlds.indexOf(current);
            this.filters.setWorld(index >= 0 && index != worlds.size() - 1 ? worlds.get(index + 1) : null);
        }

        this.rebuildVisible();
    }

    private void cycleAction() {
        List<String> actions = Filters.actionsIn(this.aggregated);
        String current = this.filters.action();
        if (actions.isEmpty()) {
            this.filters.setAction(null);
        } else if (current == null) {
            this.filters.setAction(actions.getFirst());
        } else {
            int index = actions.indexOf(current);
            this.filters.setAction(index >= 0 && index != actions.size() - 1 ? actions.get(index + 1) : null);
        }

        this.rebuildVisible();
    }

    private Component periodPresetLabel() {
        return Lang.tr(TIME_PRESETS.get(this.periodPreset).labelKey());
    }

    private void applyPeriodPreset() {
        CoProtScreen.TimePreset preset = TIME_PRESETS.get(this.periodPreset);
        this.fromText = preset.from();
        this.toText = "";
        this.fromField.setValue(this.fromText);
        this.toField.setValue(this.toText);
        this.filters.setFrom(this.fromText);
        this.filters.setTo(this.toText);
        this.periodPresetButton.setMessage(this.periodPresetLabel());
        this.rebuildVisible();
    }

    private void refreshLabels() {
        if (this.actionButton != null) {
            this.actionButton.setMessage(this.actionLabel());
        }

        if (this.worldButton != null) {
            this.worldButton.setMessage(this.worldLabel());
        }

        if (this.comparisonButton != null) {
            this.comparisonButton.setMessage(Component.literal(this.filters.comparison().symbol()));
        }

        if (this.modeButton != null) {
            this.modeButton.setMessage(this.modeLabel());
        }

        if (this.formatButton != null) {
            this.formatButton.setMessage(Component.literal(this.format.label()));
        }

        boolean idle = !this.loader.isBatchActive() && !this.loader.isRefreshing() && this.loader.pendingPage() < 0;

        for (AbstractWidget widget : new AbstractWidget[]{
            this.actorField,
            this.itemField,
            this.countField,
            this.fromField,
            this.toField,
            this.periodPresetButton,
            this.actionButton,
            this.worldButton,
            this.comparisonButton,
            this.resetButton,
            this.modeButton,
            this.exportButton,
            this.formatButton
        }) {
            if (widget != null) {
                widget.active = idle;
            }
        }

        boolean canLoad = idle && this.lookup.canNavigate();
        if (this.pagesField != null) {
            this.pagesField.active = canLoad;
        }

        if (this.loadButton != null) {
            this.loadButton.active = canLoad;
        }
    }

    private Component modeLabel() {
        return Lang.tr("cpg.mode." + this.mode.key());
    }

    private void export() {
        Telemetry.count("export");
        Minecraft minecraft = Minecraft.getInstance();
        boolean filtered = this.filters.isActive();
        String command = this.lookup.commandForPage(this.lookup.currentPage());
        String text = Exporter.render(
            new Exporter.Payload(
                this.format,
                this.mode,
                this.lookup,
                this.visible,
                this.totals,
                this.pageRangeLabel(),
                this.aggregated.size(),
                filtered,
                command == null ? "" : command,
                this.filters.describe()
            )
        );
        boolean copied = text.getBytes(StandardCharsets.UTF_8).length < 32768;
        if (copied) {
            minecraft.keyboardHandler.setClipboard(text);
        }

        try {
            Path file = Exporter.save(text, this.format, minecraft.gameDirectory);
            CoreProtectGui.notice(Lang.str(copied ? "cpg.export.saved" : "cpg.export.saved_only", file.getFileName().toString()));
        } catch (IOException e) {
            CoreProtectGui.notice(Lang.str(copied ? "cpg.export.failed" : "cpg.export.failed_only", String.valueOf(e.getMessage())));
        }
    }

    private void toggleHelp() {
        this.closePageInput();
        this.helpOpen = !this.helpOpen;
        this.helpTopic = null;
        if (this.helpOpen && this.spread()) {
            this.helpTopic = HELP_TOPICS.get(0);
            this.helpCache = null;
        }

        this.helpScroll = 0;
        this.helpOpenedAt = System.currentTimeMillis();
        this.applyHelpVisibility();
    }

    private void showHelpTopic(String key) {
        if ("report".equals(key)) {
            Mc.setScreen(new BugReportScreen(this));
        } else if (key == null && this.spread() && this.helpOpen) {
            this.toggleHelp();
        } else {
            this.helpTopic = key;
            this.helpCache = null;
            this.helpScroll = 0;
            this.helpScrollDisplay = 0.0F;
            this.helpOpenedAt = System.currentTimeMillis();
        }
    }

    private void applyHelpVisibility() {
        for (AbstractWidget widget : new AbstractWidget[]{
            this.actorField,
            this.itemField,
            this.countField,
            this.pagesField,
            this.fromField,
            this.toField,
            this.periodPresetButton,
            this.actionButton,
            this.worldButton,
            this.comparisonButton,
            this.resetButton,
            this.loadButton,
            this.modeButton,
            this.exportButton,
            this.formatButton,
            this.filtersButton
        }) {
            if (widget != null) {
                widget.visible = !this.helpOpen;
            }
        }

        if (this.helpButton != null) {
            this.helpButton.setMessage(Component.literal(this.helpOpen ? "✕" : "?"));
        }

        if (this.compact) {
            this.applyFloatingVisibility();
        }
    }

    private void autoLoad() {
        int more = AutoLoadScreen.pagesFor(Config.get(), this.lookup.header(), this.lookup.asked()) - this.pages.pageCount();
        if (more > 0 && this.isIdle() && this.lookup.currentPage() == 1 && this.lookup.totalPages() > 1) {
            this.loader.startBatch(more);
        }
    }

    private int rememberPageCount() {
        int count;
        try {
            count = Math.max(1, Integer.parseInt(this.pagesText.strip()));
        } catch (NumberFormatException e) {
            count = 1;
        }

        count = Math.min(count, 200);
        if (Config.get().pagesToLoad != count) {
            Config.get().pagesToLoad = count;
            Config.get().save();
        }

        return count;
    }

    private int listTop() {
        if (this.spread()) {
            return this.book.contentTop() + 32;
        } else {
            return this.stacked != null && !this.compact ? Math.min(this.listBottom(), this.stacked.viewY() + 33) : 105 - this.reclaimed() + this.dy();
        }
    }

    private int reclaimed() {
        if (this.compact) {
            return 36;
        } else {
            return this.wrapped ? 0 : 16;
        }
    }

    private void toggleHighlight() {
        if (Highlights.isEnabled()) {
            Highlights.setEnabled(false);
        } else {
            Highlights.show(this.visible);
        }

        CoreProtectGui.notice(
            Highlights.isEnabled()
                ? Lang.str("cpg.highlight.on", Highlights.count(), Highlights.secondsLeft())
                : (Highlights.allElsewhere() ? Lang.str("cpg.highlight.elsewhere") : Lang.str("cpg.highlight.off"))
        );
    }

    private void addCompactMenu(int toolbarX, int rightEdge) {
        this.menuButton = this.addRenderableWidget(ThemedButton.of(Lang.tr("cpg.window.more"), button -> {
            this.menuOpen = !this.menuOpen;
            this.filtersOpen = false;
            this.applyFloatingVisibility();
        }, toolbarX, 6, 20, 16).withIcon(Icons.MORE).withLit(() -> this.menuOpen));
        List<String> keys = new ArrayList<>(List.of("cpg.window.settings", "cpg.window.history"));
        if (Highlights.supported()) {
            keys.add(1, "cpg.window.highlight");
        }

        if (this.lookup.canNavigate()) {
            keys.add("cpg.window.refresh");
        }

        int widest = 0;

        for (String key : keys) {
            for (String name : Lang.everyLanguage(key)) {
                widest = Math.max(widest, this.font.width(name));
            }
        }

        int menuWidth = Math.min(this.contentWidth - 8, widest + 25);
        this.menuRight = rightEdge;
        this.menuLeft = this.menuRight - menuWidth;
        this.menuTop = 26;
        int y = this.menuTop + 2;
        this.settingsButton = this.menuEntry("cpg.window.settings", Icons.SETTINGS, () -> Mc.setScreen(new ConfigScreen(this)), y, menuWidth);
        this.settingsButton.setTooltip(Draw.tooltip(Lang.tr("cpg.settings.button_tooltip")));
        y += 20;
        this.highlightButton = null;
        if (Highlights.supported()) {
            ThemedButton entry = this.menuEntry("cpg.window.highlight", Icons.HIGHLIGHT, this::toggleHighlight, y, menuWidth);
            entry.withLit(Highlights::isEnabled);
            entry.setTooltip(Draw.tooltip(Lang.tr("cpg.highlight.tooltip")));
            this.highlightButton = entry;
            y += 20;
        }

        this.historyButton = this.menuEntry("cpg.window.history", Icons.HISTORY, this::toggleHistory, y, menuWidth);
        this.historyButton.setTooltip(Draw.tooltip(Lang.tr("cpg.history.tooltip")));
        y += 20;
        this.refreshButton = null;
        if (this.lookup.canNavigate()) {
            this.refreshButton = this.menuEntry("cpg.window.refresh", Icons.REFRESH, this.loader::startRefresh, y, menuWidth);
            this.refreshButton.setTooltip(Draw.tooltip(Lang.tr("cpg.refresh.tooltip")));
            y += 20;
        }

        this.menuBottom = y + 2;
        this.applyFloatingVisibility();
    }

    private ThemedButton menuEntry(String key, String[] icon, Runnable action, int y, int width) {
        ThemedButton entry = this.addRenderableWidget(ThemedButton.of(Lang.tr(key), button -> {
            this.menuOpen = false;
            this.applyFloatingVisibility();
            action.run();
        }, this.menuLeft, y, width, 18).withLeadingIcon(icon));
        this.menuWidgets.add(entry);
        return entry;
    }

    static boolean floatingShown(boolean open, boolean helpOpen) {
        return open && !helpOpen;
    }

    static boolean tableCovered(boolean popupOpen, boolean overPanel, boolean overMenu) {
        return popupOpen || overPanel || overMenu;
    }

    private void applyFloatingVisibility() {
        for (AbstractWidget widget : this.panelWidgets) {
            widget.visible = floatingShown(this.filtersOpen, this.helpOpen);
        }

        for (AbstractWidget widget : this.menuWidgets) {
            widget.visible = floatingShown(this.menuOpen, this.helpOpen);
        }
    }

    private Component filtersLabel() {
        int active = 0;

        for (String text : List.of(this.actorText, this.itemText, this.countText, this.fromText, this.toText)) {
            if (text != null && !text.isBlank()) {
                active++;
            }
        }

        if (this.filters.action() != null) {
            active++;
        }

        if (this.filters.world() != null) {
            active++;
        }

        return active == 0 ? Lang.tr("cpg.filters.button") : Lang.tr("cpg.filters.button.active", active);
    }

    private static boolean inside(double x, double y, int left, int top, int right, int bottom) {
        return x >= left && x < right && y >= top && y < bottom;
    }

    private boolean overPanel(double x, double y) {
        return this.compact && this.filtersOpen && inside(x, y, this.left, this.panelTop, this.left + this.contentWidth, this.panelBottom);
    }

    private boolean overMenu(double x, double y) {
        return this.compact && this.menuOpen && inside(x, y, this.menuLeft, this.menuTop, this.menuRight, this.menuBottom);
    }

    private void paintFloating(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (this.compact) {
            if (this.filtersButton != null) {
                this.filtersButton.setMessage(this.filtersLabel());
            }

            if (this.filtersOpen) {
                this.floatingSurface(graphics, this.left, this.panelTop, this.left + this.contentWidth, this.panelBottom);
                this.paintFieldBackings(graphics, 1.0F);

                for (AbstractWidget widget : this.panelWidgets) {
                    widget.extractRenderState(graphics, mouseX, mouseY, partialTick);
                }
            }

            if (this.menuOpen) {
                this.floatingSurface(graphics, this.menuLeft, this.menuTop, this.menuRight, this.menuBottom);

                for (AbstractWidget widget : this.menuWidgets) {
                    widget.extractRenderState(graphics, mouseX, mouseY, partialTick);
                }
            }
        }
    }

    private void floatingSurface(GuiGraphicsExtractor graphics, int l, int top, int r, int bottom) {
        if (this.book != null) {
            Atlas.sheet(graphics, l - 2, top - 1, r + 2, bottom + 1);
        } else {
            Theme t = theme();
            if (t.stripesRows()) {
                Draw.vanillaPopup(graphics, l, top, r - l, bottom - top);
            } else {
                Draw.rounded(graphics, l - 2, top - 1, r + 2, bottom + 3, t.radius() + 2, t.shade());
                Draw.rounded(graphics, l - 1, top - 1, r + 1, bottom + 1, t.radius() + 1, t.frame());
                Draw.rounded(graphics, l, top, r, bottom, t.radius(), t.surfaceRaised());
            }
        }
    }

    private int listBottom() {
        return this.book != null ? this.book.contentBottom() - 22 : this.height - 44;
    }

    private int pagerTextY() {
        return this.book != null ? this.pagerY() + 5 : this.height - 18;
    }

    private int visibleHeight() {
        return Math.max(0, this.listBottom() - this.listTop());
    }

    private int contentHeight() {
        return switch (this.mode) {
            case RAW -> this.rawContentHeight();
            default -> (this.mode.isSummary() ? this.totals.size() : this.visible.size()) * this.rowHeight();
        };
    }

    private int timeRight() {
        return this.left + this.contentWidth - 6;
    }

    private int countRight() {
        return this.ledger() ? this.timeRight() : this.timeRight() - 108;
    }

    private int nameLimit() {
        return this.ledger() ? this.timeRight() - 34 : this.countRight() - 36;
    }

    private List<Row> merged() {
        List<Row> all = new ArrayList<>(this.aggregated);
        Set<String> seen = new HashSet<>();

        for (Row row : this.aggregated) {
            if (row.hasExactTime()) {
                seen.add(Rows.identity(row));
            }
        }

        for (Row row : this.historyRows) {
            if (seen.add(Rows.identity(row))) {
                all.add(row);
            }
        }

        return all;
    }

    private void clampScroll() {
        int max = Math.max(0, this.contentHeight() - this.visibleHeight());
        this.scroll = Math.max(0, Math.min(this.scroll, max));
    }

    private void advanceScrollAnimation() {
        long now = System.nanoTime();
        if (this.scrollFrameNanos < 0L) {
            this.scrollDisplay = this.scroll;
            this.helpScrollDisplay = this.helpScroll;
        } else {
            long elapsed = now - this.scrollFrameNanos;
            float before = this.scrollDisplay;
            this.scrollDisplay = Anim.approach(this.scrollDisplay, this.scroll, elapsed, 0.06);
            this.helpScrollDisplay = Anim.approach(this.helpScrollDisplay, this.helpScroll, elapsed, 0.06);
            if (Math.abs(this.scrollDisplay - before) > 0.05F) {
                this.lastScrollAt = System.currentTimeMillis();
            }
        }

        this.scrollFrameNanos = now;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        this.syncVisible();
        if (!Config.get().nonIntrusiveMode) {
            super.extractBackground(graphics, mouseX, mouseY, partialTick);
        }
        this.lastMouseX = mouseX;
        this.lastMouseY = mouseY;
        if (this.book != null) {
            this.paintBook(graphics);
        } else {
            float fade = Anim.fadeIn(this.openedAt, 180L);
            if (theme().stripesRows()) {
                if (this.helpOpen) {
                    Draw.classicList(graphics, 0, this.helpTop(), this.width, this.listBottom(), Math.round(this.helpScrollDisplay));
                } else {
                    Draw.classicList(graphics, 0, this.headerY() - 2, this.width, this.listBottom(), Math.round(this.scrollDisplay));
                }
            } else {
                this.paintPageInputSlot(graphics, fade);
                this.paintPanel(graphics, 2, this.listBottom() + 2, fade);
                this.paintPanel(graphics, this.listBottom() + 6, this.height - 4, fade);
                graphics.fill(this.left + 6, 28, this.left + this.contentWidth - 6, 29, Anim.fadeAlpha(Theme.now().rule(), fade));
                this.paintFieldBackings(graphics, fade);
            }
        }
    }

    private void paintBook(GuiGraphicsExtractor graphics) {
        AtlasAnim.book(this);
        Atlas.book(graphics, this.book, AtlasAnim.swing(this), 0, Math.round(this.helpOpen ? this.helpScrollDisplay : this.scrollDisplay));
        if (this.spread()) {
            int from = this.book.leftContentLeft();
            int to = this.book.leftContentRight();
            float rules = AtlasAnim.progress(this, 300L, 420L);
            Atlas.divider(graphics, from, to, this.book.contentTop() + 20, rules);
            if (this.helpOpen) {
                this.paintHelpContents(graphics, from, to, this.book.contentTop() + 28);
                Atlas.divider(graphics, this.left, this.left + this.contentWidth, this.book.contentTop() + 13);
                this.paintFieldBackings(graphics, 1.0F);
                return;
            }

            Atlas.heading(graphics, this.font, Lang.str("cpg.atlas.filters"), from, to, this.stacked.filtersHeadingY() + 2, this.headingInk(0));
            Atlas.heading(graphics, this.font, Lang.str("cpg.atlas.period"), from, to, this.stacked.periodHeadingY() + 2, this.headingInk(1));
            Atlas.heading(graphics, this.font, Lang.str("cpg.atlas.view"), from, to, this.stacked.viewHeadingY() + 2, this.headingInk(2));
            this.paintPageSummary(graphics, from, to, this.stacked.viewY() + 16 + 8);
            Atlas.divider(graphics, this.left, this.left + this.contentWidth, this.book.contentTop() + 13, AtlasAnim.progress(this, 420L, 420L));
        } else {
            graphics.fill(this.left, 32 + this.dy() - 3, this.left + this.contentWidth, 32 + this.dy() - 2, -8757178);
        }

        this.paintFieldBackings(graphics, 1.0F);
        this.paintPageInputSlot(graphics, 1.0F);
    }

    private List<Summary.Group> pageSummary() {
        if (this.pageSummary == null || this.pageSummaryOf != this.visible || this.pageSummarySize != this.visible.size()) {
            this.pageSummary = Summary.build(this.visible, Summary.GroupBy.PLAYER);
            this.pageSummary.sort((a, b) -> Integer.compare(b.actions(), a.actions()));
            this.pageSummaryOf = this.visible;
            this.pageSummarySize = this.visible.size();
        }

        return this.pageSummary;
    }

    private float headingInk(int n) {
        return AtlasAnim.progress(this, 380L + n * 110L, 420L);
    }

    private void paintHelpContents(GuiGraphicsExtractor graphics, int from, int to, int top) {
        this.contentsPicks.clear();
        Atlas.heading(graphics, this.font, Lang.str("cpg.atlas.contents"), from, to, top, this.headingInk(0));
        int y = top + 14;
        int bottom = this.book.contentBottom();
        int line = Math.min(16, (bottom - y) / HELP_TOPICS.size());
        int mouseX = this.lastMouseX;
        int mouseY = this.lastMouseY;

        for (int i = 0; i < HELP_TOPICS.size() && y + line <= bottom; i++) {
            String key = HELP_TOPICS.get(i);
            boolean open = key.equals(this.helpTopic);
            boolean over = mouseX >= from && mouseX < to && mouseY >= y && mouseY < y + line;
            float ink = AtlasAnim.steady(this, 500L + i * 60L, 260L);
            if (ink <= 0.0F) {
                break;
            }

            if (over && !open) {
                graphics.fill(from - 2, y, to + 2, y + line - 1, theme().rowHover);
            }

            Atlas.writeStart(graphics, from, y, to - from, line - 3, ink);
            int textY = y + (line - 8) / 2;
            String number = i + 1 + ".";
            graphics.text(this.font, Component.literal(number), from + 12 - this.font.width(number), textY, open ? theme().removed : theme().muted, false);
            graphics.text(
                this.font, Component.literal(this.trim(helpTitle(key), to - from - 22)), from + 18, textY, open ? theme().removed : theme().text, false
            );
            if (open) {
                graphics.text(this.font, Component.literal("☛"), to - 8, textY, theme().removed, false);
            }

            Atlas.rule(graphics, from, to, y + line - 1);
            Atlas.writeEnd(graphics, from, y, to - from, line - 3, ink);
            this.contentsPicks.add(new int[]{i, y, y + line});
            y += line;
        }
    }

    private void paintPageSummary(GuiGraphicsExtractor graphics, int from, int to, int top) {
        this.summaryPicks.clear();
        int bottom = this.book.contentBottom();
        int y = top;
        List<Summary.Group> players = this.pageSummary();
        if (bottom - y >= 50 && !players.isEmpty()) {
            Atlas.heading(graphics, this.font, Lang.str("cpg.atlas.summary"), from, to, y + 2, this.headingInk(3));
            y += 14;
            long lineAt = 820L;
            float totalInk = AtlasAnim.steady(this, lineAt, 300L);
            Atlas.writeStart(graphics, from, y + 4, to - from, 9, totalInk);
            int added = 0;
            int removed = 0;

            for (Summary.Group group : players) {
                added += group.added();
                removed += group.removed();
            }

            String sums = "+" + added + "  −" + removed;
            int sx = to - this.font.width(sums);
            String total = Lang.str("cpg.atlas.summary.total", this.visible.size(), players.size());
            graphics.text(this.font, Component.literal(this.trim(total, sx - from - 6)), from, y + 4, theme().muted, false);
            graphics.text(this.font, Component.literal("+" + added), sx, y + 4, theme().added, false);
            graphics.text(this.font, Component.literal("−" + removed), sx + this.font.width("+" + added + "  "), y + 4, theme().removed, false);
            Atlas.writeEnd(graphics, from, y + 4, to - from, 9, totalInk);
            y += 16;
            int line = 0;

            for (Summary.Group group : players) {
                if (y + 18 > bottom) {
                    break;
                }

                float ink = AtlasAnim.steady(this, lineAt + 120L + line++ * 90L, 280L);
                Atlas.writeStart(graphics, from, y, to - from, 14, ink);
                if (group.head() != null) {
                    this.drawActorIcon(graphics, group.head(), group.container(), from, y + 1);
                }

                String numbers = group.actions() + "";
                int nx = to - this.font.width(numbers);
                graphics.text(this.font, Component.literal(numbers), nx, y + 5, theme().muted, false);
                String name = this.trim(group.label().getString(), nx - from - 26);
                graphics.text(this.font, Component.literal(name), from + 20, y + 5, theme().text, false);
                Atlas.rule(graphics, from, to, y + 18 - 1);
                Atlas.writeEnd(graphics, from, y, to - from, 14, ink);
                if (group.head() != null) {
                    this.summaryPicks.add(new CoProtScreen.SummaryPick(group.head(), y, y + 18));
                }

                y += 18;
            }

            y += 6;
        }

        int free = bottom - y;
        if (free >= 57 && AtlasAnim.progress(this, 930L, 200L) > 0.0F) {
            Atlas.compass(graphics, (from + to) / 2, y + free / 2);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        Telemetry.guard("CoProtScreen.render", () -> this.extractGuarded(graphics, mouseX, mouseY, partialTick));
    }

    private void extractGuarded(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        this.syncVisible();
        boolean underPopup = this.givePopupRow != null && this.overGivePopup(mouseX, mouseY);
        super.extractRenderState(graphics, underPopup ? -1 : mouseX, underPopup ? -1 : mouseY, partialTick);
        this.loader.expirePending(System.currentTimeMillis());
        this.advanceScrollAnimation();
        this.anim.advance();
        float fade = Anim.fadeIn(this.openedAt, 180L);
        this.paintTitle(graphics, fade);
        if (this.helpOpen) {
            this.renderHelp(graphics, mouseX, mouseY);
        } else {
            this.paintSubtitle(graphics, fade);
            boolean covered = tableCovered(this.givePopupRow != null, this.overPanel(mouseX, mouseY), this.overMenu(mouseX, mouseY));
            int tableX = covered ? -1 : mouseX;
            int tableY = covered ? -1 : mouseY;
            this.renderColumnHeaders(graphics, tableX, tableY);
            this.renderRows(graphics, tableX, tableY);
            this.renderPager(graphics, mouseX, mouseY);
            if (this.loader.isBatchActive()) {
                float overlayFade = Anim.fadeIn(this.loader.startedAt(), 150L);
                int middle = this.listTop() + this.visibleHeight() / 2;
                graphics.fill(this.left, this.listTop(), this.left + this.contentWidth, this.listBottom(), Anim.fadeAlpha(theme().overlay, overlayFade));
                int added = this.loader.added();
                Draw.centered(
                    graphics,
                    this.font,
                    Lang.tr("cpg.load.progress", added, this.loader.target()),
                    this.centreX(),
                    middle - 16,
                    Anim.fadeAlpha(theme().text, overlayFade)
                );
                this.renderProgressBar(graphics, middle - 2, (float)added / Math.max(1, this.loader.target()), overlayFade);
                if (this.loader.pendingPage() > 0) {
                    Draw.centered(
                        graphics,
                        this.font,
                        Lang.tr("cpg.load.page", this.loader.pendingPage()),
                        this.centreX(),
                        middle + 10,
                        Anim.fadeAlpha(theme().muted, overlayFade * loadingPulse())
                    );
                }
            } else if (this.loader.pendingPage() > 0) {
                float overlayFade = Anim.fadeIn(this.loader.pendingSince(), 150L);
                int middle = this.listTop() + this.visibleHeight() / 2;
                graphics.fill(this.left, this.listTop(), this.left + this.contentWidth, this.listBottom(), Anim.fadeAlpha(theme().overlay, overlayFade));
                Draw.centered(
                    graphics,
                    this.font,
                    Lang.tr("cpg.load.page", this.loader.pendingPage()),
                    this.centreX(),
                    middle - 12,
                    Anim.fadeAlpha(theme().text, overlayFade * loadingPulse())
                );
                this.renderIndeterminateBar(graphics, middle + 2, overlayFade);
            }

            this.paintFloating(graphics, mouseX, mouseY, partialTick);
            if (this.book != null) {
                this.paintPageTurn(graphics);
                Atlas.coverLeaf(graphics, this.book, AtlasAnim.swing(this));
            }

            if (this.givePopupRow != null) {
                this.renderGivePopup(graphics, mouseX, mouseY);
            }
        }
    }

    private int progressColour() {
        return theme().stripesRows() ? theme().text : theme().accentSolid();
    }

    private void renderProgressBar(GuiGraphicsExtractor graphics, int y, float fraction, float alpha) {
        int barLeft = this.centreX() - 80;
        graphics.fill(barLeft, y, barLeft + 160, y + 3, Anim.fadeAlpha(Theme.now().track(), alpha));
        float shown = this.anim.of("batchProgress", Math.min(1.0F, fraction), 0.1);
        int filled = Math.round(160.0F * shown);
        if (filled > 0) {
            graphics.fill(barLeft, y, barLeft + filled, y + 3, Anim.fadeAlpha(this.progressColour(), alpha));
        }
    }

    private void renderIndeterminateBar(GuiGraphicsExtractor graphics, int y, float alpha) {
        int barLeft = this.centreX() - 80;
        graphics.fill(barLeft, y, barLeft + 160, y + 3, Anim.fadeAlpha(Theme.now().track(), alpha));
        int sweepWidth = 46;
        int offset;
        if (Anim.enabled()) {
            float phase = (float)(System.currentTimeMillis() % 1400L) / 1400.0F;
            float eased = Anim.easeInOutCubic(phase < 0.5F ? phase * 2.0F : (1.0F - phase) * 2.0F);
            offset = Math.round(114.0F * eased);
        } else {
            offset = 57;
        }

        graphics.fill(barLeft + offset, y, barLeft + offset + 46, y + 3, Anim.fadeAlpha(this.progressColour(), alpha));
    }

    private static float loadingPulse() {
        if (!Anim.enabled()) {
            return 1.0F;
        }

        double phase = System.currentTimeMillis() % 1200.0 / 1200.0;
        return 0.75F + 0.25F * (float)(0.5 - 0.5 * Math.cos(phase * Math.PI * 2.0));
    }

    private int helpTop() {
        return this.spread() ? this.book.contentTop() + 22 : 28 + this.dy();
    }

    private int helpWrapWidth() {
        return this.contentWidth - 24;
    }

    private static String helpTitle(String key) {
        return Lang.str("cpg.help." + key + ".title");
    }

    private static String helpSummary(String key) {
        return Lang.str("cpg.help." + key + ".summary");
    }

    private int helpCardWidth() {
        return (this.contentWidth - 8 - 4) / 2;
    }

    private int helpCardX(int index) {
        return this.left + 4 + index % 2 * (this.helpCardWidth() + 4);
    }

    private int helpCardY(int index) {
        return this.helpTop() + 6 + index / 2 * 34 - Math.round(this.helpScrollDisplay);
    }

    private int helpGridHeight() {
        int rows = (HELP_TOPICS.size() + 2 - 1) / 2;
        return rows * 34 + 8;
    }

    private int helpCardAt(double mouseX, double mouseY) {
        if (this.helpOpen && this.helpTopic == null) {
            for (int i = 0; i < HELP_TOPICS.size(); i++) {
                int x = this.helpCardX(i);
                int y = this.helpCardY(i);
                if (mouseX >= x
                    && mouseX < x + this.helpCardWidth()
                    && mouseY >= y
                    && mouseY < y + 30
                    && mouseY >= this.helpTop()
                    && mouseY < this.listBottom()) {
                    return i;
                }
            }

            return -1;
        } else {
            return -1;
        }
    }

    private List<CoProtScreen.HelpLine> helpLines() {
        if (this.helpCache != null && this.helpCacheWidth == this.helpWrapWidth() && Objects.equals(this.helpCacheTopic, this.helpTopic)) {
            return this.helpCache;
        }

        List<CoProtScreen.HelpLine> built = new ArrayList<>();
        int sections = 0;
        String body = this.helpTopic == null ? "" : "# " + helpTitle(this.helpTopic) + "\n" + Lang.str("cpg.help." + this.helpTopic + ".body");

        for (String raw : body.split("\n", -1)) {
            if (raw.isEmpty()) {
                built.add(new CoProtScreen.HelpLine(FormattedCharSequence.EMPTY, CoProtScreen.HelpLineKind.PROSE));
            } else if (raw.startsWith("@")) {
                built.add(new CoProtScreen.HelpLine(FormattedCharSequence.EMPTY, CoProtScreen.HelpLineKind.DIAGRAM, raw.substring(1)));
            } else {
                boolean heading = raw.startsWith("# ");
                boolean example = !heading && raw.startsWith("    ");
                CoProtScreen.HelpLineKind kind = heading
                    ? CoProtScreen.HelpLineKind.HEADING
                    : (example ? CoProtScreen.HelpLineKind.EXAMPLE : CoProtScreen.HelpLineKind.PROSE);
                if (heading) {
                    sections++;
                }

                Component component = Component.literal(heading ? raw.substring(2) : raw);
                if (heading) {
                    component = component.copy().setStyle(Style.EMPTY.withBold(true));
                }

                for (FormattedCharSequence line : this.font.split(component, this.helpWrapWidth())) {
                    built.add(new CoProtScreen.HelpLine(line, kind));
                }
            }
        }

        this.helpCache = built;
        this.helpCacheWidth = this.helpWrapWidth();
        this.helpCacheTopic = this.helpTopic;
        this.helpSectionCount = sections;
        return built;
    }

    private int helpContentHeight() {
        if (this.helpTopic == null) {
            return this.helpGridHeight();
        }

        this.helpLines();
        int gaps = Math.max(0, this.helpSectionCount - 1) * 6;
        int lineStep = 9 + 1;
        int extra = 0;

        for (CoProtScreen.HelpLine line : this.helpCache) {
            if (line.kind() == CoProtScreen.HelpLineKind.DIAGRAM) {
                extra += this.helpDiagramHeight() - lineStep;
            }
        }

        return this.helpCache.size() * lineStep + gaps + extra + 8;
    }

    private int helpDiagramHeight() {
        int legendStep = Draw.scaledHeight(this.font, theme().minorScale()) + 3;
        return 34 + DIAGRAM_PARTS.size() * legendStep + 6;
    }

    private void paintRowDiagram(GuiGraphicsExtractor graphics, int x, int y, int diagramWidth, float alpha) {
        Theme theme = theme();
        int radius = theme.radius();
        int rowTop = y + 2;
        int rowBottom = rowTop + 22;
        if (!theme.stripesRows()) {
            Draw.rounded(graphics, x, rowTop, x + diagramWidth, rowBottom, radius, Anim.fadeAlpha(theme.rowAlt, alpha));
        }

        int accent = ActionColours.of("placed", true) & 16777215;
        int chipSize = this.markerWidth();
        int chipX = x + 4;
        int chipY = rowTop + (22 - chipSize) / 2;
        this.paintMarker(graphics, chipX, chipY, "placed", Icons.preview("placed"), Anim.fadeAlpha(0xFF000000 | accent, alpha), alpha);
        int headX = chipX + chipSize + 4;
        Minecraft minecraft = Minecraft.getInstance();
        String who = minecraft.player == null ? "Player" : minecraft.player.getGameProfile().name();
        this.drawActorIcon(graphics, who, false, headX, rowTop + 3);
        int textY = rowTop + (22 - 9) / 2 + 1;
        graphics.text(this.font, Component.literal(this.trim(who, 76)), headX + 20, textY, Anim.fadeAlpha(theme.text, alpha), Theme.now().shadow());
        ItemStack sample = new ItemStack(Items.DIAMOND_PICKAXE);
        int itemX = Math.min(x + 150, x + diagramWidth / 2);
        graphics.item(sample, itemX, rowTop + 3);
        int nameX = itemX + 20;
        int timeRight = x + diagramWidth - 4;
        int countRight = timeRight - 82;
        graphics.text(
            this.font,
            Component.literal(this.trim(sample.getHoverName().getString(), countRight - 20 - nameX)),
            nameX,
            textY,
            Anim.fadeAlpha(0xFF000000 | accent, alpha),
            Theme.now().shadow()
        );
        this.minorRightAt(graphics, "×2", countRight, textY, Anim.fadeAlpha(theme.text, alpha));
        this.minorRightAt(graphics, Lang.str("cpg.help.diagram.when_example"), timeRight, textY, Anim.fadeAlpha(theme.muted, alpha));
        int[] marks = new int[]{chipX + chipSize / 2, headX + 8, itemX + 8, countRight - 8, timeRight - 26};
        int tickTop = rowBottom + 1;

        for (int i = 0; i < marks.length; i++) {
            graphics.fill(marks[i], tickTop, marks[i] + 1, tickTop + 5, Anim.fadeAlpha(theme.muted, alpha));
            Draw.scaledText(graphics, this.font, String.valueOf(i + 1), marks[i] - 1, tickTop + 6, Anim.fadeAlpha(theme.rich, alpha), theme.minorScale());
        }

        int legendStep = Draw.scaledHeight(this.font, theme.minorScale()) + 3;
        int legendY = tickTop + 12;

        for (int i = 0; i < DIAGRAM_PARTS.size(); i++) {
            String label = i + 1 + "  " + Lang.str("cpg.help.diagram." + DIAGRAM_PARTS.get(i));
            label = this.trim(label, Math.round((diagramWidth - 4) / theme.minorScale()));
            Draw.scaledText(graphics, this.font, label, x + 2, legendY + i * legendStep, Anim.fadeAlpha(theme.muted, alpha), theme.minorScale());
        }
    }

    private void minorRightAt(GuiGraphicsExtractor graphics, String text, int rightEdge, int y, int colour) {
        float scale = theme().minorScale();
        Draw.scaledText(
            graphics,
            this.font,
            text,
            rightEdge - Draw.scaledWidth(this.font, text, scale),
            y + (9 - Draw.scaledHeight(this.font, scale)) / 2.0F,
            colour,
            scale
        );
    }

    private int helpVisibleHeight() {
        return Math.max(0, this.listBottom() - this.helpTop());
    }

    private void clampHelpScroll() {
        int max = Math.max(0, this.helpContentHeight() - this.helpVisibleHeight());
        this.helpScroll = Math.max(0, Math.min(this.helpScroll, max));
    }

    private void renderHelp(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int top = this.helpTop();
        int bottom = this.listBottom();
        boolean strip = this.book == null;
        int footerBottom = strip ? bottom : Math.min(this.height - 6, bottom + 20);
        float fade = Anim.fadeIn(this.openedAt, 180L);
        if (!theme().stripesRows() && !theme().textured()) {
            Draw.rounded(graphics, this.left, top, this.left + this.contentWidth, footerBottom, theme().radius(), Anim.fadeAlpha(Theme.now().well(), fade));
        }

        this.clampHelpScroll();
        Draw.scissor(graphics, this.left, top, this.left + this.contentWidth, bottom);
        if (this.helpTopic == null) {
            this.renderHelpGrid(graphics, mouseX, mouseY);
        } else {
            this.renderHelpPage(graphics);
        }

        graphics.disableScissor();
        this.renderHelpScrollbar(graphics, top, bottom);
        if (!strip) {
            graphics.fill(this.left, bottom, this.left + this.contentWidth, bottom + 1, Theme.now().track());
        }

        Draw.centered(
            graphics,
            this.font,
            Lang.tr(this.helpTopic != null && !this.spread() ? "cpg.help.back_to_list" : "cpg.help.back"),
            this.centreX(),
            strip ? this.pagerTextY() : bottom + (footerBottom - bottom - 9) / 2,
            theme().muted
        );
    }

    private void renderHelpGrid(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int top = this.helpTop();
        int bottom = this.listBottom();
        int cardWidth = this.helpCardWidth();
        int hovered = this.helpCardAt(mouseX, mouseY);
        float minor = theme().minorScale();

        for (int i = 0; i < HELP_TOPICS.size(); i++) {
            int x = this.helpCardX(i);
            int y = this.helpCardY(i);
            if (y + 30 >= top && y <= bottom) {
                float in = this.cascade(this.helpOpenedAt, i, 14L, 200L);
                if (!(in <= 0.01F)) {
                    float lit = this.anim.of("helpCard" + i, i == hovered);
                    int slide = Math.round(6.0F * (1.0F - in));
                    String key = HELP_TOPICS.get(i);
                    int surface = Anim.mix(theme().button, theme().buttonActive, lit * 0.5F);
                    if (theme().stripesRows()) {
                        Draw.vanillaButton(graphics, x, y, cardWidth, 30, true, i == hovered);
                    } else {
                        Draw.rounded(graphics, x, y, x + cardWidth, y + 30, theme().radius(), Anim.fadeAlpha(surface, in));
                        Draw.rounded(graphics, x, y + 4, x + 2, y + 30 - 4, 1, Anim.fadeAlpha(theme().rich, in * lit));
                    }

                    graphics.text(
                        this.font,
                        Component.literal(this.trim(helpTitle(key), cardWidth - 16)),
                        x + 8 + slide,
                        y + 5,
                        Anim.fadeAlpha(theme().text, in),
                        Theme.now().shadow()
                    );
                    String summary = helpSummary(key);
                    Draw.scaledText(
                        graphics,
                        this.font,
                        this.trim(summary, Math.round((cardWidth - 16) / minor)),
                        x + 8 + slide,
                        y + 17,
                        Anim.fadeAlpha(theme().muted, in),
                        minor
                    );
                }
            } else {
                this.anim.of("helpCard" + i, false);
            }
        }
    }

    private void renderHelpPage(GuiGraphicsExtractor graphics) {
        int top = this.helpTop();
        int bottom = this.listBottom();
        int lineStep = 9 + 1;
        int y = top + 6 - Math.round(this.helpScrollDisplay);
        boolean seenHeading = false;
        int onScreen = 0;

        for (CoProtScreen.HelpLine line : this.helpLines()) {
            if (line.kind() == CoProtScreen.HelpLineKind.HEADING) {
                if (seenHeading) {
                    y += 6;
                }

                seenHeading = true;
            }

            int height = line.kind() == CoProtScreen.HelpLineKind.DIAGRAM ? this.helpDiagramHeight() : lineStep;
            if (y > top - height && y < bottom) {
                float in = this.cascade(this.helpOpenedAt, onScreen++, 9L, 200L);
                if (in > 0.01F) {
                    int slide = Math.round(8.0F * (1.0F - in));
                    switch (line.kind()) {
                        case HEADING:
                            int ruleBottom = y + 1 + Math.round((9 - 2) * in);
                            graphics.fill(this.left + 4, y + 1, this.left + 7, ruleBottom, Anim.fadeAlpha(theme().rich, in));
                            graphics.text(this.font, line.text(), this.left + 14 + slide, y, Anim.fadeAlpha(theme().rich, in), Theme.now().shadow());
                            break;
                        case EXAMPLE:
                            graphics.text(this.font, line.text(), this.left + 20 + slide, y, Anim.fadeAlpha(theme().coords, in), Theme.now().shadow());
                            break;
                        case PROSE:
                        default:
                            graphics.text(this.font, line.text(), this.left + 12 + slide, y, Anim.fadeAlpha(theme().text, in), Theme.now().shadow());
                            break;
                        case DIAGRAM:
                            if ("row".equals(line.tag())) {
                                this.paintRowDiagram(graphics, this.left + 12, y, this.contentWidth - 24, in);
                            }
                    }
                }
            }

            y += height;
        }
    }

    private void renderHelpScrollbar(GuiGraphicsExtractor graphics, int top, int bottom) {
        int max = this.helpContentHeight() - this.helpVisibleHeight();
        if (max > 0) {
            int trackX = this.left + this.contentWidth - 5;
            int trackHeight = this.helpVisibleHeight();
            int thumbHeight = Math.max(16, trackHeight * trackHeight / Math.max(1, this.helpContentHeight()));
            int thumbY = top + Math.round((trackHeight - thumbHeight) * this.helpScrollDisplay / max);
            if (theme().stripesRows()) {
                this.placeBars();
                this.helpBar.paint(graphics, Math.round(this.helpScrollDisplay), this.lastMouseX, this.lastMouseY);
            } else {
                Draw.rounded(graphics, trackX, top, trackX + 3, bottom, 1, Theme.now().scrollTrack());
                Draw.rounded(graphics, trackX, thumbY, trackX + 3, thumbY + thumbHeight, 1, Theme.now().scrollThumb());
            }
        }
    }

    private String subtitle() {
        StringBuilder builder = new StringBuilder();
        if (!this.lookup.coordinates().isEmpty()) {
            builder.append(this.lookup.coordinates()).append(Lang.str("cpg.list.separator"));
        }

        builder.append(
            this.filters.isActive()
                ? Lang.str("cpg.list.records_filtered", this.visible.size(), this.aggregated.size())
                : Lang.str("cpg.list.records", this.aggregated.size())
        );
        if (this.lookup.totalPages() > 1) {
            builder.append(Lang.str("cpg.list.separator")).append(Lang.str("cpg.list.pages", this.pageRangeLabel(), this.lookup.totalPages()));
        }

        long age = this.pages.ageSeconds(System.currentTimeMillis());
        if (age >= 120L) {
            builder.append(Lang.str("cpg.list.separator")).append(Lang.str("cpg.list.loaded", Names.timeAgo(age)));
        }

        return builder.toString();
    }

    private String pageRangeLabel() {
        if (this.pages.loadedPages().isEmpty()) {
            return "—";
        }

        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;

        for (int page : this.pages.loadedPages()) {
            min = Math.min(min, page);
            max = Math.max(max, page);
        }

        return min == max ? String.valueOf(min) : Lang.str("cpg.list.page_range", min, max);
    }

    private List<CoProtScreen.HeaderSlot> headerSlots() {
        List<CoProtScreen.HeaderSlot> slots = new ArrayList<>();
        if (this.ledger()) {
            int actorWidth = this.font.width(Filters.SortKey.ACTOR.label()) + 10;
            int itemWidth = this.font.width(Filters.SortKey.ITEM.label()) + 10;
            int timeWidth = this.font.width(Filters.SortKey.TIME.label()) + 10;
            int countWidth = this.font.width(Filters.SortKey.COUNT.label()) + 10;
            slots.add(new CoProtScreen.HeaderSlot(Filters.SortKey.ACTOR, this.actorNameX(), actorWidth));
            slots.add(new CoProtScreen.HeaderSlot(Filters.SortKey.ITEM, this.actorNameX() + actorWidth + 4, itemWidth));
            int timeX = this.timeRight() - timeWidth + 4;
            slots.add(new CoProtScreen.HeaderSlot(Filters.SortKey.TIME, timeX, timeWidth));
            int countX = timeX - countWidth - 4;
            int itemRight = this.actorNameX() + actorWidth + 4 + itemWidth;
            if (countX >= itemRight + 4) {
                slots.add(new CoProtScreen.HeaderSlot(Filters.SortKey.COUNT, countX, countWidth));
            }

            return slots;
        } else {
            slots.add(new CoProtScreen.HeaderSlot(Filters.SortKey.ACTOR, this.actorNameX(), this.font.width(Filters.SortKey.ACTOR.label()) + 10));
            slots.add(new CoProtScreen.HeaderSlot(Filters.SortKey.ITEM, this.itemNameX(), this.font.width(Filters.SortKey.ITEM.label()) + 10));
            int countWidth = this.font.width(Filters.SortKey.COUNT.label()) + 10;
            slots.add(new CoProtScreen.HeaderSlot(Filters.SortKey.COUNT, this.countRight() - countWidth + 4, countWidth));
            int timeWidth = this.font.width(Filters.SortKey.TIME.label()) + 10;
            slots.add(new CoProtScreen.HeaderSlot(Filters.SortKey.TIME, this.timeRight() - timeWidth + 4, timeWidth));
            return slots;
        }
    }

    private int summaryNetRight() {
        return this.left + this.contentWidth - 6;
    }

    private int summaryStep() {
        return this.contentWidth >= 380 ? 66 : summaryStep(this.summaryGapRoom(), this.summaryActionsShown() ? 3 : 2, this.summaryWidest());
    }

    static int summaryStep(int room, int gaps, int widest) {
        return Math.max(Math.max(28, widest + 8), Math.min(66, room / gaps));
    }

    private int summaryGapRoom() {
        return this.summaryNetRight() - this.actorNameX() - 70 - this.summaryWidest() - 6;
    }

    private int summaryWidest() {
        if (this.summaryWidestOf != this.totals) {
            int widest = this.font.width("—");

            for (Summary.Group group : this.totals) {
                widest = Math.max(widest, this.font.width(String.valueOf(group.actions())));
                widest = Math.max(widest, this.font.width("+" + group.added()));
                widest = Math.max(widest, this.font.width("−" + group.removed()));
                widest = Math.max(widest, this.font.width("+" + Math.abs(group.net())));
            }

            this.summaryWidest = widest;
            this.summaryWidestOf = this.totals;
        }

        return this.summaryWidest;
    }

    private int summaryRemovedRight() {
        return this.summaryNetRight() - this.summaryStep();
    }

    private int summaryAddedRight() {
        return this.summaryRemovedRight() - this.summaryStep();
    }

    private boolean summaryActionsShown() {
        return this.contentWidth >= 380 || this.summaryGapRoom() >= 132;
    }

    private int summaryActionsRight() {
        return this.summaryActionsShown() ? this.summaryAddedRight() - this.summaryStep() : this.summaryAddedRight();
    }

    private List<CoProtScreen.SummaryHeaderSlot> summaryHeaderSlots() {
        List<CoProtScreen.SummaryHeaderSlot> slots = new ArrayList<>();
        if (this.summaryActionsShown()) {
            slots.add(this.summarySlot(Summary.Sort.ACTIONS, this.summaryActionsRight()));
        }

        slots.add(this.summarySlot(Summary.Sort.ADDED, this.summaryAddedRight()));
        slots.add(this.summarySlot(Summary.Sort.REMOVED, this.summaryRemovedRight()));
        slots.add(this.summarySlot(Summary.Sort.NET, this.summaryNetRight()));
        int keyWidth = Math.min(this.columnLabelWidth(this.summaryLabel(Summary.Sort.KEY)), slots.get(0).x() - 8 - this.actorNameX());
        slots.add(0, new CoProtScreen.SummaryHeaderSlot(Summary.Sort.KEY, this.actorNameX(), keyWidth));
        int least = this.columnLabelWidth("…W");
        slots.replaceAll(slot -> slot.width() < least ? new CoProtScreen.SummaryHeaderSlot(slot.key(), slot.x(), 0) : slot);
        return slots;
    }

    private CoProtScreen.SummaryHeaderSlot summarySlot(Summary.Sort key, int rightEdge) {
        int slotWidth = Math.min(this.columnLabelWidth(this.summaryLabel(key)), this.summaryStep() - 6);
        return new CoProtScreen.SummaryHeaderSlot(key, rightEdge - slotWidth, slotWidth);
    }

    private String summaryLabel(Summary.Sort key) {
        String base = key == Summary.Sort.KEY ? this.mode.groupBy().columnLabel() : key.label();
        return this.summarySort == key ? base + (this.summaryDescending ? " ▼" : " ▲") : base;
    }

    private void moveSortMark(int targetX, int targetWidth) {
        if (this.sortMarkX < 0.0F) {
            this.sortMarkX = targetX;
            this.sortMarkWidth = targetWidth;
        } else {
            this.sortMarkX = this.anim.of("sortMarkX", targetX, 0.055);
            this.sortMarkWidth = this.anim.of("sortMarkWidth", targetWidth, 0.055);
        }
    }

    private void renderSortMark(GuiGraphicsExtractor graphics, float alpha) {
        if (!(this.sortMarkX < 0.0F) && !(alpha <= 0.0F) && !theme().stripesRows()) {
            int x = Math.round(this.sortMarkX);
            int markWidth = Math.round(this.sortMarkWidth);
            graphics.fill(x, this.headerY() + 9, x + markWidth, this.headerY() + 10, Anim.fadeAlpha(theme().accentSolid(), alpha));
        }
    }

    private void paintColumnLabel(GuiGraphicsExtractor graphics, String label, int x, int colour) {
        float scale = theme().minorScale();
        if (scale >= 1.0F) {
            graphics.text(this.font, Component.literal(label), x, this.headerY(), colour, Theme.now().shadow());
        } else {
            Draw.scaledText(graphics, this.font, label, x, this.headerY() + (9 - Draw.scaledHeight(this.font, scale)) / 2.0F, colour, scale);
        }
    }

    private int columnLabelWidth(String label) {
        return Draw.scaledWidth(this.font, label, theme().minorScale());
    }

    private int headerY() {
        if (this.spread()) {
            return this.book.contentTop() + 19;
        } else {
            return this.stacked != null && !this.compact ? Math.min(this.listBottom() - 9, this.stacked.viewY() + 21) : 93 - this.reclaimed() + this.dy();
        }
    }

    private void renderColumnHeaders(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (this.book == null || !(AtlasAnim.progress(this, 300L, 1L) <= 0.0F)) {
            if (!theme().stripesRows()) {
                graphics.fill(this.left + 6, this.headerY() + 10, this.left + this.contentWidth - 6, this.headerY() + 11, Theme.now().divider());
            }

            if (this.mode != ViewMode.RAW) {
                boolean hoverable = this.loader.pendingPage() < 0 && !this.loader.isBatchActive();
                if (this.mode.isSummary()) {
                    for (CoProtScreen.SummaryHeaderSlot slot : this.summaryHeaderSlots()) {
                        boolean active = this.summarySort == slot.key();
                        boolean hovered = hoverable
                            && mouseX >= slot.x()
                            && mouseX < slot.x() + slot.width()
                            && mouseY >= this.headerY() - 2
                            && mouseY < this.headerY() + 10;
                        float lit = this.anim.of(slot.key(), active || hovered);
                        String label = this.summaryLabel(slot.key());
                        int room = slot.width();
                        if (room >= this.columnLabelWidth("…W")) {
                            if (this.columnLabelWidth(label) > room) {
                                label = this.trim(label, Math.round(room / theme().minorScale()));
                            }

                            int x = slot.key() == Summary.Sort.KEY ? slot.x() : slot.x() + room - this.columnLabelWidth(label);
                            this.paintColumnLabel(graphics, label, x, Anim.mix(theme().muted, theme().text, lit));
                            if (active) {
                                this.moveSortMark(x, this.columnLabelWidth(label));
                            }
                        }
                    }

                    this.renderSortMark(graphics, 1.0F);
                } else {
                    List<CoProtScreen.HeaderSlot> listSlots = new ArrayList<>(this.headerSlots());
                    listSlots.sort(Comparator.comparingInt(CoProtScreen.HeaderSlot::x));
                    int prevEnd = Integer.MIN_VALUE;

                    for (int i = 0; i < listSlots.size(); i++) {
                        CoProtScreen.HeaderSlot slot = listSlots.get(i);
                        boolean active = this.filters.sortKey() == slot.key();
                        boolean hovered = hoverable
                            && mouseX >= slot.x()
                            && mouseX < slot.x() + slot.width()
                            && mouseY >= this.headerY() - 2
                            && mouseY < this.headerY() + 10;
                        float lit = this.anim.of(slot.key(), active || hovered);
                        String label = slot.key().label();
                        if (active) {
                            label = label + (this.filters.descending() ? " ▼" : " ▲");
                        }

                        int x = Math.max(slot.x(), prevEnd + 8);
                        if (i + 1 < listSlots.size()) {
                            int room = listSlots.get(i + 1).x() - 8 - x;
                            if (this.columnLabelWidth(label) > room) {
                                label = this.trim(label, Math.round(room / theme().minorScale()));
                            }
                        }

                        this.paintColumnLabel(graphics, label, x, Anim.mix(theme().muted, theme().text, lit));
                        prevEnd = x + this.columnLabelWidth(label);
                        if (active) {
                            this.moveSortMark(x, this.columnLabelWidth(label));
                        }
                    }

                    this.renderSortMark(graphics, 1.0F);
                }
            }
        }
    }

    private float cascade(long startedAt, int index, long stepMillis, long durationMillis) {
        if (!Anim.enabled()) {
            return 1.0F;
        }

        long elapsed = System.currentTimeMillis() - startedAt - Math.min(index, 24) * stepMillis;
        return elapsed <= 0L ? 0.0F : Anim.easeOutCubic((float)elapsed / (float)durationMillis);
    }

    private void renderRaw(GuiGraphicsExtractor graphics) {
        List<Lookup.RawLine> lines = this.lookup.rawLines();
        if (lines.isEmpty()) {
            Draw.centered(graphics, this.font, Lang.tr("cpg.raw.empty"), this.centreX(), this.listTop() + this.visibleHeight() / 2, theme().muted);
        } else {
            Draw.scissor(graphics, this.left, this.listTop(), this.left + this.contentWidth, this.listBottom());
            int step = 9 + 2;
            int y = this.listTop() + 4 - Math.round(this.scrollDisplay);
            int onScreen = 0;

            for (Lookup.RawLine line : lines) {
                if (y > this.listTop() - step && y < this.listBottom()) {
                    float in = this.cascade(this.viewEnteredAt, onScreen++, 12L, 180L);
                    if (in > 0.01F) {
                        int lineX = this.left + 6 + Math.round(10.0F * (1.0F - in));
                        int colour = Anim.fadeAlpha(line.parsed() ? theme().text : theme().removed, in);
                        graphics.text(this.font, Component.literal(line.text()), lineX, y, colour, Theme.now().shadow());
                        if (!line.parsed()) {
                            graphics.text(
                                this.font,
                                Lang.tr("cpg.raw.unparsed"),
                                lineX + this.font.width(line.text()),
                                y,
                                Anim.fadeAlpha(theme().removed, in),
                                Theme.now().shadow()
                            );
                        }
                    }
                }

                y += step;
            }

            graphics.disableScissor();
            this.renderScrollbar(graphics);
        }
    }

    private int rawContentHeight() {
        return this.lookup.rawLines().size() * (9 + 2) + 8;
    }

    private void renderRows(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (this.mode == ViewMode.RAW) {
            graphics.text(this.font, Lang.tr("cpg.raw.title"), this.left + 6, this.headerY(), theme().muted, Theme.now().shadow());
            this.renderRaw(graphics);
        } else {
            int count = this.mode.isSummary() ? this.totals.size() : this.visible.size();
            if (count == 0) {
                Component message = this.aggregated.isEmpty() ? Lang.tr("cpg.list.empty") : Lang.tr("cpg.list.no_matches");
                float shown = this.anim.of("emptyMessage", this.leavingRows.isEmpty(), 0.09);
                Draw.centered(
                    graphics,
                    this.font,
                    message,
                    this.centreX(),
                    this.listTop() + this.visibleHeight() / 2 + Math.round(6.0F * (1.0F - shown)),
                    Anim.fadeAlpha(theme().muted, shown)
                );
                if (this.mode == ViewMode.LIST) {
                    Draw.scissor(graphics, this.left, this.listTop(), this.left + this.contentWidth, this.listBottom());
                    this.renderLeavingRows(graphics);
                    graphics.disableScissor();
                }
            } else {
                this.anim.of("emptyMessage", false, 0.09);
                Draw.scissor(graphics, this.left, this.listTop(), this.left + this.contentWidth, this.listBottom());
                if (this.mode == ViewMode.LIST) {
                    this.renderLeavingRows(graphics);
                }

                int scrollShown = Math.round(this.scrollDisplay);
                int first = Math.max(0, scrollShown / this.rowHeight());
                int last = Math.min(count, first + this.visibleHeight() / this.rowHeight() + 2);

                for (int i = first; i < last; i++) {
                    int y = this.listTop() + i * this.rowHeight() - scrollShown;
                    boolean hovered = this.loader.pendingPage() < 0
                        && !this.loader.isBatchActive()
                        && mouseX >= this.left
                        && mouseX <= this.left + this.contentWidth
                        && mouseY >= y
                        && mouseY < y + this.rowHeight()
                        && mouseY >= this.listTop()
                        && mouseY < this.listBottom();
                    if (this.mode.isSummary()) {
                        this.renderSummaryRow(graphics, this.totals.get(i), y, hovered, mouseX, mouseY, i);
                    } else {
                        this.renderRow(graphics, this.visible.get(i), y, hovered, mouseX, mouseY, i);
                    }
                }

                graphics.disableScissor();
                this.renderScrollbar(graphics);
            }
        }
    }

    private void renderLeavingRows(GuiGraphicsExtractor graphics) {
        if (!this.leavingRows.isEmpty()) {
            if (!Anim.enabled()) {
                this.leavingRows.clear();
            } else {
                long now = System.currentTimeMillis();
                this.leavingRows.removeIf(leavingx -> now - leavingx.removedAt() >= 320L);
                int scrollShown = Math.round(this.scrollDisplay);
                int travel = this.visibleHeight() + this.rowHeight();

                for (CoProtScreen.LeavingRow leaving : this.leavingRows) {
                    float progress = Math.min(1.0F, (float)(now - leaving.removedAt()) / 320.0F);
                    int y = this.listTop() + leaving.fromIndex() * this.rowHeight() - scrollShown + Math.round(travel * Anim.easeInCubic(progress));
                    if (y + this.rowHeight() >= this.listTop() && y <= this.listBottom()) {
                        float alpha = 1.0F - Anim.easeOutCubic(Math.max(0.0F, (progress - 0.35F) / 0.65F));
                        this.renderRow(graphics, leaving.row(), y, false, -1, -1, leaving.fromIndex(), alpha);
                    }
                }
            }
        }
    }

    private void renderSummaryRow(GuiGraphicsExtractor graphics, Summary.Group total, int y, boolean hovered, int mouseX, int mouseY, int index) {
        float progress;
        if (!Anim.enabled()) {
            progress = 1.0F;
        } else {
            long delay = Math.min(index, 24) * 15L;
            long elapsed = System.currentTimeMillis() - this.summaryChangedAt - delay;
            progress = elapsed <= 0L ? 0.0F : Anim.easeOutCubic(Math.min(1.0F, (float)elapsed / 200.0F));
        }

        int drawY = y + Math.round(10.0F * (1.0F - progress));
        this.paintRowBackground(graphics, drawY, hovered, false, index, progress);
        int net = total.net();
        int accent = net == 0 ? theme().muted : (net > 0 ? theme().added : theme().removed);
        boolean byAction = this.mode.groupBy() == Summary.GroupBy.ACTION;
        this.paintChip(
            graphics,
            drawY,
            byAction ? total.key() : Icons.directionVerb(net),
            byAction ? Icons.forVerb(total.key(), net) : Icons.direction(net),
            accent,
            progress
        );
        int textY = drawY + 7;
        int headX = this.left + this.rowStart();
        if (total.head() != null) {
            this.drawActorIcon(graphics, total.head(), total.container() || Names.isEntity(total.head()), headX, drawY + 3);
        } else if (!total.icon().isEmpty()) {
            graphics.item(total.icon(), headX, drawY + 3);
        }

        graphics.text(
            this.font,
            Component.literal(this.trim(total.label().getString(), this.summaryActionsRight() - this.summaryWidest() - 6 - this.actorNameX())),
            this.actorNameX(),
            textY,
            Anim.fadeAlpha(theme().text, progress),
            Theme.now().shadow()
        );
        if (this.summaryActionsShown()) {
            this.rightAligned(graphics, String.valueOf(total.actions()), this.summaryActionsRight(), textY, Anim.fadeAlpha(theme().muted, progress));
        }

        this.rightAligned(
            graphics,
            total.added() == 0 ? "—" : "+" + total.added(),
            this.summaryAddedRight(),
            textY,
            Anim.fadeAlpha(total.added() == 0 ? theme().muted : theme().added, progress)
        );
        this.rightAligned(
            graphics,
            total.removed() == 0 ? "—" : "−" + total.removed(),
            this.summaryRemovedRight(),
            textY,
            Anim.fadeAlpha(total.removed() == 0 ? theme().muted : theme().removed, progress)
        );
        this.rightAligned(graphics, net > 0 ? "+" + net : String.valueOf(net), this.summaryNetRight(), textY, Anim.fadeAlpha(accent, progress));
        if (hovered) {
            this.multiLineTooltip(
                graphics,
                Lang.str(
                    "cpg.summary.tooltip",
                    total.label().getString(),
                    total.actions(),
                    total.added(),
                    total.removed(),
                    net > 0 ? "+" + net : String.valueOf(net)
                ),
                mouseX,
                mouseY
            );
        }
    }

    private void multiLineTooltip(GuiGraphicsExtractor graphics, String text, int mouseX, int mouseY) {
        Draw.tooltipNow(graphics, this.font, Component.literal(text), mouseX, mouseY);
    }

    private void drawActorIcon(GuiGraphicsExtractor graphics, String actor, boolean container, int x, int y) {
        if (container) {
            ItemStack icon = Names.containerIcon(actor);
            if (!icon.isEmpty()) {
                graphics.item(icon, x, y);
            }
        } else {
            PlayerSkin skin = Skins.skin(actor);
            PlayerFaceExtractor.extractRenderState(graphics, skin, x, y, 16);
        }
    }

    private void rightAligned(GuiGraphicsExtractor graphics, String text, int rightEdge, int y, int colour) {
        graphics.text(this.font, Component.literal(text), rightEdge - this.font.width(text), y, colour, Theme.now().shadow());
    }

    private void renderRow(GuiGraphicsExtractor graphics, Row row, int y, boolean hovered, int mouseX, int mouseY, int index) {
        this.renderRow(graphics, row, y, hovered, mouseX, mouseY, index, 1.0F);
    }

    private void renderRow(GuiGraphicsExtractor graphics, Row row, int y, boolean hovered, int mouseX, int mouseY, int index, float alpha) {
        boolean animated = Anim.enabled();
        long now = System.currentTimeMillis();
        Long arrivedAt = animated ? this.liveRows.get(row) : null;
        if (!animated) {
            this.liveRows.remove(row);
        }

        if (arrivedAt == null || now >= arrivedAt) {
            LogEntry entry = row.entry();
            long age = arrivedAt == null ? Long.MAX_VALUE : now - arrivedAt;
            long writeMillis = AtlasAnim.writesRows() ? AtlasAnim.scaled(360L) : 0L;
            if (age >= Math.max(700L, writeMillis)) {
                this.liveRows.remove(row);
                age = Long.MAX_VALUE;
            }

            int drawY = y;
            boolean writing = theme().textured() && age < writeMillis;
            if (age < 220L && !theme().textured()) {
                float slideProgress = Anim.easeOutCubic((float)age / 220.0F);
                drawY += Math.round(10.0F * (1.0F - slideProgress));
            }

            CoProtScreen.RowMove move = animated ? this.rowMoves.get(row) : null;
            if (!animated) {
                this.rowMoves.remove(row);
            }

            if (move != null) {
                long moveAge = now - move.startedAt();
                if (moveAge >= 320L) {
                    this.rowMoves.remove(row);
                } else {
                    float moveProgress = Anim.easeOutCubic((float)moveAge / 320.0F);
                    int rowsAway = move.fromIndex() - index;
                    drawY += Math.round(rowsAway * this.rowHeight() * (1.0F - moveProgress));
                }
            }

            float ink = writing ? (float)age / (float)writeMillis : 1.0F;
            Atlas.writeStart(graphics, this.left, drawY, this.contentWidth, this.rowHeight() - 6, ink);

            try {
                this.renderRowBody(graphics, row, entry, drawY, age, hovered, mouseX, mouseY, index, alpha);
            } finally {
                Atlas.writeEnd(graphics, this.left, drawY, this.contentWidth, this.rowHeight() - 6, ink);
            }
        }
    }

    private void renderRowBody(
        GuiGraphicsExtractor graphics, Row row, LogEntry entry, int drawY, long age, boolean hovered, int mouseX, int mouseY, int index, float alpha
    ) {
        this.paintRowBackground(graphics, drawY, hovered, row == this.givePopupRow, index, alpha);
        if (age < 700L && !theme().textured()) {
            int glowAlpha = Math.round(150.0F * (1.0F - (float)age / 700.0F) * alpha);
            graphics.fill(this.left, drawY, this.left + this.contentWidth, drawY + this.rowHeight(), glowAlpha << 24 | Theme.now().freshRgb());
        }

        int accent = ActionColours.of(entry);
        this.paintRowAccent(graphics, drawY, entry, accent, alpha);
        if (this.ledger()) {
            this.renderLedgerRow(graphics, row, entry, drawY, accent, hovered, mouseX, mouseY, alpha);
        } else {
            int textY = drawY + (this.rowHeight() - 9) / 2 + 1;
            int headX = this.left + this.rowStart();
            this.drawActorIcon(graphics, entry.cleanActor(), entry.isContainer() || entry.isCreature(), headX, drawY + (this.rowHeight() - 16) / 2);
            String who = entry.isCreature() ? Names.display(entry.cleanActor()).getString() : entry.cleanActor();
            int iconX = this.itemColumnX();
            int nameX = this.itemNameX();
            graphics.text(
                this.font,
                Component.literal(this.trim(who, iconX - this.actorNameX() - 7)),
                this.actorNameX(),
                textY,
                Anim.fadeAlpha(theme().text, alpha),
                Theme.now().shadow()
            );
            String time = row.timeAgo();
            boolean itemTooltipShown = false;
            if (entry.isSign()) {
                graphics.text(this.font, Component.literal("✎"), iconX + 4, textY, Anim.fadeAlpha(theme().muted, alpha), Theme.now().shadow());
                graphics.text(
                    this.font,
                    Component.literal(this.trim(entry.signText(), this.nameLimit() - nameX)),
                    nameX,
                    textY,
                    Anim.fadeAlpha(theme().text, alpha),
                    Theme.now().shadow()
                );
            } else {
                itemTooltipShown = this.renderItem(graphics, row, iconX, nameX, this.nameLimit(), drawY, textY, accent, mouseX, mouseY, alpha);
                if (entry.count() > 1) {
                    this.minorRight(graphics, "×" + entry.count(), this.countRight(), drawY, Anim.fadeAlpha(theme().text, alpha));
                }
            }

            this.minorRight(graphics, time, this.timeRight(), drawY, Anim.fadeAlpha(theme().muted, alpha));
            if (hovered && !itemTooltipShown) {
                StringBuilder tooltip = new StringBuilder().append(entry.cleanActor()).append(' ').append(Names.verb(entry.verb()));
                String target = row.displayName().getString();
                if (!target.isBlank()) {
                    tooltip.append(' ').append(target);
                }

                if (entry.grouped() > 1) {
                    tooltip.append(Lang.str("cpg.list.grouped", entry.grouped()));
                }

                if (row.hasExactTime()) {
                    tooltip.append('\n').append(row.exactTimeLocal());
                }

                if (row.hasLocation()) {
                    tooltip.append('\n').append(row.location());
                }

                this.multiLineTooltip(graphics, tooltip.toString(), mouseX, mouseY);
            }
        }
    }

    private void renderLedgerRow(
        GuiGraphicsExtractor graphics, Row row, LogEntry entry, int drawY, int accent, boolean hovered, int mouseX, int mouseY, float alpha
    ) {
        int headX = this.left + this.rowStart();
        int topText = drawY + 6;
        this.drawActorIcon(graphics, entry.cleanActor(), entry.isContainer() || entry.isCreature(), headX, drawY + 2);
        String time = row.timeAgo();
        int timeX = this.timeRight() - this.font.width(time);
        graphics.text(this.font, Component.literal(time), timeX, topText, Anim.fadeAlpha(theme().muted, alpha), Theme.now().shadow());
        String who = entry.isCreature() ? Names.display(entry.cleanActor()).getString() : entry.cleanActor();
        graphics.text(
            this.font,
            Component.literal(this.trim(who, timeX - this.actorNameX() - 8)),
            this.actorNameX(),
            topText,
            Anim.fadeAlpha(theme().text, alpha),
            Theme.now().shadow()
        );
        int lineTwo = drawY + 17;
        int lowerText = lineTwo + 6;
        boolean itemTooltipShown = false;
        if (entry.isSign()) {
            graphics.text(this.font, Component.literal("✎"), headX + 4, lowerText, Anim.fadeAlpha(theme().muted, alpha), Theme.now().shadow());
            graphics.text(
                this.font,
                Component.literal(this.trim(entry.signText(), this.nameLimit() - this.itemNameX())),
                this.itemNameX(),
                lowerText,
                Anim.fadeAlpha(theme().text, alpha),
                Theme.now().shadow()
            );
        } else {
            itemTooltipShown = this.renderItem(
                graphics,
                row,
                headX,
                this.itemNameX(),
                entry.count() > 1 ? this.nameLimit() : this.timeRight(),
                lineTwo,
                lowerText,
                accent,
                mouseX,
                mouseY,
                alpha
            );
            if (entry.count() > 1) {
                String count = "×" + entry.count();
                graphics.text(
                    this.font,
                    Component.literal(count),
                    this.timeRight() - this.font.width(count),
                    lowerText,
                    Anim.fadeAlpha(theme().text, alpha),
                    Theme.now().shadow()
                );
            }
        }

        if (hovered && !itemTooltipShown) {
            StringBuilder tooltip = new StringBuilder().append(entry.cleanActor()).append(' ').append(Names.verb(entry.verb()));
            String target = row.displayName().getString();
            if (!target.isBlank()) {
                tooltip.append(' ').append(target);
            }

            if (entry.grouped() > 1) {
                tooltip.append(Lang.str("cpg.list.grouped", entry.grouped()));
            }

            if (row.hasExactTime()) {
                tooltip.append('\n').append(row.exactTimeLocal());
            }

            if (row.hasLocation()) {
                tooltip.append('\n').append(row.location());
            }

            this.multiLineTooltip(graphics, tooltip.toString(), mouseX, mouseY);
        }
    }

    private boolean renderItem(
        GuiGraphicsExtractor graphics, Row row, int iconX, int nameX, int limit, int y, int textY, int accent, int mouseX, int mouseY, float alpha
    ) {
        ItemStack stack = row.icon();
        if (!stack.isEmpty()) {
            graphics.item(stack, iconX, y + 3);
        }

        Draw.scissor(graphics, nameX, y, Math.max(nameX, limit), y + this.rowHeight());
        int cursor = nameX;
        if (row.isRich()) {
            graphics.text(this.font, Component.literal("✦"), cursor, textY, Anim.fadeAlpha(theme().rich, alpha), Theme.now().shadow());
            cursor += this.font.width("✦ ");
        }

        Component name = row.displayName();
        int nameColour = Anim.fadeAlpha(row.hasCustomName() ? theme().rich : (theme().textured() ? theme().text : theme().ink(accent)), alpha);
        if (cursor + this.font.width(name) > limit) {
            FormattedText head = this.font.substrByWidth(name, Math.max(0, limit - cursor - this.font.width("…")));
            graphics.text(
                this.font,
                Language.getInstance().getVisualOrder(FormattedText.composite(head, FormattedText.of("…", name.getStyle()))),
                cursor,
                textY,
                nameColour,
                Theme.now().shadow()
            );
            cursor = limit;
        } else {
            graphics.text(this.font, name, cursor, textY, nameColour, Theme.now().shadow());
            cursor += this.font.width(name) + 6;
            if (row.hasLocation()) {
                String where = row.location().toString();
                if (cursor + this.font.width(where) <= limit) {
                    graphics.text(this.font, Component.literal(where), cursor, textY, Anim.fadeAlpha(theme().coords, alpha), Theme.now().shadow());
                    cursor += this.font.width(where) + 6;
                }
            }

            String enchantments = row.enchantmentSummary();
            if (!enchantments.isEmpty() && cursor + this.font.width(enchantments) <= limit) {
                graphics.text(this.font, Component.literal(enchantments), cursor, textY, Anim.fadeAlpha(theme().muted, alpha), Theme.now().shadow());
                cursor += this.font.width(enchantments);
            }
        }

        graphics.disableScissor();
        boolean overItem = mouseX >= iconX
            && mouseX < Math.min(cursor, limit)
            && mouseY >= y + 3
            && mouseY < y + 19
            && mouseY >= this.listTop()
            && mouseY < this.listBottom();
        if (overItem && this.loader.pendingPage() < 0 && !this.loader.isBatchActive() && !stack.isEmpty()) {
            Draw.tooltipNow(graphics, this.font, stack, mouseX, mouseY);
            return true;
        } else {
            return false;
        }
    }

    private void placeBars() {
        boolean outside = theme().textured() || theme().stripesRows();
        this.listBar
            .place(
                outside ? this.left + this.contentWidth + 2 : this.left + this.contentWidth - 3,
                this.listTop(),
                this.listBottom(),
                this.contentHeight(),
                Math.max(0, this.contentHeight() - this.visibleHeight())
            );
        this.helpBar
            .place(
                theme().stripesRows() ? this.left + this.contentWidth + 2 : this.left + this.contentWidth - 5,
                this.helpTop(),
                this.listBottom(),
                this.helpContentHeight(),
                Math.max(0, this.helpContentHeight() - this.helpVisibleHeight())
            );
    }

    private void renderScrollbar(GuiGraphicsExtractor graphics) {
        int max = this.contentHeight() - this.visibleHeight();
        if (max > 0) {
            int trackX = this.left + this.contentWidth - 3;
            int trackHeight = this.visibleHeight();
            int thumbHeight = Math.max(16, trackHeight * trackHeight / Math.max(1, this.contentHeight()));
            int thumbY = this.listTop() + Math.round((trackHeight - thumbHeight) * this.scrollDisplay / max);
            if (theme().textured()) {
                Atlas.scrollbar(graphics, this.left + this.contentWidth + 2, this.listTop(), this.listBottom(), thumbY, thumbHeight);
            } else if (theme().stripesRows()) {
                this.placeBars();
                this.listBar.paint(graphics, Math.round(this.scrollDisplay), this.lastMouseX, this.lastMouseY);
            } else {
                boolean active = System.currentTimeMillis() - this.lastScrollAt < 900L;
                float lit = this.anim.of("scrollbar", active, 0.12);
                graphics.fill(trackX, this.listTop(), trackX + 2, this.listBottom(), Anim.fadeAlpha(Theme.now().scrollTrack(), 0.45F + 0.55F * lit));
                graphics.fill(trackX, thumbY, trackX + 2, thumbY + thumbHeight, Anim.fadeAlpha(Theme.now().scrollThumb(), 0.6F + 0.4F * lit));
            }
        }
    }

    private int pagerY() {
        return this.book != null ? this.book.contentBottom() - 17 : this.height - 44 + 10;
    }

    private List<CoProtScreen.PagerButton> pagerButtons() {
        List<CoProtScreen.PagerButton> buttons = new ArrayList<>();
        int total = this.lookup.totalPages();
        if (total <= 1) {
            return buttons;
        }

        int current = this.lookup.currentPage();
        TreeSet<Integer> pages = new TreeSet<>();
        pages.add(1);
        pages.add(total);

        for (int page = current - 2; page <= current + 2; page++) {
            if (page >= 1 && page <= total) {
                pages.add(page);
            }
        }

        record Slot(int page, String label) {
        }

        List<Slot> slots = new ArrayList<>();
        slots.add(new Slot(current - 1, "‹"));
        int previous = 0;

        for (int page : pages) {
            if (previous != 0 && page > previous + 1) {
                slots.add(new Slot(-1, "…"));
            }

            slots.add(new Slot(page, String.valueOf(page)));
            previous = page;
        }

        slots.add(new Slot(current + 1, "›"));
        int gap = 3;
        int totalWidth = 0;

        for (Slot slot : slots) {
            totalWidth += Math.max(16, this.font.width(slot.label()) + 8) + gap;
        }

        totalWidth -= gap;
        int x = this.centreX() - totalWidth / 2;

        for (Slot slot : slots) {
            int slotWidth = Math.max(16, this.font.width(slot.label()) + 8);
            buttons.add(new CoProtScreen.PagerButton(slot.page(), slot.label(), x, slotWidth));
            x += slotWidth + gap;
        }

        return buttons;
    }

    private void renderPager(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (this.book == null || !(AtlasAnim.progress(this, 300L, 1L) <= 0.0F)) {
            if (this.lookup.totalPages() <= 1) {
                this.pagerNote(graphics, Lang.str("cpg.pager.close"), this.pagerTextY(), theme().muted, mouseX, mouseY);
            } else if (!this.lookup.canNavigate()) {
                this.pagerNote(
                    graphics,
                    Lang.str("cpg.pager.no_links", this.lookup.currentPage(), this.lookup.totalPages()),
                    this.pagerTextY(),
                    theme().muted,
                    mouseX,
                    mouseY
                );
            } else {
                int y = this.pagerY();
                if (this.pageInputOpen) {
                    String hint = Lang.str("cpg.pager.jump.of", this.lookup.totalPages());
                    int captionX = this.pageInputLeft() - 8 - this.font.width(hint);
                    graphics.text(this.font, Component.literal(hint), captionX, y + 5, theme().muted, Theme.now().shadow());
                } else {
                    for (CoProtScreen.PagerButton button : this.pagerButtons()) {
                        boolean current = button.page() == this.lookup.currentPage();
                        boolean usable = !this.loader.isBatchActive() && this.isUsable(button);
                        boolean hovered = usable && mouseX >= button.x() && mouseX < button.x() + button.width() && mouseY >= y && mouseY < y + 18;
                        if (theme().textured()) {
                            if (current || hovered) {
                                Atlas.button(
                                    graphics,
                                    current ? Atlas.Button.PRIMARY : Atlas.Button.PLAIN,
                                    button.x(),
                                    y,
                                    button.width(),
                                    18,
                                    true,
                                    hovered && !current,
                                    false,
                                    false
                                );
                            }

                            Draw.centered(
                                graphics,
                                this.font,
                                Component.literal(button.label()),
                                button.x() + button.width() / 2,
                                y + 5,
                                current ? -924736 : (usable ? theme().text : theme().muted)
                            );
                        } else if (theme().stripesRows()) {
                            if (button.page() >= 0) {
                                Draw.vanillaButton(graphics, button.x(), y, button.width(), 18, usable || current, hovered || current);
                            }

                            Draw.centered(
                                graphics,
                                this.font,
                                Component.literal(button.label()),
                                button.x() + button.width() / 2,
                                y + 5,
                                !usable && !current ? theme().muted : theme().text
                            );
                        } else {
                            float lit = this.anim.of("pager" + button.page(), current ? 1.0F : (hovered ? 0.6F : 0.0F));
                            if (lit > 0.01F) {
                                int inset = Math.round(button.width() / 2.0F * (1.0F - Anim.easeOutCubic(lit)));
                                int colour = Anim.mix(theme().button, theme().buttonActive, current ? Math.min(1.0F, lit / 0.6F) : 0.0F);
                                Draw.rounded(
                                    graphics,
                                    button.x() + inset,
                                    y,
                                    button.x() + button.width() - inset,
                                    y + 18,
                                    theme().radius(),
                                    Anim.fadeAlpha(colour, Math.min(1.0F, lit * 1.6F))
                                );
                            }

                            float textLit = this.anim.of("pagerText" + button.page(), usable || current);
                            Draw.centered(
                                graphics,
                                this.font,
                                Component.literal(button.label()),
                                button.x() + button.width() / 2,
                                y + 5,
                                Anim.mix(theme().muted, theme().text, textLit)
                            );
                        }
                    }

                    if (this.loader.timedOut()) {
                        this.pagerNote(
                            graphics,
                            Lang.str("cpg.load.timeout"),
                            this.book != null ? this.listBottom() - 10 : this.height - 10,
                            theme().removed,
                            mouseX,
                            mouseY
                        );
                    }
                }
            }
        }
    }

    private boolean isUsable(CoProtScreen.PagerButton button) {
        return button.page() >= 1 && button.page() != this.lookup.currentPage() && this.lookup.commandForPage(button.page()) != null;
    }

    @Override
    public void clientTick() {
        if (this.autoLoadPending) {
            this.autoLoadPending = false;
            this.autoLoad();
        }

        if (this.jumping && this.loader.pendingPage() < 0) {
            this.jumping = false;
        }

        this.loader.tick();
        this.loader.expirePending(CoreProtectGui.host.nowMillis());
    }

    private Row rowAt(double mouseX, double mouseY) {
        if (!(mouseX < this.left) && !(mouseX > this.left + this.contentWidth) && !(mouseY < this.listTop()) && !(mouseY >= this.listBottom())) {
            int index = rowIndexAt(mouseY, this.listTop(), this.scrollDisplay, this.rowHeight());
            Row row = index >= 0 && index < this.visible.size() ? this.visible.get(index) : null;
            Long enters = row == null ? null : this.liveRows.get(row);
            return enters != null && enters > System.currentTimeMillis() ? null : row;
        } else {
            return null;
        }
    }

    private Row summaryRowAt(double mouseX, double mouseY) {
        if (!(mouseX < this.left) && !(mouseX > this.left + this.contentWidth) && !(mouseY < this.listTop()) && !(mouseY >= this.listBottom())) {
            int index = rowIndexAt(mouseY, this.listTop(), this.scrollDisplay, this.rowHeight());
            if (index >= 0 && index < this.totals.size()) {
                String key = this.totals.get(index).key();

                for (Row row : this.visible) {
                    if (Summary.keyOf(row.entry(), this.mode.groupBy()).equals(key)) {
                        return row;
                    }
                }

                return null;
            } else {
                return null;
            }
        } else {
            return null;
        }
    }

    static int rowIndexAt(double mouseY, int listTop, float scrollDisplay, int rowHeight) {
        return (int)((mouseY - listTop + Math.round(scrollDisplay)) / rowHeight);
    }

    private int pageInputLeft() {
        return this.centreX() - 30;
    }

    private int pageInputTop() {
        return this.pagerY() - 1;
    }

    private void openPageInput() {
        if (this.pageInputField != null) {
            this.removeWidget(this.pageInputField);
        }

        this.pageInputOpen = true;
        boolean themed = !theme().stripesRows();
        int boxX = this.pageInputLeft() + (themed ? 3 : 0);
        int boxWidth = 60 - (themed ? 6 : 0);
        ThemedEditBox box = new ThemedEditBox(this.font, boxX, this.pageInputTop(), boxWidth, 16, Lang.tr("cpg.pager.jump"));
        box.setHint(Lang.tr("cpg.pager.jump"));
        box.setMaxLength(6);
        if (themed) {
            box.setBordered(false);
            box.setTextColor(theme().text);
            box.centreText();
        }

        this.pageInputField = box;
        this.addRenderableWidget(this.pageInputField);
        this.setFocused(this.pageInputField);
        this.pageInputField.setFocused(true);
    }

    private void closePageInput() {
        this.pageInputOpen = false;
        if (this.pageInputField != null) {
            this.removeWidget(this.pageInputField);
            this.pageInputField = null;
        }
    }

    private void submitPageInput() {
        if (this.pageInputField != null) {
            String typed = this.pageInputField.getValue().strip();
            this.closePageInput();

            try {
                int page = Integer.parseInt(typed);
                if (page >= 1 && page <= this.lookup.totalPages()) {
                    this.goToPage(page);
                } else {
                    CoreProtectGui.notice(Lang.str("cpg.pager.out_of_range", this.lookup.totalPages()));
                }
            } catch (NumberFormatException var3) {
            }
        }
    }

    private void toggleHistory() {
        if (this.historyShown) {
            this.historyShown = false;
            this.historyRows = List.of();
            this.rebuildVisible();
            CoreProtectGui.notice(Lang.str("cpg.history.hidden"));
        } else {
            List<StoredEntry> stored = HistoryStore.forLookup(this.lookup);
            if (stored.isEmpty()) {
                CoreProtectGui.notice(Lang.str("cpg.history.empty"));
            } else {
                this.historyRows = Rows.fromStored(stored);
                this.historyShown = true;
                this.rebuildVisible();
                CoreProtectGui.notice(Lang.str("cpg.history.shown", this.visible.size()));
            }
        }
    }

    private void markOnMap(Row row) {
        if (!Waypoints.available()) {
            CoreProtectGui.notice(Lang.str("cpg.waypoint.no_map"));
        } else {
            if (Waypoints.create(row)) {
                CoreProtectGui.notice(Lang.str("cpg.waypoint.made", row.location().toString()));
            }
        }
    }

    private void teleportTo(Row row) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getConnection() != null) {
            String command = row.teleportCommand();
            minecraft.getConnection().sendCommand(command.startsWith("/") ? command.substring(1) : command);
            Mc.setScreen(null);
        }
    }

    private static boolean giveable(Row row) {
        return !row.icon().isEmpty();
    }

    private static CoProtScreen.GiveChoice choice(Component label, Component hint, boolean enabled, Runnable action) {
        return new CoProtScreen.GiveChoice(label, hint, enabled, () -> {
            action.run();
            return false;
        });
    }

    private List<CoProtScreen.RowMenu> rowMenus(Row row) {
        LogEntry entry = row.entry();
        Summary.GroupBy only = this.givePopupOnly;
        boolean player = only == null || only == Summary.GroupBy.PLAYER;
        String item = entry.isSign() ? null : entry.rawId();
        boolean byItem = item != null && (only == null || only == Summary.GroupBy.ITEM);
        String name = entry.cleanActor();
        String itemName = byItem ? row.displayName().getString() : null;
        Component filterHint = Lang.tr("cpg.row.hint.filter");
        List<CoProtScreen.GiveChoice> filter = new ArrayList<>();
        if (player) {
            filter.add(choice(Lang.tr("cpg.row.only_player", name), filterHint, true, () -> this.actorField.setValue("\"" + name + "\"")));
        }

        if (byItem) {
            filter.add(choice(Lang.tr("cpg.row.only_item", itemName), filterHint, true, () -> this.itemField.setValue("\"" + item + "\"")));
        }

        if (only == null || only == Summary.GroupBy.ACTION) {
            filter.add(choice(Lang.tr("cpg.row.only_action", Names.verb(entry.verb())), filterHint, true, () -> {
                this.filters.setAction(entry.verb());
                this.rebuildVisible();
            }));
        }

        List<CoProtScreen.GiveChoice> hide = new ArrayList<>();
        if (player) {
            hide.add(
                choice(
                    Lang.tr("cpg.row.exclude_player", name),
                    filterHint,
                    true,
                    () -> this.actorField.setValue(withTerm(this.actorField.getValue(), "-\"" + name + "\"", 128))
                )
            );
        }

        if (byItem) {
            hide.add(
                choice(
                    Lang.tr("cpg.row.exclude_item", itemName),
                    filterHint,
                    true,
                    () -> this.itemField.setValue(withTerm(this.itemField.getValue(), "-\"" + item + "\"", 128))
                )
            );
        }

        List<CoProtScreen.GiveChoice> lookups = new ArrayList<>();
        if (player) {
            lookups.add(this.lookupChoice(Lang.tr("cpg.row.lookup_player", name), "u", giveTarget(entry)));
        }

        if (byItem) {
            String bare = item.startsWith("minecraft:") ? item.substring("minecraft:".length()) : item;
            lookups.add(this.lookupChoice(Lang.tr("cpg.row.lookup_item", itemName), "i", bare));
        }

        List<CoProtScreen.GiveChoice> copies = new ArrayList<>();
        if (player) {
            copies.add(choice(Lang.tr("cpg.row.copy_player"), Lang.tr("cpg.row.hint.copy"), true, () -> copy(name)));
        }

        if (only == null && row.hasLocation()) {
            String where = row.location().toString();
            copies.add(choice(Lang.tr("cpg.row.copy_coords"), Lang.tr("cpg.row.hint.copy"), true, () -> copy(where)));
        }

        if (this.askedQuery != null && !this.askedQuery.isBlank()) {
            String queryCmd = this.askedQuery.startsWith("/") ? this.askedQuery : "/" + this.askedQuery;
            copies.add(choice(Component.literal("Copy Lookup Command"), Component.literal(queryCmd), true, () -> copy(queryCmd)));
        }

        String broadRb = Rollback.broadCommand(row, "rollback", "1h", "100", false);
        String broadRb1d = Rollback.broadCommand(row, "rollback", "1d", "100", false);
        String broadRbGlobal = Rollback.broadCommand(row, "rollback", "1h", "#global", false);
        String broadPrev1h = Rollback.broadCommand(row, "rollback", "1h", "100", true);
        if (broadRb != null) {
            String broadRbSlash = "/" + broadRb;
            copies.add(choice(Component.literal("Copy Rollback (1h, r:100)"), Component.literal(broadRbSlash), true, () -> copy(broadRbSlash)));
            copies.add(choice(Component.literal("Copy Rollback (1d, r:100)"), Component.literal("/" + broadRb1d), true, () -> copy("/" + broadRb1d)));
            copies.add(choice(Component.literal("Copy Rollback (1h, #global)"), Component.literal("/" + broadRbGlobal), true, () -> copy("/" + broadRbGlobal)));
            copies.add(choice(Component.literal("Copy Preview (1h, r:100)"), Component.literal("/" + broadPrev1h), true, () -> copy("/" + broadPrev1h)));
            String broadRs = Rollback.broadCommand(row, "restore", "1h", "100", false);
            String broadRs1d = Rollback.broadCommand(row, "restore", "1d", "100", false);
            if (broadRs != null) {
                copies.add(choice(Component.literal("Copy Restore (1h, r:100)"), Component.literal("/" + broadRs), true, () -> copy("/" + broadRs)));
                copies.add(choice(Component.literal("Copy Restore (1d, r:100)"), Component.literal("/" + broadRs1d), true, () -> copy("/" + broadRs1d)));
            }
            copies.add(choice(Component.literal("Fill Chat: Rollback (1h, r:100)"), Component.literal("Opens chat with " + broadRbSlash), true, () -> fillChat(broadRbSlash)));
            if (broadRs != null) {
                copies.add(choice(Component.literal("Fill Chat: Restore (1h, r:100)"), Component.literal("Opens chat with /" + broadRs), true, () -> fillChat("/" + broadRs)));
            }
        }

        if (only == null && this.rollbackable(row)) {
            String exactRb = "/" + Rollback.command(row);
            copies.add(choice(Component.literal("Copy Row Rollback (r:2)"), Component.literal(exactRb), true, () -> copy(exactRb)));
        }

        List<CoProtScreen.GiveChoice> operator = only != null
            || !giveable(row) && !this.rollbackable(row) && !Rollback.waitsForOffset(row) && broadRb == null
            ? List.of()
            : this.giveChoices(row);
        List<CoProtScreen.RowMenu> menus = new ArrayList<>();
        addMenu(menus, "cpg.row.menu.filter", false, filter);
        addMenu(menus, "cpg.row.menu.hide", false, hide);
        addMenu(menus, "cpg.row.menu.lookup", false, lookups);
        addMenu(menus, "cpg.row.menu.copy", false, copies);
        addMenu(menus, "cpg.row.menu.operator", !menus.isEmpty(), operator);
        return menus;
    }

    private static void addMenu(List<CoProtScreen.RowMenu> menus, String key, boolean separated, List<CoProtScreen.GiveChoice> entries) {
        if (!entries.isEmpty()) {
            menus.add(new CoProtScreen.RowMenu(Lang.tr(key), separated, entries));
        }
    }

    private String popupTitle(Row row) {
        LogEntry entry = row.entry();
        Summary.GroupBy only = this.givePopupOnly;
        List<String> parts = new ArrayList<>();
        if (only == null || only == Summary.GroupBy.PLAYER) {
            parts.add(entry.cleanActor());
        }

        if (!entry.isSign() && (only == null || only == Summary.GroupBy.ITEM)) {
            parts.add(row.displayName().getString());
        }

        if (only == Summary.GroupBy.ACTION) {
            parts.add(Names.verb(entry.verb()));
        }

        return String.join(" · ", parts);
    }

    static String withTerm(String current, String term, int max) {
        if (current != null && !current.isBlank()) {
            String joined = current.strip() + ", " + term;
            return joined.length() > max ? term : joined;
        } else {
            return term;
        }
    }

    static Templates.Saved rowLookup(String asked, String key, String value) {
        Templates.Saved saved = new Templates.Saved();
        if ("u".equals(key)) {
            saved.users.add(value);
        } else {
            saved.include.add(value);
        }

        if (asked != null) {
            for (String token : asked.strip().split("\\s+")) {
                if (token.startsWith("t:")) {
                    saved.time = token.substring(2);
                } else if (token.startsWith("r:")) {
                    saved.radius = token.substring(2);
                }
            }
        }

        if (saved.time.isBlank()) {
            saved.time = "3d";
        }

        return saved;
    }

    private CoProtScreen.GiveChoice lookupChoice(Component label, String key, String value) {
        Templates.Saved saved = rowLookup(this.askedQuery, key, value);
        AdminCommand.Result result = AdminCommand.build("lookup", Templates.params("lookup", saved), Templates.hashtags("lookup", saved));
        String problem = CommandRules.problemKey("lookup", saved);
        Component hint = problem != null
            ? Lang.tr(problem)
            : (!result.fits() ? Lang.tr("cpg.commands.too_long") : Lang.tr("cpg.row.hint.lookup", result.command()));
        return choice(label, hint, problem == null && result.fits(), () -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.getConnection() != null) {
                CoreProtectGui.expectResult(result.command());
                minecraft.getConnection().sendCommand(result.command());
                Templates.remember("lookup", saved);
                CoreProtectGui.notice(Lang.str("cpg.commands.sent", "/" + result.command()));
            }
        });
    }

    private static void copy(String text) {
        Minecraft.getInstance().keyboardHandler.setClipboard(text);
        CoreProtectGui.notice(Lang.str("cpg.row.copied", text));
    }

    private static void fillChat(String text) {
        Mc.setScreen(new ChatScreen(text, false));
    }

    private List<CoProtScreen.GiveChoice> giveChoices(Row row) {
        LogEntry entry = row.entry();
        boolean actorIsPlayer = !entry.isContainer() && !entry.isCreature();
        List<CoProtScreen.GiveChoice> choices = new ArrayList<>();
        choices.add(
            choice(
                Lang.tr("cpg.give.actor", entry.cleanActor()),
                actorIsPlayer ? Lang.tr("cpg.give.hint.give", this.giveCommandPreview(giveTarget(entry), row)) : Lang.tr("cpg.give.hint.not_a_player"),
                actorIsPlayer,
                () -> this.giveItem(giveTarget(entry), row)
            )
        );
        choices.add(
            choice(
                Lang.tr("cpg.give.self"), Lang.tr("cpg.give.hint.give", this.giveCommandPreview(selfName(), row)), true, () -> this.giveItem(selfName(), row)
            )
        );
        choices.add(
            choice(
                Lang.tr("cpg.give.creative"),
                Lang.tr(inCreative() ? "cpg.give.hint.creative" : "cpg.give.hint.needs_creative"),
                inCreative(),
                () -> this.giveViaCreative(row)
            )
        );
        if (this.rollbackable(row)) {
            String previewExact = Rollback.previewCommand(row, 2);
            if (previewExact != null) {
                choices.add(
                    choice(
                        Component.literal("Preview Rollback (r:2)"),
                        Component.literal("/" + previewExact),
                        true,
                        () -> this.sendRawCommand(previewExact)
                    )
                );
            }
            String confirmKey = switch (Rollback.effect(entry)) {
                case GIVES_TO_PLAYER -> "cpg.give.rollback_confirm_player";
                case TAKES_FROM_PLAYER -> "cpg.give.rollback_confirm_takes";
                case REFILLS_CONTAINER -> "cpg.give.rollback_confirm";
                case null, default -> "cpg.give.rollback_confirm_world";
            };
            choices.add(
                this.armed(
                    "cpg.give.rollback",
                    confirmKey,
                    CoProtScreen.Armed.ROLLBACK,
                    Lang.tr("cpg.give.hint.rollback", String.valueOf(Rollback.command(row))),
                    () -> this.runRollback(row)
                )
            );
            choices.add(
                this.armed(
                    "cpg.give.restore",
                    "cpg.give.restore_confirm",
                    CoProtScreen.Armed.RESTORE,
                    Lang.tr("cpg.give.hint.restore", String.valueOf(Rollback.restoreCommand(row))),
                    () -> this.runRestore(row)
                )
            );
        } else if (Rollback.waitsForOffset(row)) {
            choices.add(choice(Lang.tr("cpg.give.rollback"), Lang.tr("cpg.give.hint.rollback_offset"), false, () -> {}));
        }

        String preview1h = Rollback.broadCommand(row, "rollback", "1h", "100", true);
        String rb1h = Rollback.broadCommand(row, "rollback", "1h", "100", false);
        String preview1d = Rollback.broadCommand(row, "rollback", "1d", "100", true);
        String rb1d = Rollback.broadCommand(row, "rollback", "1d", "100", false);
        String rbGlobal = Rollback.broadCommand(row, "rollback", "1h", "#global", false);
        String previewRs1h = Rollback.broadCommand(row, "restore", "1h", "100", true);
        String rs1h = Rollback.broadCommand(row, "restore", "1h", "100", false);
        if (preview1h != null && rb1h != null) {
            choices.add(
                choice(
                    Component.literal("Preview Rollback (1h, r:100)"),
                    Component.literal("/" + preview1h),
                    true,
                    () -> this.sendRawCommand(preview1h)
                )
            );
            choices.add(
                choice(
                    Component.literal("Preview Rollback (1d, r:100)"),
                    Component.literal("/" + preview1d),
                    true,
                    () -> this.sendRawCommand(preview1d)
                )
            );
            choices.add(
                choice(
                    Component.literal("Preview Restore (1h, r:100)"),
                    Component.literal("/" + previewRs1h),
                    true,
                    () -> this.sendRawCommand(previewRs1h)
                )
            );
            choices.add(
                new CoProtScreen.GiveChoice(
                    Component.literal(this.armed == CoProtScreen.Armed.ROLLBACK_100 ? "Confirm Rollback (1h, r:100)!" : "Rollback (1h, r:100)"),
                    Component.literal("/" + rb1h),
                    true,
                    () -> {
                        if (this.armed != CoProtScreen.Armed.ROLLBACK_100) {
                            this.armed = CoProtScreen.Armed.ROLLBACK_100;
                            return true;
                        } else {
                            this.sendRawCommand(rb1h);
                            return false;
                        }
                    }
                )
            );
            choices.add(
                new CoProtScreen.GiveChoice(
                    Component.literal(this.armed == CoProtScreen.Armed.ROLLBACK_1D ? "Confirm Rollback (1d, r:100)!" : "Rollback (1d, r:100)"),
                    Component.literal("/" + rb1d),
                    true,
                    () -> {
                        if (this.armed != CoProtScreen.Armed.ROLLBACK_1D) {
                            this.armed = CoProtScreen.Armed.ROLLBACK_1D;
                            return true;
                        } else {
                            this.sendRawCommand(rb1d);
                            return false;
                        }
                    }
                )
            );
            choices.add(
                new CoProtScreen.GiveChoice(
                    Component.literal(this.armed == CoProtScreen.Armed.ROLLBACK_GLOBAL ? "Confirm Rollback (#global)!" : "Rollback (1h, #global)"),
                    Component.literal("/" + rbGlobal),
                    true,
                    () -> {
                        if (this.armed != CoProtScreen.Armed.ROLLBACK_GLOBAL) {
                            this.armed = CoProtScreen.Armed.ROLLBACK_GLOBAL;
                            return true;
                        } else {
                            this.sendRawCommand(rbGlobal);
                            return false;
                        }
                    }
                )
            );
            choices.add(
                new CoProtScreen.GiveChoice(
                    Component.literal(this.armed == CoProtScreen.Armed.RESTORE_100 ? "Confirm Restore (1h, r:100)!" : "Restore (1h, r:100)"),
                    Component.literal("/" + rs1h),
                    true,
                    () -> {
                        if (this.armed != CoProtScreen.Armed.RESTORE_100) {
                            this.armed = CoProtScreen.Armed.RESTORE_100;
                            return true;
                        } else {
                            this.sendRawCommand(rs1h);
                            return false;
                        }
                    }
                )
            );
            choices.add(
                choice(
                    Component.literal("Open in Rollback GUI (r:100)"),
                    Component.literal("Prefill Rollback form for " + entry.cleanActor()),
                    true,
                    () -> Mc.setScreen(new RollbackScreen(this).prefill(entry.actor(), Rollback.cleanAgeDuration(row), "100"))
                )
            );
            choices.add(
                choice(
                    Component.literal("Open in Restore GUI (r:100)"),
                    Component.literal("Prefill Restore form for " + entry.cleanActor()),
                    true,
                    () -> Mc.setScreen(new RestoreScreen(this).prefill(entry.actor(), Rollback.cleanAgeDuration(row), "100"))
                )
            );
        }

        return choices;
    }

    static String giveTarget(LogEntry entry) {
        return entry.actor();
    }

    private String giveCommandPreview(String target, Row row) {
        ItemCommand.Result result = ItemCommand.give(target, row.icon(), row.entry().count(), row.hasDetail());
        return result == null ? "—" : "/" + result.command();
    }

    private CoProtScreen.GiveChoice armed(String label, String confirmLabel, CoProtScreen.Armed which, Component hint, Runnable action) {
        return new CoProtScreen.GiveChoice(Lang.tr(this.armed == which ? confirmLabel : label), hint, true, () -> {
            if (this.armed != which) {
                this.armed = which;
                return true;
            } else {
                action.run();
                return false;
            }
        });
    }

    private static String selfName() {
        return Minecraft.getInstance().getUser().getName();
    }

    private void giveItem(String target, Row row) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getConnection() != null) {
            ItemCommand.Result result = ItemCommand.give(target, row.icon(), row.entry().count(), row.hasDetail());
            if (result != null) {
                minecraft.getConnection().sendCommand(result.command());
                if (result.fidelity() == ItemCommand.Fidelity.TRUNCATED) {
                    CoreProtectGui.notice(Lang.str("cpg.give.too_long"));
                }
            }
        }
    }

    private static boolean inCreative() {
        return Minecraft.getInstance().player != null && Minecraft.getInstance().player.isCreative();
    }

    private void giveViaCreative(Row row) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && minecraft.gameMode != null && inCreative()) {
            ItemStack stack = row.icon().copy();
            if (!stack.isEmpty()) {
                stack.setCount(Math.max(1, Math.min(row.entry().count(), stack.getMaxStackSize())));
                int slot = minecraft.player.getInventory().getFreeSlot();
                if (slot < 0) {
                    CoreProtectGui.notice(Lang.str("cpg.give.inventory_full"));
                } else {
                    minecraft.player.getInventory().setItem(slot, stack);
                    int menuSlot = Inventory.isHotbarSlot(slot) ? slot + 36 : slot;
                    minecraft.gameMode.handleCreativeModeItemAdd(stack, menuSlot);
                    CoreProtectGui.notice(Lang.str("cpg.give.creative_done"));
                }
            }
        }
    }

    private boolean rollbackable(Row row) {
        return Rollback.possible(row);
    }

    private void sendRawCommand(String command) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getConnection() != null && command != null && !command.isBlank()) {
            minecraft.getConnection().sendCommand(command);
            CoreProtectGui.notice(Lang.str("cpg.commands.sent", "/" + command));
        }
    }

    private void runRollback(Row row) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getConnection() != null) {
            String command = Rollback.command(row);
            if (command != null) {
                minecraft.getConnection().sendCommand(command);
                CoreProtectGui.notice(Lang.str("cpg.give.rollback_sent", command));
            }
        }
    }

    private void runRestore(Row row) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getConnection() != null) {
            String command = Rollback.restoreCommand(row);
            if (command != null) {
                minecraft.getConnection().sendCommand(command);
                CoreProtectGui.notice(Lang.str("cpg.give.restore_sent", command));
            }
        }
    }

    static int fitOnScreen(int at, int size, int screen, int margin) {
        return Math.max(margin, Math.min(at, screen - size - margin));
    }

    static int submenuX(int menuX, int menuWidth, int subWidth, int screen, int margin) {
        int right = menuX + menuWidth + 2;
        if (right + subWidth + margin <= screen) {
            return right;
        }

        int left = menuX - 2 - subWidth;
        return left >= margin ? left : fitOnScreen(right, subWidth, screen, margin);
    }

    private int menuWidth(List<Component> labels, int extra, String title) {
        int widest = this.font.width(title);

        for (Component label : labels) {
            widest = Math.max(widest, this.font.width(label) + extra);
        }

        int cap = Math.max(80, this.width * 2 / 5) - 8;
        return Math.min(widest, cap) + 8;
    }

    private int arrowRoom() {
        return this.font.width(" ›") + 2;
    }

    private CoProtScreen.MenuBox topBox(List<CoProtScreen.RowMenu> menus, String title) {
        int w = this.menuWidth(menus.stream().map(CoProtScreen.RowMenu::label).toList(), this.arrowRoom(), title);
        int[] tops = new int[menus.size()];
        int y = 15;

        for (int i = 0; i < menus.size(); i++) {
            y += menus.get(i).separated() ? 5 : 0;
            tops[i] = y;
            y += 12;
        }

        int h = y + 2;
        int x = fitOnScreen((int)this.givePopupX, w, this.width, 3);
        int top = fitOnScreen((int)this.givePopupY, h, this.height, 3);

        for (int i = 0; i < tops.length; i++) {
            tops[i] += top;
        }

        return new CoProtScreen.MenuBox(x, top, w, h, tops);
    }

    private CoProtScreen.MenuBox subBox(CoProtScreen.MenuBox top, int index, List<CoProtScreen.GiveChoice> entries) {
        int w = this.menuWidth(entries.stream().map(CoProtScreen.GiveChoice::label).toList(), 0, "");
        int h = entries.size() * 12 + 4;
        int x = submenuX(top.x(), top.width(), w, this.width, 3);
        int y = fitOnScreen(top.tops()[index] - 2, h, this.height, 3);
        int[] tops = new int[entries.size()];

        for (int i = 0; i < tops.length; i++) {
            tops[i] = y + 2 + i * 12;
        }

        return new CoProtScreen.MenuBox(x, y, w, h, tops);
    }

    private List<CoProtScreen.RowMenu> popupMenus() {
        List<CoProtScreen.RowMenu> menus = this.rowMenus(this.givePopupRow);
        if (this.givePopupFocus >= menus.size()) {
            this.givePopupFocus = -1;
        }

        if (this.givePopupSub >= menus.size()) {
            this.givePopupSub = -1;
        }

        if (this.givePopupSub < 0 || this.givePopupSubFocus >= menus.get(this.givePopupSub).entries().size()) {
            this.givePopupSubFocus = -1;
        }

        return menus;
    }

    private void paintMenuFrame(GuiGraphicsExtractor graphics, CoProtScreen.MenuBox box) {
        if (theme().stripesRows()) {
            Draw.vanillaPopup(graphics, box.x(), box.y(), box.width(), box.height());
        } else {
            graphics.fill(box.x() - 1, box.y() - 1, box.x() + box.width() + 1, box.y() + box.height() + 1, Theme.now().frame());
            graphics.fill(box.x(), box.y(), box.x() + box.width(), box.y() + box.height(), theme().panel);
        }
    }

    private void paintMenuHighlight(GuiGraphicsExtractor graphics, int x, int rowY, int right) {
        if (theme().stripesRows()) {
            Draw.vanillaSelection(graphics, x, rowY, right, rowY + 12, true);
        } else {
            graphics.fill(x, rowY, right, rowY + 12, theme().rowHover);
        }
    }

    private void renderGivePopup(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        List<CoProtScreen.RowMenu> menus = this.popupMenus();
        String title = this.popupTitle(this.givePopupRow);
        CoProtScreen.MenuBox top = this.topBox(menus, title);
        boolean moved = mouseX != this.givePopupMouseX || mouseY != this.givePopupMouseY;
        this.givePopupMouseX = mouseX;
        this.givePopupMouseY = mouseY;
        boolean onSub = this.givePopupSub >= 0 && this.subBox(top, this.givePopupSub, menus.get(this.givePopupSub).entries()).contains(mouseX, mouseY);
        if (moved && !onSub) {
            int over = top.entryAt(mouseX, mouseY);
            if (over >= 0 && over != this.givePopupSub) {
                this.openSubmenu(over, false);
            }
        }

        int inner = top.width() - 8;
        this.paintMenuFrame(graphics, top);
        String shownTitle = this.trim(title, inner);
        graphics.text(this.font, Component.literal(shownTitle), top.x() + 4, top.y() + 3, theme().muted, Theme.now().shadow());
        graphics.fill(top.x(), top.y() + 12 + 1, top.x() + top.width(), top.y() + 12 + 2, Theme.now().divider());

        for (int i = 0; i < menus.size(); i++) {
            CoProtScreen.RowMenu menu = menus.get(i);
            int rowY = top.tops()[i];
            if (menu.separated()) {
                int rule = rowY - 2 - 1;
                graphics.fill(top.x() + 4, rule, top.x() + top.width() - 4, rule + 1, Theme.now().divider());
            }

            if (i == this.givePopupFocus || i == this.givePopupSub) {
                this.paintMenuHighlight(graphics, top.x(), rowY, top.x() + top.width());
            }

            graphics.text(
                this.font,
                Component.literal(this.trim(menu.label().getString(), inner - this.arrowRoom())),
                top.x() + 4,
                rowY + 2,
                theme().text,
                Theme.now().shadow()
            );
            graphics.text(this.font, Component.literal("›"), top.x() + top.width() - 4 - this.font.width("›"), rowY + 2, theme().muted, Theme.now().shadow());
        }

        Component tooltip = null;
        int tipX = mouseX;
        int tipY = mouseY;
        if (!onSub && !shownTitle.equals(title) && mouseY >= top.y() && mouseY < top.y() + 12 && top.contains(mouseX, mouseY)) {
            tooltip = Component.literal(title);
        }

        if (this.givePopupSub >= 0) {
            List<CoProtScreen.GiveChoice> entries = menus.get(this.givePopupSub).entries();
            CoProtScreen.MenuBox sub = this.subBox(top, this.givePopupSub, entries);
            int over = sub.entryAt(mouseX, mouseY);
            if (moved && over >= 0) {
                this.givePopupSubFocus = over;
            }

            int subInner = sub.width() - 8;
            this.paintMenuFrame(graphics, sub);

            for (int i = 0; i < entries.size(); i++) {
                CoProtScreen.GiveChoice choice = entries.get(i);
                int rowY = sub.tops()[i];
                String label = choice.label().getString();
                String shown = this.trim(label, subInner);
                if (i == this.givePopupSubFocus) {
                    if (choice.enabled()) {
                        this.paintMenuHighlight(graphics, sub.x(), rowY, sub.x() + sub.width());
                    }

                    tooltip = shown.equals(label) ? choice.hint() : Component.literal(label + "\n" + choice.hint().getString());
                    if (over != i) {
                        tipX = sub.x() + sub.width();
                        tipY = rowY + 12 + 12;
                    }
                }

                graphics.text(this.font, Component.literal(shown), sub.x() + 4, rowY + 2, choice.enabled() ? theme().text : theme().muted, Theme.now().shadow());
            }
        }

        if (tooltip != null && !tooltip.getString().isEmpty()) {
            Draw.tooltipNow(graphics, this.font, tooltip, tipX, tipY, true);
        }
    }

    private boolean overGivePopup(double x, double y) {
        List<CoProtScreen.RowMenu> menus = this.popupMenus();
        CoProtScreen.MenuBox top = this.topBox(menus, this.popupTitle(this.givePopupRow));
        return top.contains(x, y) || this.givePopupSub >= 0 && this.subBox(top, this.givePopupSub, menus.get(this.givePopupSub).entries()).contains(x, y);
    }

    private void openSubmenu(int index, boolean keyboard) {
        if (index != this.givePopupSub) {
            this.armed = CoProtScreen.Armed.NONE;
        }

        this.givePopupFocus = index;
        this.givePopupSub = index;
        this.givePopupSubFocus = keyboard ? 0 : -1;
    }

    private boolean handleGivePopupClick(MouseButtonEvent event) {
        List<CoProtScreen.RowMenu> menus = this.popupMenus();
        CoProtScreen.MenuBox top = this.topBox(menus, this.popupTitle(this.givePopupRow));
        if (this.givePopupSub >= 0) {
            List<CoProtScreen.GiveChoice> entries = menus.get(this.givePopupSub).entries();
            CoProtScreen.MenuBox sub = this.subBox(top, this.givePopupSub, entries);
            int onSub = sub.entryAt(event.x(), event.y());
            if (onSub >= 0) {
                CoProtScreen.GiveChoice choice = entries.get(onSub);
                if (choice.enabled() && !choice.action().getAsBoolean()) {
                    Telemetry.countMenu(choice.label());
                    this.closeGivePopup();
                }

                return true;
            }

            if (sub.contains(event.x(), event.y())) {
                return true;
            }
        }

        int onTop = top.entryAt(event.x(), event.y());
        if (onTop >= 0) {
            this.openSubmenu(onTop, false);
            return true;
        }

        if (!top.contains(event.x(), event.y())) {
            this.closeGivePopup();
        }

        return true;
    }

    private boolean handleGivePopupKey(KeyEvent event) {
        List<CoProtScreen.RowMenu> menus = this.popupMenus();
        boolean back = event.isLeft() || event.key() == 41;
        if (this.givePopupSubFocus >= 0) {
            List<CoProtScreen.GiveChoice> entries = menus.get(this.givePopupSub).entries();
            if (event.isUp() || event.isDown()) {
                this.givePopupSubFocus = step(this.givePopupSubFocus, event.isDown(), entries.size());
                narrateChoice(entries.get(this.givePopupSubFocus));
                return true;
            }

            if (back) {
                this.givePopupSub = -1;
                this.givePopupSubFocus = -1;
                this.armed = CoProtScreen.Armed.NONE;
                narrate(menus.get(this.givePopupFocus).label());
                return true;
            }

            if (event.isSelection()) {
                CoProtScreen.GiveChoice choice = entries.get(this.givePopupSubFocus);
                if (!choice.enabled()) {
                    return true;
                }

                if (choice.action().getAsBoolean()) {
                    narrateChoice(this.popupMenus().get(this.givePopupSub).entries().get(this.givePopupSubFocus));
                } else {
                    Telemetry.countMenu(choice.label());
                    this.closeGivePopup();
                }

                return true;
            } else {
                return event.isRight();
            }
        } else if (!event.isUp() && !event.isDown()) {
            if ((event.isRight() || event.isSelection()) && this.givePopupFocus >= 0) {
                this.openSubmenu(this.givePopupFocus, true);
                narrateChoice(menus.get(this.givePopupFocus).entries().get(0));
                return true;
            } else if (event.key() == 41) {
                this.closeGivePopup();
                return true;
            } else {
                return event.isLeft() || event.isRight();
            }
        } else {
            this.givePopupFocus = step(this.givePopupFocus, event.isDown(), menus.size());
            this.givePopupSub = -1;
            narrate(menus.get(this.givePopupFocus).label());
            return true;
        }
    }

    private static int step(int from, boolean down, int size) {
        int start = from >= 0 ? from : (down ? -1 : size);
        return Math.floorMod(start + (down ? 1 : -1), size);
    }

    private static void narrateChoice(CoProtScreen.GiveChoice choice) {
        narrate(Component.empty().append(choice.label()).append(". ").append(choice.hint()));
    }

    private static void narrate(Component text) {
        Minecraft.getInstance().getNarrator().saySystemNow(text);
    }

    private void closeGivePopup() {
        this.givePopupRow = null;
        this.givePopupOnly = null;
        this.givePopupFocus = -1;
        this.givePopupSub = -1;
        this.givePopupSubFocus = -1;
        this.armed = CoProtScreen.Armed.NONE;
    }

    private void goToPage(int page) {
        this.jumping = true;
        this.loader.requestPage(page);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        this.syncVisible();
        if (this.overPanel(mouseX, mouseY) || this.overMenu(mouseX, mouseY)) {
            return true;
        } else if (this.helpOpen) {
            this.helpScroll -= (int)(scrollY * (9 + 1) * 3.0);
            this.clampHelpScroll();
            return true;
        } else {
            this.scroll = this.scroll - (int)(scrollY * this.rowHeight());
            this.clampScroll();
            return true;
        }
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        this.syncVisible();
        this.placeBars();
        if (this.helpBar.dragging()) {
            this.helpScroll = this.helpBar.drag(event.y(), this.helpScroll);
            this.helpScrollDisplay = this.helpScroll;
            return true;
        } else if (this.listBar.dragging()) {
            this.scroll = this.listBar.drag(event.y(), this.scroll);
            this.scrollDisplay = this.scroll;
            this.lastScrollAt = System.currentTimeMillis();
            return true;
        } else {
            return super.mouseDragged(event, dragX, dragY);
        }
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        this.listBar.release();
        this.helpBar.release();
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        this.syncVisible();
        if (!AtlasAnim.ready((int)event.x(), (int)event.y())) {
            return true;
        }

        if (this.givePopupRow != null) {
            return ThemedButton.dropsDoubleClick(doubled, this.armed != CoProtScreen.Armed.NONE) ? true : this.handleGivePopupClick(event);
        }

        if (!this.compact || !this.menuOpen && !this.filtersOpen) {
            if (super.mouseClicked(event, doubled)) {
                return true;
            }

            if (this.spread() && this.helpOpen && event.x() >= this.book.leftContentLeft() && event.x() < this.book.leftContentRight()) {
                for (int[] pick : this.contentsPicks) {
                    if (event.y() >= pick[1] && event.y() < pick[2]) {
                        this.showHelpTopic(HELP_TOPICS.get(pick[0]));
                        return true;
                    }
                }
            }

            if (event.button() == 1 && this.spread() && !this.helpOpen && event.x() >= this.book.leftContentLeft() && event.x() < this.book.leftContentRight()) {
                for (CoProtScreen.SummaryPick pick : this.summaryPicks) {
                    if (event.y() >= pick.top() && event.y() < pick.bottom()) {
                        this.actorField.setValue(pick.player());
                        return true;
                    }
                }
            }

            this.placeBars();
            if (this.helpOpen && this.helpBar.handles(event.x(), event.y())) {
                this.helpScroll = this.helpBar.press(event.x(), event.y(), this.helpScroll);
                this.helpScrollDisplay = this.helpScroll;
                return true;
            }

            if (!this.helpOpen && this.listBar.handles(event.x(), event.y())) {
                this.scroll = this.listBar.press(event.x(), event.y(), this.scroll);
                this.scrollDisplay = this.scroll;
                this.lastScrollAt = System.currentTimeMillis();
                return true;
            }

            if (this.helpOpen) {
                int card = this.helpCardAt(event.x(), event.y());
                if (card >= 0) {
                    this.showHelpTopic(HELP_TOPICS.get(card));
                } else if (this.helpTopic != null && event.y() >= this.listBottom()) {
                    this.showHelpTopic(null);
                }

                return true;
            } else {
                if (event.button() == 3 && !this.loader.isBatchActive() && this.loader.pendingPage() < 0 && this.mode != ViewMode.RAW) {
                    Row clicked = this.mode.isSummary() ? this.summaryRowAt(event.x(), event.y()) : this.rowAt(event.x(), event.y());
                    if (clicked != null) {
                        this.givePopupRow = clicked;
                        this.givePopupOnly = this.mode.groupBy();
                        this.armed = CoProtScreen.Armed.NONE;
                        this.givePopupFocus = -1;
                        this.givePopupSub = -1;
                        this.givePopupSubFocus = -1;
                        this.givePopupX = event.x();
                        this.givePopupY = event.y();
                        this.givePopupMouseX = (int)event.x();
                        this.givePopupMouseY = (int)event.y();
                        if (this.rowMenus(clicked).isEmpty()) {
                            this.closeGivePopup();
                        } else {
                            this.setFocused(null);
                            narrate(Component.empty().append(Lang.tr("cpg.row.title")).append(". ").append(this.popupTitle(clicked)));
                        }

                        return true;
                    }
                }

                if (event.button() == 1 && event.y() >= this.headerY() - 2 && event.y() < this.headerY() + 10) {
                    if (this.mode.isSummary()) {
                        for (CoProtScreen.SummaryHeaderSlot slot : this.summaryHeaderSlots()) {
                            if (event.x() >= slot.x() && event.x() < slot.x() + slot.width()) {
                                if (this.summarySort == slot.key()) {
                                    this.summaryDescending = !this.summaryDescending;
                                } else {
                                    this.summarySort = slot.key();
                                    this.summaryDescending = true;
                                }

                                this.rebuildVisible();
                                return true;
                            }
                        }

                        return true;
                    }

                    for (CoProtScreen.HeaderSlot slot : this.headerSlots()) {
                        if (event.x() >= slot.x() && event.x() < slot.x() + slot.width()) {
                            this.filters.toggleSort(slot.key());
                            this.rebuildVisible();
                            return true;
                        }
                    }
                }

                if (event.button() == 1 && !this.loader.isBatchActive() && this.loader.pendingPage() < 0 && !this.mode.isSummary() && this.mode != ViewMode.RAW
                    )
                 {
                    Row clicked = this.rowAt(event.x(), event.y());
                    if (clicked != null && clicked.hasLocation()) {
                        if ((event.modifiers() & 1) != 0 && clicked.canTeleport()) {
                            this.teleportTo(clicked);
                        } else {
                            this.markOnMap(clicked);
                        }

                        return true;
                    }
                }

                if (!this.loader.isBatchActive() && this.loader.pendingPage() < 0 && this.lookup.canNavigate()) {
                    int y = this.pagerY();
                    if (event.y() >= y && event.y() < y + 18) {
                        for (CoProtScreen.PagerButton button : this.pagerButtons()) {
                            if (!(event.x() < button.x()) && !(event.x() >= button.x() + button.width())) {
                                if (button.page() < 0) {
                                    this.openPageInput();
                                    return true;
                                }

                                if (this.isUsable(button)) {
                                    this.goToPage(button.page());
                                    return true;
                                }
                            }
                        }
                    }
                }

                return false;
            }
        } else {
            boolean onToggle = this.menuButton != null && this.menuButton.isMouseOver(event.x(), event.y())
                || this.filtersButton != null && this.filtersButton.isMouseOver(event.x(), event.y());
            if (!this.overMenu(event.x(), event.y()) && !this.overPanel(event.x(), event.y()) && !onToggle) {
                this.menuOpen = false;
                this.filtersOpen = false;
                this.applyFloatingVisibility();
                return true;
            } else {
                super.mouseClicked(event, doubled);
                return true;
            }
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        this.syncVisible();
        if (this.givePopupRow != null && this.handleGivePopupKey(event)) {
            return true;
        }

        if (this.pageInputOpen && event.isConfirmation()) {
            this.submitPageInput();
            return true;
        }

        if (event.key() == 41) {
            if (this.compact && (this.menuOpen || this.filtersOpen)) {
                if (this.menuOpen) {
                    this.menuOpen = false;
                } else {
                    this.filtersOpen = false;
                }

                this.applyFloatingVisibility();
                return true;
            }

            if (this.pageInputOpen) {
                this.closePageInput();
                return true;
            }

            if (this.helpOpen) {
                if (this.helpTopic != null) {
                    this.showHelpTopic(null);
                } else {
                    this.toggleHelp();
                }

                return true;
            }

            if (this.loader.isBatchActive() || this.loader.isRefreshing()) {
                this.loader.stop();
                return true;
            }
        }

        return super.keyPressed(event);
    }

    private void pagerNote(GuiGraphicsExtractor graphics, String text, int y, int colour, int mouseX, int mouseY) {
        String shown = this.trim(text, this.contentWidth - 4);
        Draw.centered(graphics, this.font, shown, this.centreX(), y, colour);
        int w = this.font.width(shown);
        if (!shown.equals(text) && mouseY >= y - 2 && mouseY < y + 10 && mouseX >= this.centreX() - w / 2 && mouseX < this.centreX() + w / 2) {
            Draw.tooltipNow(graphics, this.font, Component.literal(text), mouseX, mouseY);
        }
    }

    private String trim(String text, int maxWidth) {
        return TextFit.line(text, maxWidth, this.font::width).text();
    }

    @Override
    public void onClose() {
        CoreProtectGui.releaseIfNotRetaining();
        super.onClose();
    }

    @Override
    public void removed() {
        lastView = !Config.get().keepInMemory
            ? null
            : new CoProtScreen.View(
                new WeakReference<>(this.pages),
                this.mode,
                this.filters,
                this.actorText,
                this.itemText,
                this.countText,
                this.fromText,
                this.toText,
                this.periodPreset,
                this.summarySort,
                this.summaryDescending,
                this.scroll
            );
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public Lookup lookup() {
        return this.lookup;
    }

    @Override
    public PageSet pages() {
        return this.pages;
    }

    @Override
    public boolean send(String command) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getConnection() == null) {
            return false;
        }

        minecraft.getConnection().sendCommand(command.startsWith("/") ? command.substring(1) : command);
        Recorder.sent(command);
        CoreProtectGui.commandSent(command);
        return true;
    }

    @Override
    public int requestGapTicks() {
        return Config.get().requestGapTicks;
    }

    @Override
    public void notice(String message) {
        CoreProtectGui.notice(message);
    }

    @Override
    public void statusChanged() {
        this.refreshLabels();
    }

    @Override
    public void rowsChanged() {
        this.rebuildVisible();
    }

    @Override
    public void restarting() {
        this.adoptAsFirstPage(this.lookup);
        this.scroll = 0;
    }

    @Override
    public void merged(List<Row> arrived, int added) {
        this.aggregated.clear();
        this.aggregated.addAll(this.pages.rows());
        this.markRowsAsEnteringStaggered(arrived.subList(0, Math.min(added, arrived.size())));
    }

    private enum Armed {
        NONE,
        ROLLBACK,
        ROLLBACK_100,
        ROLLBACK_1D,
        ROLLBACK_GLOBAL,
        RESTORE,
        RESTORE_100;
    }

    enum BookFilters {
        SPREAD,
        ROWS,
        COLUMN,
        FOLDED;
    }

    private record Field(EditBox box, int x, int y, int width, int height) {
    }

    private record GiveChoice(Component label, Component hint, boolean enabled, BooleanSupplier action) {
    }

    private record HeaderSlot(Filters.SortKey key, int x, int width) {
    }

    private record HelpLine(FormattedCharSequence text, CoProtScreen.HelpLineKind kind, String tag) {
        HelpLine(FormattedCharSequence text, CoProtScreen.HelpLineKind kind) {
            this(text, kind, null);
        }
    }

    private enum HelpLineKind {
        HEADING,
        EXAMPLE,
        PROSE,
        DIAGRAM;
    }

    private record LeavingRow(Row row, int fromIndex, long removedAt) {
    }

    private record MenuBox(int x, int y, int width, int height, int[] tops) {
        boolean contains(double px, double py) {
            return px >= this.x && px < this.x + this.width && py >= this.y && py < this.y + this.height;
        }

        int entryAt(double px, double py) {
            if (!(px < this.x) && !(px >= this.x + this.width)) {
                for (int i = 0; i < this.tops.length; i++) {
                    if (py >= this.tops[i] && py < this.tops[i] + 12) {
                        return i;
                    }
                }

                return -1;
            } else {
                return -1;
            }
        }
    }

    private record PagerButton(int page, String label, int x, int width) {
    }

    private record RowMenu(Component label, boolean separated, List<CoProtScreen.GiveChoice> entries) {
    }

    private record RowMove(int fromIndex, long startedAt) {
    }

    private record SummaryHeaderSlot(Summary.Sort key, int x, int width) {
    }

    private record SummaryPick(String player, int top, int bottom) {
    }

    private record TimePreset(String labelKey, String from) {
    }

    private record View(
        WeakReference<PageSet> pages,
        ViewMode mode,
        Filters filters,
        String actor,
        String item,
        String count,
        String from,
        String to,
        int periodPreset,
        Summary.Sort summarySort,
        boolean summaryDescending,
        int scroll
    ) {
    }
}
