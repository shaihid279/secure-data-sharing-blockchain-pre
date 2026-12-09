package com.securedata.sdshare.service;

import com.securedata.sdshare.crypto.PreCrypto;
import com.securedata.sdshare.model.AccessGrant;
import com.securedata.sdshare.model.Company;
import com.securedata.sdshare.model.CompanyTransfer;
import com.securedata.sdshare.model.StoredFile;
import com.securedata.sdshare.model.TransferStatus;
import com.securedata.sdshare.model.TxType;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.repository.CompanyRepository;
import com.securedata.sdshare.repository.CompanyTransferRepository;
import com.securedata.sdshare.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigInteger;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Company-to-company transfer of a file.
 *
 *   1. An employee proposes the transfer. The file is delegated (PRE re-encryption key) to his own head.
 *   2. The head of the sending company reviews and confirms. The file is delivered, as a new encrypted copy,
 *      to the head of the receiving company.
 *   3. The head of the receiving company reviews it and forwards a copy to one employee of the right department.
 *
 * Employees only ever see their own files, so they cannot see the data of each other.
 */
@Service
public class TransferService {

    private final CompanyTransferRepository transfers;
    private final CompanyRepository companies;
    private final CompanyService companyService;
    private final UserRepository users;
    private final FileService files;
    private final AccessService access;
    private final BlockchainService chain;
    private final NotificationService notifications;

    public TransferService(CompanyTransferRepository transfers, CompanyRepository companies,
                           CompanyService companyService, UserRepository users, FileService files,
                           AccessService access, BlockchainService chain, NotificationService notifications) {
        this.transfers = transfers;
        this.companies = companies;
        this.companyService = companyService;
        this.users = users;
        this.files = files;
        this.access = access;
        this.chain = chain;
        this.notifications = notifications;
    }

    // ---------------------------------------------------------------- sender side

    @Transactional
    public CompanyTransfer propose(User sender, Long fileId, Long recipientCompanyId, String targetDepartment,
                                   String message, BigInteger secret) {
        Company mine = companyService.requireCompany(sender);
        StoredFile file = files.getOwned(fileId, sender);
        Company target = companies.findById(recipientCompanyId)
                .orElseThrow(() -> new IllegalArgumentException("Please choose the company that should receive the file."));
        if (target.getId().equals(mine.getId())) {
            throw new IllegalArgumentException("Choose a different company as the receiver.");
        }
        User recipientHead = companyService.headOf(target);
        if (transfers.existsByFileIdAndRecipientCompanyAndStatusIn(file.getId(), target,
                List.of(TransferStatus.PENDING_SENDER_HEAD, TransferStatus.DELIVERED))) {
            throw new IllegalStateException("This file is already being transferred to that company.");
        }
        String department = clean(targetDepartment, 100);
        String text = clean(message, 300);

        CompanyTransfer transfer = transfers.save(new CompanyTransfer(file, sender, mine, target, recipientHead,
                department, text));
        chain.record(TxType.TRANSFER_PROPOSED, file.getId(), sender.getId(), sender.getEmail(), recipientHead.getEmail(),
                "Transfer of '" + file.getOriginalName() + "' to " + target.getName() + " proposed");

        if (sender.isCompanyHead()) {
            // the head needs no confirmation from anybody else
            byte[] key = PreCrypto.decapsulateOwner(PreCrypto.fromHex(file.getCapsuleHex()), secret);
            files.verifyIntegrity(file);
            deliver(sender, transfer, file, key);
        } else {
            User head = companyService.headOf(mine);
            access.grant(sender, file, head, secret, LocalDateTime.now().plusDays(7));
            notifications.notify(head, sender.getFullName() + " wants to send '" + file.getOriginalName() + "' to "
                    + target.getName() + ". Please review and confirm.", "/company/transfers");
        }
        return transfer;
    }

    @Transactional
    public void cancel(User sender, Long transferId) {
        CompanyTransfer transfer = transferOf(transferId);
        if (!transfer.getSender().getId().equals(sender.getId())) {
            throw new IllegalStateException("Only the sender can cancel this transfer.");
        }
        requireStatus(transfer, TransferStatus.PENDING_SENDER_HEAD);
        transfer.setStatus(TransferStatus.CANCELLED);
        transfers.save(transfer);
        revokeDelegation(transfer);
        chain.record(TxType.TRANSFER_REVOKED, transfer.getFileId(), sender.getId(), sender.getEmail(), null,
                "Transfer of '" + transfer.getFileName() + "' cancelled by the sender");
    }

    // ---------------------------------------------------------------- head of the sending company

    @Transactional
    public void confirm(User head, Long transferId, BigInteger secret) {
        CompanyTransfer transfer = transferOf(transferId);
        requireSenderHead(head, transfer);
        requireStatus(transfer, TransferStatus.PENDING_SENDER_HEAD);
        StoredFile file = fileOf(transfer.getFileId(), "file");
        AccessService.Authorized authorized = access.authorize(head, file.getId(), secret);
        files.verifyIntegrity(file);
        deliver(head, transfer, file, authorized.fileKey());
        revokeDelegation(transfer);
        if (!transfer.getSender().getId().equals(head.getId())) {
            notifications.notify(transfer.getSender(), "Your head confirmed the transfer of '" + transfer.getFileName()
                    + "'. It was delivered to " + transfer.getRecipientCompany().getName() + ".", "/company/transfers");
        }
    }

    @Transactional
    public void decline(User head, Long transferId, String reason) {
        CompanyTransfer transfer = transferOf(transferId);
        requireSenderHead(head, transfer);
        requireStatus(transfer, TransferStatus.PENDING_SENDER_HEAD);
        String why = required(reason, 300, "A reason");
        transfer.setStatus(TransferStatus.REJECTED_BY_SENDER_HEAD);
        transfer.setDecisionNote(why);
        transfers.save(transfer);
        revokeDelegation(transfer);
        chain.record(TxType.TRANSFER_REJECTED, transfer.getFileId(), head.getId(), head.getEmail(),
                transfer.getSender().getEmail(), "Transfer of '" + transfer.getFileName() + "' declined: " + why);
        notifications.notify(transfer.getSender(), "Your head declined the transfer of '" + transfer.getFileName()
                + "': " + why, "/company/transfers");
    }

    // ---------------------------------------------------------------- head of the receiving company

    @Transactional
    public void forward(User head, Long transferId, Long employeeId, String note, BigInteger secret) {
        CompanyTransfer transfer = transferOf(transferId);
        requireRecipientHead(head, transfer);
        requireStatus(transfer, TransferStatus.DELIVERED);
        User employee = users.findById(employeeId)
                .filter(e -> e.isEmployee() && e.isEnabled() && e.getCompany().getId().equals(head.getCompany().getId()))
                .orElseThrow(() -> new IllegalArgumentException("Please choose an active employee of your company."));
        StoredFile received = fileOf(transfer.getReceivedFileId(), "received file");
        byte[] key = PreCrypto.decapsulateOwner(PreCrypto.fromHex(received.getCapsuleHex()), secret);
        files.verifyIntegrity(received);

        String comment = clean(note, 120);
        String description = cut("Forwarded by " + head.getFullName() + " from " + transfer.getSenderCompany().getName()
                + (comment == null ? "" : ": " + comment), 250);
        StoredFile copy = files.copyToOwner(received, key, employee, description, true);

        transfer.setForwardedFileId(copy.getId());
        transfer.setForwardedTo(employee);
        transfer.setStatus(TransferStatus.FORWARDED);
        transfers.save(transfer);
        chain.record(TxType.TRANSFER_DELIVERED, copy.getId(), head.getId(), head.getEmail(), employee.getEmail(),
                "'" + transfer.getFileName() + "' forwarded to an employee of department " + employee.getDepartment());
        notifications.notify(employee, "You received '" + transfer.getFileName() + "' from "
                + transfer.getSenderCompany().getName() + " through your head. Open My Files.", "/owner/files");
        notifications.notify(transfer.getSender(), "'" + transfer.getFileName() + "' was received and handed to the right "
                + "department by " + transfer.getRecipientCompany().getName() + ".", "/company/transfers");
    }

    @Transactional
    public void keep(User head, Long transferId) {
        CompanyTransfer transfer = transferOf(transferId);
        requireRecipientHead(head, transfer);
        requireStatus(transfer, TransferStatus.DELIVERED);
        transfer.setStatus(TransferStatus.KEPT);
        transfers.save(transfer);
        chain.record(TxType.TRANSFER_DELIVERED, transfer.getReceivedFileId(), head.getId(), head.getEmail(),
                transfer.getSender().getEmail(), "'" + transfer.getFileName() + "' accepted and kept by the receiving head");
        notifications.notify(transfer.getSender(), "'" + transfer.getFileName() + "' was accepted by "
                + transfer.getRecipientCompany().getName() + ".", "/company/transfers");
    }

    @Transactional
    public void refuse(User head, Long transferId, String reason) {
        CompanyTransfer transfer = transferOf(transferId);
        requireRecipientHead(head, transfer);
        requireStatus(transfer, TransferStatus.DELIVERED);
        String why = required(reason, 300, "A reason");
        if (transfer.getReceivedFileId() != null) {
            try {
                access.deleteFile(head, transfer.getReceivedFileId());
            } catch (ResponseStatusException ignored) {
                // the copy was already deleted
            }
        }
        transfer.setStatus(TransferStatus.DECLINED_BY_RECIPIENT);
        transfer.setDecisionNote(why);
        transfers.save(transfer);
        chain.record(TxType.TRANSFER_REJECTED, transfer.getFileId(), head.getId(), head.getEmail(),
                transfer.getSender().getEmail(), "Transfer of '" + transfer.getFileName() + "' refused: " + why);
        notifications.notify(transfer.getSender(), transfer.getRecipientCompany().getName() + " refused '"
                + transfer.getFileName() + "': " + why, "/company/transfers");
    }

    // ---------------------------------------------------------------- queries

    public List<CompanyTransfer> mine(User sender) {
        return transfers.findBySenderOrderByProposedAtDesc(sender);
    }

    public List<CompanyTransfer> awaitingConfirmation(User head) {
        return transfers.findBySenderCompanyAndStatusOrderByProposedAtAsc(head.getCompany(), TransferStatus.PENDING_SENDER_HEAD);
    }

    public List<CompanyTransfer> incoming(User head) {
        return transfers.findByRecipientHeadAndStatusOrderByConfirmedAtDesc(head, TransferStatus.DELIVERED);
    }

    public List<CompanyTransfer> history(User head) {
        return transfers.findTop50BySenderCompanyOrRecipientCompanyOrderByProposedAtDesc(head.getCompany(), head.getCompany());
    }

    /** Number of transfers that wait for a decision of this head (shown as a badge in the menu). */
    public long alertCount(User user) {
        if (!user.isCompanyHead()) {
            return 0;
        }
        return transfers.countBySenderCompanyAndStatus(user.getCompany(), TransferStatus.PENDING_SENDER_HEAD)
                + transfers.countByRecipientHeadAndStatus(user, TransferStatus.DELIVERED);
    }

    // ---------------------------------------------------------------- helpers

    /** Writes the copy into the account of the receiving head and marks the transfer as delivered. */
    private void deliver(User actingHead, CompanyTransfer transfer, StoredFile file, byte[] fileKey) {
        String text = transfer.getMessage() == null ? "" : ": " + transfer.getMessage();
        String description = cut("Received from " + transfer.getSenderCompany().getName() + " (sent by "
                + transfer.getSender().getFullName() + ")" + text, 250);
        StoredFile copy = files.copyToOwner(file, fileKey, transfer.getRecipientHead(), description, true);
        transfer.setReceivedFileId(copy.getId());
        transfer.setStatus(TransferStatus.DELIVERED);
        transfer.setConfirmedAt(LocalDateTime.now());
        transfers.save(transfer);
        chain.record(TxType.TRANSFER_CONFIRMED, file.getId(), actingHead.getId(), actingHead.getEmail(),
                transfer.getRecipientHead().getEmail(), "Transfer of '" + file.getOriginalName() + "' confirmed and delivered to "
                        + transfer.getRecipientCompany().getName());
        notifications.notify(transfer.getRecipientHead(), transfer.getSenderCompany().getName() + " sent you '"
                + file.getOriginalName() + "'. Review it and forward it to the right employee.", "/company/transfers");
    }

    /** Removes the temporary delegation from the employee to his head after the decision. */
    private void revokeDelegation(CompanyTransfer transfer) {
        if (transfer.getFileId() == null) {
            return;
        }
        try {
            StoredFile file = files.get(transfer.getFileId());
            User head = companyService.headOf(transfer.getSenderCompany());
            if (file.getOwner().getId().equals(head.getId())) {
                return;
            }
            for (AccessGrant grant : access.grantsOf(file)) {
                if (grant.isActive() && grant.getRecipient().getId().equals(head.getId())) {
                    access.revoke(file.getOwner(), grant.getId());
                }
            }
        } catch (ResponseStatusException | IllegalStateException ignored) {
            // the file or the head no longer exists, so there is nothing to revoke
        }
    }

    private CompanyTransfer transferOf(Long id) {
        return transfers.findById(id).orElseThrow(() -> new IllegalArgumentException("Transfer not found."));
    }

    private StoredFile fileOf(Long id, String what) {
        if (id == null) {
            throw new IllegalStateException("The " + what + " no longer exists.");
        }
        try {
            return files.get(id);
        } catch (ResponseStatusException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                throw new IllegalStateException("The " + what + " no longer exists.");
            }
            throw e;
        }
    }

    private static void requireStatus(CompanyTransfer transfer, TransferStatus expected) {
        if (transfer.getStatus() != expected) {
            throw new IllegalStateException("This transfer is no longer in the state '" + expected.getLabel() + "'.");
        }
    }

    private static void requireSenderHead(User head, CompanyTransfer transfer) {
        if (!head.isCompanyHead() || !head.getCompany().getId().equals(transfer.getSenderCompany().getId())) {
            throw new IllegalStateException("You are not the head of the sending company.");
        }
    }

    private static void requireRecipientHead(User head, CompanyTransfer transfer) {
        if (!head.isCompanyHead() || !head.getId().equals(transfer.getRecipientHead().getId())) {
            throw new IllegalStateException("This transfer was not sent to you.");
        }
    }

    private static String clean(String value, int max) {
        return value == null || value.isBlank() ? null : cut(value.trim(), max);
    }

    private static String required(String value, int max, String field) {
        String cleaned = clean(value, max);
        if (cleaned == null) {
            throw new IllegalArgumentException(field + " is required.");
        }
        return cleaned;
    }

    private static String cut(String value, int max) {
        return value.length() > max ? value.substring(0, max) : value;
    }
}