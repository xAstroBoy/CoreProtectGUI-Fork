package ua.cpg;

import com.mojang.blaze3d.platform.Window;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector2i;
import ua.cpg.ui.ScreenFrame;

public final class Draw {
    public static final int TOOLTIP_WIDTH = 220;
    private static final Identifier MENU_LIST_BACKGROUND = Identifier.withDefaultNamespace("textures/gui/menu_list_background.png");
    private static final Identifier INWORLD_MENU_LIST_BACKGROUND = Identifier.withDefaultNamespace("textures/gui/inworld_menu_list_background.png");
    private static final Identifier BUTTON = sprite("widget/button");
    private static final Identifier BUTTON_HIGHLIGHTED = sprite("widget/button_highlighted");
    private static final Identifier BUTTON_DISABLED = sprite("widget/button_disabled");
    private static final Identifier SCROLLER = sprite("widget/scroller");
    private static final Identifier SCROLLER_BACKGROUND = sprite("widget/scroller_background");
    private static final Identifier SLOT = sprite("container/slot");
    private static final Identifier SLOT_HIGHLIGHT_BACK = sprite("container/slot_highlight_back");
    private static final Identifier SLOT_HIGHLIGHT_FRONT = sprite("container/slot_highlight_front");
    private static final Identifier CHECKBOX = sprite("widget/checkbox");
    private static final Identifier CHECKBOX_HIGHLIGHTED = sprite("widget/checkbox_highlighted");
    private static final Identifier CHECKBOX_SELECTED = sprite("widget/checkbox_selected");
    private static final Identifier CHECKBOX_SELECTED_HIGHLIGHTED = sprite("widget/checkbox_selected_highlighted");
    private static final int SELECTION_FOCUSED = -1;
    private static final int SELECTION_UNFOCUSED = -8355712;
    private static final int SELECTION_INSIDE = -16777216;
    private static final Identifier ATLAS_TOOLTIP = Identifier.fromNamespaceAndPath("coreprotectgui", "atlas");

    private Draw() {
    }

    public static void scissor(GuiGraphicsExtractor graphics, int x1, int y1, int x2, int y2) {
        Window window = Minecraft.getInstance().getWindow();
        int scale = Math.max(1, window.getGuiScale());
        int width = ScreenFrame.room(Math.max(1, window.getWidth() / scale));
        int height = ScreenFrame.roomDown(Math.max(1, window.getHeight() / scale));
        x1 =Math.clamp(x1, 0, width - 1);
        y1 = Math.clamp(y1, 0, height - 1);
        graphics.enableScissor(x1, y1, Math.clamp(x2, x1 + 1, width), Math.clamp(y2, y1 + 1, height));
    }

    public static void rounded(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom, int radius, int colour) {
        int limit = Math.min(radius, Math.min(right - left, bottom - top) / 2);
        if (limit <= 0) {
            graphics.fill(left, top, right, bottom, colour);
        } else {
            graphics.fill(left, top + limit, right, bottom - limit, colour);

            for (int step = 0; step < limit; step++) {
                int inset = limit - (int)Math.round(Math.sqrt(limit * limit - (double)(limit - step - 1) * (limit - step - 1)));
                graphics.fill(left + inset, top + step, right - inset, top + step + 1, colour);
                graphics.fill(left + inset, bottom - step - 1, right - inset, bottom - step, colour);
            }
        }
    }

    public static void roundedOutline(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom, int radius, int colour) {
        int height = bottom - top;
        int width = right - left;
        if (height > 0 && width > 0) {
            int limit = Math.min(radius, Math.min(width, height) / 2);

            for (int row = 0; row < height; row++) {
                int y = top + row;
                int in = insetAt(row, height, limit);
                if (row != 0 && row != height - 1) {
                    int reach = Math.max(in, Math.max(insetAt(row - 1, height, limit), insetAt(row + 1, height, limit)));
                    graphics.fill(left + in, y, left + reach + 1, y + 1, colour);
                    graphics.fill(right - reach - 1, y, right - in, y + 1, colour);
                } else {
                    graphics.fill(left + in, y, right - in, y + 1, colour);
                }
            }
        }
    }

    private static int insetAt(int row, int height, int limit) {
        int fromEdge = Math.min(row, height - 1 - row);
        return fromEdge >= limit ? 0 : limit - (int)Math.round(Math.sqrt(limit * limit - (double)(limit - fromEdge - 1) * (limit - fromEdge - 1)));
    }

    public static void focusRing(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom, int radius) {
        if (Minecraft.getInstance().getLastInputType().isKeyboard()) {
            roundedOutline(graphics, left - 1, top - 1, right + 1, bottom + 1, classic() ? 0 : radius + 1, Theme.now().focusRing());
        }
    }

    private static Identifier sprite(String path) {
        return Identifier.withDefaultNamespace(path);
    }

    public static boolean classic() {
        return Theme.now() == Theme.CLASSIC;
    }

    private static boolean inWorld() {
        return Minecraft.getInstance().level != null;
    }

    public static void classicList(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom, int scroll) {
        if (right > left) {
            boolean world = inWorld();
            if (bottom > top) {
                graphics.blit(
                    RenderPipelines.GUI_TEXTURED,
                    world ? INWORLD_MENU_LIST_BACKGROUND : MENU_LIST_BACKGROUND,
                    left,
                    top,
                    right,
                    bottom + scroll,
                    right - left,
                    bottom - top,
                    32,
                    32
                );
            }

            graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                world ? Screen.INWORLD_HEADER_SEPARATOR : Screen.HEADER_SEPARATOR,
                left,
                top - 2,
                0.0F,
                0.0F,
                right - left,
                2,
                32,
                2
            );
            graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                world ? Screen.INWORLD_FOOTER_SEPARATOR : Screen.FOOTER_SEPARATOR,
                left,
                Math.max(top, bottom),
                0.0F,
                0.0F,
                right - left,
                2,
                32,
                2
            );
        }
    }

    public static void vanillaSelection(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom, boolean focused) {
        vanillaSelection(graphics, left, top, right, bottom, focused, 1.0F);
    }

    public static void vanillaSelection(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom, boolean focused, float alpha) {
        graphics.fill(left, top, right, bottom, Anim.fadeAlpha(focused ? -1 : -8355712, alpha));
        graphics.fill(left + 1, top + 1, right - 1, bottom - 1, Anim.fadeAlpha(-16777216, alpha));
    }

    public static void vanillaButton(GuiGraphicsExtractor graphics, int x, int y, int width, int height, boolean active, boolean lit) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, !active ? BUTTON_DISABLED : (lit ? BUTTON_HIGHLIGHTED : BUTTON), x, y, width, height);
    }

    public static void vanillaScroller(GuiGraphicsExtractor graphics, int x, int top, int bottom, int width, int thumbTop, int thumbHeight) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SCROLLER_BACKGROUND, x, top, width, bottom - top);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SCROLLER, x, thumbTop, width, thumbHeight);
    }

    public static void vanillaSlot(GuiGraphicsExtractor graphics, int itemX, int itemY, boolean hovered, Runnable item) {
        RenderPipeline pipeline = RenderPipelines.GUI_TEXTURED;
        graphics.blitSprite(pipeline, SLOT, itemX - 1, itemY - 1, 18, 18);
        if (hovered) {
            graphics.blitSprite(pipeline, SLOT_HIGHLIGHT_BACK, itemX - 4, itemY - 4, 24, 24);
        }

        if (item != null) {
            item.run();
        }

        if (hovered) {
            graphics.blitSprite(pipeline, SLOT_HIGHLIGHT_FRONT, itemX - 4, itemY - 4, 24, 24);
        }
    }

    public static void vanillaCheckbox(GuiGraphicsExtractor graphics, int x, int y, int size, boolean selected, boolean lit) {
        graphics.blitSprite(
            RenderPipelines.GUI_TEXTURED,
            selected ? (lit ? CHECKBOX_SELECTED_HIGHLIGHTED : CHECKBOX_SELECTED) : (lit ? CHECKBOX_HIGHLIGHTED : CHECKBOX),
            x,
            y,
            size,
            size
        );
    }

    public static void vanillaPopup(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        TooltipRenderUtil.extractTooltipBackground(graphics, x, y, width, height, null);
    }

    public static void scaledText(GuiGraphicsExtractor graphics, Font font, Component text, float x, float y, int colour, float scale) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(scale, scale);
        graphics.text(font, text, 0, 0, colour, Theme.now().shadow());
        graphics.pose().popMatrix();
    }

    public static void scaledText(GuiGraphicsExtractor graphics, Font font, String text, float x, float y, int colour, float scale) {
        scaledText(graphics, font, Component.literal(text), x, y, colour, scale);
    }

    public static void centered(GuiGraphicsExtractor graphics, Font font, Component text, int centreX, int y, int colour) {
        graphics.text(font, text, centreX - font.width(text) / 2, y, colour, Theme.now().shadow());
    }

    public static void centered(GuiGraphicsExtractor graphics, Font font, String text, int centreX, int y, int colour) {
        graphics.text(font, text, centreX - font.width(text) / 2, y, colour, Theme.now().shadow());
    }

    public static void centered(GuiGraphicsExtractor graphics, Font font, FormattedCharSequence text, int centreX, int y, int colour) {
        graphics.text(font, text, centreX - font.width(text) / 2, y, colour, Theme.now().shadow());
    }

    public static float titleScale(Font font, String title, int room) {
        float scale = Theme.now().titleScale();
        return font.width(title) * scale <= room ? scale : 1.0F;
    }

    public static float fixedTitleScale() {
        return Theme.now().textured() ? 1.0F : 1.45F;
    }

    public static Tooltip tooltip(Component message) {
        return Theme.now().textured() ? Tooltip.create(message, Optional.empty(), ATLAS_TOOLTIP) : Tooltip.create(message);
    }

    public static void tooltipNow(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y) {
        tooltipNow(graphics, font, text, x, y, false);
    }

    public static void tooltipNow(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, boolean replace) {
        int width = Math.min(Math.max(120, Math.min(260, graphics.guiWidth() / 2 - 12)), Math.max(20, graphics.guiWidth() - 2 * (tooltipFrame() + 2)));
        List<FormattedCharSequence> lines = new ArrayList<>();
        String plain = text.getString();
        if (plain.indexOf(10) < 0) {
            lines.addAll(font.split(text, width));
        } else {
            for (String part : plain.split("\n")) {
                lines.addAll(font.split(Component.literal(part).withStyle(text.getStyle()), width));
            }
        }

        if (AtlasAnim.ready(x, y)) {
            show(graphics, font, lines, Optional.empty(), x, y, replace);
        }
    }

    public static void tooltipNow(GuiGraphicsExtractor graphics, Font font, ItemStack stack, int x, int y) {
        if (AtlasAnim.ready(x, y)) {
            List<FormattedCharSequence> lines = new ArrayList<>();

            for (Component line : Screen.getTooltipFromItem(Minecraft.getInstance(), stack)) {
                lines.add(line.getVisualOrderText());
            }

            show(graphics, font, lines, stack.getTooltipImage(), x, y, false);
        }
    }

    public static void tooltipNow(GuiGraphicsExtractor graphics, Font font, List<? extends FormattedCharSequence> lines, int x, int y) {
        if (AtlasAnim.ready(x, y)) {
            show(graphics, font, lines, Optional.empty(), x, y, false);
        }
    }

    static void widgetTooltip(GuiGraphicsExtractor graphics, AbstractWidget widget, Tooltip tooltip, int mouseX, int mouseY) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean keyboard = !widget.isHovered() && widget.isFocused() && minecraft.getLastInputType().isKeyboard();
        if (tooltip != null && (widget.isHovered() || keyboard)) {
            int x = keyboard ? widget.getX() - 12 : mouseX;
            int y = keyboard ? widget.getBottom() + 12 + tooltipFrame() + 2 : mouseY;
            show(graphics, minecraft.font, tooltip.toCharSequence(minecraft), tooltip.component(), x, y, widget.isFocused());
        }
    }

    private static int tooltipFrame() {
        return Theme.now().textured() ? 12 : 4;
    }

    private static void show(
        GuiGraphicsExtractor graphics, Font font, List<? extends FormattedCharSequence> lines, Optional<TooltipComponent> image, int x, int y, boolean replace
    ) {
        int edge = tooltipFrame() + 2;
        int widest = Math.max(20, graphics.guiWidth() - 2 * edge);
        List<FormattedCharSequence> fitted = new ArrayList<>();

        for (FormattedCharSequence line : lines) {
            if (font.width(line) <= widest) {
                fitted.add(line);
            } else {
                fitted.addAll(font.split(asText(line), widest));
            }
        }

        graphics.setTooltipForNextFrame(
            font,
            fitted,
            image,
            (screenWidth, screenHeight, mouseX, mouseY, width, height) -> placeTooltip(mouseX, mouseY, width, height, screenWidth, screenHeight, edge),
            x,
            y,
            replace,
            Theme.now().textured() ? ATLAS_TOOLTIP : null
        );
    }

    static Vector2i placeTooltip(int mouseX, int mouseY, int width, int height, int screenWidth, int screenHeight, int edge) {
        int x = mouseX + 12;
        if (x + width > screenWidth - edge) {
            x = mouseX - 12 - width;
        }

        x = Math.max(edge, Math.min(x, screenWidth - edge - width));
        int y = Math.max(edge, Math.min(mouseY - 12, screenHeight - edge - height));
        return new Vector2i(x, y);
    }

    private static Component asText(FormattedCharSequence line) {
        MutableComponent text = Component.empty();
        StringBuilder run = new StringBuilder();
        Style[] style = new Style[]{Style.EMPTY};
        line.accept((index, charStyle, codePoint) -> {
            if (!charStyle.equals(style[0]) && !run.isEmpty()) {
                text.append(Component.literal(run.toString()).withStyle(style[0]));
                run.setLength(0);
            }

            style[0] = charStyle;
            run.appendCodePoint(codePoint);
            return true;
        });
        if (!run.isEmpty()) {
            text.append(Component.literal(run.toString()).withStyle(style[0]));
        }

        return text;
    }

    public static int scaledWidth(Font font, String text, float scale) {
        return Math.round(font.width(text) * scale);
    }

    public static int scaledHeight(Font font, float scale) {
        return Math.round(9.0F * scale);
    }

    static void placeholderIcon(GuiGraphicsExtractor graphics, Font font, String name, int x, int y, int size, int colour) {
        rounded(graphics, x, y, x + size, y + size, 2, Theme.now().hairline());
        String initials = initialsOf(name);
        float scale = 0.75F;
        scaledText(
            graphics, font, initials, x + (size - scaledWidth(font, initials, scale)) / 2.0F, y + (size - scaledHeight(font, scale)) / 2.0F, colour, scale
        );
    }

    static String initialsOf(String name) {
        String trimmed = name == null ? "" : name.strip();
        if (trimmed.isEmpty()) {
            return "?";
        }

        String[] words = trimmed.split("\\s+");
        return words.length >= 2 && !words[1].isEmpty()
            ? ("" + words[0].charAt(0) + words[1].charAt(0)).toUpperCase(Locale.ROOT)
            : trimmed.substring(0, Math.min(2, trimmed.length())).toUpperCase(Locale.ROOT);
    }
}
