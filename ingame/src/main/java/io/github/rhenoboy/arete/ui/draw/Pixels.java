package io.github.rhenoboy.arete.ui.draw;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/** A picture in memory, one ARGB number for each pixel. */
public record Pixels(int width, int height, int[] argb) {
    public Pixels(int width, int height) {
        this(width, height, new int[width * height]);
    }

    /** Reads a file of the mod itself. Works before Minecraft has loaded its resource packs. */
    public static Pixels ofMod(String path) {
        try {
            return decode(bytesOfMod(path));
        } catch (IOException e) {
            throw new IllegalStateException("Arete UI misses " + path, e);
        }
    }

    public static byte[] bytesOfMod(String path) throws IOException {
        try (InputStream in = Pixels.class.getResourceAsStream("/assets/arete/" + path)) {
            if (in == null) {
                throw new IOException("not in the jar");
            }
            return in.readAllBytes();
        }
    }

    /** Reads a PNG or JPEG. */
    public static Pixels decode(byte[] file) throws IOException {
        ByteBuffer in = MemoryUtil.memAlloc(file.length).put(file).flip();
        ByteBuffer out = null;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var w = stack.mallocInt(1);
            var h = stack.mallocInt(1);
            out = STBImage.stbi_load_from_memory(in, w, h, stack.mallocInt(1), 4);
            if (out == null) {
                throw new IOException("not a picture: " + STBImage.stbi_failure_reason());
            }
            Pixels pixels = new Pixels(w.get(0), h.get(0));
            for (int i = 0; i < pixels.argb.length; i++) {
                int r = out.get(i * 4) & 255, g = out.get(i * 4 + 1) & 255, b = out.get(i * 4 + 2) & 255;
                pixels.argb[i] = (out.get(i * 4 + 3) & 255) << 24 | r << 16 | g << 8 | b;
            }
            return pixels;
        } finally {
            MemoryUtil.memFree(in);
            if (out != null) {
                STBImage.stbi_image_free(out);
            }
        }
    }

    /** The same picture in another size. Every new pixel is the average of what it covers. */
    public Pixels scaled(int w, int h) {
        Pixels out = new Pixels(w, h);
        for (int y = 0; y < h; y++) {
            double top = (double) y * this.height / h, bottom = (double) (y + 1) * this.height / h;
            for (int x = 0; x < w; x++) {
                double left = (double) x * this.width / w, right = (double) (x + 1) * this.width / w;
                double a = 0, r = 0, g = 0, b = 0, all = 0;
                for (int sy = (int) top; sy < Math.min(Math.ceil(bottom), this.height); sy++) {
                    double part = Math.min(bottom, sy + 1) - Math.max(top, sy);
                    for (int sx = (int) left; sx < Math.min(Math.ceil(right), this.width); sx++) {
                        double weight = part * (Math.min(right, sx + 1) - Math.max(left, sx));
                        int color = this.argb[sy * this.width + sx];
                        double alpha = (color >>> 24) * weight;
                        a += alpha;
                        r += (color >> 16 & 255) * alpha;
                        g += (color >> 8 & 255) * alpha;
                        b += (color & 255) * alpha;
                        all += weight;
                    }
                }
                if (a > 0) {
                    out.argb[y * w + x] = (int) Math.round(a / all) << 24 | (int) Math.round(r / a) << 16
                        | (int) Math.round(g / a) << 8 | (int) Math.round(b / a);
                }
            }
        }
        return out;
    }

    /** Cuts the picture into a round one. */
    public Pixels round() {
        Pixels out = new Pixels(this.width, this.height);
        float r = this.width / 2f;
        for (int i = 0; i < this.argb.length; i++) {
            int color = this.argb[i];
            float alpha = (color >>> 24) * covered(i % this.width, i / this.width, r);
            out.argb[i] = color & 0xFFFFFF | Math.round(alpha) << 24;
        }
        return out;
    }

    /** A part of the picture. */
    public Pixels cut(int x, int y, int w, int h) {
        Pixels out = new Pixels(w, h);
        for (int row = 0; row < h; row++) {
            System.arraycopy(this.argb, (y + row) * this.width + x, out.argb, row * w, w);
        }
        return out;
    }

    /** The same picture with round corners. */
    public Pixels rounded(float r) {
        Pixels out = new Pixels(this.width, this.height);
        for (int i = 0; i < this.argb.length; i++) {
            float x = i % this.width + 0.5f, y = i / this.width + 0.5f;
            float outX = Math.max(0, r - Math.min(x, this.width - x)), outY = Math.max(0, r - Math.min(y, this.height - y));
            float in = Math.clamp(r + 0.5f - (float) Math.hypot(outX, outY), 0, 1);
            out.argb[i] = this.argb[i] & 0xFFFFFF | Math.round((this.argb[i] >>> 24) * in) << 24;
        }
        return out;
    }

    /** The color of the picture. Bright colors count for more than grey. */
    public int mainColor() {
        double r = 0, g = 0, b = 0, all = 0;
        for (int color : this.argb) {
            int cr = color >> 16 & 255, cg = color >> 8 & 255, cb = color & 255;
            double weight = (color >>> 24) / 255.0 * (Math.max(cr, Math.max(cg, cb)) - Math.min(cr, Math.min(cg, cb)) + 4);
            r += cr * weight;
            g += cg * weight;
            b += cb * weight;
            all += weight;
        }
        return all == 0 ? 0xFF808080
            : 0xFF000000 | (int) Math.round(r / all) << 16 | (int) Math.round(g / all) << 8 | (int) Math.round(b / all);
    }

    /** How much of a pixel lies in the circle with radius r that touches the top left corner. */
    static float covered(int x, int y, float r) {
        return Math.clamp(r + 0.5f - (float) Math.hypot(x + 0.5f - r, y + 0.5f - r), 0, 1);
    }
}
