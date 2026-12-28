package io.github.rhenoboy.arete.ui.photos;

import static io.github.rhenoboy.arete.ui.screen.RoundButton.Style;
//#if 26.3
import com.mojang.blaze3d.Blaze3D;
//#endif
import com.mojang.blaze3d.platform.InputConstants;
import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.screen.Backdrop;
import io.github.rhenoboy.arete.ui.screen.RoundButton;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

/** All your photos, day by day. A click on one shows it big. */
public final class PhotosScreen extends Screen {
    private static final float ROUND = 32;
    private static final float STEP = 68;
    private static final float CLOSE = 58;
    private static final float PAD = 22;
    private static final float GAP = 12;
    private static final float TOP = 88;
    private static final float LEAST = 236;
    private static final float DAY = 40;
    private static final float BAR = 78;
    private static final float ARROW = 52;
    private static final long SAID = 2_600_000_000L;
    private static final long SURE = 3_000_000_000L;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH);
    private static final DateTimeFormatter DATE_YEAR = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);

    private record Heading(String day, float top) {
    }

    private final Screen parent;
    private final List<Tile> tiles = new ArrayList<>();
    private final List<Heading> headings = new ArrayList<>();
    /** Null until they are read. */
    private List<Photo> all;
    private List<Photo> photos = List.of();
    private boolean onlyHere;
    /** The one that is shown big. */
    private Photo open;
    /** Opened from the card in the game: going back goes to the game. */
    private final boolean direct;
    private float scroll;
    private float scrollTo;
    private float most;
    private long last;
    private String said;
    private boolean good;
    private long saidAt;
    private Photo sure;
    private long sureAt;
    // The panel, and the part of it with photos
    private float x;
    private float y;
    private float w;
    private float h;
    private float gridW;
    private float gridH;

    private PhotosScreen(Screen parent, Photo open) {
        super(Words.of("arete.photos"));
        this.parent = parent;
        this.open = open;
        this.direct = open != null;
    }

    /** With a photo it starts with that one, big. */
    public static void open(Screen parent, Photo photo) {
        Minecraft mc = Minecraft.getInstance();
        mc.gui.setScreen(new PhotosScreen(parent, photo));
    }

    @Override
    public void added() {
        this.read();
    }

    private void read() {
        Path game = this.minecraft.gameDirectory.toPath();
        CompletableFuture.supplyAsync(() -> Photo.all(game), Util.ioPool()).thenAcceptAsync(found -> {
            this.all = found;
            if (this.open != null && !found.contains(this.open)) {
                this.open = found.stream().filter(photo -> photo.file().equals(this.open.file())).findFirst().orElse(null);
            }
            this.choose();
        }, this.minecraft);
    }

    /** Fills the list again after something changed. */
    private void choose() {
        this.photos = this.all == null ? List.of() : this.all.stream().filter(photo -> !this.onlyHere || photo.here()).toList();
        if (this.width > 0) {
            this.rebuildWidgets();
        }
    }

    private boolean moreVersions() {
        return this.all != null && this.all.stream().map(Photo::version).distinct().count() > 1;
    }

    @Override
    protected void init() {
        float unit = Canvas.unitNow();
        float width = this.minecraft.getWindow().getWidth() / unit, height = this.minecraft.getWindow().getHeight() / unit;
        this.w = Math.min(width - 104, 1400);
        this.h = Math.min(height - 72, 860);
        this.x = (width - this.w) / 2;
        this.y = (height - this.h) / 2;
        this.gridW = this.w - 2 * PAD;
        this.gridH = this.h - TOP;
        this.tiles.clear();
        this.headings.clear();

        this.addRenderableWidget(RoundButton.icon(Style.SOFT, "close", Words.of("gui.done"), this::leave)
            .place(this.x + this.w - CLOSE, this.y, CLOSE, CLOSE));
        if (this.open != null) {
            this.addViewer();
            return;
        }
        float right = this.x + this.w - STEP - 20;
        RoundButton folder = RoundButton.text(Style.SOFT, "folder", Words.of("arete.photos.folder"), () -> this.openFolder(null));
        float wide = folder.wants();
        this.addRenderableWidget(folder.place(right - wide, this.y + 22, wide, 44));
        if (this.moreVersions()) {
            RoundButton which = RoundButton.text(Style.SOFT, "mods", Words.of(this.onlyHere ? "arete.photos.here" : "arete.photos.all"), () -> {
                this.onlyHere ^= true;
                this.scroll = this.scrollTo = 0;
                this.choose();
            });
            float whichWide = which.wants();
            this.addRenderableWidget(which.place(right - wide - 10 - whichWide, this.y + 22, whichWide, 44));
        }
        this.addTiles();
    }

    private void addTiles() {
        int columns = Math.max(1, (int) ((this.gridW + GAP) / (LEAST + GAP)));
        float wide = (this.gridW - GAP * (columns - 1)) / columns, high = Math.round(wide * 9 / 16), top = 0;
        LocalDate day = null;
        int column = 0;
        for (Photo photo : this.photos) {
            LocalDate its = photo.when().toLocalDate();
            if (!its.equals(day)) {
                top += day == null ? 0 : high + GAP + 8;
                this.headings.add(new Heading(day(its), top));
                top += DAY;
                day = its;
                column = 0;
            } else if (column == columns) {
                top += high + GAP;
                column = 0;
            }
            Tile tile = new Tile(photo, top);
            tile.place(this.x + PAD + column++ * (wide + GAP), 0, wide, high);
            this.tiles.add(this.addWidget(tile));
        }
        this.most = this.photos.isEmpty() ? 0 : Math.max(0, top + high + PAD - this.gridH);
        this.scrollTo = Math.clamp(this.scrollTo, 0, this.most);
        this.scroll = Math.clamp(this.scroll, 0, this.most);
        this.placeTiles();
    }

    private void placeTiles() {
        this.tiles.forEach(Tile::follow);
    }

    private static String day(LocalDate day) {
        LocalDate today = LocalDate.now();
        return day.equals(today) ? Words.get("arete.photos.today")
            : day.equals(today.minusDays(1)) ? Words.get("arete.photos.yesterday")
            : (day.getYear() == today.getYear() ? DATE : DATE_YEAR).format(day);
    }

    private void addViewer() {
        int at = this.photos.indexOf(this.open);
        if (!this.direct) {
            this.addRenderableWidget(RoundButton.icon(Style.SOFT, "back", Words.of("arete.photos.back"), this::onClose)
                .place(this.x + 12, this.y + 12, 44, 44));
        }
        float middle = this.y + STEP + (this.h - STEP - BAR) / 2 - ARROW / 2;
        this.addRenderableWidget(RoundButton.icon(Style.SOFT, "back", Words.of("arete.photos.before"), () -> this.go(-1))
            .place(this.x + 12, middle, ARROW, ARROW)).active = at > 0;
        this.addRenderableWidget(RoundButton.icon(Style.SOFT, "forward", Words.of("arete.photos.next"), () -> this.go(1))
            .place(this.x + this.w - 12 - ARROW, middle, ARROW, ARROW)).active = at >= 0 && at < this.photos.size() - 1;

        float bottom = this.y + this.h - BAR / 2 - 24, right = this.x + this.w - PAD;
        RoundButton copy = new RoundButton(Style.GOLD, "copy", Words.of("arete.photos.copy"), () -> false, () -> this.copy(this.open)) {
            @Override
            protected float size() {
                return 17;
            }
        };
        float wide = Math.max(130, copy.wants());
        this.addRenderableWidget(copy.place(right -= wide, bottom, wide, 48));
        RoundButton folder = RoundButton.text(Style.SOFT, "folder", Words.of("arete.photos.folder"), () -> this.openFolder(this.open));
        this.addRenderableWidget(folder.place(right -= folder.wants() + 10, bottom, folder.wants(), 48));
        // Wide enough for the question that comes in its place
        boolean asks = this.open.equals(this.sure);
        RoundButton delete = RoundButton.text(Style.SOFT, "trash", Words.of(asks ? "arete.photos.delete.sure" : "arete.photos.delete"), this::delete);
        this.addRenderableWidget(delete.place(right - delete.wants() - 10, bottom, delete.wants(), 48));
    }

    private void go(int by) {
        int to = this.photos.indexOf(this.open) + by;
        if (to >= 0 && to < this.photos.size() && this.open != null) {
            this.view(this.photos.get(to));
        }
    }

    private void view(Photo photo) {
        this.open = photo;
        this.sure = null;
        this.rebuildWidgets();
    }

    private void copy(Photo photo) {
        this.say("arete.photos.copying", false);
        Photos.copy(photo, worked -> this.say(worked ? "arete.photos.copied" : "arete.photos.copy.failed", worked));
    }

    /** The first click asks, the second one does it. */
    private void delete() {
        Photo photo = this.open;
        if (!photo.equals(this.sure)) {
            this.sure = photo;
            this.sureAt = System.nanoTime();
            this.rebuildWidgets();
            return;
        }
        this.sure = null;
        int at = this.photos.indexOf(photo);
        Photos.trash(photo, worked -> {
            this.say(worked ? "arete.photos.deleted" : "arete.photos.delete.failed", worked);
            if (!worked || this.all == null) {
                return;
            }
            this.all = this.all.stream().filter(other -> !other.equals(photo)).toList();
            List<Photo> left = this.photos.stream().filter(other -> !other.equals(photo)).toList();
            if (photo.equals(this.open)) {
                this.open = at < 0 || left.isEmpty() ? null : left.get(Math.min(at, left.size() - 1));
            }
            this.choose();
        });
        this.rebuildWidgets();
    }

    private void openFolder(Photo photo) {
        Path folder = photo != null ? photo.file().getParent() : this.minecraft.gameDirectory.toPath().resolve("screenshots").toAbsolutePath();
        try {
            Files.createDirectories(folder);
            //#if 26.3
            Blaze3D.openPath(folder);
            //#else
            //$ Util.getPlatform().openPath(folder);
            //#endif
        } catch (IOException e) {
            AreteUi.LOG.warn("Could not open {}", folder, e);
        }
    }

    private void say(String key, boolean good) {
        this.said = Words.get(key);
        this.good = good;
        this.saidAt = System.nanoTime();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double across, double down) {
        if (this.open != null) {
            this.go(down > 0 ? -1 : 1);
        } else {
            this.scrollTo = Math.clamp(this.scrollTo - (float) down * 90, 0, this.most);
        }
        return true;
    }

    @Override
    public void setFocused(GuiEventListener widget) {
        super.setFocused(widget);
        if (widget instanceof Tile tile && this.minecraft.getLastInputType().isKeyboard()) {
            this.scrollTo = Math.clamp(Math.clamp(this.scrollTo, Math.min(tile.at + tile.high() + PAD - this.gridH, tile.at - DAY), tile.at - DAY),
                0, this.most);
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isCopy()) {
            Photo photo = this.open;
            for (Tile tile : this.tiles) {
                photo = photo == null && (tile.isHovered() || tile.isFocused()) ? tile.photo : photo;
            }
            if (photo != null) {
                this.copy(photo);
                return true;
            }
        }
        if (this.open != null) {
            if (event.isLeft() || event.isRight()) {
                this.go(event.isLeft() ? -1 : 1);
                return true;
            }
            if (event.key() == InputConstants.KEY_DELETE) {
                this.delete();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    private boolean inGrid(double mouseX, double mouseY) {
        float gui = Canvas.guiUnit();
        return mouseY >= (this.y + TOP) * gui && mouseY < (this.y + this.h) * gui;
    }

    /** No blur here: it costs frames, and this screen covers most of it. */
    //#if 26.4
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
    //#else
    //$ @Override
    //$ public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    //#endif
        try (Canvas canvas = Canvas.open(graphics)) {
            if (this.minecraft.level == null) {
                Backdrop.picture(canvas);
            }
            canvas.rect(0, 0, canvas.width + 1, canvas.height + 1, Look.fade(Look.PAGE, this.open == null ? 0.55f : 0.72f));
        }
    }

    //#if 26.4
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
    //#else
    //$ @Override
    //$ public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    //#endif
        long now = System.nanoTime();
        float step = Math.min(0.1f, (now - this.last) / 1e9f);
        this.last = now;
        if (this.sure != null && now - this.sureAt > SURE) {
            this.sure = null;
            this.minecraft.execute(this::rebuildWidgets);
        }
        float left = this.scrollTo - this.scroll;
        if (left != 0) {
            this.scroll = Math.abs(left) < 0.3f ? this.scrollTo : this.scroll + left * (1 - (float) Math.exp(-step * 18));
            this.placeTiles();
        }
        try (Canvas canvas = Canvas.open(graphics)) {
            canvas.panel(this.x, this.y, this.w, this.h, ROUND, STEP, Look.PAGE);
            if (this.open != null) {
                this.drawOpen(canvas);
            } else {
                this.drawTop(canvas);
                canvas.clip(this.x, this.y + TOP - 4, this.w, this.gridH + 4);
                for (Heading heading : this.headings) {
                    float middle = this.y + TOP + heading.top - this.scroll + DAY / 2 - 3;
                    if (middle > this.y + TOP - DAY && middle < this.y + this.h + DAY) {
                        canvas.text(heading.day, this.x + PAD + 4, middle, 16, Letters.SEMI, Look.TEXT_SOFT, Canvas.Align.LEFT);
                    }
                }
            }
        }
        if (this.open == null) {
            for (Tile tile : this.tiles) {
                if (tile.inSight()) {
                    //#if 26.4
                    tile.extractRenderState(graphics);
                    //#else
                    //$ tile.extractRenderState(graphics, mouseX, mouseY, delta);
                    //#endif
                }
            }
            graphics.disableScissor();
        }
        for (var child : this.children()) {
            if (child instanceof Renderable thing && !(child instanceof Tile)) {
                //#if 26.4
                thing.extractRenderState(graphics);
                //#else
                //$ thing.extractRenderState(graphics, mouseX, mouseY, delta);
                //#endif
            }
        }
        try (Canvas canvas = Canvas.open(graphics)) {
            this.drawSaid(canvas, now);
        }
    }

    private void drawTop(Canvas canvas) {
        float middle = this.y + 44, left = this.x + PAD + 4;
        canvas.icon("camera", left + 15, middle, 30, Look.GOLD);
        String title = Words.get("arete.photos");
        canvas.text(title, left + 44, middle, 28, Letters.WIDE, Look.TEXT, Canvas.Align.LEFT);
        int count = this.photos.size();
        if (count > 0) {
            canvas.text(count == 1 ? Words.get("arete.photos.count.one") : Words.get("arete.photos.count", count),
                left + 58 + canvas.textWidth(title, 28, Letters.WIDE), middle + 2, 15, Letters.SEMI, Look.TEXT_DIM, Canvas.Align.LEFT);
        } else if (this.all != null) {
            float middleX = this.x + this.w / 2, at = this.y + this.h / 2 - 20;
            canvas.pill(middleX - 48, at - 48, 96, 96, Look.CARD);
            canvas.icon("camera", middleX, at, 44, Look.TEXT_SOFT);
            canvas.text(Words.get("arete.photos.none"), middleX, at + 80, 24, Letters.WIDE, Look.TEXT, Canvas.Align.CENTER);
            canvas.text(Words.get("arete.photos.none.more", this.minecraft.options.keyScreenshot.getTranslatedKeyMessage()), middleX, at + 112, 15,
                Letters.SEMI, Look.TEXT_SOFT, Canvas.Align.CENTER);
        }
        if (this.most > 0) {
            float bar = Math.max(40, this.gridH * this.gridH / (this.gridH + this.most));
            canvas.pill(this.x + this.w - PAD / 2 - 2, this.y + TOP + (this.gridH - 24 - bar) * this.scroll / this.most, 4, bar, Look.CARD_LIT);
        }
    }

    private void drawOpen(Canvas canvas) {
        Photo photo = this.open;
        String title = day(photo.when().toLocalDate()) + ", " + TIME.format(photo.when());
        float left = this.x + (this.direct ? PAD + 4 : 72), middle = this.y + 35;
        canvas.text(title, left, middle, 20, Letters.WIDE, Look.TEXT, Canvas.Align.LEFT);
        canvas.text(photo.version(), left + canvas.textWidth(title, 20, Letters.WIDE) + 14, middle + 1, 14, Letters.SEMI, Look.TEXT_DIM, Canvas.Align.LEFT);

        float room = this.w - 2 * (ARROW + 28), high = this.h - STEP - BAR - 8;
        float middleX = this.x + this.w / 2, middleY = this.y + STEP + (high + 8) / 2;
        Pictures.Picture picture = Pictures.get(canvas, photo, room, high, 22, false);
        if (picture.isBroken()) {
            canvas.text(Words.get("arete.photos.broken"), middleX, middleY, 16, Letters.SEMI, Look.TEXT_SOFT, Canvas.Align.CENTER);
        }
        canvas.alpha(picture.shown());
        picture.draw(canvas, middleX, middleY);
        canvas.alpha(1);
        int at = this.photos.indexOf(photo);
        if (at >= 0) {
            canvas.text((at + 1) + " / " + this.photos.size(), this.x + PAD + 4, this.y + this.h - BAR / 2, 15, Letters.SEMI, Look.TEXT_SOFT,
                Canvas.Align.LEFT);
        }
        // The ones beside it are ready before you go there
        if (picture.shown() == 1 && at >= 0) {
            for (int beside : new int[] {at + 1, at - 1}) {
                if (beside >= 0 && beside < this.photos.size()) {
                    Pictures.get(canvas, this.photos.get(beside), room, high, 22, false);
                }
            }
        }
    }

    private void drawSaid(Canvas canvas, long now) {
        float gone = this.said == null ? 1 : (float) (now - this.saidAt) / SAID;
        if (gone >= 1) {
            return;
        }
        float wide = canvas.textWidth(this.said, 15, Letters.SEMI) + (this.good ? 66 : 44), middleX = this.x + this.w / 2;
        float top = this.y + this.h - (this.open == null ? 66 : BAR + 62);
        canvas.alpha(Math.min(1, Math.min(gone * 14, (1 - gone) * 10)));
        canvas.pill(middleX - wide / 2, top, wide, 44, Look.CARD_LIT);
        if (this.good) {
            canvas.icon("check", middleX - wide / 2 + 26, top + 22, 17, Look.GOLD);
        }
        canvas.text(this.said, middleX - wide / 2 + (this.good ? 44 : 22), top + 22, 15, Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
        canvas.alpha(1);
    }

    @Override
    public void onClose() {
        if (this.open != null && !this.direct) {
            this.open = null;
            this.sure = null;
            this.rebuildWidgets();
            return;
        }
        this.leave();
    }

    private void leave() {
        var mc = this.minecraft;
        mc.gui.setScreen(this.parent);
    }

    @Override
    public void removed() {
        Pictures.clear();
    }

    @Override
    public boolean isPauseScreen() {
        return this.parent != null && this.parent.isPauseScreen();
    }

    /** A photo in the library. The round button in its corner copies it. */
    private final class Tile extends RoundButton {
        private static final float COPY = 38;
        private final Photo photo;
        private final float at;

        Tile(Photo photo, float at) {
            super(Style.BARE, null, Component.literal(Words.get("arete.photos") + ", " + day(photo.when().toLocalDate()) + " "
                + TIME.format(photo.when())), () -> false, () -> PhotosScreen.this.view(photo));
            this.photo = photo;
            this.at = at;
        }

        float high() {
            return this.high;
        }

        void follow() {
            this.place(this.left, PhotosScreen.this.y + TOP + this.at - PhotosScreen.this.scroll, this.wide, this.high);
        }

        boolean inSight() {
            return this.top + this.high > PhotosScreen.this.y + TOP - 5 && this.top < PhotosScreen.this.y + PhotosScreen.this.h;
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            return super.isMouseOver(mouseX, mouseY) && PhotosScreen.this.inGrid(mouseX, mouseY);
        }

        private boolean onCopy(double mouseX, double mouseY) {
            float gui = Canvas.guiUnit(), inX = (float) mouseX / gui - this.left, inY = (float) mouseY / gui - this.top;
            return inX > this.wide - COPY - 14 && inY < COPY + 14;
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean twice) {
            if (this.onCopy(event.x(), event.y())) {
                PhotosScreen.this.copy(this.photo);
            } else {
                super.onClick(event, twice);
            }
        }

        @Override
        protected void draw(Canvas canvas) {
            float x = this.left, y = this.top;
            if (this.isFocused() && PhotosScreen.this.minecraft.getLastInputType().isKeyboard()) {
                canvas.round(x - 4, y - 4, this.wide + 8, this.high + 8, 24, Look.TEXT);
                canvas.round(x - 2, y - 2, this.wide + 4, this.high + 4, 22, Look.PAGE);
            }
            canvas.round(x, y, this.wide, this.high, 20, Look.CARD);
            Pictures.Picture picture = Pictures.get(canvas, this.photo, this.wide, this.high, 20, true);
            canvas.alpha(picture.shown());
            picture.draw(canvas, x + this.wide / 2, y + this.high / 2);
            canvas.alpha(1);
            if (picture.isBroken()) {
                canvas.icon("close", x + this.wide / 2, y + this.high / 2, 22, Look.TEXT_DIM);
            }
            String time = TIME.format(this.photo.when());
            String version = PhotosScreen.this.moreVersions() ? canvas.fit(this.photo.version(), 13, Letters.SEMI, this.wide - 110) : "";
            float first = canvas.textWidth(time, 13, Letters.SEMI), second = version.isEmpty() ? 0 : canvas.textWidth(version, 13, Letters.SEMI) + 8;
            canvas.pill(x + 9, y + this.high - 35, first + second + 22, 26, Look.GLASS);
            canvas.text(time, x + 20, y + this.high - 22, 13, Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
            canvas.text(version, x + 28 + first, y + this.high - 22, 13, Letters.SEMI, Look.TEXT_SOFT, Canvas.Align.LEFT);
            if (this.glow > 0) {
                float cornerX = x + this.wide - COPY - 9, cornerY = y + 9;
                canvas.alpha(this.glow);
                canvas.pill(cornerX, cornerY, COPY, COPY, Look.GOLD);
                canvas.icon("copy", cornerX + COPY / 2, cornerY + COPY / 2, 17, Look.INK);
                canvas.alpha(1);
            }
        }
    }
}
