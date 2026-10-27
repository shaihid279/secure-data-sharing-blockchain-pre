package com.securedata.sdshare.repository;

import com.securedata.sdshare.model.Block;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BlockRepository extends JpaRepository<Block, Long> {

    Optional<Block> findTopByOrderByBlockIndexDesc();

    List<Block> findAllByOrderByBlockIndexAsc();

    List<Block> findTop30ByOrderByBlockIndexDesc();
}