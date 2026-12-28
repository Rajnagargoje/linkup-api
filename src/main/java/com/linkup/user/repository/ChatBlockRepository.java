package com.linkup.user.repository;

import com.linkup.user.entity.ChatBlock;
import org.springframework.data.jpa.repository.*;

public interface ChatBlockRepository extends JpaRepository<ChatBlock, Long> {
    org.springframework.data.domain.Page<ChatBlock> findByBlockerOrderByCreatedAtDesc(String blocker, org.springframework.data.domain.Pageable pageable);
    java.util.Optional<ChatBlock> findByIdAndBlocker(Long id, String blocker);
    void deleteByBlockerAndTarget(String blocker, String target);
    boolean existsByBlockerAndTarget(String blocker, String target);
    @Query("select distinct case when b.blocker = :viewer then b.target else b.blocker end from ChatBlock b where (b.blocker = :viewer and b.target in :targets) or (b.target = :viewer and b.blocker in :targets)")
    java.util.List<String> blockedTargets(String viewer, java.util.Collection<String> targets);
    @Query("select count(b) > 0 from ChatBlock b where (b.blocker = :a and b.target = :b) or (b.blocker = :b and b.target = :a)")
    boolean blocks(String a, String b);
    @Modifying @Query("update ChatBlock b set b.blocker = :account where b.blocker = :guest")
    void migrateBlocker(String guest, String account);
    @Modifying @Query("update ChatBlock b set b.target = :account where b.target = :guest")
    void migrateTarget(String guest, String account);
}
