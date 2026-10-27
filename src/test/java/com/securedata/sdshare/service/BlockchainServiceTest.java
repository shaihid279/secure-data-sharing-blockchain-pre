package com.securedata.sdshare.service;

import com.securedata.sdshare.model.Block;
import com.securedata.sdshare.model.ChainTransaction;
import com.securedata.sdshare.model.TxType;
import com.securedata.sdshare.repository.BlockRepository;
import com.securedata.sdshare.repository.ChainTransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Tests the blockchain logic against in-memory fake repositories (no database needed). */
class BlockchainServiceTest {

    private final List<Block> savedBlocks = new ArrayList<>();
    private final List<ChainTransaction> savedTxs = new ArrayList<>();
    private BlockchainService chain;

    @BeforeEach
    void setUp() {
        BlockRepository blocks = mock(BlockRepository.class);
        ChainTransactionRepository txs = mock(ChainTransactionRepository.class);
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        AtomicLong ids = new AtomicLong(1);

        when(blocks.count()).thenAnswer(invocation -> (long) savedBlocks.size());
        when(blocks.save(any(Block.class))).thenAnswer(invocation -> {
            Block block = invocation.getArgument(0);
            ReflectionTestUtils.setField(block, "id", ids.getAndIncrement());
            savedBlocks.add(block);
            return block;
        });
        when(blocks.findTopByOrderByBlockIndexDesc()).thenAnswer(invocation ->
                savedBlocks.isEmpty() ? Optional.empty() : Optional.of(savedBlocks.get(savedBlocks.size() - 1)));
        when(blocks.findAllByOrderByBlockIndexAsc()).thenAnswer(invocation -> new ArrayList<>(savedBlocks));

        when(txs.save(any(ChainTransaction.class))).thenAnswer(invocation -> {
            ChainTransaction tx = invocation.getArgument(0);
            savedTxs.add(tx);
            return tx;
        });
        when(txs.findAllByOrderByIdAsc()).thenAnswer(invocation -> new ArrayList<>(savedTxs));
        when(txs.findByBlockOrderByIdAsc(any(Block.class))).thenAnswer(invocation -> {
            Block block = invocation.getArgument(0);
            return savedTxs.stream().filter(tx -> tx.getBlock() == block).toList();
        });
        when(txs.findFirstByFileIdAndTargetEmailAndTypeInOrderByIdDesc(any(), anyString(), any())).thenAnswer(invocation -> {
            Long fileId = invocation.getArgument(0);
            String email = invocation.getArgument(1);
            Collection<TxType> types = invocation.getArgument(2);
            ChainTransaction found = null;
            for (ChainTransaction tx : savedTxs) {
                if (Objects.equals(tx.getFileId(), fileId) && email.equals(tx.getTargetEmail()) && types.contains(tx.getType())) {
                    found = tx;
                }
            }
            return Optional.ofNullable(found);
        });

        chain = new BlockchainService(blocks, txs, transactionManager, 2);
        chain.ensureGenesis();
    }

    @Test
    void genesisBlockIsCreatedAndValid() {
        assertEquals(1, savedBlocks.size());
        assertTrue(chain.verifyChain().valid());
    }

    @Test
    void recordedEventsFormAValidLinkedChain() {
        chain.record(TxType.USER_REGISTERED, null, 1L, "owner@example.com", null, "registered");
        chain.record(TxType.FILE_UPLOADED, 5L, 1L, "owner@example.com", null, "name=a.csv; sha256=" + "a".repeat(64));
        chain.record(TxType.ACCESS_REQUESTED, 5L, 2L, "bob@example.com", "owner@example.com", "request");

        BlockchainService.ChainStatus status = chain.verifyChain();
        assertTrue(status.valid());
        assertEquals(4, status.blocks());
        assertEquals(savedBlocks.get(1).getHash(), savedBlocks.get(2).getPreviousHash());
        assertTrue(savedBlocks.get(3).getHash().startsWith("00"));
    }

    @Test
    void tamperingWithATransactionIsDetected() {
        chain.record(TxType.USER_REGISTERED, null, 1L, "owner@example.com", null, "registered");
        chain.record(TxType.ACCESS_GRANTED, 5L, 1L, "owner@example.com", "bob@example.com", "grant");

        savedTxs.get(0).setDetails("changed by an attacker");

        BlockchainService.ChainStatus status = chain.verifyChain();
        assertFalse(status.valid());
        assertEquals(1L, status.brokenBlock());
    }

    @Test
    void tamperingWithAHashBreaksTheLinkToTheNextBlock() {
        chain.record(TxType.USER_REGISTERED, null, 1L, "owner@example.com", null, "one");
        chain.record(TxType.USER_REGISTERED, null, 2L, "bob@example.com", null, "two");

        savedBlocks.get(1).setHash("f".repeat(64));

        assertFalse(chain.verifyChain().valid());
    }

    @Test
    void accessFollowsTheLatestGrantOrRevoke() {
        assertFalse(chain.hasActiveAccess(5L, "bob@example.com"));

        chain.record(TxType.ACCESS_GRANTED, 5L, 1L, "owner@example.com", "bob@example.com", "grant");
        assertTrue(chain.hasActiveAccess(5L, "Bob@Example.com"));
        assertFalse(chain.hasActiveAccess(6L, "bob@example.com"));

        chain.record(TxType.ACCESS_REVOKED, 5L, 1L, "owner@example.com", "bob@example.com", "revoke");
        assertFalse(chain.hasActiveAccess(5L, "bob@example.com"));
    }

    @Test
    void aTamperedGrantBlockDoesNotGiveAccess() {
        chain.record(TxType.ACCESS_GRANTED, 5L, 1L, "owner@example.com", "bob@example.com", "grant");
        assertTrue(chain.hasActiveAccess(5L, "bob@example.com"));

        savedTxs.get(0).setDetails("forged grant");

        assertFalse(chain.hasActiveAccess(5L, "bob@example.com"));
    }
}