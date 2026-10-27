package com.securedata.sdshare.service;

import com.securedata.sdshare.crypto.HashUtil;
import com.securedata.sdshare.model.Block;
import com.securedata.sdshare.model.ChainTransaction;
import com.securedata.sdshare.model.TxType;
import com.securedata.sdshare.repository.BlockRepository;
import com.securedata.sdshare.repository.ChainTransactionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * A permissioned, proof-of-work blockchain stored in MySQL.
 * Every security-relevant event becomes a transaction that is mined into its own block.
 * Each block stores the SHA-256 hash of its header, the previous block hash and the Merkle root of
 * its transactions, so any change to history is detected by {@link #verifyChain()}.
 * Access permissions are derived from the ledger: the latest GRANTED / REVOKED transaction wins.
 */
@Service
public class BlockchainService {

    private static final Pattern CIPHER_HASH = Pattern.compile("sha256=([0-9a-f]{64})");

    public record ChainStatus(boolean valid, long blocks, String message, Long brokenBlock) {
    }

    public record BlockView(Block block, List<ChainTransaction> transactions) {
    }

    private final BlockRepository blocks;
    private final ChainTransactionRepository txs;
    private final TransactionTemplate txTemplate;
    private final int difficulty;
    private final ReentrantLock lock = new ReentrantLock();

    public BlockchainService(BlockRepository blocks, ChainTransactionRepository txs,
                             PlatformTransactionManager transactionManager,
                             @Value("${app.blockchain.difficulty:3}") int difficulty) {
        this.blocks = blocks;
        this.txs = txs;
        this.difficulty = difficulty;
        this.txTemplate = new TransactionTemplate(transactionManager);
        // Each mined block is committed immediately, independent of any surrounding business transaction.
        this.txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public void ensureGenesis() {
        lock.lock();
        try {
            txTemplate.executeWithoutResult(status -> {
                if (blocks.count() == 0) {
                    mine(0, "0", List.of());
                }
            });
        } finally {
            lock.unlock();
        }
    }

    /** Creates a transaction, mines it into a new block and returns it. */
    public ChainTransaction record(TxType type, Long fileId, Long actorId, String actorEmail,
                                   String targetEmail, String details) {
        ChainTransaction tx = new ChainTransaction();
        tx.setTxId(UUID.randomUUID().toString());
        tx.setType(type);
        tx.setFileId(fileId);
        tx.setActorId(actorId);
        tx.setActorEmail(actorEmail == null ? null : actorEmail.toLowerCase());
        tx.setTargetEmail(targetEmail == null ? null : targetEmail.toLowerCase());
        tx.setDetails(details != null && details.length() > 480 ? details.substring(0, 480) : details);
        tx.setTimestampMillis(System.currentTimeMillis());

        lock.lock();
        try {
            txTemplate.executeWithoutResult(status -> {
                Block last = blocks.findTopByOrderByBlockIndexDesc()
                        .orElseThrow(() -> new IllegalStateException("Genesis block is missing"));
                mine(last.getBlockIndex() + 1, last.getHash(), List.of(tx));
            });
        } finally {
            lock.unlock();
        }
        return tx;
    }

    private Block mine(long index, String previousHash, List<ChainTransaction> list) {
        Block block = new Block();
        block.setBlockIndex(index);
        block.setTimestampMillis(System.currentTimeMillis());
        block.setPreviousHash(previousHash);
        block.setMerkleRoot(merkleRoot(list));
        block.setDifficulty(difficulty);

        String prefix = "0".repeat(difficulty);
        long nonce = 0;
        String hash;
        do {
            hash = computeHash(block, nonce);
            nonce++;
        } while (!hash.startsWith(prefix));
        block.setNonce(nonce - 1);
        block.setHash(hash);

        Block saved = blocks.save(block);
        for (ChainTransaction tx : list) {
            tx.setBlock(saved);
            txs.save(tx);
        }
        return saved;
    }

    /** True only if the newest ledger entry for this file and user is a GRANT inside an untampered block. */
    public boolean hasActiveAccess(Long fileId, String userEmail) {
        return txs.findFirstByFileIdAndTargetEmailAndTypeInOrderByIdDesc(
                        fileId, userEmail.toLowerCase(), List.of(TxType.ACCESS_GRANTED, TxType.ACCESS_REVOKED))
                .filter(tx -> tx.getType() == TxType.ACCESS_GRANTED)
                .map(tx -> verifyBlock(tx.getBlock(), txs.findByBlockOrderByIdAsc(tx.getBlock())))
                .orElse(false);
    }

    /** The ciphertext hash that was recorded on the blockchain when the file was uploaded. */
    public String recordedCipherHash(Long fileId) {
        return txs.findFirstByFileIdAndTypeOrderByIdAsc(fileId, TxType.FILE_UPLOADED)
                .filter(tx -> verifyBlock(tx.getBlock(), txs.findByBlockOrderByIdAsc(tx.getBlock())))
                .map(tx -> {
                    Matcher m = CIPHER_HASH.matcher(Objects.toString(tx.getDetails(), ""));
                    return m.find() ? m.group(1) : null;
                })
                .orElse(null);
    }

    public ChainStatus verifyChain() {
        List<Block> all = blocks.findAllByOrderByBlockIndexAsc();
        Map<Long, List<ChainTransaction>> byBlock = txs.findAllByOrderByIdAsc().stream()
                .filter(t -> t.getBlock() != null)
                .collect(Collectors.groupingBy(t -> t.getBlock().getId()));
        String previous = "0";
        long expected = 0;
        for (Block b : all) {
            if (b.getBlockIndex() != expected) {
                return new ChainStatus(false, all.size(), "Block sequence is broken at block #" + expected, expected);
            }
            if (!b.getPreviousHash().equals(previous)) {
                return new ChainStatus(false, all.size(), "Block #" + b.getBlockIndex()
                        + " does not link to the previous block", b.getBlockIndex());
            }
            if (!verifyBlock(b, byBlock.getOrDefault(b.getId(), List.of()))) {
                return new ChainStatus(false, all.size(), "Block #" + b.getBlockIndex()
                        + " has been tampered with (hash or transactions changed)", b.getBlockIndex());
            }
            previous = b.getHash();
            expected++;
        }
        return new ChainStatus(true, all.size(), "All " + all.size() + " blocks are linked and verified.", null);
    }

    public List<BlockView> latestBlocks() {
        List<BlockView> views = new ArrayList<>();
        for (Block b : blocks.findTop30ByOrderByBlockIndexDesc()) {
            views.add(new BlockView(b, txs.findByBlockOrderByIdAsc(b)));
        }
        return views;
    }

    private boolean verifyBlock(Block block, List<ChainTransaction> list) {
        if (block == null) {
            return false;
        }
        return block.getMerkleRoot().equals(merkleRoot(list))
                && block.getHash().equals(computeHash(block, block.getNonce()))
                && block.getHash().startsWith("0".repeat(block.getDifficulty()));
    }

    private static String computeHash(Block b, long nonce) {
        return HashUtil.sha256Hex(b.getBlockIndex() + "|" + b.getTimestampMillis() + "|" + b.getPreviousHash()
                + "|" + b.getMerkleRoot() + "|" + b.getDifficulty() + "|" + nonce);
    }

    private static String canonical(ChainTransaction t) {
        return String.join("|", t.getTxId(), t.getType().name(), Objects.toString(t.getFileId(), ""),
                Objects.toString(t.getActorId(), ""), Objects.toString(t.getActorEmail(), ""),
                Objects.toString(t.getTargetEmail(), ""), Objects.toString(t.getDetails(), ""),
                Long.toString(t.getTimestampMillis()));
    }

    private static String merkleRoot(List<ChainTransaction> list) {
        if (list.isEmpty()) {
            return HashUtil.sha256Hex("EMPTY-BLOCK");
        }
        List<String> level = list.stream().map(t -> HashUtil.sha256Hex(canonical(t))).collect(Collectors.toList());
        while (level.size() > 1) {
            List<String> next = new ArrayList<>();
            for (int i = 0; i < level.size(); i += 2) {
                String left = level.get(i);
                String right = i + 1 < level.size() ? level.get(i + 1) : left;
                next.add(HashUtil.sha256Hex(left + right));
            }
            level = next;
        }
        return level.get(0);
    }
}