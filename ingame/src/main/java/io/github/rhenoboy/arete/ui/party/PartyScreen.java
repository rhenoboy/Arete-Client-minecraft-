package io.github.rhenoboy.arete.ui.party;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.screen.RoundButton;
import io.github.rhenoboy.arete.ui.screen.RoundButton.Style;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** Your friends on the left, the party you are in on the right. */
public class PartyScreen extends Screen {
    public static final KeyMapping KEY = new KeyMapping("key.arete.party", InputConstants.KEY_J, AreteUi.KEYS);

    private static final float GAP = 16;
    private static final float INSIDE = 20;
    private static final float ROW = 62;
    private static final float BUTTON = 40;
    private static final float FIELD = 52;
    private static final float INVITE = 76;
    private static final int COLUMNS = 4;
    private static final long SURE = 4000;

    /** What the player did last and why it did not work, or that it did. */
    private static String message = "";
    private static boolean wrong;

    private final Screen parent;
    private final List<Row> rows = new ArrayList<>();
    private EditBox field;
    private String typed = "";
    private int first;
    private int fitting;
    private int shown = -1;
    private UUID sure;
    private long sureSince;
    private float top;
    private float bottom;
    private float left;
    private float leftWide;
    private float right;
    private float rightWide;
    private float membersTop;
    private float addWide;

    private enum Kind {
        ASKED_YOU, HERE, AWAY, YOU_ASKED
    }

    private record Row(UUID player, Kind kind) {
    }

    private PartyScreen(Screen parent) {
        super(Words.of("arete.party"));
        this.parent = parent;
    }

    public static void open(Screen parent) {
        say("", false);
        Social.retry();
        Minecraft mc = Minecraft.getInstance();
        mc.gui.setScreen(new PartyScreen(parent));
    }

    /** The key that opens this screen, to tell the player. */
    static String key() {
        return KEY.getTranslatedKeyMessage().getString();
    }

    private static void say(String text, boolean bad) {
        message = text;
        wrong = bad;
    }

    static void problem(String reason, UUID player) {
        say(Words.get("arete.party.no." + reason, player == null ? "" : Names.name(player)), true);
    }

    private static int changes() {
        return Social.changes() + Voice.changes();
    }

    private Runnable act(Runnable action) {
        return () -> {
            say("", false);
            this.sure = null;
            action.run();
        };
    }

    @Override
    protected void init() {
        this.shown = changes();
        float unit = Canvas.unitNow();
        float width = this.minecraft.getWindow().getWidth() / unit, height = this.minecraft.getWindow().getHeight() / unit;
        float all = Math.min(width - 96, 1120);
        this.left = (width - all) / 2;
        this.leftWide = (all - GAP) * 0.58f;
        this.right = this.left + this.leftWide + GAP;
        this.rightWide = all - GAP - this.leftWide;
        this.top = 128;
        this.bottom = height - 48;

        RoundButton done = RoundButton.text(Style.SOFT, null, Words.of("gui.done"), this::onClose);
        float doneWide = Math.max(110, done.wants());
        this.addRenderableWidget(done.place(this.left + all - doneWide, 56, doneWide, 48));

        State state = Social.state();
        if (state == null || Social.status() == Social.Status.ELSEWHERE) {
            this.rows.clear();
            if (Social.status() == Social.Status.ELSEWHERE) {
                RoundButton retry = RoundButton.text(Style.GOLD, null, Words.of("arete.party.retry"), Social::retry);
                float wide = retry.wants();
                this.addRenderableWidget(retry.place((width - wide) / 2, (this.top + this.bottom) / 2 + 24, wide, 56));
            }
            return;
        }
        this.placeField();
        this.placeRows(state);
        this.placeParty(state);
    }

    private void placeField() {
        RoundButton add = RoundButton.text(Style.GOLD, "plus", Words.of("arete.party.add"), this::add);
        float wide = this.addWide = add.wants(), x = this.left + this.leftWide - INSIDE - wide;
        this.addRenderableWidget(add.place(x, this.top + INSIDE, wide, FIELD));

        float gui = Canvas.guiUnit();
        // Minecraft handles the typing, the letters are drawn by drawField
        this.field = new EditBox(this.font, Math.round((this.left + INSIDE) * gui), Math.round((this.top + INSIDE) * gui),
            Math.round((x - 8 - this.left - INSIDE) * gui), Math.round(FIELD * gui), Words.of("arete.party.add.how"));
        this.field.setMaxLength(16);
        this.field.setValue(this.typed);
        this.field.setResponder(text -> this.typed = text);
        this.addWidget(this.field);
        this.setInitialFocus(this.field);
    }

    private void placeRows(State state) {
        this.rows.clear();
        state.askedYou().forEach(player -> this.rows.add(new Row(player, Kind.ASKED_YOU)));
        state.friends().stream().filter(State.Friend::here).forEach(friend -> this.rows.add(new Row(friend.player(), Kind.HERE)));
        state.youAsked().forEach(player -> this.rows.add(new Row(player, Kind.YOU_ASKED)));
        state.friends().stream().filter(friend -> !friend.here()).forEach(friend -> this.rows.add(new Row(friend.player(), Kind.AWAY)));
        this.fitting = Math.max(1, (int) ((this.bottom - 12 - this.rowTop(0)) / ROW));
        this.first = Math.clamp(this.first, 0, Math.max(0, this.rows.size() - this.fitting));
        for (int i = 0; i < Math.min(this.fitting, this.rows.size() - this.first); i++) {
            this.placeRow(state, this.rows.get(this.first + i), this.rowTop(i) + (ROW - BUTTON) / 2);
        }
    }

    private float rowTop(int row) {
        return this.top + INSIDE + FIELD + 38 + row * ROW;
    }

    private void placeRow(State state, Row row, float y) {
        UUID player = row.player;
        float end = this.left + this.leftWide - INSIDE;
        if (row.kind == Kind.ASKED_YOU) {
            this.icon(Style.SOFT, "close", "arete.party.refuse", () -> Social.remove(player), end - BUTTON, y);
            this.icon(Style.GOLD, "check", "arete.party.accept", () -> Social.add(player), end - 2 * BUTTON - 8, y);
            return;
        }
        if (row.kind == Kind.YOU_ASKED) {
            this.icon(Style.BARE, "close", "arete.party.take_back", () -> Social.remove(player), end - BUTTON, y);
            return;
        }
        RoundButton remove = RoundButton.icon(Style.BARE, "close", Words.of("arete.party.unfriend"), () -> {
            if (player.equals(this.sure)) {
                this.sure = null;
                Social.remove(player);
            } else {
                this.sure = player;
                this.sureSince = System.currentTimeMillis();
            }
        });
        this.addRenderableWidget(remove.place(end - BUTTON, y, BUTTON, BUTTON));
        boolean together = state.party() != null && (state.party().has(player) || state.party().invited().contains(player));
        if (row.kind == Kind.HERE && !together) {
            RoundButton invite = RoundButton.text(Style.SOFT, "plus", Words.of("arete.party.invite"), this.act(() -> Social.invite(player)));
            float wide = invite.wants();
            this.addRenderableWidget(invite.place(end - BUTTON - 8 - wide, y, wide, BUTTON));
        }
    }

    private void icon(Style style, String icon, String label, Runnable action, float x, float y) {
        this.addRenderableWidget(RoundButton.icon(style, icon, Words.of(label), this.act(action)).place(x, y, BUTTON, BUTTON));
    }

    private void placeParty(State state) {
        float end = this.right + this.rightWide - INSIDE, y = this.top + 64;
        for (State.Invite invite : this.invites(state)) {
            float middle = y + INVITE / 2 - BUTTON / 2;
            RoundButton no = new OnCard("close", Words.of("arete.party.refuse"), this.act(() -> Social.decline(invite.party())));
            this.addRenderableWidget(no.place(end - 12 - BUTTON, middle, BUTTON, BUTTON));
            this.icon(Style.GOLD, "check", "arete.party.join", () -> Social.join(invite.party()), end - 12 - 2 * BUTTON - 8, middle);
            y += INVITE + 8;
        }
        this.membersTop = y;
        State.Party party = state.party();
        if (party == null) {
            return;
        }
        if (party.leader().equals(Social.self())) {
            for (int i = 0; i < party.members().size() + party.invited().size(); i++) {
                UUID player = i < party.members().size() ? party.members().get(i).player() : party.invited().get(i - party.members().size());
                if (!player.equals(Social.self())) {
                    RoundButton kick = new OnCard("close", Words.of(i < party.members().size() ? "arete.party.kick" : "arete.party.take_back"),
                        this.act(() -> Social.kick(player)));
                    this.addRenderableWidget(kick.place(this.memberX(i) + 16, this.memberY(i) - 32, 26, 26));
                }
            }
        }
        if (Voice.exists()) {
            this.placeVoice();
        }
        RoundButton leave = RoundButton.text(Style.SOFT, "leave", Words.of("arete.party.leave"), this.act(Social::leave));
        this.addRenderableWidget(leave.place(this.right + INSIDE, this.bottom - INSIDE - 48, this.rightWide - 2 * INSIDE, 48));
    }

    /** Above the button to leave: talk to each other, or link Discord first. */
    private void placeVoice() {
        float x = this.right + INSIDE, y = this.voiceTop(), wide = this.rightWide - 2 * INSIDE;
        if (Voice.account() == Voice.Account.UNLINKED || Voice.account() == Voice.Account.UNKNOWN) {
            RoundButton link = RoundButton.text(Style.GOLD, "mic", Words.of("arete.voice.link"), this.act(Voice::link));
            this.addRenderableWidget(link.place(x, y, wide, 48));
        } else if (Voice.account() != Voice.Account.LINKING) {
            RoundButton mute = RoundButton.icon(Style.SOFT, Voice.muted() || Voice.deaf() ? "mic_off" : "mic",
                Words.of(Voice.muted() || Voice.deaf() ? "arete.voice.unmute" : "arete.voice.mute"),
                () -> Voice.mute(!Voice.muted() && !Voice.deaf()));
            this.addRenderableWidget(mute.place(x + wide - 48, y, 48, 48));
            RoundButton deaf = RoundButton.icon(Style.SOFT, Voice.deaf() ? "sound_off" : "sound",
                Words.of(Voice.deaf() ? "arete.voice.undeafen" : "arete.voice.deafen"), () -> Voice.deafen(!Voice.deaf()));
            this.addRenderableWidget(deaf.place(x + wide - 104, y, 48, 48));
            RoundButton unlink = RoundButton.icon(Style.BARE, "link", Words.of("arete.voice.unlink"), this.act(Voice::unlink));
            this.addRenderableWidget(unlink.place(x + wide - 160, y, 48, 48));
        }
    }

    private float voiceTop() {
        return this.bottom - INSIDE - 48 - 12 - 48;
    }

    /** Only the newest two, so the party stays in view. */
    private List<State.Invite> invites(State state) {
        return state.invites().subList(0, Math.min(2, state.invites().size()));
    }

    private float memberX(int member) {
        float column = (this.rightWide - 2 * INSIDE) / COLUMNS;
        return this.right + INSIDE + (member % COLUMNS + 0.5f) * column;
    }

    private float memberY(int member) {
        return this.membersTop + 38 + member / COLUMNS * 108;
    }

    private void add() {
        String name = this.typed.strip();
        if (name.isEmpty()) {
            return;
        }
        if (!name.matches("[A-Za-z0-9_]+")) {
            say(Words.get("arete.party.no.nobody", name), true);
            return;
        }
        say(Words.get("arete.party.looking", name), false);
        Names.find(name, player -> {
            if (player == null) {
                say(Words.get("arete.party.no.nobody", name), true);
                return;
            }
            this.typed = "";
            if (this.field != null) {
                this.field.setValue("");
            }
            say("", false);
            Social.add(player);
        });
    }

    @Override
    public void tick() {
        super.tick();
        if (this.sure != null && System.currentTimeMillis() - this.sureSince > SURE) {
            this.sure = null;
        }
        if (this.shown != changes()) {
            this.rebuildWidgets();
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.field != null && this.field.isFocused()
            && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
            this.add();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sideways, double up) {
        int to = Math.clamp(this.first - (int) Math.signum(up), 0, Math.max(0, this.rows.size() - this.fitting));
        if (to != this.first) {
            this.first = to;
            this.rebuildWidgets();
        }
        return true;
    }

    //#if 26.4
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
    //#else
    //$ @Override
    //$ public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    //#endif
        try (Canvas canvas = Canvas.open(graphics)) {
            canvas.icon("logo", this.left + 24, 80, 44, Look.GOLD);
            canvas.text(Words.get("arete.friends"), this.left + 62, 80, 28, Letters.WIDE, Look.TEXT, Canvas.Align.LEFT);
            State state = Social.state();
            if (state == null || Social.status() == Social.Status.ELSEWHERE) {
                canvas.round(this.left, this.top, this.leftWide + GAP + this.rightWide, this.bottom - this.top, Look.ROUND, Look.PAGE);
                String what = Social.status() == Social.Status.ELSEWHERE ? "elsewhere"
                    : Social.status() == Social.Status.OFF ? "off" : "connecting";
                canvas.text(Words.get("arete.party." + what), canvas.width / 2, (this.top + this.bottom) / 2 - 10, 18, Letters.SEMI,
                    Look.TEXT_SOFT, Canvas.Align.CENTER);
            } else {
                canvas.round(this.left, this.top, this.leftWide, this.bottom - this.top, Look.ROUND, Look.PAGE);
                canvas.round(this.right, this.top, this.rightWide, this.bottom - this.top, Look.ROUND, Look.PAGE);
                this.drawFriends(canvas, state);
                this.drawParty(canvas, state);
            }
        }
        for (var child : this.children()) {
            if (child instanceof Renderable thing && child != this.field) {
                //#if 26.4
                thing.extractRenderState(graphics);
                //#else
                //$ thing.extractRenderState(graphics, mouseX, mouseY, delta);
                //#endif
            }
        }
    }

    private void drawFriends(Canvas canvas, State state) {
        float room = this.leftWide - 2 * INSIDE;
        this.drawField(canvas, room - this.addWide - 8);

        String line = Social.status() == Social.Status.ON ? message
            : Words.get(Social.status() == Social.Status.OFF ? "arete.party.off" : "arete.party.connecting");
        canvas.text(canvas.fit(line, 14, Letters.SEMI, room - 24), this.left + INSIDE + 24, this.top + INSIDE + FIELD + 19, 14, Letters.SEMI,
            wrong ? Look.TEXT : Look.TEXT_SOFT, Canvas.Align.LEFT);

        if (this.rows.isEmpty()) {
            float x = this.left + this.leftWide / 2, y = (this.rowTop(0) + this.bottom) / 2;
            this.drawNothing(canvas, x, y, "arete.party.none");
            return;
        }
        float textLeft = this.left + INSIDE + 62;
        for (int i = 0; i < Math.min(this.fitting, this.rows.size() - this.first); i++) {
            Row row = this.rows.get(this.first + i);
            float middle = this.rowTop(i) + ROW / 2;
            boolean sleeps = row.kind == Kind.AWAY || row.kind == Kind.YOU_ASKED;
            Faces.draw(canvas, row.player, this.left + INSIDE + 24, middle, 44, Look.PAGE, sleeps ? 0.5f : 1);
            if (row.kind == Kind.HERE) {
                this.dot(canvas, this.left + INSIDE + 40, middle + 16);
            }
            String name = canvas.fit(Names.name(row.player), 17, Letters.SEMI, this.leftWide - 310);
            canvas.text(name, textLeft, middle - 10, 17, Letters.SEMI, sleeps ? Look.TEXT_SOFT : Look.TEXT, Canvas.Align.LEFT);
            canvas.text(this.about(state, row), textLeft, middle + 12, 13, Letters.SEMI,
                row.kind == Kind.ASKED_YOU ? Look.TEXT_SOFT : Look.TEXT_DIM, Canvas.Align.LEFT);
        }
        if (this.rows.size() > this.fitting) {
            float from = this.rowTop(0), high = this.fitting * ROW, x = this.left + this.leftWide - 10;
            canvas.pill(x, from + high * this.first / this.rows.size(), 4, high * this.fitting / this.rows.size(), Look.CARD_LIT);
        }
    }

    private void drawField(Canvas canvas, float wide) {
        float x = this.left + INSIDE + 24, middle = this.top + INSIDE + FIELD / 2;
        canvas.pill(this.left + INSIDE, this.top + INSIDE, wide, FIELD, Look.CARD);
        if (this.typed.isEmpty()) {
            canvas.text(Words.get("arete.party.add.how"), x, middle, 17, Letters.SEMI, Look.TEXT_DIM, Canvas.Align.LEFT);
        } else {
            canvas.text(this.typed, x, middle, 17, Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
        }
        if (this.field.isFocused() && System.currentTimeMillis() / 500 % 2 == 0) {
            String before = this.typed.substring(0, Math.min(this.typed.length(), this.field.getCursorPosition()));
            canvas.pill(x + canvas.textWidth(before, 17, Letters.SEMI), middle - 11, 2, 22, Look.TEXT);
        }
    }

    /** Someone who is here. */
    private void dot(Canvas canvas, float x, float y) {
        canvas.pill(x - 8, y - 8, 16, 16, Look.PAGE);
        canvas.pill(x - 5, y - 5, 10, 10, Look.GOLD);
    }

    private String about(State state, Row row) {
        State.Party party = state.party();
        String what = Objects.equals(this.sure, row.player) ? "unfriend.sure"
            : row.kind == Kind.ASKED_YOU ? "wants"
            : row.kind == Kind.YOU_ASKED ? "waiting"
            : party != null && party.has(row.player) ? "in"
            : party != null && party.invited().contains(row.player) ? "invited"
            : row.kind == Kind.HERE ? "here" : "away";
        return Words.get("arete.party." + what);
    }

    private void drawNothing(Canvas canvas, float x, float y, String words) {
        canvas.icon("friends", x, y - 40, 44, Look.CARD_LIT);
        canvas.text(Words.get(words), x, y + 10, 18, Letters.SEMI, Look.TEXT, Canvas.Align.CENTER);
        canvas.text(Words.get(words + ".more"), x, y + 36, 14, Letters.SEMI, Look.TEXT_SOFT, Canvas.Align.CENTER);
    }

    private void drawParty(Canvas canvas, State state) {
        canvas.text(Words.get("arete.party"), this.right + INSIDE + 8, this.top + 36, 20, Letters.WIDE, Look.TEXT, Canvas.Align.LEFT);
        float y = this.top + 64;
        for (State.Invite invite : this.invites(state)) {
            float middle = y + INVITE / 2;
            canvas.round(this.right + INSIDE, y, this.rightWide - 2 * INSIDE, INVITE, 24, Look.CARD);
            Faces.draw(canvas, invite.by(), this.right + INSIDE + 38, middle, 44, Look.CARD);
            float x = this.right + INSIDE + 72, room = this.rightWide - 2 * INSIDE - 72 - 2 * BUTTON - 32;
            canvas.text(canvas.fit(Names.name(invite.by()), 17, Letters.SEMI, room), x, middle - 10, 17, Letters.SEMI, Look.TEXT,
                Canvas.Align.LEFT);
            canvas.text(canvas.fit(Words.get("arete.party.invites_you"), 13, Letters.SEMI, room), x, middle + 12, 13, Letters.SEMI,
                Look.TEXT_SOFT, Canvas.Align.LEFT);
            y += INVITE + 8;
        }
        State.Party party = state.party();
        if (party == null) {
            this.drawNothing(canvas, this.right + this.rightWide / 2, (y + this.bottom) / 2, "arete.party.empty");
            return;
        }
        String count = (party.members().size()) + " / 8";
        canvas.text(count, this.right + this.rightWide - INSIDE - 8, this.top + 36, 15, Letters.SEMI, Look.TEXT_DIM, Canvas.Align.RIGHT);
        if (Voice.exists()) {
            this.drawVoice(canvas);
        }
        for (int i = 0; i < party.members().size(); i++) {
            State.Friend member = party.members().get(i);
            this.drawMember(canvas, i, member.player(), member.here(),
                member.player().equals(party.leader()) ? "leader" : member.here() ? null : "away");
        }
        for (int i = 0; i < party.invited().size(); i++) {
            this.drawMember(canvas, party.members().size() + i, party.invited().get(i), false, "invited");
        }
    }

    private void drawVoice(Canvas canvas) {
        String what = switch (Voice.account()) {
            case UNKNOWN, UNLINKED -> null;
            case LINKING -> "linking";
            case CONNECTING -> "connecting";
            case READY -> switch (Voice.call()) {
                case ON -> "on";
                case FAILED -> "failed";
                default -> "connecting";
            };
        };
        if (what != null) {
            boolean on = what.equals("on");
            float room = this.rightWide - 2 * INSIDE - (what.equals("linking") ? 16 : 176);
            canvas.text(canvas.fit(Words.get("arete.voice." + what), 14, Letters.SEMI, room), this.right + INSIDE + 8, this.voiceTop() + 24,
                14, Letters.SEMI, on ? Look.TEXT : Look.TEXT_SOFT, Canvas.Align.LEFT);
        }
    }

    private void drawMember(Canvas canvas, int place, UUID player, boolean here, String about) {
        float x = this.memberX(place), y = this.memberY(place);
        if (Voice.isSpeaking(player)) {
            canvas.pill(x - 33, y - 33, 66, 66, Look.GOLD);
            canvas.pill(x - 30, y - 30, 60, 60, Look.PAGE);
        }
        Faces.draw(canvas, player, x, y, 56, Look.PAGE, here ? 1 : 0.4f);
        if (Voice.isIn(player) && Voice.isMuted(player)) {
            canvas.pill(x + 8, y + 8, 24, 24, Look.PAGE);
            canvas.icon("mic_off", x + 20, y + 20, 14, Look.TEXT_SOFT);
        }
        String name = canvas.fit(Names.name(player), 13, Letters.SEMI, (this.rightWide - 2 * INSIDE) / COLUMNS - 8);
        canvas.text(name, x, y + 42, 13, Letters.SEMI, here ? Look.TEXT : Look.TEXT_SOFT, Canvas.Align.CENTER);
        if (about != null) {
            canvas.text(Words.get("arete.party." + about), x, y + 58, 11, Letters.SEMI, Look.TEXT_DIM, Canvas.Align.CENTER);
        }
    }

    @Override
    public void onClose() {
        var mc = this.minecraft;
        mc.gui.setScreen(this.parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** A small round button on something that already has the color of a button. */
    private static final class OnCard extends RoundButton {
        private final String icon;

        OnCard(String icon, Component label, Runnable action) {
            super(Style.SOFT, icon, label, () -> false, action);
            this.icon = icon;
            this.setTooltip(net.minecraft.client.gui.components.Tooltip.create(label));
        }

        @Override
        protected void draw(Canvas canvas) {
            this.drawFocus(canvas);
            canvas.pill(this.left, this.top, this.wide, this.high, Look.mix(Look.CARD_HOVER, Look.CARD_LIT, this.glow));
            canvas.icon(this.icon, this.left + this.wide / 2, this.top + this.high / 2, this.high * 0.44f, Look.TEXT);
        }
    }
}
