package com.securedata.sdshare.crypto;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * Streaming AES-256-GCM for large files such as videos.
 *
 * File layout:  "SDS1" | 12-byte base IV | record 0 | record 1 | ... | last record
 * Every record is the AES-GCM encryption of up to 1 MiB of plaintext plus a 16-byte tag.
 *
 * - The IV of chunk i is the base IV XOR the chunk number, so no IV is ever reused with the same key.
 * - The authenticated data of every chunk contains the file context, the chunk number and a "last chunk"
 *   flag, so chunks cannot be reordered, swapped between files or cut off at the end without detection.
 * - Fixed record sizes allow decrypting any byte range without reading the whole file (video seeking).
 */
public final class ChunkedAesGcm {

    public static final int CHUNK_SIZE = 1024 * 1024;

    private static final byte[] MAGIC = {'S', 'D', 'S', '1'};
    private static final int IV_LENGTH = 12;
    private static final int HEADER_LENGTH = MAGIC.length + IV_LENGTH;
    private static final int TAG_LENGTH = 16;
    private static final int RECORD_SIZE = CHUNK_SIZE + TAG_LENGTH;
    private static final SecureRandom RANDOM = new SecureRandom();

    private ChunkedAesGcm() {
    }

    /** Encrypts the whole input stream and returns the number of plaintext bytes processed. */
    public static long encrypt(byte[] key, byte[] context, InputStream in, OutputStream out) throws IOException {
        byte[] baseIv = new byte[IV_LENGTH];
        RANDOM.nextBytes(baseIv);
        out.write(MAGIC);
        out.write(baseIv);

        long total = 0;
        long index = 0;
        byte[] current = in.readNBytes(CHUNK_SIZE);
        while (true) {
            byte[] next = current.length < CHUNK_SIZE ? new byte[0] : in.readNBytes(CHUNK_SIZE);
            boolean last = next.length == 0;
            out.write(crypt(Cipher.ENCRYPT_MODE, key, baseIv, context, index, last, current, current.length));
            total += current.length;
            index++;
            if (last) {
                break;
            }
            current = next;
        }
        out.flush();
        return total;
    }

    /** The plaintext size of an encrypted file, calculated from its length on disk. */
    public static long plainLength(long fileLength) {
        long body = fileLength - HEADER_LENGTH;
        if (body < TAG_LENGTH) {
            throw new CryptoException("The encrypted file is too short");
        }
        long chunks = (body + RECORD_SIZE - 1) / RECORD_SIZE;
        return body - chunks * TAG_LENGTH;
    }

    /** Decrypts the plaintext bytes start..endInclusive and writes them to out. Only the needed chunks are read. */
    public static void decryptRange(Path file, byte[] key, byte[] context, long start, long endInclusive,
                                    OutputStream out) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "r")) {
            long fileLength = raf.length();
            long plainLength = plainLength(fileLength);
            if (start < 0 || endInclusive < start || endInclusive >= plainLength) {
                throw new IllegalArgumentException("Requested range is outside the file");
            }
            byte[] header = new byte[HEADER_LENGTH];
            raf.readFully(header);
            if (!Arrays.equals(Arrays.copyOfRange(header, 0, MAGIC.length), MAGIC)) {
                throw new CryptoException("This is not a SecureShare encrypted file");
            }
            byte[] baseIv = Arrays.copyOfRange(header, MAGIC.length, HEADER_LENGTH);
            long chunks = (fileLength - HEADER_LENGTH + RECORD_SIZE - 1) / RECORD_SIZE;
            long first = start / CHUNK_SIZE;
            long lastNeeded = endInclusive / CHUNK_SIZE;

            for (long i = first; i <= lastNeeded; i++) {
                long offset = HEADER_LENGTH + i * RECORD_SIZE;
                byte[] record = new byte[(int) Math.min(RECORD_SIZE, fileLength - offset)];
                raf.seek(offset);
                raf.readFully(record);
                byte[] plain = crypt(Cipher.DECRYPT_MODE, key, baseIv, context, i, i == chunks - 1, record, record.length);
                int from = (int) (i == first ? start - i * CHUNK_SIZE : 0);
                int to = (int) (i == lastNeeded ? endInclusive - i * CHUNK_SIZE + 1 : plain.length);
                out.write(plain, from, to - from);
            }
        }
    }

    private static byte[] crypt(int mode, byte[] key, byte[] baseIv, byte[] context, long index, boolean last,
                                byte[] data, int length) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_LENGTH * 8, chunkIv(baseIv, index)));
            cipher.updateAAD(aad(context, index, last));
            return cipher.doFinal(data, 0, length);
        } catch (GeneralSecurityException e) {
            throw new CryptoException(mode == Cipher.ENCRYPT_MODE
                    ? "Encryption failed" : "Decryption failed: wrong key or tampered data", e);
        }
    }

    private static byte[] chunkIv(byte[] baseIv, long index) {
        byte[] iv = baseIv.clone();
        for (int i = 0; i < 8; i++) {
            iv[IV_LENGTH - 1 - i] ^= (byte) (index >>> (8 * i));
        }
        return iv;
    }

    private static byte[] aad(byte[] context, long index, boolean last) {
        byte[] aad = new byte[context.length + 9];
        System.arraycopy(context, 0, aad, 0, context.length);
        for (int i = 0; i < 8; i++) {
            aad[context.length + i] = (byte) (index >>> (56 - 8 * i));
        }
        aad[aad.length - 1] = (byte) (last ? 1 : 0);
        return aad;
    }
}