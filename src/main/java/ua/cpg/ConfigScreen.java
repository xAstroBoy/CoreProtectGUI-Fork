package ua.cpg;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public final class ConfigScreen extends Screen {
    private static final int ROW_HEIGHT = 24;
    private static final int CONTROL_WIDTH = 70;
    private static final int SLIDER_WIDTH = 120;
    private static final int CONTROL_HEIGHT = 20;
    private static final int BOTTOM_MARGIN = 6;
    private static final int BUTTON_GAP = 4;
    private static final int BUTTON_ROW_HEIGHT = 18;
    private static final int DONE_HEIGHT = 20;
    private static final int COLUMN_GAP = 20;
    private static final int TWO_COLUMN_MIN_WIDTH = 560;
    private final Screen parent;
    private final List<ConfigScreen.SettingRow> rows = new ArrayList<>();
    private final List<Runnable> refreshers = new ArrayList<>();
    private int left;
    private int contentWidth;
    private Atlas.Book book;
    private int columnGap = 20;
    private static final int ATLAS_PAGE = 320;
    private int columns = 1;
    private int columnWidth;
    private int nextSlot;
    private int scroll;
    private final Scrollbar bar = new Scrollbar();
    private float scrollDisplay;
    private long scrollFrameNanos = -1L;
    private final long openedAt = System.currentTimeMillis();
    private final Anim.Tracker anim = new Anim.Tracker();
    private int editingRow = -1;
    private EditBox valueInput;
    private boolean dropNextSpace;
    private boolean navigating;
    private static final int PANEL_TOP = 4;
    static final String[] SPEEDS = new String[]{"slow", "medium", "fast"};
    static final String[] BOOK_SIZES = new String[]{"medium", "large"};

    private static Theme theme() {
        return Theme.now();
    }

    public ConfigScreen(Screen parent) {
        super(Lang.tr("cpg.settings.title"));
        this.parent = parent;
    }

    static String bookSize(Config config) {
        return "LARGE".equalsIgnoreCase(config.atlasBookSize) ? "large" : "medium";
    }

    private int listTop() {
        return this.book != null ? this.book.contentTop() + 28 : 44;
    }

    private Component paintHeadings(GuiGraphicsExtractor graphics, float fade, int mouseX, int mouseY) {
        String fullTitle = this.getTitle().getString();
        String fullPath = Lang.str("cpg.settings.file", Config.path().toString());
        if (this.book != null) {
            return this.paintBookHeadings(graphics, fade, fullTitle, Config.path().toString(), mouseX, mouseY);
        }

        int room = this.panelRight() - this.panelLeft() - 16;
        TextFit.Line title;
        TextFit.Line path;
        boolean overTitle;
        boolean overPath;
        if (theme().stripesRows()) {
            title = TextFit.line(fullTitle, room, this.font::width);
            path = TextFit.line(fullPath, room, this.font::width);
            Draw.centered(graphics, this.font, Component.literal(title.text()), this.width / 2, 14, Anim.fadeAlpha(theme().text, fade));
            Draw.centered(graphics, this.font, Component.literal(path.text()), this.width / 2, 26, Anim.fadeAlpha(theme().muted, fade));
            overTitle = this.overCentred(mouseX, mouseY, this.font.width(title.text()), 14, 9);
            overPath = this.overCentred(mouseX, mouseY, this.font.width(path.text()), 26, 9);
        } else {
            float titleScale = Draw.fixedTitleScale();
            int titleY = theme().textured() ? 11 : 8;
            title = TextFit.line(fullTitle, (int)(room / titleScale), this.font::width);
            int titleWidth = Draw.scaledWidth(this.font, title.text(), titleScale);
            Draw.scaledText(graphics, this.font, title.text(), this.width / 2.0F - titleWidth / 2.0F, titleY, Anim.fadeAlpha(theme().text, fade), titleScale);
            float scale = theme().minorScale();
            path = TextFit.line(fullPath, (int)(room / scale), this.font::width);
            int pathWidth = Draw.scaledWidth(this.font, path.text(), scale);
            Draw.scaledText(graphics, this.font, path.text(), this.width / 2.0F - pathWidth / 2.0F, 24.0F, Anim.fadeAlpha(theme().muted, fade), scale);
            overTitle = this.overCentred(mouseX, mouseY, titleWidth, titleY, Draw.scaledHeight(this.font, titleScale));
            overPath = this.overCentred(mouseX, mouseY, pathWidth, 24, Draw.scaledHeight(this.font, scale));
        }

        if (overTitle && title.cut()) {
            return Component.literal(fullTitle);
        } else {
            return overPath && path.cut() ? Component.literal(fullPath) : null;
        }
    }

    private boolean overCentred(int mouseX, int mouseY, int textWidth, int y, int lineHeight) {
        int x = this.width / 2 - textWidth / 2;
        return mouseX >= x && mouseX < x + textWidth && mouseY >= y && mouseY < y + lineHeight;
    }

    private Component paintBookHeadings(GuiGraphicsExtractor graphics, float fade, String title, String path, int mouseX, int mouseY) {
        int from = this.book.leftContentLeft();
        int to = this.book.leftContentRight();
        float scale = Draw.titleScale(this.font, title, to - from);
        int tw = Draw.scaledWidth(this.font, title, scale);
        int tx = (from + to) / 2 - tw / 2;
        int ty = this.book.contentTop() + (scale < 2.0F ? 4 : 0);
        float ink = AtlasAnim.steady(this, 180L, 420L);
        Atlas.writeStart(graphics, tx, ty, tw, Draw.scaledHeight(this.font, scale), ink);
        Draw.scaledText(graphics, this.font, title, tx, ty, Anim.fadeAlpha(theme().text, fade), scale);
        Atlas.writeEnd(graphics, tx, ty, tw, Draw.scaledHeight(this.font, scale), ink);
        int room = this.book.rightContentRight() - this.book.rightContentLeft();
        String full = Lang.str("cpg.settings.file", path);
        String shown = full;

        for (String p = path; this.font.width(shown) > room && p.length() > 1; shown = Lang.str("cpg.settings.file", "…" + p)) {
            p = p.substring(1);
        }

        int pw = this.font.width(shown);
        int px = (this.book.rightContentLeft() + this.book.rightContentRight()) / 2 - pw / 2;
        int py = this.book.contentTop() + 4;
        float pathInk = AtlasAnim.steady(this, 420L, 420L);
        Atlas.writeStart(graphics, px, py, pw, 9, pathInk);
        Draw.centered(graphics, this.font, shown, (this.book.rightContentLeft() + this.book.rightContentRight()) / 2, py, Anim.fadeAlpha(theme().muted, fade));
        Atlas.writeEnd(graphics, px, py, pw, 9, pathInk);
        boolean overPath = mouseX >= px && mouseX < px + pw && mouseY >= py && mouseY < py + 9;
        return overPath && !shown.equals(full) ? Component.literal(full) : null;
    }

    private int buttonsTop() {
        return this.book != null ? this.book.contentBottom() - 54 - 8 : this.height - 6 - 20 - 4 - 18 - 4 - 18 - 4 - 18 - 4 - 18 - 4 - 18;
    }

    private int listBottom() {
        int fit = Math.max(1, (this.buttonsTop() - 4 - this.listTop()) / 24);
        return this.listTop() + fit * 24;
    }

    private int contentHeight() {
        return (this.rows.size() + this.columns - 1) / this.columns * 24;
    }

    private void clampScroll() {
        int max = Math.max(0, this.contentHeight() - (this.listBottom() - this.listTop()));
        this.scroll = Math.max(0, Math.min(this.scroll, max));
    }

    private boolean rowVisible(int y) {
        return y >= this.listTop() - 4 && y + 20 <= this.listBottom() + 4;
    }

    @Override
    protected void init() {
        int reopen = this.valueInput == null ? -1 : this.editingRow;
        String typed = this.valueInput == null ? null : this.valueInput.getValue();
        this.rows.clear();
        this.refreshers.clear();
        this.nextSlot = 0;
        this.editingRow = -1;
        this.valueInput = null;
        int widest = Math.min(this.width - 20, 720);
        this.columns = widest >= 560 ? 2 : 1;
        this.contentWidth = this.columns == 2 ? widest : Math.min(this.width - 20, 420);
        this.left = (this.width - this.contentWidth) / 2;
        this.columnWidth = (this.contentWidth - 6 - 6 - (this.columns - 1) * 20) / this.columns;
        this.book = null;
        this.columnGap = 20;
        if (theme().textured() && this.columns == 2) {
            int page = Math.min(320, Atlas.spreadContent(this.width - 8));
            if (page >= 250) {
                int room = this.height - 20 - 10;
                int tall = Math.min(room, Math.max(240, Atlas.spreadWidth(page) * 72 / 100));
                int top = 2 + (room - tall) / 2;
                this.book = Atlas.spread(this.width / 2, top, top + tall, page);
                this.left = this.book.leftContentLeft();
                this.columnWidth = page;
                this.columnGap = this.book.rightContentLeft() - this.book.leftContentRight();
                this.contentWidth = this.book.rightContentRight() - this.left;
            }
        }

        Config config = Config.get();
        this.addToggle("cpg.settings.non_intrusive", () -> config.nonIntrusiveMode, value -> config.nonIntrusiveMode = value);
        this.addToggle("cpg.settings.auto_open_chat", () -> config.autoOpenChat, value -> config.autoOpenChat = value);
        this.addToggle("cpg.settings.auto_inspect", () -> config.autoInspect, value -> config.autoInspect = value);
        this.addToggle("cpg.settings.chat_dock", () -> config.showChatDock, value -> config.showChatDock = value);
        this.addToggle("cpg.settings.dock_follows_inspector", () -> config.dockFollowsInspector, value -> config.dockFollowsInspector = value);
        this.addToggle("cpg.settings.auto_open", () -> config.autoOpen, value -> config.autoOpen = value);
        this.addToggle("cpg.settings.animations", () -> config.animations, value -> config.animations = value);
        this.addSlider(
            "cpg.settings.theme", Theme.values().length, Theme.now().ordinal(), i -> Theme.values()[i].label(), i -> config.guiTheme = Theme.values()[i].name()
        );
        this.addSlider(
            "cpg.settings.icon_set",
            Config.ICON_SETS.size(),
            Config.ICON_SETS.indexOf(config.iconSet),
            i -> iconSetLabel(Config.ICON_SETS.get(i)),
            i -> config.iconSet = Config.ICON_SETS.get(i)
        );
        if (theme().textured()) {
            this.addSlider(
                "cpg.settings.book_size",
                BOOK_SIZES.length,
                bookSize(config).equals("large") ? 1 : 0,
                i -> Lang.tr("cpg.book_size." + BOOK_SIZES[i]),
                i -> config.atlasBookSize = BOOK_SIZES[i].toUpperCase(Locale.ROOT)
            );
            this.addSlider(
                "cpg.settings.anim_speed",
                SPEEDS.length,
                config.atlasAnimSpeed,
                stepx -> Lang.tr("cpg.anim_speed." + SPEEDS[stepx]),
                stepx -> config.atlasAnimSpeed = stepx
            );
            this.addChoice(
                "cpg.settings.atlas_anims",
                () -> Lang.tr("cpg.atlas_anims.count", AnimationsScreen.countOn(config), AnimationsScreen.TOGGLES.size()),
                () -> Mc.setScreen(new AnimationsScreen(this))
            );
        }

        this.addToggle("cpg.settings.suppress_chat", () -> config.suppressChat, value -> config.suppressChat = value);
        this.addToggle("cpg.settings.translate_status", () -> config.translateStatusLines, value -> config.translateStatusLines = value);
        this.addStepper("cpg.settings.row_height", () -> config.rowHeight, value -> config.rowHeight = value, 14, 48, 2);
        this.addStepper("cpg.settings.table_width", () -> config.tableWidth, value -> config.tableWidth = value, 260, 900, 10);
        this.addStepper(
            "cpg.settings.server_offset",
            () -> config.serverUtcOffsetMinutes,
            value -> config.serverUtcOffsetMinutes = value,
            -720,
            840,
            60,
            ConfigScreen::formatUtcOffset
        );
        this.addToggle("cpg.settings.keep_history", () -> config.keepHistory, value -> config.keepHistory = value);
        this.addToggle("cpg.settings.keep_memory", () -> config.keepInMemory, value -> config.keepInMemory = value);
        this.addToggle("cpg.settings.stop_at_known", () -> config.stopAtKnownPages, value -> config.stopAtKnownPages = value);
        this.addChoice("cpg.settings.auto_load_pages", () -> Lang.tr("cpg.auto_load.open"), () -> Mc.setScreen(new AutoLoadScreen(this)));
        this.addStepper("cpg.settings.request_gap", () -> config.requestGapTicks, value -> config.requestGapTicks = value, 1, 200, 1);
        this.addStepper("cpg.settings.command_length", () -> config.maxCommandLength, value -> config.maxCommandLength = value, 64, 32767, 100);
        if (Highlights.supported()) {
            this.addToggle("cpg.settings.highlight_blocks", () -> config.highlightBlocks, value -> config.highlightBlocks = value);
            this.addSlider(
                "cpg.settings.highlight_style",
                HighlightStyle.values().length,
                HighlightStyle.now().ordinal(),
                i -> Component.literal(HighlightStyle.values()[i].label()),
                i -> config.highlightStyle = HighlightStyle.values()[i].name()
            );
            this.addToggle("cpg.settings.highlight_walls", () -> config.highlightThroughWalls, value -> config.highlightThroughWalls = value);
            this.addToggle("cpg.settings.highlight_fade", () -> config.highlightFadeColour, value -> config.highlightFadeColour = value);
            this.addStepper("cpg.settings.highlight_seconds", () -> config.highlightSeconds, value -> config.highlightSeconds = value, 5, 3600, 15);
            this.addStepper("cpg.settings.highlight_hours", () -> config.highlightHours, value -> config.highlightHours = value, 1, 720, 1);
        }

        this.addToggle("cpg.settings.check_updates", () -> config.checkUpdates, value -> config.checkUpdates = value);
        this.addToggle("cpg.settings.share_stats", () -> config.shareStats, value -> config.shareStats = value);
        this.addToggle("cpg.settings.share_errors", () -> config.shareErrors, value -> config.shareErrors = value);
        this.addChoice("cpg.settings.client_id", () -> Component.literal(config.clientId.substring(0, 8)), () -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(config.clientId);
            CoreProtectGui.notice(Lang.str("cpg.settings.client_id.copied", config.clientId));
        });
        this.addChoice("cpg.settings.report_bug", () -> Lang.tr("cpg.settings.report_bug.open"), () -> Mc.setScreen(new BugReportScreen(this)));
        int adminY = this.buttonsTop();
        int advancedY = adminY + 18 + 4;
        int detectY = advancedY + 18 + 4;
        int coloursY = detectY + 18 + 4;
        int pairY = coloursY + 18 + 4;
        int doneY = pairY + 18 + 4;
        int buttonWidth = Math.min(this.contentWidth, 420);
        int buttonLeft = (this.width - buttonWidth) / 2;
        ThemedButton commands = this.addRenderableWidget(
            ThemedButton.of(Lang.tr("cpg.commands.button"), button -> Mc.setScreen(new CommandsScreen(this)), buttonLeft, adminY, buttonWidth, 18)
        );
        ThemedButton advanced = this.addRenderableWidget(
            ThemedButton.of(Lang.tr("cpg.advanced.button"), button -> Mc.setScreen(new AdvancedScreen(this)), buttonLeft, advancedY, buttonWidth, 18)
        );
        ThemedButton detectButton = this.addRenderableWidget(
            ThemedButton.of(Lang.tr("cpg.settings.detect_offset"), button -> this.detectOffset(), buttonLeft, detectY, buttonWidth, 18)
                .withExplanation(Lang.tr("cpg.settings.detect_offset.tooltip"))
        );
        ThemedButton colours = this.addRenderableWidget(
            ThemedButton.of(Lang.tr("cpg.colours.button"), button -> Mc.setScreen(new ColourScreen(this)), buttonLeft, coloursY, buttonWidth, 18)
        );
        ThemedButton reload = this.addRenderableWidget(ThemedButton.of(Lang.tr("cpg.settings.reload"), button -> {
            this.closeValueInput();
            Config.reload();
            this.rebuildWidgets();
        }, buttonLeft, pairY, buttonWidth / 2 - 3, 18));
        ThemedButton reset = this.addRenderableWidget(ThemedButton.of(Lang.tr("cpg.settings.reset"), button -> {
            this.closeValueInput();
            Config.reset();
            this.rebuildWidgets();
        }, buttonLeft + buttonWidth / 2 + 3, pairY, buttonWidth / 2 - 3, 18));
        ThemedButton done = this.addRenderableWidget(
            ThemedButton.of(Lang.tr("cpg.settings.done"), button -> this.onClose(), this.width / 2 - 100, doneY, 200, 20)
        );
        if (this.book != null) {
            int l = this.book.leftContentLeft();
            int r = this.book.rightContentLeft();
            int w = this.columnWidth;
            int step = 22;
            commands.setRectangle(w, 18, l, adminY);
            advanced.setRectangle(w, 18, l, adminY + step);
            detectButton.setRectangle(w, 18, l, adminY + 2 * step);
            colours.setRectangle(w, 18, r, adminY);
            reload.setRectangle(w / 2 - 2, 18, r, adminY + step);
            reset.setRectangle(w / 2 - 2, 18, r + w / 2 + 2, adminY + step);
            done.setY(this.book.bottom() + 4);
        }

        this.clampScroll();
        if (reopen >= 0 && reopen < this.rows.size() && this.rows.get(reopen).editable()) {
            this.openValueInput(reopen);
            this.valueInput.setValue(typed);
        }

        this.layoutRows();
    }

    private int slotLeft() {
        return this.left + this.nextSlot % this.columns * (this.columnWidth + this.columnGap);
    }

    private int slotOffset() {
        return this.nextSlot / this.columns * 24;
    }

    private ConfigScreen.RowFocus addFocus(int controlLeft) {
        int x = this.slotLeft() - 4;
        return this.addWidget(new ConfigScreen.RowFocus(this.rows.size(), x, controlLeft - x));
    }

    private void takeSlot(
        String key,
        List<AbstractWidget> widgets,
        IntSupplier value,
        IntConsumer setter,
        int min,
        int max,
        int valueX,
        int valueWidth,
        int controlLeft,
        Supplier<Component> shown,
        Runnable act,
        ConfigScreen.RowFocus focus
    ) {
        this.rows
            .add(
                new ConfigScreen.SettingRow(
                    key,
                    this.slotOffset(),
                    this.slotLeft(),
                    this.columnWidth,
                    widgets,
                    value,
                    setter,
                    min,
                    max,
                    valueX,
                    valueWidth,
                    controlLeft,
                    shown,
                    act,
                    focus
                )
            );
        this.nextSlot++;
    }

    private void addToggle(String key, BooleanSupplier getter, Consumer<Boolean> setter) {
        int x = this.slotLeft() + this.columnWidth - 34;
        ConfigScreen.RowFocus focus = this.addFocus(x);
        Runnable act = () -> {
            setter.accept(!getter.getAsBoolean());
            Config.get().save();
            this.refreshAll();
        };
        ThemedToggle toggle = this.addRenderableWidget(new ThemedToggle(x, 0, 34, 20, Lang.tr(key), getter, act));
        this.takeSlot(key, List.of(toggle), null, null, 0, 0, 0, 0, x, () -> this.onOff(getter.getAsBoolean()), act, focus);
    }

    static Component iconSetLabel(String set) {
        return Lang.tr("cpg.icon_set." + set.toLowerCase(Locale.ROOT));
    }

    private void addSlider(String key, int count, int current, IntFunction<Component> label, IntConsumer set) {
        int x = this.slotLeft() + this.columnWidth - 120;
        ConfigScreen.RowFocus focus = this.addFocus(x);
        ThemedSlider slider = this.addRenderableWidget(new ThemedSlider(x, 0, 120, 20, count, current, label, step -> {
            set.accept(step);
            Config.get().save();
            if (key.equals("cpg.settings.theme")) {
                this.closeValueInput();
                this.rebuildWidgets();
            }
        }).named(Lang.tr(key)));
        this.takeSlot(key, List.of(slider), null, null, 0, 0, 0, 0, x, slider::getMessage, slider::cycle, focus);
    }

    private void addChoice(String key, Supplier<Component> label, Runnable act) {
        int x = this.slotLeft() + this.columnWidth - 70;
        ConfigScreen.RowFocus focus = this.addFocus(x);
        Runnable run = () -> {
            act.run();
            this.refreshAll();
        };
        Button button = this.addRenderableWidget(ThemedButton.of(label.get(), b -> run.run(), x, 0, 70, 20));
        this.refreshers.add(() -> button.setMessage(label.get()));
        this.takeSlot(key, List.of(button), null, null, 0, 0, 0, 0, x, label, run, focus);
    }

    private void addStepper(String key, IntSupplier getter, IntConsumer setter, int min, int max, int step) {
        this.addStepper(key, getter, setter, min, max, step, String::valueOf);
    }

    private void addStepper(String key, IntSupplier getter, IntConsumer setter, int min, int max, int step, IntFunction<String> format) {
        int x = this.slotLeft() + this.columnWidth - 120;
        ConfigScreen.RowFocus focus = this.addFocus(x);
        int index = this.rows.size();
        ThemedSlider slider = this.addRenderableWidget(
            new ThemedSlider(
                    x, 0, 120, 20, new ThemedSlider.Scale(min, max, step), getter.getAsInt(), value -> Component.literal(format.apply(value)), value -> {
                        setter.accept(value);
                        Config.get().save();
                        this.refreshAll();
                    }
                )
                .named(Lang.tr(key))
                .typing(() -> this.openValueInput(index))
        );
        this.refreshers.add(() -> slider.show(getter.getAsInt()));
        this.takeSlot(key, List.of(slider), getter, setter, min, max, x, 120, x, () -> Component.literal(format.apply(getter.getAsInt())), null, focus);
    }

    private static String formatUtcOffset(int minutes) {
        if (minutes == 0) {
            return "UTC";
        }

        String sign = minutes > 0 ? "+" : "-";
        int abs = Math.abs(minutes);
        int hours = abs / 60;
        int mins = abs % 60;
        return mins == 0 ? "UTC" + sign + hours : String.format("UTC%s%d:%02d", sign, hours, mins);
    }

    private void detectOffset() {
        Lookup last = CoreProtectGui.lastFinished();
        Integer detected = last == null ? null : ServerOffset.detect(last.rows(), CoreProtectGui.lastFinishedAt() / 1000L);
        if (detected == null) {
            CoreProtectGui.notice(Lang.str("cpg.settings.detect_offset.none"));
        } else {
            Config.get().serverUtcOffsetMinutes = Math.max(-720, Math.min(840, detected));
            Config.get().save();
            this.refreshAll();
            CoreProtectGui.notice(Lang.str("cpg.settings.detect_offset.done", formatUtcOffset(detected)));
        }
    }

    private void openValueInput(int index) {
        this.submitValueInput();
        ConfigScreen.SettingRow row = this.rows.get(index);
        this.editingRow = index;
        int y = this.listTop() + row.offset() - this.scroll;
        ThemedEditBox box = new ThemedEditBox(this.font, row.valueX(), y, row.valueWidth(), 20, Component.empty());
        if (!theme().stripesRows()) {
            box.setBordered(false);
            box.setTextColor(theme().text);
            box.centreText();
        }

        this.valueInput = box;
        this.valueInput.setMaxLength(8);
        this.valueInput.setValue(String.valueOf(row.value().getAsInt()));
        this.addRenderableWidget(this.valueInput);
        this.setFocused(this.valueInput);
        this.valueInput.setFocused(true);
    }

    private void submitValueInput() {
        if (this.valueInput != null && this.editingRow >= 0) {
            ConfigScreen.SettingRow row = this.rows.get(this.editingRow);

            try {
                int parsed = Integer.parseInt(this.valueInput.getValue().strip());
                row.setter().accept(Math.max(row.min(), Math.min(row.max(), parsed)));
                Config.get().save();
                this.refreshAll();
            } catch (NumberFormatException var3) {
            }
        }

        this.closeValueInput();
    }

    private void closeValueInput() {
        if (this.valueInput != null) {
            this.removeWidget(this.valueInput);
        }

        this.valueInput = null;
        this.editingRow = -1;
    }

    private void layoutRows() {
        int scrollShown = Math.round(this.scrollDisplay);

        for (int i = 0; i < this.rows.size(); i++) {
            ConfigScreen.SettingRow row = this.rows.get(i);
            int y = this.listTop() + row.offset() - scrollShown;
            boolean visible = this.navigating || this.rowVisible(y);
            row.focus().setY(y);

            for (AbstractWidget widget : row.widgets()) {
                widget.setY(y);
                widget.visible = visible && i != this.editingRow;
                widget.active = widget.visible;
            }
        }

        if (this.valueInput != null) {
            int y = this.listTop() + this.rows.get(this.editingRow).offset() - scrollShown;
            boolean visible = this.rowVisible(y);
            this.valueInput.setY(y);
            this.valueInput.visible = visible;
            this.valueInput.active = visible;
        }
    }

    private Component onOff(boolean on) {
        return Lang.tr(on ? "cpg.settings.on" : "cpg.settings.off");
    }

    private void refreshAll() {
        this.refreshers.forEach(Runnable::run);
    }

    private void advanceScrollAnimation() {
        long now = System.nanoTime();
        this.scrollDisplay = this.scrollFrameNanos < 0L ? this.scroll : Anim.approach(this.scrollDisplay, this.scroll, now - this.scrollFrameNanos);
        this.scrollFrameNanos = now;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        this.clampScroll();
        float fade = Anim.fadeIn(this.openedAt, 180L);
        if (theme().stripesRows()) {
            Draw.classicList(graphics, 0, this.listTop() - 2, this.width, this.listBottom() + 2, Math.round(this.scrollDisplay));
        } else if (this.book != null) {
            AtlasAnim.book(this);
            Atlas.book(graphics, this.book, AtlasAnim.swing(this), Math.round(this.scrollDisplay), Math.round(this.scrollDisplay));
            float rules = AtlasAnim.progress(this, 300L, 420L);
            Atlas.divider(graphics, this.book.leftContentLeft(), this.book.leftContentRight(), this.listTop() - 8, rules);
            Atlas.divider(graphics, this.book.rightContentLeft(), this.book.rightContentRight(), this.listTop() - 8, rules);
        } else {
            int panelLeft = this.panelLeft();
            int panelRight = this.panelRight();
            if (theme().textured()) {
                Atlas.panel(graphics, panelLeft, 4, panelRight, this.height - 4);
                Atlas.divider(graphics, panelLeft + 8, panelRight - 8, this.listTop() - 6);
            } else {
                int radius = theme().radius();
                Draw.rounded(graphics, panelLeft - 1, 3, panelRight + 1, this.height - 4 + 1, radius + 1, Anim.fadeAlpha(Theme.now().edge(), fade));
                Draw.rounded(graphics, panelLeft, 4, panelRight, this.height - 4, radius, Anim.fadeAlpha(theme().panel, fade));
                graphics.fill(panelLeft + radius, 4, panelRight - radius, 5, Anim.fadeAlpha(Theme.now().highlight(), fade));
                graphics.fill(panelLeft + 8, this.listTop() - 10, panelRight - 8, this.listTop() - 9, Anim.fadeAlpha(Theme.now().rule(), fade));
                Draw.rounded(
                    graphics, panelLeft + 4, this.listTop() - 5, panelRight - 4, this.listBottom() + 3, radius, Anim.fadeAlpha(Theme.now().well(), fade)
                );
            }
        }
    }

    private int panelLeft() {
        return Math.min(this.left - 10, (this.width - Math.min(this.contentWidth, 420)) / 2 - 10);
    }

    private int panelRight() {
        return this.width - this.panelLeft();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        Telemetry.guard("ConfigScreen.render", () -> this.extractGuarded(graphics, mouseX, mouseY, partialTick));
    }

    private void extractGuarded(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        this.clampScroll();
        this.advanceScrollAnimation();
        this.anim.advance();
        this.layoutRows();
        float fade = Anim.fadeIn(this.openedAt, 180L);
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        Component hoveredTooltip = this.paintHeadings(graphics, fade, mouseX, mouseY);
        Draw.scissor(graphics, this.left - 6, this.listTop(), this.left + this.contentWidth + 6, this.listBottom());
        int scrollShown = Math.round(this.scrollDisplay);

        for (int i = 0; i < this.rows.size(); i++) {
            ConfigScreen.SettingRow row = this.rows.get(i);
            int y = this.listTop() + row.offset() - scrollShown;
            if (y + 24 >= this.listTop() && y <= this.listBottom()) {
                boolean hovered = this.rowVisible(y) && row.contains(mouseX, y, mouseY);
                float lit = this.anim.of("row" + row.key(), hovered);
                float settle = this.book != null ? AtlasAnim.settle(row.columnLeft(), y) : 1.0F;
                if (!(settle <= 0.0F)) {
                    this.paintRow(graphics, row, y, lit, fade * settle, i == this.editingRow);
                    String caption = Lang.str(row.key());
                    int captionLeft = row.columnLeft() + this.captionInset();
                    TextFit.Line fitted = TextFit.line(caption, row.controlLeft() - 4 - captionLeft, this.font::width);
                    graphics.text(
                        this.font,
                        Component.literal(fitted.text()),
                        captionLeft,
                        y + 6 + (settle < 1.0F ? Atlas.settleDrop(settle) : 0),
                        Anim.fadeAlpha(Anim.mix(theme().text, theme().textLit(), lit), settle),
                        Theme.now().shadow()
                    );
                    if (hovered) {
                        Component about = Lang.tr(row.key() + ".tooltip");
                        hoveredTooltip = fitted.cut() ? Component.literal(caption).append("\n").append(about) : about;
                    }

                    if (row.focus().isFocused() && this.rowVisible(y)) {
                        Draw.focusRing(graphics, row.columnLeft() - 4, y, row.columnLeft() + row.columnWidth(), y + 20, theme().radius());
                    }
                }
            } else {
                this.anim.of("row" + row.key(), false);
            }
        }

        graphics.disableScissor();
        this.renderScrollbar(graphics, mouseX, mouseY);
        if (hoveredTooltip != null) {
            Draw.tooltipNow(graphics, this.font, this.font.split(hoveredTooltip, 220), mouseX, mouseY);
        }

        if (this.book != null) {
            Atlas.coverLeaf(graphics, this.book, AtlasAnim.swing(this));
        }

        Atlas.coverOnTop(graphics);
    }

    private int captionInset() {
        return theme().stripesRows() ? 0 : 7;
    }

    private void paintRow(GuiGraphicsExtractor graphics, ConfigScreen.SettingRow row, int y, float lit, float fade, boolean editing) {
        if (!theme().stripesRows()) {
            int cardLeft = row.columnLeft() - 4;
            int cardRight = row.columnLeft() + row.columnWidth();
            int radius = theme().radius();
            Draw.rounded(graphics, cardLeft, y, cardRight, y + 20, radius, Anim.fadeAlpha(Anim.mix(theme().rowAlt, theme().rowHover, lit), fade));
            if (lit > 0.01F) {
                Draw.rounded(graphics, cardLeft, y + 4, cardLeft + 2, y + 20 - 4, 1, Anim.fadeAlpha(theme().buttonActive, lit));
            }

            if (editing) {
                Draw.rounded(graphics, row.valueX(), y + 2, row.valueX() + row.valueWidth(), y + 20 - 2, radius, Anim.fadeAlpha(Theme.now().field(), fade));
            }
        }
    }

    private int barX() {
        return this.book != null ? this.left + this.contentWidth + 8 : this.left + this.contentWidth - 6;
    }

    private void placeBar() {
        this.bar
            .place(
                this.barX(), this.listTop(), this.listBottom(), this.contentHeight(), Math.max(0, this.contentHeight() - (this.listBottom() - this.listTop()))
            );
    }

    private void renderScrollbar(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int visible = this.listBottom() - this.listTop();
        int max = this.contentHeight() - visible;
        if (max > 0) {
            if (theme().stripesRows()) {
                this.placeBar();
                this.bar.paint(graphics, Math.round(this.scrollDisplay), mouseX, mouseY);
            } else {
                int trackX = this.barX();
                int thumb = Math.max(16, visible * visible / Math.max(1, this.contentHeight()));
                int thumbY = this.listTop() + Math.round((visible - thumb) * this.scrollDisplay / max);
                Draw.rounded(graphics, trackX, this.listTop(), trackX + 3, this.listBottom(), 1, Theme.now().scrollTrack());
                Draw.rounded(graphics, trackX, thumbY, trackX + 3, thumbY + thumb, 1, Theme.now().scrollThumb());
            }
        }
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        this.placeBar();
        if (this.bar.dragging()) {
            this.scroll = this.bar.drag(event.y(), this.scroll);
            this.scrollDisplay = this.scroll;
            return true;
        } else {
            return super.mouseDragged(event, dragX, dragY);
        }
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        this.bar.release();
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (!AtlasAnim.ready((int)event.x(), (int)event.y())) {
            return true;
        }

        if (super.mouseClicked(event, doubled)) {
            return true;
        }

        this.placeBar();
        if (this.bar.handles(event.x(), event.y())) {
            this.scroll = this.bar.press(event.x(), event.y(), this.scroll);
            this.scrollDisplay = this.scroll;
            return true;
        }

        if (this.valueInput != null) {
            this.submitValueInput();
        }

        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        this.dropNextSpace = false;
        boolean typing = this.valueInput != null;
        if (this.valueInput != null && this.getFocused() == this.valueInput) {
            ConfigScreen.SettingRow row = this.rows.get(this.editingRow);
            if (event.isConfirmation()) {
                this.submitValueInput();
                this.setFocused(row.focus());
                return true;
            }

            if (event.key() == 41) {
                this.closeValueInput();
                this.setFocused(row.focus());
                return true;
            }

            if (event.key() == 43) {
                this.submitValueInput();
                super.setFocused(row.widgets().getFirst());
            }
        }

        this.navigating = true;
        this.layoutRows();

        try {
            boolean handled = super.keyPressed(event);
            this.dropNextSpace = !typing && this.valueInput != null && event.key() == 44;
            return handled;
        } finally {
            this.navigating = false;
            if (this.valueInput != null && this.getFocused() != this.valueInput) {
                this.submitValueInput();
            }

            this.layoutRows();
        }
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (this.dropNextSpace) {
            this.dropNextSpace = false;
            if (event.codepoint() == 32) {
                return true;
            }
        }

        return super.charTyped(event);
    }

    @Override
    public void resize(int width, int height) {
        GuiEventListener focused = this.getFocused();
        int index = focused == null ? -1 : this.children().indexOf(focused);
        super.resize(width, height);
        if (index >= 0 && index < this.children().size() && Minecraft.getInstance().getLastInputType().isKeyboard()) {
            this.navigating = true;
            this.setFocused(this.children().get(index));
            this.navigating = false;
            this.layoutRows();
        }
    }

    @Override
    public void setFocused(GuiEventListener listener) {
        super.setFocused(listener);

        for (ConfigScreen.SettingRow row : this.rows) {
            if (row.focus() == listener || this.navigating && row.widgets().contains(listener)) {
                int view = this.listBottom() - this.listTop();
                if (row.offset() < this.scroll) {
                    this.scroll = row.offset();
                } else if (row.offset() + 24 > this.scroll + view) {
                    this.scroll = row.offset() + 24 - view;
                }

                this.clampScroll();
                this.scrollDisplay = this.scroll;
                this.layoutRows();
                return;
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseY >= this.listTop() && mouseY < this.listBottom()) {
            this.scroll -= (int)(scrollY * 24.0);
            this.clampScroll();
            this.layoutRows();
            return true;
        } else {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
    }

    @Override
    public void onClose() {
        this.submitValueInput();
        Config.get().save();
        Mc.setScreen(this.parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private final class RowFocus extends AbstractWidget {
        private final int index;

        RowFocus(int index, int x, int width) {
            super(x, 0, width, 20, Component.empty());
            this.index = index;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
            return false;
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            if (!event.isSelection()) {
                return false;
            }

            ConfigScreen.SettingRow row = ConfigScreen.this.rows.get(this.index);
            if (row.act() != null) {
                row.act().run();
            } else if (row.editable()) {
                ConfigScreen.this.openValueInput(this.index);
            }

            return true;
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            ConfigScreen.SettingRow row = ConfigScreen.this.rows.get(this.index);
            output.add(NarratedElementType.TITLE, Component.translatable("options.generic_value", Lang.tr(row.key()), row.shown().get()));
            output.add(NarratedElementType.HINT, Lang.tr(row.key() + ".tooltip"));
            output.add(
                NarratedElementType.USAGE, row.act() != null ? Component.translatable("narration.button.usage.focused") : Lang.tr("cpg.settings.value.usage")
            );
        }
    }

    private record SettingRow(
        String key,
        int offset,
        int columnLeft,
        int columnWidth,
        List<AbstractWidget> widgets,
        IntSupplier value,
        IntConsumer setter,
        int min,
        int max,
        int valueX,
        int valueWidth,
        int controlLeft,
        Supplier<Component> shown,
        Runnable act,
        ConfigScreen.RowFocus focus
    ) {
        boolean editable() {
            return this.value != null && this.setter != null;
        }

        boolean contains(double x, int y, double mouseY) {
            return x >= this.columnLeft && x < this.columnLeft + this.columnWidth && mouseY >= y && mouseY < y + 24;
        }
    }
}
