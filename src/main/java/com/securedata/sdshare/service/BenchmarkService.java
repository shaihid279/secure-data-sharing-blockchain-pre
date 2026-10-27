package com.securedata.sdshare.service;

import com.securedata.sdshare.crypto.AesGcm;
import com.securedata.sdshare.crypto.PreCrypto;
import org.springframework.stereotype.Service;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Measures the real cost of the cryptography used by SecureShare. Results are shown on the admin benchmark page. */
@Service
public class BenchmarkService {

    public record SizeResult(int megabytes, double encryptMs, double decryptMs) {
    }

    public record OperationResult(String name, double millis) {
    }

    public record MiningResult(int difficulty, double millis, long attempts) {
    }

    public record Report(List<SizeResult> sizes, List<OperationResult> operations, List<MiningResult> mining,
                         long totalMillis) {

        public String sizeLabels() {
            return String.join("|", sizes.stream().map(s -> s.megabytes() + " MB").toList());
        }

        public String sizeValues() {
            return sizes.stream().map(s -> fmt(s.encryptMs())).collect(java.util.stream.Collectors.joining(","))
                    + ";" + sizes.stream().map(s -> fmt(s.decryptMs())).collect(java.util.stream.Collectors.joining(","));
        }

        public String operationLabels() {
            return String.join("|", operations.stream().map(OperationResult::name).toList());
        }

        public String operationValues() {
            return operations.stream().map(o -> fmt(o.millis())).collect(java.util.stream.Collectors.joining(","));
        }

        public String miningLabels() {
            return String.join("|", mining.stream().map(m -> "Difficulty " + m.difficulty()).toList());
        }

        public String miningValues() {
            return mining.stream().map(m -> fmt(m.millis())).collect(java.util.stream.Collectors.joining(","));
        }

        private static String fmt(double value) {
            return String.format(java.util.Locale.ENGLISH, "%.2f", value);
        }
    }

    public Report run() {
        return run(new int[]{1, 5, 10, 25}, 5);
    }

    public Report run(int[] sizesInMb, int maxDifficulty) {
        long started = System.nanoTime();

        PreCrypto.PreKeyPair owner = PreCrypto.generateKeyPair();
        PreCrypto.PreKeyPair recipient = PreCrypto.generateKeyPair();
        PreCrypto.Encapsulation enc = PreCrypto.encapsulate(owner.publicKey());
        PreCrypto.ReKey reKey = PreCrypto.generateReKey(owner.secret(), recipient.publicKey(), "bench@example.com");
        BigInteger reEncrypted = PreCrypto.reEncrypt(enc.capsule(), reKey.reKey());

        List<OperationResult> operations = new ArrayList<>();
        operations.add(new OperationResult("Key pair generation", average(5, PreCrypto::generateKeyPair)));
        operations.add(new OperationResult("File key encapsulation",
                average(5, () -> PreCrypto.encapsulate(owner.publicKey()))));
        operations.add(new OperationResult("Re-encryption key generation",
                average(5, () -> PreCrypto.generateReKey(owner.secret(), recipient.publicKey(), "bench@example.com"))));
        operations.add(new OperationResult("Proxy re-encryption",
                average(5, () -> PreCrypto.reEncrypt(enc.capsule(), reKey.reKey()))));
        operations.add(new OperationResult("Recipient key recovery", average(5, () -> PreCrypto.decapsulateRecipient(
                reEncrypted, reKey.token(), recipient.secret(), recipient.publicKey(), "bench@example.com"))));

        byte[] aad = "benchmark".getBytes(StandardCharsets.UTF_8);
        AesGcm.encrypt(enc.key(), new byte[1024], aad); // warm-up so the first size is not penalised
        List<SizeResult> sizes = new ArrayList<>();
        Random random = new Random(42);
        for (int mb : sizesInMb) {
            byte[] data = new byte[mb * 1024 * 1024];
            random.nextBytes(data);
            long t0 = System.nanoTime();
            byte[] cipher = AesGcm.encrypt(enc.key(), data, aad);
            long t1 = System.nanoTime();
            AesGcm.decrypt(enc.key(), cipher, aad);
            long t2 = System.nanoTime();
            sizes.add(new SizeResult(mb, (t1 - t0) / 1e6, (t2 - t1) / 1e6));
        }

        List<MiningResult> mining = new ArrayList<>();
        for (int difficulty = 1; difficulty <= maxDifficulty; difficulty++) {
            mining.add(mine(difficulty));
        }
        return new Report(sizes, operations, mining, (System.nanoTime() - started) / 1_000_000);
    }

    private static double average(int runs, Runnable action) {
        long total = 0;
        for (int i = 0; i < runs; i++) {
            long t0 = System.nanoTime();
            action.run();
            total += System.nanoTime() - t0;
        }
        return total / (double) runs / 1e6;
    }

    private static MiningResult mine(int difficulty) {
        String prefix = "0".repeat(difficulty);
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            long t0 = System.nanoTime();
            long nonce = 0;
            while (true) {
                byte[] hash = sha.digest(("benchmark-block|" + difficulty + "|" + nonce).getBytes(StandardCharsets.UTF_8));
                if (java.util.HexFormat.of().formatHex(hash).startsWith(prefix)) {
                    return new MiningResult(difficulty, (System.nanoTime() - t0) / 1e6, nonce + 1);
                }
                nonce++;
            }
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}