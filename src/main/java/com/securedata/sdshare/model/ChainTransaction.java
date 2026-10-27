package com.securedata.sdshare.model;

import jakarta.persistence.*;

@Entity
@Table(name = "chain_transactions")
public class ChainTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 36, unique = true)
    private String txId;

    @ManyToOne
    @JoinColumn(name = "block_id")
    private Block block;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private TxType type;

    private Long fileId;

    private Long actorId;

    @Column(length = 150)
    private String actorEmail;

    @Column(length = 150)
    private String targetEmail;

    @Column(length = 500)
    private String details;

    @Column(nullable = false)
    private long timestampMillis;

    public Long getId() { return id; }
    public String getTxId() { return txId; }
    public void setTxId(String txId) { this.txId = txId; }
    public Block getBlock() { return block; }
    public void setBlock(Block block) { this.block = block; }
    public TxType getType() { return type; }
    public void setType(TxType type) { this.type = type; }
    public Long getFileId() { return fileId; }
    public void setFileId(Long fileId) { this.fileId = fileId; }
    public Long getActorId() { return actorId; }
    public void setActorId(Long actorId) { this.actorId = actorId; }
    public String getActorEmail() { return actorEmail; }
    public void setActorEmail(String actorEmail) { this.actorEmail = actorEmail; }
    public String getTargetEmail() { return targetEmail; }
    public void setTargetEmail(String targetEmail) { this.targetEmail = targetEmail; }
    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details; }
    public long getTimestampMillis() { return timestampMillis; }
    public void setTimestampMillis(long timestampMillis) { this.timestampMillis = timestampMillis; }
}