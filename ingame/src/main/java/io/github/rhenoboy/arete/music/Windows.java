package io.github.rhenoboy.arete.music;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_CHAR;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.util.UUID;

/**
 * Asks Windows which song is playing, the same place that the volume pop-up of Windows gets it from
 * (`Windows.Media.Control`). Spotify, browsers and most other players tell it there, so nobody has to sign in.
 *
 * <p>Windows gives objects with a list of functions. The numbers here are the place of a function in that list: every list
 * starts with six functions that all objects have. They come from Microsoft's own `windows` package for Rust.
 */
final class Windows implements AutoCloseable {
    private static final UUID MANAGER = UUID.fromString("2050c4ee-11a0-57de-aed7-c97c70338245");
    private static final UUID ASYNC_INFO = UUID.fromString("00000036-0000-0000-c000-000000000046");
    private static final UUID STREAM = UUID.fromString("0000000c-0000-0000-c000-000000000046");
    private static final int QUERY = 0, RELEASE = 2;
    private static final int ASYNC_STATUS = 7, ASYNC_RESULT = 8;
    private static final int STREAM_READ = 3;
    private static final int PLAYING = 4;
    /** Windows counts in tenths of a microsecond, from the year 1601. */
    private static final long TICKS = 10_000, YEAR_1970 = 11_644_473_600_000L;
    private static final int BIGGEST_COVER = 8 << 20;
    private static final long PATIENCE = 3_000;

    static final int NEXT = 16, PREVIOUS = 17, PLAY_OR_PAUSE = 20;

    record Song(String title, String artist, String album) {
    }

    /** Times in milliseconds. A length of 0 means that the player does not tell. */
    record State(boolean playing, long position, long length, boolean next, boolean previous) {
    }

    /** Windows said no. */
    static final class Refused extends Exception {
        Refused(String what, int code) {
            super(what + " " + Integer.toHexString(code));
        }
    }

    private final Linker linker = Linker.nativeLinker();
    private final Arena arena = Arena.ofConfined();
    private final MethodHandle one = this.function(FunctionDescriptor.of(JAVA_INT, ADDRESS));
    private final MethodHandle two = this.function(FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
    private final MethodHandle three = this.function(FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS));
    private final MethodHandle read = this.function(FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS));
    private final MethodHandle createString;
    private final MethodHandle deleteString;
    private final MethodHandle stringText;
    private final MethodHandle streamOver;
    private final MemorySegment asyncInfo = this.id(ASYNC_INFO);
    private final MemorySegment streamId = this.id(STREAM);
    /** Where Windows puts an answer. */
    private final MemorySegment answer = this.arena.allocate(8, 8);
    private final MemorySegment manager;

    Windows() throws Refused {
        SymbolLookup base = SymbolLookup.libraryLookup("combase.dll", this.arena);
        this.createString = this.function(base, "WindowsCreateString", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS));
        this.deleteString = this.function(base, "WindowsDeleteString", FunctionDescriptor.of(JAVA_INT, ADDRESS));
        this.stringText = this.function(base, "WindowsGetStringRawBuffer", FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS));
        this.streamOver = this.function(SymbolLookup.libraryLookup("shcore.dll", this.arena), "CreateStreamOverRandomAccessStream",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS));
        MethodHandle initialize = this.function(base, "RoInitialize", FunctionDescriptor.of(JAVA_INT, JAVA_INT));
        MethodHandle factory = this.function(base, "RoGetActivationFactory", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS));
        try {
            check("start", (int) initialize.invokeExact(1));
            String name = "Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager";
            MemorySegment letters = this.arena.allocate(JAVA_CHAR, name.length() + 1L);
            MemorySegment.copy(name.toCharArray(), 0, letters, JAVA_CHAR, 0, name.length());
            check("name", (int) this.createString.invokeExact(letters, name.length(), this.answer));
            MemorySegment text = this.answer.get(ADDRESS, 0);
            check("manager", (int) factory.invokeExact(text, this.id(MANAGER), this.answer));
            MemorySegment makers = this.answer.get(ADDRESS, 0);
            int ignored = (int) this.deleteString.invokeExact(text);
            this.manager = this.later("manager", this.object(makers, 6));
            this.release(makers);
        } catch (Throwable e) {
            throw problem(e);
        }
    }

    private MethodHandle function(FunctionDescriptor shape) {
        return this.linker.downcallHandle(shape);
    }

    private MethodHandle function(SymbolLookup library, String name, FunctionDescriptor shape) {
        return this.linker.downcallHandle(library.findOrThrow(name), shape);
    }

    private static Refused problem(Throwable e) {
        return switch (e) {
            case Refused refused -> refused;
            case RuntimeException wrong -> throw wrong;
            case Error wrong -> throw wrong;
            default -> throw new IllegalStateException(e);
        };
    }

    private static void check(String what, int code) throws Refused {
        if (code < 0) {
            throw new Refused(what, code);
        }
    }

    /** The way Windows writes such a number: the first three parts are the other way around. */
    private MemorySegment id(UUID id) {
        MemorySegment out = this.arena.allocate(16, 8);
        long high = id.getMostSignificantBits();
        out.set(JAVA_INT, 0, (int) (high >>> 32));
        out.set(JAVA_SHORT, 4, (short) (high >>> 16));
        out.set(JAVA_SHORT, 6, (short) high);
        for (int i = 0; i < 8; i++) {
            out.set(JAVA_BYTE, 8 + i, (byte) (id.getLeastSignificantBits() >>> 56 - 8 * i));
        }
        return out;
    }

    private static MemorySegment method(MemorySegment object, int number) {
        MemorySegment list = object.reinterpret(8).get(ADDRESS, 0).reinterpret(8L * (number + 1));
        return list.getAtIndex(ADDRESS, number);
    }

    private static boolean nothing(MemorySegment object) {
        return object == null || object.address() == 0;
    }

    private void release(MemorySegment object) {
        if (!nothing(object)) {
            try {
                int ignored = (int) this.one.invokeExact(method(object, RELEASE), object);
            } catch (Throwable e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /** Calls a function that puts its answer in {@link #answer}. */
    private void ask(MemorySegment object, int number) throws Refused {
        this.answer.set(JAVA_LONG, 0, 0);
        try {
            check("function " + number, (int) this.two.invokeExact(method(object, number), object, this.answer));
        } catch (Throwable e) {
            throw problem(e);
        }
    }

    private MemorySegment object(MemorySegment object, int number) throws Refused {
        this.ask(object, number);
        return this.answer.get(ADDRESS, 0);
    }

    private long number(MemorySegment object, int number) throws Refused {
        this.ask(object, number);
        return this.answer.get(JAVA_LONG, 0);
    }

    private boolean yes(MemorySegment object, int number) throws Refused {
        this.ask(object, number);
        return this.answer.get(JAVA_BYTE, 0) != 0;
    }

    private String text(MemorySegment object, int number) throws Refused {
        MemorySegment string = this.object(object, number);
        if (nothing(string)) {
            return "";
        }
        try {
            MemorySegment letters = (MemorySegment) this.stringText.invokeExact(string, this.answer);
            int length = this.answer.get(JAVA_INT, 0);
            String text = new String(letters.reinterpret(2L * length).toArray(JAVA_CHAR));
            int ignored = (int) this.deleteString.invokeExact(string);
            return text;
        } catch (Throwable e) {
            throw problem(e);
        }
    }

    /** Waits for an answer that comes later, and lets go of the promise. */
    private MemorySegment later(String what, MemorySegment promise) throws Refused {
        MemorySegment info = MemorySegment.NULL;
        try {
            check(what, (int) this.three.invokeExact(method(promise, QUERY), promise, this.asyncInfo, this.answer));
            info = this.answer.get(ADDRESS, 0);
            for (long end = System.currentTimeMillis() + PATIENCE;;) {
                int status = (int) this.number(info, ASYNC_STATUS);
                if (status == 1) {
                    return this.object(promise, ASYNC_RESULT);
                }
                if (status != 0 || System.currentTimeMillis() > end) {
                    throw new Refused(what + " does not come", status);
                }
                Thread.sleep(5);
            }
        } catch (Throwable e) {
            throw problem(e);
        } finally {
            this.release(info);
            this.release(promise);
        }
    }

    /** What Windows itself shows: the player that was used last. Null when there is none. Must go to {@link #leave}. */
    MemorySegment player() throws Refused {
        MemorySegment session = this.object(this.manager, 6);
        return nothing(session) ? null : session;
    }

    void leave(MemorySegment player) {
        this.release(player);
    }

    /** Must go to {@link #leave}, like the player. */
    MemorySegment details(MemorySegment player) throws Refused {
        return this.later("song", this.object(player, 7));
    }

    Song song(MemorySegment details) throws Refused {
        String artist = this.text(details, 9);
        return new Song(this.text(details, 6), artist.isEmpty() ? this.text(details, 8) : artist, this.text(details, 10));
    }

    State state(MemorySegment player) throws Refused {
        MemorySegment info = MemorySegment.NULL, controls = MemorySegment.NULL, times = MemorySegment.NULL;
        try {
            info = this.object(player, 9);
            boolean playing = (int) this.number(info, 7) == PLAYING;
            controls = this.object(info, 6);
            boolean next = this.yes(controls, 12), previous = this.yes(controls, 13);
            times = this.object(player, 8);
            long start = this.number(times, 6), end = this.number(times, 7), position = this.number(times, 10);
            long told = this.number(times, 11) / TICKS - YEAR_1970;
            long length = Math.max(0, end - start) / TICKS, at = (position - start) / TICKS;
            // Players only tell now and then where they are
            if (playing && told > 0) {
                at += Math.max(0, System.currentTimeMillis() - told);
            }
            return new State(playing, Math.clamp(at, 0, length), length, next, previous);
        } finally {
            this.release(times);
            this.release(controls);
            this.release(info);
        }
    }

    /** The picture of the song as a file, or null. */
    byte[] cover(MemorySegment details) throws Refused {
        MemorySegment reference = this.object(details, 15);
        if (nothing(reference)) {
            return null;
        }
        MemorySegment source = MemorySegment.NULL, stream = MemorySegment.NULL;
        try (Arena own = Arena.ofConfined()) {
            source = this.later("cover", this.object(reference, 6));
            if (nothing(source)) {
                return null;
            }
            check("cover", (int) this.streamOver.invokeExact(source, this.streamId, this.answer));
            stream = this.answer.get(ADDRESS, 0);
            var out = new java.io.ByteArrayOutputStream();
            MemorySegment part = own.allocate(1 << 16);
            MethodHandle reader = this.read.bindTo(method(stream, STREAM_READ));
            while (out.size() < BIGGEST_COVER) {
                this.answer.set(JAVA_LONG, 0, 0);
                check("cover", (int) reader.invokeExact(stream, part, (int) part.byteSize(), this.answer));
                int got = this.answer.get(JAVA_INT, 0);
                if (got <= 0) {
                    return out.toByteArray();
                }
                out.writeBytes(part.asSlice(0, got).toArray(JAVA_BYTE));
            }
            return null;
        } catch (Throwable e) {
            throw problem(e);
        } finally {
            this.release(stream);
            this.release(source);
            this.release(reference);
        }
    }

    /** {@link #NEXT}, {@link #PREVIOUS} or {@link #PLAY_OR_PAUSE}. The player answers when it wants, that is not waited for. */
    void press(MemorySegment player, int button) throws Refused {
        this.release(this.object(player, button));
    }

    @Override
    public void close() {
        this.release(this.manager);
        this.arena.close();
    }
}
