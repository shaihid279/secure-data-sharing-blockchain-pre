package com.securedata.sdshare.repository;

import com.securedata.sdshare.model.Block;
import com.securedata.sdshare.model.ChainTransaction;
import com.securedata.sdshare.model.TxType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ChainTransactionRepository extends JpaRepository<ChainTransaction, Long> {

    List<ChainTransaction> findAllByOrderByIdAsc();

    List<ChainTransaction> findByBlockOrderByIdAsc(Block block);

    Optional<ChainTransaction> findFirstByFileIdAndTargetEmailAndTypeInOrderByIdDesc(
            Long fileId, String targetEmail, Collection<TxType> types);

    Optional<ChainTransaction> findFirstByFileIdAndTypeOrderByIdAsc(Long fileId, TxType type);

    List<ChainTransaction> findByFileIdOrderByIdDesc(Long fileId, Pageable pageable);

    List<ChainTransaction> findAllByOrderByIdDesc(Pageable pageable);

    long countByType(TxType type);

    List<ChainTransaction> findByTimestampMillisGreaterThanEqual(long sinceMillis);

    @Query("""
            select t from ChainTransaction t
            where t.actorEmail = :email or t.targetEmail = :email
               or t.fileId in (select f.id from StoredFile f where f.owner.id = :userId)
            order by t.id desc
            """)
    List<ChainTransaction> findRelevantTo(@Param("email") String email, @Param("userId") Long userId, Pageable pageable);
}