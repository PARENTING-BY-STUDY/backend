package com.parentingbystudy.backend.daughter.core.repository;

import com.parentingbystudy.backend.daughter.core.entity.Daughter;
import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;

public interface DaughterRepository extends JpaRepository<Daughter, Long> {

    // 서로 다른 요청 키로 생성 요청이 동시에 들어와도 회원별로 생성 여부를 직렬화한다.
    @Query(value = """
            SELECT first_ending_at IS NOT NULL FROM tbl_member WHERE member_id = :memberId FOR UPDATE
            """, nativeQuery = true)
    Optional<Boolean> lockMemberAndCheckEnding(@Param("memberId") long memberId);

    boolean existsByMemberIdAndLifecycleStateIn(long memberId, Collection<DaughterLifecycleState> lifecycleStates);
}
