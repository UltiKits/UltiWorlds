package com.ultikits.plugins.worlds.gui;

import com.ultikits.ultitools.text.Text;
import com.ultikits.ultitools.ui.*;
import com.ultikits.ultitools.ui.layout.*;
import org.bukkit.Material;

import static com.ultikits.ultitools.ui.layout.FontSize.*;

/** Coordinates are panel pixels. Text baselines share the nine-pixel grid. */
final class WorldPanel<A> {
    static final int INK = 0x151929, CARD = 0x252c41, WHITE = 0xfff9ee, MUTED = 0xc0c9df,
        VIOLET = 0xc5b3ff, GOLD = 0xffdb87, GREEN = 0x91edb4;
    private static final Node<?> LANDSCAPE = landscape();
    final Canvas.Builder<A> canvas;
    final BuildScope scope;

    WorldPanel(BuildScope scope, int width, int height) {
        this.scope = scope;
        canvas = Canvas.builder(width, height);
    }

    static <A> Layout<A> page(Text title, Choice<A> plain, UiComponent<A> drawing) {
        var layout = Layout.<A>builder(title).theme(Theme.DARK).noTitle()
            .style(LayoutPart.PLATE, (style, state) -> style.fill(INK).border(0x57647d))
            .style(LayoutPart.LEAVE, (style, state) -> style.fill(CARD).textColor(MUTED)
                .border(0x0d1120).borderWidth(1).radius(0).bold(false))
            .root(drawing);
        if (plain != null) layout.fallback(plain);
        return layout.build();
    }

    void rect(int x, int y, int w, int h, int color) {
        canvas.at(x, y, Shape.rectangle().width(w).height(h).fill(color).build());
    }

    void tile(int x, int y, int w, int h, int color) {
        canvas.at(x, y, Shape.rectangle().width(w).height(h).radius(1).fill(color).build());
    }

    void label(int x, int y, Text text, FontSize size, int color, boolean bold) {
        canvas.at(x, y, Node.<A>text(text).size(size).color(color).bold(bold));
    }

    void right(int edge, int y, Text text, FontSize size, int color, boolean bold) {
        label(edge - scope.width(text, size, bold), y, text, size, color, bold);
    }

    @SuppressWarnings("unchecked") // Immutable decoration has no actions.
    void header(Text title, Text info) {
        tile(0, 0, 288, 26, 0x35325b);
        FontSize size = scope.width(info, BODY, false) + scope.width(title, TITLE, true) > 250 ? SMALL : BODY;
        info = fit(info, size, false, 110);
        int end = 281 - scope.width(info, size, false);
        title = fit(title, TITLE, true, end - 32);
        if (end >= 185 && scope.width(title, TITLE, true) <= 80) {
            canvas.at(108, 0, (Node<A>) LANDSCAPE);
        }
        rect(1, 25, 286, 1, VIOLET);
        rect(1, 24, 38, 1, VIOLET);
        canvas.at(6, 5, Node.icon(UiIcon.item(Material.ENDER_PEARL), 16));
        label(27, 9, title, TITLE, WHITE, true);
        label(end, 9, info, size, VIOLET, false);
    }

    void button(int x, int y, Text label, boolean primary, String key, A action) {
        label = fit(label, BODY, primary, 135);
        var b = new WorldPanel<A>(scope, 141, 18);
        b.tile(0, 0, 141, 18, 0x0d1120);
        b.tile(0, 0, 141, 16, primary ? VIOLET : 0x38435c);
        b.rect(2, 0, 137, 1, primary ? 0xe8d3ff : 0x57647d);
        b.rect(1, 15, 139, 1, primary ? 0x8c7fb5 : 0x283041);
        b.label((141 - scope.width(label, BODY, primary)) / 2, 5, label, BODY, primary ? INK : WHITE, primary);
        canvas.at(x, y, Node.target(label, action, b.canvas.build()).key(key));
    }

    void name(Text name, int width) {
        var size = scope.width(name, BODY, true) <= width ? BODY : SMALL;
        label(29, 4, fit(name, size, true, width), size, WHITE, true);
    }

    Text fit(Text text, FontSize size, boolean bold, int width) {
        String value = scope.plain(text).replaceAll("\\R", " ");
        Text clean = Text.plain(value);
        if (scope.width(clean, size, bold) > width) {
            int end = 0;
            while (end < value.length()) {
                int next = value.offsetByCodePoints(end, 1);
                if (scope.width(Text.plain(value.substring(0, next) + "..."), size, bold) > width) break;
                end = next;
            }
            return Text.plain(value.substring(0, end) + "...");
        }
        return clean;
    }

    void lock(int x, int background) {
        tile(x, 14, 5, 6, GOLD);
        rect(x + 1, 15, 3, 2, background);
        rect(x + 2, 18, 1, 1, background);
    }

    void arrow(int x, int y, boolean next, int color) {
        int tail = x + (next ? 0 : 2);
        rect(tail, y, 1, 2, color);
        rect(tail, y + 3, 1, 2, color);
        rect(x + 1, y + 1, 1, 3, color);
        rect(x + (next ? 2 : 0), y + 2, 1, 1, color);
    }

    void pageKey(boolean next, Text label, A action) {
        var b = new WorldPanel<A>(scope, 27, 16);
        b.tile(0, 0, 27, 16, action == null ? CARD : 0x30394f);
        b.arrow(12, 6, next, action == null ? 0xafbcd4 : VIOLET);
        Node<A> button = b.canvas.build();
        if (action != null) button = Node.target(fit(label, BODY, false, 135), action, button).key(next ? "pager.NEXT" : "pager.PREVIOUS");
        canvas.at(next ? 261 : 182, 140, button);
    }

    private static Node<?> landscape() {
        var p = new WorldPanel<Void>(null, 76, 25);
        p.rect(5, 14, 66, 11, 0x53467f);
        p.rect(11, 17, 54, 8, 0x8070bd);
        p.rect(17, 20, 42, 5, 0xd6a6e8);
        for (int i = 0; i < 7; i++) {
            p.rect(3 + (i * 17 + 7) % 70, 2 + i * 7 % 16, i % 2 + 1, 1, i % 2 == 0 ? 0x8070bd : VIOLET);
        }
        p.tile(36, 3, 8, 8, 0xffedba);
        for (int i = 0; i < 2; i++) {
            int x = 23 + i * 32, h = 12 + i * 2;
            for (int k = h; k > 0; k -= 2) {
                p.rect(x - k, 23 - h + k, 2 * k, 2, k > 4 ? 0x53467f : i == 0 ? 0xcae0f4 : 0xf6f4ff);
            }
        }
        for (int x : new int[]{26, 50}) {
            p.rect(x - 3, 12, 7, 13, INK);
            for (int k = 6; k > 0; k -= 2) p.rect(x - k, 5 + k, 2 * k, 2, INK);
            p.rect(x - 1, 14, 2, 4, 0xd6a6e8);
        }
        p.rect(26, 17, 24, 8, INK);
        p.rect(35, 20, 6, 5, 0xd6a6e8);
        p.rect(36, 19, 4, 1, 0xd6a6e8);
        p.rect(0, 23, 12, 2, INK);
        p.rect(58, 23, 18, 2, INK);
        int[] heights = {13, 18, 10, 16};
        for (int i = 0; i < heights.length; i++) {
            int x = i < 2 ? 5 + i * 6 : 65 + (i - 2) * 5, h = heights[i], step = (h - 3) / 3;
            p.rect(x - 1, 25 - h, 2, h, INK);
            for (int k = 1; k <= 3; k++) p.rect(x - k, 27 - h + (k - 1) * step, 2*k, step, INK);
        }
        return p.canvas.build();
    }
}
