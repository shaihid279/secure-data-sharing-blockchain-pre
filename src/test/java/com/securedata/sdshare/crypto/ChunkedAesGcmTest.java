package com.securedata.sdshare.crypto;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ChunkedAesGcmTest {

    private static final int CHUNK = ChunkedAesGcm.CHUNK_SIZE;
    private final byte[] key = new byte[32];
    private final byte[] context = "file-1.enc".getBytes(StandardCharsets.UTF_8);
    private final Random random = new Random(42);

    ChunkedAesGcmTest() {
        key[0] = 7;
    }

    private byte[] encryptToFile(Path file, int size) throws IOException {
        byte[] plain = new byte[size];
        random.nextBytes(plain);
        try (OutputStream out = Files.newOutputStream(file)) {
            assertEquals(size, ChunkedAesGcm.encrypt(key, context, new ByteArrayInputStream(plain), out));
        }
        return plain;
    }

    private byte[] decrypt(Path file, long start, long end) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ChunkedAesGcm.decryptRange(file, key, context, start, end, out);
        return out.toByteArray();
    }

    @Test
    void roundTripAtEveryChunkBoundary(@TempDir Path dir) throws IOException {
        for (int size : new int[]{1, 100, CHUNK - 1, CHUNK, CHUNK + 1, 2 * CHUNK + 777}) {
            Path file = dir.resolve("f" + size + ".enc");
            byte[] plain = encryptToFile(file, size);
            assertEquals(size, ChunkedAesGcm.plainLength(Files.size(file)));
            assertArrayEquals(plain, decrypt(file, 0, size - 1));
        }
    }

    @Test
    void decryptsAnyByteRange(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("range.enc");
        int size = 3 * CHUNK + 1234;
        byte[] plain = encryptToFile(file, size);
        for (int i = 0; i < 20; i++) {
            int start = random.nextInt(size);
            int end = start + random.nextInt(Math.min(size - start, 2 * CHUNK));
            assertArrayEquals(Arrays.copyOfRange(plain, start, end + 1), decrypt(file, start, end));
        }
    }

    @Test
    void detectsTamperingWrongKeyAndWrongContext(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("t.enc");
        encryptToFile(file, 5000);

        byte[] wrongKey = key.clone();
        wrongKey[1] = 9;
        assertThrows(CryptoException.class,
                () -> ChunkedAesGcm.decryptRange(file, wrongKey, context, 0, 10, new ByteArrayOutputStream()));
        assertThrows(CryptoException.class, () -> ChunkedAesGcm.decryptRange(file,
                key, "other.enc".getBytes(StandardCharsets.UTF_8), 0, 10, new ByteArrayOutputStream()));

        byte[] raw = Files.readAllBytes(file);
        raw[raw.length / 2] ^= 1;
        Files.write(file, raw);
        assertThrows(CryptoException.class, () -> decrypt(file, 0, 4999));
    }

    @Test
    void detectsTruncationAndSwappedChunks(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("c.enc");
        encryptToFile(file, 2 * CHUNK + 50);
        byte[] raw = Files.readAllBytes(file);
        int record = CHUNK + 16;

        Files.write(file, Arrays.copyOf(raw, 16 + 2 * record));
        assertThrows(CryptoException.class, () -> decrypt(file, 0, 2 * CHUNK - 1));

        byte[] swapped = raw.clone();
        System.arraycopy(raw, 16 + record, swapped, 16, record);
        System.arraycopy(raw, 16, swapped, 16 + record, record);
        Files.write(file, swapped);
        assertThrows(CryptoException.class, () -> decrypt(file, 0, 2 * CHUNK + 49));
    }
}