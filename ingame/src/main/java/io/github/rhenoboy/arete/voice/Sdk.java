package io.github.rhenoboy.arete.voice;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BOOLEAN;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * The few functions of the Discord Social SDK that a voice call needs, called through its C interface (`cdiscord.h`).
 * Everything happens on one thread: the SDK only calls back while {@link #run} runs.
 */
final class Sdk {
    /** `Discord_String`: where the text is and how long it is. */
    private static final StructLayout TEXT = MemoryLayout.structLayout(ADDRESS, JAVA_LONG);
    /** `Discord_Properties`: how many there are, the keys and the values. */
    private static final StructLayout PROPERTIES = MemoryLayout.structLayout(JAVA_LONG, ADDRESS, ADDRESS);
    /** `Discord_Call` is bigger than the other handles, which are one pointer. */
    private static final StructLayout CALL = MemoryLayout.structLayout(ADDRESS, ADDRESS, ADDRESS);
    private static final int BEARER = 1;

    interface Done {
        /** Error is null when it worked. */
        void done(String error);
    }

    interface Tokens {
        void done(String error, String access, String refresh);
    }

    interface Code {
        void done(String error, String code, String redirect);
    }

    interface Lobby {
        void done(String error, long lobby);
    }

    interface Status {
        void changed(int status, int error);
    }

    interface Someone {
        void changed(long user, boolean yes);
    }

    private final Linker linker = Linker.nativeLinker();
    private final SymbolLookup library;
    private final Map<String, MethodHandle> functions = new HashMap<>();
    /** Lives as long as this small program: the SDK may call back until the end. */
    private final Arena arena = Arena.global();
    private final MemorySegment client;
    private final long app;

    Sdk(Path file, long app) {
        this.library = SymbolLookup.libraryLookup(file, this.arena);
        this.app = app;
        this.client = this.handle();
        this.call("Discord_Client_Init", this.client);
        this.call("Discord_Client_SetApplicationId", this.client, app);
    }

    private MemorySegment handle() {
        return this.arena.allocate(ADDRESS);
    }

    // ---- Calling

    private Object invoke(MemoryLayout result, String name, Object... with) {
        MethodHandle function = this.functions.computeIfAbsent(name, n -> {
            MemoryLayout[] takes = new MemoryLayout[with.length];
            for (int i = 0; i < with.length; i++) {
                takes[i] = with[i] instanceof Text ? TEXT
                    : with[i] instanceof Properties ? PROPERTIES
                    : with[i] instanceof Long ? JAVA_LONG
                    : with[i] instanceof Integer ? JAVA_INT
                    : with[i] instanceof Boolean ? JAVA_BOOLEAN
                    : ADDRESS;
            }
            return this.linker.downcallHandle(this.library.findOrThrow(n),
                result == null ? FunctionDescriptor.ofVoid(takes) : FunctionDescriptor.of(result, takes));
        });
        Object[] plain = new Object[with.length];
        for (int i = 0; i < with.length; i++) {
            plain[i] = with[i] instanceof Text text ? text.at : with[i] instanceof Properties properties ? properties.at : with[i];
        }
        try {
            return function.invokeWithArguments(plain);
        } catch (Throwable e) {
            throw new IllegalStateException(name, e);
        }
    }

    private void call(String name, Object... with) {
        this.invoke(null, name, with);
    }

    private boolean ask(String name, Object... with) {
        return (boolean) this.invoke(JAVA_BOOLEAN, name, with);
    }

    private record Text(MemorySegment at) {
    }

    private record Properties(MemorySegment at) {
    }

    private Text text(String value) {
        MemorySegment at = this.arena.allocate(TEXT);
        this.write(at, value);
        return new Text(at);
    }

    private void write(MemorySegment at, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        MemorySegment letters = this.arena.allocate(Math.max(1, bytes.length));
        MemorySegment.copy(bytes, 0, letters, JAVA_BYTE, 0, bytes.length);
        at.set(ADDRESS, 0, letters);
        at.set(JAVA_LONG, 8, bytes.length);
    }

    private static String read(MemorySegment text) {
        long length = text.get(JAVA_LONG, 8);
        return length == 0 ? ""
            : new String(text.get(ADDRESS, 0).reinterpret(length).toArray(JAVA_BYTE), StandardCharsets.UTF_8);
    }

    /** Reads a text that the SDK gave to us, and lets go of it. */
    private String take(MemorySegment text) {
        String value = read(text);
        this.free(text);
        return value;
    }

    private void free(MemorySegment textOrSpan) {
        this.call("Discord_Free", textOrSpan.get(ADDRESS, 0));
    }

    private String readFrom(String name, MemorySegment of) {
        try (Arena brief = Arena.ofConfined()) {
            MemorySegment out = brief.allocate(TEXT);
            this.call(name, of, out);
            return this.take(out);
        }
    }

    // ---- Being called back

    /** Makes a function for the SDK out of a Java method of this class, with `to` as its first argument. */
    private MemorySegment back(String method, Object to, MemoryLayout... takes) {
        MethodType type = MethodType.methodType(void.class);
        for (MemoryLayout one : takes) {
            type = type.appendParameterTypes(one == JAVA_LONG ? long.class : one == JAVA_INT ? int.class
                : one == JAVA_BOOLEAN ? boolean.class : MemorySegment.class);
        }
        try {
            MethodHandle handle = MethodHandles.lookup().findVirtual(Sdk.class, method, type.insertParameterTypes(0, Object.class));
            return this.linker.upcallStub(MethodHandles.insertArguments(handle, 0, this, to), FunctionDescriptor.ofVoid(takes), this.arena);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** What went wrong, or null. The result is ours, and gone after this. */
    private String error(MemorySegment result) {
        String error = this.ask("Discord_ClientResult_Successful", result) ? null : this.readFrom("Discord_ClientResult_Error", result);
        this.call("Discord_ClientResult_Drop", result);
        return error;
    }

    @SuppressWarnings("unused")
    private void onDone(Object to, MemorySegment result, MemorySegment data) {
        ((Done) to).done(this.error(result));
    }

    @SuppressWarnings("unused")
    private void onCode(Object to, MemorySegment result, MemorySegment code, MemorySegment redirect, MemorySegment data) {
        String error = this.error(result), codeText = this.take(code), redirectText = this.take(redirect);
        ((Code) to).done(error, error == null ? codeText : null, error == null ? redirectText : null);
    }

    @SuppressWarnings("unused")
    private void onTokens(Object to, MemorySegment result, MemorySegment access, MemorySegment refresh, int type, int seconds,
            MemorySegment scopes, MemorySegment data) {
        String error = this.error(result), accessText = this.take(access), refreshText = this.take(refresh);
        this.free(scopes);
        ((Tokens) to).done(error, error == null ? accessText : null, error == null ? refreshText : null);
    }

    @SuppressWarnings("unused")
    private void onLobby(Object to, MemorySegment result, long lobby, MemorySegment data) {
        ((Lobby) to).done(this.error(result), lobby);
    }

    @SuppressWarnings("unused")
    private void onStatus(Object to, int status, int error, int detail, MemorySegment data) {
        ((Status) to).changed(status, error);
    }

    @SuppressWarnings("unused")
    private void onSomeone(Object to, long user, boolean yes, MemorySegment data) {
        ((Someone) to).changed(user, yes);
    }

    @SuppressWarnings("unused")
    private void onState(Object to, long user, MemorySegment data) {
        ((Someone) to).changed(user, true);
    }

    @SuppressWarnings("unused")
    private void onPlain(Object to, MemorySegment data) {
        ((Runnable) to).run();
    }

    private static final MemorySegment NULL = MemorySegment.NULL;

    // ---- What a voice call needs

    /** Lets the SDK call back. */
    void run() {
        this.call("Discord_RunCallbacks");
    }

    void onStatus(Status status) {
        this.call("Discord_Client_SetStatusChangedCallback", this.client,
            this.back("onStatus", status, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS), NULL, NULL);
    }

    void onTokenEnds(Runnable ends) {
        this.call("Discord_Client_SetTokenExpirationCallback", this.client, this.back("onPlain", ends, ADDRESS), NULL, NULL);
    }

    /** Asks the player in Discord or the browser, then gives the tokens. */
    void link(Tokens then) {
        MemorySegment both = this.handle(), challenge = this.handle(), args = this.handle(), scopes = this.arena.allocate(TEXT);
        this.call("Discord_Client_CreateAuthorizationCodeVerifier", this.client, both);
        this.call("Discord_AuthorizationCodeVerifier_Challenge", both, challenge);
        String verifier = this.readFrom("Discord_AuthorizationCodeVerifier_Verifier", both);
        this.call("Discord_Client_GetDefaultCommunicationScopes", scopes);
        this.call("Discord_AuthorizationArgs_Init", args);
        this.call("Discord_AuthorizationArgs_SetClientId", args, this.app);
        this.call("Discord_AuthorizationArgs_SetScopes", args, new Text(scopes));
        this.free(scopes);
        this.call("Discord_AuthorizationArgs_SetCodeChallenge", args, challenge);
        Code got = (error, code, redirect) -> {
            if (error != null) {
                then.done(error, null, null);
                return;
            }
            this.call("Discord_Client_GetToken", this.client, this.app, this.text(code), this.text(verifier), this.text(redirect),
                this.tokens(then), NULL, NULL);
        };
        this.call("Discord_Client_Authorize", this.client, args, this.back("onCode", got, ADDRESS, TEXT, TEXT, ADDRESS), NULL, NULL);
        this.call("Discord_AuthorizationArgs_Drop", args);
        this.call("Discord_AuthorizationCodeChallenge_Drop", challenge);
        this.call("Discord_AuthorizationCodeVerifier_Drop", both);
    }

    private MemorySegment tokens(Tokens then) {
        return this.back("onTokens", then, ADDRESS, TEXT, TEXT, JAVA_INT, JAVA_INT, TEXT, ADDRESS);
    }

    void refresh(String token, Tokens then) {
        this.call("Discord_Client_RefreshToken", this.client, this.app, this.text(token), this.tokens(then), NULL, NULL);
    }

    void use(String access, Done then) {
        this.call("Discord_Client_UpdateToken", this.client, BEARER, this.text(access), this.back("onDone", then, ADDRESS, ADDRESS), NULL, NULL);
    }

    void connect() {
        this.call("Discord_Client_Connect", this.client);
    }

    void disconnect() {
        this.call("Discord_Client_Disconnect", this.client);
    }

    /** Goes into the room that this secret opens. The others there can read `player`. */
    void join(String secret, String player, Lobby then) {
        Properties none = new Properties(this.arena.allocate(PROPERTIES));
        MemorySegment about = this.arena.allocate(PROPERTIES), key = this.arena.allocate(TEXT), value = this.arena.allocate(TEXT);
        this.write(key, "player");
        this.write(value, player);
        about.set(JAVA_LONG, 0, 1);
        about.set(ADDRESS, 8, key);
        about.set(ADDRESS, 16, value);
        this.call("Discord_Client_CreateOrJoinLobbyWithMetadata", this.client, this.text(secret), none, new Properties(about),
            this.back("onLobby", then, ADDRESS, JAVA_LONG, ADDRESS), NULL, NULL);
    }

    void leave(long lobby, Done then) {
        this.call("Discord_Client_LeaveLobby", this.client, lobby, this.back("onDone", then, ADDRESS, ADDRESS), NULL, NULL);
    }

    /** Which Minecraft player this Discord user says to be, or null. */
    String playerOf(long lobby, long user) {
        try (Arena brief = Arena.ofConfined()) {
            MemorySegment room = brief.allocate(ADDRESS), member = brief.allocate(ADDRESS), about = brief.allocate(PROPERTIES);
            if (!this.ask("Discord_Client_GetLobbyHandle", this.client, lobby, room)) {
                return null;
            }
            String player = null;
            if (this.ask("Discord_LobbyHandle_GetLobbyMemberHandle", room, user, member)) {
                this.call("Discord_LobbyMemberHandle_Metadata", member, about);
                long count = about.get(JAVA_LONG, 0);
                for (long i = 0; i < count; i++) {
                    MemorySegment keys = about.get(ADDRESS, 8).reinterpret(count * 16), values = about.get(ADDRESS, 16).reinterpret(count * 16);
                    if (read(keys.asSlice(i * 16, 16)).equals("player")) {
                        player = read(values.asSlice(i * 16, 16));
                    }
                }
                this.call("Discord_FreeProperties", new Properties(about));
                this.call("Discord_LobbyMemberHandle_Drop", member);
            }
            this.call("Discord_LobbyHandle_Drop", room);
            return player;
        }
    }

    void muteSelf(boolean mute) {
        this.call("Discord_Client_SetSelfMuteAll", this.client, mute);
    }

    void deafenSelf(boolean deaf) {
        this.call("Discord_Client_SetSelfDeafAll", this.client, deaf);
    }

    /** Starts the call in a room, or null when Discord does not want to. */
    Call start(long lobby) {
        MemorySegment call = this.arena.allocate(CALL);
        return this.ask("Discord_Client_StartCall", this.client, lobby, call) ? new Call(call, lobby) : null;
    }

    final class Call {
        private final MemorySegment call;
        final long lobby;

        private Call(MemorySegment call, long lobby) {
            this.call = call;
            this.lobby = lobby;
        }

        void on(Status status, Someone joined, Someone speaks, Someone state) {
            Sdk.this.call("Discord_Call_SetStatusChangedCallback", this.call,
                Sdk.this.back("onStatus", status, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS), NULL, NULL);
            Sdk.this.call("Discord_Call_SetParticipantChangedCallback", this.call,
                Sdk.this.back("onSomeone", joined, JAVA_LONG, JAVA_BOOLEAN, ADDRESS), NULL, NULL);
            Sdk.this.call("Discord_Call_SetSpeakingStatusChangedCallback", this.call,
                Sdk.this.back("onSomeone", speaks, JAVA_LONG, JAVA_BOOLEAN, ADDRESS), NULL, NULL);
            Sdk.this.call("Discord_Call_SetOnVoiceStateChangedCallback", this.call,
                Sdk.this.back("onState", state, JAVA_LONG, ADDRESS), NULL, NULL);
        }

        long[] users() {
            try (Arena brief = Arena.ofConfined()) {
                MemorySegment span = brief.allocate(TEXT);
                Sdk.this.call("Discord_Call_GetParticipants", this.call, span);
                long count = span.get(JAVA_LONG, 8);
                long[] users = count == 0 ? new long[0] : span.get(ADDRESS, 0).reinterpret(count * 8).toArray(JAVA_LONG);
                Sdk.this.free(span);
                return users;
            }
        }

        boolean muted(long user) {
            try (Arena brief = Arena.ofConfined()) {
                MemorySegment state = brief.allocate(ADDRESS);
                if (!Sdk.this.ask("Discord_Call_GetVoiceStateHandle", this.call, user, state)) {
                    return false;
                }
                boolean muted = Sdk.this.ask("Discord_VoiceStateHandle_SelfMute", state)
                    || Sdk.this.ask("Discord_VoiceStateHandle_SelfDeaf", state);
                Sdk.this.call("Discord_VoiceStateHandle_Drop", state);
                return muted;
            }
        }

        void end(Runnable then) {
            Sdk.this.call("Discord_Client_EndCall", Sdk.this.client, this.lobby, Sdk.this.back("onPlain", then, ADDRESS), NULL, NULL);
        }
    }
}
