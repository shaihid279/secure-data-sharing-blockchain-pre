package com.securedata.sdshare.repository;

import com.securedata.sdshare.model.Company;
import com.securedata.sdshare.model.CompanyTransfer;
import com.securedata.sdshare.model.TransferStatus;
import com.securedata.sdshare.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface CompanyTransferRepository extends JpaRepository<CompanyTransfer, Long> {

    List<CompanyTransfer> findBySenderOrderByProposedAtDesc(User sender);

    List<CompanyTransfer> findBySenderCompanyAndStatusOrderByProposedAtAsc(Company company, TransferStatus status);

    List<CompanyTransfer> findByRecipientHeadAndStatusOrderByConfirmedAtDesc(User head, TransferStatus status);

    List<CompanyTransfer> findTop50BySenderCompanyOrRecipientCompanyOrderByProposedAtDesc(Company sender, Company recipient);

    boolean existsByFileIdAndRecipientCompanyAndStatusIn(Long fileId, Company recipient, Collection<TransferStatus> statuses);

    long countBySenderCompanyAndStatus(Company company, TransferStatus status);

    long countByRecipientHeadAndStatus(User head, TransferStatus status);
}