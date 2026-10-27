package com.securedata.sdshare.model;

import jakarta.persistence.*;

@Entity
@Table(name = "blocks")
public class Block {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private long blockIndex;

    @Column(nullable = false)
    private long timestampMillis;

    @Column(nullable = false, length = 64)
    private String previousHash;

    @Column(nullable = false, length = 64)
    private String merkleRoot;

    @Column(nullable = false)
    private int difficulty;

    @Column(nullable = false)
    private long nonce;

    @Column(nullable = false, length = 64)
    private String hash;

    public Long getId() { return id; }
    public long getBlockIndex() { return blockIndex; }
    public void setBlockIndex(long blockIndex) { this.blockIndex = blockIndex; }
    public long getTimestampMillis() { return timestampMillis; }
    public void setTimestampMillis(long timestampMillis) { this.timestampMillis = timestampMillis; }
    public String getPreviousHash() { return previousHash; }
    public void setPreviousHash(String previousHash) { this.previousHash = previousHash; }
    public String getMerkleRoot() { return merkleRoot; }
    public void setMerkleRoot(String merkleRoot) { this.merkleRoot = merkleRoot; }
    public int getDifficulty() { return difficulty; }
    public void setDifficulty(int difficulty) { this.difficulty = difficulty; }
    public long getNonce() { return nonce; }
    public void setNonce(long nonce) { this.nonce = nonce; }
    public String getHash() { return hash; }
    public void setHash(String hash) { this.hash = hash; }
}