package dev.kizuna.meridian.social.client;

import dev.kizuna.inventoryui.client.ClientRuntime;
import dev.kizuna.inventoryui.theme.ThemeTokens;
import dev.kizuna.inventoryui.window.UiWindowManager.Rect;
import io.wispforest.owo.ui.base.BaseUIComponent;
import io.wispforest.owo.ui.core.OwoUIGraphics;
import io.wispforest.owo.ui.core.Sizing;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

/**
 * 搭话窗的内容：上面是他的称呼和态度词，中间是他最近说的几句，下面一排是他此刻肯做的事。
 * 窗跟着内容走（{@link #wanted}）：话短窗就小，不留大片空底。玩家自己拉过大小以后，
 * 多窄都要看得到最新那一句和全部按钮：话太多先丢最旧的，按钮一排放不下就折行。
 */
final class TalkWindow extends BaseUIComponent {
    private static final int FILL = 100;
    private static final int PAD = 6;
    private static final int GAP = 3;
    private static final int LINE = 11;
    private static final int BUTTON = 20;
    private static final int ICON = 16;
    private static final int ICON_TEXELS = 32;
    private static final int UNTINTED = 0xFFFFFFFF;
    /** 正文（去掉两边留白）最窄、最宽各多少；话再长就折行，不再把窗撑宽。 */
    private static final int NARROWEST = 120;
    private static final int WIDEST = 228;
    /** 窗跟着内容长高时最多给他的话留这么多行，更早的丢掉。 */
    private static final int MOST_LINES = 4;
    private static final Map<Identifier, Boolean> DRAWN = new HashMap<>();
    private static final String TEXT = ThemeTokens.TEXT;
    private static final String MUTED = ThemeTokens.MUTED_TEXT;
    private static final String ACCENT = ThemeTokens.ACCENT;

    final TalkSession session;
    private final ClientRuntime runtime;
    private final Font font = Minecraft.getInstance().font;
    private final List<Target> targets = new ArrayList<>();
    private OwoUIGraphics graphics;
    // 验收读本帧实际画出来的东西。
    List<String> shownLines = List.of();
    String shownAttitude = "";

    record Target(Identifier act, Rect rect) { }

    /** 窗口正文要的大小（不含标题栏和边框）。 */
    record Size(int width, int height) { }

    /**
     * 这场搭话此刻要多大的正文：宽取称呼那一行、最长一句话、一排按钮里最宽的，夹在最窄和最宽之间；
     * 高是称呼一行、他的话（折行后最多 {@link #MOST_LINES} 行）、按钮几排，中间不留空。
     */
    static Size wanted(TalkSession session, Font font) {
        int head = font.width(session.name.copy().withStyle(ChatFormatting.BOLD)) + PAD
                + font.width(attitude(session.attitude));
        int said = session.lines.stream().mapToInt(font::width).max().orElse(0);
        int row = 0;
        for (Identifier act : session.acts) {
            row += (row == 0 ? 0 : GAP) + buttonWidth(font, act);
        }
        int inner = Math.clamp(Math.max(head, Math.max(said, row)), NARROWEST, WIDEST);
        int lines = 0;
        for (Component line : session.lines) {
            lines += wrap(font, line, inner).size();
        }
        lines = Math.clamp(lines, 1, MOST_LINES);
        int rows = Math.max(1, rows(font, session.acts, inner).size());
        int height = PAD + LINE + GAP + 1 + GAP + lines * LINE + GAP + rows * BUTTON + (rows - 1) * GAP + PAD;
        return new Size(inner + 2 * PAD, height);
    }

    TalkWindow(TalkSession session, ClientRuntime runtime) {
        this.session = session;
        this.runtime = runtime;
        sizing(Sizing.fill(FILL), Sizing.fill(FILL));
    }

    Target target(Identifier act) {
        return targets.stream().filter(target -> act.equals(target.act())).findFirst().orElseThrow();
    }

    static Component label(Identifier act) {
        return Component.translatable("social.act." + act.getNamespace() + "." + act.getPath());
    }

    static Component attitude(String key) {
        return Component.translatable("social.attitude." + key);
    }

    @Override
    public void draw(OwoUIGraphics context, int mouseX, int mouseY, float partialTicks, float delta) {
        graphics = context;
        // 盖住世界里的姓名牌和气泡，窗框仍用工作区主题。
        context.fill(x, y, x + width, y + height, ARGB.opaque(runtime.color(ThemeTokens.PANEL)));
        targets.clear();
        int left = x + PAD;
        int right = x + width - PAD;
        int top = y + PAD;
        int body = header(left, right, top);
        int buttons = buttons(left, right, y + height - PAD, mouseX, mouseY);
        speech(left, right, body, buttons - GAP);
        graphics = null;
    }

    private int header(int left, int right, int top) {
        String mood = attitude(session.attitude).getString();
        shownAttitude = mood;
        int moodWidth = font.width(mood);
        var name = session.name.copy().withStyle(ChatFormatting.BOLD);
        var clipped = font.substrByWidth(name, Math.max(1, right - left - moodWidth - PAD));
        graphics.text(font, Language.getInstance().getVisualOrder(clipped), left, top, runtime.color(TEXT),
                false /* shadow */);
        graphics.text(font, mood, right - moodWidth, top, runtime.color(MUTED), false /* shadow */);
        int rule = top + LINE + GAP;
        fill(new Rect(left, rule, right - left, 1), ThemeTokens.BORDER);
        return rule + 1 + GAP;
    }

    /** 从底边往上排按钮，返回最上面一排的上沿。 */
    private int buttons(int left, int right, int bottom, int mouseX, int mouseY) {
        List<List<Identifier>> rows = rows(font, session.acts, right - left);
        int top = bottom - rows.size() * BUTTON - Math.max(0, rows.size() - 1) * GAP;
        int lineY = top;
        for (List<Identifier> line : rows) {
            int cursor = left;
            for (Identifier act : line) {
                int wide = Math.min(buttonWidth(font, act), right - left);
                button(new Rect(cursor, lineY, wide, BUTTON), act, mouseX, mouseY);
                cursor += wide + GAP;
            }
            lineY += BUTTON + GAP;
        }
        return top;
    }

    /** 按钮按宽度分排：一排放不下就折到下一排。 */
    private static List<List<Identifier>> rows(Font font, List<Identifier> acts, int available) {
        List<List<Identifier>> rows = new ArrayList<>();
        List<Identifier> row = new ArrayList<>();
        int used = 0;
        for (Identifier act : acts) {
            int wide = buttonWidth(font, act);
            if (!row.isEmpty() && used + GAP + wide > available) {
                rows.add(row);
                row = new ArrayList<>();
                used = 0;
            }
            used += (row.isEmpty() ? 0 : GAP) + wide;
            row.add(act);
        }
        if (!row.isEmpty()) {
            rows.add(row);
        }
        return rows;
    }

    private static int buttonWidth(Font font, Identifier act) {
        int icon = hasIcon(act) ? ICON + GAP : 0;
        return PAD + icon + font.width(label(act)) + PAD;
    }

    private void button(Rect box, Identifier act, int mouseX, int mouseY) {
        boolean hovered = box.contains(mouseX, mouseY);
        fill(box, hovered ? ThemeTokens.CONTROL_HOVER : ThemeTokens.CONTROL);
        int cursor = box.x() + PAD;
        if (hasIcon(act)) {
            graphics.blit(RenderPipelines.GUI_TEXTURED, icon(act), cursor, box.y() + (BUTTON - ICON) / 2, 0, 0,
                    ICON, ICON, ICON_TEXELS, ICON_TEXELS, ICON_TEXELS, ICON_TEXELS, UNTINTED);
            cursor += ICON + GAP;
        }
        String name = font.plainSubstrByWidth(label(act).getString(), Math.max(1, box.x() + box.width() - PAD - cursor));
        graphics.text(font, name, cursor, box.y() + (BUTTON - font.lineHeight) / 2 + 1,
                runtime.color(hovered ? ACCENT : TEXT), false /* shadow */);
        targets.add(new Target(act, box));
    }

    /** 一件事的图标名：出在登记这件事的那个模组名下，三种图标风格各一张（界面底座的 {@code textures/gui/icons/<风格>/}）。 */
    private static Identifier iconName(Identifier act) {
        return Identifier.fromNamespaceAndPath(act.getNamespace(), "social_act_" + act.getPath());
    }

    private Identifier icon(Identifier act) {
        return runtime.icon(iconName(act));
    }

    /** 图标没出的事只画字，不画缺图的格子；出了的按当前风格取，哪种风格漏了由界面底座报错。 */
    private static boolean hasIcon(Identifier act) {
        return DRAWN.computeIfAbsent(act, id -> Minecraft.getInstance().getResourceManager().getResource(
                Identifier.fromNamespaceAndPath(id.getNamespace(), "textures/gui/icons/item/" + iconName(id).getPath() + ".png"))
                .isPresent());
    }

    /** 他说的话：最新一句用正文色排在最下面，旧的往上、颜色淡一档；放不下的从最旧的丢起。 */
    private void speech(int left, int right, int top, int bottom) {
        int room = Math.max(1, (bottom - top) / LINE);
        List<FormattedText> shown = new ArrayList<>();
        List<Boolean> latest = new ArrayList<>();
        var lines = session.lines;
        for (int i = lines.size() - 1; i >= 0; i--) {
            List<FormattedText> wrapped = wrap(font, lines.get(i), right - left);
            // 最新那句再长也进，超出的截掉尾巴；旧的一句要么整句进、要么不进。
            if (shown.isEmpty() && wrapped.size() > room) {
                wrapped = wrapped.subList(0, room);
            }
            if (shown.size() + wrapped.size() > room) {
                break;
            }
            shown.addAll(0, wrapped);
            for (int j = 0; j < wrapped.size(); j++) {
                latest.addFirst(i == lines.size() - 1);
            }
        }
        int lineY = bottom - shown.size() * LINE;
        for (int i = 0; i < shown.size(); i++) {
            var order = Language.getInstance().getVisualOrder(shown.get(i));
            graphics.text(font, order, left, lineY + i * LINE, runtime.color(latest.get(i) ? TEXT : MUTED),
                    false /* shadow */);
        }
        shownLines = shown.stream().map(FormattedText::getString).toList();
    }

    /** 原版换行只认空格，中文整句会让句号单独掉到下一行；这里按中文断行规则分段，标点跟着前一个字走。 */
    private static List<FormattedText> wrap(Font font, Component value, int available) {
        String text = value.getString();
        var breaks = BreakIterator.getLineInstance(Locale.SIMPLIFIED_CHINESE);
        breaks.setText(text);
        var lines = new ArrayList<FormattedText>();
        var line = new StringBuilder();
        int start = 0;
        for (int end = breaks.next(); end != BreakIterator.DONE; end = breaks.next()) {
            String piece = text.substring(start, end);
            start = end;
            if (font.width((line + piece).strip()) <= available) {
                line.append(piece);
                continue;
            }
            push(lines, line);
            // 单段比整行还宽时按字切。
            piece.codePoints().forEach(codePoint -> {
                if (font.width((line + Character.toString(codePoint)).strip()) > available) {
                    push(lines, line);
                }
                line.appendCodePoint(codePoint);
            });
        }
        push(lines, line);
        return lines;
    }

    private static void push(List<FormattedText> lines, StringBuilder line) {
        String done = line.toString().strip();
        if (!done.isEmpty()) {
            lines.add(FormattedText.of(done));
        }
        line.setLength(0);
    }

    private void fill(Rect box, String token) {
        graphics.fill(box.x(), box.y(), box.x() + box.width(), box.y() + box.height(), runtime.color(token));
    }

    @Override
    public boolean onMouseDown(MouseButtonEvent click, boolean doubled) {
        if (click.button() == 0) {
            for (var target : targets) {
                if (target.rect().contains(x + click.x(), y + click.y())) {
                    session.pick(target.act());
                    return true;
                }
            }
        }
        return false;
    }
}
